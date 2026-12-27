package com.raybandiscord.stream.stream

import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Servidor HTTP/1.1 ligero en Kotlin puro que expone el vídeo de las Ray-Ban Meta por Wi-Fi local:
 * - `GET /` : Página HTML5 oscura lista para usar como Fuente de Navegador en OBS o en el PC.
 * - `GET /stream` : Flujo continuo `multipart/x-mixed-replace; boundary=frame` (MJPEG).
 * - `GET /snapshot.jpg` : Último frame JPEG disponible.
 */
class MjpegHttpServer {

  companion object {
    private const val BOUNDARY = "frame"
    private const val STREAM_WAIT_TIMEOUT_MS = 1000L
    private const val SNAPSHOT_DEMAND_WINDOW_MS = 3000L

    private val INDEX_HTML =
        """
        <!DOCTYPE html>
        <html lang="es">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1">
          <title>RayBan Discord Stream</title>
          <style>
            html, body {
              margin: 0;
              padding: 0;
              width: 100%;
              height: 100%;
              background: #000;
              overflow: hidden;
              display: flex;
              align-items: center;
              justify-content: center;
            }
            img {
              max-width: 100%;
              max-height: 100%;
              object-fit: contain;
            }
          </style>
        </head>
        <body>
          <img src="/stream" alt="Ray-Ban Meta Live" />
        </body>
        </html>
        """
            .trimIndent()
            .toByteArray(StandardCharsets.UTF_8)
  }

  private class FramePacket(val seq: Long, val jpeg: ByteArray)

  private val latestFrame = AtomicReference<FramePacket?>(null)
  private val frameSeq = AtomicLong(0L)
  @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
  private val frameLock = Object()
  private val lastSnapshotRequestMs = AtomicLong(0L)

  private val activeClients = CopyOnWriteArraySet<Socket>()
  private val activeStreamCount = AtomicInteger(0)

  @Volatile private var serverSocket: ServerSocket? = null
  @Volatile private var acceptThread: Thread? = null

  private val _isRunning = MutableStateFlow(false)
  val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

  private val _clientCount = MutableStateFlow(0)
  val clientCount: StateFlow<Int> = _clientCount.asStateFlow()

  private val _boundPort = MutableStateFlow(8080)
  val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

  /**
   * Devuelve `true` si hay algún cliente conectado a `/stream` o alguien pidió `/snapshot.jpg`
   * recientemente, para evitar gastar CPU comprimiendo JPEG cuando nadie mira.
   */
  fun needsJpegFrames(): Boolean {
    if (!_isRunning.value) return false
    if (activeStreamCount.get() > 0) return true
    val elapsed = System.currentTimeMillis() - lastSnapshotRequestMs.get()
    return elapsed in 0..SNAPSHOT_DEMAND_WINDOW_MS
  }

  /**
   * Inicia el servidor escuchando en `0.0.0.0:[port]`. Usa `port = 0` para elegir un puerto libre
   * automáticamente (útil en tests). Devuelve el puerto real enlazado.
   */
  @Synchronized
  fun start(port: Int = 8080): Int {
    if (_isRunning.value) {
      return _boundPort.value
    }

    val socket =
        ServerSocket().apply {
          reuseAddress = true
          bind(InetSocketAddress("0.0.0.0", port))
        }
    serverSocket = socket
    val realPort = socket.localPort
    _boundPort.value = realPort
    _isRunning.value = true

    acceptThread =
        Thread(
            {
              while (_isRunning.value && !socket.isClosed) {
                try {
                  val client = socket.accept()
                  client.tcpNoDelay = true
                  client.soTimeout = 10_000
                  activeClients.add(client)
                  Thread({ handleClient(client) }, "MjpegClient-${client.port}").apply {
                    isDaemon = true
                    start()
                  }
                } catch (_: SocketException) {
                  // Cerrado normalmente durante stop()
                  break
                } catch (_: Exception) {
                  if (!_isRunning.value) break
                }
              }
            },
            "MjpegAcceptThread",
        )
            .apply {
              isDaemon = true
              start()
            }

    return realPort
  }

  /** Detiene el servidor y cierra todas las conexiones activas. */
  @Synchronized
  fun stop() {
    _isRunning.value = false
    runCatching { serverSocket?.close() }
    serverSocket = null
    acceptThread = null
    activeClients.forEach { socket -> runCatching { socket.close() } }
    activeClients.clear()
    activeStreamCount.set(0)
    _clientCount.value = 0
    synchronized(frameLock) { frameLock.notifyAll() }
  }

  /** Publica el último JPEG. Los clientes lentos saltan frames intermedios para cero latencia. */
  fun publishFrame(jpegBytes: ByteArray) {
    val packet = FramePacket(frameSeq.incrementAndGet(), jpegBytes)
    latestFrame.set(packet)
    synchronized(frameLock) { frameLock.notifyAll() }
  }

  private fun handleClient(socket: Socket) {
    try {
      val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII))
      val requestLine = reader.readLine() ?: return
      // Consumir el resto de cabeceras HTTP hasta línea vacía
      while (true) {
        val header = reader.readLine() ?: break
        if (header.isEmpty()) break
      }

