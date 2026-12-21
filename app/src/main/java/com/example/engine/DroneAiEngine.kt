package com.example.engine

import com.example.model.CoverPillar
import com.example.model.DroneAiState
import com.example.model.EnemyProjectile
import com.example.model.EnemyType
import com.example.model.EnvironmentMode
import com.example.model.EnvironmentProfile
import com.example.model.GeoMath
import com.example.model.TargetEntity
import com.example.model.TeamId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Autonomous, Environment-Adaptive 3D Drone Physics & Tactical AI Engine.
 *
 * Replaces simple sine-wave orbiting with genuine thrust-vectoring spring-damper dynamics:
 *  - Forward/lateral acceleration drives real quadcopter pitch & roll banking + throttle glow!
 *  - Reads live CameraX EnvironmentProfile (LEFT/CENTER/RIGHT obstacle clutter + room brightness)
 *    to actively steer away from cluttered real-world sectors and adapt altitude & stealth.
 *  - Reads 3D arena CoverPillars with smooth potential-field repulsion so drones NEVER clip through walls!
 *  - Tactical state machine: PATROL → SCAN → FLANK → EVADE (jinks when player aims at it!) → COVER → ATTACK → CRIPPLED.
 *  - Aegis Shield Drones project live protective links to nearby squadmates.
 *  - Fires physical 3D plasma bolt projectiles that lead the player's real walking velocity!
 */
class DroneAiEngine {

    private var projectileSeq = 1L

    data class TickCallbacks(
        val onSpawnProjectile: (EnemyProjectile) -> Unit,
        val onEmitSmoke: (x: Float, y: Float, z: Float, isSpark: Boolean) -> Unit,
        val onDroneEvade: (x: Float, y: Float, z: Float) -> Unit
    )

