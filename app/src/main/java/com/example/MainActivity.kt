package com.example

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ar.ArGlSurfaceView
import com.example.ar.ArLocationTracker
import com.example.ar.ArSensorTracker
import com.example.ar.EnvironmentAdapter
import com.example.engine.GameViewModel
import com.example.model.GameMode
import com.example.model.OrientationMode
import com.example.model.ScreenPhase
import com.example.ui.screens.BootSplashScreen
import com.example.ui.screens.BuyPhaseSheet
import com.example.ui.screens.CalibrationScreen
import com.example.ui.screens.CombatHud
import com.example.ui.screens.PostMatchScreen
import com.example.ui.screens.SettingsSheet
import com.example.ui.screens.TacticalMapScreen
import com.example.ui.screens.TitleScreen
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.MonoFont
import com.example.ui.theme.NeonColors
import com.example.ui.theme.NeonStrikeTheme
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    private val gameViewModel: GameViewModel by viewModels()
    private lateinit var sensorTracker: ArSensorTracker
    private lateinit var locationTracker: ArLocationTracker
    private lateinit var environmentAdapter: EnvironmentAdapter
    private val envAnalysisExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        sensorTracker = ArSensorTracker(this)
        environmentAdapter = EnvironmentAdapter(this)
        locationTracker = ArLocationTracker(this) { eastDelta, southDelta, acc, speed, step ->
            gameViewModel.updateGpsMovement(eastDelta, southDelta, acc, speed, step)
        }
        // Connect real-world 4-way footsteps (FWD/BACK/LEFT/RIGHT PDR) directly to player 3D position!
        sensorTracker.onStepDetected = { dx, dz, stepM, speedMps, dirLabel ->
            runOnUiThread {
                gameViewModel.updatePdrStep(dx, dz, stepM, speedMps, dirLabel)
            }
        }
        gameViewModel.onOrientationChanged = { mode ->
            applyOrientationMode(mode)
        }
        gameViewModel.onRecenterRequested = {
            sensorTracker.recenter()
        }
        applyOrientationMode(gameViewModel.uiState.value.settings.orientationMode)

        setContent {
            NeonStrikeTheme {
                NeonStrikeApp(
                    viewModel = gameViewModel,
                    sensorTracker = sensorTracker,
                    locationTracker = locationTracker,
                    environmentAdapter = environmentAdapter,
                    envAnalysisExecutor = envAnalysisExecutor,
                    onCycleOrientation = {
                        val next = when (gameViewModel.uiState.value.settings.orientationMode) {
                            OrientationMode.AUTO -> OrientationMode.LANDSCAPE
                            OrientationMode.LANDSCAPE -> OrientationMode.PORTRAIT
                            OrientationMode.PORTRAIT -> OrientationMode.AUTO
                        }
                        gameViewModel.updateSettings { it.copy(orientationMode = next) }
                    }
                )
            }
        }
    }

    private fun applyOrientationMode(mode: OrientationMode) {
        requestedOrientation = when (mode) {
            OrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            OrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    override fun onResume() {
        super.onResume()
        sensorTracker.start()
        environmentAdapter.start()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            gameViewModel.setGpsActive(locationTracker.start())
        }
    }

    override fun onPause() {
        super.onPause()
        sensorTracker.stop()
        environmentAdapter.stop()
        locationTracker.stop()
    }

    override fun onDestroy() {
        envAnalysisExecutor.shutdownNow()
        super.onDestroy()
    }
}

