package com.example.model

import androidx.compose.ui.graphics.Color
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class TeamId(val label: String, val colorHex: Long) {
    RED("RED", 0xFFF43F5E),
    BLUE("BLUE", 0xFF38BDF8),
    FFA("FFA", 0xFFFBBF24)
}

enum class GameMode(val label: String, val shortLabel: String, val description: String) {
    TDM("Team Deathmatch", "TDM", "Fast respawn arena battle with adaptive drones & operators."),
    FFA("Free-For-All", "FFA", "Every striker for themselves. Top kills wins."),
    SPIKE_OPS("Spike Ops", "SPIKE", "Tactical 1-life rounds, Buy Phase credits, plant/defuse Sites A & B.")
}

enum class OrientationMode(val label: String) {
    AUTO("Auto"),
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait")
}

enum class ScreenPhase {
    BOOT,
    TITLE,
    CALIBRATION,
    COUNTDOWN,
    BUY_PHASE,
    PLAYING,
    ROUND_END,
    POST_MATCH
}

enum class EnvironmentMode(val label: String, val badgeColorHex: Long) {
    DARK_NEON("DARK NEON", 0xFF22D3EE),
    INDOOR_AMBIENT("INDOOR", 0xFFFBBF24),
    DAYLIGHT("DAYLIGHT", 0xFF4ADE80),
    HIGH_CONTRAST("DUSK / HI-C", 0xFFC084FC)
}

enum class QualityTier(val label: String, val maxParticles: Int, val drawScanCones: Boolean, val drawGroundShadows: Boolean, val dustCount: Int) {
    HIGH("ULTRA 3D", 48, true, true, 90),
    BALANCED("BALANCED", 28, true, true, 54),
    FAST("PERF 60", 14, false, true, 24)
}

/**
 * Live real-world environment snapshot fused from CameraX ImageAnalysis + ambient lux sensor.
 * Directly drives both the OpenGL ES 3.0 lighting/fog shader AND autonomous Drone AI steering.
 */
data class EnvironmentProfile(
    val mode: EnvironmentMode = EnvironmentMode.DARK_NEON,
    val brightness: Float = 0.25f,         // 0 (pitch dark) .. 1 (bright sunlight)
    val lux: Float = -1f,                  // hardware lux sensor (-1 if unavailable)
    val lightTintR: Float = 0.52f,
    val lightTintG: Float = 0.72f,
    val lightTintB: Float = 1.0f,
    val obstacleLeft: Float = 0.15f,       // 0..1 edge/clutter density in left camera third
    val obstacleCenter: Float = 0.15f,     // 0..1 edge/clutter density in center camera third
    val obstacleRight: Float = 0.15f,      // 0..1 edge/clutter density in right camera third
    val motionEnergy: Float = 0.0f,        // 0..1 real-world camera frame motion delta
    val isCameraSampled: Boolean = false
) {
    val dominantObstacleSector: Int
        get() = when {
            obstacleLeft >= obstacleCenter && obstacleLeft >= obstacleRight -> -1
            obstacleRight >= obstacleCenter && obstacleRight >= obstacleLeft -> 1
            else -> 0
        }
}

enum class DroneAiState(val label: String) {
    PATROL("PATROL"),
    SCAN("SCAN"),
    FLANK("FLANK"),
    EVADE("EVADE"),
    COVER("COVER"),
    ATTACK("ATTACK"),
    DIVE("DIVE"),
    SHIELDING("LINK"),
    CRIPPLED("DAMAGED")
}

enum class EnemyType(val label: String, val isAirborne: Boolean, val baseHp: Int, val baseShield: Int, val dmg: Int) {
    SOLDIER("SOLDIER", false, 100, 40, 11),
    COMBAT_DRONE("COMBAT DRONE", true, 90, 30, 9),
    SCOUT_DRONE("SCOUT DRONE", true, 60, 18, 7),
    SHIELD_DRONE("AEGIS DRONE", true, 80, 55, 6),
    SWARM_MICRO("MICRO SWARM", true, 38, 0, 5),
    ROBOT("MECH BOT", false, 150, 60, 13),
    BOSS("VALKYRIE BOSS", true, 380, 150, 18)
}

