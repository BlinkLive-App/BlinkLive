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
import com.raybandiscord.stream.i18n.AppLanguageManager
import com.raybandiscord.stream.i18n.LocalizedAppContainer
import com.raybandiscord.stream.mock.MockDeviceViewModel
import com.raybandiscord.stream.stream.StreamViewModel
import com.raybandiscord.stream.ui.AppUpdateDialog
import com.raybandiscord.stream.ui.DiscordGuideSheet
import com.raybandiscord.stream.ui.HomeScreen
import com.raybandiscord.stream.ui.LanguageSelectorSheet
import com.raybandiscord.stream.ui.MockDeviceSheet
import com.raybandiscord.stream.ui.OnboardingSheet
import com.raybandiscord.stream.ui.RegistrationHelpDialog
import com.raybandiscord.stream.ui.StreamScreen
import com.raybandiscord.stream.ui.TwitchLiveSheet
import com.raybandiscord.stream.ui.WifiObsSheet
import com.raybandiscord.stream.ui.theme.RayBanDiscordTheme
import com.raybandiscord.stream.update.AppUpdateManager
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
    StreamViewModel.Factory(application, wearablesViewModel.repository)
  }
  private val mockViewModel: MockDeviceViewModel by viewModels()
  private val updateManager by lazy {
    AppUpdateManager(applicationContext, BuildConfig.VERSION_NAME)
  }

  private var notificationRequested = false
  private var startupUpdateChecked = false
  private val permissionMutex = Mutex()
  private var wearablePermissionContinuation: CancellableContinuation<PermissionStatus>? = null
  private var pendingMockCameraFacing: CameraFacing? = null

  private val bluetoothPermissionLauncher =
      registerForActivityResult(RequestMultiplePermissions()) { results ->
        wearablesViewModel.onPermissionsResult(results)
        requestNotificationPermissionOnce()
      }

  private val notificationPermissionLauncher = registerForActivityResult(RequestPermission()) {}

  private val recordAudioPermissionLauncher =
      registerForActivityResult(RequestPermission()) { granted ->
        streamViewModel.startTwitchLive(hasAudioPermission = granted)
      }

  private val phoneCameraPermissionLauncher =
      registerForActivityResult(RequestPermission()) { granted ->
        val facing = pendingMockCameraFacing
        pendingMockCameraFacing = null
        if (granted && facing != null) {
          mockViewModel.usePhoneCamera(facing)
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

  private fun requestTwitchLiveWithAudio() {
    val granted =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    if (granted) {
      streamViewModel.startTwitchLive(hasAudioPermission = true)
    } else {
      recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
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
      Toast.makeText(this, "Discord", Toast.LENGTH_SHORT).show()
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
    val desiredBrightness =
        if (blackoutMode) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    if (params.screenBrightness != desiredBrightness) {
      params.screenBrightness = desiredBrightness
      window.attributes = params
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    if (!startupUpdateChecked) {
      startupUpdateChecked = true
      updateManager.checkForUpdates(manualTrigger = false)
    }

    setContent {
      var languageOverride by remember { mutableStateOf(streamViewModel.prefs.languageTag) }

      fun updateLanguageTag(newTag: String) {
        streamViewModel.prefs.languageTag = newTag
        languageOverride = newTag
        streamViewModel.updateTtsLocale(AppLanguageManager.resolveLocale(newTag))
      }

      LocalizedAppContainer(languageOverrideTag = languageOverride) {
        RayBanDiscordTheme {
          val wearablesState by wearablesViewModel.uiState.collectAsStateWithLifecycle()
          val streamState by streamViewModel.uiState.collectAsStateWithLifecycle()
          val mockState by mockViewModel.uiState.collectAsStateWithLifecycle()
          val updateState by updateManager.state.collectAsStateWithLifecycle()

          var showOnboardingSheet by remember {
            mutableStateOf(!streamViewModel.prefs.onboardingCompleted)
          }
          var showDiscordGuideSheet by remember { mutableStateOf(false) }
          var showWifiSheet by remember { mutableStateOf(false) }
          var showTwitchSheet by remember { mutableStateOf(false) }
          var showMockSheet by remember { mutableStateOf(false) }
          var showLanguageSheet by remember { mutableStateOf(false) }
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

          val hasUpdate = updateState.availableUpdate != null

          Box(modifier = Modifier.fillMaxSize()) {
            if (!wearablesState.isRegistered) {
              HomeScreen(
                  wearablesState = wearablesState,
                  isBatteryOptimizationIgnored = streamState.isBatteryOptimizationIgnored,
                  hasUpdateAvailable = hasUpdate,
                  onConnectClick = { wearablesViewModel.startRegistration(this@MainActivity) },
                  onOpenOnboarding = { showOnboardingSheet = true },
                  onOpenSimulator = { showMockSheet = true },
                  onOpenRegistrationHelp = wearablesViewModel::openRegistrationHelp,
                  onRequestBatteryExemption = streamViewModel::requestBatteryOptimizationExemption,
                  onToggleEnglishSystem = {
                    updateLanguageTag(AppLanguageManager.toggleEnglishOrSystem(languageOverride))
                  },
                  onOpenLanguageSheet = { showLanguageSheet = true },
                  onCheckUpdates = { updateManager.checkForUpdates(manualTrigger = true) },
              )
            } else {
              StreamScreen(
                  wearablesState = wearablesState,
                  streamState = streamState,
                  hasUpdateAvailable = hasUpdate,
                  onStartBroadcast = streamViewModel::startBroadcast,
                  onStopStream = streamViewModel::stopStream,
                  onEndSession = streamViewModel::stopSession,
                  onOpenTwitchSheet = { showTwitchSheet = true },
                  onRotate = streamViewModel::rotateVideo,
                  onToggleMirror = streamViewModel::toggleMirror,
                  onToggleFillScreen = streamViewModel::toggleFillScreen,
                  onEnterCleanMode = { streamViewModel.setCleanDiscordMode(true) },
                  onExitCleanMode = { streamViewModel.setCleanDiscordMode(false) },
                  onExitBlackoutMode = { streamViewModel.setPocketBlackoutMode(false) },
                  onSelectQuality = streamViewModel::selectQuality,
                  onSelectFps = streamViewModel::selectFps,
                  onOpenWifiSheet = { showWifiSheet = true },
                  onOpenGuide = { showDiscordGuideSheet = true },
                  onOpenOnboarding = { showOnboardingSheet = true },
                  onOpenSimulator = { showMockSheet = true },
                  onOpenDiscord = ::launchDiscordApp,
                  onDisconnect = { wearablesViewModel.startUnregistration(this@MainActivity) },
                  onRequestBatteryExemption = streamViewModel::requestBatteryOptimizationExemption,
                  onToggleEnglishSystem = {
                    updateLanguageTag(AppLanguageManager.toggleEnglishOrSystem(languageOverride))
                  },
                  onOpenLanguageSheet = { showLanguageSheet = true },
                  onCheckUpdates = { updateManager.checkForUpdates(manualTrigger = true) },
                  onOpenFirmwareUpdate = {
                    wearablesViewModel.openFirmwareUpdate(this@MainActivity)
                  },
                  onOpenDatAppUpdate = {
                    wearablesViewModel.openDATGlassesAppUpdate(this@MainActivity)
                  },
                  onConfirmCameraPermission = {
                    streamViewModel.confirmCameraPermissionRedirect(::requestWearablesPermission)
                  },
                  onCancelCameraPermission = streamViewModel::cancelCameraPermissionRedirect,
              )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier =
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = 56.dp, start = 16.dp, end = 16.dp),
            )

            if (wearablesState.showRegistrationHelp) {
              RegistrationHelpDialog(onDismiss = wearablesViewModel::closeRegistrationHelp)
            }
            if (showOnboardingSheet) {
              OnboardingSheet(
                  isBatteryOptimizationIgnored = streamState.isBatteryOptimizationIgnored,
                  onRequestBatteryExemption = streamViewModel::requestBatteryOptimizationExemption,
                  onFinish = {
                    streamViewModel.prefs.onboardingCompleted = true
                    showOnboardingSheet = false
                  },
              )
            }
            if (showDiscordGuideSheet) {
              DiscordGuideSheet(onDismiss = { showDiscordGuideSheet = false })
            }
            if (showTwitchSheet) {
              TwitchLiveSheet(
                  streamState = streamState,
                  onSaveConfig = streamViewModel::saveTwitchConfig,
                  onClearKey = streamViewModel::clearSavedStreamKey,
                  onStartTwitchLive = ::requestTwitchLiveWithAudio,
                  onStopTwitchLive = streamViewModel::stopTwitchLive,
                  onToggleMicMute = streamViewModel::toggleMicMuted,
                  onConnectChat = streamViewModel::connectTwitchChat,
                  onDisconnectChat = streamViewModel::disconnectTwitchChat,
                  onToggleChatTts = streamViewModel::setChatTtsEnabled,
                  onTestChatVoice = streamViewModel::testChatVoice,
                  onEnterBlackoutMode = {
                    showTwitchSheet = false
                    streamViewModel.setPocketBlackoutMode(true)
                  },
                  onDismiss = { showTwitchSheet = false },
              )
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
                  onDisable = { lifecycleScope.launch { mockViewModel.disableSimulator() } },
                  onDismiss = { showMockSheet = false },
              )
            }
            if (showLanguageSheet) {
              LanguageSelectorSheet(
                  currentOverrideTag = languageOverride,
                  onSelectLanguageTag = ::updateLanguageTag,
                  onDismiss = { showLanguageSheet = false },
              )
            }
            AppUpdateDialog(
                updateState = updateState,
                onConfirmInstall = updateManager::confirmDownloadAndInstall,
                onDismiss = updateManager::dismissDialog,
            )
          }
        }
      }
    }
  }

  override fun onStart() {
    super.onStart()
    streamViewModel.setUiVisible(true)
    bluetoothPermissionLauncher.launch(REQUIRED_PERMISSIONS)
  }

  override fun onResume() {
    super.onResume()
    streamViewModel.refreshBatteryOptimizationStatus()
  }

  override fun onStop() {
    // Al apagar la pantalla o guardar el móvil en el bolsillo, desactivamos sólo el renderizado
    // de vista previa; BroadcastEngine y StreamingService siguen emitiendo en segundo plano.
    if (!isChangingConfigurations) {
      streamViewModel.setUiVisible(false)
    }
    super.onStop()
  }
}
