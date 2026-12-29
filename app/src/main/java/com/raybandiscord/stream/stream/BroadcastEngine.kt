package com.raybandiscord.stream.stream

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import com.meta.wearable.dat.camera.Camera
import com.meta.wearable.dat.camera.Stream
import com.meta.wearable.dat.camera.addCamera
import com.meta.wearable.dat.camera.types.StreamConfiguration
import com.meta.wearable.dat.camera.types.StreamError
import com.meta.wearable.dat.camera.types.StreamState
import com.meta.wearable.dat.camera.types.VideoFrame
import com.meta.wearable.dat.camera.types.VideoQuality
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.session.DeviceSession
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.meta.wearable.dat.core.types.DeviceSessionError
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.raybandiscord.stream.R
import com.raybandiscord.stream.chat.TwitchChatTtsManager
import com.raybandiscord.stream.errors.userMessage
import com.raybandiscord.stream.security.SecureStreamPrefs
import com.raybandiscord.stream.twitch.TwitchLivePublisher
import com.raybandiscord.stream.twitch.TwitchPublishStatus
import com.raybandiscord.stream.wearables.WearablesRepository
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Motor central de transmisión a nivel de `Application` que continúa emitiendo con la pantalla
 * apagada y el móvil en el bolsillo, reconectando automáticamente gafas, Twitch RTMP y chat TTS.
 */
