package com.raybandiscord.stream.i18n

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import java.util.Locale

data class SupportedLanguage(
    val tag: String,
    val nativeName: String,
    val shortBadge: String,
)

/**
 * Controlador de internacionalización para los 15 idiomas soportados + autodetección del sistema +
 * alternancia rápida en 1 toque entre Inglés (`en`) e Idioma del Sistema (`""`).
 */
object AppLanguageManager {

  val SUPPORTED_LANGUAGES: List<SupportedLanguage> =
      listOf(
          SupportedLanguage("es", "Español", "ES"),
          SupportedLanguage("en", "English", "EN"),
          SupportedLanguage("zh-CN", "简体中文", "ZH"),
          SupportedLanguage("ja", "日本語", "JA"),
          SupportedLanguage("ko", "한국어", "KO"),
          SupportedLanguage("de", "Deutsch", "DE"),
          SupportedLanguage("fr", "Français", "FR"),
          SupportedLanguage("pt", "Português", "PT"),
          SupportedLanguage("hi", "हिन्दी", "HI"),
          SupportedLanguage("ar", "العربية", "AR"),
          SupportedLanguage("ru", "Русский", "RU"),
          SupportedLanguage("it", "Italiano", "IT"),
          SupportedLanguage("id", "Bahasa Indonesia", "ID"),
          SupportedLanguage("tr", "Türkçe", "TR"),
          SupportedLanguage("pl", "Polski", "PL"),
      )

  /**
   * Alterna en 1 toque entre Inglés (`"en"`) e Idioma del Sistema (`""`).
   * Si el usuario tenía fijado otro idioma manual, vuelve a Idioma del Sistema (`""`); y si estaba
   * en Sistema, cambia a Inglés (`"en"`).
   */
  fun toggleEnglishOrSystem(currentOverrideTag: String): String =
      if (currentOverrideTag.equals("en", ignoreCase = true)) "" else "en"

  fun resolveLocale(overrideTag: String, systemLocale: Locale = Locale.getDefault()): Locale {
    val clean = overrideTag.trim()
    if (clean.isEmpty()) return systemLocale
    return Locale.forLanguageTag(clean)
  }

  fun isRtlLocale(locale: Locale): Boolean =
      android.text.TextUtils.getLayoutDirectionFromLocale(locale) ==
          android.view.View.LAYOUT_DIRECTION_RTL

  fun wrapContext(base: Context, overrideTag: String): Context {
    if (overrideTag.isBlank()) return base
    val locale = resolveLocale(overrideTag)
    val config =
        Configuration(base.resources.configuration).apply {
          setLocale(locale)
          setLayoutDirection(locale)
        }
    return base.createConfigurationContext(config)
  }
}

/**
 * Envuelve el árbol Compose aplicando el idioma seleccionado y dirección RTL (árabe) en caliente,
 * sin reiniciar la Activity ni cortar la transmisión activa.
 */
@Composable
fun LocalizedAppContainer(
    languageOverrideTag: String,
    content: @Composable () -> Unit,
) {
  val baseContext = LocalContext.current
  val baseConfig = LocalConfiguration.current

  val (localizedContext, localizedConfig, layoutDir) =
      remember(baseContext, baseConfig, languageOverrideTag) {
        val systemLocale =
            if (baseConfig.locales.isEmpty) Locale.getDefault() else baseConfig.locales[0]
        val targetLocale = AppLanguageManager.resolveLocale(languageOverrideTag, systemLocale)
        val newConfig =
            Configuration(baseConfig).apply {
              setLocale(targetLocale)
              setLayoutDirection(targetLocale)
            }
        val wrappedCtx = baseContext.createConfigurationContext(newConfig)
        val dir =
            if (AppLanguageManager.isRtlLocale(targetLocale)) LayoutDirection.Rtl
            else LayoutDirection.Ltr
        Triple(wrappedCtx, newConfig, dir)
      }

  CompositionLocalProvider(
      LocalContext provides localizedContext,
      LocalConfiguration provides localizedConfig,
      LocalLayoutDirection provides layoutDir,
      content = content,
  )
}