    fun updateUnit(
        t: TargetEntity,
        allTargets: List<TargetEntity>,
        pillars: List<CoverPillar>,
        env: EnvironmentProfile,
        adaptiveEnvEnabled: Boolean,
        physicsIntensity: Float,
        arenaRadius: Float,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerVelX: Float,
        playerVelZ: Float,
        playerHeadingDeg: Float,
        isLockedByPlayer: Boolean,
        playerAlive: Boolean,
        dt: Float,
        callbacks: TickCallbacks
    ) {
        if (!t.alive) return

        t.orbitPhase += dt * t.orbitSpeed
        t.hitFlashSec = (t.hitFlashSec - dt).coerceAtLeast(0f)
        t.evadeCooldownSec = (t.evadeCooldownSec - dt).coerceAtLeast(0f)
        t.stateTimerSec -= dt
        t.smokeCooldownSec = (t.smokeCooldownSec - dt).coerceAtLeast(0f)

        val hpPct = t.hp.toFloat() / t.maxHp.coerceAtLeast(1)
        t.crippled = hpPct < 0.36f

        // Check if protected by a nearby living Aegis Shield Drone
        val activeShielder = if (t.enemyType != EnemyType.SHIELD_DRONE) {
            allTargets.firstOrNull {
                it.alive &&
                    it.enemyType == EnemyType.SHIELD_DRONE &&
                    it.team == t.team &&
                    GeoMath.dist3D(t.x, t.y, t.z, it.x, it.y, it.z) <= 9.5f
            }
        } else null
        t.shieldedById = activeShielder?.id

        // Ambient gimbaled scanner sweep
        val sweepSpeed = when (t.aiState) {
            DroneAiState.SCAN -> 78f
            DroneAiState.EVADE -> 120f
            DroneAiState.ATTACK -> 18f
            else -> 42f
        }
        t.scanSweepDeg = sin(t.orbitPhase * 1.3f) * (if (t.aiState == DroneAiState.SCAN) 42f else 22f) +
            cos(t.orbitPhase * 0.45f) * sweepSpeed * 0.1f

        val distToPlayer = GeoMath.dist2D(playerX, playerZ, t.x, t.z)
        val envBright = if (adaptiveEnvEnabled) env.brightness else 0.35f
        val envMode = if (adaptiveEnvEnabled) env.mode else EnvironmentMode.DARK_NEON

        // 1. Evasive reaction when player's crosshair locks directly onto an airborne drone!
        if (t.enemyType.isAirborne && isLockedByPlayer && t.evadeCooldownSec <= 0f && playerAlive) {
            if (t.enemyType == EnemyType.SCOUT_DRONE || t.enemyType == EnemyType.SWARM_MICRO ||
                (t.enemyType == EnemyType.COMBAT_DRONE && Random.nextFloat() < 0.65f)
            ) {
                t.aiState = DroneAiState.EVADE
                t.stateTimerSec = if (t.enemyType == EnemyType.SWARM_MICRO) 0.9f else 1.25f
                t.evadeCooldownSec = if (t.enemyType == EnemyType.SCOUT_DRONE) 2.8f else 4.2f
                // Jink laterally away from player's look vector + bias toward OPEN camera sector!
                val toDroneX = t.x - playerX
                val toDroneZ = t.z - playerZ
                val len = sqrt(toDroneX * toDroneX + toDroneZ * toDroneZ).coerceAtLeast(0.1f)
                val perpX = -toDroneZ / len
                val perpZ = toDroneX / len
                val openDir = when {
                    adaptiveEnvEnabled && env.obstacleLeft < env.obstacleRight - 0.08f -> -1f
                    adaptiveEnvEnabled && env.obstacleRight < env.obstacleLeft - 0.08f -> 1f
                    else -> if (Random.nextBoolean()) 1f else -1f
                }
                val burstSpeed = (if (t.enemyType == EnemyType.SWARM_MICRO) 9.5f else 7.2f) * physicsIntensity
                t.vx += perpX * openDir * burstSpeed
                t.vz += perpZ * openDir * burstSpeed
                t.vy += (if (Random.nextBoolean()) 2.6f else -1.4f) * physicsIntensity
                callbacks.onDroneEvade(t.x, t.y, t.z)
            }
        }

        // 2. State Machine Transitions
        if (t.stateTimerSec <= 0f && t.aiState != DroneAiState.EVADE) {
            t.aiState = chooseNextState(t, allTargets, pillars, distToPlayer, envMode, playerAlive)
            t.stateTimerSec = when (t.aiState) {
                DroneAiState.PATROL -> 2.8f + Random.nextFloat() * 2.0f
                DroneAiState.SCAN -> 2.4f + Random.nextFloat() * 1.4f
                DroneAiState.FLANK -> 2.2f + Random.nextFloat() * 1.8f
                DroneAiState.COVER -> 2.6f + Random.nextFloat() * 1.6f
                DroneAiState.ATTACK -> 1.8f + Random.nextFloat() * 1.2f
                DroneAiState.DIVE -> 1.4f + Random.nextFloat() * 0.9f
                DroneAiState.SHIELDING -> 2.5f
                DroneAiState.CRIPPLED -> 1.5f
                DroneAiState.EVADE -> 1.1f
            }
            pickStateGoal(t, allTargets, pillars, env, adaptiveEnvEnabled, arenaRadius, playerX, playerZ, playerHeadingDeg)
        } else if (t.aiState == DroneAiState.EVADE && t.stateTimerSec <= 0f) {
            t.aiState = if (t.crippled) DroneAiState.COVER else DroneAiState.FLANK
            t.stateTimerSec = 2.0f
            pickStateGoal(t, allTargets, pillars, env, adaptiveEnvEnabled, arenaRadius, playerX, playerZ, playerHeadingDeg)
        }

        // Keep Aegis Shield Drone dynamically tethered above closest squadmate
        if (t.enemyType == EnemyType.SHIELD_DRONE) {
            val ally = allTargets
                .filter { it.alive && it.id != t.id && it.team == t.team && it.enemyType != EnemyType.SHIELD_DRONE }
                .minByOrNull { GeoMath.dist2D(t.x, t.z, it.x, it.z) }
            if (ally != null) {
                t.targetGoalX = ally.x + cos(t.orbitPhase * 0.8f) * 2.4f
                t.targetGoalZ = ally.z + sin(t.orbitPhase * 0.8f) * 2.4f
                t.targetGoalY = (ally.y + 1.8f).coerceIn(2.2f, 4.6f)
                t.aiState = DroneAiState.SHIELDING
            }
        }

        // 3. Spring-Damper + Potential-Field Steering Physics
        val maxSpeed = when (t.enemyType) {
            EnemyType.SWARM_MICRO -> 6.8f
            EnemyType.SCOUT_DRONE -> 5.6f
            EnemyType.COMBAT_DRONE -> 3.8f
            EnemyType.SHIELD_DRONE -> 3.4f
            EnemyType.BOSS -> 2.8f
            EnemyType.SOLDIER -> 2.6f
            EnemyType.ROBOT -> 1.9f
        } * physicsIntensity * (if (t.crippled) 0.72f else 1.0f)

        val kp = if (t.enemyType.isAirborne) 2.2f else 2.6f
        val damping = if (t.enemyType.isAirborne) 2.35f else 3.4f

        val gx = t.targetGoalX - t.x
        val gz = t.targetGoalZ - t.z
        val gy = if (t.enemyType.isAirborne) (t.targetGoalY - t.y) else 0f

        var ax = gx * kp - t.vx * damping
        var az = gz * kp - t.vz * damping
        var ay = gy * 2.8f - t.vy * 2.6f

        // Real-world environment obstacle avoidance: steer gently toward lower-clutter camera side!
        if (adaptiveEnvEnabled && t.enemyType.isAirborne && env.isCameraSampled) {
            val headRad = Math.toRadians(playerHeadingDeg.toDouble()).toFloat()
            val rightX = cos(headRad)
            val rightZ = sin(headRad)
            val lateralBias = (env.obstacleLeft - env.obstacleRight) * 3.4f // positive pushes RIGHT
            ax += rightX * lateralBias
            az += rightZ * lateralBias
            // Higher center clutter nudges airborne drones slightly upward so they hover "above" real objects
            if (env.obstacleCenter > 0.45f) {
                ay += (env.obstacleCenter - 0.40f) * 3.0f
            }
        }

        // Solid 3D Arena Pillar Repulsion (prevents ghosting/clipping through pillars!)
        for (p in pillars) {
            val halfW = p.width * 0.5f + if (t.enemyType == EnemyType.BOSS) 2.1f else 1.25f
            val halfD = p.depth * 0.5f + if (t.enemyType == EnemyType.BOSS) 2.1f else 1.25f
            val dx = t.x - p.x
            val dz = t.z - p.z
            if (abs(dx) < halfW && abs(dz) < halfD && t.y < p.height + 1.0f) {
                val pushX = if (dx >= 0f) (halfW - dx) else -(halfW + dx)
                val pushZ = if (dz >= 0f) (halfD - dz) else -(halfD + dz)
                if (abs(pushX) < abs(pushZ)) {
                    ax += pushX * 14f
                } else {
                    az += pushZ * 14f
                }
                if (t.enemyType.isAirborne) {
                    ay += 3.2f
                }
            }
        }

        // Inter-drone separation force (prevents drones from overlapping/ghosting into each other!)
        for (other in allTargets) {
            if (!other.alive || other.id == t.id) continue
            val dx = t.x - other.x
            val dy = t.y - other.y
            val dz = t.z - other.z
            val d2 = dx * dx + dy * dy + dz * dz
            val minSep = if (t.enemyType == EnemyType.BOSS || other.enemyType == EnemyType.BOSS) 3.4f else 2.15f
            if (d2 in 0.001f..(minSep * minSep)) {
                val d = sqrt(d2)
                val strength = ((minSep - d) / minSep) * 7.5f
                ax += (dx / d) * strength
                az += (dz / d) * strength
                if (t.enemyType.isAirborne) ay += (dy / d) * strength * 0.6f
            }
        }

        // Integrate velocity & enforce speed cap
        t.vx += ax * dt
        t.vz += az * dt
        if (t.enemyType.isAirborne) t.vy += ay * dt else t.vy = 0f

        val hSpeed = sqrt(t.vx * t.vx + t.vz * t.vz)
        if (hSpeed > maxSpeed) {
            val scale = maxSpeed / hSpeed
            t.vx *= scale
            t.vz *= scale
        }

        // Apply position + arena boundary clamping
        val limit = arenaRadius - 4.2f
        t.x = (t.x + t.vx * dt).coerceIn(-limit, limit)
        t.z = (t.z + t.vz * dt).coerceIn(-limit, limit)

        if (t.enemyType.isAirborne) {
            val baseHoverBob = sin(t.orbitPhase * 1.9f) * 0.08f
            val envAltShift = when (envMode) {
                EnvironmentMode.DAYLIGHT -> 0.55f
                EnvironmentMode.DARK_NEON -> -0.25f
                else -> 0.0f
            }
            val minAlt = if (t.crippled) 0.9f else 1.25f
            val maxAlt = if (t.enemyType == EnemyType.BOSS) 5.2f else 4.9f
            t.y = (t.y + t.vy * dt + baseHoverBob * dt * 2.0f).coerceIn(minAlt, maxAlt + envAltShift * 0.4f)
            if (t.crippled && t.y > 1.35f) {
                t.y -= dt * 0.14f // losing altitude subtly
            }
        } else {
            t.y = 0f
        }

        // 4. Derive realistic Thrust-Vectoring Attitude (pitch, roll, throttle) from actual acceleration!
        val yawToPlayerDeg = Math.toDegrees(atan2((playerX - t.x).toDouble(), (playerZ - t.z).toDouble())).toFloat()
        t.yawDeg = yawToPlayerDeg

        if (t.enemyType.isAirborne) {
            val yawRad = Math.toRadians(yawToPlayerDeg.toDouble()).toFloat()
            val fwdX = sin(yawRad)
            val fwdZ = cos(yawRad)
            val sideX = cos(yawRad)
            val sideZ = -sin(yawRad)

            val fwdAccel = ax * fwdX + az * fwdZ
            val sideAccel = ax * sideX + az * sideZ
            val wobble = if (t.crippled) sin(t.orbitPhase * 9.5f) * 14f else 0f

            val desiredPitch = (-fwdAccel * 2.6f + wobble * 0.6f).coerceIn(-28f, 28f)
            val desiredRoll = (sideAccel * 3.1f + wobble).coerceIn(-36f, 36f)
            val desiredThrottle = (0.48f + (ay * 0.08f) + (sqrt(ax * ax + az * az) * 0.045f) + envBright * 0.10f).coerceIn(0.28f, 1.0f)

            val attAlpha = (dt * 7.5f).coerceAtMost(1f)
            t.pitchDeg += (desiredPitch - t.pitchDeg) * attAlpha
            t.rollDeg += (desiredRoll - t.rollDeg) * attAlpha
            t.throttle += (desiredThrottle - t.throttle) * (dt * 6f).coerceAtMost(1f)

            // Emit smoke/sparks when crippled!
            if (t.crippled && t.smokeCooldownSec <= 0f) {
                t.smokeCooldownSec = 0.16f + Random.nextFloat() * 0.14f
                callbacks.onEmitSmoke(t.x, t.y + 0.08f, t.z, Random.nextFloat() < 0.45f)
            }
        } else {
            t.pitchDeg *= (1f - (dt * 8f).coerceAtMost(1f))
            t.rollDeg *= (1f - (dt * 8f).coerceAtMost(1f))
            t.throttle = 0.4f
        }

        // 5. Predictive Targeting & Physical 3D Plasma Projectile Firing
        if (playerAlive && distToPlayer < 30f && t.enemyType != EnemyType.SHIELD_DRONE) {
            if (t.telegraphSec > 0f) {
                t.telegraphSec -= dt
                if (t.telegraphSec <= 0f) {
                    fireProjectileAtPlayer(t, playerX, playerY, playerZ, playerVelX, playerVelZ, envMode, callbacks)
                    t.fireCooldownSec = when (t.enemyType) {
                        EnemyType.BOSS -> 2.1f + Random.nextFloat() * 0.9f
                        EnemyType.SWARM_MICRO -> 3.0f + Random.nextFloat() * 1.2f
                        EnemyType.SCOUT_DRONE -> 3.4f + Random.nextFloat() * 1.4f
                        else -> (if (t.isElite) 3.1f else 4.2f) + Random.nextFloat() * 1.8f
                    }
                }
            } else {
                t.fireCooldownSec -= dt
                if (t.fireCooldownSec <= 0f) {
                    t.aiState = DroneAiState.ATTACK
                    t.telegraphSec = when (t.enemyType) {
                        EnemyType.BOSS -> 0.85f
                        EnemyType.SWARM_MICRO -> 0.65f
                        else -> 0.95f
                    }
                }
            }
        } else if (t.telegraphSec > 0f) {
            t.telegraphSec = 0f
        }
    }

