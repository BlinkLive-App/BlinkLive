package com.raybandiscord.stream.stream

import android.graphics.Bitmap
import com.meta.wearable.dat.camera.types.StreamState
import com.meta.wearable.dat.camera.types.VideoQuality
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.raybandiscord.stream.chat.ChatConnectionStatus
import com.raybandiscord.stream.chat.TwitchChatUiMessage
import com.raybandiscord.stream.twitch.TwitchPublishStatus
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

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
    /** Intento de conexión inicial en curso, empezando en 1. */
    val connectionAttempt: Int = 1,
    /** Reconexión automática en curso tras un corte con el móvil en el bolsillo. */
    val isAutoReconnecting: Boolean = false,
    val autoReconnectAttempt: Int = 0,
    /** Exención de batería para emitir con pantalla apagada sin cierres del sistema. */
    val isBatteryOptimizationIgnored: Boolean = true,
    /** Estado de emisión directa a Twitch / RTMP sin ordenador. */
    val twitchStatus: TwitchPublishStatus = TwitchPublishStatus.IDLE,
    val twitchReconnectAttempt: Int = 0,
    val twitchLiveSeconds: Long = 0L,
    val twitchErrorMessage: String? = null,
    val isMicMuted: Boolean = false,
    val usingBluetoothMic: Boolean = false,
    val hasSavedStreamKey: Boolean = false,
    val twitchChannel: String = "",
    val rtmpIngestUrl: String = "rtmps://live.twitch.tv:443/app",
    /** Estado del chat de Twitch al oído (TTS en las gafas). */
    val chatStatus: ChatConnectionStatus = ChatConnectionStatus.DISCONNECTED,
    val chatTtsEnabled: Boolean = true,
    val chatTtsReady: Boolean = false,
    val chatMessages: ImmutableList<TwitchChatUiMessage> = persistentListOf(),
    val chatErrorMessage: String? = null,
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

  val isTwitchLiveOrConnecting: Boolean
    get() =
        twitchStatus == TwitchPublishStatus.CONNECTING ||
            twitchStatus == TwitchPublishStatus.LIVE ||
            twitchStatus == TwitchPublishStatus.RECONNECTING

  val isTwitchLive: Boolean
    get() = twitchStatus == TwitchPublishStatus.LIVE

  val isChatConnected: Boolean
    get() =
        chatStatus == ChatConnectionStatus.CONNECTED ||
            chatStatus == ChatConnectionStatus.CONNECTING ||
            chatStatus == ChatConnectionStatus.RECONNECTING

  val isBusy: Boolean
    get() =
        sessionState == DeviceSessionState.STARTING ||
            sessionState == DeviceSessionState.STOPPING ||
            isStartingStream ||
            streamState == StreamState.STARTING ||
            streamState == StreamState.STARTED ||
            streamState == StreamState.STOPPING

  val keepScreenOn: Boolean
    get() = isCleanDiscordMode || ((isStreaming || hasStream) && !isPocketBlackoutMode)

  val browserUrl: String?
    get() = wifiIpAddress?.let { "http://$it:$wifiPort/" }

  val mjpegStreamUrl: String?
    get() = wifiIpAddress?.let { "http://$it:$wifiPort/stream" }
}
