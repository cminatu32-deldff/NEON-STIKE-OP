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
 * Upgraded Real-Life 1:1 6DoF Camera Orientation + True 4-Way World-Space Walking Tracker.
 *
 *  - TRUE 1:1 AR LOCK (default ON): Turn phone RIGHT → camera turns RIGHT 1:1; LEFT → LEFT;
 *    UP → UP; DOWN → DOWN across ALL 4 screen orientations.
 *  - WORLD-SPACE 4-WAY STEP VECTORING: Transforms linear acceleration by the live 3D rotation
 *    matrix so stepping FRONT moves forward, BACK moves backward, LEFT strafes left, and
 *    RIGHT strafes right — even indoors without GPS!
 *  - Configurable stride scale, step sensitivity, gyro smoothing, and yaw fine-trim.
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
    private val lastWorldMatrix = FloatArray(16).apply { this[0] = 1f; this[5] = 1f; this[10] = 1f; this[15] = 1f }
    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)
    private val gravityEstimate = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false
    private var lastGyroNs = 0L
    private var gyroIntYaw = 0f
    private var gyroIntPitch = 0f

    // 4-Way World-Space PDR Step Detection
    private var lastStepMs = 0L
    private var accelHpMag = 0f
    private var stepWaveArmed = false
    private var lastMotionMag = 0f
    private var peakWorldEast = 0f
    private var peakWorldNorth = 0f
    private var headBobPhase = 0f
    private var headBobAmp = 0f
    private var smoothEastAcc = 0f
    private var smoothNorthAcc = 0f

    private val lock = Any()

    @Volatile var gyroEnabled: Boolean = true
    @Volatile var trueArLock: Boolean = true
    @Volatile var gyroSensitivity: Float = 1.0f
    @Volatile var gyroSmoothing: Float = 0.45f
    @Volatile var cameraYawTrimDeg: Float = 0f
    @Volatile var invertY: Boolean = false
    @Volatile var pdrEnabled: Boolean = true
    @Volatile var stepStrideScale: Float = 1.0f
    @Volatile var stepSensitivity: Float = 1.0f

    /**
     * (eastDeltaM, southDeltaM, stepLengthM, speedMps, directionLabel)
     */
    @Volatile var onStepDetected: ((Float, Float, Float, Float, String) -> Unit)? = null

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
    private var lastMoveDir = "IDLE"
    private var lastMoveDirAtMs = 0L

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
        val lastMoveDir: String,
        val compassHeadingDeg: Float,
        val sensorLabel: String
    )

    fun start() {
        stop()
        lastGyroNs = 0L
        if (activeRotationSensor != null) {
            sensorManager.registerListener(this, activeRotationSensor, SensorManager.SENSOR_DELAY_GAME)
        } else if (gyroSensor != null) {
            sensorManager.registerListener(this, gyroSensor, SensorManager.SENSOR_DELAY_GAME)
        } else if (accelSensor != null && magSensor != null) {
            sensorManager.registerListener(this, accelSensor, SensorManager.SENSOR_DELAY_GAME)
            sensorManager.registerListener(this, magSensor, SensorManager.SENSOR_DELAY_GAME)
        }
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
        val now = System.currentTimeMillis()
        val liveDir = if (now - lastMoveDirAtMs < 1400L) lastMoveDir else "IDLE"
        val label = when {
            hasSensorSample -> if (hasPdr && pdrEnabled) {
                "$activeSourceLabel · ${if (trueArLock) "1:1 AR" else "CUSTOM"}"
            } else activeSourceLabel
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
            lastMoveDir = liveDir,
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
            touchPitchRad = (touchPitchRad + dyPx * scale * ySign).coerceIn(-1.24f, 1.24f)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR,
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rawMatrix, event.values)
                val label = if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) "9-AXIS FUSED" else "6-AXIS GYRO"
                applyRotationMatrix(rawMatrix, label)
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (lastGyroNs == 0L) {
                    lastGyroNs = event.timestamp
                    return
                }
                val dt = ((event.timestamp - lastGyroNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
                lastGyroNs = event.timestamp
                // Exact right-hand rule mapping so turning RIGHT ALWAYS turns RIGHT in every orientation!
                val rot = currentDisplayRotation()
                val yawRate: Float
                val pitchRate: Float
                when (rot) {
                    Surface.ROTATION_90 -> { yawRate = -event.values[0]; pitchRate = event.values[1] }
                    Surface.ROTATION_270 -> { yawRate = event.values[0]; pitchRate = -event.values[1] }
                    Surface.ROTATION_180 -> { yawRate = event.values[1]; pitchRate = -event.values[0] }
                    else -> { yawRate = -event.values[1]; pitchRate = event.values[0] }
                }
                synchronized(lock) {
                    gyroIntYaw = wrapAngleRad(gyroIntYaw + yawRate * dt)
                    gyroIntPitch = (gyroIntPitch + pitchRate * dt).coerceIn(-1.26f, 1.26f)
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
                if (linearAccelSensor == null) {
                    val alpha = 0.82f
                    gravityEstimate[0] = alpha * gravityEstimate[0] + (1f - alpha) * event.values[0]
                    gravityEstimate[1] = alpha * gravityEstimate[1] + (1f - alpha) * event.values[1]
                    gravityEstimate[2] = alpha * gravityEstimate[2] + (1f - alpha) * event.values[2]
                    processLinearAccelForStep(
                        event.values[0] - gravityEstimate[0],
                        event.values[1] - gravityEstimate[1],
                        event.values[2] - gravityEstimate[2]
                    )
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
                    triggerPhysicalStep(strideM = 0.72f * stepStrideScale.coerceIn(0.4f, 1.8f))
                }
            }
        }
    }

    private fun processLinearAccelForStep(lx: Float, ly: Float, lz: Float) {
        if (!pdrEnabled) return

        // Transform device-space linear acceleration into TRUE world ENU horizontal space (East, North)
        val worldEast: Float
        val worldNorth: Float
        synchronized(lock) {
            worldEast = lastWorldMatrix[0] * lx + lastWorldMatrix[1] * ly + lastWorldMatrix[2] * lz
            worldNorth = lastWorldMatrix[4] * lx + lastWorldMatrix[5] * ly + lastWorldMatrix[6] * lz
            smoothEastAcc += (worldEast - smoothEastAcc) * 0.45f
            smoothNorthAcc += (worldNorth - smoothNorthAcc) * 0.45f
        }

        val mag = sqrt(lx * lx + ly * ly + lz * lz)
        accelHpMag += (mag - accelHpMag) * 0.34f
        val now = System.currentTimeMillis()
        // Sensitivity scales threshold cleanly (higher sensitivity = detects softer indoor footsteps)
        val threshold = (2.25f / stepSensitivity.coerceIn(0.5f, 1.8f)).coerceIn(1.1f, 3.8f)

        if (accelHpMag > threshold && !stepWaveArmed) {
            stepWaveArmed = true
            lastMotionMag = accelHpMag
            peakWorldEast = smoothEastAcc
            peakWorldNorth = smoothNorthAcc
        } else if (stepWaveArmed) {
            if (accelHpMag > lastMotionMag) {
                lastMotionMag = accelHpMag
                peakWorldEast = smoothEastAcc
                peakWorldNorth = smoothNorthAcc
            } else if (accelHpMag < threshold * 0.56f) {
                stepWaveArmed = false
                if (stepDetectorSensor == null && now - lastStepMs > 320L) {
                    val stride = ((0.58f + (lastMotionMag - threshold) * 0.09f) * stepStrideScale).coerceIn(0.35f, 1.65f)
                    triggerPhysicalStep(stride)
                }
            }
        }
    }

    private fun triggerPhysicalStep(strideM: Float) {
        val now = System.currentTimeMillis()
        val dtSec = if (lastStepMs > 0L) ((now - lastStepMs) / 1000f).coerceIn(0.26f, 3.0f) else 0.6f
        if (now - lastStepMs < 260L) return
        lastStepMs = now
        val speed = (strideM / dtSec).coerceIn(0.4f, 4.8f)

        val dx: Float
        val dz: Float
        val dirLabel: String
        synchronized(lock) {
            pdrStepCount++
            lastKnownSpeedMps = speed
            headBobAmp = (headBobAmp + 0.055f).coerceAtMost(0.068f)

            // Determine 4-way movement direction relative to live camera facing vector!
            val fwdX = sin(smoothYaw)
            val fwdZ = -cos(smoothYaw)
            val rightX = cos(smoothYaw)
            val rightZ = sin(smoothYaw)

            val hLen = sqrt(peakWorldEast * peakWorldEast + peakWorldNorth * peakWorldNorth)
            if (hLen > 0.75f) {
                // Convert world ENU (East, North) → OpenGL XZ (+X East, -Z North)
                val stepGlX = peakWorldEast / hLen
                val stepGlZ = -peakWorldNorth / hLen
                val fwdDot = stepGlX * fwdX + stepGlZ * fwdZ
                val rightDot = stepGlX * rightX + stepGlZ * rightZ

                // Snap slightly toward clean 4-way walking so indoor stepping feels rock-solid!
                val moveX: Float
                val moveZ: Float
                when {
                    abs(fwdDot) >= abs(rightDot) -> {
                        val sgn = if (fwdDot >= 0f) 1f else -1f
                        moveX = fwdX * sgn
                        moveZ = fwdZ * sgn
                        dirLabel = if (sgn > 0f) "FWD" else "BACK"
                    }
                    else -> {
                        val sgn = if (rightDot >= 0f) 1f else -1f
                        moveX = rightX * sgn
                        moveZ = rightZ * sgn
                        dirLabel = if (sgn > 0f) "RIGHT" else "LEFT"
                    }
                }
                dx = moveX * strideM
                dz = moveZ * strideM
            } else {
                // Pure vertical footstep (e.g., walking straight ahead gently holding phone still)
                dx = fwdX * strideM
                dz = fwdZ * strideM
                dirLabel = "FWD"
            }
            lastMoveDir = dirLabel
            lastMoveDirAtMs = now
            peakWorldEast = 0f
            peakWorldNorth = 0f
        }
        onStepDetected?.invoke(dx, dz, strideM, speed, dirLabel)
    }

    private fun applyRotationMatrix(mat: FloatArray, label: String) {
        // Rear camera optical axis is always (0, 0, -1) in device coords.
        val fwdEast = -mat[2]
        val fwdNorth = -mat[6]
        val fwdUp = -mat[10]

        val glFx = fwdEast
        val glFy = fwdUp.coerceIn(-0.998f, 0.998f)
        val glFz = -fwdNorth

        // Turning phone RIGHT increases fwdEast (+X) → atan2(glFx, -glFz) increases → turns RIGHT 1:1!
        val rawYaw = atan2(glFx.toDouble(), (-glFz).toDouble()).toFloat()
        val rawPitch = asin(glFy.toDouble()).toFloat()
        val trueCompass = ((Math.toDegrees(rawYaw.toDouble()).toFloat()) + 360f) % 360f

        val rot = currentDisplayRotation()
        val (upDevX, upDevY) = when (rot) {
            Surface.ROTATION_90 -> Pair(1f, 0f)
            Surface.ROTATION_270 -> Pair(-1f, 0f)
            Surface.ROTATION_180 -> Pair(0f, -1f)
            else -> Pair(0f, 1f)
        }
        val upEast = mat[0] * upDevX + mat[1] * upDevY
        val upNorth = mat[4] * upDevX + mat[5] * upDevY
        val upZ = mat[8] * upDevX + mat[9] * upDevY
        val sideComp = (upEast * (-fwdNorth) - upNorth * fwdEast)
        val rawRoll = atan2(sideComp.toDouble(), upZ.toDouble()).toFloat() * 0.14f

        synchronized(lock) {
            System.arraycopy(mat, 0, lastWorldMatrix, 0, 16)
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
        val yawTrimRad = Math.toRadians(cameraYawTrimDeg.toDouble()).toFloat()

        synchronized(lock) {
            val relYaw = wrapAngleRad(sensorYawRad - yawOffsetRad)
            val effSens = if (trueArLock) 1.0f else gyroSensitivity
            val gyroYaw = if (gyroEnabled && hasSensorSample) relYaw * effSens else 0f
            val gyroPitch = if (gyroEnabled && hasSensorSample) {
                sensorPitchRad * effSens * (if (invertY) -1f else 1f)
            } else 0f

            targetYaw = gyroYaw + yawTrimRad + touchYawRad
            targetPitch = (gyroPitch + touchPitchRad).coerceIn(-1.28f, 1.28f)
            targetRoll = if (gyroEnabled && hasSensorSample) sensorRollRad else 0f

            if (!initializedSmooth) {
                smoothYaw = targetYaw
                smoothPitch = targetPitch
                smoothRoll = targetRoll
                initializedSmooth = true
            } else {
                // Configurable smoothing blended with velocity-adaptive snap (1:1 instant on real flicks!)
                val baseAlpha = (1.0f - gyroSmoothing.coerceIn(0f, 0.88f) * 0.72f).coerceIn(0.22f, 0.92f)
                val yawDelta = abs(wrapAngleRad(targetYaw - smoothYaw))
                val pitchDelta = abs(targetPitch - smoothPitch)
                val yawAlpha = (baseAlpha + yawDelta * 1.6f).coerceIn(0.22f, 0.96f)
                val pitchAlpha = (baseAlpha + pitchDelta * 1.6f).coerceIn(0.22f, 0.96f)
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
