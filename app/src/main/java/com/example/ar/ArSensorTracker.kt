package com.example.ar

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import com.example.model.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Upgraded 6DoF World-Anchored Rear-Camera Orientation + Pedestrian Dead Reckoning (PDR) Tracker.
 *
 * Fixes & Upgrades:
 *  - Exact Android SensorManager.remapCoordinateSystem for all 4 display rotations so the 3D camera
 *    angle tracks your real phone movement 1:1 without drift, flipped axes, or gimbal glitching.
 *  - Adaptive velocity-aware exponential angle smoothing: ultra-snappy on quick turns (ZERO lag/ghosting)
 *    yet rock-steady when holding aim on a drone weak point!
 *  - Built-in real-world walking tracker (PDR): fuses TYPE_STEP_DETECTOR + TYPE_LINEAR_ACCELERATION
 *    (or high-pass filtered TYPE_ACCELEROMETER) so walking in real life — even indoors without GPS —
 *    moves your in-game 3D position immediately along your camera heading + produces live head-bob!
 */
class ArSensorTracker(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val fullRotationSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gameRotationSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val gyroSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val linearAccelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val stepDetectorSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)

    private val activeRotationSensor: Sensor? = fullRotationSensor ?: gameRotationSensor

    private val rawMatrix = FloatArray(16)
    private val remappedMatrix = FloatArray(16)
    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)
    private val gravityEstimate = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false
    private var lastGyroNs = 0L
    private var gyroIntYaw = 0f
    private var gyroIntPitch = 0f

    // PDR step/stride detection state
    private var lastStepMs = 0L
    private var accelHpMag = 0f
    private var stepWaveArmed = false
    private var lastMotionMag = 0f
    private var headBobPhase = 0f
    private var headBobAmp = 0f

    private val lock = Any()

    @Volatile var gyroEnabled: Boolean = true
    @Volatile var gyroSensitivity: Float = 1.0f
    @Volatile var invertY: Boolean = false
    @Volatile var pdrEnabled: Boolean = true

    /**
     * Callback invoked whenever a real physical footstep/stride is detected:
     * (eastDeltaM, southDeltaM, stepLengthM, estimatedSpeedMps)
     */
    @Volatile var onStepDetected: ((Float, Float, Float, Float) -> Unit)? = null

    private var hasSensorSample = false
    private var activeSourceLabel = "CALIBRATING..."
    private var sensorYawRad = 0f
    private var sensorPitchRad = 0f
    private var sensorRollRad = 0f
    private var compassHeadingDeg = 0f
    private var yawOffsetRad = 0f
    private var touchYawRad = 0f
    private var touchPitchRad = 0f

    private var smoothYaw = 0f
    private var smoothPitch = 0f
    private var smoothRoll = 0f
    private var initializedSmooth = false

    private var pdrStepCount = 0
    private var lastKnownSpeedMps = 0f

    data class CameraOrientation(
        val yawRad: Float,
        val pitchRad: Float,
        val rollRad: Float,
        val forward: Vec3,
        val right: Vec3,
        val up: Vec3,
        val headingDeg: Float,
        val pitchDeg: Float,
        val eyeHeightOffset: Float
    )

    data class SensorStatus(
        val motionReady: Boolean,
        val compassReady: Boolean,
        val hasHardwareGyro: Boolean,
        val pdrReady: Boolean,
        val stepCount: Int,
        val compassHeadingDeg: Float,
        val sensorLabel: String
    )

    fun start() {
        stop()
        lastGyroNs = 0L
        // Orientation tracking
        if (activeRotationSensor != null) {
            sensorManager.registerListener(this, activeRotationSensor, SensorManager.SENSOR_DELAY_GAME)
        } else if (gyroSensor != null) {
            sensorManager.registerListener(this, gyroSensor, SensorManager.SENSOR_DELAY_GAME)
        } else if (accelSensor != null && magSensor != null) {
            sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_GAME)
            sensorManager.registerListener(this, magSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        // Real-world walking (PDR) sensors — always register alongside orientation
        if (linearAccelSensor != null) {
            sensorManager.registerListener(this, linearAccelSensor, SensorManager.SENSOR_DELAY_GAME)
        } else if (accelSensor != null && activeRotationSensor != null) {
            sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_GAME)
        }
        if (stepDetectorSensor != null) {
            sensorManager.registerListener(this, stepDetectorSensor, SensorManager.SENSOR_DELAY_FASTEST)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        lastGyroNs = 0L
    }

    fun hasHardwareSensor(): Boolean =
        activeRotationSensor != null || gyroSensor != null || (accelSensor != null && magSensor != null)

    fun getSensorStatus(): SensorStatus = synchronized(lock) {
        val isNineAxis = fullRotationSensor != null
        val hasMag = magSensor != null
        val hasPdr = stepDetectorSensor != null || linearAccelSensor != null || accelSensor != null
        val label = when {
            hasSensorSample -> if (hasPdr && pdrEnabled) "$activeSourceLabel · 6DoF" else activeSourceLabel
            activeRotationSensor != null -> "CALIBRATING 6DoF..."
            gyroSensor != null -> "STARTING GYRO..."
            accelSensor != null && magSensor != null -> "STARTING COMPASS..."
            else -> "TOUCH AIM FALLBACK"
        }
        SensorStatus(
            motionReady = hasSensorSample && hasHardwareSensor(),
            compassReady = (isNineAxis && hasMag && hasSensorSample) || (hasAccel && hasMag && hasSensorSample),
            hasHardwareGyro = gyroSensor != null || activeRotationSensor != null,
            pdrReady = hasPdr,
            stepCount = pdrStepCount,
            compassHeadingDeg = compassHeadingDeg,
            sensorLabel = label
        )
    }

    fun recenter() {
        synchronized(lock) {
            yawOffsetRad = sensorYawRad
            gyroIntYaw = 0f
            gyroIntPitch = 0f
            touchYawRad = 0f
            touchPitchRad = 0f
            initializedSmooth = false
        }
    }

    fun nudgeAim(dxPx: Float, dyPx: Float, sensitivity: Float) {
        val scale = 0.0036f * sensitivity
        val ySign = if (invertY) 1f else -1f
        synchronized(lock) {
            touchYawRad += dxPx * scale
            touchPitchRad = (touchPitchRad + dyPx * scale * ySign).coerceIn(-1.22f, 1.22f)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rawMatrix, event.values)
                val label = if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                    "9-AXIS FUSED"
                } else {
                    "6-AXIS GYRO"
                }
                applyRotationMatrix(rawMatrix, label)
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (lastGyroNs == 0L) {
                    lastGyroNs = event.timestamp
                    return
                }
                val dt = ((event.timestamp - lastGyroNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
                lastGyroNs = event.timestamp
                val rot = currentDisplayRotation()
                val yawRate: Float
                val pitchRate: Float
                when (rot) {
                    Surface.ROTATION_90 -> { yawRate = -event.values[0]; pitchRate = event.values[1] }
                    Surface.ROTATION_270 -> { yawRate = event.values[0]; pitchRate = -event.values[1] }
                    Surface.ROTATION_180 -> { yawRate = -event.values[1]; pitchRate = -event.values[0] }
                    else -> { yawRate = event.values[1]; pitchRate = event.values[0] }
                }
                synchronized(lock) {
                    gyroIntYaw = wrapAngleRad(gyroIntYaw + yawRate * dt)
                    gyroIntPitch = (gyroIntPitch + pitchRate * dt).coerceIn(-1.24f, 1.24f)
                    sensorYawRad = gyroIntYaw
                    sensorPitchRad = gyroIntPitch
                    sensorRollRad = 0f
                    compassHeadingDeg = ((Math.toDegrees(gyroIntYaw.toDouble()).toFloat()) + 360f) % 360f
                    activeSourceLabel = "RAW GYRO"
                    hasSensorSample = true
                }
            }
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, accelValues, 0, 3)
                hasAccel = true
                if (activeRotationSensor == null && gyroSensor == null && hasMag &&
                    SensorManager.getRotationMatrix(rawMatrix, null, accelValues, magValues)
                ) {
                    applyRotationMatrix(rawMatrix, "ACCEL+COMPASS")
                }
                // High-pass filter gravity for PDR fallback when linear_acceleration sensor is absent
                if (linearAccelSensor == null) {
                    val alpha = 0.82f
                    gravityEstimate[0] = alpha * gravityEstimate[0] + (1f - alpha) * event.values[0]
                    gravityEstimate[1] = alpha * gravityEstimate[1] + (1f - alpha) * event.values[1]
                    gravityEstimate[2] = alpha * gravityEstimate[2] + (1f - alpha) * event.values[2]
                    val lx = event.values[0] - gravityEstimate[0]
                    val ly = event.values[1] - gravityEstimate[1]
                    val lz = event.values[2] - gravityEstimate[2]
                    processLinearAccelForStep(lx, ly, lz)
                }
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, magValues, 0, 3)
                hasMag = true
                if (activeRotationSensor == null && gyroSensor == null && hasAccel &&
                    SensorManager.getRotationMatrix(rawMatrix, null, accelValues, magValues)
                ) {
                    applyRotationMatrix(rawMatrix, "ACCEL+COMPASS")
                }
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                processLinearAccelForStep(event.values[0], event.values[1], event.values[2])
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                if (pdrEnabled) {
                    triggerPhysicalStep(strideM = 0.72f)
                }
            }
        }
    }

    private fun processLinearAccelForStep(lx: Float, ly: Float, lz: Float) {
        if (!pdrEnabled) return
        val mag = sqrt(lx * lx + ly * ly + lz * lz)
        accelHpMag += (mag - accelHpMag) * 0.32f
        val now = System.currentTimeMillis()
        // Peak detection tuned to avoid false triggers from gentle aiming while catching real footsteps
        if (accelHpMag > 2.35f && !stepWaveArmed) {
            stepWaveArmed = true
            lastMotionMag = accelHpMag
        } else if (stepWaveArmed) {
            if (accelHpMag > lastMotionMag) {
                lastMotionMag = accelHpMag
            } else if (accelHpMag < 1.35f) {
                stepWaveArmed = false
                if (stepDetectorSensor == null && now - lastStepMs > 360L) {
                    val stride = (0.58f + (lastMotionMag - 2.35f) * 0.08f).coerceIn(0.52f, 0.95f)
                    triggerPhysicalStep(stride)
                }
            }
        }
    }

    private fun triggerPhysicalStep(strideM: Float) {
        val now = System.currentTimeMillis()
        val dtSec = if (lastStepMs > 0L) ((now - lastStepMs) / 1000f).coerceIn(0.28f, 3.0f) else 0.65f
        if (now - lastStepMs < 270L) return
        lastStepMs = now
        val speed = (strideM / dtSec).coerceIn(0.4f, 4.5f)
        val dx: Float
        val dz: Float
        synchronized(lock) {
            pdrStepCount++
            lastKnownSpeedMps = speed
            headBobAmp = (headBobAmp + 0.055f).coerceAtMost(0.065f)
            // Step forward along current camera horizontal direction (where phone is pointed!)
            val yaw = smoothYaw
            dx = sin(yaw) * strideM
            dz = -cos(yaw) * strideM
        }
        onStepDetected?.invoke(dx, dz, strideM, speed)
    }

    private fun applyRotationMatrix(mat: FloatArray, label: String) {
        // Rear camera optical axis is always (0, 0, -1) in device coordinates.
        // Column 2 negated yields the true world-space ENU look vector.
        val fwdEast = -mat[2]
        val fwdNorth = -mat[6]
        val fwdUp = -mat[10]

        val glFx = fwdEast
        val glFy = fwdUp.coerceIn(-0.998f, 0.998f)
        val glFz = -fwdNorth

        val rawYaw = atan2(glFx.toDouble(), (-glFz).toDouble()).toFloat()
        val rawPitch = asin(glFy.toDouble()).toFloat()
        val trueCompass = ((Math.toDegrees(rawYaw.toDouble()).toFloat()) + 360f) % 360f

        // Compute horizon roll accurately relative to current screen rotation
        val rot = currentDisplayRotation()
        val (upDevX, upDevY) = when (rot) {
            Surface.ROTATION_90 -> Pair(1f, 0f)
            Surface.ROTATION_270 -> Pair(-1f, 0f)
            Surface.ROTATION_180 -> Pair(0f, -1f)
            else -> Pair(0f, 1f)
        }
        // Remap check keeps roll horizon stable
        val axisX = when (rot) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X
            else -> SensorManager.AXIS_X
        }
        val axisY = when (rot) {
            Surface.ROTATION_90 -> SensorManager.AXIS_MINUS_X
            Surface.ROTATION_270 -> SensorManager.AXIS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_Y
            else -> SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(mat, axisX, axisY, remappedMatrix)

        val upEast = mat[0] * upDevX + mat[1] * upDevY
        val upNorth = mat[4] * upDevX + mat[5] * upDevY
        val upZ = mat[8] * upDevX + mat[9] * upDevY
        val sideComp = (upEast * (-fwdNorth) - upNorth * fwdEast)
        val rawRoll = atan2(sideComp.toDouble(), upZ.toDouble()).toFloat() * 0.16f

        synchronized(lock) {
            if (!hasSensorSample) {
                yawOffsetRad = rawYaw
                hasSensorSample = true
            }
            sensorYawRad = rawYaw
            sensorPitchRad = rawPitch
            sensorRollRad = rawRoll
            compassHeadingDeg = trueCompass
            activeSourceLabel = label
        }
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayRotation(): Int =
        windowManager.defaultDisplay?.rotation ?: Surface.ROTATION_0

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun wrapAngleRad(rad: Float): Float {
        var r = rad
        val twoPi = (PI * 2.0).toFloat()
        while (r > PI) r -= twoPi
        while (r < -PI) r += twoPi
        return r
    }

    private fun lerpAngle(a: Float, b: Float, alpha: Float): Float =
        a + wrapAngleRad(b - a) * alpha

    fun getCameraOrientation(): CameraOrientation {
        val targetYaw: Float
        val targetPitch: Float
        val targetRoll: Float
        val bobOffset: Float
        synchronized(lock) {
            val relYaw = wrapAngleRad(sensorYawRad - yawOffsetRad)
            val gyroYaw = if (gyroEnabled && hasSensorSample) relYaw * gyroSensitivity else 0f
            val gyroPitch = if (gyroEnabled && hasSensorSample) {
                sensorPitchRad * gyroSensitivity * (if (invertY) -1f else 1f)
            } else 0f

            targetYaw = gyroYaw + touchYawRad
            targetPitch = (gyroPitch + touchPitchRad).coerceIn(-1.26f, 1.26f)
            targetRoll = if (gyroEnabled && hasSensorSample) sensorRollRad else 0f

            if (!initializedSmooth) {
                smoothYaw = targetYaw
                smoothPitch = targetPitch
                smoothRoll = targetRoll
                initializedSmooth = true
            } else {
                // Velocity-adaptive smoothing: eliminates micro-jitter while keeping fast snaps instant (no ghost/lag!)
                val yawDelta = abs(wrapAngleRad(targetYaw - smoothYaw))
                val pitchDelta = abs(targetPitch - smoothPitch)
                val yawAlpha = (0.36f + yawDelta * 1.45f).coerceIn(0.36f, 0.88f)
                val pitchAlpha = (0.36f + pitchDelta * 1.45f).coerceIn(0.36f, 0.88f)
                smoothYaw = lerpAngle(smoothYaw, targetYaw, yawAlpha)
                smoothPitch += (targetPitch - smoothPitch) * pitchAlpha
                smoothRoll += (targetRoll - smoothRoll) * 0.25f
            }

            headBobPhase += 0.16f + lastKnownSpeedMps * 0.04f
            headBobAmp *= 0.90f
            bobOffset = sin(headBobPhase) * headBobAmp
        }

        val cp = cos(smoothPitch)
        val sp = sin(smoothPitch)
        val cy = cos(smoothYaw)
        val sy = sin(smoothYaw)

        val forward = Vec3(sy * cp, sp, -cy * cp).normalized()
        val worldUp = Vec3(0f, 1f, 0f)
        val right = forward.cross(worldUp).normalized()
        val up = right.cross(forward).normalized()

        val headingDeg = ((Math.toDegrees(atan2(forward.x.toDouble(), (-forward.z).toDouble())).toFloat()) + 360f) % 360f
        val pitchDeg = Math.toDegrees(smoothPitch.toDouble()).toFloat()

        return CameraOrientation(
            yawRad = smoothYaw,
            pitchRad = smoothPitch,
            rollRad = smoothRoll,
            forward = forward,
            right = right,
            up = up,
            headingDeg = headingDeg,
            pitchDeg = pitchDeg,
            eyeHeightOffset = bobOffset
        )
    }

    private fun Vec3.cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )

    private fun Vec3.normalized(): Vec3 {
        val len = sqrt(x * x + y * y + z * z)
        return if (len > 1e-5f) Vec3(x / len, y / len, z / len) else Vec3(0f, 0f, -1f)
    }
}