enum class ArenaMapId(
    val displayName: String,
    val shortName: String,
    val tagline: String,
    val accentHex: Long,
    val arenaRadius: Float,
    val siteA: Pair<Float, Float>,
    val siteB: Pair<Float, Float>
) {
    NEON_GRID(
        "Neon Grid Plaza", "NEON GRID", "Balanced cyber courtyard · mixed drones & cover pillars",
        0xFF22D3EE, 34f, Pair(-10.5f, -15.5f), Pair(11.5f, -14.0f)
    ),
    SKYLINE_ROOF(
        "Skyline Helipad", "SKYLINE", "Wide open rooftop · scout & Aegis shield drone squads",
        0xFFA855F7, 38f, Pair(-14.0f, -17.0f), Pair(14.5f, -15.5f)
    ),
    REACTOR_CORE(
        "Reactor Core Vault", "REACTOR", "Tight CQB foundry · heavy mechs, micro swarms & cover",
        0xFFFB923C, 28f, Pair(-8.5f, -11.5f), Pair(8.5f, -11.5f)
    ),
    CYBER_DOCKS(
        "Cyber Freight Docks", "DOCKS", "Open harbor yard · Valkyrie Boss & golden airdrops",
        0xFF4ADE80, 36f, Pair(-13.0f, -13.0f), Pair(12.0f, -16.5f)
    );

    val accentColor: Color get() = Color(accentHex)
}

enum class WeaponId(
    val displayName: String,
    val shortName: String,
    val category: String,
    val colorHex: Long,
    val damage: Int,
    val pellets: Int,
    val burstCount: Int,
    val clipSize: Int,
    val maxReserve: Int,
    val fireRateMs: Long,
    val reloadMs: Long,
    val automatic: Boolean,
    val recoil: Float,
    val heavyShake: Boolean,
    val headshotMult: Float,
    val limbMult: Float,
    val rangeM: Float,
    val adsFovDelta: Float,
    val creditCost: Int,
    val hasOverheat: Boolean = false,
    val chainsLightning: Boolean = false,
    val mechanicTag: String
) {
    PULSE_BLASTER(
        "MX-9 Tactical Pistol", "MX-9", "SIDEARM", 0xFF22D3EE,
        22, 1, 1, 12, 96, 200, 1050, false, 0.14f, false, 2.2f, 0.78f, 80f, 10f, 0,
        mechanicTag = "Starter sidearm · crisp slide kick"
    ),
    VIPER_SMG(
        "Viper-45 Vector SMG", "VIPER", "SMG", 0xFFFACC15,
        15, 1, 1, 28, 140, 82, 1300, true, 0.095f, false, 2.0f, 0.75f, 55f, 11f, 1200,
        mechanicTag = "High-RPM close-quarters shredder"
    ),
    BREACHER_SHOTGUN(
        "Breacher-12 Shotgun", "M12", "SHOTGUN", 0xFFFB923C,
        10, 5, 1, 6, 30, 620, 1650, false, 0.34f, true, 1.8f, 0.75f, 34f, 8f, 1600,
        mechanicTag = "5-pellet pump spread"
    ),
    MK18_CARBINE(
        "MK-18 Rail Carbine", "MK-18", "RIFLE", 0xFF38BDF8,
        26, 1, 1, 30, 150, 120, 1450, true, 0.14f, false, 2.3f, 0.78f, 95f, 15f, 2500,
        mechanicTag = "Balanced precision rifle"
    ),
    LANCER_SNIPER(
        "Lancer-88 Rail Sniper", "LANCER", "SNIPER", 0xFFC084FC,
        85, 1, 1, 4, 20, 1050, 2000, false, 0.42f, true, 2.5f, 0.80f, 140f, 26f, 3900,
        mechanicTag = "8X scope · piercing beam"
    ),
    HYDRA_CANNON(
        "Hydra-6 Rotary Cannon", "HYDRA", "HEAVY", 0xFF4ADE80,
        15, 1, 1, 45, 180, 74, 1950, true, 0.09f, false, 1.9f, 0.75f, 75f, 9f, 3200,
        mechanicTag = "Spinning 6-barrel energy drum"
    ),
    AETHER_PLASMA(
        "Aether-X Plasma Rifle", "AETHER", "FUTURE", 0xFF00F5D4,
        29, 1, 1, 24, 120, 130, 1500, true, 0.11f, false, 2.25f, 0.80f, 95f, 16f, 2900,
        hasOverheat = true,
        mechanicTag = "Thermal core · rapid cool venting"
    ),
    CHRONO_DMR(
        "Chrono-7 Pulse DMR", "CHRONO", "FUTURE", 0xFFE879F9,
        24, 1, 3, 18, 90, 390, 1550, false, 0.18f, false, 2.4f, 0.82f, 115f, 19f, 2700,
        mechanicTag = "3-round hyper-accurate burst"
    ),
    NOVA_ARC(
        "Nova-V Arc Cannon", "NOVA", "FUTURE", 0xFF60A5FA,
        36, 1, 1, 10, 50, 340, 1750, false, 0.22f, true, 2.0f, 0.85f, 65f, 12f, 3500,
        chainsLightning = true,
        mechanicTag = "Chain lightning arcs to nearby foes"
    );

    val color: Color get() = Color(colorHex)
}

