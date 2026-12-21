package com.example.engine

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ar.NeonArRenderer
import com.example.ar.RenderSceneSnapshot
import com.example.audio.NeonAudioEngine
import com.example.model.ArenaMapId
import com.example.model.ArenaSector
import com.example.model.AudioPackStyle
import com.example.model.CareerStats
import com.example.model.CoverPillar
import com.example.model.CrosshairStyle
import com.example.model.DroneAiState
import com.example.model.EnemyProjectile
import com.example.model.EnemyType
import com.example.model.EnvironmentProfile
import com.example.model.FireButtonStyle
import com.example.model.FloatingHit
import com.example.model.GameMode
import com.example.model.GameSettings
import com.example.model.GameUiState
import com.example.model.GeoMath
import com.example.model.GroundPickup
import com.example.model.HitSoundStyle
import com.example.model.HitZone
import com.example.model.JoystickStyle
import com.example.model.KillFeedEntry
import com.example.model.LootType
import com.example.model.MovementMode
import com.example.model.OrientationMode
import com.example.model.ScopeReticleStyle
import com.example.model.ScoreboardRow
import com.example.model.ScreenPhase
import com.example.model.SpikeSite
import com.example.model.SpikeState
import com.example.model.TargetEntity
import com.example.model.TeamId
import com.example.model.Vec3
import com.example.model.WeaponAnimStyle
import com.example.model.WeaponId
import com.example.model.defaultAmmoMap
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("neon_strike_go_prefs", Context.MODE_PRIVATE)
    val audio = NeonAudioEngine()
    private val droneAi = DroneAiEngine()

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (application.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        application.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val _uiState = MutableStateFlow(
        GameUiState(
            settings = loadSettings(),
            careerStats = loadCareerStats()
        )
    )
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    @Volatile var rendererRef: NeonArRenderer? = null
    @Volatile var onOrientationChanged: ((OrientationMode) -> Unit)? = null
    @Volatile var onRecenterRequested: (() -> Unit)? = null

    private var simJob: Job? = null
    private var autoFireJob: Job? = null
    private var reloadJob: Job? = null
    private var burstJob: Job? = null
    private var lastFireMs = 0L
    private var hitSeq = 1L
    private var feedSeq = 1L
    private var lastToastSeqSeen = -1L
    private var lastToastShownAtMs = 0L
    private var lastCountdownBeep = -1
    private var lastSpikeBeepAt = 0f
    private var buyTimerInternal = 0f
    private var nextAirdropSec = 36f
    private var totalShotsFired = 0
    private var bossSwarmSpawned = false

    private var playerX = 0f
    private var playerZ = 5.5f
    private var prevPlayerX = 0f
    private var prevPlayerZ = 5.5f
    private var playerVelX = 0f
    private var playerVelZ = 0f

    private var dmgBoostUntilMs = 0L
    private var spdBoostUntilMs = 0L
    private var dashReadyAtMs = 0L
    private var invulnUntilMs = 0L
    private var holdingSpikeAction = false
    private var spikeHoldProgress = 0f
    private var latestEnvProfile = EnvironmentProfile()
    private var hydraSpoolInternal = 0f
    private var lastAutoFireLockMs = 0L
    private var isHoldingFire = false
    private var lastStepDirAtMs = 0L

    private val worldTargets = ArrayList<TargetEntity>()
    private val worldPickups = ArrayList<GroundPickup>()
    private val worldProjectiles = ArrayList<EnemyProjectile>()
    private var worldSites: List<SpikeSite> = emptyList()
    private var worldSectors: List<ArenaSector> = emptyList()
    private var worldPillars: List<CoverPillar> = emptyList()

    private val droneCallbacks = DroneAiEngine.TickCallbacks(
        onSpawnProjectile = { proj -> worldProjectiles.add(proj) },
        onEmitSmoke = { x, y, z, isSpark -> rendererRef?.emitSmokeOrSpark(x, y, z, isSpark) },
        onDroneEvade = { x, y, z -> rendererRef?.emitEvadeRing(x, y, z) }
    )

    init {
        audio.volume = _uiState.value.settings.masterVolume
        audio.audioPack = _uiState.value.settings.audioPackStyle
        worldSites = sitesForMap(_uiState.value.selectedMap)
        worldSectors = sectorsForMap(_uiState.value.selectedMap)
        worldPillars = pillarsForMap(_uiState.value.selectedMap)
        startSimLoop()
    }

    override fun onCleared() {
        simJob?.cancel()
        autoFireJob?.cancel()
        reloadJob?.cancel()
        burstJob?.cancel()
        super.onCleared()
    }

    private fun vibrate(ms: Long) {
        if (!_uiState.value.settings.hapticsEnabled) return
        val v = vibrator ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        }
    }

    private fun showToast(text: String, colorHex: Long = 0xFF22D3EE) {
        val seq = hitSeq++
        _uiState.update { it.copy(toastText = text, toastColorHex = colorHex, toastSeq = seq) }
    }

    private fun addKillFeed(killer: String, kTeam: TeamId, victim: String, vTeam: TeamId, weaponShort: String, hs: Boolean) {
        val entry = KillFeedEntry(feedSeq++, killer, kTeam, victim, vTeam, weaponShort, hs)
        _uiState.update { it.copy(killFeed = (listOf(entry) + it.killFeed).take(4)) }
    }

    private fun startSimLoop() {
        simJob?.cancel()
        simJob = viewModelScope.launch {
            var lastMs = System.currentTimeMillis()
            while (true) {
                delay(33L) // ~30Hz simulation tick
                val nowMs = System.currentTimeMillis()
                val dt = ((nowMs - lastMs) / 1000f).coerceIn(0.005f, 0.08f)
                lastMs = nowMs
                tickSimulation(dt, nowMs)
            }
        }
    }

    private fun tickSimulation(dt: Float, nowMs: Long) {
        val st = _uiState.value
        val aim = rendererRef?.lastAimLock
        val aimId = rendererRef?.lastAimId
        val aimHp = rendererRef?.lastAimHpPct ?: 0f
        val liveHeading = rendererRef?.currentHeadingDeg ?: st.headingDeg
        val livePitch = rendererRef?.currentPitchDeg ?: st.pitchDeg
        val qualityTier = rendererRef?.currentQualityTier ?: st.qualityTier
        val fpsEst = rendererRef?.currentFps ?: st.fpsEstimate

        // Estimate player real-world velocity for drone predictive aiming
        val rawVx = (playerX - prevPlayerX) / dt
        val rawVz = (playerZ - prevPlayerZ) / dt
        playerVelX += (rawVx - playerVelX) * 0.25f
        playerVelZ += (rawVz - playerVelZ) * 0.25f
        prevPlayerX = playerX
        prevPlayerZ = playerZ

        var newHeat = st.heatLevel
        var newOverheated = st.overheated
        if (newHeat > 0f) {
            val coolRate = if (newOverheated) 0.42f else 0.28f
            newHeat = (newHeat - dt * coolRate).coerceAtLeast(0f)
            if (newOverheated && newHeat <= 0.15f) newOverheated = false
        }
        val nowFloating = st.floatingHits.filter { nowMs - it.createdAtMs < 950L }
        val newShake = (st.shakeStrength - dt * 4.5f).coerceAtLeast(0f)

        if (st.toastText != null) {
            if (st.toastSeq != lastToastSeqSeen) {
                lastToastSeqSeen = st.toastSeq
                lastToastShownAtMs = nowMs
            } else if (nowMs - lastToastShownAtMs >= 2400L) {
                _uiState.update { it.copy(toastText = null) }
            }
        }

        // Smooth Hydra-6 rotary spool spin-up / spin-down
        if (isHoldingFire && st.selectedWeapon == WeaponId.HYDRA_CANNON && st.phase == ScreenPhase.PLAYING) {
            hydraSpoolInternal = (hydraSpoolInternal + dt * 0.85f).coerceAtMost(1f)
        } else {
            hydraSpoolInternal = (hydraSpoolInternal - dt * 0.55f).coerceAtLeast(0f)
        }
        val moveDirText = if (st.lastMoveDirLabel != "IDLE" && nowMs - lastStepDirAtMs > 1400L) "IDLE" else st.lastMoveDirLabel

        when (st.phase) {
            ScreenPhase.COUNTDOWN -> {
                val left = (st.timeLeftSec - dt).coerceAtLeast(0f)
                val cdNum = ceil(left).toInt()
                if (cdNum in 1..3 && cdNum != lastCountdownBeep) {
                    lastCountdownBeep = cdNum
                    audio.playCountdown(false)
                    vibrate(25)
                }
                if (left <= 0f) {
                    audio.playCountdown(true)
                    if (st.mode == GameMode.SPIKE_OPS) {
                        buyTimerInternal = 6f
                        _uiState.update {
                            it.copy(
                                phase = ScreenPhase.BUY_PHASE,
                                buyPhaseLeftSec = 6f,
                                showArmoryInBuy = false,
                                toastText = "ROUND ${it.roundNumber} · BUY PHASE (TAP CART)",
                                toastColorHex = 0xFFFBBF24,
                                toastSeq = hitSeq++
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                phase = ScreenPhase.PLAYING,
                                timeLeftSec = 180f,
                                toastText = "ADAPTIVE DRONES LIVE — ENGAGE!",
                                toastColorHex = 0xFF22D3EE,
                                toastSeq = hitSeq++
                            )
                        }
                    }
                } else {
                    _uiState.update { it.copy(timeLeftSec = left, countdownSec = cdNum.coerceAtLeast(1)) }
                }
            }
            ScreenPhase.BUY_PHASE -> {
                buyTimerInternal = (buyTimerInternal - dt).coerceAtLeast(0f)
                if (buyTimerInternal <= 0f) {
                    audio.playCountdown(true)
                    _uiState.update {
                        it.copy(
                            phase = ScreenPhase.PLAYING,
                            buyPhaseLeftSec = 0f,
                            showArmoryInBuy = false,
                            timeLeftSec = 95f,
                            toastText = "PLANT AT SITE A OR B",
                            toastColorHex = 0xFFF43F5E,
                            toastSeq = hitSeq++
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            buyPhaseLeftSec = buyTimerInternal,
                            headingDeg = liveHeading,
                            pitchDeg = livePitch,
                            envProfile = latestEnvProfile
                        )
                    }
                }
            }
            ScreenPhase.ROUND_END -> {
                val left = (st.timeLeftSec - dt).coerceAtLeast(0f)
                if (left <= 0f) {
                    if (st.redScore >= st.roundsToWin || st.blueScore >= st.roundsToWin) finishMatch()
                    else startNextSpikeRound()
                } else {
                    _uiState.update { it.copy(timeLeftSec = left) }
                }
            }
            ScreenPhase.PLAYING -> {
                tickPlaying(dt, nowMs, newHeat, newOverheated, nowFloating, newShake, aim, aimId, aimHp, liveHeading, livePitch, qualityTier, fpsEst)
            }
            else -> {
                _uiState.update {
                    it.copy(
                        heatLevel = newHeat,
                        overheated = newOverheated,
                        floatingHits = nowFloating,
                        shakeStrength = newShake,
                        headingDeg = liveHeading,
                        pitchDeg = livePitch,
                        envProfile = latestEnvProfile,
                        qualityTier = qualityTier,
                        fpsEstimate = fpsEst,
                        hydraSpoolFrac = hydraSpoolInternal,
                        lastMoveDirLabel = moveDirText
                    )
                }
            }
        }
        pushRenderSnapshot()
    }

    private fun tickPlaying(
        dt: Float,
        nowMs: Long,
        newHeat: Float,
        newOverheated: Boolean,
        nowFloating: List<FloatingHit>,
        newShake: Float,
        aim: Triple<String?, HitZone?, Float>?,
        aimId: String?,
        aimHp: Float,
        liveHeading: Float,
        livePitch: Float,
        qualityTier: com.example.model.QualityTier,
        fpsEst: Int
    ) {
        val st = _uiState.value
        val matchTimeLeft = (st.timeLeftSec - dt).coerceAtLeast(0f)
        var alive = st.alive
        var hp = st.hp
        var shield = st.shield
        var respawnLeft = st.respawnLeftSec

        if (!alive && st.mode != GameMode.SPIKE_OPS) {
            respawnLeft = (respawnLeft - dt).coerceAtLeast(0f)
            if (respawnLeft <= 0f) {
                alive = true
                hp = st.maxHp
                shield = 50
                playerX = 0f
                playerZ = 5.5f
                worldProjectiles.clear()
                showToast("REDEPLOYED", 0xFF4ADE80)
            }
        }

        // Update all units with real DroneAiEngine thrust-vectoring physics + environment steering!
        var anyEnemyAlive = false
        for (t in worldTargets) {
            if (!t.alive) {
                if (st.mode != GameMode.SPIKE_OPS && nowMs >= t.respawnAtMs) {
                    t.alive = true
                    t.hp = t.maxHp
                    t.shield = t.maxShield
                    t.crippled = false
                    t.vx = 0f; t.vy = 0f; t.vz = 0f
                    t.pitchDeg = 0f; t.rollDeg = 0f
                    t.fireCooldownSec = 3.0f + Random.nextFloat() * 2.2f
                    t.telegraphSec = 0f
                }
                continue
            }
            anyEnemyAlive = true
            droneAi.updateUnit(
                t = t,
                allTargets = worldTargets,
                pillars = worldPillars,
                env = latestEnvProfile,
                adaptiveEnvEnabled = st.settings.adaptiveEnvEnabled,
                physicsIntensity = st.settings.dronePhysicsIntensity,
                arenaRadius = st.selectedMap.arenaRadius,
                playerX = playerX,
                playerY = 1.55f,
                playerZ = playerZ,
                playerVelX = playerVelX,
                playerVelZ = playerVelZ,
                playerHeadingDeg = liveHeading,
                isLockedByPlayer = (t.id == aimId),
                playerAlive = alive,
                dt = dt,
                callbacks = droneCallbacks
            )
        }

        // Update live 3D enemy plasma bolt projectiles (dodgeable, blocked by 3D cover pillars!)
        val pIt = worldProjectiles.iterator()
        while (pIt.hasNext()) {
            val proj = pIt.next()
            proj.lifeSec -= dt
            proj.x += proj.vx * dt
            proj.y += proj.vy * dt
            proj.z += proj.vz * dt

            if (proj.lifeSec <= 0f || proj.y < 0.05f || proj.y > 14f) {
                pIt.remove()
                continue
            }
            // Blocked by solid 3D cover pillar?
            var hitPillar = false
            for (pil in worldPillars) {
                if (abs(proj.x - pil.x) <= pil.width * 0.5f &&
                    abs(proj.z - pil.z) <= pil.depth * 0.5f &&
                    proj.y <= pil.height
                ) {
                    rendererRef?.emitSmokeOrSpark(proj.x, proj.y, proj.z, true)
                    hitPillar = true
                    break
                }
            }
            if (hitPillar) {
                pIt.remove()
                continue
            }
            // Hit player?
            val dPlayer = GeoMath.dist3D(proj.x, proj.y, proj.z, playerX, 1.45f, playerZ)
            if (alive && dPlayer < 1.05f) {
                if (nowMs > invulnUntilMs) {
                    applyDamageToPlayer(proj.damage, proj.sourceName)
                    hp = _uiState.value.hp
                    shield = _uiState.value.shield
                    alive = _uiState.value.alive
                }
                pIt.remove()
            }
        }

        // Periodic Golden Airdrop in TDM/FFA
        if (st.mode != GameMode.SPIKE_OPS) {
            nextAirdropSec -= dt
            if (nextAirdropSec <= 0f) {
                nextAirdropSec = 42f
                val angle = Random.nextFloat() * (PI.toFloat() * 2f)
                val dist = 6f + Random.nextFloat() * 14f
                worldPickups.add(
                    GroundPickup(
                        id = "drop_${UUID.randomUUID().toString().take(6)}",
                        type = LootType.AIRDROP,
                        x = cos(angle) * dist,
                        z = sin(angle) * dist - 6f,
                        sectorName = "AIRDROP",
                        spawnedAtMs = nowMs,
                        isAirdrop = true
                    )
                )
                audio.playLootPickup(LootType.AIRDROP)
                showToast("GOLDEN AIRDROP INBOUND!", 0xFFFBBF24)
            }
        }

        var nearest: GroundPickup? = null
        var nearestDist = 999f
        for (p in worldPickups) {
            val d = GeoMath.dist2D(playerX, playerZ, p.x, p.z)
            if (d < nearestDist) {
                nearestDist = d
                nearest = p
            }
        }
        if (st.settings.autoCollect && alive && nearest != null && nearestDist <= 4.2f) {
            collectPickup(nearest.id)
        }

        var spikeState = st.spikeState
        var spikeTimer = st.spikeTimerSec
        var nearSiteId: String? = null
        var spikeLabel: String? = null
        if (st.mode == GameMode.SPIKE_OPS) {
            for (site in worldSites) {
                if (GeoMath.dist2D(playerX, playerZ, site.x, site.z) <= site.radius) {
                    nearSiteId = site.id
                    break
                }
            }
            if (spikeState == SpikeState.CARRIED && nearSiteId != null) {
                spikeLabel = "HOLD TO PLANT (${worldSites.find { it.id == nearSiteId }?.label})"
            } else if (spikeState == SpikeState.PLANTED) {
                spikeTimer = (spikeTimer - dt).coerceAtLeast(0f)
                val urgency = (1f - spikeTimer / 35f).coerceIn(0f, 1f)
                val beepInterval = (1.0f - urgency * 0.80f).coerceAtLeast(0.16f)
                lastSpikeBeepAt -= dt
                if (lastSpikeBeepAt <= 0f) {
                    lastSpikeBeepAt = beepInterval
                    audio.playSpikeBeep(urgency)
                }
                if (nearSiteId == st.spikeSiteId) spikeLabel = "HOLD TO DEFUSE SPIKE"
                if (spikeTimer <= 0f) {
                    spikeState = SpikeState.DETONATED
                    endSpikeRound(wonByBlue = false, reason = "SPIKE DETONATED")
                    return
                }
            }
            if (holdingSpikeAction && spikeLabel != null) {
                spikeHoldProgress = (spikeHoldProgress + dt / 2.8f).coerceAtMost(1f)
                if (spikeHoldProgress >= 1f) {
                    spikeHoldProgress = 0f
                    holdingSpikeAction = false
                    if (spikeState == SpikeState.CARRIED && nearSiteId != null) {
                        spikeState = SpikeState.PLANTED
                        spikeTimer = 35f
                        audio.playSpikePlanted()
                        vibrate(140)
                        _uiState.update {
                            it.copy(
                                spikeState = SpikeState.PLANTED,
                                spikeSiteId = nearSiteId,
                                spikeTimerSec = 35f,
                                credits = it.credits + 300,
                                toastText = "SPIKE PLANTED AT SITE $nearSiteId! +300 CR",
                                toastColorHex = 0xFFF43F5E,
                                toastSeq = hitSeq++
                            )
                        }
                    } else if (spikeState == SpikeState.PLANTED) {
                        endSpikeRound(wonByBlue = true, reason = "SPIKE DEFUSED")
                        return
                    }
                }
            } else {
                spikeHoldProgress = (spikeHoldProgress - dt * 2f).coerceAtLeast(0f)
            }
            if (!anyEnemyAlive) {
                endSpikeRound(wonByBlue = true, reason = "ENEMIES ELIMINATED")
                return
            }
            if (!alive) {
                endSpikeRound(wonByBlue = false, reason = "ELIMINATED")
                return
            }
        }

        if (matchTimeLeft <= 0f) {
            if (st.mode == GameMode.SPIKE_OPS) {
                endSpikeRound(wonByBlue = spikeState != SpikeState.PLANTED, reason = "TIME EXPIRED")
            } else {
                finishMatch()
            }
            return
        }

        val lockedTarget = aimId?.let { id -> worldTargets.find { it.id == id } }
        val currentSectorName = worldSectors.minByOrNull { GeoMath.dist2D(playerX, playerZ, it.x, it.z) }?.name ?: "CORE HUB"
        val dashFrac = ((dashReadyAtMs - nowMs).toFloat() / 3200f).coerceIn(0f, 1f)
        val moveDirNow = if (st.lastMoveDirLabel != "IDLE" && nowMs - lastStepDirAtMs > 1400L) "IDLE" else st.lastMoveDirLabel

        // Optional Auto-Fire on Target Lock (configurable in Settings -> Scopes)
        if (st.settings.autoFireOnLock && alive && aimId != null && !st.reloading) {
            val fireCd = effectiveFireRateMs(st.selectedWeapon)
            if (nowMs - lastAutoFireLockMs >= fireCd) {
                lastAutoFireLockMs = nowMs
                fireOnce()
            }
        }

        _uiState.update {
            it.copy(
                timeLeftSec = matchTimeLeft,
                alive = alive,
                hp = hp,
                shield = shield,
                respawnLeftSec = respawnLeft,
                heatLevel = newHeat,
                overheated = newOverheated,
                floatingHits = nowFloating,
                shakeStrength = newShake,
                dashCooldownFrac = dashFrac,
                dmgBoostLeftSec = ((dmgBoostUntilMs - nowMs) / 1000f).coerceAtLeast(0f),
                spdBoostLeftSec = ((spdBoostUntilMs - nowMs) / 1000f).coerceAtLeast(0f),
                playerX = playerX,
                playerZ = playerZ,
                headingDeg = liveHeading,
                pitchDeg = livePitch,
                currentSector = currentSectorName,
                targets = worldTargets.map { t -> t.copy() },
                pickups = worldPickups.toList(),
                nearestPickup = nearest,
                nearestPickupDist = nearestDist,
                spikeTimerSec = spikeTimer,
                spikeActionLabel = spikeLabel,
                spikeActionProgress = spikeHoldProgress,
                nearSiteId = nearSiteId,
                lockedTargetName = aim?.first,
                lockedTargetZone = aim?.second,
                lockedTargetDist = aim?.third ?: 0f,
                lockedTargetHpPct = aimHp,
                lockedTargetAiState = lockedTarget?.aiState,
                lockedTargetShielded = lockedTarget?.shieldedById != null,
                envProfile = latestEnvProfile,
                qualityTier = qualityTier,
                fpsEstimate = fpsEst,
                hydraSpoolFrac = hydraSpoolInternal,
                lastMoveDirLabel = moveDirNow
            )
        }
    }

    private fun applyDamageToPlayer(dmg: Int, sourceName: String) {
        val st = _uiState.value
        if (!st.alive) return
        var rem = dmg
        var newShield = st.shield
        var newHp = st.hp
        var shieldBroken = false
        if (newShield > 0) {
            val absorbed = minOf(newShield, rem)
            newShield -= absorbed
            rem -= absorbed
            if (newShield == 0) shieldBroken = true
        }
        if (rem > 0) newHp = (newHp - rem).coerceAtLeast(0)
        audio.playDamageTaken()
        if (shieldBroken) audio.playShieldBreak()
        vibrate(if (newHp <= 0) 180 else 45)
        if (newHp <= 0) {
            addKillFeed(sourceName, TeamId.RED, "YOU", TeamId.BLUE, "PLASMA", false)
            _uiState.update {
                it.copy(
                    hp = 0,
                    shield = 0,
                    alive = false,
                    deaths = it.deaths + 1,
                    streak = 0,
                    respawnLeftSec = 4f,
                    redScore = if (it.mode == GameMode.TDM) it.redScore + 1 else it.redScore,
                    damageFlashSeq = hitSeq++,
                    shakeStrength = 1.0f,
                    toastText = "DOWNED BY $sourceName",
                    toastColorHex = 0xFFF43F5E,
                    toastSeq = hitSeq++
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    hp = newHp,
                    shield = newShield,
                    damageFlashSeq = hitSeq++,
                    shakeStrength = 0.5f
                )
            }
        }
    }

    fun startMatch(mode: GameMode) {
        val map = _uiState.value.selectedMap
        worldSites = sitesForMap(map)
        worldSectors = sectorsForMap(map)
        worldPillars = pillarsForMap(map)
        worldProjectiles.clear()
        bossSwarmSpawned = false
        playerX = 0f; playerZ = 5.5f
        prevPlayerX = playerX; prevPlayerZ = playerZ
        playerVelX = 0f; playerVelZ = 0f
        dmgBoostUntilMs = 0L; spdBoostUntilMs = 0L
        holdingSpikeAction = false; spikeHoldProgress = 0f
        lastCountdownBeep = -1; totalShotsFired = 0; nextAirdropSec = 36f
        spawnPickups()
        spawnTargets(mode, map)

        val owned = if (_uiState.value.settings.unlockAllPractice) WeaponId.entries.toList() else listOf(WeaponId.PULSE_BLASTER)
        onRecenterRequested?.invoke()

        _uiState.update {
            it.copy(
                phase = ScreenPhase.COUNTDOWN,
                mode = mode,
                selectedWeapon = if (it.selectedWeapon in owned) it.selectedWeapon else WeaponId.PULSE_BLASTER,
                ownedWeapons = owned,
                ammoMap = defaultAmmoMap(),
                hp = 100,
                shield = 50,
                alive = true,
                respawnLeftSec = 0f,
                heatLevel = 0f,
                overheated = false,
                reloading = false,
                isAds = false,
                empCharge = 45,
                kills = 0,
                deaths = 0,
                headshots = 0,
                shotsHit = 0,
                damageDealt = 0,
                lootCollected = 0,
                streak = 0,
                bestStreak = 0,
                redScore = 0,
                blueScore = 0,
                roundNumber = 1,
                credits = 800,
                spikeState = SpikeState.CARRIED,
                spikeSiteId = null,
                spikeTimerSec = 35f,
                timeLeftSec = 3.2f,
                countdownSec = 3,
                arenaRadius = map.arenaRadius,
                sectors = worldSectors,
                sites = worldSites,
                pillars = worldPillars,
                targets = worldTargets.map { t -> t.copy() },
                pickups = worldPickups.toList(),
                killFeed = emptyList(),
                floatingHits = emptyList(),
                showMap = false,
                showSettings = false,
                showArmoryInBuy = false
            )
        }
        pushRenderSnapshot()
    }

    private fun startNextSpikeRound() {
        val st = _uiState.value
        val map = st.selectedMap
        worldProjectiles.clear()
        bossSwarmSpawned = false
        playerX = 0f; playerZ = 5.5f
        prevPlayerX = playerX; prevPlayerZ = playerZ
        holdingSpikeAction = false; spikeHoldProgress = 0f
        buyTimerInternal = 6f
        spawnPickups()
        spawnTargets(GameMode.SPIKE_OPS, map)
        _uiState.update {
            it.copy(
                phase = ScreenPhase.BUY_PHASE,
                roundNumber = it.roundNumber + 1,
                hp = 100,
                alive = true,
                heatLevel = 0f,
                overheated = false,
                reloading = false,
                isAds = false,
                ammoMap = defaultAmmoMap(),
                spikeState = SpikeState.CARRIED,
                spikeSiteId = null,
                spikeTimerSec = 35f,
                buyPhaseLeftSec = 6f,
                showArmoryInBuy = false,
                targets = worldTargets.map { t -> t.copy() },
                pickups = worldPickups.toList(),
                toastText = "ROUND ${it.roundNumber + 1} · BUY PHASE",
                toastColorHex = 0xFFFBBF24,
                toastSeq = hitSeq++
            )
        }
        pushRenderSnapshot()
    }

    private fun endSpikeRound(wonByBlue: Boolean, reason: String) {
        val st = _uiState.value
        if (wonByBlue) audio.playVictory() else audio.playDamageTaken()
        val bonusCr = if (wonByBlue) 1900 else 1100
        _uiState.update {
            it.copy(
                phase = ScreenPhase.ROUND_END,
                blueScore = if (wonByBlue) it.blueScore + 1 else it.blueScore,
                redScore = if (!wonByBlue) it.redScore + 1 else it.redScore,
                credits = (it.credits + bonusCr).coerceAtMost(9000),
                timeLeftSec = 2.6f,
                lastRoundBanner = "$reason · +$bonusCr CR"
            )
        }
    }

    private fun finishMatch() {
        val st = _uiState.value
        val won = st.blueScore >= st.redScore
        if (won) audio.playVictory()
        val rows = buildList {
            add(ScoreboardRow("YOU", TeamId.BLUE, true, st.kills, st.deaths, st.headshots, st.damageDealt))
            worldTargets.take(5).forEachIndexed { idx, t ->
                add(ScoreboardRow(t.name, t.team, false, (1 + idx) / 2, maxOf(1, st.kills / 3 + idx % 2), idx % 2, 120 + idx * 45))
            }
        }.sortedByDescending { it.kills }

        val updatedCareer = st.careerStats.copy(
            matches = st.careerStats.matches + 1,
            kills = st.careerStats.kills + st.kills,
            headshots = st.careerStats.headshots + st.headshots,
            bestStreak = maxOf(st.careerStats.bestStreak, st.bestStreak),
            spikeRoundsWon = st.careerStats.spikeRoundsWon + if (st.mode == GameMode.SPIKE_OPS) st.blueScore else 0,
            lootCollected = st.careerStats.lootCollected + st.lootCollected
        )
        saveCareerStats(updatedCareer)
        _uiState.update {
            it.copy(
                phase = ScreenPhase.POST_MATCH,
                scoreboard = rows,
                careerStats = updatedCareer,
                matchBanner = if (won) "VICTORY" else "MATCH COMPLETE",
                matchBannerColorHex = if (won) 0xFF4ADE80 else 0xFFF43F5E
            )
        }
        pushRenderSnapshot()
    }

    private fun spawnTargets(mode: GameMode, map: ArenaMapId) {
        worldTargets.clear()
        val teamFor = { if (mode == GameMode.FFA) TeamId.FFA else TeamId.RED }

        data class SpawnSpec(
            val name: String,
            val type: EnemyType,
            val x: Float, val y: Float, val z: Float,
            val radius: Float, val speed: Float, val elite: Boolean = false
        )

        val specs = when (map) {
            ArenaMapId.NEON_GRID -> listOf(
                SpawnSpec("VORTEX-01", EnemyType.SOLDIER, -6.5f, 0f, -9.0f, 3.0f, 0.58f),
                SpawnSpec("STRIKER-D2", EnemyType.COMBAT_DRONE, 5.2f, 2.5f, -7.8f, 3.4f, 0.92f),
                SpawnSpec("AEGIS-S1", EnemyType.SHIELD_DRONE, 0.2f, 3.2f, -10.8f, 2.4f, 0.68f),
                SpawnSpec("WASP-X4", EnemyType.SCOUT_DRONE, -11.5f, 2.9f, -13.0f, 4.2f, 1.3f),
                SpawnSpec("TITAN-M5", EnemyType.ROBOT, 11.2f, 0f, -12.5f, 2.2f, 0.44f, elite = true),
                SpawnSpec("GNAT-01", EnemyType.SWARM_MICRO, -3.2f, 2.2f, -6.8f, 3.5f, 1.45f),
                SpawnSpec("ECHO-D7", EnemyType.COMBAT_DRONE, 10.5f, 3.0f, 4.5f, 3.4f, 0.85f)
            )
            ArenaMapId.SKYLINE_ROOF -> listOf(
                SpawnSpec("HAWK-01", EnemyType.SCOUT_DRONE, -7.5f, 3.2f, -8.5f, 4.6f, 1.32f),
                SpawnSpec("AEGIS-02", EnemyType.SHIELD_DRONE, 1.5f, 3.5f, -11.5f, 2.6f, 0.72f),
                SpawnSpec("VIPER-D2", EnemyType.COMBAT_DRONE, 7.2f, 2.9f, -10.2f, 3.6f, 1.02f, elite = true),
                SpawnSpec("ZERO-OP", EnemyType.SOLDIER, 0.5f, 0f, -14.0f, 3.4f, 0.62f),
                SpawnSpec("FALCON-D4", EnemyType.SCOUT_DRONE, -13.0f, 3.5f, 2.8f, 4.2f, 1.25f),
                SpawnSpec("GNAT-02", EnemyType.SWARM_MICRO, 9.0f, 2.3f, -6.0f, 3.2f, 1.5f)
            )
            ArenaMapId.REACTOR_CORE -> listOf(
                SpawnSpec("IRON-01", EnemyType.ROBOT, -5.8f, 0f, -8.0f, 2.0f, 0.45f, elite = true),
                SpawnSpec("SLAG-02", EnemyType.COMBAT_DRONE, 5.2f, 2.3f, -7.0f, 2.8f, 1.02f),
                SpawnSpec("AEGIS-R3", EnemyType.SHIELD_DRONE, 0f, 2.8f, -9.5f, 2.2f, 0.7f),
                SpawnSpec("GNAT-A", EnemyType.SWARM_MICRO, -3.5f, 1.9f, -5.8f, 3.0f, 1.6f),
                SpawnSpec("GNAT-B", EnemyType.SWARM_MICRO, 3.5f, 2.1f, -5.8f, 3.0f, 1.55f),
                SpawnSpec("VULCAN-04", EnemyType.ROBOT, 8.2f, 0f, -11.2f, 2.2f, 0.46f)
            )
            ArenaMapId.CYBER_DOCKS -> listOf(
                SpawnSpec("VALKYRIE", EnemyType.BOSS, 0.0f, 3.6f, -12.8f, 4.2f, 0.72f, elite = true),
                SpawnSpec("AEGIS-D1", EnemyType.SHIELD_DRONE, -4.5f, 3.4f, -11.5f, 2.8f, 0.74f),
                SpawnSpec("DOCK-02", EnemyType.SOLDIER, -9.2f, 0f, -8.8f, 3.2f, 0.6f),
                SpawnSpec("GULL-D3", EnemyType.SCOUT_DRONE, 9.5f, 3.1f, -8.8f, 4.4f, 1.25f),
                SpawnSpec("PORT-04", EnemyType.COMBAT_DRONE, -11.5f, 2.6f, 2.5f, 3.4f, 0.9f),
                SpawnSpec("GNAT-D5", EnemyType.SWARM_MICRO, 6.2f, 2.1f, -6.5f, 3.8f, 1.5f)
            )
        }

        specs.forEachIndexed { i, sp ->
            val team = teamFor()
            val maxHp = (sp.type.baseHp * if (sp.elite) 1.25f else 1f).toInt()
            val maxShield = (sp.type.baseShield * if (sp.elite) 1.25f else 1f).toInt()
            worldTargets.add(
                TargetEntity(
                    id = "enemy_${i}_${sp.name}",
                    name = sp.name,
                    isOperator = !sp.type.isAirborne,
                    isElite = sp.elite,
                    team = team,
                    anchorX = sp.x,
                    anchorY = sp.y,
                    anchorZ = sp.z,
                    x = sp.x,
                    y = sp.y,
                    z = sp.z,
                    yawDeg = 0f,
                    hp = maxHp,
                    maxHp = maxHp,
                    shield = maxShield,
                    maxShield = maxShield,
                    alive = true,
                    orbitPhase = i * 1.65f,
                    orbitSpeed = sp.speed,
                    orbitRadiusX = sp.radius,
                    orbitRadiusY = if (sp.type.isAirborne) 0.65f else 0f,
                    fireCooldownSec = 2.4f + i * 0.65f,
                    enemyType = sp.type,
                    targetGoalX = sp.x,
                    targetGoalY = sp.y,
                    targetGoalZ = sp.z,
                    stateTimerSec = 1.2f + i * 0.4f
                )
            )
        }
    }

    private fun pillarsForMap(map: ArenaMapId): List<CoverPillar> = when (map) {
        ArenaMapId.NEON_GRID -> listOf(
            CoverPillar("p1", -4.8f, -4.5f, 1.5f, 2.6f, 1.5f, colorHex = map.accentHex),
            CoverPillar("p2", 4.8f, -4.5f, 1.5f, 2.6f, 1.5f, colorHex = map.accentHex),
            CoverPillar("p3", 0f, -13.5f, 3.6f, 1.4f, 1.1f, isTall = false, colorHex = map.accentHex),
            CoverPillar("p4", -12.5f, -5.0f, 1.6f, 3.4f, 1.6f, colorHex = map.accentHex),
            CoverPillar("p5", 12.5f, -5.0f, 1.6f, 3.4f, 1.6f, colorHex = map.accentHex)
        )
        ArenaMapId.SKYLINE_ROOF -> listOf(
            CoverPillar("p1", -6.5f, -5.5f, 2.4f, 1.3f, 1.0f, isTall = false, colorHex = map.accentHex),
            CoverPillar("p2", 6.5f, -5.5f, 2.4f, 1.3f, 1.0f, isTall = false, colorHex = map.accentHex),
            CoverPillar("p3", -11.0f, -14.5f, 1.8f, 3.6f, 1.8f, colorHex = map.accentHex),
            CoverPillar("p4", 11.0f, -14.5f, 1.8f, 3.6f, 1.8f, colorHex = map.accentHex)
        )
        ArenaMapId.REACTOR_CORE -> listOf(
            CoverPillar("p1", -3.8f, -3.5f, 1.6f, 3.2f, 1.6f, colorHex = map.accentHex),
            CoverPillar("p2", 3.8f, -3.5f, 1.6f, 3.2f, 1.6f, colorHex = map.accentHex),
            CoverPillar("p3", -8.5f, -7.5f, 2.2f, 2.8f, 1.4f, colorHex = map.accentHex),
            CoverPillar("p4", 8.5f, -7.5f, 2.2f, 2.8f, 1.4f, colorHex = map.accentHex),
            CoverPillar("p5", 0f, -9.8f, 2.0f, 1.3f, 2.0f, isTall = false, colorHex = map.accentHex)
        )
        ArenaMapId.CYBER_DOCKS -> listOf(
            CoverPillar("p1", -6.0f, -4.0f, 3.2f, 2.2f, 1.5f, colorHex = map.accentHex),
            CoverPillar("p2", 6.0f, -4.0f, 3.2f, 2.2f, 1.5f, colorHex = map.accentHex),
            CoverPillar("p3", 0f, -8.5f, 2.6f, 1.2f, 1.2f, isTall = false, colorHex = map.accentHex),
            CoverPillar("p4", -13.0f, -9.0f, 1.8f, 3.8f, 3.2f, colorHex = map.accentHex),
            CoverPillar("p5", 13.0f, -9.0f, 1.8f, 3.8f, 3.2f, colorHex = map.accentHex)
        )
    }

    private fun spawnPickups() {
        worldPickups.clear()
        val now = System.currentTimeMillis()
        val items = listOf(
            Triple(LootType.HEALTH, -3.8f, -1.5f),
            Triple(LootType.SHIELD, 4.0f, -1.8f),
            Triple(LootType.AMMO, 0.2f, -4.2f),
            Triple(LootType.VIPER_SMG, -7.8f, -5.2f),
            Triple(LootType.AETHER_PLASMA, 7.6f, -4.8f),
            Triple(LootType.BREACHER_SHOTGUN, -11.0f, 1.5f),
            Triple(LootType.CHRONO_DMR, 11.2f, 1.2f),
            Triple(LootType.NOVA_ARC, -2.5f, -13.0f),
            Triple(LootType.LANCER_SNIPER, 9.5f, -15.0f),
            Triple(LootType.HYDRA_CANNON, -10.5f, -14.5f),
            Triple(LootType.DAMAGE_BOOST, 0.0f, 11.0f),
            Triple(LootType.SPEED_BOOST, -8.0f, 8.2f)
        )
        items.forEachIndexed { idx, (type, x, z) ->
            worldPickups.add(GroundPickup("loot_$idx", type, x, z, if (z < 0) "NORTH" else "SOUTH", now))
        }
    }

    private fun sitesForMap(map: ArenaMapId): List<SpikeSite> = listOf(
        SpikeSite("A", "SITE A", map.siteA.first, map.siteA.second),
        SpikeSite("B", "SITE B", map.siteB.first, map.siteB.second)
    )

    private fun sectorsForMap(map: ArenaMapId): List<ArenaSector> = listOf(
        ArenaSector("core", "CORE HUB", "CORE", map.accentHex, 0f, 0f, 8f),
        ArenaSector("site_a", "ALPHA SITE", "SITE A", 0xFF22D3EE, map.siteA.first, map.siteA.second, 6f),
        ArenaSector("site_b", "BRAVO SITE", "SITE B", 0xFFFB923C, map.siteB.first, map.siteB.second, 6f),
        ArenaSector("north", "NORTH RIDGE", "NORTH", 0xFFA855F7, 0f, -16f, 7f),
        ArenaSector("south", "SPAWN DECK", "SOUTH", 0xFF4ADE80, 0f, 12f, 7f)
    )

    fun finishBoot() {
        _uiState.update { it.copy(phase = ScreenPhase.TITLE) }
        pushRenderSnapshot()
    }

    fun selectMode(mode: GameMode) {
        _uiState.update { it.copy(mode = mode) }
    }

    fun selectMap(map: ArenaMapId) {
        worldSites = sitesForMap(map)
        worldSectors = sectorsForMap(map)
        worldPillars = pillarsForMap(map)
        _uiState.update { it.copy(selectedMap = map, arenaRadius = map.arenaRadius, sites = worldSites, sectors = worldSectors, pillars = worldPillars) }
        pushRenderSnapshot()
    }

    fun openCalibration() {
        _uiState.update { it.copy(phase = ScreenPhase.CALIBRATION) }
        pushRenderSnapshot()
    }

    fun selectWeapon(weapon: WeaponId) {
        val st = _uiState.value
        val allowed = st.phase == ScreenPhase.TITLE || st.settings.unlockAllPractice || weapon in st.ownedWeapons
        if (!allowed) {
            showToast("COLLECT OR BUY ${weapon.shortName}", 0xFFFBBF24)
            return
        }
        reloadJob?.cancel()
        burstJob?.cancel()
        _uiState.update { it.copy(selectedWeapon = weapon, reloading = false, reloadProgress = 0f, isAds = false) }
        pushRenderSnapshot()
    }

    fun buyWeaponInSpike(weapon: WeaponId) {
        val st = _uiState.value
        if (weapon in st.ownedWeapons) {
            selectWeapon(weapon)
            return
        }
        if (st.credits < weapon.creditCost) {
            showToast("NEED ${weapon.creditCost - st.credits} MORE CR", 0xFFF43F5E)
            return
        }
        audio.playLootPickup(LootType.AIRDROP)
        _uiState.update {
            it.copy(
                credits = it.credits - weapon.creditCost,
                ownedWeapons = it.ownedWeapons + weapon,
                selectedWeapon = weapon,
                toastText = "PURCHASED ${weapon.displayName.uppercase()}",
                toastColorHex = weapon.colorHex,
                toastSeq = hitSeq++
            )
        }
        pushRenderSnapshot()
    }

    fun buyShieldInSpike(heavy: Boolean) {
        val st = _uiState.value
        val cost = if (heavy) 1000 else 400
        val targetShield = if (heavy) 75 else 50
        if (st.credits < cost) {
            showToast("NEED ${cost - st.credits} MORE CR", 0xFFF43F5E)
            return
        }
        audio.playLootPickup(LootType.SHIELD)
        _uiState.update {
            it.copy(
                credits = it.credits - cost,
                shield = targetShield,
                maxShield = maxOf(it.maxShield, targetShield),
                toastText = if (heavy) "HEAVY ARMOR EQUIPPED (+75 SHD)" else "LIGHT SHIELD EQUIPPED (+50 SHD)",
                toastColorHex = 0xFF38BDF8,
                toastSeq = hitSeq++
            )
        }
    }

    private fun effectiveFireRateMs(w: WeaponId): Long {
        return if (w == WeaponId.HYDRA_CANNON) {
            // Spools from 124ms down to 58ms as rotary barrels reach max RPM
            (124L - (hydraSpoolInternal * 66f).toLong()).coerceIn(58L, 124L)
        } else {
            w.fireRateMs
        }
    }

    fun onFireStart() {
        val st = _uiState.value
        if (st.phase != ScreenPhase.PLAYING || !st.alive) return
        // Reload-cancel if magazine still has at least 1 round!
        if (st.reloading) {
            val clipNow = st.ammoMap[st.selectedWeapon]?.clip ?: 0
            if (clipNow > 0) {
                reloadJob?.cancel()
                _uiState.update { it.copy(reloading = false, reloadProgress = 0f) }
            } else {
                return
            }
        }
        isHoldingFire = true
        if (st.selectedWeapon.automatic) {
            autoFireJob?.cancel()
            autoFireJob = viewModelScope.launch {
                while (true) {
                    fireOnce()
                    delay(effectiveFireRateMs(_uiState.value.selectedWeapon))
                }
            }
        } else {
            fireOnce()
        }
    }

    fun onFireEnd() {
        isHoldingFire = false
        autoFireJob?.cancel()
        autoFireJob = null
    }

    private fun fireOnce() {
        val st = _uiState.value
        if (st.phase != ScreenPhase.PLAYING || !st.alive || st.reloading) return
        val w = st.selectedWeapon
        if (w.hasOverheat && st.overheated) {
            audio.playEmptyClick()
            showToast("PLASMA CORE OVERHEATED · COOLING", 0xFFF43F5E)
            return
        }
        val now = System.currentTimeMillis()
        val cd = effectiveFireRateMs(w)
        if (now - lastFireMs < cd - 14L) return
        lastFireMs = now

        if (w == WeaponId.CHRONO_DMR && w.burstCount > 1) {
            burstJob?.cancel()
            burstJob = viewModelScope.launch {
                repeat(w.burstCount) { idx ->
                    val pitchClimb = idx * 0.008f * (if (_uiState.value.isAds) 0.5f else 1.0f)
                    executeSingleShot(w, pitchOffsetOverrideRad = pitchClimb)
                    if (idx < w.burstCount - 1) delay(74L)
                }
            }
        } else {
            executeSingleShot(w)
        }
    }

    private fun executeSingleShot(w: WeaponId, pitchOffsetOverrideRad: Float = 0f) {
        val st = _uiState.value
        val ammo = st.ammoMap[w] ?: return
        if (ammo.clip <= 0) {
            audio.playEmptyClick()
            if (ammo.reserve > 0) triggerReload()
            return
        }
        totalShotsFired++
        val nextMap = st.ammoMap.toMutableMap()
        nextMap[w] = ammo.copy(clip = ammo.clip - 1)

        var heat = st.heatLevel
        var overheated = st.overheated
        if (w.hasOverheat) {
            heat = (heat + 0.145f).coerceAtMost(1f)
            if (heat >= 0.99f) {
                overheated = true
                audio.playOverheat()
                showToast("CORE OVERHEAT · VENTING!", 0xFFF43F5E)
            }
        }

        audio.playFire(w)
        vibrate(if (w.heavyShake) 55 else 18)

        val renderer = rendererRef
        val boost = if (System.currentTimeMillis() < dmgBoostUntilMs) 1.5f else 1f
        val chainPoints = ArrayList<Vec3>()
        val extraHits = ArrayList<Vec3>()
        var primaryHitPoint: Vec3? = null

        when (w) {
            WeaponId.BREACHER_SHOTGUN -> {
                // Authentic 5-pellet cone spread: center + 4 angled pellets
                val spread = if (st.isAds) 0.042f else 0.072f
                val offsets = listOf(
                    0f to 0f,
                    -spread to spread * 0.65f,
                    spread to spread * 0.65f,
                    -spread * 0.72f to -spread * 0.75f,
                    spread * 0.72f to -spread * 0.75f
                )
                offsets.forEachIndexed { idx, (yawOff, pitchOff) ->
                    val pHit = renderer?.raycastCone(w.rangeM, yawOff, pitchOff)
                    val endPt = pHit?.hitPoint ?: renderer?.getAimEndPoint(yawOff, pitchOff, 24f)
                    if (idx == 0) primaryHitPoint = endPt else if (endPt != null) extraHits.add(endPt)
                    if (pHit != null && !pHit.blockedByCover) {
                        val target = worldTargets.find { it.id == pHit.targetId }
                        if (target != null && target.alive) {
                            val zoneMult = when (pHit.zone) {
                                HitZone.HEAD -> w.headshotMult
                                HitZone.TORSO -> 1.0f
                                HitZone.LIMB -> w.limbMult
                            }
                            val falloff = (1f - (pHit.distance / w.rangeM) * 0.45f).coerceIn(0.55f, 1f)
                            val shieldLinkMult = if (target.shieldedById != null) 0.65f else 1.0f
                            val dmg = (w.damage * zoneMult * boost * falloff * shieldLinkMult).toInt().coerceAtLeast(1)
                            applyDamageToTarget(target, dmg, pHit.zone, w, target.shieldedById != null)
                        }
                    }
                }
            }
            WeaponId.LANCER_SNIPER -> {
                // Authentic piercing rail shot damaging all lined-up enemies before cover
                val pierceHits = renderer?.raycastPiercing(w.rangeM).orEmpty()
                primaryHitPoint = pierceHits.lastOrNull()?.hitPoint
                    ?: renderer?.getAimEndPoint(0f, 0f, 90f)
                pierceHits.filter { !it.blockedByCover }.forEachIndexed { idx, pHit ->
                    val target = worldTargets.find { it.id == pHit.targetId }
                    if (target != null && target.alive) {
                        val zoneMult = when (pHit.zone) {
                            HitZone.HEAD -> w.headshotMult
                            HitZone.TORSO -> 1.0f
                            HitZone.LIMB -> w.limbMult
                        }
                        val pierceMult = when (idx) {
                            0 -> 1.0f
                            1 -> 0.78f
                            else -> 0.62f
                        }
                        val shieldLinkMult = if (target.shieldedById != null) 0.75f else 1.0f
                        val finalDmg = (w.damage * zoneMult * boost * pierceMult * shieldLinkMult).toInt().coerceAtLeast(1)
                        applyDamageToTarget(target, finalDmg, pHit.zone, w, target.shieldedById != null)
                    }
                }
                if (pierceHits.count { !it.blockedByCover } >= 2) {
                    showToast("COLLATERAL PIERCE x${pierceHits.count { !it.blockedByCover }}!", 0xFFC084FC)
                }
            }
            else -> {
                val hit = if (pitchOffsetOverrideRad != 0f) {
                    renderer?.raycastCone(w.rangeM, 0f, pitchOffsetOverrideRad)
                } else {
                    renderer?.raycastCenter(w.rangeM)
                }
                primaryHitPoint = hit?.hitPoint
                if (hit != null && !hit.blockedByCover) {
                    val target = worldTargets.find { it.id == hit.targetId }
                    if (target != null && target.alive) {
                        val zoneMult = when (hit.zone) {
                            HitZone.HEAD -> w.headshotMult
                            HitZone.TORSO -> 1.0f
                            HitZone.LIMB -> w.limbMult
                        }
                        val shieldLinkMult = if (target.shieldedById != null) 0.65f else 1.0f
                        val finalDmg = (w.damage * zoneMult * boost * shieldLinkMult).toInt().coerceAtLeast(1)
                        applyDamageToTarget(target, finalDmg, hit.zone, w, target.shieldedById != null)

                        if (w.chainsLightning) {
                            val nearby = worldTargets
                                .filter { it.alive && it.id != target.id && GeoMath.dist2D(target.x, target.z, it.x, it.z) <= 9.5f }
                                .sortedBy { GeoMath.dist2D(target.x, target.z, it.x, it.z) }
                                .take(3)
                            nearby.forEach { n ->
                                chainPoints.add(Vec3(n.x, if (n.isOperator) n.y + 1.2f else n.y, n.z))
                                applyDamageToTarget(n, (finalDmg * 0.58f).toInt().coerceAtLeast(1), HitZone.TORSO, w, false)
                            }
                        }
                    }
                }
            }
        }

        renderer?.triggerFireFx(w, primaryHitPoint, chainPoints, extraHits)
        _uiState.update {
            it.copy(
                ammoMap = nextMap,
                heatLevel = heat,
                overheated = overheated,
                shakeStrength = if (w.heavyShake) 0.85f else 0.3f
            )
        }
        if (nextMap[w]?.clip == 0 && (nextMap[w]?.reserve ?: 0) > 0 && st.settings.autoReload) {
            viewModelScope.launch {
                delay(150L)
                triggerReload()
            }
        }
    }

    private fun applyDamageToTarget(target: TargetEntity, dmg: Int, zone: HitZone, weapon: WeaponId, shieldLinked: Boolean) {
        var rem = dmg
        var shieldBroken = false
        if (target.shield > 0) {
            val absorbed = minOf(target.shield, rem)
            target.shield -= absorbed
            rem -= absorbed
            if (target.shield == 0) shieldBroken = true
        }
        if (rem > 0) target.hp = (target.hp - rem).coerceAtLeast(0)
        target.hitFlashSec = 0.22f
        target.lastHitZone = zone

        // Boss summons 2 fast micro-swarm hunter drones below 50% HP!
        if (target.enemyType == EnemyType.BOSS && !bossSwarmSpawned && target.hp in 1..(target.maxHp / 2)) {
            bossSwarmSpawned = true
            repeat(2) { idx ->
                val sx = target.x + if (idx == 0) -2.8f else 2.8f
                val sz = target.z + 1.2f
                worldTargets.add(
                    TargetEntity(
                        id = "swarm_${System.currentTimeMillis()}_$idx",
                        name = "SWARM-${idx + 1}",
                        isOperator = false,
                        isElite = false,
                        team = target.team,
                        anchorX = sx, anchorY = 2.4f, anchorZ = sz,
                        x = sx, y = 2.4f, z = sz,
                        yawDeg = 0f,
                        hp = EnemyType.SWARM_MICRO.baseHp,
                        maxHp = EnemyType.SWARM_MICRO.baseHp,
                        shield = 0, maxShield = 0,
                        alive = true,
                        enemyType = EnemyType.SWARM_MICRO,
                        orbitSpeed = 1.6f,
                        targetGoalX = sx, targetGoalY = 2.4f, targetGoalZ = sz
                    )
                )
            }
            showToast("VALKYRIE DEPLOYED MICRO-SWARM!", 0xFFFB923C)
        }

        val isCrit = zone == HitZone.HEAD
        audio.playHitmarker(isCrit, _uiState.value.settings.hitSoundStyle)
        if (shieldBroken) audio.playShieldBreak()
        if (shieldLinked && !shieldBroken && Random.nextFloat() < 0.25f) {
            showToast("DESTROY AEGIS SHIELD DRONE FIRST!", 0xFF38BDF8)
        }

        val label = when {
            shieldBroken -> "BREAK -$dmg"
            shieldLinked -> "LINKED -$dmg"
            isCrit -> "HEADSHOT -$dmg!"
            zone == HitZone.LIMB -> "LIMB -$dmg"
            else -> "-$dmg"
        }
        val floatHit = FloatingHit(
            id = hitSeq++,
            text = label,
            isCrit = isCrit,
            colorHex = if (shieldBroken || shieldLinked) 0xFF38BDF8 else zone.colorHex,
            offsetX = (Random.nextFloat() - 0.5f) * 80f,
            offsetY = -20f - Random.nextFloat() * 40f,
            createdAtMs = System.currentTimeMillis()
        )
        var killed = false
        if (target.hp <= 0) {
            killed = true
            target.alive = false
            target.telegraphSec = 0f
            target.respawnAtMs = System.currentTimeMillis() + 5500L
            addKillFeed("YOU", TeamId.BLUE, target.name, target.team, weapon.shortName, isCrit)
            rendererRef?.triggerDeathExplosion(
                Vec3(target.x, if (target.isOperator) target.y + 1.15f else target.y, target.z),
                if (target.enemyType == EnemyType.BOSS) 0xFBBF24L else 0xF43F5EL
            )
            val newStreak = _uiState.value.streak + 1
            audio.playElimination(newStreak)
            vibrate(90)
            if (target.enemyType == EnemyType.BOSS) showToast("VALKYRIE DOWN! +600 CR", 0xFFFBBF24)
            else if (target.enemyType == EnemyType.SHIELD_DRONE) showToast("AEGIS LINK BROKEN!", 0xFF38BDF8)
            else if (newStreak == 2) showToast("DOUBLE KILL!", 0xFFFBBF24)
            else if (newStreak == 3) showToast("TRIPLE KILL!", 0xFFFB923C)
            else if (newStreak >= 4) showToast("ACE STREAK!", 0xFFF43F5E)
        }
        _uiState.update {
            it.copy(
                damageDealt = it.damageDealt + dmg,
                shotsHit = it.shotsHit + 1,
                headshots = it.headshots + (if (isCrit) 1 else 0),
                kills = it.kills + (if (killed) 1 else 0),
                blueScore = if (killed && it.mode != GameMode.SPIKE_OPS) it.blueScore + 1 else it.blueScore,
                streak = if (killed) it.streak + 1 else it.streak,
                bestStreak = maxOf(it.bestStreak, if (killed) it.streak + 1 else it.bestStreak),
                empCharge = (it.empCharge + if (killed) 25 else 7).coerceAtMost(100),
                credits = if (killed) (it.credits + 200).coerceAtMost(9000) else it.credits,
                hitmarkerSeq = hitSeq++,
                hitmarkerCrit = isCrit,
                floatingHits = (it.floatingHits + floatHit).takeLast(7)
            )
        }
    }

    fun triggerReload() {
        val st = _uiState.value
        if (st.reloading || !st.alive) return
        val w = st.selectedWeapon
        val cur = st.ammoMap[w] ?: return
        if (cur.clip >= w.clipSize || cur.reserve <= 0) return
        audio.playReload(w)
        rendererRef?.triggerReload(w.reloadMs / 1000f)
        _uiState.update { it.copy(reloading = true, isAds = false, reloadProgress = 0f) }
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            val start = System.currentTimeMillis()
            while (true) {
                val p = ((System.currentTimeMillis() - start).toFloat() / w.reloadMs).coerceIn(0f, 1f)
                _uiState.update { it.copy(reloadProgress = p) }
                if (p >= 1f) break
                delay(30L)
            }
            _uiState.update { curState ->
                val c = curState.ammoMap[w] ?: return@update curState
                val need = w.clipSize - c.clip
                val take = minOf(need, c.reserve)
                val map = curState.ammoMap.toMutableMap()
                map[w] = c.copy(clip = c.clip + take, reserve = c.reserve - take)
                curState.copy(ammoMap = map, reloading = false, reloadProgress = 0f)
            }
        }
    }

    fun triggerInspect() {
        rendererRef?.triggerInspect()
    }

    fun toggleAds() {
        if (_uiState.value.reloading) return
        _uiState.update { it.copy(isAds = !it.isAds) }
        pushRenderSnapshot()
    }

    fun triggerDash(forwardDir: Vec3) {
        val now = System.currentTimeMillis()
        if (now < dashReadyAtMs || !_uiState.value.alive) return
        dashReadyAtMs = now + 3200L
        invulnUntilMs = now + 450L
        audio.playDash()
        vibrate(35)
        movePlayerWorld(forwardDir.x * 5.2f, forwardDir.z * 5.2f)
        _uiState.update { it.copy(dashWaveSeq = hitSeq++) }
    }

    fun triggerEmp() {
        val st = _uiState.value
        if (st.empCharge < 100 || !st.alive) {
            showToast("EMP CHARGING (${st.empCharge}%)", 0xFF38BDF8)
            return
        }
        audio.playEmpPulse()
        vibrate(140)
        // Clears enemy projectiles too!
        worldProjectiles.clear()
        worldTargets.filter { it.alive && GeoMath.dist2D(playerX, playerZ, it.x, it.z) <= 18f }.forEach { t ->
            t.shield = 0
            t.telegraphSec = 0f
            t.fireCooldownSec = 4.5f
            t.vy -= 1.8f // briefly drops airborne drones!
            applyDamageToTarget(t, 45, HitZone.TORSO, st.selectedWeapon, false)
        }
        _uiState.update {
            it.copy(
                empCharge = 0,
                empWaveSeq = hitSeq++,
                shakeStrength = 0.75f,
                toastText = "EMP DISCHARGE! DRONES DISRUPTED",
                toastColorHex = 0xFF22D3EE,
                toastSeq = hitSeq++
            )
        }
    }

    fun collectPickup(pickupId: String) {
        val p = worldPickups.find { it.id == pickupId } ?: return
        worldPickups.remove(p)
        audio.playLootPickup(p.type)
        vibrate(40)
        val now = System.currentTimeMillis()
        _uiState.update { st ->
            var hp = st.hp
            var shield = st.shield
            var owned = st.ownedWeapons
            var sel = st.selectedWeapon
            val ammoMap = st.ammoMap.toMutableMap()
            var label = "COLLECTED ${p.type.label.uppercase()}"
            when (p.type) {
                LootType.HEALTH -> hp = (hp + 50).coerceAtMost(st.maxHp)
                LootType.SHIELD -> shield = (shield + 50).coerceAtMost(st.maxShield)
                LootType.AMMO -> WeaponId.entries.forEach { w -> ammoMap[w] = com.example.model.WeaponAmmoState(w.clipSize, w.maxReserve) }
                LootType.DAMAGE_BOOST -> { dmgBoostUntilMs = now + 15000L; label = "OVERCHARGE: 1.5x DMG!" }
                LootType.SPEED_BOOST -> { spdBoostUntilMs = now + 15000L; label = "OVERDRIVE: 1.6x SPEED!" }
                LootType.AIRDROP -> {
                    hp = st.maxHp; shield = st.maxShield
                    val dropWeapon = listOf(WeaponId.AETHER_PLASMA, WeaponId.CHRONO_DMR, WeaponId.NOVA_ARC, WeaponId.HYDRA_CANNON).random()
                    if (dropWeapon !in owned) owned = owned + dropWeapon
                    sel = dropWeapon
                    label = "AIRDROP: ${dropWeapon.shortName} + FULL HEAL!"
                }
                else -> p.type.weaponId?.let { w ->
                    if (w !in owned) owned = owned + w
                    sel = w
                    label = "EQUIPPED ${w.displayName.uppercase()}"
                }
            }
            st.copy(
                hp = hp,
                shield = shield,
                ownedWeapons = owned,
                selectedWeapon = sel,
                ammoMap = ammoMap,
                lootCollected = st.lootCollected + 1,
                pickups = worldPickups.toList(),
                toastText = label,
                toastColorHex = p.type.colorHex,
                toastSeq = hitSeq++
            )
        }
        pushRenderSnapshot()
    }

    fun movePlayerWorld(dx: Float, dz: Float) {
        val boost = if (System.currentTimeMillis() < spdBoostUntilMs) 1.55f else 1f
        val r = _uiState.value.selectedMap.arenaRadius - 4f
        var nx = (playerX + dx * boost).coerceIn(-r, r)
        var nz = (playerZ + dz * boost).coerceIn(-r, r)
        // Slide smoothly around solid 3D arena pillars (no walking through walls!)
        for (p in worldPillars) {
            val hw = p.width * 0.5f + 0.65f
            val hd = p.depth * 0.5f + 0.65f
            val ox = nx - p.x
            val oz = nz - p.z
            if (abs(ox) < hw && abs(oz) < hd) {
                if (hw - abs(ox) < hd - abs(oz)) nx = p.x + if (ox >= 0f) hw else -hw
                else nz = p.z + if (oz >= 0f) hd else -hd
            }
        }
        playerX = nx
        playerZ = nz
    }

    fun updateGpsMovement(dx: Float, dz: Float, accuracyM: Float, speedMps: Float, stepM: Float) {
        if (_uiState.value.settings.movementMode == MovementMode.JOYSTICK) return
        if (dx != 0f || dz != 0f) movePlayerWorld(dx, dz)
        _uiState.update {
            it.copy(
                gpsActive = true,
                gpsAccuracyM = accuracyM,
                walkingSpeedMps = speedMps,
                distanceWalkedM = it.distanceWalkedM + stepM
            )
        }
    }

    /**
     * Smooth 360-degree analog joystick movement relative to live phone camera heading.
     * Works seamlessly in JOYSTICK (fixed spot) and HYBRID (real-life walk + stick together!) modes.
     */
    fun movePlayerContinuous(forwardInput: Float, rightInput: Float, dtSec: Float) {
        val st = _uiState.value
        if (st.phase != ScreenPhase.PLAYING && st.phase != ScreenPhase.BUY_PHASE) return
        val mag = kotlin.math.sqrt(forwardInput * forwardInput + rightInput * rightInput)
        if (mag < 0.08f) return
        val headingRad = Math.toRadians((rendererRef?.currentHeadingDeg ?: st.headingDeg).toDouble()).toFloat()
        val fwdX = sin(headingRad)
        val fwdZ = -cos(headingRad)
        val rightX = cos(headingRad)
        val rightZ = sin(headingRad)
        val clampedDt = dtSec.coerceIn(0.005f, 0.08f)
        val baseSpeed = 4.6f * st.settings.joystickSpeedMult.coerceIn(0.5f, 2.0f) * st.settings.stepStrideScale.coerceIn(0.5f, 2.0f)
        val dx = (fwdX * forwardInput + rightX * rightInput) * baseSpeed * clampedDt
        val dz = (fwdZ * forwardInput + rightZ * rightInput) * baseSpeed * clampedDt
        movePlayerWorld(dx, dz)
        val dir = when {
            abs(forwardInput) >= abs(rightInput) -> if (forwardInput > 0f) "FWD" else "BACK"
            else -> if (rightInput > 0f) "RIGHT" else "LEFT"
        }
        lastStepDirAtMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                lastMoveDirLabel = "STICK $dir",
                walkingSpeedMps = baseSpeed * mag.coerceAtMost(1f),
                distanceWalkedM = it.distanceWalkedM + kotlin.math.sqrt(dx * dx + dz * dz)
            )
        }
    }

    /**
     * Moves player in camera-relative directions (FWD/BACK/LEFT/RIGHT) for the optional on-screen pad.
     */
    fun movePlayerRelative(forwardAmount: Float, rightAmount: Float) {
        val headingRad = Math.toRadians((rendererRef?.currentHeadingDeg ?: _uiState.value.headingDeg).toDouble()).toFloat()
        val fwdX = sin(headingRad)
        val fwdZ = -cos(headingRad)
        val rightX = cos(headingRad)
        val rightZ = sin(headingRad)
        val step = 1.05f * _uiState.value.settings.joystickSpeedMult.coerceIn(0.5f, 2.0f) * _uiState.value.settings.stepStrideScale.coerceIn(0.5f, 2.0f)
        val dx = (fwdX * forwardAmount + rightX * rightAmount) * step
        val dz = (fwdZ * forwardAmount + rightZ * rightAmount) * step
        movePlayerWorld(dx, dz)
        val dir = when {
            forwardAmount > 0.2f -> "FWD"
            forwardAmount < -0.2f -> "BACK"
            rightAmount > 0.2f -> "RIGHT"
            rightAmount < -0.2f -> "LEFT"
            else -> "IDLE"
        }
        lastStepDirAtMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                lastMoveDirLabel = dir,
                distanceWalkedM = it.distanceWalkedM + kotlin.math.sqrt(dx * dx + dz * dz)
            )
        }
    }

    fun updatePdrStep(dx: Float, dz: Float, stepM: Float, speedMps: Float, dirLabel: String = "FWD") {
        val s = _uiState.value.settings
        if (!s.pdrWalkEnabled || s.movementMode == MovementMode.JOYSTICK) return
        movePlayerWorld(dx, dz)
        lastStepDirAtMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                pdrSteps = it.pdrSteps + 1,
                pdrActive = true,
                walkingSpeedMps = speedMps,
                distanceWalkedM = it.distanceWalkedM + stepM,
                lastMoveDirLabel = dirLabel
            )
        }
    }

    fun previewWeaponSound() {
        val st = _uiState.value
        audio.volume = st.settings.masterVolume
        audio.audioPack = st.settings.audioPackStyle
        audio.playFire(st.selectedWeapon, st.settings.audioPackStyle)
    }

    fun updateEnvironmentProfile(profile: EnvironmentProfile) {
        latestEnvProfile = profile
    }

    fun setSpikeHold(holding: Boolean) { holdingSpikeAction = holding }
    fun setGpsActive(active: Boolean) { _uiState.update { it.copy(gpsActive = active) } }
    fun setCameraActive(active: Boolean) {
        if (_uiState.value.cameraActive != active) {
            _uiState.update { it.copy(cameraActive = active) }
            pushRenderSnapshot()
        }
    }
    fun setIsLandscape(landscape: Boolean) { _uiState.update { it.copy(isLandscape = landscape) } }
    fun updatePermissions(cam: Boolean, loc: Boolean) {
        _uiState.update { it.copy(cameraPermissionGranted = cam, locationPermissionGranted = loc) }
    }
    fun updateSensorStatus(motion: Boolean, compass: Boolean, label: String, pdrReady: Boolean, lastMoveDir: String = "IDLE") {
        _uiState.update {
            it.copy(
                motionSensorReady = motion,
                compassReady = compass,
                sensorLabel = label,
                pdrActive = pdrReady && it.settings.pdrWalkEnabled,
                lastMoveDirLabel = if (lastMoveDir != "IDLE") lastMoveDir else it.lastMoveDirLabel
            )
        }
    }
    fun toggleMap() { _uiState.update { it.copy(showMap = !it.showMap, isAds = false) } }
    fun toggleSettings() { _uiState.update { it.copy(showSettings = !it.showSettings) } }
    fun toggleBuyArmory() { _uiState.update { it.copy(showArmoryInBuy = !it.showArmoryInBuy) } }
    fun toggleMute() {
        val next = !_uiState.value.muted
        audio.muted = next
        _uiState.update { it.copy(muted = next) }
    }

    fun updateSettings(transform: (GameSettings) -> GameSettings) {
        val next = transform(_uiState.value.settings)
        audio.volume = next.masterVolume
        audio.audioPack = next.audioPackStyle
        saveSettings(next)
        if (next.orientationMode != _uiState.value.settings.orientationMode) {
            onOrientationChanged?.invoke(next.orientationMode)
        }
        _uiState.update {
            it.copy(
                settings = next,
                ownedWeapons = if (next.unlockAllPractice) WeaponId.entries.toList() else it.ownedWeapons
            )
        }
        pushRenderSnapshot()
    }

    fun exitToTitle() {
        autoFireJob?.cancel(); reloadJob?.cancel(); burstJob?.cancel()
        worldProjectiles.clear()
        _uiState.update { it.copy(phase = ScreenPhase.TITLE, showMap = false, showSettings = false, showArmoryInBuy = false, isAds = false) }
        pushRenderSnapshot()
    }

    fun resetUiSettings() {
        updateSettings { cur ->
            GameSettings(
                touchSensitivity = cur.touchSensitivity,
                adsSensitivity = cur.adsSensitivity,
                scopeSensitivity = cur.scopeSensitivity,
                gyroEnabled = cur.gyroEnabled,
                gyroSensitivity = cur.gyroSensitivity,
                invertY = cur.invertY,
                cameraEnabled = cur.cameraEnabled,
                orientationMode = cur.orientationMode,
                hitSoundStyle = cur.hitSoundStyle,
                masterVolume = cur.masterVolume,
                hapticsEnabled = cur.hapticsEnabled,
                autoReload = cur.autoReload,
                autoCollect = cur.autoCollect,
                unlockAllPractice = cur.unlockAllPractice,
                pdrWalkEnabled = cur.pdrWalkEnabled,
                adaptiveEnvEnabled = cur.adaptiveEnvEnabled,
                autoQualityEnabled = cur.autoQualityEnabled,
                dronePhysicsIntensity = cur.dronePhysicsIntensity,
                trueArLock = cur.trueArLock,
                stepStrideScale = cur.stepStrideScale,
                stepSensitivity = cur.stepSensitivity,
                gyroSmoothing = cur.gyroSmoothing,
                cameraYawTrimDeg = cur.cameraYawTrimDeg,
                cameraScrimAlpha = cur.cameraScrimAlpha
            )
        }
    }

    fun pushRenderSnapshot() {
        val st = _uiState.value
        rendererRef?.snapshot = RenderSceneSnapshot(
            playerX = playerX,
            playerZ = playerZ,
            weapon = st.selectedWeapon,
            isAds = st.isAds,
            isShowcase = st.phase == ScreenPhase.TITLE || st.phase == ScreenPhase.POST_MATCH || st.phase == ScreenPhase.BOOT,
            isPlaying = st.phase == ScreenPhase.PLAYING || st.phase == ScreenPhase.BUY_PHASE,
            fov = st.settings.fov,
            showTracers = st.settings.bulletTracers,
            heatLevel = st.heatLevel,
            cameraEnabled = st.settings.cameraEnabled,
            cameraActive = st.cameraActive,
            targets = worldTargets.toList(),
            pickups = worldPickups.toList(),
            pillars = worldPillars,
            projectiles = worldProjectiles.toList(),
            sites = if (st.mode == GameMode.SPIKE_OPS) worldSites else emptyList(),
            spikeState = st.spikeState,
            spikeSiteId = st.spikeSiteId,
            gridAccentHex = st.selectedMap.accentHex,
            showWorldGrid = st.settings.showWorldGrid,
            gridOpacity = st.settings.gridOpacity,
            envProfile = latestEnvProfile,
            adaptiveEnvEnabled = st.settings.adaptiveEnvEnabled,
            autoQualityEnabled = st.settings.autoQualityEnabled,
            scopeZoomMult = st.settings.scopeZoomMult,
            scopeBreathSway = st.settings.scopeBreathSway,
            muzzleFlashEnabled = st.settings.muzzleFlashEnabled,
            weaponScale = st.settings.weaponScale,
            weaponHipOffsetX = st.settings.weaponHipOffsetX,
            weaponHipOffsetY = st.settings.weaponHipOffsetY,
            weaponAnimStyle = st.settings.weaponAnimStyle,
            showMuzzleSparks = st.settings.showMuzzleSparks
        )
    }

    private fun saveSettings(s: GameSettings) {
        prefs.edit()
            .putFloat("touch_sens", s.touchSensitivity)
            .putFloat("ads_sens", s.adsSensitivity)
            .putFloat("scope_sens", s.scopeSensitivity)
            .putBoolean("gyro", s.gyroEnabled)
            .putFloat("gyro_sens", s.gyroSensitivity)
            .putBoolean("invert_y", s.invertY)
            .putBoolean("camera_ar", s.cameraEnabled)
            .putString("orientation", s.orientationMode.name)
            .putString("crosshair", s.crosshairStyle.name)
            .putLong("crosshair_color", s.crosshairColorHex)
            .putFloat("crosshair_size", s.crosshairSize)
            .putString("fire_style", s.fireButtonStyle.name)
            .putInt("fire_size", s.fireButtonSizeDp)
            .putBoolean("left_handed", s.leftHanded)
            .putLong("accent_color", s.accentColorHex)
            .putFloat("hud_opacity", s.hudOpacity)
            .putFloat("ui_scale", s.uiScale)
            .putBoolean("show_compass", s.showCompass)
            .putBoolean("show_edge_arrows", s.showEdgeArrows)
            .putBoolean("show_telemetry", s.showTelemetry)
            .putBoolean("show_killfeed", s.showKillFeed)
            .putBoolean("show_weapon_bar", s.showWeaponBar)
            .putBoolean("show_move_stick", s.showMoveStick)
            .putBoolean("show_grid", s.showWorldGrid)
            .putFloat("grid_opacity", s.gridOpacity)
            .putString("hit_sound", s.hitSoundStyle.name)
            .putBoolean("scope_overlay", s.scopeOverlay)
            .putBoolean("tracers", s.bulletTracers)
            .putBoolean("auto_reload", s.autoReload)
            .putBoolean("auto_collect", s.autoCollect)
            .putBoolean("haptics", s.hapticsEnabled)
            .putFloat("volume", s.masterVolume)
            .putFloat("fov", s.fov)
            .putBoolean("unlock_all", s.unlockAllPractice)
            .putBoolean("pdr_walk", s.pdrWalkEnabled)
            .putBoolean("adaptive_env", s.adaptiveEnvEnabled)
            .putBoolean("auto_quality", s.autoQualityEnabled)
            .putFloat("drone_phys", s.dronePhysicsIntensity)
            .putBoolean("true_ar_lock", s.trueArLock)
            .putFloat("step_stride", s.stepStrideScale)
            .putFloat("step_sens", s.stepSensitivity)
            .putFloat("gyro_smooth", s.gyroSmoothing)
            .putFloat("cam_yaw_trim", s.cameraYawTrimDeg)
            .putFloat("cam_scrim", s.cameraScrimAlpha)
            .putString("scope_reticle", s.scopeReticleStyle.name)
            .putFloat("scope_zoom", s.scopeZoomMult)
            .putFloat("scope_vignette", s.scopeVignetteAlpha)
            .putBoolean("scope_sway", s.scopeBreathSway)
            .putBoolean("hold_to_ads", s.holdToAds)
            .putBoolean("auto_fire_lock", s.autoFireOnLock)
            .putBoolean("muzzle_flash", s.muzzleFlashEnabled)
            .putFloat("weapon_scale", s.weaponScale)
            .putFloat("weapon_hip_x", s.weaponHipOffsetX)
            .putFloat("weapon_hip_y", s.weaponHipOffsetY)
            .putFloat("hitmarker_scale", s.hitmarkerScale)
            .putFloat("shake_mult", s.screenShakeMult)
            .putFloat("dmg_flash_alpha", s.damageFlashAlpha)
            .putFloat("weapon_bar_scale", s.weaponBarScale)
            .putString("movement_mode", s.movementMode.name)
            .putString("joystick_style", s.joystickStyle.name)
            .putInt("joystick_size", s.joystickSizeDp)
            .putFloat("joystick_speed", s.joystickSpeedMult)
            .putString("weapon_anim", s.weaponAnimStyle.name)
            .putString("audio_pack", s.audioPackStyle.name)
            .putLong("scope_color", s.scopeColorHex)
            .putFloat("scope_thick", s.scopeThickness)
            .putFloat("scope_scale", s.scopeScale)
            .putBoolean("muzzle_sparks", s.showMuzzleSparks)
            .apply()
    }

    private fun loadSettings(): GameSettings = GameSettings(
        touchSensitivity = prefs.getFloat("touch_sens", 1.0f),
        adsSensitivity = prefs.getFloat("ads_sens", 0.65f),
        scopeSensitivity = prefs.getFloat("scope_sens", 0.45f),
        gyroEnabled = prefs.getBoolean("gyro", true),
        gyroSensitivity = prefs.getFloat("gyro_sens", 1.0f),
        invertY = prefs.getBoolean("invert_y", false),
        cameraEnabled = prefs.getBoolean("camera_ar", true),
        orientationMode = runCatching { OrientationMode.valueOf(prefs.getString("orientation", "LANDSCAPE")!!) }.getOrDefault(OrientationMode.LANDSCAPE),
        crosshairStyle = runCatching { CrosshairStyle.valueOf(prefs.getString("crosshair", "CROSS")!!) }.getOrDefault(CrosshairStyle.CROSS),
        crosshairColorHex = prefs.getLong("crosshair_color", 0xFF22D3EE),
        crosshairSize = prefs.getFloat("crosshair_size", 1.0f),
        fireButtonStyle = runCatching { FireButtonStyle.valueOf(prefs.getString("fire_style", "BULLET")!!) }.getOrDefault(FireButtonStyle.BULLET),
        fireButtonSizeDp = prefs.getInt("fire_size", 96).coerceIn(76, 124),
        leftHanded = prefs.getBoolean("left_handed", false),
        accentColorHex = prefs.getLong("accent_color", 0xFF22D3EE),
        hudOpacity = prefs.getFloat("hud_opacity", 0.92f).coerceIn(0.4f, 1.0f),
        uiScale = prefs.getFloat("ui_scale", 1.0f).coerceIn(0.8f, 1.2f),
        showCompass = prefs.getBoolean("show_compass", true),
        showEdgeArrows = prefs.getBoolean("show_edge_arrows", true),
        showTelemetry = prefs.getBoolean("show_telemetry", true),
        showKillFeed = prefs.getBoolean("show_killfeed", true),
        showWeaponBar = prefs.getBoolean("show_weapon_bar", true),
        showMoveStick = prefs.getBoolean("show_move_stick", false),
        showWorldGrid = prefs.getBoolean("show_grid", true),
        gridOpacity = prefs.getFloat("grid_opacity", 0.45f).coerceIn(0.1f, 0.9f),
        hitSoundStyle = runCatching { HitSoundStyle.valueOf(prefs.getString("hit_sound", "CRISP")!!) }.getOrDefault(HitSoundStyle.CRISP),
        scopeOverlay = prefs.getBoolean("scope_overlay", true),
        bulletTracers = prefs.getBoolean("tracers", true),
        autoReload = prefs.getBoolean("auto_reload", true),
        autoCollect = prefs.getBoolean("auto_collect", false),
        hapticsEnabled = prefs.getBoolean("haptics", true),
        masterVolume = prefs.getFloat("volume", 0.85f),
        fov = prefs.getFloat("fov", 62f),
        unlockAllPractice = prefs.getBoolean("unlock_all", false),
        pdrWalkEnabled = prefs.getBoolean("pdr_walk", true),
        adaptiveEnvEnabled = prefs.getBoolean("adaptive_env", true),
        autoQualityEnabled = prefs.getBoolean("auto_quality", true),
        dronePhysicsIntensity = prefs.getFloat("drone_phys", 1.0f).coerceIn(0.5f, 1.6f),
        trueArLock = prefs.getBoolean("true_ar_lock", true),
        stepStrideScale = prefs.getFloat("step_stride", 1.0f).coerceIn(0.5f, 2.0f),
        stepSensitivity = prefs.getFloat("step_sens", 1.0f).coerceIn(0.5f, 2.0f),
        gyroSmoothing = prefs.getFloat("gyro_smooth", 0.45f).coerceIn(0.1f, 0.95f),
        cameraYawTrimDeg = prefs.getFloat("cam_yaw_trim", 0f).coerceIn(-45f, 45f),
        cameraScrimAlpha = prefs.getFloat("cam_scrim", 0.22f).coerceIn(0f, 0.65f),
        scopeReticleStyle = runCatching { ScopeReticleStyle.valueOf(prefs.getString("scope_reticle", "AUTO")!!) }.getOrDefault(ScopeReticleStyle.AUTO),
        scopeZoomMult = prefs.getFloat("scope_zoom", 1.0f).coerceIn(0.7f, 1.6f),
        scopeVignetteAlpha = prefs.getFloat("scope_vignette", 0.88f).coerceIn(0.25f, 1.0f),
        scopeBreathSway = prefs.getBoolean("scope_sway", true),
        holdToAds = prefs.getBoolean("hold_to_ads", false),
        autoFireOnLock = prefs.getBoolean("auto_fire_lock", false),
        muzzleFlashEnabled = prefs.getBoolean("muzzle_flash", true),
        weaponScale = prefs.getFloat("weapon_scale", 1.0f).coerceIn(0.75f, 1.35f),
        weaponHipOffsetX = prefs.getFloat("weapon_hip_x", 0f).coerceIn(-0.12f, 0.12f),
        weaponHipOffsetY = prefs.getFloat("weapon_hip_y", 0f).coerceIn(-0.12f, 0.12f),
        hitmarkerScale = prefs.getFloat("hitmarker_scale", 1.0f).coerceIn(0.6f, 1.6f),
        screenShakeMult = prefs.getFloat("shake_mult", 1.0f).coerceIn(0f, 1.6f),
        damageFlashAlpha = prefs.getFloat("dmg_flash_alpha", 0.65f).coerceIn(0f, 1.0f),
        weaponBarScale = prefs.getFloat("weapon_bar_scale", 1.0f).coerceIn(0.8f, 1.3f),
        movementMode = runCatching { MovementMode.valueOf(prefs.getString("movement_mode", "HYBRID")!!) }.getOrDefault(MovementMode.HYBRID),
        joystickStyle = runCatching { JoystickStyle.valueOf(prefs.getString("joystick_style", "ANALOG")!!) }.getOrDefault(JoystickStyle.ANALOG),
        joystickSizeDp = prefs.getInt("joystick_size", 116).coerceIn(84, 156),
        joystickSpeedMult = prefs.getFloat("joystick_speed", 1.0f).coerceIn(0.5f, 2.0f),
        weaponAnimStyle = runCatching { WeaponAnimStyle.valueOf(prefs.getString("weapon_anim", "TACTICAL")!!) }.getOrDefault(WeaponAnimStyle.TACTICAL),
        audioPackStyle = runCatching { AudioPackStyle.valueOf(prefs.getString("audio_pack", "TACTICAL")!!) }.getOrDefault(AudioPackStyle.TACTICAL),
        scopeColorHex = prefs.getLong("scope_color", 0L),
        scopeThickness = prefs.getFloat("scope_thick", 1.0f).coerceIn(0.6f, 1.8f),
        scopeScale = prefs.getFloat("scope_scale", 1.0f).coerceIn(0.7f, 1.4f),
        showMuzzleSparks = prefs.getBoolean("muzzle_sparks", true)
    )

    private fun saveCareerStats(c: CareerStats) {
        prefs.edit()
            .putInt("c_matches", c.matches)
            .putInt("c_kills", c.kills)
            .putInt("c_hs", c.headshots)
            .putInt("c_streak", c.bestStreak)
            .putInt("c_spike_wins", c.spikeRoundsWon)
            .putInt("c_loot", c.lootCollected)
            .apply()
    }

    private fun loadCareerStats(): CareerStats = CareerStats(
        matches = prefs.getInt("c_matches", 0),
        kills = prefs.getInt("c_kills", 0),
        headshots = prefs.getInt("c_hs", 0),
        bestStreak = prefs.getInt("c_streak", 0),
        spikeRoundsWon = prefs.getInt("c_spike_wins", 0),
        lootCollected = prefs.getInt("c_loot", 0)
    )
}
