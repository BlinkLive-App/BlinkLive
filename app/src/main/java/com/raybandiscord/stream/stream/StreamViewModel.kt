package com.raybandiscord.stream.stream

import android.app.Application
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.meta.wearable.dat.camera.Camera
import com.meta.wearable.dat.camera.Stream
import com.meta.wearable.dat.camera.addCamera
import com.meta.wearable.dat.camera.types.StreamConfiguration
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
import com.raybandiscord.stream.wearables.WearablesViewModel
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class StreamViewModel(
    application: Application,
    private val wearablesViewModel: WearablesViewModel,
) : AndroidViewModel(application) {

  companion object {
    private const val TAG = "RayBanStreamVM"
    private const val DEFAULT_WIFI_PORT = 8080
  }

  private val _uiState = MutableStateFlow(StreamUiState(wifiPort = DEFAULT_WIFI_PORT))
  val uiState: StateFlow<StreamUiState> = _uiState.asStateFlow()

  private val mjpegServer = MjpegHttpServer()
  private val frameDispatcher = Dispatchers.Default.limitedParallelism(1)
  private val isProcessingFrame = AtomicBoolean(false)

  // Buffers reutilizables solo desde frameDispatcher (single-threaded)
  private var i420Scratch: ByteArray? = null
  private var nv21Scratch: ByteArray? = null
  private var argbScratch: IntArray? = null
  private val jpegOut = ByteArrayOutputStream(64 * 1024)

  // Medición de FPS reales una vez por segundo
  private var fpsFrameCount = 0
  private var fpsWindowStartMs = 0L

  private var session: DeviceSession? = null
  private var camera: Camera? = null
  private var stream: Stream? = null
  private var autoStartStreamWhenReady = false
  private var restartStreamAfterStop = false
  private var foregroundServiceRunning = false

  private var sessionStateJob: Job? = null
  private var sessionErrorJob: Job? = null
  private var streamStateJob: Job? = null
  private var streamErrorJob: Job? = null
  private var videoFrameJob: Job? = null

  init {
    viewModelScope.launch {
      mjpegServer.isRunning.collect { running ->
        _uiState.update { it.copy(isWifiServerEnabled = running) }
        syncForegroundService()
      }
    }
    viewModelScope.launch {
      mjpegServer.clientCount.collect { clients ->
        _uiState.update { it.copy(wifiClientCount = clients) }
      }
    }
    viewModelScope.launch {
      mjpegServer.boundPort.collect { port ->
        _uiState.update { it.copy(wifiPort = port) }
      }
    }
    viewModelScope.launch {
      wearablesViewModel.uiState
          .map { it.isRegistered }
          .distinctUntilChanged()
          .collect { registered ->
            if (!registered) {
              stopSession()
            }
          }
    }
    viewModelScope.launch {
      // En el primer arranque el SDK no se inicializa hasta que se conceden los permisos.
      wearablesViewModel.uiState.first { it.isSdkReady }
      wearablesViewModel.deviceSelector.activeDeviceFlow().distinctUntilChanged().collect {
        _uiState.update { it.copy(isDatAppUpdateRequired = false) }
      }
    }
  }

  // MARK: - Inicio en un toque (conectar sesión y arrancar stream automáticamente)

  fun startBroadcast() {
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
    _uiState.update { it.copy(isDatAppUpdateRequired = false) }
    Wearables.createSession(wearablesViewModel.deviceSelector)
        .onSuccess { created ->
          session = created
          observeSession(created)
          _uiState.update { it.copy(sessionState = DeviceSessionState.STARTING) }
          created.start()
        }
        .onFailure { error, _ ->
          autoStartStreamWhenReady = false
          Log.e(TAG, "No se pudo crear sesión: ${error.description}")
          _uiState.update {
            it.copy(
                isDatAppUpdateRequired =
                    it.isDatAppUpdateRequired ||
                        error == DeviceSessionError.DAT_APP_ON_THE_GLASSES_UPDATE_REQUIRED,
            )
          }
          wearablesViewModel.setError(error.getLocalizedDescription(getApplication()))
          cleanupSession()
        }
  }

  private fun observeSession(activeSession: DeviceSession) {
    sessionStateJob?.cancel()
    sessionStateJob = viewModelScope.launch {
      activeSession.state.collect { state ->
        _uiState.update { it.copy(sessionState = state) }
        if (state == DeviceSessionState.STARTED && autoStartStreamWhenReady && stream == null) {
          autoStartStreamWhenReady = false
          requestCameraAndStartStream()
        } else if (state == DeviceSessionState.STOPPED) {
          if (session === activeSession) {
            autoStartStreamWhenReady = false
            clearStreamResources()
            cleanupSession()
          }
        }
      }
    }
    sessionErrorJob?.cancel()
    sessionErrorJob = viewModelScope.launch {
      activeSession.errors.collect { error ->
        Log.e(TAG, "Error de sesión: ${error.description}")
        _uiState.update {
          it.copy(
              isDatAppUpdateRequired =
                  it.isDatAppUpdateRequired ||
                      error == DeviceSessionError.DAT_APP_ON_THE_GLASSES_UPDATE_REQUIRED,
          )
        }
        wearablesViewModel.setError(error.getLocalizedDescription(getApplication()))
      }
    }
  }

  fun stopSession() {
    autoStartStreamWhenReady = false
    restartStreamAfterStop = false
    val current = session ?: return
    _uiState.update {
      it.copy(
          sessionState = DeviceSessionState.STOPPING,
          isCleanDiscordMode = false,
          isPocketBlackoutMode = false,
      )
    }
    current.stop()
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
    if (!_uiState.value.isSessionActive) {
      autoStartStreamWhenReady = true
      if (!_uiState.value.hasSession) startSessionInternal()
      return
    }
    if (stream != null || _uiState.value.isStartingStream) return

    _uiState.update { it.copy(isStartingStream = true) }
    viewModelScope.launch {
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
              wearablesViewModel.setError(error.getLocalizedDescription(getApplication()))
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
    viewModelScope.launch {
      val status = requestPermission(Permission.CAMERA)
      if (status == PermissionStatus.Granted) {
        attachAndStartStream()
      } else {
        wearablesViewModel.setError(
            getApplication<Application>().getString(R.string.error_camera_permission_denied),
        )
      }
    }
  }

  fun cancelCameraPermissionRedirect() {
    _uiState.update { it.copy(showCameraPermissionDialog = false) }
  }

  private fun attachAndStartStream() {
    val activeSession = session ?: return
    if (stream != null) return

    val config =
        StreamConfiguration(
            videoQuality = _uiState.value.selectedQuality,
            frameRate = _uiState.value.selectedFps,
            // compressVideo = false entrega frames YUV I420 decodificados listos para Bitmap y MJPEG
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
            wearablesViewModel.setError(error.getLocalizedDescription(getApplication()))
            clearStreamResources()
          }
        }
        .onFailure { error, _ ->
          Log.e(TAG, "No se pudo añadir la cámara: ${error.description}")
          wearablesViewModel.setError(error.getLocalizedDescription(getApplication()))
          syncForegroundService()
        }
  }

  fun stopStream() {
    restartStreamAfterStop = false
    val current = camera ?: return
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
    videoFrameJob = viewModelScope.launch(frameDispatcher) {
      activeStream.videoStream.collect { frame ->
        handleVideoFrame(frame)
      }
    }

    streamStateJob?.cancel()
    streamStateJob = viewModelScope.launch {
      var hasBeenActive = false
      activeStream.state.collect { state ->
        _uiState.update { it.copy(streamState = state) }
        val isTerminal = state == StreamState.STOPPED || state == StreamState.CLOSED
        if (!isTerminal) {
          hasBeenActive = true
        } else if (hasBeenActive) {
          hasBeenActive = false
          val shouldRestart = restartStreamAfterStop
          restartStreamAfterStop = false
          clearStreamResources()
          if (shouldRestart && _uiState.value.isSessionActive) {
            attachAndStartStream()
          }
        }
      }
    }

    streamErrorJob?.cancel()
    streamErrorJob = viewModelScope.launch {
      activeStream.errorStream.collect { error ->
        Log.e(TAG, "Error de stream: ${error.description}")
        wearablesViewModel.setError(error.getLocalizedDescription(getApplication()))
      }
    }
  }

  private fun handleVideoFrame(frame: VideoFrame) {
    if (frame.isCompressed || frame.isCodecConfig) return
    val width = frame.width
    val height = frame.height
    if (width <= 0 || height <= 0) return

    // Si todavía estamos procesando el frame anterior, descartamos este para minimizar latencia
    if (!isProcessingFrame.compareAndSet(false, true)) return

    try {
      val expectedSize = width * height + (width / 2) * (height / 2) * 2
      if (frame.buffer.remaining() < expectedSize) return

      val i420 = VideoFrameConverter.extractI420Bytes(frame.buffer, expectedSize, i420Scratch)
      i420Scratch = i420

      // Actualizar FPS medidos una vez por segundo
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

      // 1) Vista previa en pantalla (se salta en modo Pantalla Negra para ahorrar batería/CPU)
      val bitmap =
          if (!_uiState.value.isPocketBlackoutMode) {
            val pixelCount = width * height
            val argb =
                argbScratch?.takeIf { it.size == pixelCount } ?: IntArray(pixelCount).also { argbScratch = it }
            VideoFrameConverter.i420ToBitmap(i420, width, height, argb)
          } else {
            null
          }

      // 2) Comprimir y enviar JPEG al servidor MJPEG Wi-Fi solo si hay alguien conectado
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
                quality = _uiState.value.jpegQuality,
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

  // MARK: - Ajustes de calidad, orientación y modos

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

  // MARK: - Servidor Wi-Fi MJPEG (OBS / Discord PC)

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
      wearablesViewModel.setError("No se pudo abrir el puerto Wi-Fi: ${e.message}")
    }
  }

  fun refreshWifiIp() {
    val ip = NetworkUtils.getLocalIpv4Address()
    _uiState.update { it.copy(wifiIpAddress = ip) }
  }

  fun setJpegQuality(quality: Int) {
    _uiState.update { it.copy(jpegQuality = quality.coerceIn(50, 90)) }
  }

  private fun syncForegroundService() {
    val shouldRun = stream != null || mjpegServer.isRunning.value
    if (shouldRun && !foregroundServiceRunning) {
      foregroundServiceRunning = true
      StreamingService.start(getApplication())
    } else if (!shouldRun && foregroundServiceRunning) {
      foregroundServiceRunning = false
      StreamingService.stop(getApplication())
    }
  }

  override fun onCleared() {
    mjpegServer.stop()
    clearStreamResources()
    session?.stop()
    cleanupSession()
    if (foregroundServiceRunning) {
      foregroundServiceRunning = false
      StreamingService.stop(getApplication())
    }
  }

  class Factory(
      private val application: Application,
      private val wearablesViewModel: WearablesViewModel,
  ) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(StreamViewModel::class.java)) {
        @Suppress("UNCHECKED_CAST")
        return StreamViewModel(application, wearablesViewModel) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class")
    }
  }
}
