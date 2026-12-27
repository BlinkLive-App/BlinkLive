package com.raybandiscord.stream

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.mockdevice.api.camera.CameraFacing
import com.raybandiscord.stream.mock.MockDeviceViewModel
import com.raybandiscord.stream.stream.StreamViewModel
import com.raybandiscord.stream.ui.DiscordGuideSheet
import com.raybandiscord.stream.ui.HomeScreen
import com.raybandiscord.stream.ui.MockDeviceSheet
import com.raybandiscord.stream.ui.RegistrationHelpDialog
import com.raybandiscord.stream.ui.StreamScreen
import com.raybandiscord.stream.ui.WifiObsSheet
import com.raybandiscord.stream.ui.theme.RayBanDiscordTheme
import com.raybandiscord.stream.wearables.WearablesViewModel
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MainActivity : ComponentActivity() {

  companion object {
    private val REQUIRED_PERMISSIONS =
        arrayOf(
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.INTERNET,
        )
  }

  private val wearablesViewModel: WearablesViewModel by viewModels()
  private val streamViewModel: StreamViewModel by viewModels {
    StreamViewModel.Factory(application, wearablesViewModel)
  }
  private val mockViewModel: MockDeviceViewModel by viewModels()

  private var datInitialized = false
  private var notificationRequested = false
  private val permissionMutex = Mutex()
  private var wearablePermissionContinuation: CancellableContinuation<PermissionStatus>? = null
  private var pendingMockCameraFacing: CameraFacing? = null

  private val bluetoothPermissionLauncher =
      registerForActivityResult(RequestMultiplePermissions()) { results ->
        wearablesViewModel.onPermissionsResult(results) {
          if (!datInitialized) {
            Wearables.initialize(this)
            datInitialized = true
          }
        }
        requestNotificationPermissionOnce()
      }

  private val notificationPermissionLauncher = registerForActivityResult(RequestPermission()) {}

  private val phoneCameraPermissionLauncher =
      registerForActivityResult(RequestPermission()) { granted ->
        val facing = pendingMockCameraFacing
        pendingMockCameraFacing = null
        if (granted && facing != null) {
          mockViewModel.usePhoneCamera(facing)
        } else if (!granted) {
          Toast.makeText(
                  this,
                  "Necesitas permiso de cámara para simular con la cámara del móvil.",
                  Toast.LENGTH_SHORT,
              )
              .show()
        }
      }

  private val wearablesPermissionLauncher =
      registerForActivityResult(Wearables.RequestPermissionContract()) { result ->
        val status = result.getOrDefault(PermissionStatus.Denied)
        wearablePermissionContinuation?.resume(status)
        wearablePermissionContinuation = null
      }

  private suspend fun requestWearablesPermission(permission: Permission): PermissionStatus {
    return permissionMutex.withLock {
      suspendCancellableCoroutine { continuation ->
        wearablePermissionContinuation = continuation
        continuation.invokeOnCancellation { wearablePermissionContinuation = null }
        wearablesPermissionLauncher.launch(permission)
      }
    }
  }

  private fun requestMockPhoneCamera(facing: CameraFacing) {
    if (
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    ) {
      mockViewModel.usePhoneCamera(facing)
    } else {
      pendingMockCameraFacing = facing
      phoneCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  private fun requestNotificationPermissionOnce() {
    if (notificationRequested) return
    notificationRequested = true
    if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
    ) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }

  private fun launchDiscordApp() {
    val intent = packageManager.getLaunchIntentForPackage("com.discord")
    if (intent != null) {
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      startActivity(intent)
    } else {
      Toast.makeText(this, "No se encontró la app de Discord instalada.", Toast.LENGTH_SHORT).show()
    }
  }

  private fun applyWindowMode(
      cleanMode: Boolean,
      blackoutMode: Boolean,
      keepScreenOn: Boolean,
  ) {
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if (cleanMode || blackoutMode) {
      controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
      controller.show(WindowInsetsCompat.Type.systemBars())
    }

    if (keepScreenOn) {
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    val params = window.attributes
    val desiredBrightness = if (blackoutMode) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    if (params.screenBrightness != desiredBrightness) {
      params.screenBrightness = desiredBrightness
      window.attributes = params
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    setContent {
      RayBanDiscordTheme {
        val wearablesState by wearablesViewModel.uiState.collectAsStateWithLifecycle()
        val streamState by streamViewModel.uiState.collectAsStateWithLifecycle()
        val mockState by mockViewModel.uiState.collectAsStateWithLifecycle()

        var showGuideSheet by remember { mutableStateOf(false) }
        var showWifiSheet by remember { mutableStateOf(false) }
        var showMockSheet by remember { mutableStateOf(false) }
        val snackbarHostState = remember { SnackbarHostState() }

        LaunchedEffect(
            streamState.isCleanDiscordMode,
            streamState.isPocketBlackoutMode,
            streamState.keepScreenOn,
        ) {
          applyWindowMode(
              cleanMode = streamState.isCleanDiscordMode,
              blackoutMode = streamState.isPocketBlackoutMode,
              keepScreenOn = streamState.keepScreenOn,
          )
        }

        LaunchedEffect(wearablesState.recentError?.id) {
          val error = wearablesState.recentError ?: return@LaunchedEffect
          snackbarHostState.showSnackbar(error.message)
          wearablesViewModel.clearError(error.id)
        }

        Box(modifier = Modifier.fillMaxSize()) {
          if (!wearablesState.isRegistered) {
            HomeScreen(
                wearablesState = wearablesState,
                onConnectClick = { wearablesViewModel.startRegistration(this@MainActivity) },
                onOpenGuide = { showGuideSheet = true },
                onOpenSimulator = { showMockSheet = true },
                onOpenRegistrationHelp = wearablesViewModel::openRegistrationHelp,
            )
          } else {
            StreamScreen(
                wearablesState = wearablesState,
                streamState = streamState,
                onStartBroadcast = streamViewModel::startBroadcast,
                onStopStream = streamViewModel::stopStream,
                onEndSession = streamViewModel::stopSession,
                onRotate = streamViewModel::rotateVideo,
                onToggleMirror = streamViewModel::toggleMirror,
                onToggleFillScreen = streamViewModel::toggleFillScreen,
                onEnterCleanMode = { streamViewModel.setCleanDiscordMode(true) },
                onExitCleanMode = { streamViewModel.setCleanDiscordMode(false) },
                onExitBlackoutMode = { streamViewModel.setPocketBlackoutMode(false) },
                onSelectQuality = streamViewModel::selectQuality,
                onSelectFps = streamViewModel::selectFps,
                onOpenWifiSheet = { showWifiSheet = true },
                onOpenGuide = { showGuideSheet = true },
                onOpenSimulator = { showMockSheet = true },
                onOpenDiscord = ::launchDiscordApp,
                onDisconnect = { wearablesViewModel.startUnregistration(this@MainActivity) },
                onOpenFirmwareUpdate = { wearablesViewModel.openFirmwareUpdate(this@MainActivity) },
                onOpenDatAppUpdate = { wearablesViewModel.openDATGlassesAppUpdate(this@MainActivity) },
                onConfirmCameraPermission = {
                  streamViewModel.confirmCameraPermissionRedirect(::requestWearablesPermission)
                },
                onCancelCameraPermission = streamViewModel::cancelCameraPermissionRedirect,
            )
          }

          SnackbarHost(
              hostState = snackbarHostState,
              modifier = Modifier.align(Alignment.TopCenter).padding(top = 56.dp, start = 16.dp, end = 16.dp),
          )

          if (wearablesState.showRegistrationHelp) {
            RegistrationHelpDialog(onDismiss = wearablesViewModel::closeRegistrationHelp)
          }
          if (showGuideSheet) {
            DiscordGuideSheet(onDismiss = { showGuideSheet = false })
          }
          if (showWifiSheet) {
            WifiObsSheet(
                streamState = streamState,
                onToggleServer = streamViewModel::toggleWifiServer,
                onRefreshIp = streamViewModel::refreshWifiIp,
                onJpegQualityChange = streamViewModel::setJpegQuality,
                onEnterBlackoutMode = { streamViewModel.setPocketBlackoutMode(true) },
                onDismiss = { showWifiSheet = false },
            )
          }
          if (showMockSheet) {
            MockDeviceSheet(
                mockState = mockState,
                onPairAndPrepare = mockViewModel::pairAndPrepareGlasses,
                onUsePhoneCamera = ::requestMockPhoneCamera,
                onUseVideoUri = mockViewModel::useVideoUri,
                onDisable = {
                  lifecycleScope.launch { mockViewModel.disableSimulator() }
                },
                onDismiss = { showMockSheet = false },
            )
          }
        }
      }
    }
  }

  override fun onStart() {
    super.onStart()
    bluetoothPermissionLauncher.launch(REQUIRED_PERMISSIONS)
  }
}
