package com.raybandiscord.stream.stream

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.raybandiscord.stream.MainActivity
import com.raybandiscord.stream.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano blindado para emisión con pantalla apagada y móvil en el bolsillo:
 * - Mantiene y renueva automáticamente `PARTIAL_WAKE_LOCK` para sesiones de varias horas.
 * - Mantiene `WifiLock` de baja latencia mientras esté activa la emisión.
 * - Declara `connectedDevice` (y `microphone` cuando se emite audio a Twitch con permiso concedido).
 * - Incluye botón «Detener» directamente en la notificación de la pantalla de bloqueo.
 */
class StreamingService : Service() {

  companion object {
    private const val TAG = "StreamingService"
    private const val CHANNEL_ID = "rayban_discord_stream_channel"
    private const val NOTIFICATION_ID = 1001
    private const val WAKELOCK_TAG = "BlinkLive::StreamingWakeLock"
    private const val WIFILOCK_TAG = "BlinkLive::StreamingWifiLock"
    private const val WAKELOCK_SLICE_MS = 90L * 60L * 1000L // 90 min renovados cada 60 min
    private const val WAKELOCK_RENEW_INTERVAL_MS = 60L * 60L * 1000L

    private const val ACTION_START_OR_UPDATE = "com.raybandiscord.stream.ACTION_START_OR_UPDATE"
    private const val ACTION_STOP_INTERNAL = "com.raybandiscord.stream.ACTION_STOP_SERVICE"
    const val ACTION_USER_STOP_ALL = "com.raybandiscord.stream.ACTION_USER_STOP_ALL"
    const val ACTION_TOGGLE_MIC_MUTE = "com.raybandiscord.stream.ACTION_TOGGLE_MIC_MUTE"

    private const val EXTRA_NEEDS_MIC = "extra_needs_mic"
    private const val EXTRA_STATUS_TEXT = "extra_status_text"
    private const val EXTRA_SHOW_MIC_ACTION = "extra_show_mic_action"
    private const val EXTRA_IS_MIC_MUTED = "extra_is_mic_muted"

    @Volatile var onUserStopRequested: (() -> Unit)? = null
    @Volatile var onToggleMicMuteRequested: (() -> Unit)? = null

    fun startOrUpdate(
        context: Context,
        needsMicrophone: Boolean = false,
        statusText: String? = null,
        showMicAction: Boolean = false,
        isMicMuted: Boolean = false,
    ) {
      val intent =
          Intent(context, StreamingService::class.java).apply {
            `package` = context.packageName
            action = ACTION_START_OR_UPDATE
            putExtra(EXTRA_NEEDS_MIC, needsMicrophone)
            putExtra(EXTRA_SHOW_MIC_ACTION, showMicAction)
            putExtra(EXTRA_IS_MIC_MUTED, isMicMuted)
            if (statusText != null) putExtra(EXTRA_STATUS_TEXT, statusText)
          }
      context.startForegroundService(intent)
    }

    fun stop(context: Context) {
      val intent =
          Intent(context, StreamingService::class.java).apply {
            `package` = context.packageName
            action = ACTION_STOP_INTERNAL
          }
      context.startForegroundService(intent)
    }
  }

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var wakeLock: PowerManager.WakeLock? = null
  private var wifiLock: WifiManager.WifiLock? = null
  private var renewJob: Job? = null
  private val binder = LocalBinder()

  inner class LocalBinder : Binder() {
    fun getService(): StreamingService = this@StreamingService
  }

  override fun onBind(intent: Intent?): IBinder = binder

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val action = intent?.action
    val requestedMic = intent?.getBooleanExtra(EXTRA_NEEDS_MIC, false) == true
    val statusText = intent?.getStringExtra(EXTRA_STATUS_TEXT)
    val showMicAction = intent?.getBooleanExtra(EXTRA_SHOW_MIC_ACTION, false) == true
    val isMicMuted = intent?.getBooleanExtra(EXTRA_IS_MIC_MUTED, false) == true

