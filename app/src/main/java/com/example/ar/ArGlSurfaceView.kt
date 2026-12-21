package com.example.ar

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig as AndroidEglConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.Matrix
import android.util.Log
import android.view.TextureView
import com.example.model.CoverPillar
import com.example.model.EnemyProjectile
import com.example.model.EnemyType
import com.example.model.EnvironmentProfile
import com.example.model.GroundPickup
import com.example.model.HitZone
import com.example.model.LootType
import com.example.model.QualityTier
import com.example.model.SpikeSite
import com.example.model.SpikeState
import com.example.model.TargetEntity
import com.example.model.TeamId
import com.example.model.Vec3
import com.example.model.WeaponAnimStyle
import com.example.model.WeaponId
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class RayHitResult(
    val targetId: String,
    val zone: HitZone,
    val distance: Float,
    val hitPoint: Vec3,
    val blockedByCover: Boolean = false
)

private class BeamEffect(
    val x1: Float, val y1: Float, val z1: Float,
    val x2: Float, val y2: Float, val z2: Float,
    val r: Float, val g: Float, val b: Float,
    var life: Float,
    val maxLife: Float
)

private class SparkEffect(
    var x: Float, var y: Float, var z: Float,
    var vx: Float, var vy: Float, var vz: Float,
    val r: Float, val g: Float, val b: Float,
    var life: Float,
    val maxLife: Float,
    val gravity: Float = 0f,
    val scale: Float = 1f
)

private class ShockwaveEffect(
    val x: Float, val y: Float, val z: Float,
    val r: Float, val g: Float, val b: Float,
    var life: Float,
    val maxLife: Float,
    val maxRadius: Float
)

private class DustMote(
    val baseX: Float,
    val baseY: Float,
    val baseZ: Float,
    val phase: Float,
    val speed: Float
)

data class RenderSceneSnapshot(
    val playerX: Float = 0f,
    val playerZ: Float = 0f,
    val weapon: WeaponId = WeaponId.PULSE_BLASTER,
    val isAds: Boolean = false,
    val isShowcase: Boolean = true,
    val isPlaying: Boolean = false,
    val fov: Float = 62f,
    val showTracers: Boolean = true,
    val heatLevel: Float = 0f,
    val cameraEnabled: Boolean = true,
    val targets: List<TargetEntity> = emptyList(),
    val pickups: List<GroundPickup> = emptyList(),
    val pillars: List<CoverPillar> = emptyList(),
    val projectiles: List<EnemyProjectile> = emptyList(),
    val sites: List<SpikeSite> = emptyList(),
    val spikeState: SpikeState = SpikeState.CARRIED,
    val spikeSiteId: String? = null,
    val gridAccentHex: Long = 0xFF22D3EE,
    val cameraActive: Boolean = false,
    val showWorldGrid: Boolean = true,
    val gridOpacity: Float = 0.45f,
    val envProfile: EnvironmentProfile = EnvironmentProfile(),
    val adaptiveEnvEnabled: Boolean = true,
    val autoQualityEnabled: Boolean = true,
    val scopeZoomMult: Float = 1.0f,
    val scopeBreathSway: Boolean = true,
    val muzzleFlashEnabled: Boolean = true,
    val weaponScale: Float = 1.0f,
    val weaponHipOffsetX: Float = 0.0f,
    val weaponHipOffsetY: Float = 0.0f,
    val weaponAnimStyle: WeaponAnimStyle = WeaponAnimStyle.TACTICAL,
    val showMuzzleSparks: Boolean = true
)

/**
 * Hardware-composited transparent OpenGL ES 3.0 3D AR viewport on TextureView + EGL14.
 * Upgraded with:
 *  - 24-bit depth buffer fallback (no Z-fighting / ghost overlap!)
 *  - Two-pass rendering: solid OPAQUE pass (depthMask=true, blend=OFF) + translucent/glow VFX pass (depthMask=false)
 *  - Adaptive GLSL 300 es lighting shader (Blinn-Phong specular + Fresnel rim + live Environment tint + distance fog)
 *  - Articulated drone sub-parts (spinning CW/CCW ducted rotors + blur discs + gimbal turret + throttle thruster cones + scan cones)
 *  - 3D Cover Pillars, Sky Conduit Rings, Ground Contact Shadows, Plasma Projectiles, Shockwaves, and Ambient 3D Dust Motes
 *  - Adaptive FPS quality auto-scaler!
 */
class ArGlSurfaceView(
    context: Context,
    sensorTracker: ArSensorTracker
) : TextureView(context), TextureView.SurfaceTextureListener {

    val renderer = NeonArRenderer(sensorTracker)
    private var renderThread: GlRenderThread? = null

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun onResume() {
        renderThread?.setPaused(false)
    }

    fun onPause() {
        renderThread?.setPaused(true)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        stopRenderThread()
        renderThread = GlRenderThread(surface, width, height, renderer).also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderThread?.onResize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stopRenderThread()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onDetachedFromWindow() {
        stopRenderThread()
        super.onDetachedFromWindow()
    }

    private fun stopRenderThread() {
        val t = renderThread ?: return
        renderThread = null
        t.requestExitAndWait()
    }
}

private class GlRenderThread(
    private val surfaceTexture: SurfaceTexture,
    initialWidth: Int,
    initialHeight: Int,
    private val renderer: NeonArRenderer
) : Thread("NeonArGlThread") {

    private val lock = Object()
    private var shouldExit = false
    private var paused = false
    private var width = initialWidth
    private var height = initialHeight
    private var sizeChanged = true

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    fun setPaused(value: Boolean) {
        synchronized(lock) {
            paused = value
            lock.notifyAll()
        }
    }

    fun onResize(newWidth: Int, newHeight: Int) {
        synchronized(lock) {
            width = newWidth
            height = newHeight
            sizeChanged = true
            lock.notifyAll()
        }
    }

    fun requestExitAndWait() {
        synchronized(lock) {
            shouldExit = true
            lock.notifyAll()
        }
        try {
            join(800L)
        } catch (_: InterruptedException) {
            currentThread().interrupt()
        }
    }

    override fun run() {
        if (!initEgl()) return
        try {
            renderer.onSurfaceCreated()
            while (true) {
                val frameStartNs = System.nanoTime()
                var drawW: Int
                var drawH: Int
                var doResize: Boolean
                synchronized(lock) {
                    while (!shouldExit && paused) {
                        try {
                            lock.wait(100L)
                        } catch (_: InterruptedException) {
                            return
                        }
                    }
                    if (shouldExit) return
                    drawW = width
                    drawH = height
                    doResize = sizeChanged
                    sizeChanged = false
                }
                if (drawW > 0 && drawH > 0) {
                    if (doResize) renderer.onSurfaceChanged(drawW, drawH)
                    renderer.onDrawFrame()
                    val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                    if (!swapped) sleepQuietly(16L)
                } else {
                    sleepQuietly(16L)
                }
                val elapsedMs = (System.nanoTime() - frameStartNs) / 1_000_000L
                if (elapsedMs < 16L) sleepQuietly(16L - elapsedMs)
            }
        } finally {
            releaseEgl()
        }
    }

    private fun sleepQuietly(ms: Long) {
        try {
            sleep(ms)
        } catch (_: InterruptedException) {
            currentThread().interrupt()
        }
    }

    private fun chooseBestConfig(): AndroidEglConfig? {
        for (depthBits in intArrayOf(24, 16)) {
            val attribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, depthBits,
                EGL14.EGL_STENCIL_SIZE, 0,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<AndroidEglConfig>(1)
            val numConfigs = IntArray(1)
            if (EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, numConfigs, 0) && configs[0] != null) {
                return configs[0]
            }
        }
        return null
    }

    private fun initEgl(): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay === EGL14.EGL_NO_DISPLAY) return false
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false
        val config = chooseBestConfig() ?: return false
        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (eglContext === EGL14.EGL_NO_CONTEXT) return false
        val surfAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surfaceTexture, surfAttribs, 0)
        if (eglSurface === EGL14.EGL_NO_SURFACE) return false
        return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
    }

    private fun releaseEgl() {
        if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface !== EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext !== EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }
}

