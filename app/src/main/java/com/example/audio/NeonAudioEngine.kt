package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.model.AudioPackStyle
import com.example.model.HitSoundStyle
import com.example.model.LootType
import com.example.model.WeaponId
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-dependency procedural PCM synthesizer giving every one of the 9 weapons
 * an unmistakable signature sound (mechanical snaps, pump racks, rotary whine,
 * railgun cracks, plasma resonance, burst chimes, and Tesla arcs).
 */
class NeonAudioEngine {
    private val sampleRate = 22050
    private val pool = Executors.newCachedThreadPool()

    @Volatile
    var muted: Boolean = false

    @Volatile
    var volume: Float = 0.85f

    @Volatile
    var audioPack: AudioPackStyle = AudioPackStyle.TACTICAL

    private fun playSamples(samples: ShortArray) {
        if (muted || volume <= 0.01f) return
        pool.execute {
            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples.size * 2)
                    .build()
                track.write(samples, 0, samples.size)
                track.setVolume(volume.coerceIn(0f, 1f))
                track.play()
                Thread.sleep(((samples.size * 1000L) / sampleRate) + 40L)
                track.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun synth(durationSec: Float, generator: (t: Float, n: Int) -> Float): ShortArray {
        val count = (durationSec * sampleRate).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toFloat() / sampleRate
            val v = generator(t, i).coerceIn(-1f, 1f)
            out[i] = (v * Short.MAX_VALUE * 0.78f).toInt().toShort()
        }
        return out
    }

