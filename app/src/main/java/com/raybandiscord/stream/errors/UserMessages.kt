package com.raybandiscord.stream.errors

import android.content.Context
import androidx.annotation.StringRes
import com.meta.wearable.dat.camera.types.StreamError
import com.meta.wearable.dat.core.types.DatError
import com.meta.wearable.dat.core.types.DeviceSessionError
import com.meta.wearable.dat.core.types.PermissionError
import com.meta.wearable.dat.core.types.RegistrationError
import com.raybandiscord.stream.R

/** Mensaje que explica qué ha pasado y qué puede hacer el usuario; si no hay, el del SDK. */
fun DatError.userMessage(context: Context): String =
    userMessageRes()?.let(context::getString) ?: getLocalizedDescription(context)

/** `null` si el error no tiene un texto propio y hay que mostrar el del SDK. */
@StringRes
fun DatError.userMessageRes(): Int? =
    when (this) {
      is DeviceSessionError -> sessionMessageRes(this)
      is StreamError -> streamMessageRes(this)
      is PermissionError -> permissionMessageRes(this)
      is RegistrationError -> registrationMessageRes(this)
      else -> null
    }

@StringRes
private fun sessionMessageRes(error: DeviceSessionError): Int? =
    when (error) {
      DeviceSessionError.NO_ELIGIBLE_DEVICE -> R.string.error_no_glasses
      DeviceSessionError.DEVICE_NOT_WORN -> R.string.error_glasses_not_worn
      DeviceSessionError.DEVICE_DISCONNECTED,
      DeviceSessionError.SESSION_ENDED_BY_DEVICE -> R.string.error_glasses_lost
      DeviceSessionError.DWA_UNAVAILABLE -> R.string.error_meta_ai_not_connected
      DeviceSessionError.THERMAL_CRITICAL,
      DeviceSessionError.THERMAL_EMERGENCY -> R.string.error_glasses_hot
      DeviceSessionError.BATTERY_CRITICAL,
      DeviceSessionError.PEAK_POWER_SHUTDOWN -> R.string.error_glasses_battery
      DeviceSessionError.CAPABILITY_DENIED -> R.string.error_camera_permission_denied
      DeviceSessionError.DAT_APP_ON_THE_GLASSES_UPDATE_REQUIRED ->
          R.string.error_glasses_app_update_required
      DeviceSessionError.INSUFFICIENT_SDK_VERSION -> R.string.error_app_outdated
      DeviceSessionError.NOT_REGISTERED -> R.string.error_not_registered
      else -> null
    }

@StringRes
private fun streamMessageRes(error: StreamError): Int? =
    when (error) {
      StreamError.TIMEOUT,
      StreamError.STREAM_ERROR,
      StreamError.CRITICAL_STREAM_ERROR -> R.string.error_video_interrupted
      StreamError.HINGE_CLOSED -> R.string.error_glasses_folded
      StreamError.PERMISSIONS_DENIED -> R.string.error_camera_permission_denied
      StreamError.THERMAL_HOT -> R.string.error_glasses_hot
      StreamError.BATTERY_LOW,
      StreamError.PEAK_POWER_LIMIT -> R.string.error_glasses_battery
    }

@StringRes
private fun permissionMessageRes(error: PermissionError): Int? =
    when (error) {
      PermissionError.NO_DEVICE,
      PermissionError.NO_DEVICE_WITH_CONNECTION -> R.string.error_no_glasses
      PermissionError.CONNECTION_ERROR -> R.string.error_glasses_lost
      PermissionError.META_AI_NOT_INSTALLED -> R.string.error_meta_ai_missing
      PermissionError.REQUEST_IN_PROGRESS -> R.string.error_permission_in_progress
      PermissionError.REQUEST_TIMEOUT -> R.string.error_permission_timeout
      PermissionError.INTERNAL_ERROR -> null
    }

@StringRes
private fun registrationMessageRes(error: RegistrationError): Int? =
    when (error) {
      RegistrationError.META_AI_NOT_INSTALLED -> R.string.error_meta_ai_missing
      RegistrationError.UNAUTHORIZED,
      RegistrationError.FAILED_TO_REGISTER -> R.string.error_registration_rejected
      else -> null
    }

/** Fallos de registro que se resuelven revisando la configuración de Meta AI. */
val RegistrationError.needsSetupHelp: Boolean
  get() =
      this == RegistrationError.UNAUTHORIZED ||
          this == RegistrationError.FAILED_TO_REGISTER ||
          this == RegistrationError.UNKNOWN