enum class HitZone(val label: String, val colorHex: Long) {
    HEAD("HEADSHOT", 0xFFFACC15),
    TORSO("BODY", 0xFFFFFFFF),
    LIMB("LIMB", 0xFF94A3B8)
}

enum class CrosshairStyle(val label: String) {
    CROSS("Cross"),
    DOT("Dot"),
    CHEVRON("Chevron"),
    CIRCLE("Circle")
}

enum class FireButtonStyle(val label: String) {
    BULLET("Bullet"),
    TACTICAL("Tactical"),
    TRIGGER("Trigger"),
    ORB("Core")
}

enum class HitSoundStyle(val label: String) {
    CRISP("Crisp"),
    ARCADE("Arcade"),
    HEAVY("Heavy")
}

enum class ScopeReticleStyle(val label: String) {
    AUTO("Weapon Auto"),
    MIL_DOT("Mil-Dot 8X"),
    CHEVRON("ACOG Chevron"),
    DUPLEX("Duplex 4X"),
    HOLO_BOX("Holo Box"),
    PLASMA_GRID("Plasma Grid"),
    CROSS_DOT("Cross Dot"),
    TRI_RING("Tri-Ring")
}

enum class MovementMode(val label: String, val desc: String) {
    REAL_LIFE("Walk Only", "Move with real-life footsteps (PDR / GPS)"),
    JOYSTICK("Joystick Only", "Play from one fixed spot with 360° stick"),
    HYBRID("Both Active", "Footsteps AND 360° Joystick both work")
}

enum class JoystickStyle(val label: String) {
    ANALOG("360° Stick"),
    DPAD("4-Way Pad")
}

enum class WeaponAnimStyle(val label: String) {
    TACTICAL("Tactical"),
    HEAVY_KICK("Heavy Kick"),
    SNAP_SMOOTH("Smooth"),
    CYBER_FLOAT("Cyber Hover")
}

enum class AudioPackStyle(val label: String) {
    TACTICAL("Tactical"),
    SCIFI_SYNTH("Sci-Fi"),
    ARCADE_RETRO("Arcade"),
    SILENCED_OPS("Silenced")
}