    private fun chooseNextState(
        t: TargetEntity,
        allTargets: List<TargetEntity>,
        pillars: List<CoverPillar>,
        distToPlayer: Float,
        envMode: EnvironmentMode,
        playerAlive: Boolean
    ): DroneAiState {
        if (!playerAlive) return DroneAiState.PATROL
        if (t.crippled && pillars.isNotEmpty() && Random.nextFloat() < 0.65f) {
            return DroneAiState.COVER
        }
        return when (t.enemyType) {
            EnemyType.SHIELD_DRONE -> {
                val hasAlly = allTargets.any { it.alive && it.id != t.id && it.team == t.team }
                if (hasAlly) DroneAiState.SHIELDING else DroneAiState.FLANK
            }
            EnemyType.SWARM_MICRO -> if (distToPlayer > 7f && Random.nextFloat() < 0.6f) DroneAiState.DIVE else DroneAiState.FLANK
            EnemyType.SCOUT_DRONE -> if (Random.nextFloat() < 0.55f) DroneAiState.FLANK else DroneAiState.SCAN
            EnemyType.BOSS -> if (Random.nextFloat() < 0.45f) DroneAiState.ATTACK else DroneAiState.FLANK
            else -> {
                val r = Random.nextFloat()
                when {
                    envMode == EnvironmentMode.DARK_NEON && r < 0.35f -> DroneAiState.SCAN
                    pillars.isNotEmpty() && r < 0.50f -> DroneAiState.COVER
                    r < 0.78f -> DroneAiState.FLANK
                    else -> DroneAiState.PATROL
                }
            }
        }
    }

