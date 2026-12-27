package com.raybandiscord.stream

import com.meta.wearable.dat.core.types.DeviceSessionError
import com.raybandiscord.stream.stream.ConnectionResult
import com.raybandiscord.stream.stream.connectWithRetry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionRetryTest {

  private val attempts = mutableListOf<Int>()

  private fun connect(vararg results: ConnectionResult): ConnectionResult = runBlocking {
    connectWithRetry(maxAttempts = 3, retryDelayMs = 0) { attempt ->
      attempts += attempt
      results[attempt - 1]
    }
  }

  private fun failed(error: DeviceSessionError?) = ConnectionResult.Failed(error)

  @Test
  fun `no reintenta si conecta a la primera`() {
    assertEquals(ConnectionResult.Connected, connect(ConnectionResult.Connected))
    assertEquals(listOf(1), attempts)
  }

  @Test
  fun `se recupera de un corte pasajero`() {
    val result =
        connect(
            failed(DeviceSessionError.DEVICE_DISCONNECTED),
            failed(null),
            ConnectionResult.Connected,
        )
    assertEquals(ConnectionResult.Connected, result)
    assertEquals(listOf(1, 2, 3), attempts)
  }

  @Test
  fun `se rinde al tercer intento con el ultimo error`() {
    val result =
        connect(
            failed(null),
            failed(DeviceSessionError.DEVICE_DISCONNECTED),
            failed(DeviceSessionError.DWA_UNAVAILABLE),
        )
    assertEquals(failed(DeviceSessionError.DWA_UNAVAILABLE), result)
    assertEquals(listOf(1, 2, 3), attempts)
  }

  @Test
  fun `no insiste cuando el usuario tiene que hacer algo`() {
    val needUser =
        listOf(
            DeviceSessionError.BATTERY_CRITICAL,
            DeviceSessionError.THERMAL_CRITICAL,
            DeviceSessionError.CAPABILITY_DENIED,
            DeviceSessionError.DAT_APP_ON_THE_GLASSES_UPDATE_REQUIRED,
            DeviceSessionError.DEVICE_NOT_WORN,
            DeviceSessionError.NOT_REGISTERED,
        )
    needUser.forEach { error ->
      attempts.clear()
      assertEquals(failed(error), connect(failed(error)))
      assertEquals("$error", listOf(1), attempts)
    }
  }
}