    val fgType = resolveForegroundServiceType(requestedMic || action == ACTION_TOGGLE_MIC_MUTE)
    try {
      startForeground(
          NOTIFICATION_ID,
          createNotification(
              customBody = statusText,
              showMicAction = showMicAction || action == ACTION_TOGGLE_MIC_MUTE,
              isMicMuted = isMicMuted,
          ),
          fgType,
      )
    } catch (e: Exception) {
      Log.e(TAG, "No se pudo iniciar o actualizar el servicio en primer plano", e)
      stopSelf()
      return START_NOT_STICKY
    }

    if (action == ACTION_TOGGLE_MIC_MUTE) {
      onToggleMicMuteRequested?.invoke()
      acquireAndMaintainLocks()
      return START_STICKY
    }

    if (action == ACTION_USER_STOP_ALL) {
      onUserStopRequested?.invoke()
      releaseLocks()
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return START_NOT_STICKY
    }

    if (action == ACTION_STOP_INTERNAL) {
      releaseLocks()
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return START_NOT_STICKY
    }

    acquireAndMaintainLocks()
    return START_STICKY
  }

  override fun onDestroy() {
    releaseLocks()
    serviceScope.cancel()
    super.onDestroy()
  }

  private fun resolveForegroundServiceType(requestedMic: Boolean): Int {
    var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
    if (
        requestedMic &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
    ) {
      type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
    }
    return type
  }

  private fun createNotificationChannel() {
    val channel =
        NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
            .apply {
              description = getString(R.string.notification_channel_description)
              setShowBadge(false)
            }
    getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
  }

  private fun createNotification(
      customBody: String?,
      showMicAction: Boolean = false,
      isMicMuted: Boolean = false,
  ): Notification {
    val openIntent =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
              flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    val stopIntent =
        PendingIntent.getService(
            this,
            1,
            Intent(this, StreamingService::class.java).apply {
              `package` = packageName
              action = ACTION_USER_STOP_ALL
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    val bodyText = customBody?.takeIf { it.isNotBlank() } ?: getString(R.string.notification_body)

    val builder =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(bodyText)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)

    if (showMicAction) {
      val toggleMicIntent =
          PendingIntent.getService(
              this,
              2,
              Intent(this, StreamingService::class.java).apply {
                `package` = packageName
                action = ACTION_TOGGLE_MIC_MUTE
              },
              PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
          )
      builder.addAction(
          if (isMicMuted) android.R.drawable.ic_lock_silent_mode
          else android.R.drawable.ic_btn_speak_now,
          getString(if (isMicMuted) R.string.twitch_unmute_toggle else R.string.twitch_mute_toggle),
          toggleMicIntent,
      )
    }

    return builder
        .addAction(
            android.R.drawable.ic_media_pause,
            getString(R.string.notification_action_stop),
            stopIntent,
        )
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .build()
  }

  private fun acquireAndMaintainLocks() {
    val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
    val currentWake =
        wakeLock
            ?: powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG).also {
              it.setReferenceCounted(false)
              wakeLock = it
            }
    currentWake.acquire(WAKELOCK_SLICE_MS)

    if (wifiLock == null) {
      val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
      val mode =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
          } else {
            @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
          }
      wifiLock =
          wifiManager?.createWifiLock(mode, WIFILOCK_TAG)?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
          }
    }

    if (renewJob?.isActive != true) {
      renewJob =
          serviceScope.launch {
            while (isActive) {
              delay(WAKELOCK_RENEW_INTERVAL_MS)
              runCatching { wakeLock?.acquire(WAKELOCK_SLICE_MS) }
            }
          }
    }
  }

  private fun releaseLocks() {
    renewJob?.cancel()
    renewJob = null
    wakeLock?.let {
      if (it.isHeld) runCatching { it.release() }
    }
    wakeLock = null
    wifiLock?.let {
      if (it.isHeld) runCatching { it.release() }
    }
    wifiLock = null
  }
}