class NeonArRenderer(
    private val sensorTracker: ArSensorTracker
) {
    @Volatile var snapshot: RenderSceneSnapshot = RenderSceneSnapshot()
    @Volatile var lastAimLock: Triple<String?, HitZone?, Float> = Triple(null, null, 0f)
        private set
    @Volatile var lastAimId: String? = null
        private set
    @Volatile var lastAimHpPct: Float = 0f
        private set
    @Volatile var currentHeadingDeg: Float = 0f
        private set
    @Volatile var currentPitchDeg: Float = 0f
        private set
    @Volatile var currentQualityTier: QualityTier = QualityTier.HIGH
        private set
    @Volatile var currentFps: Int = 60
        private set

    private var program = 0
    private var lineProgram = 0
    private var uMvpLoc = 0
    private var uModelLoc = 0
    private var uCamPosLoc = 0
    private var uEnvColorLoc = 0
    private var uEnvBrightLoc = 0
    private var uFogDensityLoc = 0
    private var uFlashLoc = 0
    private var uAlphaLoc = 0
    private var uTintLoc = 0
    private var uLineMvpLoc = 0
    private var uLineColorLoc = 0

    // Cached meshes
    private lateinit var droneRedMesh: ProceduralMesh
    private lateinit var droneBlueMesh: ProceduralMesh
    private lateinit var droneGoldMesh: ProceduralMesh
    private lateinit var turretRedMesh: ProceduralMesh
    private lateinit var turretBlueMesh: ProceduralMesh
    private lateinit var turretGoldMesh: ProceduralMesh
    private lateinit var singleRotorMesh: ProceduralMesh
    private lateinit var rotorBlurCyanMesh: ProceduralMesh
    private lateinit var rotorBlurRedMesh: ProceduralMesh
    private lateinit var rotorBlurGoldMesh: ProceduralMesh
    private lateinit var thrusterConeCyanMesh: ProceduralMesh
    private lateinit var thrusterConeRedMesh: ProceduralMesh
    private lateinit var thrusterConeGoldMesh: ProceduralMesh
    private lateinit var scanConeRedMesh: ProceduralMesh
    private lateinit var scanConeCyanMesh: ProceduralMesh
    private lateinit var scoutRedMesh: ProceduralMesh
    private lateinit var scoutGoldMesh: ProceduralMesh
    private lateinit var shieldDroneMesh: ProceduralMesh
    private lateinit var microSwarmMesh: ProceduralMesh
    private lateinit var shieldDomeMesh: ProceduralMesh
    private lateinit var robotRedMesh: ProceduralMesh
    private lateinit var robotGoldMesh: ProceduralMesh
    private lateinit var bossMesh: ProceduralMesh
    private lateinit var bossHaloGoldMesh: ProceduralMesh
    private lateinit var bossHaloRedMesh: ProceduralMesh
    private lateinit var opRedMesh: ProceduralMesh
    private lateinit var opBlueMesh: ProceduralMesh
    private lateinit var opGoldMesh: ProceduralMesh
    private lateinit var pillarMesh: ProceduralMesh
    private lateinit var medkitMesh: ProceduralMesh
    private lateinit var ammoMesh: ProceduralMesh
    private lateinit var shieldMesh: ProceduralMesh
    private lateinit var airdropMesh: ProceduralMesh
    private lateinit var spikeMesh: ProceduralMesh
    private lateinit var siteRingAMesh: ProceduralMesh
    private lateinit var siteRingBMesh: ProceduralMesh
    private lateinit var playerCompassRingMesh: ProceduralMesh
    private lateinit var skyConduitRingMesh: ProceduralMesh
    private lateinit var groundShadowMesh: ProceduralMesh
    private lateinit var projectileOrbMesh: ProceduralMesh
    private lateinit var shockwaveRingMesh: ProceduralMesh
    private val weaponMeshes = HashMap<WeaponId, ProceduralMesh>()
    private val weaponPickupMeshes = HashMap<Long, ProceduralMesh>()
    private lateinit var hydraBarrelsMesh: ProceduralMesh
    private lateinit var barQuadMesh: ProceduralMesh
    private lateinit var sparkCubeMesh: ProceduralMesh
    private lateinit var gridBuffer: FloatBuffer
    private var gridVertexCount = 0

    // Ambient 3D floating environment dust/ember motes for strong 6DoF parallax
    private val dustMotes = List(90) {
        DustMote(
            baseX = (Random.nextFloat() - 0.5f) * 34f,
            baseY = 0.5f + Random.nextFloat() * 5.2f,
            baseZ = (Random.nextFloat() - 0.5f) * 34f,
            phase = Random.nextFloat() * 6.28f,
            speed = 0.4f + Random.nextFloat() * 0.9f
        )
    }

    // Matrices
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val tempBaseMatrix = FloatArray(16)

    // Animation & Adaptive FPS state
    private var lastFrameNs = System.nanoTime()
    private var elapsedSec = 0f
    private var recoilAmount = 0f
    private var muzzleFlashTimer = 0f
    private var reloadTimer = 0f
    private var reloadDuration = 1f
    private var inspectTimer = 0f
    private var adsBlend = 0f
    private var hydraSpinSpeed = 0f
    private var hydraSpinAngle = 0f
    private var pumpRackTimer = 0f
    private var equipTimer = 0f
    private var lastDrawnWeapon: WeaponId = WeaponId.PULSE_BLASTER
    private var aspect = 16f / 9f
    private var currentFov = 62f
    private var avgDtMs = 16.6f

    private var camX = 0f
    private var camY = 1.55f
    private var camZ = 0f

    private val beams = ArrayList<BeamEffect>()
    private val sparks = ArrayList<SparkEffect>()
    private val shockwaves = ArrayList<ShockwaveEffect>()
    private val fxLock = Any()

    private val lineBuf: FloatBuffer = ByteBuffer.allocateDirect(6 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    fun onSurfaceCreated() {
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)

        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        uMvpLoc = GLES30.glGetUniformLocation(program, "uMvp")
        uModelLoc = GLES30.glGetUniformLocation(program, "uModel")
        uCamPosLoc = GLES30.glGetUniformLocation(program, "uCamPos")
        uEnvColorLoc = GLES30.glGetUniformLocation(program, "uEnvColor")
        uEnvBrightLoc = GLES30.glGetUniformLocation(program, "uEnvBright")
        uFogDensityLoc = GLES30.glGetUniformLocation(program, "uFogDensity")
        uFlashLoc = GLES30.glGetUniformLocation(program, "uFlash")
        uAlphaLoc = GLES30.glGetUniformLocation(program, "uAlpha")
        uTintLoc = GLES30.glGetUniformLocation(program, "uTint")

        lineProgram = createProgram(LINE_VERTEX_SHADER, LINE_FRAGMENT_SHADER)
        uLineMvpLoc = GLES30.glGetUniformLocation(lineProgram, "uMvp")
        uLineColorLoc = GLES30.glGetUniformLocation(lineProgram, "uColor")

        // Build all upgraded solid & VFX meshes
        droneRedMesh = MeshLibrary.buildDroneMesh(0xF43F5EL)
        droneBlueMesh = MeshLibrary.buildDroneMesh(0x38BDF8L)
        droneGoldMesh = MeshLibrary.buildDroneMesh(0xFBBF24L)
        turretRedMesh = MeshLibrary.buildDroneTurretMesh(0xF43F5EL)
        turretBlueMesh = MeshLibrary.buildDroneTurretMesh(0x38BDF8L)
        turretGoldMesh = MeshLibrary.buildDroneTurretMesh(0xFBBF24L)
        singleRotorMesh = MeshLibrary.buildSingleRotorBladeMesh(0x38BDF8L)
        rotorBlurCyanMesh = MeshLibrary.buildRotorBlurDiscMesh(0x38BDF8L)
        rotorBlurRedMesh = MeshLibrary.buildRotorBlurDiscMesh(0xF43F5EL)
        rotorBlurGoldMesh = MeshLibrary.buildRotorBlurDiscMesh(0xFBBF24L)
        thrusterConeCyanMesh = MeshLibrary.buildThrusterConeMesh(0x22D3EEL)
        thrusterConeRedMesh = MeshLibrary.buildThrusterConeMesh(0xFB7185L)
        thrusterConeGoldMesh = MeshLibrary.buildThrusterConeMesh(0xFBBF24L)
        scanConeRedMesh = MeshLibrary.buildScanConeMesh(0xF43F5EL)
        scanConeCyanMesh = MeshLibrary.buildScanConeMesh(0x22D3EEL)

        scoutRedMesh = MeshLibrary.buildScoutDroneMesh(0xE879F9L)
        scoutGoldMesh = MeshLibrary.buildScoutDroneMesh(0xFBBF24L)
        shieldDroneMesh = MeshLibrary.buildShieldDroneMesh(0x38BDF8L)
        microSwarmMesh = MeshLibrary.buildMicroSwarmMesh(0xFB923CL)
        shieldDomeMesh = MeshLibrary.buildShieldDomeMesh(1.38f, 0x38BDF8L)

        robotRedMesh = MeshLibrary.buildRobotMesh(0xF43F5EL)
        robotGoldMesh = MeshLibrary.buildRobotMesh(0xFBBF24L)
        bossMesh = MeshLibrary.buildBossMesh()
        bossHaloGoldMesh = MeshLibrary.buildBossHaloMesh(1.52f, 0xFBBF24L)
        bossHaloRedMesh = MeshLibrary.buildBossHaloMesh(1.18f, 0xF43F5EL)
        opRedMesh = MeshLibrary.buildOperatorMesh(0xF43F5EL)
        opBlueMesh = MeshLibrary.buildOperatorMesh(0x38BDF8L)
        opGoldMesh = MeshLibrary.buildOperatorMesh(0xFBBF24L)

        pillarMesh = MeshLibrary.buildUnitPillarMesh()
        medkitMesh = MeshLibrary.buildMedkitMesh()
        ammoMesh = MeshLibrary.buildAmmoCrateMesh()
        shieldMesh = MeshLibrary.buildShieldCellMesh()
        airdropMesh = MeshLibrary.buildAirdropMesh()
        spikeMesh = MeshLibrary.buildSpikeMesh()
        siteRingAMesh = MeshLibrary.buildGroundRingMesh(4.0f, 0x22D3EEL)
        siteRingBMesh = MeshLibrary.buildGroundRingMesh(4.0f, 0xFB923CL)
        playerCompassRingMesh = MeshLibrary.buildGroundRingMesh(2.25f, 0x22D3EEL)
        skyConduitRingMesh = MeshLibrary.buildGroundRingMesh(18.0f, 0x38BDF8L)
        groundShadowMesh = MeshLibrary.buildGroundShadowDiscMesh()
        projectileOrbMesh = MeshLibrary.buildProjectileOrbMesh()
        shockwaveRingMesh = MeshLibrary.buildGroundRingMesh(1.0f, 0xFFFFFFL)
        hydraBarrelsMesh = MeshLibrary.buildHydraBarrelsMesh()
        barQuadMesh = MeshLibrary.buildBarQuadMesh()
        sparkCubeMesh = MeshLibrary.buildSparkCubeMesh()

        WeaponId.entries.forEach { w ->
            weaponMeshes[w] = MeshLibrary.buildWeaponMesh(w)
        }
        LootType.entries.filter { it.isWeapon }.forEach { lt ->
            weaponPickupMeshes[lt.colorHex] = MeshLibrary.buildWeaponPickupMesh(lt.colorHex)
        }

        // Build holographic world ground grid
        val gridVerts = ArrayList<Float>()
        val extent = 36f
        val step = 3f
        var x = -extent
        while (x <= extent) {
            gridVerts.add(x); gridVerts.add(0f); gridVerts.add(-extent)
            gridVerts.add(x); gridVerts.add(0f); gridVerts.add(extent)
            gridVerts.add(-extent); gridVerts.add(0f); gridVerts.add(x)
            gridVerts.add(extent); gridVerts.add(0f); gridVerts.add(x)
            x += step
        }
        gridVertexCount = gridVerts.size / 3
        gridBuffer = ByteBuffer.allocateDirect(gridVerts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                for (v in gridVerts) put(v)
                position(0)
            }
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        val safeW = max(1, width)
        val safeH = max(1, height)
        GLES30.glViewport(0, 0, safeW, safeH)
        aspect = safeW.toFloat() / safeH.toFloat()
        currentFov = snapshot.fov.coerceIn(18f, 92f)
        Matrix.perspectiveM(projMatrix, 0, currentFov, aspect, 0.08f, 180f)
    }

    fun triggerFireFx(
        weapon: WeaponId,
        hitPoint: Vec3?,
        chainTargets: List<Vec3> = emptyList(),
        extraHits: List<Vec3> = emptyList()
    ) {
        recoilAmount = min(1f, recoilAmount + weapon.recoil)
        muzzleFlashTimer = if (snapshot.muzzleFlashEnabled) {
            if (weapon == WeaponId.HYDRA_CANNON || weapon == WeaponId.VIPER_SMG) 0.055f else 0.08f
        } else 0f
        if (weapon == WeaponId.BREACHER_SHOTGUN || weapon == WeaponId.LANCER_SNIPER) pumpRackTimer = 0.42f
        if (weapon == WeaponId.HYDRA_CANNON) hydraSpinSpeed = 980f

        val snap = snapshot
        if (!snap.showTracers) return
        val orient = sensorTracker.getCameraOrientation()
        val ox = snap.playerX + orient.right.x * 0.22f - orient.up.x * 0.16f + orient.forward.x * 0.65f
        val oy = 1.55f + orient.eyeHeightOffset + orient.right.y * 0.22f - orient.up.y * 0.16f + orient.forward.y * 0.65f
        val oz = snap.playerZ + orient.right.z * 0.22f - orient.up.z * 0.16f + orient.forward.z * 0.65f
        val end = hitPoint ?: Vec3(
            snap.playerX + orient.forward.x * 38f,
            1.55f + orient.forward.y * 38f,
            snap.playerZ + orient.forward.z * 38f
        )
        val r = ((weapon.colorHex shr 16) and 0xFF) / 255f
        val g = ((weapon.colorHex shr 8) and 0xFF) / 255f
        val b = (weapon.colorHex and 0xFF) / 255f

        synchronized(fxLock) {
            if (snap.showMuzzleSparks && snap.muzzleFlashEnabled) {
                repeat(3) {
                    if (sparks.size < currentQualityTier.maxParticles * 2 + 12) {
                        sparks.add(
                            SparkEffect(
                                ox, oy, oz,
                                orient.forward.x * (5.5f + Random.nextFloat() * 3f) + (Random.nextFloat() - 0.5f) * 2.4f,
                                orient.forward.y * (5.5f + Random.nextFloat() * 3f) + (Random.nextFloat() - 0.5f) * 2.4f,
                                orient.forward.z * (5.5f + Random.nextFloat() * 3f) + (Random.nextFloat() - 0.5f) * 2.4f,
                                1f, 0.92f, 0.55f, 0.11f, 0.11f, gravity = 0f, scale = 0.55f
                            )
                        )
                    }
                }
            }
            val beamLife = if (weapon == WeaponId.LANCER_SNIPER) 0.34f else 0.16f
            beams.add(BeamEffect(ox, oy, oz, end.x, end.y, end.z, r, g, b, beamLife, beamLife))
            extraHits.forEach { eh ->
                beams.add(BeamEffect(ox, oy, oz, eh.x, eh.y, eh.z, r, g, b, beamLife * 0.85f, beamLife * 0.85f))
            }
            if (weapon.chainsLightning && hitPoint != null) {
                chainTargets.forEach { ct ->
                    beams.add(BeamEffect(hitPoint.x, hitPoint.y, hitPoint.z, ct.x, ct.y, ct.z, 0.45f, 0.78f, 1f, 0.26f, 0.26f))
                }
            }
            val sparkPoints = buildList {
                if (hitPoint != null) add(hitPoint)
                addAll(extraHits.take(4))
            }
            val maxSp = currentQualityTier.maxParticles
            sparkPoints.forEach { pt ->
                val count = if (extraHits.isNotEmpty()) 3 else if (currentQualityTier == QualityTier.HIGH) 9 else 5
                repeat(count) {
                    if (sparks.size < maxSp * 2) {
                        sparks.add(
                            SparkEffect(
                                pt.x, pt.y, pt.z,
                                (Random.nextFloat() - 0.5f) * 6.5f,
                                (Random.nextFloat() - 0.2f) * 5.2f,
                                (Random.nextFloat() - 0.5f) * 6.5f,
                                r, g, b, 0.36f, 0.36f, gravity = 9.8f, scale = 0.85f
                            )
                        )
                    }
                }
            }
        }
    }

    fun triggerDeathExplosion(pos: Vec3, colorHex: Long) {
        val r = ((colorHex shr 16) and 0xFF) / 255f
        val g = ((colorHex shr 8) and 0xFF) / 255f
        val b = (colorHex and 0xFF) / 255f
        synchronized(fxLock) {
            shockwaves.add(ShockwaveEffect(pos.x, pos.y, pos.z, r, g, b, 0.48f, 0.48f, 3.8f))
            repeat(if (currentQualityTier == QualityTier.HIGH) 22 else 12) {
                sparks.add(
                    SparkEffect(
                        pos.x, pos.y, pos.z,
                        (Random.nextFloat() - 0.5f) * 9.5f,
                        (Random.nextFloat() * 6.5f) - 1.0f,
                        (Random.nextFloat() - 0.5f) * 9.5f,
                        if (it % 3 == 0) 1f else r,
                        if (it % 3 == 0) 0.9f else g,
                        if (it % 3 == 0) 0.4f else b,
                        0.68f, 0.68f, gravity = 11f, scale = 1.25f
                    )
                )
            }
        }
    }

    fun emitSmokeOrSpark(x: Float, y: Float, z: Float, isSpark: Boolean) {
        synchronized(fxLock) {
            if (sparks.size >= currentQualityTier.maxParticles * 2 + 12) return
            if (isSpark) {
                sparks.add(
                    SparkEffect(
                        x, y, z,
                        (Random.nextFloat() - 0.5f) * 2.5f,
                        1.0f + Random.nextFloat() * 1.5f,
                        (Random.nextFloat() - 0.5f) * 2.5f,
                        1f, 0.72f, 0.2f, 0.35f, 0.35f, gravity = 9f, scale = 0.7f
                    )
                )
            } else {
                sparks.add(
                    SparkEffect(
                        x, y, z,
                        (Random.nextFloat() - 0.5f) * 0.7f,
                        1.3f + Random.nextFloat() * 0.6f,
                        (Random.nextFloat() - 0.5f) * 0.7f,
                        0.28f, 0.32f, 0.38f, 0.72f, 0.72f, gravity = -0.8f, scale = 1.8f
                    )
                )
            }
        }
    }

    fun emitEvadeRing(x: Float, y: Float, z: Float) {
        synchronized(fxLock) {
            shockwaves.add(ShockwaveEffect(x, y, z, 0.22f, 0.85f, 1.0f, 0.32f, 0.32f, 1.65f))
        }
    }

    fun triggerReload(durationSec: Float) {
        reloadDuration = durationSec.coerceAtLeast(0.4f)
        reloadTimer = reloadDuration
    }

    fun triggerInspect() {
        inspectTimer = 1.6f
    }

    fun raycastCenter(maxRange: Float): RayHitResult? {
        val snap = snapshot
        val orient = sensorTracker.getCameraOrientation()
        return raycastDirection(
            snap,
            snap.playerX,
            1.55f + orient.eyeHeightOffset,
            snap.playerZ,
            orient.forward.x,
            orient.forward.y,
            orient.forward.z,
            maxRange
        )
    }

    /**
     * Fires a ray offset by yaw/pitch angles relative to the camera's forward axis.
     * Used for authentic 5-pellet shotgun spread and recoil cones.
     */
    fun raycastCone(maxRange: Float, yawOffsetRad: Float, pitchOffsetRad: Float): RayHitResult? {
        val snap = snapshot
        val orient = sensorTracker.getCameraOrientation()
        val sy = sin(yawOffsetRad)
        val sp = sin(pitchOffsetRad)
        var dx = orient.forward.x + orient.right.x * sy + orient.up.x * sp
        var dy = orient.forward.y + orient.right.y * sy + orient.up.y * sp
        var dz = orient.forward.z + orient.right.z * sy + orient.up.z * sp
        val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
        dx /= len; dy /= len; dz /= len
        return raycastDirection(
            snap,
            snap.playerX,
            1.55f + orient.eyeHeightOffset,
            snap.playerZ,
            dx, dy, dz,
            maxRange
        )
    }

    /**
     * Returns ALL enemies hit along the center rail beam before hitting solid 3D cover.
     * Used by the Lancer-88 Rail Sniper for true piercing collateral shots.
     */
    fun raycastPiercing(maxRange: Float): List<RayHitResult> {
        val snap = snapshot
        val orient = sensorTracker.getCameraOrientation()
        val ox = snap.playerX
        val oy = 1.55f + orient.eyeHeightOffset
        val oz = snap.playerZ
        val dx = orient.forward.x
        val dy = orient.forward.y
        val dz = orient.forward.z

        var maxAllowedDist = maxRange
        var coverHit: RayHitResult? = null
        for (p in snap.pillars) {
            val d = rayAabbHit(
                ox, oy, oz, dx, dy, dz,
                p.x - p.width * 0.5f, 0f, p.z - p.depth * 0.5f,
                p.x + p.width * 0.5f, p.height, p.z + p.depth * 0.5f
            )
            if (d != null && d < maxAllowedDist) {
                maxAllowedDist = d
                coverHit = RayHitResult("cover", HitZone.LIMB, d, Vec3(ox + dx * d, oy + dy * d, oz + dz * d), blockedByCover = true)
            }
        }

        val hits = ArrayList<RayHitResult>()
        for (t in snap.targets) {
            if (!t.alive) continue
            val h = raycastTarget(t, ox, oy, oz, dx, dy, dz, maxAllowedDist)
            if (h != null) hits.add(h)
        }
        hits.sortBy { it.distance }
        if (hits.isEmpty() && coverHit != null) hits.add(coverHit)
        return hits
    }

    fun getAimEndPoint(yawOffsetRad: Float = 0f, pitchOffsetRad: Float = 0f, range: Float = 38f): Vec3 {
        val snap = snapshot
        val orient = sensorTracker.getCameraOrientation()
        val sy = sin(yawOffsetRad)
        val sp = sin(pitchOffsetRad)
        var dx = orient.forward.x + orient.right.x * sy + orient.up.x * sp
        var dy = orient.forward.y + orient.right.y * sy + orient.up.y * sp
        var dz = orient.forward.z + orient.right.z * sy + orient.up.z * sp
        val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
        dx /= len; dy /= len; dz /= len
        return Vec3(
            snap.playerX + dx * range,
            1.55f + orient.eyeHeightOffset + dy * range,
            snap.playerZ + dz * range
        )
    }

    private fun raycastDirection(
        snap: RenderSceneSnapshot,
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        maxRange: Float
    ): RayHitResult? {
        var bestDist = maxRange
        var coverHitPoint: Vec3? = null
        for (p in snap.pillars) {
            val d = rayAabbHit(
                ox, oy, oz, dx, dy, dz,
                p.x - p.width * 0.5f, 0f, p.z - p.depth * 0.5f,
                p.x + p.width * 0.5f, p.height, p.z + p.depth * 0.5f
            )
            if (d != null && d < bestDist) {
                bestDist = d
                coverHitPoint = Vec3(ox + dx * d, oy + dy * d, oz + dz * d)
            }
        }

        var bestHit: RayHitResult? = null
        for (t in snap.targets) {
            if (!t.alive) continue
            val h = raycastTarget(t, ox, oy, oz, dx, dy, dz, bestDist)
            if (h != null && h.distance < bestDist) {
                bestDist = h.distance
                bestHit = h
            }
        }
        return bestHit ?: coverHitPoint?.let {
            RayHitResult("cover", HitZone.LIMB, bestDist, it, blockedByCover = true)
        }
    }

    private fun raycastTarget(
        t: TargetEntity,
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        maxDist: Float
    ): RayHitResult? {
        return when (t.enemyType) {
            EnemyType.SOLDIER -> {
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y + 1.68f, t.z), 0.34f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.HEAD, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y + 1.12f, t.z), 0.48f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.TORSO, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y + 0.48f, t.z), 0.44f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.LIMB, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                null
            }
            EnemyType.ROBOT -> {
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y + 1.92f, t.z), 0.38f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.HEAD, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y + 1.32f, t.z), 0.64f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.TORSO, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y + 0.50f, t.z), 0.52f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.LIMB, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                null
            }
            EnemyType.BOSS -> {
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y + 0.14f, t.z), 0.58f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.HEAD, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y, t.z), 1.48f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.TORSO, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                null
            }
            EnemyType.SWARM_MICRO -> {
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y, t.z), 0.24f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.HEAD, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y, t.z), 0.58f)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.TORSO, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                null
            }
            else -> {
                val sc = if (t.isElite) 1.24f else 1.0f
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y + 0.04f, t.z), 0.36f * sc)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.HEAD, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y, t.z), 0.78f * sc)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.TORSO, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                raySphereHit(ox, oy, oz, dx, dy, dz, Vec3(t.x, t.y, t.z), 1.08f * sc)
                    ?.takeIf { it < maxDist }
                    ?.let { return RayHitResult(t.id, HitZone.LIMB, it, Vec3(ox + dx * it, oy + dy * it, oz + dz * it)) }
                null
            }
        }
    }

    private fun raySphereHit(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        center: Vec3, radius: Float
    ): Float? {
        val lx = ox - center.x; val ly = oy - center.y; val lz = oz - center.z
        val b = lx * dx + ly * dy + lz * dz
        val c = lx * lx + ly * ly + lz * lz - radius * radius
        val disc = b * b - c
        if (disc < 0f) return null
        val t = -b - sqrt(disc)
        return if (t > 0.3f) t else null
    }

    private fun rayAabbHit(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float
    ): Float? {
        var tmin = 0.25f
        var tmax = 120f
        if (abs(dx) > 1e-5f) {
            val inv = 1f / dx
            var t1 = (minX - ox) * inv; var t2 = (maxX - ox) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tmin = max(tmin, t1); tmax = min(tmax, t2)
            if (tmin > tmax) return null
        } else if (ox < minX || ox > maxX) return null

        if (abs(dy) > 1e-5f) {
            val inv = 1f / dy
            var t1 = (minY - oy) * inv; var t2 = (maxY - oy) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tmin = max(tmin, t1); tmax = min(tmax, t2)
            if (tmin > tmax) return null
        } else if (oy < minY || oy > maxY) return null

        if (abs(dz) > 1e-5f) {
            val inv = 1f / dz
            var t1 = (minZ - oz) * inv; var t2 = (maxZ - oz) * inv
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            tmin = max(tmin, t1); tmax = min(tmax, t2)
            if (tmin > tmax) return null
        } else if (oz < minZ || oz > maxZ) return null

        return if (tmin > 0.25f) tmin else null
    }

    fun onDrawFrame() {
        val nowNs = System.nanoTime()
        val rawDtMs = ((nowNs - lastFrameNs) / 1_000_000f).coerceIn(1f, 80f)
        val dt = (rawDtMs / 1000f).coerceIn(0.001f, 0.05f)
        lastFrameNs = nowNs
        elapsedSec += dt

        // Rolling FPS & Adaptive Quality Auto-Scaler
        avgDtMs += (rawDtMs - avgDtMs) * 0.08f
        currentFps = (1000f / avgDtMs).toInt().coerceIn(10, 60)
        val snap = snapshot
        if (snap.autoQualityEnabled) {
            currentQualityTier = when {
                avgDtMs > 30f -> QualityTier.FAST
                avgDtMs > 22f -> QualityTier.BALANCED
                else -> QualityTier.HIGH
            }
        } else {
            currentQualityTier = QualityTier.HIGH
        }

        recoilAmount = (recoilAmount - dt * 2.5f).coerceAtLeast(0f)
        muzzleFlashTimer = (muzzleFlashTimer - dt).coerceAtLeast(0f)
        reloadTimer = (reloadTimer - dt).coerceAtLeast(0f)
        inspectTimer = (inspectTimer - dt).coerceAtLeast(0f)
        pumpRackTimer = (pumpRackTimer - dt).coerceAtLeast(0f)
        equipTimer = (equipTimer - dt).coerceAtLeast(0f)
        if (snap.weapon != lastDrawnWeapon) {
            lastDrawnWeapon = snap.weapon
            equipTimer = 0.28f
        }
        hydraSpinSpeed = (hydraSpinSpeed - dt * 520f).coerceAtLeast(0f)
        hydraSpinAngle = (hydraSpinAngle + hydraSpinSpeed * dt) % 360f

        val targetAds = if (snap.isAds && !snap.isShowcase) 1f else 0f
        adsBlend += (targetAds - adsBlend) * (dt * 12f).coerceAtMost(1f)
        val desiredFov = (snap.fov - adsBlend * snap.weapon.adsFovDelta * snap.scopeZoomMult.coerceIn(0.6f, 1.8f)).coerceIn(18f, 92f)
        if (abs(desiredFov - currentFov) > 0.1f) {
            currentFov = desiredFov
            Matrix.perspectiveM(projMatrix, 0, currentFov, aspect, 0.08f, 180f)
        }

        // Strict ZERO-GHOSTING TextureView wipe to fully transparent (0,0,0,0) every single frame!
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glColorMask(true, true, true, true)
        GLES30.glDepthMask(true)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val orient = sensorTracker.getCameraOrientation()
        currentHeadingDeg = orient.headingDeg
        currentPitchDeg = orient.pitchDeg

        val env = snap.envProfile
        val envBright = if (snap.adaptiveEnvEnabled) env.brightness.coerceIn(0.18f, 1.0f) else 0.42f
        val envR = if (snap.adaptiveEnvEnabled) env.lightTintR else 0.65f
        val envG = if (snap.adaptiveEnvEnabled) env.lightTintG else 0.80f
        val envB = if (snap.adaptiveEnvEnabled) env.lightTintB else 1.0f

        if (snap.isShowcase) {
            bindShaderEnvironment(0f, 0f, 0f, envR, envG, envB, 0.52f, 0.0f)
            drawShowcaseWeapon(snap.weapon)
            return
        }

        camX = snap.playerX
        camY = 1.55f + orient.eyeHeightOffset
        camZ = snap.playerZ

        // Update reticle target lock preview
        val preview = if (snap.isPlaying) raycastCenter(snap.weapon.rangeM) else null
        if (preview != null && !preview.blockedByCover) {
            val tgt = snap.targets.find { it.id == preview.targetId }
            lastAimLock = Triple(tgt?.name, preview.zone, preview.distance)
            lastAimId = tgt?.id
            lastAimHpPct = if (tgt != null) (tgt.hp.toFloat() / tgt.maxHp.coerceAtLeast(1)) else 0f
        } else {
            lastAimLock = Triple(null, null, 0f)
            lastAimId = null
            lastAimHpPct = 0f
        }

        // World camera matrix (true 6DoF physical phone orientation + walking position!)
        val nearZenith = abs(orient.forward.y) > 0.96f
        val safeUpX = if (nearZenith) 0f else orient.up.x
        val safeUpY = if (nearZenith) 0f else orient.up.y
        val safeUpZ = if (nearZenith) -1f else orient.up.z
        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY, camZ,
            camX + orient.forward.x, camY + orient.forward.y, camZ + orient.forward.z,
            safeUpX, safeUpY, safeUpZ
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        val fogDens = if (snap.cameraActive && snap.cameraEnabled) 0.006f else 0.014f
        bindShaderEnvironment(camX, camY, camZ, envR, envG, envB, envBright, fogDens)

        // =========================================================================
        // PASS 1: SOLID OPAQUE GEOMETRY (Blend OFF, DepthWrite ON — ZERO GHOSTING!)
        // =========================================================================
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(true)
        GLES30.glUseProgram(program)

        // 1A. Solid 3D Arena Cover Pillars
        for (p in snap.pillars) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, 0f, p.z)
            Matrix.scaleM(modelMatrix, 0, p.width, p.height, p.depth)
            drawMesh(pillarMesh, 0f, 1f)
        }

        // 1B. Planted Spike device
        for (site in snap.sites) {
            if (snap.spikeState == SpikeState.PLANTED && snap.spikeSiteId == site.id) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, site.x, 0f, site.z)
                val pulseScale = 1f + sin(elapsedSec * 9f) * 0.08f
                Matrix.scaleM(modelMatrix, 0, pulseScale, pulseScale, pulseScale)
                drawMesh(spikeMesh, (sin(elapsedSec * 14f) * 0.5f + 0.5f) * 0.35f, 1f)
            }
        }

        // 1C. Solid 3D Ground Pickups
        for (p in snap.pickups) {
            val bob = if (p.isAirdrop) 0f else sin(elapsedSec * 2.6f + p.x) * 0.09f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, bob, p.z)
            Matrix.rotateM(modelMatrix, 0, elapsedSec * (if (p.type.isWeapon) 65f else 42f), 0f, 1f, 0f)
            val mesh = when {
                p.isAirdrop -> airdropMesh
                p.type == LootType.HEALTH -> medkitMesh
                p.type == LootType.AMMO -> ammoMesh
                p.type == LootType.SHIELD -> shieldMesh
                else -> weaponPickupMeshes[p.type.colorHex] ?: ammoMesh
            }
            drawMesh(mesh, 0f, 1f)
        }

        // 1D. Solid 3D Units (Thrust-vectoring quad-rotor Drones, gimbal turret, Scout, Aegis, Swarm, Mech, Boss, Operators!)
        for (t in snap.targets) {
            if (!t.alive) continue
            val yawToPlayer = t.yawDeg
            val flash = (t.hitFlashSec * 5.2f).coerceIn(0f, 1f)
            val hitTilt = (t.hitFlashSec * 45f).coerceAtMost(14f)

            when (t.enemyType) {
                EnemyType.SOLDIER -> {
                    val mesh = when {
                        t.team == TeamId.BLUE -> opBlueMesh
                        t.team == TeamId.FFA -> opGoldMesh
                        else -> opRedMesh
                    }
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, t.x, t.y, t.z)
                    Matrix.rotateM(modelMatrix, 0, yawToPlayer, 0f, 1f, 0f)
                    if (hitTilt > 0.1f) Matrix.rotateM(modelMatrix, 0, -hitTilt, 1f, 0f, 0f)
                    drawMesh(mesh, flash, 1f)
                }
                EnemyType.ROBOT -> {
                    val mesh = if (t.team == TeamId.FFA) robotGoldMesh else robotRedMesh
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, t.x, t.y, t.z)
                    Matrix.rotateM(modelMatrix, 0, yawToPlayer, 0f, 1f, 0f)
                    if (hitTilt > 0.1f) Matrix.rotateM(modelMatrix, 0, -hitTilt * 0.7f, 1f, 0f, 0f)
                    drawMesh(mesh, flash, 1f)
                }
                EnemyType.BOSS -> {
                    Matrix.setIdentityM(tempBaseMatrix, 0)
                    Matrix.translateM(tempBaseMatrix, 0, t.x, t.y, t.z)
                    Matrix.rotateM(tempBaseMatrix, 0, yawToPlayer, 0f, 1f, 0f)
                    Matrix.rotateM(tempBaseMatrix, 0, t.pitchDeg - hitTilt * 0.5f, 1f, 0f, 0f)
                    Matrix.rotateM(tempBaseMatrix, 0, t.rollDeg, 0f, 0f, 1f)
                    System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
                    drawMesh(bossMesh, flash, 1f)
                    // Spinning outer armored halos
                    System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
                    Matrix.translateM(modelMatrix, 0, 0f, -0.25f, 0f)
                    Matrix.rotateM(modelMatrix, 0, elapsedSec * 52f, 0f, 1f, 0f)
                    drawMesh(bossHaloGoldMesh, flash * 0.4f, 1f)
                    System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
                    Matrix.translateM(modelMatrix, 0, 0f, 0.52f, 0f)
                    Matrix.rotateM(modelMatrix, 0, -elapsedSec * 78f, 0f, 1f, 0f)
                    drawMesh(bossHaloRedMesh, flash * 0.4f, 1f)
                }
                EnemyType.SCOUT_DRONE -> {
                    val mesh = if (t.team == TeamId.FFA) scoutGoldMesh else scoutRedMesh
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, t.x, t.y, t.z)
                    Matrix.rotateM(modelMatrix, 0, yawToPlayer, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, t.pitchDeg - hitTilt * 0.6f, 1f, 0f, 0f)
                    Matrix.rotateM(modelMatrix, 0, t.rollDeg, 0f, 0f, 1f)
                    drawMesh(mesh, flash, 1f)
                }
                EnemyType.SHIELD_DRONE -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, t.x, t.y, t.z)
                    Matrix.rotateM(modelMatrix, 0, elapsedSec * 68f + t.orbitPhase * 20f, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, sin(elapsedSec * 2.2f + t.orbitPhase) * 8f, 1f, 0f, 0f)
                    drawMesh(shieldDroneMesh, flash, 1f)
                }
                EnemyType.SWARM_MICRO -> {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, t.x, t.y, t.z)
                    Matrix.rotateM(modelMatrix, 0, yawToPlayer, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, t.pitchDeg, 1f, 0f, 0f)
                    Matrix.rotateM(modelMatrix, 0, t.rollDeg, 0f, 0f, 1f)
                    drawMesh(microSwarmMesh, flash, 1f)
                }
                EnemyType.COMBAT_DRONE -> {
                    val mesh = when {
                        t.isElite -> droneGoldMesh
                        t.team == TeamId.BLUE -> droneBlueMesh
                        else -> droneRedMesh
                    }
                    val turretMesh = when {
                        t.isElite -> turretGoldMesh
                        t.team == TeamId.BLUE -> turretBlueMesh
                        else -> turretRedMesh
                    }
                    val sc = if (t.isElite) 1.24f else 1.0f
                    Matrix.setIdentityM(tempBaseMatrix, 0)
                    Matrix.translateM(tempBaseMatrix, 0, t.x, t.y, t.z)
                    Matrix.rotateM(tempBaseMatrix, 0, yawToPlayer, 0f, 1f, 0f)
                    Matrix.rotateM(tempBaseMatrix, 0, t.pitchDeg - hitTilt * 0.7f, 1f, 0f, 0f)
                    Matrix.rotateM(tempBaseMatrix, 0, t.rollDeg, 0f, 0f, 1f)
                    Matrix.scaleM(tempBaseMatrix, 0, sc, sc, sc)

                    // Solid chassis
                    System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
                    drawMesh(mesh, flash, 1f)

                    // Independent gimbaled turret tracking player/scan sweep!
                    System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
                    Matrix.translateM(modelMatrix, 0, 0f, -0.18f, 0.08f)
                    Matrix.rotateM(modelMatrix, 0, if (t.telegraphSec > 0f) 0f else t.scanSweepDeg * 0.5f, 0f, 1f, 0f)
                    drawMesh(turretMesh, flash * 0.5f, 1f)

                    // 4 crisp solid spinning CW/CCW rotor blades inside each ducted pod (stutters if crippled!)
                    val rotorPods = arrayOf(
                        floatArrayOf(-0.78f, 0.14f, 0.38f, 1f),
                        floatArrayOf(0.78f, 0.14f, 0.38f, -1f),
                        floatArrayOf(-0.78f, 0.14f, -0.38f, -1f),
                        floatArrayOf(0.78f, 0.14f, -0.38f, 1f)
                    )
                    for ((idx, pod) in rotorPods.withIndex()) {
                        val speedMult = if (t.crippled && idx == 0) 0.25f else (0.75f + t.throttle * 0.75f)
                        System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
                        Matrix.translateM(modelMatrix, 0, pod[0], pod[1], pod[2])
                        Matrix.rotateM(modelMatrix, 0, elapsedSec * 1550f * pod[3] * speedMult, 0f, 1f, 0f)
                        drawMesh(singleRotorMesh, flash * 0.3f, 1f)
                    }
                }
            }
        }

        // =========================================================================
        // PASS 2: TRANSLUCENT / ADDITIVE HOLOGRAMS, VFX & ADAPTIVE ATMOSPHERE
        // (Blend ON, DepthWrite OFF — zero depth occlusion artifacts!)
        // =========================================================================
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(
            GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA,
            GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA
        )
        GLES30.glDepthMask(false)

        // 2A. Holographic ground grid adapted to camera brightness
        if (snap.showWorldGrid) {
            val baseAlpha = snap.gridOpacity.coerceIn(0.08f, 0.92f)
            val envAlphaScale = if (snap.adaptiveEnvEnabled) (0.78f + (1f - envBright) * 0.42f) else 1.0f
            val effectiveAlpha = (if (snap.cameraActive && snap.cameraEnabled) baseAlpha * 0.68f else baseAlpha) * envAlphaScale
            drawWorldGrid(effectiveAlpha.coerceIn(0.08f, 0.92f), snap.gridAccentHex)
        }

        GLES30.glUseProgram(program)

        // 2B. Floating sky conduit rings & subtle ground compass ring around player
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, snap.playerX, 0.02f, snap.playerZ)
        Matrix.rotateM(modelMatrix, 0, elapsedSec * 8f, 0f, 1f, 0f)
        drawMesh(playerCompassRingMesh, 0f, 0.34f, snap.gridAccentHex)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, 11.5f, -4f)
        Matrix.rotateM(modelMatrix, 0, elapsedSec * 4.5f, 0f, 1f, 0f)
        drawMesh(skyConduitRingMesh, 0f, 0.24f, snap.gridAccentHex)

        // 2C. Spike Site rings
        for (site in snap.sites) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, site.x, 0f, site.z)
            Matrix.rotateM(modelMatrix, 0, elapsedSec * 14f, 0f, 1f, 0f)
            drawMesh(if (site.id == "A") siteRingAMesh else siteRingBMesh, 0f, 0.72f)
        }

        // 2D. Glowing holo trim on cover pillars (makes pillars pop in bright OR dark environments)
        for (p in snap.pillars) {
            drawLine(p.x - p.width * 0.5f, p.height, p.z - p.depth * 0.5f, p.x + p.width * 0.5f, p.height, p.z - p.depth * 0.5f, 0.2f, 0.85f, 1f, 0.65f)
            drawLine(p.x + p.width * 0.5f, p.height, p.z - p.depth * 0.5f, p.x + p.width * 0.5f, p.height, p.z + p.depth * 0.5f, 0.2f, 0.85f, 1f, 0.65f)
            drawLine(p.x + p.width * 0.5f, p.height, p.z + p.depth * 0.5f, p.x - p.width * 0.5f, p.height, p.z + p.depth * 0.5f, 0.2f, 0.85f, 1f, 0.65f)
            drawLine(p.x - p.width * 0.5f, p.height, p.z + p.depth * 0.5f, p.x - p.width * 0.5f, p.height, p.z - p.depth * 0.5f, 0.2f, 0.85f, 1f, 0.65f)
        }
        GLES30.glUseProgram(program)

        // 2E. Drone VFX (ground contact shadows, rotor blur discs, thruster plumes, scan cones, shield domes, health bars!)
        val drawCones = currentQualityTier.drawScanCones
        val drawShadows = currentQualityTier.drawGroundShadows
        for (t in snap.targets) {
            if (!t.alive) continue
            val sc = if (t.enemyType == EnemyType.BOSS) 2.0f else if (t.isElite) 1.24f else 1.0f

            // Ground contact shadow anchors airborne units solidly into 3D space!
            if (drawShadows) {
                val shadowScale = (if (t.enemyType.isAirborne) (1.15f - t.y * 0.08f).coerceIn(0.45f, 1.1f) else 0.78f) * sc
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, t.x, 0.02f, t.z)
                Matrix.scaleM(modelMatrix, 0, shadowScale, 1f, shadowScale)
                drawMesh(groundShadowMesh, -0.95f, 0.48f)
            }

            if (t.enemyType == EnemyType.COMBAT_DRONE) {
                val blurMesh = when {
                    t.isElite -> rotorBlurGoldMesh
                    t.team == TeamId.BLUE -> rotorBlurCyanMesh
                    else -> rotorBlurRedMesh
                }
                val coneMesh = when {
                    t.isElite -> thrusterConeGoldMesh
                    t.team == TeamId.BLUE -> thrusterConeCyanMesh
                    else -> thrusterConeRedMesh
                }
                Matrix.setIdentityM(tempBaseMatrix, 0)
                Matrix.translateM(tempBaseMatrix, 0, t.x, t.y, t.z)
                Matrix.rotateM(tempBaseMatrix, 0, t.yawDeg, 0f, 1f, 0f)
                Matrix.rotateM(tempBaseMatrix, 0, t.pitchDeg, 1f, 0f, 0f)
                Matrix.rotateM(tempBaseMatrix, 0, t.rollDeg, 0f, 0f, 1f)
                Matrix.scaleM(tempBaseMatrix, 0, sc, sc, sc)

                val rotorPods = arrayOf(
                    floatArrayOf(-0.78f, 0.14f, 0.38f),
                    floatArrayOf(0.78f, 0.14f, 0.38f),
                    floatArrayOf(-0.78f, 0.14f, -0.38f),
                    floatArrayOf(0.78f, 0.14f, -0.38f)
                )
                for ((idx, pod) in rotorPods.withIndex()) {
                    // Spinning motion-blur ring
                    System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
                    Matrix.translateM(modelMatrix, 0, pod[0], pod[1], pod[2])
                    drawMesh(blurMesh, 0f, if (t.crippled && idx == 0) 0.12f else 0.36f)
                    // Throttle-driven downward plasma thruster plume!
                    System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
                    Matrix.translateM(modelMatrix, 0, pod[0], -0.10f, pod[2])
                    val thrustScale = (0.55f + t.throttle * 0.95f) * (if (t.crippled && idx == 0) 0.3f else 1f)
                    Matrix.scaleM(modelMatrix, 0, 0.9f, thrustScale, 0.9f)
                    drawMesh(coneMesh, 0.25f, 0.50f)
                }
                // Volumetric searchlight scanner cone
                if (drawCones) {
                    System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
                    Matrix.translateM(modelMatrix, 0, 0f, -0.15f, 0.24f)
                    Matrix.rotateM(modelMatrix, 0, t.scanSweepDeg, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, -24f, 1f, 0f, 0f)
                    drawMesh(if (t.team == TeamId.BLUE) scanConeCyanMesh else scanConeRedMesh, 0f, if (envBright < 0.35f) 0.20f else 0.11f)
                }
            }

            // Protective translucent shield dome when linked to an Aegis drone (or on Boss with shields)
            if (t.shieldedById != null || (t.enemyType == EnemyType.BOSS && t.shield > 0)) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, t.x, if (t.isOperator) t.y + 1.0f else t.y, t.z)
                Matrix.rotateM(modelMatrix, 0, elapsedSec * 40f, 0f, 1f, 0f)
                val domeScale = if (t.enemyType == EnemyType.BOSS) 1.38f else 0.85f
                Matrix.scaleM(modelMatrix, 0, domeScale, domeScale, domeScale)
                drawMesh(shieldDomeMesh, 0.12f, 0.18f)
            }

            // World-space floating HP bar
            val barY = when (t.enemyType) {
                EnemyType.SOLDIER -> t.y + 2.18f
                EnemyType.ROBOT -> t.y + 2.42f
                EnemyType.BOSS -> t.y + 1.62f
                EnemyType.SWARM_MICRO -> t.y + 0.52f
                else -> t.y + 0.86f * sc
            }
            drawWorldHealthBar(t.x, barY, t.z, t.yawDeg, t.hp.toFloat() / t.maxHp.coerceAtLeast(1), t.team.colorHex)

            // Aegis Shield tether beam line
            if (t.shieldedById != null) {
                val shielder = snap.targets.find { it.id == t.shieldedById && it.alive }
                if (shielder != null) {
                    drawLine(shielder.x, shielder.y, shielder.z, t.x, if (t.isOperator) t.y + 1.1f else t.y, t.z, 0.22f, 0.78f, 1.0f, 0.55f)
                }
            }
            // Telegraph laser warning before projectile launch
            if (t.telegraphSec > 0f) {
                drawLine(
                    t.x, if (t.isOperator) t.y + 1.25f else t.y - 0.12f, t.z,
                    camX, camY - 0.16f, camZ,
                    1f, 0.24f, 0.34f, (t.telegraphSec * 0.85f).coerceIn(0.18f, 0.82f)
                )
            }
            GLES30.glUseProgram(program)
        }

        // 2F. Live 3D Enemy Plasma Projectiles flying through space!
        for (proj in snap.projectiles) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, proj.x, proj.y, proj.z)
            Matrix.rotateM(modelMatrix, 0, elapsedSec * 220f, 0f, 0f, 1f)
            drawMesh(projectileOrbMesh, 0.4f, 0.96f, proj.colorHex)
            drawLine(
                proj.x, proj.y, proj.z,
                proj.x - proj.vx * 0.06f, proj.y - proj.vy * 0.06f, proj.z - proj.vz * 0.06f,
                ((proj.colorHex shr 16) and 0xFF) / 255f,
                ((proj.colorHex shr 8) and 0xFF) / 255f,
                (proj.colorHex and 0xFF) / 255f,
                0.75f
            )
            GLES30.glUseProgram(program)
        }

        // 2G. Ambient 3D floating dust/ember motes for rich real-world parallax!
        val dustCount = currentQualityTier.dustCount
        val dustAlpha = if (envBright > 0.58f) 0.26f else 0.42f
        for (i in 0 until min(dustCount, dustMotes.size)) {
            val m = dustMotes[i]
            val dx = m.baseX + sin(elapsedSec * m.speed + m.phase) * 0.8f
            val dy = m.baseY + cos(elapsedSec * m.speed * 0.7f + m.phase) * 0.45f
            val dz = m.baseZ + cos(elapsedSec * m.speed * 0.5f + m.phase) * 0.8f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, dx, dy, dz)
            Matrix.scaleM(modelMatrix, 0, 0.35f, 0.35f, 0.35f)
            drawMesh(sparkCubeMesh, 0.4f, dustAlpha, snap.gridAccentHex)
        }

        // 2H. Weapon beams, shockwaves, sparks & smoke
        synchronized(fxLock) {
            val bIt = beams.iterator()
            while (bIt.hasNext()) {
                val beam = bIt.next()
                beam.life -= dt
                if (beam.life <= 0f) bIt.remove()
                else drawLine(beam.x1, beam.y1, beam.z1, beam.x2, beam.y2, beam.z2, beam.r, beam.g, beam.b, beam.life / beam.maxLife)
            }

            GLES30.glUseProgram(program)
            val swIt = shockwaves.iterator()
            while (swIt.hasNext()) {
                val sw = swIt.next()
                sw.life -= dt
                if (sw.life <= 0f) swIt.remove()
                else {
                    val frac = 1f - (sw.life / sw.maxLife)
                    val radius = 0.2f + frac * sw.maxRadius
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, sw.x, sw.y, sw.z)
                    Matrix.scaleM(modelMatrix, 0, radius, 1f, radius)
                    val tint = (((sw.r * 255).toLong() shl 16) or ((sw.g * 255).toLong() shl 8) or (sw.b * 255).toLong())
                    drawMesh(shockwaveRingMesh, 0.5f, (1f - frac) * 0.85f, tint)
                }
            }

            val sIt = sparks.iterator()
            while (sIt.hasNext()) {
                val sp = sIt.next()
                sp.life -= dt
                if (sp.life <= 0f) sIt.remove()
                else {
                    sp.vy -= sp.gravity * dt
                    sp.x += sp.vx * dt
                    sp.y += sp.vy * dt
                    sp.z += sp.vz * dt
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, sp.x, sp.y, sp.z)
                    val s = (sp.life / sp.maxLife) * sp.scale
                    Matrix.scaleM(modelMatrix, 0, s, s, s)
                    val tint = (((sp.r * 255).toLong() shl 16) or ((sp.g * 255).toLong() shl 8) or (sp.b * 255).toLong())
                    drawMesh(sparkCubeMesh, 0.35f, (sp.life / sp.maxLife).coerceIn(0f, 1f), tint)
                }
            }
        }

        // =========================================================================
        // PASS 3: FIRST-PERSON WEAPON (Depth cleared, SOLID opaque — ZERO clipping/ghosting!)
        // =========================================================================
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(true)
        drawFirstPersonWeapon(snap.weapon, snap.heatLevel)
    }

    private fun bindShaderEnvironment(
        cx: Float, cy: Float, cz: Float,
        er: Float, eg: Float, eb: Float,
        bright: Float, fogDens: Float
    ) {
        GLES30.glUseProgram(program)
        GLES30.glUniform3f(uCamPosLoc, cx, cy, cz)
        GLES30.glUniform3f(uEnvColorLoc, er, eg, eb)
        GLES30.glUniform1f(uEnvBrightLoc, bright)
        GLES30.glUniform1f(uFogDensityLoc, fogDens)
    }

    private fun drawWorldHealthBar(x: Float, y: Float, z: Float, yawDeg: Float, pct: Float, hexColor: Long) {
        val clamped = pct.coerceIn(0.05f, 1f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, 1.08f, 0.72f, 1f)
        drawMesh(barQuadMesh, -0.78f, 0.85f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, -(1f - clamped) * 0.5f, 0f, 0.03f)
        Matrix.scaleM(modelMatrix, 0, clamped, 0.56f, 1f)
        drawMesh(barQuadMesh, 0.25f, 0.96f, hexColor)
    }

    private fun drawShowcaseWeapon(weapon: WeaponId) {
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDepthMask(true)
        Matrix.setIdentityM(viewMatrix, 0)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        Matrix.setIdentityM(tempBaseMatrix, 0)
        Matrix.translateM(tempBaseMatrix, 0, 0.34f, -0.14f + sin(elapsedSec * 1.4f) * 0.035f, -1.62f)
        Matrix.rotateM(tempBaseMatrix, 0, 14f + sin(elapsedSec * 0.7f) * 18f, 0f, 1f, 0f)
        Matrix.rotateM(tempBaseMatrix, 0, -6f, 1f, 0f, 0f)
        Matrix.scaleM(tempBaseMatrix, 0, 1.38f, 1.38f, 1.38f)
        System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
        drawMesh(weaponMeshes[weapon] ?: weaponMeshes.values.first(), 0f, 1f)
        if (weapon == WeaponId.HYDRA_CANNON) {
            System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
            Matrix.rotateM(modelMatrix, 0, elapsedSec * 180f, 0f, 0f, 1f)
            drawMesh(hydraBarrelsMesh, 0f, 1f)
        }
    }

    private fun drawFirstPersonWeapon(weapon: WeaponId, heatLevel: Float) {
        val snap = snapshot
        Matrix.setIdentityM(viewMatrix, 0)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        GLES30.glUseProgram(program)

        val anim = snap.weaponAnimStyle
        val kickMult = when (anim) {
            WeaponAnimStyle.TACTICAL -> 1.0f
            WeaponAnimStyle.HEAVY_KICK -> 1.55f
            WeaponAnimStyle.SNAP_SMOOTH -> 0.58f
            WeaponAnimStyle.CYBER_FLOAT -> 0.80f
        }
        val equipFrac = (equipTimer / 0.28f).coerceIn(0f, 1f)
        val equipDropY = -equipFrac * equipFrac * 0.28f
        val equipPitch = -equipFrac * 36f
        val equipRoll = equipFrac * 22f

        val hipX = (0.19f + snap.weaponHipOffsetX).coerceIn(0.04f, 0.36f)
        val hipY = (-0.20f + snap.weaponHipOffsetY).coerceIn(-0.34f, -0.06f)
        val hipZ = -0.68f
        val pumpKick = if (pumpRackTimer > 0f) sin((pumpRackTimer / 0.42f) * PI).toFloat() else 0f
        val jitterX = when {
            weapon == WeaponId.VIPER_SMG && recoilAmount > 0.03f -> sin(elapsedSec * 90f) * 0.012f * kickMult
            weapon == WeaponId.HYDRA_CANNON && hydraSpinSpeed > 120f -> sin(elapsedSec * 120f) * 0.006f
            else -> 0f
        }
        val boltRoll = when (weapon) {
            WeaponId.LANCER_SNIPER -> pumpKick * 22f * kickMult
            WeaponId.NOVA_ARC -> sin(elapsedSec * 5.2f) * 2.2f * (1f - adsBlend)
            WeaponId.AETHER_PLASMA -> sin(elapsedSec * 2.8f) * 1.4f * (1f - adsBlend)
            else -> 0f
        }
        val swayFreq = if (anim == WeaponAnimStyle.SNAP_SMOOTH) 0.7f else 1.15f
        val swayAmp = if (anim == WeaponAnimStyle.CYBER_FLOAT) 1.6f else 1.0f
        val swayX = if (snap.scopeBreathSway && adsBlend > 0.25f) sin(elapsedSec * swayFreq) * 0.0045f * adsBlend else 0f
        val swayY = if (snap.scopeBreathSway && adsBlend > 0.25f) sin(elapsedSec * swayFreq * 2f) * 0.0030f * adsBlend else 0f
        val floatY = if (anim == WeaponAnimStyle.CYBER_FLOAT) sin(elapsedSec * 3.1f) * 0.014f * (1f - adsBlend) else 0f
        val floatRoll = if (anim == WeaponAnimStyle.CYBER_FLOAT) sin(elapsedSec * 2.0f) * 4.5f * (1f - adsBlend) else 0f

        val x = hipX * (1f - adsBlend) + jitterX + swayX
        val y = hipY * (1f - adsBlend) + (-0.072f) * adsBlend - recoilAmount * 0.026f * kickMult - pumpKick * 0.042f + swayY + equipDropY + floatY
        val z = hipZ + recoilAmount * 0.18f * kickMult + adsBlend * 0.14f
        val reloadTilt = if (reloadTimer > 0f) sin((reloadTimer / reloadDuration) * PI).toFloat() * (if (anim == WeaponAnimStyle.HEAVY_KICK) 52f else 42f) else 0f
        val inspectSpin = if (inspectTimer > 0f) sin((inspectTimer / 1.6f) * PI).toFloat() * 64f else 0f
        val breathY = sin(elapsedSec * 2.1f) * 0.005f * swayAmp * (1f - adsBlend)
        val wScale = 0.90f * snap.weaponScale.coerceIn(0.75f, 1.35f)

        Matrix.setIdentityM(tempBaseMatrix, 0)
        Matrix.translateM(tempBaseMatrix, 0, x, y + breathY, z)
        val pitchDeg = recoilAmount * (if (weapon == WeaponId.PULSE_BLASTER) 28f else 21f) * kickMult - reloadTilt * 0.45f + equipPitch
        Matrix.rotateM(tempBaseMatrix, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(tempBaseMatrix, 0, inspectSpin, 0f, 1f, 0f)
        Matrix.rotateM(tempBaseMatrix, 0, reloadTilt + boltRoll + equipRoll + floatRoll, 0f, 0f, 1f)
        Matrix.scaleM(tempBaseMatrix, 0, wScale, wScale, wScale)

        val heatFlash = if (weapon.hasOverheat) (heatLevel * 0.5f) else 0f
        val heatTint = if (weapon.hasOverheat && heatLevel > 0.4f) {
            if (heatLevel > 0.8f) 0xF43F5EL else 0xFB923CL
        } else -1L
        val flashAmt = if (snap.muzzleFlashEnabled) {
            (muzzleFlashTimer * 6.5f).coerceAtLeast(heatFlash)
        } else {
            heatFlash
        }
        System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
        drawMesh(weaponMeshes[weapon] ?: weaponMeshes.values.first(), flashAmt, 1f, heatTint)
        if (weapon == WeaponId.HYDRA_CANNON) {
            System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
            Matrix.rotateM(modelMatrix, 0, hydraSpinAngle, 0f, 0f, 1f)
            drawMesh(hydraBarrelsMesh, flashAmt * 0.7f, 1f)
        }

        // Crisp additive 3D muzzle flash starburst at barrel tip
        if (muzzleFlashTimer > 0f && snap.muzzleFlashEnabled && snap.showMuzzleSparks) {
            val mfFrac = (muzzleFlashTimer / 0.08f).coerceIn(0f, 1f)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glDepthMask(false)
            System.arraycopy(tempBaseMatrix, 0, modelMatrix, 0, 16)
            val muzzleZ = when (weapon) {
                WeaponId.LANCER_SNIPER -> -0.78f
                WeaponId.HYDRA_CANNON -> -0.68f
                WeaponId.PULSE_BLASTER -> -0.34f
                else -> -0.58f
            }
            Matrix.translateM(modelMatrix, 0, 0f, 0.06f, muzzleZ)
            Matrix.rotateM(modelMatrix, 0, elapsedSec * 900f, 0f, 0f, 1f)
            val sCore = 0.85f + mfFrac * 1.45f
            Matrix.scaleM(modelMatrix, 0, sCore * 1.3f, sCore * 1.3f, sCore * 0.65f)
            drawMesh(sparkCubeMesh, 1.0f, mfFrac * 0.92f, weapon.colorHex)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glDepthMask(true)
        }
    }

    private fun drawMesh(mesh: ProceduralMesh, flash: Float, alpha: Float, tintHex: Long = -1L) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform1f(uFlashLoc, flash)
        GLES30.glUniform1f(uAlphaLoc, alpha)
        if (tintHex >= 0L) {
            GLES30.glUniform4f(
                uTintLoc,
                ((tintHex shr 16) and 0xFF) / 255f,
                ((tintHex shr 8) and 0xFF) / 255f,
                (tintHex and 0xFF) / 255f,
                1f
            )
        } else {
            GLES30.glUniform4f(uTintLoc, 0f, 0f, 0f, 0f)
        }
        val stride = 10 * 4
        mesh.buffer.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, mesh.buffer)
        mesh.buffer.position(3)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, mesh.buffer)
        mesh.buffer.position(6)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, mesh.buffer)
        mesh.buffer.position(9)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, stride, mesh.buffer)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, mesh.vertexCount)
    }

    private fun drawWorldGrid(alpha: Float, accentHex: Long) {
        GLES30.glUseProgram(lineProgram)
        GLES30.glLineWidth(2.2f)
        GLES30.glUniformMatrix4fv(uLineMvpLoc, 1, false, vpMatrix, 0)
        val r = ((accentHex shr 16) and 0xFF) / 255f
        val g = ((accentHex shr 8) and 0xFF) / 255f
        val b = (accentHex and 0xFF) / 255f
        GLES30.glUniform4f(uLineColorLoc, r, g, b, alpha)
        gridBuffer.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, gridBuffer)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, gridVertexCount)
    }

    private fun drawLine(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float, a: Float
    ) {
        GLES30.glUseProgram(lineProgram)
        GLES30.glUniformMatrix4fv(uLineMvpLoc, 1, false, vpMatrix, 0)
        GLES30.glUniform4f(uLineColorLoc, r, g, b, a)
        GLES30.glLineWidth(3.5f)
        lineBuf.position(0)
        lineBuf.put(x1); lineBuf.put(y1); lineBuf.put(z1)
        lineBuf.put(x2); lineBuf.put(y2); lineBuf.put(z2)
        lineBuf.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, lineBuf)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, 2)
    }

    private fun createProgram(vs: String, fs: String): Int {
        val status = IntArray(1)
        val vShader = GLES30.glCreateShader(GLES30.GL_VERTEX_SHADER).also {
            GLES30.glShaderSource(it, vs)
            GLES30.glCompileShader(it)
            GLES30.glGetShaderiv(it, GLES30.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                Log.e("NeonArGl", "Vertex shader compile failed: ${GLES30.glGetShaderInfoLog(it)}")
            }
        }
        val fShader = GLES30.glCreateShader(GLES30.GL_FRAGMENT_SHADER).also {
            GLES30.glShaderSource(it, fs)
            GLES30.glCompileShader(it)
            GLES30.glGetShaderiv(it, GLES30.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                Log.e("NeonArGl", "Fragment shader compile failed: ${GLES30.glGetShaderInfoLog(it)}")
            }
        }
        val prog = GLES30.glCreateProgram().also {
            GLES30.glAttachShader(it, vShader)
            GLES30.glAttachShader(it, fShader)
            GLES30.glLinkProgram(it)
            GLES30.glGetProgramiv(it, GLES30.GL_LINK_STATUS, status, 0)
            if (status[0] == 0) {
                Log.e("NeonArGl", "Program link failed: ${GLES30.glGetProgramInfoLog(it)}")
            }
        }
        GLES30.glDeleteShader(vShader)
        GLES30.glDeleteShader(fShader)
        return prog
    }

    companion object {
        private const val VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec3 aColor;
            layout(location = 3) in float aEmissive;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            out vec3 vNormal;
            out vec3 vWorldPos;
            out vec3 vColor;
            out float vEmissive;
            void main() {
                vec4 world = uModel * vec4(aPos, 1.0);
                gl_Position = uMvp * vec4(aPos, 1.0);
                vWorldPos = world.xyz;
                vNormal = mat3(uModel) * aNormal;
                vColor = aColor;
                vEmissive = aEmissive;
            }
        """

        private const val FRAGMENT_SHADER = """#version 300 es
            precision mediump float;
            in vec3 vNormal;
            in vec3 vWorldPos;
            in vec3 vColor;
            in float vEmissive;
            uniform vec3 uCamPos;
            uniform vec3 uEnvColor;
            uniform float uEnvBright;
            uniform float uFogDensity;
            uniform float uFlash;
            uniform float uAlpha;
            uniform vec4 uTint;
            out vec4 fragColor;
            void main() {
                vec3 n = normalize(vNormal + vec3(0.0, 0.0001, 0.0));
                vec3 viewDir = normalize(uCamPos - vWorldPos + vec3(0.0, 0.0, 0.0001));
                vec3 lightDir = normalize(vec3(0.45, 0.85, 0.55));
                vec3 halfVec = normalize(lightDir + viewDir + vec3(0.0, 0.0001, 0.0));
                float diff = max(dot(n, lightDir), 0.0);
                float spec = pow(max(dot(n, halfVec), 0.0), 28.0) * (0.28 + uEnvBright * 0.40);
                float fresnel = pow(1.0 - max(dot(n, viewDir), 0.0), 3.0) * (1.0 - vEmissive * 0.5);

                vec3 base = mix(vColor, uTint.rgb, uTint.a);
                vec3 ambient = base * uEnvColor * (0.34 + uEnvBright * 0.36);
                vec3 diffuse = base * diff * (0.48 + uEnvBright * 0.38);
                vec3 specular = uEnvColor * spec;
                vec3 rim = mix(uEnvColor, base, 0.45) * fresnel * 0.42;
                vec3 glow = base * vEmissive * 0.80;

                vec3 lit = ambient + diffuse + specular + rim + glow;

                float dist = length(uCamPos - vWorldPos);
                float fog = clamp(exp(-dist * uFogDensity), 0.25, 1.0);
                lit = mix(uEnvColor * (0.14 + uEnvBright * 0.16), lit, fog);

                if (uFlash > 0.0) {
                    lit = mix(lit, vec3(1.0, 0.96, 0.85), clamp(uFlash, 0.0, 1.0));
                } else if (uFlash < 0.0) {
                    lit = lit * (1.0 + uFlash);
                }
                fragColor = vec4(lit * uAlpha, uAlpha);
            }
        """

        private const val LINE_VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec3 aPos;
            uniform mat4 uMvp;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """

        private const val LINE_FRAGMENT_SHADER = """#version 300 es
            precision mediump float;
            uniform vec4 uColor;
            out vec4 fragColor;
            void main() {
                fragColor = vec4(uColor.rgb * uColor.a, uColor.a);
            }
        """
    }
}
