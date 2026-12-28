package com.raybandiscord.stream.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Almacenamiento local de preferencias de emisión, chat, guía inicial e idioma.
 * La clave de transmisión (Stream Key) se cifra en reposo con AES-256-GCM respaldado por
 * Android Keystore para no guardarla nunca en texto plano.
 */
class SecureStreamPrefs(context: Context) {

  companion object {
    private const val PREFS_NAME = "blinklive_prefs"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "blinklive_stream_key_aes_v1"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private const val KEY_TWITCH_STREAM_KEY_ENC = "twitch_stream_key_enc"
    private const val KEY_TWITCH_CHANNEL = "twitch_channel"
    private const val KEY_RTMP_INGEST_URL = "rtmp_ingest_url"
    private const val KEY_CHAT_TTS_ENABLED = "chat_tts_enabled"
    private const val KEY_ONBOARDING_DONE = "onboarding_done_v1"
    private const val KEY_LANGUAGE_TAG = "language_tag"

    const val DEFAULT_TWITCH_INGEST_URL = "rtmps://live.twitch.tv:443/app"
  }

  private val prefs: SharedPreferences =
      context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  var twitchChannel: String
    get() = prefs.getString(KEY_TWITCH_CHANNEL, "")?.trim().orEmpty()
    set(value) {
      prefs.edit().putString(KEY_TWITCH_CHANNEL, normalizeChannelName(value)).apply()
    }

  var rtmpIngestUrl: String
    get() =
        prefs.getString(KEY_RTMP_INGEST_URL, DEFAULT_TWITCH_INGEST_URL)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_TWITCH_INGEST_URL
    set(value) {
      val clean = value.trim().trimEnd('/').ifEmpty { DEFAULT_TWITCH_INGEST_URL }
      prefs.edit().putString(KEY_RTMP_INGEST_URL, clean).apply()
    }

  var chatTtsEnabled: Boolean
    get() = prefs.getBoolean(KEY_CHAT_TTS_ENABLED, true)
    set(value) {
      prefs.edit().putBoolean(KEY_CHAT_TTS_ENABLED, value).apply()
    }

  var onboardingCompleted: Boolean
    get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
    set(value) {
      prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()
    }

  /** Vacío (`""`) significa autodetectar idioma del sistema. */
  var languageTag: String
    get() = prefs.getString(KEY_LANGUAGE_TAG, "").orEmpty()
    set(value) {
      prefs.edit().putString(KEY_LANGUAGE_TAG, value.trim()).apply()
    }

  fun getTwitchStreamKey(): String {
    val stored = prefs.getString(KEY_TWITCH_STREAM_KEY_ENC, null) ?: return ""
    val parts = stored.split(":", limit = 2)
    if (parts.size != 2) return ""
    return try {
      val iv = Base64.decode(parts[0], Base64.NO_WRAP)
      val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
      val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
      String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
    } catch (_: Exception) {
      ""
    }
  }

  fun setTwitchStreamKey(rawKey: String) {
    val trimmed = rawKey.trim()
    if (trimmed.isEmpty()) {
      prefs.edit().remove(KEY_TWITCH_STREAM_KEY_ENC).apply()
      return
    }
    try {
      val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
      val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
      val encrypted =
          Base64.encodeToString(
              cipher.doFinal(trimmed.toByteArray(StandardCharsets.UTF_8)),
              Base64.NO_WRAP,
          )
      prefs.edit().putString(KEY_TWITCH_STREAM_KEY_ENC, "$iv:$encrypted").apply()
    } catch (_: Exception) {
      // Si el Keystore del dispositivo falla, nunca degradar a texto plano.
      prefs.edit().remove(KEY_TWITCH_STREAM_KEY_ENC).apply()
    }
  }

  fun hasTwitchStreamKey(): Boolean = getTwitchStreamKey().isNotBlank()

  private fun getOrCreateSecretKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
    if (existing != null) return existing.secretKey

    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec =
        KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
  }
}

/** Limpia URLs tipo `https://twitch.tv/usuario` o `#usuario` dejando solo el nombre del canal. */
fun normalizeChannelName(input: String): String {
  var clean = input.trim()
  val slashIdx = clean.lastIndexOf('/')
  if (slashIdx >= 0 && slashIdx + 1 < clean.length) {
    clean = clean.substring(slashIdx + 1)
  }
  val queryIdx = clean.indexOf('?')
  if (queryIdx >= 0) {
    clean = clean.substring(0, queryIdx)
  }
  return clean.trim().trimStart('#', '@').lowercase()
}
