package com.raybandiscord.stream

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Necesita una instalación limpia: si los permisos ya están concedidos, no prueba nada. */
class StartupWithoutPermissionsTest {

  @Test
  fun appStaysOpenBeforePermissionsAreGranted() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.targetContext
    assertEquals(
        "El permiso de Bluetooth ya estaba concedido",
        PackageManager.PERMISSION_DENIED,
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT),
    )

    val activity =
        instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    // Un fallo al componer la pantalla mata el proceso y hace fallar la prueba.
    Thread.sleep(5_000)

    assertFalse(activity.isFinishing || activity.isDestroyed)
  }
}