    fun playFire(weapon: WeaponId, pack: AudioPackStyle = audioPack) {
        val pitchScale = when (pack) {
            AudioPackStyle.TACTICAL -> 1.0f
            AudioPackStyle.SCIFI_SYNTH -> 1.24f
            AudioPackStyle.ARCADE_RETRO -> 1.48f
            AudioPackStyle.SILENCED_OPS -> 0.78f
        }
        val noiseScale = when (pack) {
            AudioPackStyle.TACTICAL -> 1.0f
            AudioPackStyle.SCIFI_SYNTH -> 0.42f
            AudioPackStyle.ARCADE_RETRO -> 0.25f
            AudioPackStyle.SILENCED_OPS -> 1.25f
        }
        val raw = when (weapon) {
            // MX-9 Tactical Pistol: crisp supersonic snap + tight slide click
            WeaponId.PULSE_BLASTER -> synth(0.16f) { t, _ ->
                val f = (540f * exp(-t * 22f) + 95f) * pitchScale
                val punch = sin(2.0 * PI * f * t).toFloat() * exp(-t * 26f)
                val snap = (Random.nextFloat() * 2f - 1f) * exp(-t * 36f) * 0.65f * noiseScale
                val slide = if (t in 0.08f..0.11f) sin(2.0 * PI * 1450f * pitchScale * t).toFloat() * 0.22f else 0f
                shapePack(punch * 0.68f + snap + slide, t, f, pack)
            }
            // Viper-45 Vector SMG: ultra-tight brrrt chirp + snappy hiss
            WeaponId.VIPER_SMG -> synth(0.085f) { t, _ ->
                val f = (360f * exp(-t * 28f) + 125f) * pitchScale
                val sq = if (sin(2.0 * PI * f * t) > 0) 0.42f else -0.42f
                val crack = (Random.nextFloat() * 2f - 1f) * exp(-t * 40f) * 0.52f * noiseScale
                shapePack(sq * exp(-t * 30f) + crack, t, f, pack)
            }
            // Breacher-12 Shotgun: thunderous low-end boom + mechanical cha-chunk pump rack
            WeaponId.BREACHER_SHOTGUN -> synth(0.46f) { t, _ ->
                val f = (145f * exp(-t * 7.5f) + 32f) * pitchScale
                val boom = sin(2.0 * PI * f * t).toFloat() * exp(-t * 8.5f)
                val blast = (Random.nextFloat() * 2f - 1f) * exp(-t * 8.0f) * 0.85f * noiseScale
                val pumpBack = if (t in 0.22f..0.28f) (Random.nextFloat() * 2f - 1f) * 0.32f * sin(PI * (t - 0.22f) / 0.06f).toFloat() else 0f
                val pumpFwd = if (t in 0.32f..0.39f) (sin(2.0 * PI * 680f * t).toFloat() * 0.2f + (Random.nextFloat() * 2f - 1f) * 0.38f) * sin(PI * (t - 0.32f) / 0.07f).toFloat() else 0f
                shapePack(boom * 0.72f + blast + pumpBack + pumpFwd, t, f, pack)
            }
            // MK-18 Rail Carbine: punchy military rifle bark + metallic bolt ping
            WeaponId.MK18_CARBINE -> synth(0.18f) { t, _ ->
                val f = (220f * exp(-t * 16f) + 52f) * pitchScale
                val thump = sin(2.0 * PI * f * t).toFloat() * exp(-t * 19f)
                val crack = (Random.nextFloat() * 2f - 1f) * exp(-t * 22f) * 0.75f * noiseScale
                val railPing = sin(2.0 * PI * (1280f * pitchScale * exp(-t * 14f)) * t).toFloat() * exp(-t * 26f) * 0.22f
                shapePack(thump * 0.65f + crack + railPing, t, f, pack)
            }
            // Lancer-88 Rail Sniper: electromagnetic charge whip + thunder crack + bolt cycle
            WeaponId.LANCER_SNIPER -> synth(0.56f) { t, _ ->
                val whine = if (t < 0.055f) sin(2.0 * PI * (480f + t * 24000f) * pitchScale * t).toFloat() * 0.5f else 0f
                val f = (1850f * exp(-t * 11f) + 46f) * pitchScale
                val crack = sin(2.0 * PI * f * t).toFloat() * exp(-t * 7.5f)
                val thunder = (Random.nextFloat() * 2f - 1f) * exp(-t * 6.5f) * 0.75f * noiseScale
                val bolt = if (t in 0.36f..0.46f) sin(2.0 * PI * 920f * t).toFloat() * exp(-(t - 0.36f) * 28f) * 0.28f else 0f
                shapePack(whine + crack * 0.62f + thunder + bolt, t, f, pack)
            }
            // Hydra-6 Rotary Cannon: heavy gatling thump + spinning motor buzz
            WeaponId.HYDRA_CANNON -> synth(0.11f) { t, _ ->
                val f = (195f * exp(-t * 15f) + 64f) * pitchScale
                val motor = sin(2.0 * PI * 285f * pitchScale * t).toFloat() * 0.25f * exp(-t * 12f)
                val saw = ((f * t) % 1f) * 2f - 1f
                val punch = sin(2.0 * PI * f * t).toFloat() * exp(-t * 24f)
                shapePack(saw * exp(-t * 24f) * 0.42f + punch * 0.5f + motor + (Random.nextFloat() * 2f - 1f) * exp(-t * 28f) * 0.4f * noiseScale, t, f, pack)
            }
            // Aether-X Plasma Rifle: harmonic alien plasma throb & descending shimmer
            WeaponId.AETHER_PLASMA -> synth(0.22f) { t, _ ->
                val f = (1040f * exp(-t * 9.5f) + 185f) * pitchScale
                val mod = sin(2.0 * PI * 78f * t) * 1.9f
                val plasma = sin(2.0 * PI * f * t + mod).toFloat() * exp(-t * 12.5f)
                val air = (Random.nextFloat() * 2f - 1f) * exp(-t * 22f) * 0.22f * noiseScale
                shapePack(plasma * 0.78f + air, t, f, pack)
            }
            // Chrono-7 Pulse DMR: crystalline futuristic laser-carbine chime + crisp transient
            WeaponId.CHRONO_DMR -> synth(0.13f) { t, _ ->
                val f = (1320f * exp(-t * 15f) + 260f) * pitchScale
                val harmonic = sin(2.0 * PI * f * t).toFloat() * 0.55f + sin(2.0 * PI * f * 1.5 * t).toFloat() * 0.28f
                val snap = (Random.nextFloat() * 2f - 1f) * exp(-t * 45f) * 0.38f * noiseScale
                shapePack(harmonic * exp(-t * 19f) + snap, t, f, pack)
            }
            // Nova-V Arc Cannon: violent high-voltage Tesla crackle & bass discharge
            WeaponId.NOVA_ARC -> synth(0.34f) { t, _ ->
                val f = (480f + sin(2.0 * PI * 92f * t).toFloat() * 340f) * pitchScale
                val arc = sin(2.0 * PI * f * t).toFloat() * exp(-t * 8.2f)
                val sub = sin(2.0 * PI * (120f * exp(-t * 11f)) * t).toFloat() * exp(-t * 10f) * 0.5f
                val gate = if (sin(t * 260f) > 0.1f) 0.7f else 0.08f
                val crackle = (Random.nextFloat() * 2f - 1f) * gate * exp(-t * 7.5f) * noiseScale
                shapePack(arc * 0.52f + sub + crackle, t, f, pack)
            }
        }
        playSamples(raw)
    }

