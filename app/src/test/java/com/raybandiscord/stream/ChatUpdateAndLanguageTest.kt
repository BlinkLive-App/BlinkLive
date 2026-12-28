package com.raybandiscord.stream

import com.raybandiscord.stream.chat.ChatSpeechFilter
import com.raybandiscord.stream.chat.TwitchChatParser
import com.raybandiscord.stream.chat.TwitchIrcEvent
import com.raybandiscord.stream.i18n.AppLanguageManager
import com.raybandiscord.stream.update.AppUpdateManager
import com.raybandiscord.stream.update.SemanticVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatUpdateAndLanguageTest {

  @Test
  fun `TwitchChatParser parsea PING, entrada 366 y PRIVMSG con tags IRCv3`() {
    val ping = TwitchChatParser.parseLine("PING :tmi.twitch.tv\r\n")
    assertEquals(TwitchIrcEvent.Ping("tmi.twitch.tv"), ping)

    val joined =
        TwitchChatParser.parseLine(":tmi.twitch.tv 366 justinfan44123 #awakedevil :End of /NAMES list")
    assertEquals(TwitchIrcEvent.Joined("awakedevil"), joined)

    val rawMsg =
        "@badge-info=;display-name=David\\sGamer;id=abc-123 :david!david@david.tmi.twitch.tv PRIVMSG #awakedevil :¡Qué bien se ve desde las gafas!"
    val parsed = TwitchChatParser.parseLine(rawMsg) as? TwitchIrcEvent.ChatMessage
    assertNotNull(parsed)
    assertEquals("David Gamer", parsed!!.author)
    assertEquals("david", parsed.login)
    assertEquals("awakedevil", parsed.channel)
    assertEquals("¡Qué bien se ve desde las gafas!", parsed.text)
  }

  @Test
  fun `ChatSpeechFilter filtra bots y comandos y limpia enlaces para TTS en gafas`() {
    val botMsg =
        TwitchIrcEvent.ChatMessage("1", "Nightbot", "nightbot", "ch", "Sigue el canal!")
    assertNull(ChatSpeechFilter.prepareForSpeech(botMsg))

    val cmdMsg =
        TwitchIrcEvent.ChatMessage("2", "Pedro", "pedro", "ch", "!discord")
    assertNull(ChatSpeechFilter.prepareForSpeech(cmdMsg))

    val linkMsg =
        TwitchIrcEvent.ChatMessage(
            "3",
            "Lucía",
            "lucia",
            "ch",
            "Mira esto https://example.com/clip holaaaaaaa!",
        )
    val spoken = ChatSpeechFilter.prepareForSpeech(linkMsg)
    assertEquals("Lucía: Mira esto enlace holaaa!", spoken)
  }

  @Test
  fun `SemanticVersion y AppUpdateManager comparan betas frente a version final y extraen APK`() {
    assertTrue(SemanticVersion.isRemoteNewer("1.0.0-beta.2", "1.0.0-beta.3"))
    assertTrue(SemanticVersion.isRemoteNewer("1.0.0-beta.2", "v1.0.0"))
    assertTrue(SemanticVersion.isRemoteNewer("1.0.0", "1.0.1"))
    assertFalse(SemanticVersion.isRemoteNewer("1.0.0", "1.0.0-beta.9"))
    assertFalse(SemanticVersion.isRemoteNewer("1.0.0", "1.0.0"))

    val sampleJson =
        """
        {
          "tag_name": "v1.1.0",
          "name": "BlinkLive 1.1.0",
          "draft": false,
          "body": "Mejoras de directo en Twitch y voz TTS.",
          "html_url": "https://github.com/BlinkLive-App/BlinkLive/releases/tag/v1.1.0",
          "assets": [
            {
              "name": "BlinkLive-1.1.0.apk",
              "size": 18450123,
              "browser_download_url": "https://github.com/BlinkLive-App/BlinkLive/releases/download/v1.1.0/BlinkLive-1.1.0.apk"
            }
          ]
        }
        """
            .trimIndent()

    val info = AppUpdateManager.parseReleaseJson(sampleJson, "1.0.0")
    assertNotNull(info)
    assertEquals("v1.1.0", info!!.versionTag)
    assertEquals(18450123L, info.expectedSizeBytes)
    assertTrue(info.apkDownloadUrl.endsWith(".apk"))
  }

  @Test
  fun `AppLanguageManager cubre los 15 idiomas y alterna Ingles y Sistema en 1 toque`() {
    assertEquals(15, AppLanguageManager.SUPPORTED_LANGUAGES.size)
    assertEquals("en", AppLanguageManager.toggleEnglishOrSystem(""))
    assertEquals("", AppLanguageManager.toggleEnglishOrSystem("en"))
    assertEquals("en", AppLanguageManager.toggleEnglishOrSystem("fr"))
  }
}
