package com.example.ar

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.model.EnvironmentMode
import com.example.model.EnvironmentProfile
import kotlin.math.abs

/**
 * Real-world Environment Adaptation Engine.
 * Fuses CameraX YUV_420_888 ImageAnalysis (at ~6 Hz on a background thread) with the hardware
 * ambient light sensor (Sensor.TYPE_LIGHT) to measure:
 *  - Scene brightness & lux
 *  - Dominant environment color tint (warm indoor / cool outdoor / neon dark / dusk)
 *  - 3-sector obstacle/clutter density (LEFT, CENTER, RIGHT) via spatial luminance gradients
 *  - Frame-to-frame motion energy
 *
 * Output feeds directly into BOTH the OpenGL ES 3.0 lighting/fog shader AND DroneAiEngine steering.
 */
class EnvironmentAdapter(context: Context) : SensorEventListener, ImageAnalysis.Analyzer {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val lightSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)

    @Volatile
    var profile: EnvironmentProfile = EnvironmentProfile()
        private set

    private var lastAnalyzeMs = 0L
    private var hardwareLux = -1f
    private var prevLumaSample = IntArray(0)

    // Smoothed internal state
    private var sBrightness = 0.28f
    private var sTintR = 0.56f
    private var sTintG = 0.74f
    private var sTintB = 1.0f
    private var sObsL = 0.15f
    private var sObsC = 0.15f
    private var sObsR = 0.15f
    private var sMotion = 0f

    fun start() {
        lightSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_LIGHT) {
            hardwareLux = event.values[0].coerceAtLeast(0f)
            // Update brightness immediately when camera isn't active
            if (!profile.isCameraSampled) {
                val normLux = (kotlin.math.log10((hardwareLux + 1f).toDouble()) / 3.6).toFloat().coerceIn(0f, 1f)
                sBrightness += (normLux - sBrightness) * 0.25f
                publishProfile(cameraSampled = false)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun analyze(image: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastAnalyzeMs < 150L) return // ~6.6 Hz lightweight sampling
            lastAnalyzeMs = now

            val planes = image.planes
            if (planes.isEmpty()) return

            val yPlane = planes[0]
            val yBuf = yPlane.buffer
            val yRowStride = yPlane.rowStride
            val yPixelStride = yPlane.pixelStride
            val w = image.width
            val h = image.height
            if (w < 16 || h < 16) return

            // Sample an 18 x 12 grid across the frame for fast zero-GC analysis
            val cols = 18
            val rows = 12
            val totalSamples = cols * rows
            if (prevLumaSample.size != totalSamples) {
                prevLumaSample = IntArray(totalSamples)
            }

            var sumY = 0f
            var motionSum = 0f
            var gradL = 0f; var gradC = 0f; var gradR = 0f
            var cntL = 0; var cntC = 0; var cntR = 0

            val sampleGrid = IntArray(totalSamples)
            var idx = 0
            for (r in 0 until rows) {
                val py = ((r + 0.5f) / rows * h).toInt().coerceIn(0, h - 1)
                for (c in 0 until cols) {
                    val px = ((c + 0.5f) / cols * w).toInt().coerceIn(0, w - 1)
                    val offset = py * yRowStride + px * yPixelStride
                    val luma = if (offset in 0 until yBuf.limit()) (yBuf.get(offset).toInt() and 0xFF) else 0
                    sampleGrid[idx] = luma
                    sumY += luma

                    val prev = prevLumaSample[idx]
                    if (prev > 0) motionSum += abs(luma - prev)

                    if (c > 0) {
                        val edgeX = abs(luma - sampleGrid[idx - 1]).toFloat()
                        val third = c * 3 / cols
                        when (third) {
                            0 -> { gradL += edgeX; cntL++ }
                            1 -> { gradC += edgeX; cntC++ }
                            else -> { gradR += edgeX; cntR++ }
                        }
                    }
                    if (r > 0) {
                        val edgeY = abs(luma - sampleGrid[idx - cols]).toFloat()
                        val third = c * 3 / cols
                        when (third) {
                            0 -> { gradL += edgeY * 0.65f }
                            1 -> { gradC += edgeY * 0.65f }
                            else -> { gradR += edgeY * 0.65f }
                        }
                    }
                    prevLumaSample[idx] = luma
                    idx++
                }
            }

            val avgLuma = (sumY / totalSamples) / 255f
            val luxNorm = if (hardwareLux >= 0f) {
                (kotlin.math.log10((hardwareLux + 1f).toDouble()) / 3.6).toFloat().coerceIn(0f, 1f)
            } else avgLuma
            val fusedBright = (avgLuma * 0.72f + luxNorm * 0.28f).coerceIn(0f, 1f)

            // Sample chrominance tint from U/V planes if present
            var rTint = 0.68f
            var gTint = 0.80f
            var bTint = 1.0f
            if (planes.size >= 3) {
                val uPlane = planes[1]
                val vPlane = planes[2]
                val uBuf = uPlane.buffer
                val vBuf = vPlane.buffer
                val uw = w / 2
                val uh = h / 2
                var uSum = 0f
                var vSum = 0f
                var cCount = 0
                for (r in 0 until 6) {
                    val py = ((r + 0.5f) / 6f * uh).toInt().coerceIn(0, uh - 1)
                    for (c in 0 until 6) {
                        val px = ((c + 0.5f) / 6f * uw).toInt().coerceIn(0, uw - 1)
                        val uOff = py * uPlane.rowStride + px * uPlane.pixelStride
                        val vOff = py * vPlane.rowStride + px * vPlane.pixelStride
                        if (uOff in 0 until uBuf.limit() && vOff in 0 until vBuf.limit()) {
                            uSum += (uBuf.get(uOff).toInt() and 0xFF) - 128f
                            vSum += (vBuf.get(vOff).toInt() and 0xFF) - 128f
                            cCount++
                        }
                    }
                }
                if (cCount > 0) {
                    val uAvg = (uSum / cCount) / 128f // blue bias
                    val vAvg = (vSum / cCount) / 128f // red bias
                    rTint = (0.78f + vAvg * 0.55f).coerceIn(0.35f, 1.0f)
                    bTint = (0.82f + uAvg * 0.55f).coerceIn(0.35f, 1.0f)
                    gTint = (0.82f - (uAvg + vAvg) * 0.18f).coerceIn(0.42f, 1.0f)
                }
            }

            // Edge/clutter density normalized 0..1 (higher = closer wall, furniture, or textured obstacle)
            val obsL = if (cntL > 0) ((gradL / cntL) / 48f).coerceIn(0.05f, 1f) else 0.15f
            val obsC = if (cntC > 0) ((gradC / cntC) / 48f).coerceIn(0.05f, 1f) else 0.15f
            val obsR = if (cntR > 0) ((gradR / cntR) / 48f).coerceIn(0.05f, 1f) else 0.15f
            val mot = ((motionSum / totalSamples) / 38f).coerceIn(0f, 1f)

            // Smooth exponential filter so lighting transitions smoothly with zero flicker
            sBrightness += (fusedBright - sBrightness) * 0.22f
            sTintR += (rTint - sTintR) * 0.18f
            sTintG += (gTint - sTintG) * 0.18f
            sTintB += (bTint - sTintB) * 0.18f
            sObsL += (obsL - sObsL) * 0.28f
            sObsC += (obsC - sObsC) * 0.28f
            sObsR += (obsR - sObsR) * 0.28f
            sMotion += (mot - sMotion) * 0.30f

            publishProfile(cameraSampled = true)
        } catch (_: Throwable) {
            // Never crash camera pipeline
        } finally {
            image.close()
        }
    }

    private fun publishProfile(cameraSampled: Boolean) {
        val contrastDiff = abs(sObsC - (sObsL + sObsR) * 0.5f)
        val mode = when {
            sBrightness < 0.24f -> EnvironmentMode.DARK_NEON
            sBrightness > 0.62f -> EnvironmentMode.DAYLIGHT
            contrastDiff > 0.22f -> EnvironmentMode.HIGH_CONTRAST
            else -> EnvironmentMode.INDOOR_AMBIENT
        }
        profile = EnvironmentProfile(
            mode = mode,
            brightness = sBrightness,
            lux = hardwareLux,
            lightTintR = sTintR,
            lightTintG = sTintG,
            lightTintB = sTintB,
            obstacleLeft = sObsL,
            obstacleCenter = sObsC,
            obstacleRight = sObsR,
            motionEnergy = sMotion,
            isCameraSampled = cameraSampled
        )
    }
}