    private fun shapePack(base: Float, t: Float, f: Float, pack: AudioPackStyle): Float {
        return when (pack) {
            AudioPackStyle.TACTICAL -> base.coerceIn(-1f, 1f)
            AudioPackStyle.SCIFI_SYNTH -> {
                val shimmer = sin(2.0 * PI * (f * 1.5f) * t).toFloat() * exp(-t * 14f) * 0.26f
                (base * 0.85f + shimmer).coerceIn(-1f, 1f)
            }
            AudioPackStyle.ARCADE_RETRO -> {
                // Crisp stepped bit-crushed chiptune punch
                val crushed = ((base * 5f).toInt()) / 5f
                crushed.coerceIn(-1f, 1f)
            }
            AudioPackStyle.SILENCED_OPS -> {
                // Tight damped pneumatic puff
                (base * exp(-t * 12f) * 0.72f).coerceIn(-1f, 1f)
            }
        }
    }

    fun playHitmarker(isHeadshot: Boolean, style: HitSoundStyle) {
        val samples = synth(if (isHeadshot) 0.18f else 0.08f) { t, _ ->
            if (isHeadshot) {
                when (style) {
                    HitSoundStyle.ARCADE -> (if (t < 0.07f) 1046f else 1760f).let { f ->
                        if (sin(2 * PI * f * t) > 0) 0.45f else -0.45f
                    } * exp(-t * 14f)
                    HitSoundStyle.HEAVY -> (sin(2 * PI * 1480f * t).toFloat() * 0.5f +
                        sin(2 * PI * 2220f * t).toFloat() * 0.4f) * exp(-t * 14f)
                    HitSoundStyle.CRISP -> (sin(2 * PI * 1980f * t).toFloat() * 0.55f +
                        sin(2 * PI * 2640f * t).toFloat() * 0.35f) * exp(-t * 16f)
                }
            } else {
                val freq = when (style) {
                    HitSoundStyle.ARCADE -> 880f
                    HitSoundStyle.HEAVY -> 340f
                    HitSoundStyle.CRISP -> 1120f
                }
                sin(2 * PI * freq * t).toFloat() * exp(-t * 32f) * 0.5f
            }
        }
        playSamples(samples)
    }

    fun playShieldBreak() {
        playSamples(synth(0.28f) { t, _ ->
            val glass = (Random.nextFloat() * 2f - 1f) * exp(-t * 11f) * 0.55f
            val sweep = sin(2.0 * PI * (1800f * exp(-t * 6f)) * t).toFloat() * exp(-t * 9f) * 0.45f
            glass + sweep
        })
    }

    fun playElimination(streak: Int) {
        val boost = (1f + (streak - 1).coerceAtLeast(0) * 0.07f).coerceAtMost(1.38f)
        playSamples(synth(0.38f) { t, _ ->
            val freq = when {
                t < 0.09f -> 523.25f * boost
                t < 0.18f -> 659.25f * boost
                else -> 1046.5f * boost
            }
            sin(2.0 * PI * freq * t).toFloat() * exp(-((t % 0.09f) * 11f)) * 0.5f
        })
    }