enum class LootType(
    val label: String,
    val shortLabel: String,
    val effectText: String,
    val colorHex: Long,
    val weaponId: WeaponId? = null
) {
    HEALTH("Medkit", "HP", "+50 HP", 0xFF22C55E),
    SHIELD("Shield Cell", "SHD", "+50 Shield", 0xFF38BDF8),
    AMMO("Ammo Crate", "AMMO", "Full Refill", 0xFFFACC15),
    DAMAGE_BOOST("Overcharge", "DMG", "1.5x DMG · 15s", 0xFFF43F5E),
    SPEED_BOOST("Overdrive", "SPD", "1.6x Speed · 15s", 0xFF06B6D4),
    VIPER_SMG("Viper-45 SMG", "VIPER", "Equip SMG", 0xFFFACC15, WeaponId.VIPER_SMG),
    BREACHER_SHOTGUN("Breacher-12", "M12", "Equip Shotgun", 0xFFFB923C, WeaponId.BREACHER_SHOTGUN),
    MK18_CARBINE("MK-18 Carbine", "MK18", "Equip Carbine", 0xFF38BDF8, WeaponId.MK18_CARBINE),
    LANCER_SNIPER("Lancer-88 Rail", "RAIL", "Equip Sniper", 0xFFC084FC, WeaponId.LANCER_SNIPER),
    HYDRA_CANNON("Hydra-6 Cannon", "HYDRA", "Equip Heavy", 0xFF4ADE80, WeaponId.HYDRA_CANNON),
    AETHER_PLASMA("Aether-X Plasma", "AETHER", "Equip Plasma", 0xFF00F5D4, WeaponId.AETHER_PLASMA),
    CHRONO_DMR("Chrono-7 DMR", "CHRONO", "Equip DMR", 0xFFE879F9, WeaponId.CHRONO_DMR),
    NOVA_ARC("Nova-V Arc", "NOVA", "Equip Arc Gun", 0xFF60A5FA, WeaponId.NOVA_ARC),
    AIRDROP("Golden Airdrop", "DROP", "Full Heal + Future Gun", 0xFFFBBF24);

    val color: Color get() = Color(colorHex)
    val isWeapon: Boolean get() = weaponId != null
}

data class GameSettings(
    val touchSensitivity: Float = 1.0f,
    val adsSensitivity: Float = 0.65f,
    val scopeSensitivity: Float = 0.45f,
    val gyroEnabled: Boolean = true,
    val gyroSensitivity: Float = 1.0f,
    val invertY: Boolean = false,
    val cameraEnabled: Boolean = true,
    val orientationMode: OrientationMode = OrientationMode.LANDSCAPE,
    val crosshairStyle: CrosshairStyle = CrosshairStyle.CROSS,
    val crosshairColorHex: Long = 0xFF22D3EE,
    val crosshairSize: Float = 1.0f,
    val fireButtonStyle: FireButtonStyle = FireButtonStyle.BULLET,
    val fireButtonSizeDp: Int = 96,
    val leftHanded: Boolean = false,
    val accentColorHex: Long = 0xFF22D3EE,
    val hudOpacity: Float = 0.92f,
    val uiScale: Float = 1.0f,
    val showCompass: Boolean = true,
    val showEdgeArrows: Boolean = true,
    val showTelemetry: Boolean = true,
    val showKillFeed: Boolean = true,
    val showWeaponBar: Boolean = true,
    val showWorldGrid: Boolean = true,
    val gridOpacity: Float = 0.45f,
    val hitSoundStyle: HitSoundStyle = HitSoundStyle.CRISP,
    val scopeOverlay: Boolean = true,
    val bulletTracers: Boolean = true,
    val autoReload: Boolean = true,
    val autoCollect: Boolean = false,
    val showMoveStick: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val masterVolume: Float = 0.85f,
    val fov: Float = 62f,
    val unlockAllPractice: Boolean = false,
    // Upgraded Drone & 6DoF Engine settings
    val pdrWalkEnabled: Boolean = true,
    val adaptiveEnvEnabled: Boolean = true,
    val autoQualityEnabled: Boolean = true,
    val dronePhysicsIntensity: Float = 1.0f,
    // Full Camera, 4-Way Movement, Scope & Gun Customization
    val trueArLock: Boolean = true,
    val stepStrideScale: Float = 1.0f,
    val stepSensitivity: Float = 1.0f,
    val gyroSmoothing: Float = 0.45f,
    val cameraYawTrimDeg: Float = 0f,
    val cameraScrimAlpha: Float = 0.22f,
    val scopeReticleStyle: ScopeReticleStyle = ScopeReticleStyle.AUTO,
    val scopeZoomMult: Float = 1.0f,
    val scopeVignetteAlpha: Float = 0.88f,
    val scopeBreathSway: Boolean = true,
    val holdToAds: Boolean = false,
    val autoFireOnLock: Boolean = false,
    val muzzleFlashEnabled: Boolean = true,
    val weaponScale: Float = 1.0f,
    val weaponHipOffsetX: Float = 0.0f,
    val weaponHipOffsetY: Float = 0.0f,
    val hitmarkerScale: Float = 1.0f,
    val screenShakeMult: Float = 1.0f,
    val damageFlashAlpha: Float = 0.65f,
    val weaponBarScale: Float = 1.0f,
    // Dual Movement Mode (Real-Life Walk / Joystick Only / Both) + Weapon Anim / Audio / Scope Style
    val movementMode: MovementMode = MovementMode.HYBRID,
    val joystickStyle: JoystickStyle = JoystickStyle.ANALOG,
    val joystickSizeDp: Int = 116,
    val joystickSpeedMult: Float = 1.0f,
    val weaponAnimStyle: WeaponAnimStyle = WeaponAnimStyle.TACTICAL,
    val audioPackStyle: AudioPackStyle = AudioPackStyle.TACTICAL,
    val scopeColorHex: Long = 0L, // 0 = auto match weapon color
    val scopeThickness: Float = 1.0f,
    val scopeScale: Float = 1.0f,
    val showMuzzleSparks: Boolean = true
)

