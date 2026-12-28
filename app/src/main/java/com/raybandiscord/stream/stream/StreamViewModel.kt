package com.raybandiscord.stream.stream

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.meta.wearable.dat.camera.types.VideoQuality
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.raybandiscord.stream.wearables.WearablesRepository
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow

/**
 * Adaptador ligero de UI hacia [BroadcastEngine].
 * Al cerrarse o recrearse la Activity, la transmisión sigue viva en segundo plano con la pantalla
 * apagada gracias a [BroadcastEngine] y [StreamingService].
 */
class StreamViewModel(
    application: Application,
    wearablesRepository: WearablesRepository,
) : AndroidViewModel(application) {

  constructor(
      application: Application,
      wearablesViewModel: com.raybandiscord.stream.wearables.WearablesViewModel,
  ) : this(application, wearablesViewModel.repository)

  companion object {
    const val MAX_CONNECTION_ATTEMPTS = BroadcastEngine.MAX_CONNECTION_ATTEMPTS
  }

  private val engine = BroadcastEngine.getInstance(application, wearablesRepository)
  val uiState: StateFlow<StreamUiState> = engine.uiState
  val prefs = engine.prefs

  fun setUiVisible(visible: Boolean) = engine.setUiVisible(visible)

  fun refreshBatteryOptimizationStatus() = engine.refreshBatteryOptimizationStatus()

  fun requestBatteryOptimizationExemption() = engine.requestBatteryOptimizationExemption()

  fun startBroadcast() = engine.startBroadcast()

  fun startSessionOnly() = engine.startSessionOnly()

  fun stopStream() = engine.stopStream()

  fun stopSession() = engine.stopSession()

  fun confirmCameraPermissionRedirect(requestPermission: suspend (Permission) -> PermissionStatus) =
      engine.confirmCameraPermissionRedirect(requestPermission)

  fun cancelCameraPermissionRedirect() = engine.cancelCameraPermissionRedirect()

  fun selectQuality(quality: VideoQuality) = engine.selectQuality(quality)

  fun selectFps(fps: Int) = engine.selectFps(fps)

  fun rotateVideo() = engine.rotateVideo()

  fun toggleMirror() = engine.toggleMirror()

  fun toggleFillScreen() = engine.toggleFillScreen()

  fun setCleanDiscordMode(enabled: Boolean) = engine.setCleanDiscordMode(enabled)

  fun setPocketBlackoutMode(enabled: Boolean) = engine.setPocketBlackoutMode(enabled)

  fun toggleWifiServer() = engine.toggleWifiServer()

  fun refreshWifiIp() = engine.refreshWifiIp()

  fun setJpegQuality(quality: Int) = engine.setJpegQuality(quality)

  fun saveTwitchConfig(channel: String, streamKeyInput: String?, rtmpUrl: String) =
      engine.saveTwitchConfig(channel, streamKeyInput, rtmpUrl)

  fun clearSavedStreamKey() = engine.clearSavedStreamKey()

  fun startTwitchLive(hasAudioPermission: Boolean) = engine.startTwitchLive(hasAudioPermission)

  fun stopTwitchLive() = engine.stopTwitchLive()

  fun toggleMicMuted() = engine.toggleMicMuted()

  fun connectTwitchChat(channelInput: String) = engine.connectTwitchChat(channelInput)

  fun disconnectTwitchChat() = engine.disconnectTwitchChat()

  fun setChatTtsEnabled(enabled: Boolean) = engine.setChatTtsEnabled(enabled)

  fun testChatVoice(testPhrase: String) = engine.testChatVoice(testPhrase)

  fun updateTtsLocale(locale: Locale) = engine.updateTtsLocale(locale)

  class Factory(
      private val application: Application,
      private val wearablesRepository: WearablesRepository,
  ) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(StreamViewModel::class.java)) {
        @Suppress("UNCHECKED_CAST")
        return StreamViewModel(application, wearablesRepository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class")
    }
  }
}