    private fun pickStateGoal(
        t: TargetEntity,
        allTargets: List<TargetEntity>,
        pillars: List<CoverPillar>,
        env: EnvironmentProfile,
        adaptiveEnvEnabled: Boolean,
        arenaRadius: Float,
        playerX: Float,
        playerZ: Float,
        playerHeadingDeg: Float
    ) {
        val lim = arenaRadius - 5.2f
        val altBase = when (t.enemyType) {
            EnemyType.BOSS -> 3.6f
            EnemyType.SCOUT_DRONE -> 2.8f
            EnemyType.SWARM_MICRO -> 2.0f
            EnemyType.SHIELD_DRONE -> 3.1f
            EnemyType.COMBAT_DRONE -> 2.4f
            else -> 0f
        }
        val envAltBoost = if (adaptiveEnvEnabled && env.mode == EnvironmentMode.DAYLIGHT) 0.6f else 0f

        when (t.aiState) {
            DroneAiState.COVER -> {
                val bestPillar = pillars.minByOrNull { GeoMath.dist2D(t.x, t.z, it.x, it.z) }
                if (bestPillar != null) {
                    val awayX = bestPillar.x - playerX
                    val awayZ = bestPillar.z - playerZ
                    val len = sqrt(awayX * awayX + awayZ * awayZ).coerceAtLeast(0.1f)
                    t.targetGoalX = (bestPillar.x + awayX / len * (bestPillar.width * 0.5f + 2.1f)).coerceIn(-lim, lim)
                    t.targetGoalZ = (bestPillar.z + awayZ / len * (bestPillar.depth * 0.5f + 2.1f)).coerceIn(-lim, lim)
                    t.targetGoalY = (altBase - 0.5f + envAltBoost).coerceAtLeast(1.3f)
                    return
                }
            }
            DroneAiState.FLANK -> {
                val bearingToDrone = atan2((t.x - playerX).toDouble(), (-(t.z - playerZ)).toDouble()).toFloat()
                // Bias flanking side toward whichever side of camera view is LESS cluttered!
                val dir = if (adaptiveEnvEnabled && env.isCameraSampled) {
                    if (env.obstacleLeft < env.obstacleRight) -1f else 1f
                } else if (Random.nextBoolean()) 1f else -1f
                val flankAngle = bearingToDrone + dir * (0.65f + Random.nextFloat() * 0.55f)
                val targetDist = when (t.enemyType) {
                    EnemyType.SWARM_MICRO -> 6.5f + Random.nextFloat() * 4f
                    EnemyType.BOSS -> 11f + Random.nextFloat() * 5f
                    else -> 8.5f + Random.nextFloat() * 6.5f
                }
                t.targetGoalX = (playerX + sin(flankAngle) * targetDist).coerceIn(-lim, lim)
                t.targetGoalZ = (playerZ - cos(flankAngle) * targetDist).coerceIn(-lim, lim)
                t.targetGoalY = altBase + envAltBoost + (Random.nextFloat() - 0.5f) * 1.1f
                return
            }
            DroneAiState.DIVE -> {
                val headRad = Math.toRadians(playerHeadingDeg.toDouble()).toFloat()
                val offset = (Random.nextFloat() - 0.5f) * 4f
                t.targetGoalX = (playerX + sin(headRad) * 5.2f + cos(headRad) * offset).coerceIn(-lim, lim)
                t.targetGoalZ = (playerZ - cos(headRad) * 5.2f + sin(headRad) * offset).coerceIn(-lim, lim)
                t.targetGoalY = 1.65f + Random.nextFloat() * 0.9f
                return
            }
            DroneAiState.SCAN -> {
                t.targetGoalX = (t.anchorX + (Random.nextFloat() - 0.5f) * 6.5f).coerceIn(-lim, lim)
                t.targetGoalZ = (t.anchorZ + (Random.nextFloat() - 0.5f) * 6.5f).coerceIn(-lim, lim)
                t.targetGoalY = altBase + 0.45f + envAltBoost
                return
            }
            else -> Unit
        }
        val a = Random.nextFloat() * (PI * 2.0).toFloat()
        val r = 2.0f + Random.nextFloat() * t.orbitRadiusX
        t.targetGoalX = (t.anchorX + cos(a) * r).coerceIn(-lim, lim)
        t.targetGoalZ = (t.anchorZ + sin(a) * r).coerceIn(-lim, lim)
        t.targetGoalY = altBase + envAltBoost + sin(a) * 0.65f
    }

