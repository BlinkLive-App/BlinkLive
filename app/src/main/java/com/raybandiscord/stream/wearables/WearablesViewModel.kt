package com.raybandiscord.stream.wearables

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.StateFlow

/** Adaptador de UI hacia [WearablesRepository] a nivel de proceso. */
class WearablesViewModel(application: Application) : AndroidViewModel(application) {

  val repository: WearablesRepository = WearablesRepository.getInstance(application)
  val uiState: StateFlow<WearablesUiState> = repository.uiState

  fun onPermissionsResult(
      permissionsResult: Map<String, Boolean>,
      onAllGranted: () -> Unit = {},
  ) {
    repository.onPermissionsResult(permissionsResult)
    if (permissionsResult.values.all { it }) {
      onAllGranted()
    }
  }

  fun startRegistration(activity: Activity) = repository.startRegistration(activity)

  fun startUnregistration(activity: Activity) = repository.startUnregistration(activity)

  fun openFirmwareUpdate(activity: Activity) = repository.openFirmwareUpdate(activity)

  fun openDATGlassesAppUpdate(activity: Activity) = repository.openDATGlassesAppUpdate(activity)

  fun openRegistrationHelp() = repository.openRegistrationHelp()

  fun closeRegistrationHelp() = repository.closeRegistrationHelp()

  fun setError(message: String) = repository.setError(message)

  fun clearError(id: Long) = repository.clearError(id)
}
