package com.raybandiscord.stream

import com.meta.wearable.dat.camera.types.StreamError
import com.meta.wearable.dat.core.types.DeviceSessionError
import com.raybandiscord.stream.security.normalizeChannelName
import com.raybandiscord.stream.stream.AutoReconnectPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoReconnectAndPrefsTest {

  @Test
  fun `backoff crece gradualmente y se acota en 15 segundos`() {
    assertEquals(1_500L, AutoReconnectPolicy.backoffDelayMs(1))
    assertEquals(3_000L, AutoReconnectPolicy.backoffDelayMs(2))
    assertEquals(6_000L, AutoReconnectPolicy.backoffDelayMs(3))
    assertEquals(10_000L, AutoReconnectPolicy.backoffDelayMs(4))
    assertEquals(15_000L, AutoReconnectPolicy.backoffDelayMs(5))
    assertEquals(15_000L, AutoReconnectPolicy.backoffDelayMs(25))
  }

  @Test
  fun `reconecta ante cortes transitorios pero se detiene si falta permiso o registro`() {
    assertTrue(AutoReconnectPolicy.shouldReconnectAfterSessionError(null))
    assertTrue(
        AutoReconnectPolicy.shouldReconnectAfterSessionError(
            DeviceSessionError.DEVICE_DISCONNECTED,
        ),
    )
    assertTrue(
        AutoReconnectPolicy.shouldReconnectAfterSessionError(
            DeviceSessionError.SESSION_ENDED_BY_DEVICE,
        ),
    )
    assertFalse(
        AutoReconnectPolicy.shouldReconnectAfterSessionError(DeviceSessionError.NOT_REGISTERED),
    )
    assertFalse(
        AutoReconnectPolicy.shouldReconnectAfterSessionError(DeviceSessionError.CAPABILITY_DENIED),
    )

    assertTrue(AutoReconnectPolicy.shouldReconnectAfterStreamError(StreamError.TIMEOUT))
    assertTrue(AutoReconnectPolicy.shouldReconnectAfterStreamError(StreamError.STREAM_ERROR))
    assertFalse(AutoReconnectPolicy.shouldReconnectAfterStreamError(StreamError.HINGE_CLOSED))
    assertFalse(AutoReconnectPolicy.shouldReconnectAfterStreamError(StreamError.PERMISSIONS_DENIED))
  }

  @Test
  fun `normaliza URLs y nombres de canal de Twitch correctamente`() {
    assertEquals("awakedevil", normalizeChannelName("  #AwakeDevil  "))
    assertEquals("awakedevil", normalizeChannelName("https://www.twitch.tv/AwakeDevil?sr=a"))
    assertEquals("mi_canal_123", normalizeChannelName("@Mi_Canal_123"))
  }
}