    private fun fireProjectileAtPlayer(
        t: TargetEntity,
        playerX: Float,
        playerY: Float,
        playerZ: Float,
        playerVelX: Float,
        playerVelZ: Float,
        envMode: EnvironmentMode,
        callbacks: TickCallbacks
    ) {
        val originY = if (t.isOperator) t.y + 1.25f else (t.y - 0.14f)
        val projSpeed = when (t.enemyType) {
            EnemyType.BOSS -> 16.5f
            EnemyType.SCOUT_DRONE -> 15.5f
            EnemyType.SWARM_MICRO -> 14.0f
            else -> 13.5f
        }
        val dist = GeoMath.dist3D(t.x, originY, t.z, playerX, playerY - 0.15f, playerZ).coerceAtLeast(0.5f)
        val travelTime = (dist / projSpeed).coerceIn(0.1f, 1.4f)
        // Predictive lead against real-world walking velocity (slightly forgiving!)
        val leadFactor = if (envMode == EnvironmentMode.DARK_NEON) 0.45f else 0.62f
        val aimX = playerX + playerVelX * travelTime * leadFactor + (Random.nextFloat() - 0.5f) * 0.55f
        val aimY = (playerY - 0.18f) + (Random.nextFloat() - 0.5f) * 0.25f
        val aimZ = playerZ + playerVelZ * travelTime * leadFactor + (Random.nextFloat() - 0.5f) * 0.55f

        val dx = aimX - t.x
        val dy = aimY - originY
        val dz = aimZ - t.z
        val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.1f)
        val colorHex = when (t.enemyType) {
            EnemyType.BOSS -> 0xFBBF24L
            EnemyType.SCOUT_DRONE -> 0xE879F9L
            EnemyType.SWARM_MICRO -> 0xFB923CL
            else -> if (t.team == TeamId.BLUE) 0x38BDF8L else 0xF43F5EL
        }
        callbacks.onSpawnProjectile(
            EnemyProjectile(
                id = projectileSeq++,
                sourceId = t.id,
                sourceName = t.name,
                x = t.x + (dx / len) * 0.55f,
                y = originY,
                z = t.z + (dz / len) * 0.55f,
                vx = (dx / len) * projSpeed,
                vy = (dy / len) * projSpeed,
                vz = (dz / len) * projSpeed,
                damage = t.enemyType.dmg,
                colorHex = colorHex,
                lifeSec = 2.8f
            )
        )
    }
}