    fun playReload(weapon: WeaponId = WeaponId.PULSE_BLASTER) {
        val pitch = when (weapon) {
            WeaponId.LANCER_SNIPER -> 0.72f
            WeaponId.HYDRA_CANNON -> 0.65f
            WeaponId.AETHER_PLASMA, WeaponId.CHRONO_DMR, WeaponId.NOVA_ARC -> 1.38f
            WeaponId.BREACHER_SHOTGUN -> 0.8f
            else -> 1.0f
        }
        playSamples(synth(0.46f) { t, _ ->
            when {
                t < 0.08f -> sin(2 * PI * 420f * pitch * t).toFloat() * exp(-t * 30f) * 0.35f
                t in 0.16f..0.31f -> sin(2 * PI * (260f + (t - 0.16f) * 2600f) * pitch * t).toFloat() * 0.28f
                t > 0.34f -> sin(2 * PI * 920f * pitch * t).toFloat() * exp(-(t - 0.34f) * 24f) * 0.46f
                else -> 0f
            }
        })
    }

    fun playLootPickup(type: LootType) {
        val notes = if (type.isWeapon || type == LootType.AIRDROP) {
            floatArrayOf(440f, 554.37f, 659.25f, 880f, 1108.73f)
        } else {
            floatArrayOf(523.25f, 659.25f, 987.77f)
        }
        val step = 0.065f
        playSamples(synth(notes.size * step + 0.12f) { t, _ ->
            val idx = (t / step).toInt().coerceAtMost(notes.lastIndex)
            val localT = t - idx * step
            sin(2 * PI * notes[idx] * t).toFloat() * exp(-localT * 12f) * 0.48f
        })
    }

    fun playDamageTaken() {
        playSamples(synth(0.20f) { t, _ ->
            val f = 145f * exp(-t * 8f) + 46f
            sin(2 * PI * f * t).toFloat() * exp(-t * 14f) * 0.65f +
                (Random.nextFloat() * 2f - 1f) * exp(-t * 18f) * 0.35f
        })
    }

    fun playEmpPulse() {
        playSamples(synth(0.65f) { t, _ ->
            val f = 580f * exp(-t * 4.5f) + 36f
            sin(2 * PI * f * t).toFloat() * exp(-t * 3.8f) * 0.7f +
                (Random.nextFloat() * 2f - 1f) * exp(-t * 6f) * 0.25f
        })
    }

    fun playDash() {
        playSamples(synth(0.20f) { t, _ ->
            val whoosh = (Random.nextFloat() * 2f - 1f) * sin(PI * (t / 0.2f)).toFloat() * 0.42f
            val rise = sin(2 * PI * (280f + t * 2200f) * t).toFloat() * exp(-t * 10f) * 0.22f
            whoosh + rise
        })
    }

    fun playSpikeBeep(urgency: Float) {
        val freq = 920f + urgency * 760f
        playSamples(synth(0.09f) { t, _ ->
            sin(2 * PI * freq * t).toFloat() * exp(-t * 18f) * 0.48f
        })
    }

    fun playSpikePlanted() {
        playSamples(synth(0.45f) { t, _ ->
            val f = if (t < 0.14f) 330f else if (t < 0.28f) 495f else 660f
            sin(2 * PI * f * t).toFloat() * exp(-((t % 0.14f) * 8f)) * 0.55f
        })
    }

    fun playCountdown(isGo: Boolean) {
        playSamples(synth(if (isGo) 0.35f else 0.14f) { t, _ ->
            if (isGo) {
                (sin(2 * PI * 880f * t).toFloat() + sin(2 * PI * 1318.5f * t).toFloat()) * 0.35f * exp(-t * 5f)
            } else {
                sin(2 * PI * 440f * t).toFloat() * 0.42f * exp(-t * 14f)
            }
        })
    }

    fun playVictory() {
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f)
        playSamples(synth(0.7f) { t, _ ->
            val idx = (t / 0.11f).toInt().coerceAtMost(notes.lastIndex)
            sin(2 * PI * notes[idx] * t).toFloat() * exp(-(t - idx * 0.11f).coerceAtLeast(0f) * 4.5f) * 0.48f
        })
    }

    fun playEmptyClick() {
        playSamples(synth(0.05f) { t, _ ->
            sin(2 * PI * 320f * t).toFloat() * exp(-t * 55f) * 0.35f
        })
    }

    fun playOverheat() {
        playSamples(synth(0.4f) { t, _ ->
            val hiss = (Random.nextFloat() * 2f - 1f) * exp(-t * 4.5f) * 0.35f
            val down = sin(2 * PI * (1200f * 0.5f.pow(t * 6f)) * t).toFloat() * exp(-t * 5f) * 0.3f
            hiss + down
        })
    }
}
