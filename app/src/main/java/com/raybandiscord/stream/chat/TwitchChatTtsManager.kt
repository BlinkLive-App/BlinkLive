package com.raybandiscord.stream.chat

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.raybandiscord.stream.security.normalizeChannelName
import com.raybandiscord.stream.stream.AutoReconnectPolicy
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ChatConnectionStatus {
  DISCONNECTED,
  CONNECTING,
  CONNECTED,
  RECONNECTING,
}

data class TwitchChatUiMessage(
    val id: String,
    val author: String,
    val text: String,
)

data class TwitchChatState(
    val status: ChatConnectionStatus = ChatConnectionStatus.DISCONNECTED,
    val channel: String = "",
    val ttsEnabled: Boolean = true,
    val ttsReady: Boolean = false,
    val messages: ImmutableList<TwitchChatUiMessage> = persistentListOf(),
    val errorMessage: String? = null,
)

/**
 * Lector en vivo del chat de Twitch (IRCv3 sobre TLS sin requerir OAuth) con lectura por voz (TTS)
 * hacia los altavoces Bluetooth de las gafas mientras el móvil va con la pantalla apagada.
 */
class TwitchChatTtsManager(private val appContext: Context) {

  companion object {
    private const val TAG = "TwitchChatTTS"
    private const val IRC_HOST = "irc.chat.twitch.tv"
    private const val IRC_TLS_PORT = 6697
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 240_000 // Twitch envía PING cada ~4 min
    private const val MAX_UI_MESSAGES = 25
    private const val MAX_PENDING_TTS = 6
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val _state = MutableStateFlow(TwitchChatState())
  val state: StateFlow<TwitchChatState> = _state.asStateFlow()

  private val running = AtomicBoolean(false)
  private val ttsEnabled = AtomicBoolean(true)
  private val ttsSpeaking = AtomicBoolean(false)
  private val speechQueue = ConcurrentLinkedDeque<String>()
  private val utteranceSeq = AtomicInteger(0)

  private var chatJob: Job? = null
  @Volatile private var activeSocket: Socket? = null
  @Volatile private var tts: TextToSpeech? = null
  @Volatile private var ttsInitialized = false

  init {
    initTtsEngine()
  }

  private fun initTtsEngine() {
    runCatching {
      tts =
          TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
              val engine = tts ?: return@TextToSpeech
              engine.setAudioAttributes(
                  AudioAttributes.Builder()
                      .setUsage(AudioAttributes.USAGE_MEDIA)
                      .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                      .build(),
              )
              val targetLocale = Locale.getDefault()
              val langRes = engine.isLanguageAvailable(targetLocale)
              if (langRes >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = targetLocale
              }
              engine.setSpeechRate(1.05f)
              engine.setOnUtteranceProgressListener(
                  object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                      ttsSpeaking.set(true)
                    }

                    override fun onDone(utteranceId: String?) {
                      ttsSpeaking.set(false)
                      pumpNextUtterance()
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                      ttsSpeaking.set(false)
                      pumpNextUtterance()
                    }
                  },
              )
              ttsInitialized = true
              _state.update { it.copy(ttsReady = true) }
              pumpNextUtterance()
            } else {
              Log.w(TAG, "Motor TTS no disponible en el dispositivo (status=$status)")
            }
          }
    }
  }

  fun updateTtsLocale(locale: Locale) {
    val engine = tts ?: return
    if (!ttsInitialized) return
    runCatching {
      if (engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) {
        engine.language = locale
      }
    }
  }

  fun setTtsEnabled(enabled: Boolean) {
    ttsEnabled.set(enabled)
    _state.update { it.copy(ttsEnabled = enabled) }
    if (!enabled) {
      speechQueue.clear()
      runCatching { tts?.stop() }
      ttsSpeaking.set(false)
    }
  }

  fun speakTestPhrase(phrase: String) {
    enqueueSpeech(phrase, forceEvenIfDisabled = true)
  }

  fun connect(rawChannel: String) {
    val channel = normalizeChannelName(rawChannel)
    if (channel.isBlank()) {
      _state.update {
        it.copy(
            status = ChatConnectionStatus.DISCONNECTED,
            errorMessage = "Escribe el nombre de tu canal de Twitch.",
        )
      }
      return
    }

    disconnect(clearMessages = _state.value.channel != channel)
    running.set(true)
    _state.update {
      it.copy(
          status = ChatConnectionStatus.CONNECTING,
          channel = channel,
          ttsEnabled = ttsEnabled.get(),
          errorMessage = null,
      )
    }

    chatJob =
        scope.launch {
          var attempt = 0
          while (isActive && running.get()) {
            try {
              if (attempt > 0) {
                _state.update { it.copy(status = ChatConnectionStatus.RECONNECTING) }
              }
              runIrcTlsSession(channel) {
                attempt = 0
              }
            } catch (e: Exception) {
              if (!running.get()) break
              attempt++
              Log.w(TAG, "Chat IRC desconectado (intento $attempt): ${e.message}")
              _state.update {
                it.copy(
                    status = ChatConnectionStatus.RECONNECTING,
                    errorMessage = e.message,
                )
              }
              delay(AutoReconnectPolicy.backoffDelayMs(attempt))
            } finally {
              runCatching { activeSocket?.close() }
              activeSocket = null
            }
          }
        }
  }

  fun notifyNetworkChanged() {
    if (!running.get()) return
    // Cerrar socket fuerza salida inmediata del readLine() y reconexión limpia en la nueva red
    runCatching { activeSocket?.close() }
  }

  fun disconnect(clearMessages: Boolean = false) {
    running.set(false)
    chatJob?.cancel()
    chatJob = null
    runCatching { activeSocket?.close() }
    activeSocket = null
    speechQueue.clear()
    runCatching { tts?.stop() }
    ttsSpeaking.set(false)
    _state.update {
      it.copy(
          status = ChatConnectionStatus.DISCONNECTED,
          messages = if (clearMessages) persistentListOf() else it.messages,
          errorMessage = null,
      )
    }
  }

  fun shutdown() {
    disconnect(clearMessages = true)
    runCatching { tts?.shutdown() }
    tts = null
    ttsInitialized = false
  }

  private fun runIrcTlsSession(channel: String, onJoined: () -> Unit) {
    val raw = Socket()
    raw.keepAlive = true
    raw.soTimeout = READ_TIMEOUT_MS
    raw.connect(InetSocketAddress(IRC_HOST, IRC_TLS_PORT), CONNECT_TIMEOUT_MS)

    val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
    val ssl =
        (sslFactory.createSocket(raw, IRC_HOST, IRC_TLS_PORT, true) as SSLSocket).apply {
          soTimeout = READ_TIMEOUT_MS
          startHandshake()
        }
    activeSocket = ssl

    val reader = BufferedReader(InputStreamReader(ssl.getInputStream(), StandardCharsets.UTF_8))
    val writer = BufferedWriter(OutputStreamWriter(ssl.getOutputStream(), StandardCharsets.UTF_8))
    val anonNick = "justinfan${Random.nextInt(10_000, 99_999)}"

    fun sendLine(cmd: String) {
      writer.write(cmd)
      writer.write("\r\n")
      writer.flush()
    }

    sendLine("CAP REQ :twitch.tv/tags twitch.tv/commands")
    sendLine("PASS SCHMOOPIIE")
    sendLine("NICK $anonNick")
    sendLine("JOIN #$channel")

    while (running.get()) {
      val line = reader.readLine() ?: throw java.io.EOFException("Fin de stream IRC")
      when (val ev = TwitchChatParser.parseLine(line)) {
        is TwitchIrcEvent.Ping -> sendLine("PONG :${ev.token}")
        is TwitchIrcEvent.Joined -> {
          onJoined()
          _state.update {
            it.copy(
                status = ChatConnectionStatus.CONNECTED,
                errorMessage = null,
            )
          }
        }
        is TwitchIrcEvent.ChatMessage -> {
          appendUiMessage(ev)
          if (ttsEnabled.get()) {
            ChatSpeechFilter.prepareForSpeech(ev)?.let { spoken ->
              enqueueSpeech(spoken, forceEvenIfDisabled = false)
            }
          }
        }
        null -> Unit
      }
    }
  }

  private fun appendUiMessage(msg: TwitchIrcEvent.ChatMessage) {
    _state.update { current ->
      val updated =
          (current.messages + TwitchChatUiMessage(id = msg.id, author = msg.author, text = msg.text))
              .takeLast(MAX_UI_MESSAGES)
              .toImmutableList()
      current.copy(
          status = ChatConnectionStatus.CONNECTED,
          messages = updated,
      )
    }
  }

  private fun enqueueSpeech(utterance: String, forceEvenIfDisabled: Boolean) {
    if (!forceEvenIfDisabled && !ttsEnabled.get()) return
    while (speechQueue.size >= MAX_PENDING_TTS) {
      speechQueue.pollFirst() // Descarta el más viejo para que la voz vaya siempre al día
    }
    speechQueue.addLast(utterance)
    pumpNextUtterance()
  }

  private fun pumpNextUtterance() {
    val engine = tts ?: return
    if (!ttsInitialized) return
    if (!ttsSpeaking.compareAndSet(false, true)) return

    val next = speechQueue.pollFirst()
    if (next == null) {
      ttsSpeaking.set(false)
      return
    }

    val id = "blink_chat_${utteranceSeq.incrementAndGet()}"
    val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f) }
    val res = engine.speak(next, TextToSpeech.QUEUE_FLUSH, params, id)
    if (res == TextToSpeech.ERROR) {
      ttsSpeaking.set(false)
    }
  }
}