data class Vec3(val x: Float, val y: Float, val z: Float)

data class CoverPillar(
    val id: String,
    val x: Float,
    val z: Float,
    val width: Float,
    val height: Float,
    val depth: Float,
    val isTall: Boolean = height >= 2.2f,
    val colorHex: Long = 0xFF22D3EE
)

data class EnemyProjectile(
    val id: Long,
    val sourceId: String,
    val sourceName: String,
    var x: Float,
    var y: Float,
    var z: Float,
    val vx: Float,
    val vy: Float,
    val vz: Float,
    val damage: Int,
    val colorHex: Long,
    var lifeSec: Float,
    val maxLifeSec: Float = 3.2f
)

data class ArenaSector(
    val id: String,
    val name: String,
    val shortName: String,
    val colorHex: Long,
    val x: Float,
    val z: Float,
    val radius: Float
)

data class SpikeSite(
    val id: String,
    val label: String,
    val x: Float,
    val z: Float,
    val radius: Float = 4.2f
)

enum class SpikeState {
    CARRIED,
    PLANTED,
    DEFUSED,
    DETONATED
}

data class TargetEntity(
    val id: String,
    val name: String,
    val isOperator: Boolean,
    val isElite: Boolean,
    val team: TeamId,
    var anchorX: Float,
    var anchorY: Float,
    var anchorZ: Float,
    var x: Float,
    var y: Float,
    var z: Float,
    var yawDeg: Float,
    var hp: Int,
    var maxHp: Int,
    var shield: Int,
    var maxShield: Int,
    var alive: Boolean = true,
    var respawnAtMs: Long = 0L,
    var orbitPhase: Float = 0f,
    var orbitSpeed: Float = 0.7f,
    var orbitRadiusX: Float = 2.6f,
    var orbitRadiusY: Float = 0.65f,
    var fireCooldownSec: Float = 3.0f,
    var telegraphSec: Float = 0f,
    var hitFlashSec: Float = 0f,
    var lastHitZone: HitZone = HitZone.TORSO,
    val enemyType: EnemyType = if (isOperator) EnemyType.SOLDIER else EnemyType.COMBAT_DRONE,
    var deathBurstSec: Float = 0f,
    // Upgraded 6DoF Rigid-Body-Inspired Drone Physics & AI State
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var pitchDeg: Float = 0f,
    var rollDeg: Float = 0f,
    var throttle: Float = 0.55f,        // 0..1 rotor thrust & glow output
    var scanSweepDeg: Float = 0f,       // gimbaled turret/scanner sweep
    var aiState: DroneAiState = DroneAiState.PATROL,
    var stateTimerSec: Float = 2.0f,
    var evadeCooldownSec: Float = 0f,
    var targetGoalX: Float = anchorX,
    var targetGoalY: Float = anchorY,
    var targetGoalZ: Float = anchorZ,
    var crippled: Boolean = false,
    var shieldedById: String? = null,
    var smokeCooldownSec: Float = 0f
)

