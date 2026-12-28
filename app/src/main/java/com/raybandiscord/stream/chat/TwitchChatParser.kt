package com.raybandiscord.stream.chat

/** Eventos relevantes del protocolo IRCv3 de Twitch (`irc.chat.twitch.tv`). */
sealed interface TwitchIrcEvent {
  data class Ping(val token: String) : TwitchIrcEvent

  data class Joined(val channel: String) : TwitchIrcEvent

  data class ChatMessage(
      val id: String,
      val author: String,
      val login: String,
      val channel: String,
      val text: String,
  ) : TwitchIrcEvent
}

/** Parser sin dependencias de líneas IRCv3 de Twitch (tags + prefijo + PRIVMSG / PING / 366). */
object TwitchChatParser {

  fun parseLine(rawLine: String): TwitchIrcEvent? {
    val line = rawLine.trimEnd('\r', '\n')
    if (line.isBlank()) return null

    if (line.startsWith("PING ")) {
      val token = line.removePrefix("PING ").trim().removePrefix(":")
      return TwitchIrcEvent.Ping(token)
    }

    var rest = line
    val tags = HashMap<String, String>()
    if (rest.startsWith("@")) {
      val spaceIdx = rest.indexOf(' ')
      if (spaceIdx <= 1) return null
      val rawTags = rest.substring(1, spaceIdx)
      rest = rest.substring(spaceIdx + 1).trimStart()
      for (entry in rawTags.split(';')) {
        val eq = entry.indexOf('=')
        if (eq > 0) {
          val k = entry.substring(0, eq)
          val v = unescapeIrcTagValue(entry.substring(eq + 1))
          tags[k] = v
        }
      }
    }

    var prefix = ""
    if (rest.startsWith(":")) {
      val spaceIdx = rest.indexOf(' ')
      if (spaceIdx <= 1) return null
      prefix = rest.substring(1, spaceIdx)
      rest = rest.substring(spaceIdx + 1).trimStart()
    }

    // Confirmación de entrada al canal (:tmi.twitch.tv 366 nick #canal :End of /NAMES list)
    if (rest.startsWith("366 ")) {
      val hashIdx = rest.indexOf('#')
      if (hashIdx >= 0) {
        val afterHash = rest.substring(hashIdx + 1)
        val ch = afterHash.substringBefore(' ').trim()
        if (ch.isNotEmpty()) return TwitchIrcEvent.Joined(ch)
      }
      return null
    }

    if (!rest.startsWith("PRIVMSG ")) return null
    val afterCmd = rest.removePrefix("PRIVMSG ").trimStart()
    val colonIdx = afterCmd.indexOf(" :")
    if (colonIdx <= 0) return null

    val channel = afterCmd.substring(0, colonIdx).trim().removePrefix("#")
    var message = afterCmd.substring(colonIdx + 2)
    // Mensajes /me vienen envueltos en \u0001ACTION ...\u0001
    if (message.startsWith("\u0001ACTION ") && message.endsWith("\u0001")) {
      message = message.removePrefix("\u0001ACTION ").removeSuffix("\u0001")
    }
    message = message.trim()
    if (message.isEmpty()) return null

    val login = prefix.substringBefore('!').trim().lowercase()
    val displayName = tags["display-name"]?.takeIf { it.isNotBlank() } ?: login.ifBlank { "Chat" }
    val msgId = tags["id"]?.takeIf { it.isNotBlank() } ?: "${System.nanoTime()}"

    return TwitchIrcEvent.ChatMessage(
        id = msgId,
        author = displayName,
        login = login.ifBlank { displayName.lowercase() },
        channel = channel,
        text = message,
    )
  }

  private fun unescapeIrcTagValue(raw: String): String {
    if (!raw.contains('\\')) return raw
    val sb = StringBuilder(raw.length)
    var i = 0
    while (i < raw.length) {
      val c = raw[i]
      if (c == '\\' && i + 1 < raw.length) {
        when (val next = raw[i + 1]) {
          's' -> sb.append(' ')
          ':' -> sb.append(';')
          'r' -> sb.append('\r')
          'n' -> sb.append('\n')
          '\\' -> sb.append('\\')
          else -> sb.append(next)
        }
        i += 2
      } else {
        sb.append(c)
        i++
      }
    }
    return sb.toString()
  }
}

/**
 * Filtro anti-spam para lectura por voz (TTS) en las gafas: descarta bots conocidos, comandos `!`,
 * enlaces crudos y repeticiones abusivas para que el audio al oído sea limpio y natural.
 */
object ChatSpeechFilter {

  private val KNOWN_BOTS =
      setOf(
          "nightbot",
          "streamelements",
          "streamlabs",
          "moobot",
          "fossabot",
          "wizebot",
          "sery_bot",
          "soundalerts",
          "pokemoncommunitygame",
          "buttsbot",
      )

  private val URL_REGEX = Regex("""(?i)\b(?:https?://|www\.)\S+""")
  private val REPEATED_CHARS_REGEX = Regex("""(.)\1{4,}""")
  private const val MAX_SPOKEN_CHARS = 150

  fun prepareForSpeech(
      msg: TwitchIrcEvent.ChatMessage,
      linkPlaceholder: String = "enlace",
  ): String? {
    if (msg.login.lowercase() in KNOWN_BOTS) return null
    val raw = msg.text.trim()
    if (raw.isEmpty() || raw.startsWith("!")) return null

    var cleaned = URL_REGEX.replace(raw, linkPlaceholder)
    cleaned = REPEATED_CHARS_REGEX.replace(cleaned, "$1$1$1")
    cleaned = cleaned.replace(Regex("""\s+"""), " ").trim()

    // Si solo había símbolos inpronunciables, ignorar
    if (cleaned.none { it.isLetterOrDigit() }) return null

    if (cleaned.length > MAX_SPOKEN_CHARS) {
      cleaned = cleaned.take(MAX_SPOKEN_CHARS).trimEnd() + "…"
    }
    val safeAuthor = msg.author.take(24).trim().ifEmpty { "Chat" }
    return "$safeAuthor: $cleaned"
  }
}
