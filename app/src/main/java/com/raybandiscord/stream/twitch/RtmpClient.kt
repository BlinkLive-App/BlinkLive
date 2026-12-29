package com.raybandiscord.stream.twitch

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Cliente RTMP / RTMPS (TLS con SNI) puro en Kotlin para publicar vídeo FLV H.264 + audio AAC en
 * Twitch (`rtmps://live.twitch.tv:443/app`) o cualquier servidor RTMP personalizado.
 */
class RtmpClient(
    private val connectTimeoutMs: Int = 12_000,
    private val readTimeoutMs: Int = 15_000,
) : Closeable {

  data class Endpoint(
      val useTls: Boolean,
      val host: String,
      val port: Int,
      val app: String,
      val tcUrl: String,
  )

  companion object {
    private const val RTMP_VERSION = 0x03
    private const val HANDSHAKE_SIZE = 1536
    private const val DEFAULT_CHUNK_SIZE = 128
    private const val OUT_CHUNK_SIZE = 4096

    private const val MSG_SET_CHUNK_SIZE = 1
    private const val MSG_ACK = 3
    private const val MSG_USER_CONTROL = 4
    private const val MSG_WINDOW_ACK_SIZE = 5
    private const val MSG_SET_PEER_BANDWIDTH = 6
    private const val MSG_AUDIO = 8
    private const val MSG_VIDEO = 9
    private const val MSG_DATA_AMF0 = 18
    private const val MSG_COMMAND_AMF0 = 20

    private const val CSID_CONTROL = 2
    private const val CSID_COMMAND = 3
    private const val CSID_AUDIO = 4
    private const val CSID_VIDEO = 6

    fun parseEndpoint(ingestUrl: String): Endpoint {
      val trimmed = ingestUrl.trim().trimEnd('/')
      val uri = URI(trimmed)
      val scheme = uri.scheme?.lowercase() ?: throw IllegalArgumentException("URL RTMP sin esquema: $ingestUrl")
      val useTls =
          when (scheme) {
            "rtmps" -> true
            "rtmp" -> false
            else -> throw IllegalArgumentException("Esquema no soportado (usa rtmp:// o rtmps://): $scheme")
          }
      val host = uri.host?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("Host vacío en URL RTMP")
      val port = if (uri.port > 0) uri.port else if (useTls) 443 else 1935
      val app = uri.rawPath?.trim('/')?.takeIf { it.isNotBlank() } ?: "app"
      val tcUrl = "$scheme://$host:$port/$app"
      return Endpoint(useTls = useTls, host = host, port = port, app = app, tcUrl = tcUrl)
    }
  }

  private data class ChunkHeaderState(
      var timestamp: Long = 0,
      var length: Int = 0,
      var typeId: Int = 0,
      var streamId: Int = 0,
      var timestampDelta: Long = 0,
      val buffer: ByteArrayOutputStream = ByteArrayOutputStream(),
  )

  private data class RtmpMessage(
      val typeId: Int,
      val streamId: Int,
      val timestamp: Long,
      val payload: ByteArray,
  )

  private var socket: Socket? = null
  private var input: DataInputStream? = null
  private var output: DataOutputStream? = null
  private val connected = AtomicBoolean(false)
  private val writeLock = Any()

  private var inChunkSize = DEFAULT_CHUNK_SIZE
  private var outChunkSize = DEFAULT_CHUNK_SIZE
  private var windowAckSize = 2_500_000L
  private var totalBytesRead = 0L
  private var lastAckSentAt = 0L
  private var publishStreamId = 1
  private val inboundStreams = HashMap<Int, ChunkHeaderState>()

  val isConnected: Boolean
    get() = connected.get()

  /** Conecta, realiza el handshake RTMP, autentica la app y abre el flujo `publish(streamKey, "live")`. */
  @Throws(IOException::class)
  fun connectAndPublish(ingestUrl: String, streamKey: String) {
    require(streamKey.isNotBlank()) { "La clave de transmisión (Stream Key) está vacía." }
    val endpoint = parseEndpoint(ingestUrl)
    close()

    val rawSocket = Socket()
    rawSocket.tcpNoDelay = true
    rawSocket.keepAlive = true
    rawSocket.soTimeout = readTimeoutMs
    rawSocket.connect(InetSocketAddress(endpoint.host, endpoint.port), connectTimeoutMs)

    val activeSocket: Socket =
        if (endpoint.useTls) {
          val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
          (sslFactory.createSocket(rawSocket, endpoint.host, endpoint.port, true) as SSLSocket).apply {
            soTimeout = readTimeoutMs
            startHandshake()
          }
        } else {
          rawSocket
        }

    socket = activeSocket
    val din = DataInputStream(BufferedInputStream(activeSocket.getInputStream(), 16 * 1024))
    val dout = DataOutputStream(BufferedOutputStream(activeSocket.getOutputStream(), 32 * 1024))
    input = din
    output = dout

    inChunkSize = DEFAULT_CHUNK_SIZE
    outChunkSize = DEFAULT_CHUNK_SIZE
    inboundStreams.clear()
    totalBytesRead = 0L
    lastAckSentAt = 0L

    try {
      performHandshake(din, dout)
    } catch (_: EOFException) {
      throw IOException("El servidor RTMP cerró la conexión durante el handshake inicial.")
    }

    // Aumentar tamaño de chunk saliente a 4096 B para reducir overhead en paquetes de vídeo H.264
    sendSetChunkSize(OUT_CHUNK_SIZE)

    // 1) connect(app)
    val connectProps =
        linkedMapOf<String, Any?>(
            "app" to endpoint.app,
            "flashVer" to "FMLE/3.0 (compatible; FMSc/1.0)",
            "swfUrl" to endpoint.tcUrl,
            "tcUrl" to endpoint.tcUrl,
            "fpad" to false,
            "capabilities" to 239.0,
            "audioCodecs" to 3575.0,
            "videoCodecs" to 252.0,
            "videoFunction" to 1.0,
            "objectEncoding" to 0.0,
        )
    sendMessage(
        csid = CSID_COMMAND,
        timestampMs = 0L,
        typeId = MSG_COMMAND_AMF0,
        streamId = 0,
        payload = Amf0.encodeAll("connect", 1.0, connectProps),
    )
    awaitCommandResult(expectedTxId = 1)

    // 2) releaseStream + FCPublish + createStream
    val cleanKey = streamKey.trim()
    sendMessage(
        csid = CSID_COMMAND,
        timestampMs = 0L,
        typeId = MSG_COMMAND_AMF0,
        streamId = 0,
        payload = Amf0.encodeAll("releaseStream", 2.0, null, cleanKey),
    )
    sendMessage(
        csid = CSID_COMMAND,
        timestampMs = 0L,
        typeId = MSG_COMMAND_AMF0,
        streamId = 0,
        payload = Amf0.encodeAll("FCPublish", 3.0, null, cleanKey),
    )
    sendMessage(
        csid = CSID_COMMAND,
        timestampMs = 0L,
        typeId = MSG_COMMAND_AMF0,
        streamId = 0,
        payload = Amf0.encodeAll("createStream", 4.0, null),
    )
    val createRes = awaitCommandResult(expectedTxId = 4)
    publishStreamId = (createRes.getOrNull(3) as? Number)?.toInt()?.takeIf { it > 0 } ?: 1

    // 3) publish(streamKey, "live")
    sendMessage(
        csid = 8,
        timestampMs = 0L,
        typeId = MSG_COMMAND_AMF0,
        streamId = publishStreamId,
        payload = Amf0.encodeAll("publish", 0.0, null, cleanKey, "live"),
    )
    awaitPublishStart()
    // Una vez en vivo ponemos un timeout corto de lectura no bloqueante para pings ocasionales
    activeSocket.soTimeout = 50
    connected.set(true)
  }

  @Throws(IOException::class)
  fun sendMetadata(payload: ByteArray) {
    ensureOpen()
    sendMessage(
        csid = CSID_COMMAND,
        timestampMs = 0L,
        typeId = MSG_DATA_AMF0,
        streamId = publishStreamId,
        payload = payload,
    )
    pumpControlMessagesNonBlocking()
  }

  @Throws(IOException::class)
  fun sendVideo(flvVideoPayload: ByteArray, timestampMs: Long) {
    ensureOpen()
    sendMessage(
        csid = CSID_VIDEO,
        timestampMs = timestampMs,
        typeId = MSG_VIDEO,
        streamId = publishStreamId,
        payload = flvVideoPayload,
    )
    pumpControlMessagesNonBlocking()
  }

  @Throws(IOException::class)
  fun sendAudio(flvAudioPayload: ByteArray, timestampMs: Long) {
    ensureOpen()
    sendMessage(
        csid = CSID_AUDIO,
        timestampMs = timestampMs,
        typeId = MSG_AUDIO,
        streamId = publishStreamId,
        payload = flvAudioPayload,
    )
  }

  private fun ensureOpen() {
    if (!connected.get()) throw IOException("RTMP no está conectado")
  }

  private fun performHandshake(din: DataInputStream, dout: DataOutputStream) {
    val random = Random()
    val c1 = ByteArray(HANDSHAKE_SIZE)
    random.nextBytes(c1)
    // Bytes 0..3 = timestamp 0, bytes 4..7 = 0 (formato simple RTMP 1.0)
    for (i in 0 until 8) c1[i] = 0

    synchronized(writeLock) {
      dout.writeByte(RTMP_VERSION)
      dout.write(c1)
      dout.flush()
    }

    val s0 = din.readUnsignedByte()
    if (s0 != RTMP_VERSION) {
      throw IOException("Versión RTMP inesperada en handshake: $s0")
    }
    val s1 = ByteArray(HANDSHAKE_SIZE)
    din.readFully(s1)
    val s2 = ByteArray(HANDSHAKE_SIZE)
    din.readFully(s2)
    totalBytesRead += 1 + HANDSHAKE_SIZE * 2

    synchronized(writeLock) {
      // C2 eco de S1
      dout.write(s1)
      dout.flush()
    }
  }

  private fun sendSetChunkSize(newSize: Int) {
    val payload =
        byteArrayOf(
            ((newSize ushr 24) and 0x7F).toByte(),
            ((newSize ushr 16) and 0xFF).toByte(),
            ((newSize ushr 8) and 0xFF).toByte(),
            (newSize and 0xFF).toByte(),
        )
    sendMessage(CSID_CONTROL, 0L, MSG_SET_CHUNK_SIZE, 0, payload)
    outChunkSize = newSize
  }

  private fun sendWindowAckSize(size: Int) {
    val payload =
        byteArrayOf(
            ((size ushr 24) and 0xFF).toByte(),
            ((size ushr 16) and 0xFF).toByte(),
            ((size ushr 8) and 0xFF).toByte(),
            (size and 0xFF).toByte(),
        )
    sendMessage(CSID_CONTROL, 0L, MSG_WINDOW_ACK_SIZE, 0, payload)
  }

  private fun sendPingResponse(timestampData: ByteArray) {
    val payload = ByteArray(6)
    payload[0] = 0
    payload[1] = 7 // PingResponse
    System.arraycopy(timestampData, 0, payload, 2, minOf(4, timestampData.size))
    sendMessage(CSID_CONTROL, 0L, MSG_USER_CONTROL, 0, payload)
  }

  private fun sendMessage(
      csid: Int,
      timestampMs: Long,
      typeId: Int,
      streamId: Int,
      payload: ByteArray,
  ) {
    val dout = output ?: throw IOException("Stream RTMP cerrado")
    val ts = timestampMs.coerceAtLeast(0L)
    val hasExtendedTs = ts >= 0xFFFFFFL
    val headerTs = if (hasExtendedTs) 0xFFFFFF else ts.toInt()
    val len = payload.size

    synchronized(writeLock) {
      // Chunk Basic Header fmt=0 (11 bytes message header)
      dout.writeByte(csid and 0x3F)
      // Timestamp (3 bytes big-endian)
      dout.writeByte((headerTs ushr 16) and 0xFF)
      dout.writeByte((headerTs ushr 8) and 0xFF)
      dout.writeByte(headerTs and 0xFF)
      // Message length (3 bytes big-endian)
      dout.writeByte((len ushr 16) and 0xFF)
      dout.writeByte((len ushr 8) and 0xFF)
      dout.writeByte(len and 0xFF)
      // Message Type ID (1 byte)
      dout.writeByte(typeId and 0xFF)
      // Message Stream ID (4 bytes LITTLE-endian según especificación RTMP!)
      dout.writeByte(streamId and 0xFF)
      dout.writeByte((streamId ushr 8) and 0xFF)
      dout.writeByte((streamId ushr 16) and 0xFF)
      dout.writeByte((streamId ushr 24) and 0xFF)

      if (hasExtendedTs) {
        dout.writeInt(ts.toInt())
      }

      var offset = 0
      var firstChunk = true
      while (offset < len) {
        if (!firstChunk) {
          // Chunk fmt=3 continuación
          dout.writeByte(0xC0 or (csid and 0x3F))
          if (hasExtendedTs) {
            dout.writeInt(ts.toInt())
          }
        }
        val toWrite = minOf(outChunkSize, len - offset)
        dout.write(payload, offset, toWrite)
        offset += toWrite
        firstChunk = false
      }
      dout.flush()
    }
  }

  private fun awaitCommandResult(expectedTxId: Int): List<Any?> {
    val deadline = System.currentTimeMillis() + readTimeoutMs
    while (System.currentTimeMillis() < deadline) {
      val msg =
          try {
            readNextMessage()
          } catch (_: EOFException) {
            throw IOException("El servidor RTMP cerró la conexión antes de responder (txId=$expectedTxId).")
          }
      if (msg.typeId == MSG_COMMAND_AMF0) {
        val args = Amf0.decodeAll(msg.payload)
        val cmd = args.getOrNull(0) as? String ?: continue
        val txId = (args.getOrNull(1) as? Number)?.toInt() ?: -1
        if (cmd == "_error" && (txId == expectedTxId || txId == 0)) {
          throw IOException("Rechazo del servidor RTMP: $args")
        }
        if (cmd == "_result" && txId == expectedTxId) {
          return args
        }
      }
    }
    throw IOException("Tiempo de espera agotado esperando respuesta RTMP (txId=$expectedTxId)")
  }

  private fun awaitPublishStart() {
    val deadline = System.currentTimeMillis() + readTimeoutMs
    while (System.currentTimeMillis() < deadline) {
      val msg =
          try {
            readNextMessage()
          } catch (_: EOFException) {
            throw IOException(
                "Twitch rechazó la clave o cerró la conexión al iniciar el directo. " +
                    "Revisa tu Stream Key (empieza por live_...) y vuelve a intentarlo.",
            )
          }
      if (msg.typeId == MSG_COMMAND_AMF0) {
        val args = Amf0.decodeAll(msg.payload)
        val cmd = args.getOrNull(0) as? String ?: continue
        if (cmd == "_error") {
          throw IOException("Error RTMP al publicar: $args")
        }
        if (cmd == "onStatus") {
          val info = args.getOrNull(3) as? Map<*, *>
          val level = info?.get("level")?.toString().orEmpty()
          val code = info?.get("code")?.toString().orEmpty()
          if (level.equals("error", ignoreCase = true) ||
              code.contains("Failed") ||
              code.contains("Rejected") ||
              code.contains("BadName")
          ) {
            val desc = info?.get("description")?.toString().orEmpty()
            throw IOException("Twitch rechazó la clave o emisión ($code): $desc")
          }
          if (code == "NetStream.Publish.Start") {
            return
          }
        }
      }
    }
    throw IOException("Tiempo de espera agotado esperando NetStream.Publish.Start")
  }

  private fun pumpControlMessagesNonBlocking() {
    val din = input ?: return
    try {
      while (din.available() > 0) {
        readNextMessage()
      }
    } catch (_: Exception) {
      // Ignorar timeouts de lectura rápida mientras publicamos
    }
  }

  private fun readNextMessage(): RtmpMessage {
    val din = input ?: throw IOException("Entrada RTMP cerrada")
    while (true) {
      val firstByte = readTrackedUnsignedByte(din)
      val fmt = (firstByte ushr 6) and 0x03
      var csid = firstByte and 0x3F
      if (csid == 0) {
        csid = readTrackedUnsignedByte(din) + 64
      } else if (csid == 1) {
        val b1 = readTrackedUnsignedByte(din)
        val b2 = readTrackedUnsignedByte(din)
        csid = b2 * 256 + b1 + 64
      }

      val state = inboundStreams.getOrPut(csid) { ChunkHeaderState() }
      var rawTs = 0L

      when (fmt) {
        0 -> {
          rawTs = readUint24(din).toLong()
          state.length = readUint24(din)
          state.typeId = readTrackedUnsignedByte(din)
          state.streamId = readInt32LE(din)
          state.timestamp = rawTs
          state.timestampDelta = 0L
        }
        1 -> {
          rawTs = readUint24(din).toLong()
          state.length = readUint24(din)
          state.typeId = readTrackedUnsignedByte(din)
          state.timestampDelta = rawTs
          if (state.buffer.size() == 0) {
            state.timestamp += rawTs
          }
        }
        2 -> {
          rawTs = readUint24(din).toLong()
          state.timestampDelta = rawTs
          if (state.buffer.size() == 0) {
            state.timestamp += rawTs
          }
        }
        3 -> {
          if (state.buffer.size() == 0) {
            state.timestamp += state.timestampDelta
          }
        }
      }

      val needsExtTs =
          (fmt != 3 && rawTs == 0xFFFFFFL) ||
              (fmt == 3 && (state.timestamp >= 0xFFFFFFL || state.timestampDelta == 0xFFFFFFL))
      if (needsExtTs) {
        val ext = readUint32(din)
        if (fmt == 0) state.timestamp = ext
      }

      val remaining = state.length - state.buffer.size()
      if (remaining <= 0) {
        state.buffer.reset()
        continue
      }
      val toRead = minOf(inChunkSize, remaining)
      val chunkBuf = ByteArray(toRead)
      din.readFully(chunkBuf)
      trackBytesRead(toRead)
      state.buffer.write(chunkBuf)

      if (state.buffer.size() >= state.length) {
        val payload = state.buffer.toByteArray()
        state.buffer.reset()
        val msg = RtmpMessage(state.typeId, state.streamId, state.timestamp, payload)
        if (handleProtocolControlMessage(msg)) {
          continue
        }
        return msg
      }
    }
  }

  private fun handleProtocolControlMessage(msg: RtmpMessage): Boolean {
    when (msg.typeId) {
      MSG_SET_CHUNK_SIZE -> {
        if (msg.payload.size >= 4) {
          val sz =
              ((msg.payload[0].toInt() and 0x7F) shl 24) or
                  ((msg.payload[1].toInt() and 0xFF) shl 16) or
                  ((msg.payload[2].toInt() and 0xFF) shl 8) or
                  (msg.payload[3].toInt() and 0xFF)
          if (sz in 1..(16 * 1024 * 1024)) {
            inChunkSize = sz
          }
        }
        return true
      }
      MSG_WINDOW_ACK_SIZE -> {
        if (msg.payload.size >= 4) {
          val sz =
              ((msg.payload[0].toInt() and 0xFF) shl 24) or
                  ((msg.payload[1].toInt() and 0xFF) shl 16) or
                  ((msg.payload[2].toInt() and 0xFF) shl 8) or
                  (msg.payload[3].toInt() and 0xFF)
          if (sz > 0) {
            windowAckSize = sz.toLong()
          }
        }
        return true
      }
      MSG_SET_PEER_BANDWIDTH -> {
        if (msg.payload.size >= 4) {
          val sz =
              ((msg.payload[0].toInt() and 0xFF) shl 24) or
                  ((msg.payload[1].toInt() and 0xFF) shl 16) or
                  ((msg.payload[2].toInt() and 0xFF) shl 8) or
                  (msg.payload[3].toInt() and 0xFF)
          if (sz > 0) {
            sendWindowAckSize(sz)
          }
        }
        return true
      }
      MSG_USER_CONTROL -> {
        if (msg.payload.size >= 6) {
          val eventType = ((msg.payload[0].toInt() and 0xFF) shl 8) or (msg.payload[1].toInt() and 0xFF)
          if (eventType == 6) { // PingRequest -> PingResponse
            sendPingResponse(msg.payload.copyOfRange(2, 6))
          }
        }
        return true
      }
      MSG_ACK -> return true
      else -> return false
    }
  }

  private fun readTrackedUnsignedByte(din: DataInputStream): Int {
    val b = din.readUnsignedByte()
    trackBytesRead(1)
    return b
  }

  private fun readUint24(din: DataInputStream): Int {
    val b0 = din.readUnsignedByte()
    val b1 = din.readUnsignedByte()
    val b2 = din.readUnsignedByte()
    trackBytesRead(3)
    return (b0 shl 16) or (b1 shl 8) or b2
  }

  private fun readUint32(din: DataInputStream): Long {
    val v = din.readInt().toLong() and 0xFFFFFFFFL
    trackBytesRead(4)
    return v
  }

  private fun readInt32LE(din: DataInputStream): Int {
    val b0 = din.readUnsignedByte()
    val b1 = din.readUnsignedByte()
    val b2 = din.readUnsignedByte()
    val b3 = din.readUnsignedByte()
    trackBytesRead(4)
    return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
  }

  private fun trackBytesRead(count: Int) {
    totalBytesRead += count
    if (windowAckSize > 0 && (totalBytesRead - lastAckSentAt) >= (windowAckSize / 2)) {
      lastAckSentAt = totalBytesRead
      val ackVal = (totalBytesRead and 0xFFFFFFFFL).toInt()
      val payload =
          byteArrayOf(
              ((ackVal ushr 24) and 0xFF).toByte(),
              ((ackVal ushr 16) and 0xFF).toByte(),
              ((ackVal ushr 8) and 0xFF).toByte(),
              (ackVal and 0xFF).toByte(),
          )
      runCatching { sendMessage(CSID_CONTROL, 0L, MSG_ACK, 0, payload) }
    }
  }

  override fun close() {
    connected.set(false)
    runCatching { output?.flush() }
    runCatching { socket?.close() }
    input = null
    output = null
    socket = null
  }
}
