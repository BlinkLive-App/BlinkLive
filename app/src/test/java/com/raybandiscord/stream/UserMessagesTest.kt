package com.raybandiscord.stream

import com.meta.wearable.dat.camera.types.StreamError
import com.meta.wearable.dat.core.types.DeviceSessionError
import com.meta.wearable.dat.core.types.PermissionError
import com.meta.wearable.dat.core.types.RegistrationError
import com.raybandiscord.stream.errors.needsSetupHelp
import com.raybandiscord.stream.errors.userMessageRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserMessagesTest {

  @Test
  fun `todos los errores de video tienen mensaje propio`() {
    StreamError.entries.forEach { assertNotNull("$it", it.userMessageRes()) }
  }

  @Test
  fun `el mismo problema se explica igual venga de donde venga`() {
    assertEquals(
        StreamError.THERMAL_HOT.userMessageRes(),
        DeviceSessionError.THERMAL_CRITICAL.userMessageRes(),
    )
    assertEquals(
        PermissionError.META_AI_NOT_INSTALLED.userMessageRes(),
        RegistrationError.META_AI_NOT_INSTALLED.userMessageRes(),
    )
  }

  @Test
  fun `el rechazo de Meta AI abre la ayuda y la falta de la app no`() {
    assertTrue(RegistrationError.UNAUTHORIZED.needsSetupHelp)
    assertTrue(RegistrationError.FAILED_TO_REGISTER.needsSetupHelp)
    assertFalse(RegistrationError.META_AI_NOT_INSTALLED.needsSetupHelp)
  }
}
