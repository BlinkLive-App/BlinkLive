package com.raybandiscord.stream.stream

import com.meta.wearable.dat.camera.types.StreamError
import com.meta.wearable.dat.core.types.DeviceSessionError

/**
 * Política de reconexión automática continua cuando la transmisión se corta con el móvil en el
 * bolsillo (por ejemplo, microcorte Bluetooth o cambio de red Wi-Fi a datos móviles).
 */
object AutoReconnectPolicy {

  private val BACKOFF_STEPS_MS = longArrayOf(1_500L, 3_000L, 6_000L, 10_000L, 15_000L)

  /** Devuelve el tiempo de espera antes del intento [attempt] (empezando en 1). */
  fun backoffDelayMs(attempt: Int): Long {
    val index = (attempt - 1).coerceAtLeast(0).coerceAtMost(BACKOFF_STEPS_MS.lastIndex)
    return BACKOFF_STEPS_MS[index]
  }

  /**
   * Indica si merece la pena reconectar automáticamente tras un fallo de sesión con las gafas.
   * Los errores de permisos, falta de registro o actualización obligatoria requieren acción manual.
   */
  fun shouldReconnectAfterSessionError(error: DeviceSessionError?): Boolean =
      when (error) {
        DeviceSessionError.NOT_REGISTERED,
        DeviceSessionError.CAPABILITY_DENIED,
        DeviceSessionError.DAT_APP_ON_THE_GLASSES_UPDATE_REQUIRED,
        DeviceSessionError.INSUFFICIENT_SDK_VERSION,
        DeviceSessionError.THERMAL_EMERGENCY,
        DeviceSessionError.BATTERY_CRITICAL,
        DeviceSessionError.PEAK_POWER_SHUTDOWN -> false
        else -> true
      }

  /**
   * Indica si merece la pena reconectar automáticamente tras un error del stream de vídeo.
   * Si el usuario pliega las gafas o falta permiso de cámara, se detiene sin bucle infinito.
   */
  fun shouldReconnectAfterStreamError(error: StreamError?): Boolean =
      when (error) {
        StreamError.HINGE_CLOSED,
        StreamError.PERMISSIONS_DENIED,
        StreamError.BATTERY_LOW,
        StreamError.PEAK_POWER_LIMIT -> false
        else -> true
      }
}
