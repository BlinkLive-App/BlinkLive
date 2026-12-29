package com.raybandiscord.stream.wearables

import android.app.Activity
import android.app.Application
import android.util.Log
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.selectors.DeviceSelector
import com.meta.wearable.dat.core.types.DeviceCompatibility
import com.meta.wearable.dat.core.types.DeviceIdentifier
import com.raybandiscord.stream.R
import com.raybandiscord.stream.errors.needsSetupHelp
import com.raybandiscord.stream.errors.userMessage
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Repositorio a nivel de proceso (`Application`) para el SDK Meta Wearables DAT.
 * Sobrevive al bloqueo de pantalla y a la recreación de `MainActivity` con el móvil en el bolsillo.
 */
class WearablesRepository private constructor(private val application: Application) {

  companion object {
    private const val TAG = "WearablesRepo"
    @Volatile private var instance: WearablesRepository? = null

    fun getInstance(application: Application): WearablesRepository =
        instance
            ?: synchronized(this) {
              instance ?: WearablesRepository(application).also { instance = it }
            }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val _uiState = MutableStateFlow(WearablesUiState())
  val uiState: StateFlow<WearablesUiState> = _uiState.asStateFlow()

  /** Usar solo cuando [WearablesUiState.isSdkReady] sea true. */
  val deviceSelector: DeviceSelector by lazy { AutoDeviceSelector() }

  private var datInitialized = false
  private var monitoringStarted = false
  private var errorCounter = 0L
  private var deviceSelectorJob: Job? = null
  private val deviceMonitoringJobs = mutableMapOf<DeviceIdentifier, Job>()
  private val deviceCompatibility = mutableMapOf<DeviceIdentifier, DeviceCompatibility>()
  private val deviceNames = mutableMapOf<DeviceIdentifier, String>()

  fun onPermissionsResult(permissionsResult: Map<String, Boolean>) {
    val granted = permissionsResult.values.all { it }
    _uiState.update { it.copy(canRegister = granted) }
    if (granted) {
      if (!datInitialized) {
        Wearables.initialize(application)
        datInitialized = true
      }
      _uiState.update { it.copy(isSdkReady = true) }
      startMonitoring()
    } else {
      setError(application.getString(R.string.error_permissions_required))
    }
  }

  private fun startMonitoring() {
    if (monitoringStarted) return
    monitoringStarted = true

    deviceSelectorJob =
        scope.launch {
          deviceSelector.activeDeviceFlow().collect { deviceId ->
            _uiState.update {
              it.copy(
                  hasActiveDevice = deviceId != null,
                  activeDeviceName = deviceId?.let { id -> deviceNames[id] },
              )
            }
          }
        }

    scope.launch {
      Wearables.registrationState.collect { state ->
        _uiState.update { it.copy(registrationState = state) }
      }
    }

    scope.launch {
      Wearables.registrationErrorStream.collect { error ->
        Log.e(TAG, "Error de registro: ${error.description}")
        if (error.needsSetupHelp) {
          openRegistrationHelp()
        } else {
          setError(error.userMessage(application))
        }
      }
    }

    scope.launch {
      Wearables.devices.collect { devices ->
        _uiState.update { it.copy(devices = devices.toList().toImmutableList()) }
        monitorDeviceMetadata(devices)
      }
    }
  }

  private fun monitorDeviceMetadata(devices: Set<DeviceIdentifier>) {
    val removed = deviceMonitoringJobs.keys - devices
    removed.forEach { id ->
      deviceMonitoringJobs[id]?.cancel()
      deviceMonitoringJobs.remove(id)
      deviceCompatibility.remove(id)
      deviceNames.remove(id)
    }
    updateCompatibilityAndName()

    val added = devices - deviceMonitoringJobs.keys
    added.forEach { id ->
      deviceMonitoringJobs[id] =
          scope.launch {
            Wearables.devicesMetadata[id]?.collect { metadata ->
              deviceCompatibility[id] = metadata.compatibility
              if (metadata.name.isNotBlank()) {
                deviceNames[id] = metadata.name
              }
              updateCompatibilityAndName()
              if (metadata.compatibility == DeviceCompatibility.DEVICE_UPDATE_REQUIRED) {
                val name = metadata.name.ifBlank { id }
                setError(application.getString(R.string.error_device_update_required, name))
              }
            }
          }
    }
  }

  private fun updateCompatibilityAndName() {
    val needsUpdate =
        deviceCompatibility.values.any { it == DeviceCompatibility.DEVICE_UPDATE_REQUIRED }
    val firstName = deviceNames.values.firstOrNull()
    _uiState.update {
      it.copy(
          isFirmwareUpdateRequired = needsUpdate,
          activeDeviceName = if (it.hasActiveDevice) firstName else null,
      )
    }
  }

  fun startRegistration(activity: Activity) {
    Wearables.startRegistration(activity)
  }

  fun startUnregistration(activity: Activity) {
    Wearables.startUnregistration(activity)
  }

  fun openFirmwareUpdate(activity: Activity) {
    Wearables.openFirmwareUpdate(activity).onFailure { error, _ -> setError(error.description) }
  }

  fun openDATGlassesAppUpdate(activity: Activity) {
    Wearables.openDATGlassesAppUpdate(activity).onFailure { error, _ ->
      setError(error.getLocalizedDescription(application))
    }
  }

  fun openRegistrationHelp() {
    _uiState.update { it.copy(showRegistrationHelp = true) }
  }

  fun closeRegistrationHelp() {
    _uiState.update { it.copy(showRegistrationHelp = false) }
  }

  fun setError(message: String) {
    errorCounter += 1L
    _uiState.update { it.copy(recentError = AppError(errorCounter, message)) }
  }

  fun clearError(id: Long) {
    _uiState.update { state ->
      if (state.recentError?.id == id) state.copy(recentError = null) else state
    }
  }
}
