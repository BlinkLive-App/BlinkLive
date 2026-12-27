package com.raybandiscord.stream

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.meta.wearable.dat.mockdevice.MockDeviceKit
import com.meta.wearable.dat.mockdevice.api.GlassesModel
import com.meta.wearable.dat.mockdevice.api.MockDeviceKitConfig
import com.raybandiscord.stream.stream.StreamViewModel
import com.raybandiscord.stream.wearables.WearablesViewModel
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Conexión con gafas simuladas. Concede permisos a la app, así que hay que ejecutarla aparte de
 * [StartupWithoutPermissionsTest], que necesita una instalación limpia.
 */
class ConnectionFeedbackTest {

  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val app = instrumentation.targetContext.applicationContext as Application
  private val kit = MockDeviceKit.getInstance(app)
  private lateinit var wearables: WearablesViewModel
  private lateinit var streaming: StreamViewModel

  @Before
  fun setUp() {
    listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS).forEach {
      runCatching { instrumentation.uiAutomation.grantRuntimePermission(app.packageName, it) }
    }
  }

  @After
  fun tearDown() {
    instrumentation.runOnMainSync { if (::streaming.isInitialized) streaming.stopSession() }
    kit.pairedDevices.toList().forEach(kit::unpairDevice)
    kit.disable()
  }

  private fun prepare(registered: Boolean) {
    instrumentation.runOnMainSync {
      Wearables.initialize(app)
      kit.enable(MockDeviceKitConfig(registered, true, true))
      wearables = WearablesViewModel(app)
      streaming = StreamViewModel(app, wearables)
      wearables.onPermissionsResult(emptyMap()) {}
    }
    if (registered) runBlocking {
      withTimeout(10_000) { wearables.uiState.first { it.isRegistered } }
    }
  }

  @Test
  fun withoutGlassesRetriesThreeTimesAndExplainsIt() = runBlocking {
    prepare(registered = true)
    val attempts = Collections.synchronizedList(mutableListOf<Int>())
    val scope = CoroutineScope(Dispatchers.Default)
    scope.launch {
      streaming.uiState.collect {
        if (it.sessionState == DeviceSessionState.STARTING) attempts += it.connectionAttempt
      }
    }
    delay(200)
    val start = SystemClock.elapsedRealtime()
    withContext(Dispatchers.Main) { streaming.startBroadcast() }
    val error = withTimeout(120_000) { wearables.uiState.first { it.recentError != null } }.recentError
    val elapsed = SystemClock.elapsedRealtime() - start
    scope.cancel()
    // El último intento puede fallar al instante y no llegar a verse en el estado, pero antes de
    // él siempre hay dos esperas de 2 s.
    assertEquals(listOf(1, 2), attempts.distinct().take(2))
    assertTrue("Solo pasaron $elapsed ms", elapsed >= 4_000)
    assertEquals(app.getString(R.string.error_no_glasses), error?.message)
    assertEquals(DeviceSessionState.IDLE, streaming.uiState.value.sessionState)
  }

  @Test
  fun cancellingStopsTheRetries() = runBlocking {
    prepare(registered = true)
    withContext(Dispatchers.Main) { streaming.startBroadcast() }
    withTimeout(60_000) { streaming.uiState.first { it.connectionAttempt == 2 } }
    withContext(Dispatchers.Main) { streaming.stopSession() }
    delay(5_000)
    assertEquals(DeviceSessionState.IDLE, streaming.uiState.value.sessionState)
    assertNull(wearables.uiState.value.recentError)
  }

  @Test
  fun recoversWhenTheGlassesAppearDuringTheRetries() = runBlocking {
    prepare(registered = true)
    withContext(Dispatchers.Main) { streaming.startSessionOnly() }
    withTimeout(60_000) { streaming.uiState.first { it.connectionAttempt == 2 } }
    kit.pairGlasses(GlassesModel.RAYBAN_META).getOrNull()!!.apply {
      powerOn()
      unfold()
      don()
    }
    withTimeout(60_000) { streaming.uiState.first { it.isSessionActive } }
    assertNull(wearables.uiState.value.recentError)
  }

  @Test
  fun rejectedRegistrationOpensTheHelp() = runBlocking {
    prepare(registered = false)
    kit.setRegistrationResult(false)
    val activity: Activity =
        instrumentation.startActivitySync(
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    withContext(Dispatchers.Main) { wearables.startRegistration(activity) }
    withTimeout(20_000) { wearables.uiState.first { it.showRegistrationHelp } }
    instrumentation.runOnMainSync { activity.finish() }
  }
}
