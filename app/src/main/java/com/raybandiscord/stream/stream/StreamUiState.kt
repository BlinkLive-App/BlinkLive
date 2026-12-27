package com.raybandiscord.stream.stream

import android.graphics.Bitmap
import com.meta.wearable.dat.camera.types.StreamState
import com.meta.wearable.dat.camera.types.VideoQuality
import com.meta.wearable.dat.core.session.DeviceSessionState

data class StreamUiState(
    val sessionState: DeviceSessionState = DeviceSessionState.IDLE,
    val streamState: StreamState = StreamState.STOPPED,
    val currentFrame: Bitmap? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val measuredFps: Int = 0,
    val selectedQuality: VideoQuality = VideoQuality.MEDIUM,
    val selectedFps: Int = 24,
    val rotationDegrees: Int = 0,
    val isMirrored: Boolean = false,
    val fillScreen: Boolean = false,
    val isCleanDiscordMode: Boolean = false,
    val isPocketBlackoutMode: Boolean = false,
    val isWifiServerEnabled: Boolean = false,
    val wifiPort: Int = 8080,
    val wifiIpAddress: String? = null,
    val wifiClientCount: Int = 0,
    val jpegQuality: Int = 75,
    val showCameraPermissionDialog: Boolean = false,
    val isDatAppUpdateRequired: Boolean = false,
    val isStartingStream: Boolean = false,
    /** Intento de conexión en curso, empezando en 1. */
    val connectionAttempt: Int = 1,
) {
  val hasSession: Boolean
    get() =
        sessionState == DeviceSessionState.STARTING ||
            sessionState == DeviceSessionState.STARTED ||
            sessionState == DeviceSessionState.PAUSED ||
            sessionState == DeviceSessionState.STOPPING

  val isSessionActive: Boolean
    get() = sessionState == DeviceSessionState.STARTED

  val isStreaming: Boolean
    get() = streamState == StreamState.STREAMING

  val isStreamPaused: Boolean
    get() = streamState == StreamState.PAUSED

  val hasStream: Boolean
    get() = streamState != StreamState.STOPPED && streamState != StreamState.CLOSED

  val isBusy: Boolean
    get() =
        sessionState == DeviceSessionState.STARTING ||
            sessionState == DeviceSessionState.STOPPING ||
            isStartingStream ||
            streamState == StreamState.STARTING ||
            streamState == StreamState.STARTED ||
            streamState == StreamState.STOPPING

  val keepScreenOn: Boolean
    get() = isStreaming || hasStream || isWifiServerEnabled

  val browserUrl: String?
    get() = wifiIpAddress?.let { "http://$it:$wifiPort/" }

  val mjpegStreamUrl: String?
    get() = wifiIpAddress?.let { "http://$it:$wifiPort/stream" }
}