data class GroundPickup(
    val id: String,
    val type: LootType,
    val x: Float,
    val z: Float,
    val sectorName: String,
    val spawnedAtMs: Long,
    val isAirdrop: Boolean = false
)

data class KillFeedEntry(
    val id: Long,
    val killer: String,
    val killerTeam: TeamId,
    val victim: String,
    val victimTeam: TeamId,
    val weaponShort: String,
    val isHeadshot: Boolean
)

data class FloatingHit(
    val id: Long,
    val text: String,
    val isCrit: Boolean,
    val colorHex: Long,
    val offsetX: Float,
    val offsetY: Float,
    val createdAtMs: Long
)

data class WeaponAmmoState(
    val clip: Int,
    val reserve: Int
)

data class CareerStats(
    val matches: Int = 0,
    val kills: Int = 0,
    val headshots: Int = 0,
    val bestStreak: Int = 0,
    val spikeRoundsWon: Int = 0,
    val lootCollected: Int = 0
)

data class ScoreboardRow(
    val name: String,
    val team: TeamId,
    val isYou: Boolean,
    val kills: Int,
    val deaths: Int,
    val headshots: Int,
    val damage: Int
)

data class GameUiState(
    val phase: ScreenPhase = ScreenPhase.BOOT,
    val mode: GameMode = GameMode.SPIKE_OPS,
    val selectedMap: ArenaMapId = ArenaMapId.NEON_GRID,
    val selectedWeapon: WeaponId = WeaponId.PULSE_BLASTER,
    val ownedWeapons: List<WeaponId> = listOf(WeaponId.PULSE_BLASTER),
    val ammoMap: Map<WeaponId, WeaponAmmoState> = defaultAmmoMap(),
    val hp: Int = 100,
    val maxHp: Int = 100,
    val shield: Int = 50,
    val maxShield: Int = 75,
    val alive: Boolean = true,
    val respawnLeftSec: Float = 0f,
    val heatLevel: Float = 0f,
    val overheated: Boolean = false,
    val reloading: Boolean = false,
    val reloadProgress: Float = 0f,
    val isAds: Boolean = false,
    val empCharge: Int = 35,
    val dashCooldownFrac: Float = 0f,
    val dmgBoostLeftSec: Float = 0f,
    val spdBoostLeftSec: Float = 0f,
    val kills: Int = 0,
    val deaths: Int = 0,
    val headshots: Int = 0,
    val shotsHit: Int = 0,
    val damageDealt: Int = 0,
    val lootCollected: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val redScore: Int = 0,
    val blueScore: Int = 0,
    val roundNumber: Int = 1,
    val roundsToWin: Int = 5,
    val credits: Int = 800,
    val spikeState: SpikeState = SpikeState.CARRIED,
    val spikeSiteId: String? = null,
    val spikeTimerSec: Float = 35f,
    val spikeActionProgress: Float = 0f,
    val spikeActionLabel: String? = null,
    val nearSiteId: String? = null,
    val lastRoundBanner: String? = null,
    val timeLeftSec: Float = 180f,
    val countdownSec: Int = 3,
    val buyPhaseLeftSec: Float = 12f,
    val playerX: Float = 0f,
    val playerZ: Float = 0f,
    val headingDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val arenaRadius: Float = 34f,
    val currentSector: String = "CORE HUB",
    val sectors: List<ArenaSector> = emptyList(),
    val sites: List<SpikeSite> = emptyList(),
    val pillars: List<CoverPillar> = emptyList(),
    val targets: List<TargetEntity> = emptyList(),
    val pickups: List<GroundPickup> = emptyList(),
    val nearestPickup: GroundPickup? = null,
    val nearestPickupDist: Float = 999f,
    val killFeed: List<KillFeedEntry> = emptyList(),
    val floatingHits: List<FloatingHit> = emptyList(),
    val hitmarkerSeq: Long = 0L,
    val hitmarkerCrit: Boolean = false,
    val damageFlashSeq: Long = 0L,
    val empWaveSeq: Long = 0L,
    val dashWaveSeq: Long = 0L,
    val shakeStrength: Float = 0f,
    val lockedTargetName: String? = null,
    val lockedTargetZone: HitZone? = null,
    val lockedTargetDist: Float = 0f,
    val lockedTargetHpPct: Float = 0f,
    val lockedTargetAiState: DroneAiState? = null,
    val lockedTargetShielded: Boolean = false,
    val toastText: String? = null,
    val toastColorHex: Long = 0xFF22D3EE,
    val toastSeq: Long = 0L,
    val gpsActive: Boolean = false,
    val gpsAccuracyM: Float = -1f,
    val distanceWalkedM: Float = 0f,
    val walkingSpeedMps: Float = 0f,
    val pdrSteps: Int = 0,
    val pdrActive: Boolean = false,
    val lastMoveDirLabel: String = "IDLE",
    val hydraSpoolFrac: Float = 0f,
    val envProfile: EnvironmentProfile = EnvironmentProfile(),
    val qualityTier: QualityTier = QualityTier.HIGH,
    val fpsEstimate: Int = 60,
    val cameraActive: Boolean = false,
    val cameraPermissionGranted: Boolean = false,
    val locationPermissionGranted: Boolean = false,
    val motionSensorReady: Boolean = false,
    val compassReady: Boolean = false,
    val sensorLabel: String = "INITIALIZING",
    val muted: Boolean = false,
    val settings: GameSettings = GameSettings(),
    val careerStats: CareerStats = CareerStats(),
    val scoreboard: List<ScoreboardRow> = emptyList(),
    val matchBanner: String = "VICTORY",
    val matchBannerColorHex: Long = 0xFF22D3EE,
    val showMap: Boolean = false,
    val showSettings: Boolean = false,
    val showArmoryInBuy: Boolean = false,
    val isLandscape: Boolean = true
)

