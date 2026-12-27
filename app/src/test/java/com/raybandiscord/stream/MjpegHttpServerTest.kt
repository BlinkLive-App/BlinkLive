package com.raybandiscord.stream

import com.raybandiscord.stream.stream.MjpegHttpServer
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MjpegHttpServerTest {

  private val server = MjpegHttpServer()

  @After
  fun tearDown() {
    server.stop()
  }

  @Test
  fun indexReturnsHtmlPointingToStream() {
    val port = server.start(0)
    val conn = URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection
    conn.connectTimeout = 2000
    conn.readTimeout = 2000
    assertEquals(200, conn.responseCode)
    val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
    assertTrue(body.contains("/stream"))
    conn.disconnect()
  }

  @Test
  fun snapshotReturns503BeforeFrameAnd200WithExactBytesAfter() {
    val port = server.start(0)

    val beforeConn = URL("http://127.0.0.1:$port/snapshot.jpg").openConnection() as HttpURLConnection
    beforeConn.connectTimeout = 2000
    beforeConn.readTimeout = 2000
    assertEquals(503, beforeConn.responseCode)
    beforeConn.disconnect()

    val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x11, 0x22, 0xFF.toByte(), 0xD9.toByte())
    server.publishFrame(fakeJpeg)

    val afterConn = URL("http://127.0.0.1:$port/snapshot.jpg").openConnection() as HttpURLConnection
    afterConn.connectTimeout = 2000
    afterConn.readTimeout = 2000
    assertEquals(200, afterConn.responseCode)
    assertEquals("image/jpeg", afterConn.contentType)
    val received = afterConn.inputStream.readBytes()
    assertArrayEquals(fakeJpeg, received)
    afterConn.disconnect()
  }

  @Test
  fun streamDeliversMultipartFramesAndTracksClientCount() {
    val port = server.start(0)
    val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x33, 0x44, 0xFF.toByte(), 0xD9.toByte())

    Socket("127.0.0.1", port).use { socket ->
      socket.soTimeout = 3000
      val out = socket.getOutputStream()
      out.write("GET /stream HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
      out.flush()

      val input = socket.getInputStream()
      val headerBuf = ByteArrayOutputStream()
      while (headerBuf.size() < 4096) {
        val b = input.read()
        if (b == -1) break
        headerBuf.write(b)
        val s = headerBuf.toString(StandardCharsets.US_ASCII.name())
        if (s.endsWith("\r\n\r\n")) break
      }
      val headers = headerBuf.toString(StandardCharsets.US_ASCII.name())
      assertTrue("Expected 200 OK header, got: $headers", headers.contains("200 OK"))
      assertTrue(
          "Expected multipart header, got: $headers",
          headers.contains("multipart/x-mixed-replace; boundary=frame"),
      )
      assertEquals(1, server.clientCount.value)

      server.publishFrame(fakeJpeg)

      // Leer parte MJPEG hasta incluir los bytes del JPEG
      val partBuf = ByteArrayOutputStream()
      val expectedLength = "--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${fakeJpeg.size}\r\n\r\n".length + fakeJpeg.size + 2
      while (partBuf.size() < expectedLength) {
        val b = input.read()
        if (b == -1) break
        partBuf.write(b)
      }
      val partText = partBuf.toString(StandardCharsets.ISO_8859_1.name())
      assertTrue("Expected --frame boundary", partText.contains("--frame"))
      assertTrue("Expected Content-Type: image/jpeg", partText.contains("Content-Type: image/jpeg"))
    }

    // Dar un instante al hilo servidor para detectar el cierre del socket
    val deadline = System.currentTimeMillis() + 2000L
    while (server.clientCount.value != 0 && System.currentTimeMillis() < deadline) {
      Thread.sleep(25L)
    }
    assertEquals(0, server.clientCount.value)
  }
}