@Composable
private fun NeonStrikeApp(
    viewModel: GameViewModel,
    sensorTracker: ArSensorTracker,
    locationTracker: ArLocationTracker,
    environmentAdapter: EnvironmentAdapter,
    envAnalysisExecutor: java.util.concurrent.ExecutorService,
    onCycleOrientation: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPermission = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasLocationPermission = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        viewModel.updatePermissions(hasCameraPermission, hasLocationPermission)
        if (hasLocationPermission) {
            viewModel.setGpsActive(locationTracker.start())
        }
    }

    val requestPermissionsNow: () -> Unit = {
        val needed = buildList {
            if (!hasCameraPermission) add(Manifest.permission.CAMERA)
            if (!hasLocationPermission) add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())
    }

    LaunchedEffect(Unit) {
        viewModel.updatePermissions(hasCameraPermission, hasLocationPermission)
        requestPermissionsNow()
        while (true) {
            val status = sensorTracker.getSensorStatus()
            viewModel.updateSensorStatus(
                status.motionReady,
                status.compassReady,
                status.sensorLabel,
                status.pdrReady,
                status.lastMoveDir
            )
            viewModel.updateEnvironmentProfile(environmentAdapter.profile)
            delay(250L)
        }
    }

    LaunchedEffect(isLandscape) {
        viewModel.setIsLandscape(isLandscape)
    }

    LaunchedEffect(
        state.settings.gyroEnabled,
        state.settings.trueArLock,
        state.settings.gyroSensitivity,
        state.settings.gyroSmoothing,
        state.settings.cameraYawTrimDeg,
        state.settings.invertY,
        state.settings.pdrWalkEnabled,
        state.settings.stepStrideScale,
        state.settings.stepSensitivity
    ) {
        sensorTracker.gyroEnabled = state.settings.gyroEnabled
        sensorTracker.trueArLock = state.settings.trueArLock
        sensorTracker.gyroSensitivity = state.settings.gyroSensitivity
        sensorTracker.gyroSmoothing = state.settings.gyroSmoothing
        sensorTracker.cameraYawTrimDeg = state.settings.cameraYawTrimDeg
        sensorTracker.invertY = state.settings.invertY
        sensorTracker.pdrEnabled = state.settings.pdrWalkEnabled
        sensorTracker.stepStrideScale = state.settings.stepStrideScale
        sensorTracker.stepSensitivity = state.settings.stepSensitivity
    }

    BackHandler(enabled = state.showSettings || state.showMap || state.showArmoryInBuy || (state.phase != ScreenPhase.TITLE && state.phase != ScreenPhase.BOOT)) {
        when {
            state.showSettings -> viewModel.toggleSettings()
            state.showMap -> viewModel.toggleMap()
            state.showArmoryInBuy -> viewModel.toggleBuyArmory()
            else -> viewModel.exitToTitle()
        }
    }

    val glView = remember {
        ArGlSurfaceView(context, sensorTracker).also {
            viewModel.rendererRef = it.renderer
            viewModel.pushRenderSnapshot()
        }
    }

    DisposableEffect(lifecycleOwner, glView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glView.onResume()
                Lifecycle.Event.ON_PAUSE -> glView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NeonColors.VoidBlack)
    ) {
        // Layer 0: Arena backdrop fallback when camera isn't streaming yet
        Image(
            painter = painterResource(id = R.drawable.img_arena_backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x66040814))
        )

        // Layer 1: Live CameraX rear camera feed + ImageAnalysis EnvironmentAdapter!
        val showLiveCamera = state.settings.cameraEnabled && hasCameraPermission && !isAndroidEmulator()
        if (showLiveCamera) {
            val previewView = remember {
                PreviewView(context).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }
            }
            DisposableEffect(previewView, lifecycleOwner) {
                val observer = Observer<PreviewView.StreamState> { streamState ->
                    viewModel.setCameraActive(streamState == PreviewView.StreamState.STREAMING)
                }
                previewView.previewStreamState.observe(lifecycleOwner, observer)
                val providerFuture = ProcessCameraProvider.getInstance(context)
                providerFuture.addListener({
                    try {
                        val provider = providerFuture.get()
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                            .build()
                            .also {
                                it.setAnalyzer(envAnalysisExecutor, environmentAdapter)
                            }
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                    } catch (_: Throwable) {
                        viewModel.setCameraActive(false)
                    }
                }, ContextCompat.getMainExecutor(context))
                onDispose {
                    previewView.previewStreamState.removeObserver(observer)
                    viewModel.setCameraActive(false)
                }
            }
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
            // Customizable visor scrim tint reacting to bright daylight vs dark neon room
            val baseScrim = state.settings.cameraScrimAlpha.coerceIn(0f, 0.65f)
            val scrimAlpha = (baseScrim + (1f - state.envProfile.brightness) * 0.08f).coerceIn(0f, 0.72f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF040A18).copy(alpha = scrimAlpha))
            )
        }

        // Layer 2: Zero-Ghosting Solid Two-Pass OpenGL ES 3.0 3D AR Viewport
        AndroidView(
            factory = { glView },
            modifier = Modifier.fillMaxSize()
        )

        // Layer 3: Adaptive Compose UI per phase
        when (state.phase) {
            ScreenPhase.BOOT -> BootSplashScreen(onFinished = viewModel::finishBoot)
            ScreenPhase.TITLE -> TitleScreen(
                state = state,
                onSelectMode = viewModel::selectMode,
                onSelectMap = viewModel::selectMap,
                onSelectWeapon = viewModel::selectWeapon,
                onDeploy = viewModel::openCalibration,
                onOpenSettings = viewModel::toggleSettings,
                onCycleOrientation = onCycleOrientation
            )
            ScreenPhase.CALIBRATION -> CalibrationScreen(
                state = state,
                onRequestPermissions = requestPermissionsNow,
                onRecenter = { sensorTracker.recenter() },
                onStartMatch = { viewModel.startMatch(state.mode) },
                onBack = viewModel::exitToTitle
            )
            ScreenPhase.COUNTDOWN -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99040712)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (state.mode == GameMode.SPIKE_OPS) "DEPLOYING SPIKE OPS" else "DEPLOYING ADAPTIVE ARENA",
                        fontFamily = MonoFont,
                        fontSize = 13.sp,
                        color = NeonColors.Cyan,
                        letterSpacing = 3.sp
                    )
                    Text(
                        text = "${state.countdownSec}",
                        fontFamily = DisplayFont,
                        fontSize = 96.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
            ScreenPhase.ROUND_END -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB3040712)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = state.lastRoundBanner ?: "ROUND COMPLETE",
                        fontFamily = DisplayFont,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonColors.Amber
                    )
                    Text(
                        text = "BLUE ${state.blueScore}  —  ${state.redScore} RED",
                        fontFamily = MonoFont,
                        fontSize = 16.sp,
                        color = Color.White
                    )
                }
            }
            ScreenPhase.BUY_PHASE, ScreenPhase.PLAYING -> CombatHud(
                state = state,
                onAimDrag = { dx, dy -> sensorTracker.nudgeAim(dx, dy, 1.0f) },
                onMoveRelative = viewModel::movePlayerRelative,
                onMoveContinuous = viewModel::movePlayerContinuous,
                onFireStart = viewModel::onFireStart,
                onFireEnd = viewModel::onFireEnd,
                onToggleAds = viewModel::toggleAds,
                onReload = viewModel::triggerReload,
                onDash = { viewModel.triggerDash(sensorTracker.getCameraOrientation().forward) },
                onEmp = viewModel::triggerEmp,
                onInspect = viewModel::triggerInspect,
                onCollectPickup = viewModel::collectPickup,
                onSelectWeapon = viewModel::selectWeapon,
                onSpikeHold = viewModel::setSpikeHold,
                onOpenMap = viewModel::toggleMap,
                onOpenSettings = viewModel::toggleSettings,
                onOpenBuyArmory = viewModel::toggleBuyArmory,
                onRecenter = { sensorTracker.recenter() },
                onCycleOrientation = onCycleOrientation,
                onToggleMute = viewModel::toggleMute
            )
            ScreenPhase.POST_MATCH -> PostMatchScreen(
                state = state,
                onPlayAgain = { viewModel.startMatch(state.mode) },
                onExitTitle = viewModel::exitToTitle
            )
        }

        if (state.showArmoryInBuy && state.phase == ScreenPhase.BUY_PHASE) {
            BuyPhaseSheet(
                state = state,
                onBuyWeapon = viewModel::buyWeaponInSpike,
                onBuyShield = viewModel::buyShieldInSpike,
                onClose = viewModel::toggleBuyArmory
            )
        }
        if (state.showMap) {
            TacticalMapScreen(
                state = state,
                onCollectPickup = viewModel::collectPickup,
                onClose = viewModel::toggleMap
            )
        }
        if (state.showSettings) {
            SettingsSheet(
                state = state,
                onUpdate = viewModel::updateSettings,
                onResetUi = viewModel::resetUiSettings,
                onRecenter = { sensorTracker.recenter() },
                onPreviewSound = viewModel::previewWeaponSound,
                onClose = viewModel::toggleSettings
            )
        }
    }
}

private fun isAndroidEmulator(): Boolean {
    val fp = Build.FINGERPRINT.lowercase()
    val model = Build.MODEL.lowercase()
    val hw = Build.HARDWARE.lowercase()
    val mfg = Build.MANUFACTURER.lowercase()
    val prod = Build.PRODUCT.lowercase()
    return fp.startsWith("generic") ||
        fp.contains("emulator") ||
        fp.contains("sdk_gphone") ||
        model.contains("emulator") ||
        model.contains("android sdk built for") ||
        model.contains("sdk_gphone") ||
        hw.contains("goldfish") ||
        hw.contains("ranchu") ||
        mfg.contains("genymotion") ||
        prod.contains("sdk_gphone") ||
        prod.contains("emulator")
}
