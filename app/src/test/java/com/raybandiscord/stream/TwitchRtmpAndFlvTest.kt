package com.raybandiscord.stream

import com.raybandiscord.stream.twitch.Amf0
import com.raybandiscord.stream.twitch.FlvMuxer
import com.raybandiscord.stream.twitch.RtmpClient
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TwitchRtmpAndFlvTest {

  @Test
  fun `AMF0 codifica y decodifica objetos, numeros, cadenas y ECMAArray`() {
    val encoded =
        Amf0.encodeAll(
            "connect",
            1.0,
            linkedMapOf("app" to "app", "fpad" to false, "audioCodecs" to 3575.0),
            null,
            Amf0.EcmaArray(linkedMapOf("width" to 504.0, "height" to 896.0)),
        )
    val decoded = Amf0.decodeAll(encoded)
    assertEquals(5, decoded.size)
    assertEquals("connect", decoded[0])
    assertEquals(1.0, decoded[1])
    val obj = decoded[2] as Map<*, *>
    assertEquals("app", obj["app"])
    assertEquals(false, obj["fpad"])
    assertEquals(null, decoded[3])
    val ecma = decoded[4] as Map<*, *>
    assertEquals(504.0, ecma["width"])
    assertEquals(896.0, ecma["height"])
  }

  @Test
  fun `FlvMuxer extrae SPS y PPS de Annex-B y construye AVC Sequence Header y NALU AVCC`() {
    val sps = byteArrayOf(0x67, 0x42, 0xC0.toByte(), 0x1F, 0xDA.toByte(), 0x01)
    val pps = byteArrayOf(0x68, 0xCE.toByte(), 0x3C, 0x80.toByte())
    val csd =
        byteArrayOf(0, 0, 0, 1) + sps + byteArrayOf(0, 0, 0, 1) + pps

    val extracted = FlvMuxer.extractSpsPps(csd)
    assertNotNull(extracted)
    assertArrayEquals(sps, extracted!!.sps)
    assertArrayEquals(pps, extracted.pps)

    val seqHeader = FlvMuxer.buildAvcSequenceHeader(extracted.sps, extracted.pps)
    assertEquals(0x17, seqHeader[0].toInt() and 0xFF)
    assertEquals(0x00, seqHeader[1].toInt() and 0xFF)

    val idrSlice = byteArrayOf(0x65, 0x11, 0x22, 0x33, 0x44)
    val annexBKeyframe = byteArrayOf(0, 0, 0, 1) + sps + byteArrayOf(0, 0, 1) + idrSlice
    val pair = FlvMuxer.buildAvcNaluPayload(annexBKeyframe)
    assertNotNull(pair)
    assertTrue(pair!!.second)
    val avcc = pair.first
    assertEquals(0x17, avcc[0].toInt() and 0xFF)
    assertEquals(0x01, avcc[1].toInt() and 0xFF)
    assertEquals(idrSlice.size, avcc[8].toInt() and 0xFF)
  }

  @Test
  fun `FlvMuxer genera AAC Sequence Header y retira cabecera ADTS si aparece`() {
    val asc = FlvMuxer.buildDefaultAacSpecificConfig(44_100, 1)
    assertArrayEquals(byteArrayOf(0x12, 0x08), asc)
    val aacHeader = FlvMuxer.buildAacSequenceHeader(asc)
    assertArrayEquals(byteArrayOf(0xAF.toByte(), 0x00, 0x12, 0x08), aacHeader)

    val adtsPlusRaw =
        byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(),
            0x50,
            0x40,
            0x01,
            0x3F,
            0xFC.toByte(),
            0xAA.toByte(),
            0xBB.toByte(),
        )
    val stripped = FlvMuxer.buildAacRawPayload(adtsPlusRaw)
    assertArrayEquals(byteArrayOf(0xAF.toByte(), 0x01, 0xAA.toByte(), 0xBB.toByte()), stripped)
  }

  @Test
  fun `RtmpClient completa handshake, autenticacion y envio de video y audio contra servidor local`() {
    val serverSocket = ServerSocket(0)
    val port = serverSocket.localPort
    val receivedCommands = mutableListOf<String>()
    val receivedVideo = AtomicReference<ByteArray>()
    val receivedAudio = AtomicReference<ByteArray>()
    val doneLatch = CountDownLatch(1)

    val serverThread =
        thread(start = true) {
          serverSocket.use { srv ->
            srv.accept().use { sock ->
              sock.soTimeout = 5_000
              val din = DataInputStream(sock.getInputStream())
              val dout = DataOutputStream(sock.getOutputStream())

              // Handshake RTMP 1.0
              val c0 = din.readUnsignedByte()
              assertEquals(3, c0)
              val c1 = ByteArray(1536)
              din.readFully(c1)

              dout.writeByte(3)
              val s1 = ByteArray(1536) { 0x42 }
              dout.write(s1)
              dout.write(c1)
              dout.flush()

              val c2 = ByteArray(1536)
              din.readFully(c2)

              var clientChunkSize = 128

              fun writeServerCmd(streamId: Int, payload: ByteArray) {
                dout.writeByte(3) // fmt=0, csid=3
                dout.writeByte(0)
                dout.writeByte(0)
                dout.writeByte(0)
                dout.writeByte((payload.size ushr 16) and 0xFF)
                dout.writeByte((payload.size ushr 8) and 0xFF)
                dout.writeByte(payload.size and 0xFF)
                dout.writeByte(20) // AMF0 command
                dout.writeByte(streamId and 0xFF)
                dout.writeByte(0)
                dout.writeByte(0)
                dout.writeByte(0)
                var off = 0
                while (off < payload.size) {
                  if (off > 0) dout.writeByte(0xC0 or 3)
                  val n = minOf(128, payload.size - off)
                  dout.write(payload, off, n)
                  off += n
                }
                dout.flush()
              }

              while (receivedVideo.get() == null || receivedAudio.get() == null) {
                val b0 = din.readUnsignedByte()
                val fmt = (b0 ushr 6) and 0x03
                assertEquals(0, fmt)
                din.skipBytes(3) // ts
                val len =
                    (din.readUnsignedByte() shl 16) or
                        (din.readUnsignedByte() shl 8) or
                        din.readUnsignedByte()
                val typeId = din.readUnsignedByte()
                din.skipBytes(4) // streamId LE

                val buf = ByteArray(len)
                var off = 0
                while (off < len) {
                  if (off > 0) {
                    din.readUnsignedByte() // fmt=3 header
                  }
                  val n = minOf(clientChunkSize, len - off)
                  din.readFully(buf, off, n)
                  off += n
                }

                when (typeId) {
                  1 -> {
                    clientChunkSize =
                        ((buf[0].toInt() and 0x7F) shl 24) or
                            ((buf[1].toInt() and 0xFF) shl 16) or
                            ((buf[2].toInt() and 0xFF) shl 8) or
                            (buf[3].toInt() and 0xFF)
                  }
                  20 -> {
                    val args = Amf0.decodeAll(buf)
                    val cmd = args[0] as String
                    receivedCommands.add(cmd)
                    when (cmd) {
                      "connect" -> {
                        writeServerCmd(
                            0,
                            Amf0.encodeAll(
                                "_result",
                                1.0,
                                mapOf("fmsVer" to "FMS/3,5"),
                                mapOf("code" to "NetConnection.Connect.Success"),
                            ),
                        )
                      }
                      "createStream" -> {
                        writeServerCmd(0, Amf0.encodeAll("_result", 4.0, null, 1.0))
                      }
                      "publish" -> {
                        writeServerCmd(
                            1,
                            Amf0.encodeAll(
                                "onStatus",
                                0.0,
                                null,
                                mapOf(
                                    "level" to "status",
                                    "code" to "NetStream.Publish.Start",
                                    "description" to "Published",
                                ),
                            ),
                        )
                      }
                    }
                  }
                  8 -> receivedAudio.set(buf)
                  9 -> receivedVideo.set(buf)
                }
              }
              doneLatch.countDown()
            }
          }
        }

    RtmpClient().use { client ->
      client.connectAndPublish("rtmp://127.0.0.1:$port/app", "live_test_key_123")
      assertTrue(client.isConnected)
      client.sendMetadata(FlvMuxer.buildOnMetaDataPayload(504, 896, 24, 2200, 128))
      client.sendAudio(byteArrayOf(0xAF.toByte(), 0x00, 0x12, 0x08), 0L)
      client.sendVideo(byteArrayOf(0x17, 0x01, 0, 0, 0, 0, 0, 0, 2, 0x65, 0x01), 40L)
      assertTrue(doneLatch.await(4, TimeUnit.SECONDS))
    }
    serverThread.join(2_000)

    assertTrue(receivedCommands.containsAll(listOf("connect", "createStream", "publish")))
    assertNotNull(receivedAudio.get())
    assertNotNull(receivedVideo.get())
  }

  @Test
  fun rtmpClient_eofAfterPublish_throwsClearRejectionMessage() {
    val server = ServerSocket(0)
    val port = server.localPort
    val serverThread =
        thread(isDaemon = true) {
          server.use { ss ->
            ss.accept().use { sock ->
              val din = DataInputStream(sock.getInputStream())
              val dout = DataOutputStream(sock.getOutputStream())
              val c0 = din.readUnsignedByte()
              assertEquals(3, c0)
              val c1 = ByteArray(1536)
              din.readFully(c1)
              dout.writeByte(3)
              dout.write(ByteArray(1536))
              dout.write(c1)
              dout.flush()
              val c2 = ByteArray(1536)
              din.readFully(c2)

              var inChunkSize = 128
              fun writeServerCmd(streamId: Int, payload: ByteArray) {
                dout.writeByte(3)
                dout.writeByte(0)
                dout.writeByte(0)
                dout.writeByte(0)
                dout.writeByte((payload.size ushr 16) and 0xFF)
                dout.writeByte((payload.size ushr 8) and 0xFF)
                dout.writeByte(payload.size and 0xFF)
                dout.writeByte(20)
                dout.writeByte(streamId and 0xFF)
                dout.writeByte((streamId ushr 8) and 0xFF)
                dout.writeByte((streamId ushr 16) and 0xFF)
                dout.writeByte((streamId ushr 24) and 0xFF)
                dout.write(payload)
                dout.flush()
              }

              while (true) {
                val first = din.readUnsignedByte()
                val fmt = (first ushr 6) and 0x03
                assertEquals(0, fmt)
                din.skipBytes(3)
                val len = (din.readUnsignedByte() shl 16) or (din.readUnsignedByte() shl 8) or din.readUnsignedByte()
                val typeId = din.readUnsignedByte()
                din.skipBytes(4)
                val buf = ByteArray(len)
                var read = 0
                while (read < len) {
                  if (read > 0) din.readUnsignedByte()
                  val take = minOf(inChunkSize, len - read)
                  din.readFully(buf, read, take)
                  read += take
                }
                if (typeId == 1 && len >= 4) {
                  inChunkSize =
                      ((buf[0].toInt() and 0x7F) shl 24) or
                          ((buf[1].toInt() and 0xFF) shl 16) or
                          ((buf[2].toInt() and 0xFF) shl 8) or
                          (buf[3].toInt() and 0xFF)
                } else if (typeId == 20) {
                  val cmd = Amf0.decodeAll(buf).firstOrNull() as? String
                  when (cmd) {
                    "connect" ->
                        writeServerCmd(
                            0,
                            Amf0.encodeAll(
                                "_result",
                                1.0,
                                mapOf("fmsVer" to "FMS/3,5"),
                                mapOf("code" to "NetConnection.Connect.Success"),
                            ),
                        )
                    "createStream" -> writeServerCmd(0, Amf0.encodeAll("_result", 4.0, null, 1.0))
                    "publish" -> {
                      // Simula el comportamiento real de Twitch cuando rechaza la clave: cierra sin texto.
                      break
                    }
                  }
                }
              }
            }
          }
        }

    var caught: Exception? = null
    try {
      RtmpClient().use { client ->
        client.connectAndPublish("rtmp://127.0.0.1:$port/app", "live_bad_key")
      }
    } catch (e: Exception) {
      caught = e
    }
    serverThread.join(2_000)

    assertNotNull(caught)
    assertTrue(
        "Se esperaba mensaje claro de rechazo, llegó: ${caught?.message}",
        caught?.message?.contains("rechazó", ignoreCase = true) == true,
    )
  }
}