fun defaultAmmoMap(): Map<WeaponId, WeaponAmmoState> =
    WeaponId.entries.associateWith { WeaponAmmoState(it.clipSize, it.maxReserve) }

object GeoMath {
    private const val EARTH_RADIUS_M = 6371000.0

    fun metersOffset(originLat: Double, originLng: Double, lat: Double, lng: Double): Pair<Float, Float> {
        val dLat = Math.toRadians(lat - originLat)
        val dLng = Math.toRadians(lng - originLng)
        val north = dLat * EARTH_RADIUS_M
        val east = dLng * EARTH_RADIUS_M * cos(Math.toRadians(originLat))
        return Pair(east.toFloat(), (-north).toFloat())
    }

    fun angleDiffDeg(from: Float, to: Float): Float {
        var d = (to - from + 540f) % 360f - 180f
        if (d < -180f) d += 360f
        return d
    }

    fun bearingToPoint(px: Float, pz: Float, tx: Float, tz: Float): Float {
        val dx = tx - px
        val dz = tz - pz
        return ((Math.toDegrees(atan2(dx.toDouble(), (-dz).toDouble())).toFloat()) + 360f) % 360f
    }

    fun dist2D(ax: Float, az: Float, bx: Float, bz: Float): Float {
        val dx = ax - bx
        val dz = az - bz
        return sqrt(dx * dx + dz * dz)
    }

    fun dist3D(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float): Float {
        val dx = ax - bx
        val dy = ay - by
        val dz = az - bz
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun formatClock(seconds: Float): String {
        val s = seconds.coerceAtLeast(0f).toInt()
        return "%02d:%02d".format(s / 60, s % 60)
    }
}
