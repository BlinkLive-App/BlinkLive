package com.raybandiscord.stream.wearables

import com.meta.wearable.dat.core.types.DeviceIdentifier
import com.meta.wearable.dat.core.types.RegistrationState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

data class AppError(
    val id: Long,
    val message: String,
)

data class WearablesUiState(
    val registrationState: RegistrationState = RegistrationState.UNAVAILABLE,
    val devices: ImmutableList<DeviceIdentifier> = persistentListOf(),
    val activeDeviceName: String? = null,
    val recentError: AppError? = null,
    val isFirmwareUpdateRequired: Boolean = false,
    val hasActiveDevice: Boolean = false,
    val canRegister: Boolean = false,
    /** El SDK de Meta ya está inicializado; antes de eso, usarlo lanza una excepción. */
    val isSdkReady: Boolean = false,
    val showRegistrationHelp: Boolean = false,
) {
  val isRegistered: Boolean
    get() =
        registrationState == RegistrationState.REGISTERED ||
            registrationState == RegistrationState.UNREGISTERING

  val isRegistering: Boolean
    get() = registrationState == RegistrationState.REGISTERING

  val canStartRegistration: Boolean
    get() = canRegister && !isRegistering
}
