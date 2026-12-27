package com.raybandiscord.stream.stream

import com.meta.wearable.dat.core.types.DeviceSessionError
import kotlinx.coroutines.delay

/** Resultado de un intento de abrir la sesión con las gafas. */
sealed interface ConnectionResult {
  data object Connected : ConnectionResult

  /** [error] es `null` si las gafas no respondieron a tiempo o cerraron sin dar un motivo. */
  data class Failed(val error: DeviceSessionError?) : ConnectionResult
}

/** Cortes pasajeros que suelen resolverse solos. El resto necesita que el usuario haga algo. */
val DeviceSessionError?.isTransient: Boolean
  get() =
      when (this) {
        null,
        DeviceSessionError.NO_ELIGIBLE_DEVICE,
        DeviceSessionError.DEVICE_DISCONNECTED,
        DeviceSessionError.SESSION_ENDED_BY_DEVICE,
        DeviceSessionError.SESSION_ALREADY_EXISTS,
        DeviceSessionError.DWA_UNAVAILABLE,
        DeviceSessionError.UNEXPECTED_ERROR -> true
        else -> false
      }

/** Repite [connect] hasta [maxAttempts] veces mientras el fallo sea pasajero. */
suspend fun connectWithRetry(
    maxAttempts: Int = 3,
    retryDelayMs: Long = 2_000,
    connect: suspend (attempt: Int) -> ConnectionResult,
): ConnectionResult {
  var attempt = 1
  while (true) {
    val result = connect(attempt)
    if (result !is ConnectionResult.Failed) return result
    if (attempt >= maxAttempts || !result.error.isTransient) return result
    attempt++
    delay(retryDelayMs)
  }
}
