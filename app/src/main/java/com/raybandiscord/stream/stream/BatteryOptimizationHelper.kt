package com.raybandiscord.stream.stream

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Comprueba y solicita la exención de optimización de batería para que Android (especialmente
 * capas agresivas como One UI) no suspenda la emisión al apagar la pantalla en el bolsillo.
 */
object BatteryOptimizationHelper {

  fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
  }

  @SuppressLint("BatteryLife")
  fun launchExemptionRequest(context: Context) {
    val directIntent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
          data = Uri.parse("package:${context.packageName}")
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    val fallbackIntent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    try {
      context.startActivity(directIntent)
    } catch (_: Exception) {
      runCatching { context.startActivity(fallbackIntent) }
    }
  }
}