      val parts = requestLine.split(" ")
      val rawPath = parts.getOrNull(1) ?: "/"
      val path = rawPath.substringBefore('?')

      val out = BufferedOutputStream(socket.getOutputStream(), 16 * 1024)
      when (path) {
        "/", "/index.html" -> sendHtml(out)
        "/snapshot.jpg" -> sendSnapshot(out)
        "/stream" -> {
          socket.soTimeout = 0
          streamMjpeg(socket, out)
        }
        else -> sendNotFound(out)
      }
    } catch (_: Exception) {
      // Desconexión habitual del cliente (cerró pestaña, OBS, etc.)
    } finally {
      activeClients.remove(socket)
      runCatching { socket.close() }
    }
  }

  private fun sendHtml(out: BufferedOutputStream) {
    val headers =
        ("HTTP/1.1 200 OK\r\n" +
                "Content-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${INDEX_HTML.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n")
            .toByteArray(StandardCharsets.US_ASCII)
    out.write(headers)
    out.write(INDEX_HTML)
    out.flush()
  }

  private fun sendSnapshot(out: BufferedOutputStream) {
    lastSnapshotRequestMs.set(System.currentTimeMillis())
    val packet = latestFrame.get()
    if (packet == null) {
      val body = "Esperando señal de las gafas...".toByteArray(StandardCharsets.UTF_8)
      val headers =
          ("HTTP/1.1 503 Service Unavailable\r\n" +
                  "Content-Type: text/plain; charset=utf-8\r\n" +
                  "Content-Length: ${body.size}\r\n" +
                  "Cache-Control: no-store\r\n" +
                  "Connection: close\r\n\r\n")
              .toByteArray(StandardCharsets.US_ASCII)
      out.write(headers)
      out.write(body)
      out.flush()
      return
    }

    val headers =
        ("HTTP/1.1 200 OK\r\n" +
                "Content-Type: image/jpeg\r\n" +
                "Content-Length: ${packet.jpeg.size}\r\n" +
                "Cache-Control: no-store, no-cache\r\n" +
                "Connection: close\r\n\r\n")
            .toByteArray(StandardCharsets.US_ASCII)
    out.write(headers)
    out.write(packet.jpeg)
    out.flush()
  }

  private fun sendNotFound(out: BufferedOutputStream) {
    val body = "404 Not Found".toByteArray(StandardCharsets.UTF_8)
    val headers =
        ("HTTP/1.1 404 Not Found\r\n" +
                "Content-Type: text/plain; charset=utf-8\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Connection: close\r\n\r\n")
            .toByteArray(StandardCharsets.US_ASCII)
    out.write(headers)
    out.write(body)
    out.flush()
  }

  private fun streamMjpeg(socket: Socket, out: BufferedOutputStream) {
    val count = activeStreamCount.incrementAndGet()
    _clientCount.value = count
    // Detecta al instante cuando el cliente (navegador/OBS) cierra la conexión TCP
    val disconnectWatcher =
        Thread(
                {
                  try {
                    val input = socket.getInputStream()
                    while (!socket.isClosed && input.read() != -1) {
                      // Descartar bytes inesperados hasta recibir EOF
                    }
                  } catch (_: Exception) {
                    // Cierre de socket o error de lectura
                  } finally {
                    runCatching { socket.close() }
                    synchronized(frameLock) { frameLock.notifyAll() }
                  }
                },
                "MjpegEofWatcher-${socket.port}",
            )
            .apply {
              isDaemon = true
              start()
            }
    try {
      val streamHeader =
          ("HTTP/1.1 200 OK\r\n" +
                  "Content-Type: multipart/x-mixed-replace; boundary=$BOUNDARY\r\n" +
                  "Cache-Control: no-store, no-cache, must-revalidate, pre-check=0, post-check=0, max-age=0\r\n" +
                  "Pragma: no-cache\r\n" +
                  "Access-Control-Allow-Origin: *\r\n" +
                  "Connection: close\r\n\r\n")
              .toByteArray(StandardCharsets.US_ASCII)
      out.write(streamHeader)
      out.flush()

      var lastSentSeq = -1L
      while (_isRunning.value && !socket.isClosed) {
        val current = latestFrame.get()
        if (current != null && current.seq != lastSentSeq) {
          val partHeader =
              ("--$BOUNDARY\r\n" +
                      "Content-Type: image/jpeg\r\n" +
                      "Content-Length: ${current.jpeg.size}\r\n\r\n")
                  .toByteArray(StandardCharsets.US_ASCII)
          out.write(partHeader)
          out.write(current.jpeg)
          out.write("\r\n".toByteArray(StandardCharsets.US_ASCII))
          out.flush()
          lastSentSeq = current.seq
        } else {
          synchronized(frameLock) {
            if (_isRunning.value && !socket.isClosed && latestFrame.get()?.seq == lastSentSeq) {
              frameLock.wait(STREAM_WAIT_TIMEOUT_MS)
            }
          }
        }
      }
    } finally {
      disconnectWatcher.interrupt()
      _clientCount.value = activeStreamCount.decrementAndGet().coerceAtLeast(0)
    }
  }
}
