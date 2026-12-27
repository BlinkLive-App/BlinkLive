package com.raybandiscord.stream.mock

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meta.wearable.dat.mockdevice.MockDeviceKit
import com.meta.wearable.dat.mockdevice.api.GlassesModel
import com.meta.wearable.dat.mockdevice.api.MockGlasses
import com.meta.wearable.dat.mockdevice.api.camera.CameraFacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MockUiState(
    val isEnabled: Boolean = false,
    val isPaired: Boolean = false,
    val isReady: Boolean = false,
    val feedLabel: String = "Sin señal",
    val statusMessage: String? = null,
)

class MockDeviceViewModel(application: Application) : AndroidViewModel(application) {

  companion object {
    private const val TAG = "MockDeviceVM"
  }

  private val mockKit = MockDeviceKit.getInstance(application.applicationContext)
  private var pairedDevice: MockGlasses? = null

  private val _uiState = MutableStateFlow(MockUiState())
  val uiState: StateFlow<MockUiState> = _uiState.asStateFlow()

  fun enableSimulator() {
    mockKit.enable()
    _uiState.update {
      it.copy(
          isEnabled = true,
          statusMessage = "Simulador activado. Ahora empareja unas Ray-Ban Meta simuladas.",
      )
    }
  }

  fun disableSimulator() {
    mockKit.disable()
    pairedDevice = null
    _uiState.update { MockUiState() }
  }

  fun pairAndPrepareGlasses() {
    if (!_uiState.value.isEnabled) {
      mockKit.enable()
    }
    viewModelScope.launch {
      mockKit
          .pairGlasses(GlassesModel.RAYBAN_META)
          .fold(
              onSuccess = { glasses ->
                pairedDevice = glasses
                runCatching {
                  glasses.powerOn()
                  glasses.unfold()
                  glasses.don()
                }
                _uiState.update {
                  it.copy(
                      isEnabled = true,
                      isPaired = true,
                      isReady = true,
                      statusMessage =
                          "Gafas simuladas encendidas, abiertas y puestas. Elige una fuente de vídeo.",
                  )
                }
              },
              onFailure = { error, _ ->
                Log.e(TAG, "Error emparejando gafas simuladas: ${error.description}")
                _uiState.update {
                  it.copy(statusMessage = "No se pudo emparejar: ${error.description}")
                }
              },
          )
    }
  }

  fun usePhoneCamera(facing: CameraFacing) {
    val device = pairedDevice ?: return
    viewModelScope.launch {
      try {
        device.services.camera.setCameraFeed(facing)
        val label =
            if (facing == CameraFacing.BACK) "Cámara trasera del móvil" else "Cámara frontal del móvil"
        _uiState.update {
          it.copy(
              feedLabel = label,
              statusMessage = "Fuente lista: $label. Pulsa 'Iniciar transmisión' en la pantalla principal.",
          )
        }
      } catch (e: Exception) {
        Log.e(TAG, "Error usando cámara del móvil", e)
        _uiState.update { it.copy(statusMessage = "Error: ${e.message}") }
      }
    }
  }

  fun useVideoUri(uri: Uri) {
    val device = pairedDevice ?: return
    viewModelScope.launch {
      try {
        device.services.camera.setCameraFeed(uri)
        _uiState.update {
          it.copy(
              feedLabel = "Vídeo H.265 local",
              statusMessage = "Vídeo asignado (debe ser H.265/HEVC).",
          )
        }
      } catch (e: Exception) {
        Log.e(TAG, "Error asignando vídeo local", e)
        _uiState.update { it.copy(statusMessage = "Error con el vídeo: ${e.message}") }
      }
    }
  }
}