class BroadcastEngine
private constructor(
    private val application: Application,
    private val wearablesRepository: WearablesRepository,
) {

  companion object {
    private const val TAG = "BroadcastEngine"
    private const val DEFAULT_WIFI_PORT = 8080
    const val MAX_CONNECTION_ATTEMPTS = 3
    private const val CONNECTION_TIMEOUT_MS = 30_000L
    private const val ERROR_GRACE_MS = 250L

    @Volatile private var instance: BroadcastEngine? = null

    fun getInstance(
        application: Application,
        wearablesRepository: WearablesRepository = WearablesRepository.getInstance(application),
    ): BroadcastEngine =
        instance
            ?: synchronized(this) {
              instance
                  ?: BroadcastEngine(application, wearablesRepository).also { instance = it }
            }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  val prefs = SecureStreamPrefs(application)
  val twitchPublisher = TwitchLivePublisher(application)
  val chatTtsManager = TwitchChatTtsManager(application)
  private val mjpegServer = MjpegHttpServer()

  private val _uiState =
      MutableStateFlow(
          StreamUiState(
              wifiPort = DEFAULT_WIFI_PORT,
              isBatteryOptimizationIgnored =
                  BatteryOptimizationHelper.isIgnoringBatteryOptimizations(application),
              hasSavedStreamKey = prefs.hasTwitchStreamKey(),
              twitchChannel = prefs.twitchChannel,
              rtmpIngestUrl = prefs.rtmpIngestUrl,
              chatTtsEnabled = prefs.chatTtsEnabled,
          ),
      )
  val uiState: StateFlow<StreamUiState> = _uiState.asStateFlow()

  private val frameDispatcher = Dispatchers.Default.limitedParallelism(1)
  private val isProcessingFrame = AtomicBoolean(false)
  @Volatile private var isUiVisible = true

  private var i420Scratch: ByteArray? = null
  private var nv21Scratch: ByteArray? = null
  private var argbScratch: IntArray? = null
  private val jpegOut = ByteArrayOutputStream(64 * 1024)

  private var fpsFrameCount = 0
  private var fpsWindowStartMs = 0L

  private var session: DeviceSession? = null
  private var camera: Camera? = null
  private var stream: Stream? = null
  private var autoStartStreamWhenReady = false
  private var restartStreamAfterStop = false
  private var userWantsGlassesStream = false
  private var lastSessionError: DeviceSessionError? = null
  private var lastStreamError: StreamError? = null
  private var foregroundServiceRunning = false
  private var pendingTwitchStartAfterGlasses = false
  private var previousTwitchStatus = TwitchPublishStatus.IDLE
  private var previousAutoReconnecting = false
  private var lastNotificationSecondsBucket = -1L
  private var lastNotificationKey = ""

  private var connectJob: Job? = null
  private var autoReconnectJob: Job? = null
  private var sessionStateJob: Job? = null
  private var sessionErrorJob: Job? = null
  private var streamStateJob: Job? = null
  private var streamErrorJob: Job? = null
  private var videoFrameJob: Job? = null
  private var activeNetworkHandle: Long? = null

  init {
    chatTtsManager.setTtsEnabled(prefs.chatTtsEnabled)
    StreamingService.onUserStopRequested = {
      scope.launch { stopAllOutputsAndSession() }
    }
    StreamingService.onToggleMicMuteRequested = { toggleMicMuted() }
    registerNetworkCallback()

    scope.launch {
      mjpegServer.isRunning.collect { running ->
        _uiState.update { it.copy(isWifiServerEnabled = running) }
        syncForegroundService()
      }
    }
    scope.launch {
      mjpegServer.clientCount.collect { clients ->
        _uiState.update { it.copy(wifiClientCount = clients) }
      }
    }
    scope.launch {
      mjpegServer.boundPort.collect { port ->
        _uiState.update { it.copy(wifiPort = port) }
      }
    }
    scope.launch {
      twitchPublisher.state.collect { tw ->
        val droppedFromLive =
            previousTwitchStatus == TwitchPublishStatus.LIVE &&
                (tw.status == TwitchPublishStatus.RECONNECTING ||
                    tw.status == TwitchPublishStatus.ERROR)
        previousTwitchStatus = tw.status
        if (droppedFromLive) {
          vibrateDisconnectAlert()
        }
        _uiState.update {
          it.copy(
              twitchStatus = tw.status,
              twitchReconnectAttempt = tw.reconnectAttempt,
              twitchLiveSeconds = tw.liveSeconds,
              twitchErrorMessage = tw.errorMessage,
              isMicMuted = tw.isMicMuted,
              usingBluetoothMic = tw.usingBluetoothMic,
          )
        }
        syncForegroundService()
      }
    }
    scope.launch {
      chatTtsManager.state.collect { ch ->
        _uiState.update {
          it.copy(
              chatStatus = ch.status,
              chatTtsEnabled = ch.ttsEnabled,
              chatTtsReady = ch.ttsReady,
              chatMessages = ch.messages,
              chatErrorMessage = ch.errorMessage,
          )
        }
        syncForegroundService()
      }
    }
    scope.launch {
      wearablesRepository.uiState
          .map { it.isRegistered }
          .distinctUntilChanged()
          .collect { registered ->
            if (!registered) {
              stopSession()
            }
          }
    }
    scope.launch {
      wearablesRepository.uiState.first { it.isSdkReady }
      wearablesRepository.deviceSelector.activeDeviceFlow().distinctUntilChanged().collect {
        _uiState.update { it.copy(isDatAppUpdateRequired = false) }
      }
    }
  }

  fun setUiVisible(visible: Boolean) {
    isUiVisible = visible
    if (visible) {
      refreshBatteryOptimizationStatus()
    }
  }

  fun refreshBatteryOptimizationStatus() {
    val ignored = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(application)
    _uiState.update { it.copy(isBatteryOptimizationIgnored = ignored) }
  }

  fun requestBatteryOptimizationExemption() {
    BatteryOptimizationHelper.launchExemptionRequest(application)
  }

  private fun registerNetworkCallback() {
    val cm =
        application.getSystemService(ConnectivityManager::class.java) ?: return
    val req =
        NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
    runCatching {
      cm.registerNetworkCallback(
          req,
          object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
              val handle = network.networkHandle
              val previous = activeNetworkHandle
              activeNetworkHandle = handle
              scope.launch {
                refreshWifiIp()
                if (previous != null && previous != handle) {
                  Log.i(TAG, "Cambio de red detectado (Wi-Fi ↔ datos): reconectando Twitch y Chat")
                  twitchPublisher.notifyNetworkChanged()
                  chatTtsManager.notifyNetworkChanged()
                }
              }
            }
          },
      )
    }
  }

  // MARK: - Inicio y supervisión de sesión con gafas

  fun startBroadcast() {
    userWantsGlassesStream = true
    cancelAutoReconnect()
    when {
      _uiState.value.isSessionActive && stream == null -> requestCameraAndStartStream()
      !_uiState.value.hasSession -> {
        autoStartStreamWhenReady = true
        startSessionInternal()
      }
    }
  }

  fun startSessionOnly() {
    if (_uiState.value.hasSession) return
    autoStartStreamWhenReady = false
    startSessionInternal()
  }

  private fun startSessionInternal() {
    if (connectJob?.isActive == true) return
    lastSessionError = null
    _uiState.update {
      it.copy(
          isDatAppUpdateRequired = false,
          sessionState = DeviceSessionState.STARTING,
          connectionAttempt = 1,
      )
    }
    connectJob =
        scope.launch {
          val result =
              connectWithRetry(maxAttempts = MAX_CONNECTION_ATTEMPTS) { attempt ->
                _uiState.update { it.copy(connectionAttempt = attempt) }
                openSession()
              }
          if (result is ConnectionResult.Failed) {
            autoStartStreamWhenReady = false
            cleanupSession()
            reportSessionError(result.error)
          }
        }
  }

  private suspend fun openSession(): ConnectionResult {
    var failure: DeviceSessionError? = null
    val created =
        Wearables.createSession(wearablesRepository.deviceSelector)
            .onFailure { error, _ -> failure = error }
            .getOrNull() ?: return ConnectionResult.Failed(failure)
    session = created

    var connected = false
    try {
      connected =
          coroutineScope {
            val errors =
                launch(start = CoroutineStart.UNDISPATCHED) {
                  created.errors.collect { error ->
                    Log.w(TAG, "Fallo al conectar: ${error.description}")
                    failure = error
                    lastSessionError = error
                  }
                }
            created.start()
            val outcome =
                withTimeoutOrNull(CONNECTION_TIMEOUT_MS) {
                  created.state.first {
                    it == DeviceSessionState.STARTED || it == DeviceSessionState.STOPPED
                  }
                }
            if (outcome == DeviceSessionState.STOPPED && failure == null) delay(ERROR_GRACE_MS)
            errors.cancel()
            outcome == DeviceSessionState.STARTED
          }
    } finally {
      if (!connected) {
        created.stop()
        if (session === created) session = null
      }
    }
    if (!connected) return ConnectionResult.Failed(failure)
    observeSession(created)
    return ConnectionResult.Connected
  }

  private fun reportSessionError(error: DeviceSessionError?) {
    lastSessionError = error
    Log.e(TAG, "Error de sesión: ${error?.description ?: "sin respuesta de las gafas"}")
    if (error == DeviceSessionError.DAT_APP_ON_THE_GLASSES_UPDATE_REQUIRED) {
      _uiState.update { it.copy(isDatAppUpdateRequired = true) }
    }
    wearablesRepository.setError(
        error?.userMessage(application)
            ?: application.getString(R.string.error_glasses_no_response),
    )
  }

  private fun observeSession(activeSession: DeviceSession) {
    sessionStateJob?.cancel()
    sessionStateJob =
        scope.launch {
          activeSession.state.collect { state ->
            _uiState.update { it.copy(sessionState = state) }
            if (state == DeviceSessionState.STARTED && autoStartStreamWhenReady && stream == null) {
              autoStartStreamWhenReady = false
              requestCameraAndStartStream()
            } else if (state == DeviceSessionState.STOPPED) {
              if (session === activeSession) {
                autoStartStreamWhenReady = false
                val unexpectedDrop =
                    userWantsGlassesStream &&
                        AutoReconnectPolicy.shouldReconnectAfterSessionError(lastSessionError)
                clearStreamResources()
                cleanupSession()
                if (unexpectedDrop) {
                  scheduleAutoReconnect()
                }
              }
            }
          }
        }
    sessionErrorJob?.cancel()
    sessionErrorJob =
        scope.launch {
          activeSession.errors.collect(::reportSessionError)
        }
  }

  private fun scheduleAutoReconnect() {
    if (autoReconnectJob?.isActive == true || !userWantsGlassesStream) return
    syncForegroundService()
    autoReconnectJob =
        scope.launch {
          var attempt = 1
          while (isActive && userWantsGlassesStream) {
            _uiState.update {
              it.copy(
                  isAutoReconnecting = true,
                  autoReconnectAttempt = attempt,
              )
            }
            syncForegroundService()
            delay(AutoReconnectPolicy.backoffDelayMs(attempt))
            if (!userWantsGlassesStream) break

            val hasActive = _uiState.value.isSessionActive
            val connected =
                if (hasActive) {
                  ConnectionResult.Connected
                } else {
                  openSession()
                }
            if (connected is ConnectionResult.Connected) {
              _uiState.update {
                it.copy(
                    isAutoReconnecting = false,
                    autoReconnectAttempt = 0,
                )
              }
              requestCameraAndStartStream()
              return@launch
            } else if (connected is ConnectionResult.Failed) {
              if (!AutoReconnectPolicy.shouldReconnectAfterSessionError(connected.error)) {
                userWantsGlassesStream = false
                _uiState.update {
                  it.copy(
                      isAutoReconnecting = false,
                      autoReconnectAttempt = 0,
                  )
                }
                reportSessionError(connected.error)
                syncForegroundService()
                return@launch
              }
            }
            attempt++
          }
          _uiState.update {
            it.copy(
                isAutoReconnecting = false,
                autoReconnectAttempt = 0,
            )
          }
          syncForegroundService()
        }
  }

  private fun cancelAutoReconnect() {
    autoReconnectJob?.cancel()
    autoReconnectJob = null
    _uiState.update {
      it.copy(
          isAutoReconnecting = false,
          autoReconnectAttempt = 0,
      )
    }
  }

  fun stopSession() {
    userWantsGlassesStream = false
    pendingTwitchStartAfterGlasses = false
    cancelAutoReconnect()
    autoStartStreamWhenReady = false
    restartStreamAfterStop = false
    if (connectJob?.isActive == true) {
      connectJob?.cancel()
      cleanupSession()
      syncForegroundService()
      return
    }
    val current = session
    if (current == null) {
      syncForegroundService()
      return
    }
    _uiState.update {
      it.copy(
          sessionState = DeviceSessionState.STOPPING,
          isCleanDiscordMode = false,
          isPocketBlackoutMode = false,
      )
    }
    current.stop()
  }

  fun stopAllOutputsAndSession() {
    stopTwitchLive()
    disconnectTwitchChat()
    if (mjpegServer.isRunning.value) {
      mjpegServer.stop()
    }
    stopStream()
    stopSession()
  }

  private fun cleanupSession() {
    sessionStateJob?.cancel()
    sessionStateJob = null
    sessionErrorJob?.cancel()
    sessionErrorJob = null
    session = null
    _uiState.update {
      it.copy(
          sessionState = DeviceSessionState.IDLE,
          isCleanDiscordMode = false,
          isPocketBlackoutMode = false,
      )
    }
  }

  // MARK: - Cámara y streaming

  fun requestCameraAndStartStream() {
    userWantsGlassesStream = true
    if (!_uiState.value.isSessionActive) {
      autoStartStreamWhenReady = true
      if (!_uiState.value.hasSession) startSessionInternal()
      return
    }
    if (stream != null || _uiState.value.isStartingStream) return

    _uiState.update { it.copy(isStartingStream = true) }
    scope.launch {
      try {
        Wearables.checkPermissionStatus(Permission.CAMERA)
            .onSuccess { status ->
              if (status == PermissionStatus.Granted) {
                attachAndStartStream()
              } else {
                _uiState.update { it.copy(showCameraPermissionDialog = true) }
              }
            }
            .onFailure { error, _ ->
              Log.e(TAG, "Error comprobando permiso de cámara: ${error.description}")
              wearablesRepository.setError(error.userMessage(application))
            }
      } finally {
        _uiState.update { it.copy(isStartingStream = false) }
      }
    }
  }

  fun confirmCameraPermissionRedirect(
      requestPermission: suspend (Permission) -> PermissionStatus,
  ) {
    _uiState.update { it.copy(showCameraPermissionDialog = false) }
    if (!_uiState.value.isSessionActive || stream != null) return
    scope.launch {
      val status = requestPermission(Permission.CAMERA)
      if (status == PermissionStatus.Granted) {
        attachAndStartStream()
      } else {
        userWantsGlassesStream = false
        wearablesRepository.setError(
            application.getString(R.string.error_camera_permission_denied),
        )
      }
    }
  }

  fun cancelCameraPermissionRedirect() {
    userWantsGlassesStream = false
    _uiState.update { it.copy(showCameraPermissionDialog = false) }
  }

  private fun attachAndStartStream() {
    val activeSession = session ?: return
    if (stream != null) return
    lastStreamError = null

    val config =
        StreamConfiguration(
            videoQuality = _uiState.value.selectedQuality,
            frameRate = _uiState.value.selectedFps,
            compressVideo = false,
        )

    activeSession
        .addCamera(config)
        .onSuccess { addedCamera ->
          camera = addedCamera
          val addedStream = addedCamera.stream
          stream = addedStream
          observeStream(addedStream)
          _uiState.update { it.copy(streamState = StreamState.STARTING) }
          syncForegroundService()
          addedStream.start().onFailure { error, _ ->
            Log.e(TAG, "No se pudo iniciar el stream: ${error.description}")
            wearablesRepository.setError(error.userMessage(application))
            clearStreamResources()
          }
        }
        .onFailure { error, _ ->
          Log.e(TAG, "No se pudo añadir la cámara: ${error.description}")
          wearablesRepository.setError(error.userMessage(application))
          syncForegroundService()
        }
  }

  fun stopStream() {
    userWantsGlassesStream = false
    pendingTwitchStartAfterGlasses = false
    cancelAutoReconnect()
    restartStreamAfterStop = false
    if (_uiState.value.isTwitchLiveOrConnecting) {
      stopTwitchLive()
    }
    val current = camera
    if (current == null) {
      syncForegroundService()
      return
    }
    _uiState.update {
      it.copy(
          streamState = StreamState.STOPPING,
          isCleanDiscordMode = false,
          isPocketBlackoutMode = false,
      )
    }
    current.stop()
  }

  private fun observeStream(activeStream: Stream) {
    videoFrameJob?.cancel()
    videoFrameJob =
        scope.launch(frameDispatcher) {
          activeStream.videoStream.collect { frame -> handleVideoFrame(frame) }
        }

    streamStateJob?.cancel()
    streamStateJob =
        scope.launch {
          var hasBeenActive = false
          activeStream.state.collect { state ->
            _uiState.update { it.copy(streamState = state) }
            if (state == StreamState.STREAMING && pendingTwitchStartAfterGlasses) {
              pendingTwitchStartAfterGlasses = false
              launchTwitchPublisherInternal()
            }
            val isTerminal = state == StreamState.STOPPED || state == StreamState.CLOSED
            if (!isTerminal) {
              hasBeenActive = true
            } else if (hasBeenActive) {
              hasBeenActive = false
              val shouldRestart = restartStreamAfterStop
              restartStreamAfterStop = false
              val unexpectedStreamDrop =
                  !shouldRestart &&
                      userWantsGlassesStream &&
                      AutoReconnectPolicy.shouldReconnectAfterStreamError(lastStreamError)
              clearStreamResources()
              if (shouldRestart && _uiState.value.isSessionActive) {
                attachAndStartStream()
              } else if (unexpectedStreamDrop) {
                scheduleAutoReconnect()
              }
            }
          }
        }

    streamErrorJob?.cancel()
    streamErrorJob =
        scope.launch {
          activeStream.errorStream.collect { error ->
            lastStreamError = error
            Log.e(TAG, "Error de stream: ${error.description}")
            wearablesRepository.setError(error.userMessage(application))
          }
        }
  }

  private fun handleVideoFrame(frame: VideoFrame) {
    if (frame.isCompressed || frame.isCodecConfig) return
    val width = frame.width
    val height = frame.height
    if (width <= 0 || height <= 0) return

    if (!isProcessingFrame.compareAndSet(false, true)) return

    try {
      val expectedSize = width * height + (width / 2) * (height / 2) * 2
      if (frame.buffer.remaining() < expectedSize) return

      val i420 = VideoFrameConverter.extractI420Bytes(frame.buffer, expectedSize, i420Scratch)
      i420Scratch = i420

      val now = SystemClock.elapsedRealtime()
      if (fpsWindowStartMs == 0L) fpsWindowStartMs = now
      fpsFrameCount++
      var updatedFps: Int? = null
      val elapsed = now - fpsWindowStartMs
      if (elapsed >= 1000L) {
        updatedFps = ((fpsFrameCount * 1000L) / elapsed).toInt()
        fpsFrameCount = 0
        fpsWindowStartMs = now
      }

      val curState = _uiState.value

      // 1) Enviar I420 directo al codificador hardware H.264 de Twitch (funciona con pantalla apagada)
      if (curState.isTwitchLiveOrConnecting) {
        twitchPublisher.submitI420Frame(
            i420 = i420,
            width = width,
            height = height,
            rotationDegrees = curState.rotationDegrees,
            mirrored = curState.isMirrored,
        )
      }

      // 2) Vista previa Bitmap SOLO cuando la pantalla está encendida/visible y fuera de Pantalla Negra
      val bitmap =
          if (isUiVisible && !curState.isPocketBlackoutMode) {
            val pixelCount = width * height
            val argb =
                argbScratch?.takeIf { it.size == pixelCount }
                    ?: IntArray(pixelCount).also { argbScratch = it }
            VideoFrameConverter.i420ToBitmap(i420, width, height, argb)
          } else {
            null
          }

      // 3) Servidor MJPEG Wi-Fi para OBS / PC
      if (mjpegServer.needsJpegFrames()) {
        val nv21 =
            nv21Scratch?.takeIf { it.size == expectedSize }
                ?: ByteArray(expectedSize).also { nv21Scratch = it }
        VideoFrameConverter.i420ToNv21(i420, width, height, nv21)
        val jpeg =
            VideoFrameConverter.nv21ToJpeg(
                nv21 = nv21,
                width = width,
                height = height,
                quality = curState.jpegQuality,
                outputStream = jpegOut,
            )
        mjpegServer.publishFrame(jpeg)
      }

      _uiState.update { state ->
        state.copy(
            currentFrame = bitmap ?: state.currentFrame,
            videoWidth = width,
            videoHeight = height,
            measuredFps = updatedFps ?: state.measuredFps,
        )
      }
    } catch (e: Exception) {
      Log.w(TAG, "Error procesando frame de vídeo: ${e.message}")
    } finally {
      isProcessingFrame.set(false)
    }
  }

  private fun clearStreamResources() {
    videoFrameJob?.cancel()
    videoFrameJob = null
    streamStateJob?.cancel()
    streamStateJob = null
    streamErrorJob?.cancel()
    streamErrorJob = null
    stopCamera(camera)
    camera = null
    stream = null
    fpsFrameCount = 0
    fpsWindowStartMs = 0L
    _uiState.update {
      it.copy(
          streamState = StreamState.STOPPED,
          currentFrame = null,
          measuredFps = 0,
      )
    }
    syncForegroundService()
  }

  private fun stopCamera(capability: Closeable?) {
    capability?.close()
  }

  // MARK: - Emisión directa a Twitch + Chat al oído (TTS)

  fun saveTwitchConfig(channel: String, streamKeyInput: String?, rtmpUrl: String) {
    prefs.twitchChannel = channel
    prefs.rtmpIngestUrl = rtmpUrl
    if (streamKeyInput != null) {
      prefs.setTwitchStreamKey(streamKeyInput)
    }
    _uiState.update {
      it.copy(
          twitchChannel = prefs.twitchChannel,
          rtmpIngestUrl = prefs.rtmpIngestUrl,
          hasSavedStreamKey = prefs.hasTwitchStreamKey(),
      )
    }
  }

  fun clearSavedStreamKey() {
    prefs.setTwitchStreamKey("")
    _uiState.update { it.copy(hasSavedStreamKey = false) }
  }

  fun startTwitchLive(hasAudioPermission: Boolean) {
    val streamKey = prefs.getTwitchStreamKey()
    if (streamKey.isBlank()) {
      wearablesRepository.setError(application.getString(R.string.twitch_error_missing_key))
      return
    }
    // Si el usuario configuró su canal y tiene activado el chat al oído, conectamos el chat a la vez
    val channel = prefs.twitchChannel
    if (channel.isNotBlank() && prefs.chatTtsEnabled && !_uiState.value.isChatConnected) {
      chatTtsManager.connect(channel)
    }

    if (_uiState.value.isStreaming || _uiState.value.hasStream) {
      launchTwitchPublisherInternal(hasAudioPermission)
    } else {
      pendingTwitchStartAfterGlasses = true
      startBroadcast()
    }
  }

  private fun launchTwitchPublisherInternal(
      hasAudioPermission: Boolean =
          application.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
              android.content.pm.PackageManager.PERMISSION_GRANTED,
  ) {
    val key = prefs.getTwitchStreamKey()
    if (key.isBlank()) return
    twitchPublisher.start(
        ingestUrl = prefs.rtmpIngestUrl,
        streamKey = key,
        fps = _uiState.value.selectedFps,
        hasAudioPermission = hasAudioPermission,
    )
    syncForegroundService()
  }

  fun stopTwitchLive() {
    pendingTwitchStartAfterGlasses = false
    twitchPublisher.stop()
    syncForegroundService()
  }

  fun toggleMicMuted() {
    twitchPublisher.toggleMicMuted()
  }

  fun connectTwitchChat(channelInput: String) {
    if (channelInput.isNotBlank()) {
      prefs.twitchChannel = channelInput
      _uiState.update { it.copy(twitchChannel = prefs.twitchChannel) }
    }
    chatTtsManager.connect(prefs.twitchChannel)
  }

  fun disconnectTwitchChat() {
    chatTtsManager.disconnect()
  }

  fun setChatTtsEnabled(enabled: Boolean) {
    prefs.chatTtsEnabled = enabled
    chatTtsManager.setTtsEnabled(enabled)
  }

  fun testChatVoice(testPhrase: String) {
    chatTtsManager.speakTestPhrase(testPhrase)
  }

  fun updateTtsLocale(locale: Locale) {
    chatTtsManager.updateTtsLocale(locale)
  }

  // MARK: - Calidad, orientación y servidor Wi-Fi MJPEG

  fun selectQuality(quality: VideoQuality) {
    if (_uiState.value.selectedQuality == quality) return
    _uiState.update { it.copy(selectedQuality = quality) }
    restartStreamIfActive()
  }

  fun selectFps(fps: Int) {
    if (_uiState.value.selectedFps == fps) return
    _uiState.update { it.copy(selectedFps = fps) }
    restartStreamIfActive()
  }

  private fun restartStreamIfActive() {
    if (camera != null && _uiState.value.isSessionActive) {
      restartStreamAfterStop = true
      camera?.stop()
    }
  }

  fun rotateVideo() {
    _uiState.update { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
  }

  fun toggleMirror() {
    _uiState.update { it.copy(isMirrored = !it.isMirrored) }
  }

  fun toggleFillScreen() {
    _uiState.update { it.copy(fillScreen = !it.fillScreen) }
  }

  fun setCleanDiscordMode(enabled: Boolean) {
    _uiState.update {
      it.copy(
          isCleanDiscordMode = enabled,
          isPocketBlackoutMode = if (enabled) false else it.isPocketBlackoutMode,
      )
    }
  }

  fun setPocketBlackoutMode(enabled: Boolean) {
    _uiState.update {
      it.copy(
          isPocketBlackoutMode = enabled,
          isCleanDiscordMode = if (enabled) false else it.isCleanDiscordMode,
      )
    }
  }

  fun toggleWifiServer() {
    if (mjpegServer.isRunning.value) {
      mjpegServer.stop()
      _uiState.update { it.copy(isPocketBlackoutMode = false) }
    } else {
      startWifiServer()
    }
  }

  fun startWifiServer() {
    try {
      refreshWifiIp()
      val port = mjpegServer.start(DEFAULT_WIFI_PORT)
      _uiState.update { it.copy(wifiPort = port, isWifiServerEnabled = true) }
      syncForegroundService()
    } catch (e: Exception) {
      Log.e(TAG, "No se pudo iniciar el servidor Wi-Fi MJPEG", e)
      wearablesRepository.setError("No se pudo abrir el puerto Wi-Fi: ${e.message}")
    }
  }

  fun refreshWifiIp() {
    val ip = NetworkUtils.getLocalIpv4Address()
    _uiState.update { it.copy(wifiIpAddress = ip) }
  }

  fun setJpegQuality(quality: Int) {
    _uiState.update { it.copy(jpegQuality = quality.coerceIn(50, 90)) }
  }

  private fun vibrateDisconnectAlert() {
    runCatching {
      val vm = application.getSystemService(VibratorManager::class.java) ?: return
      val vibrator = vm.defaultVibrator
      if (!vibrator.hasVibrator()) return
      vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 120L, 90L, 180L), -1))
    }
  }

  private fun formatElapsedDuration(totalSeconds: Long): String {
    val secs = totalSeconds.coerceAtLeast(0L)
    val h = secs / 3600L
    val m = (secs % 3600L) / 60L
    val s = secs % 60L
    return if (h > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
      String.format(Locale.US, "%02d:%02d", m, s)
    }
  }

  private fun syncForegroundService() {
    val st = _uiState.value
    if (st.isAutoReconnecting && !previousAutoReconnecting) {
      vibrateDisconnectAlert()
    }
    previousAutoReconnecting = st.isAutoReconnecting

    val shouldRun =
        stream != null ||
            userWantsGlassesStream ||
            st.isAutoReconnecting ||
            mjpegServer.isRunning.value ||
            st.isTwitchLiveOrConnecting ||
            st.isChatConnected

    if (shouldRun) {
      foregroundServiceRunning = true
      val isTwitchLive = st.twitchStatus == TwitchPublishStatus.LIVE
      val statusText =
          when {
            isTwitchLive ->
                "${application.getString(R.string.notification_body_twitch_live)} · ${formatElapsedDuration(st.twitchLiveSeconds)}"
            st.twitchStatus == TwitchPublishStatus.RECONNECTING || st.isAutoReconnecting ->
                application.getString(R.string.notification_body_reconnecting)
            else -> application.getString(R.string.notification_body)
          }
      val secondsBucket = if (isTwitchLive) st.twitchLiveSeconds / 5L else -1L
      val key = "${st.twitchStatus}|${st.isAutoReconnecting}|${st.isMicMuted}|${st.isTwitchLiveOrConnecting}"
      if (key == lastNotificationKey && isTwitchLive && secondsBucket == lastNotificationSecondsBucket) {
        return
      }
      lastNotificationKey = key
      lastNotificationSecondsBucket = secondsBucket
      StreamingService.startOrUpdate(
          context = application,
          needsMicrophone = st.isTwitchLiveOrConnecting,
          statusText = statusText,
          showMicAction = st.isTwitchLiveOrConnecting,
          isMicMuted = st.isMicMuted,
      )
    } else if (foregroundServiceRunning) {
      foregroundServiceRunning = false
      lastNotificationKey = ""
      lastNotificationSecondsBucket = -1L
      StreamingService.stop(application)
    }
  }
}
