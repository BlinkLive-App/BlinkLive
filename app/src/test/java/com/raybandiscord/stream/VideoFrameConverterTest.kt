package com.raybandiscord.stream

import com.raybandiscord.stream.stream.VideoFrameConverter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFrameConverterTest {

  @Test
  fun i420ToNv21_copiesYPlaneAndInterleavesVU() {
    val width = 4
    val height = 2
    // Frame 4x2: 8 bytes Y + 2 bytes U + 2 bytes V = 12 bytes
    val i420 =
        byteArrayOf(
            // Y (8)
            10, 20, 30, 40,
            50, 60, 70, 80,
            // U (2)
            100.toByte(), 110.toByte(),
            // V (2)
            200.toByte(), 210.toByte(),
        )
    val nv21 = ByteArray(i420.size)

    VideoFrameConverter.i420ToNv21(i420, width, height, nv21)

    val expected =
        byteArrayOf(
            // Y intacto
            10, 20, 30, 40,
            50, 60, 70, 80,
            // Intercalado V, U
            200.toByte(), 100.toByte(),
            210.toByte(), 110.toByte(),
        )
    assertArrayEquals(expected, nv21)
  }

  @Test
  fun i420ToArgbPixels_convertsBlackAndWhiteCorrectly() {
    val width = 2
    val height = 2
    val frameSize = width * height
    val argb = IntArray(frameSize)

    // Negro BT.601: Y=16, U=128, V=128
    val black = byteArrayOf(16, 16, 16, 16, 128.toByte(), 128.toByte())
    VideoFrameConverter.i420ToArgbPixels(black, width, height, argb)
    for (pixel in argb) {
      val a = (pixel ushr 24) and 0xFF
      val r = (pixel ushr 16) and 0xFF
      val g = (pixel ushr 8) and 0xFF
      val b = pixel and 0xFF
      assertEquals(255, a)
      assertTrue("Expected near-black R, got $r", r <= 2)
      assertTrue("Expected near-black G, got $g", g <= 2)
      assertTrue("Expected near-black B, got $b", b <= 2)
    }

    // Blanco BT.601: Y=235, U=128, V=128
    val white =
        byteArrayOf(
            235.toByte(), 235.toByte(), 235.toByte(), 235.toByte(),
            128.toByte(), 128.toByte(),
        )
    VideoFrameConverter.i420ToArgbPixels(white, width, height, argb)
    for (pixel in argb) {
      val a = (pixel ushr 24) and 0xFF
      val r = (pixel ushr 16) and 0xFF
      val g = (pixel ushr 8) and 0xFF
      val b = pixel and 0xFF
      assertEquals(255, a)
      assertTrue("Expected near-white R, got $r", r >= 253)
      assertTrue("Expected near-white G, got $g", g >= 253)
      assertTrue("Expected near-white B, got $b", b >= 253)
    }
  }

  @Test
  fun i420ToArgbPixels_reddishToneHasDominantRedChannel() {
    val width = 2
    val height = 2
    val argb = IntArray(width * height)
    // Alto V (>128) y bajo U (<128) produce rojo dominante
    val reddish =
        byteArrayOf(
            81, 81, 81, 81,
            90.toByte(),
            240.toByte(),
        )
    VideoFrameConverter.i420ToArgbPixels(reddish, width, height, argb)
    val r = (argb[0] ushr 16) and 0xFF
    val g = (argb[0] ushr 8) and 0xFF
    val b = argb[0] and 0xFF
    assertTrue("Expected red ($r) > green ($g) and blue ($b)", r > g && r > b)
  }

  @Test
  fun i420ToNv12_copiesYPlaneAndInterleavesUV() {
    val width = 4
    val height = 2
    val i420 =
        byteArrayOf(
            10, 20, 30, 40,
            50, 60, 70, 80,
            100.toByte(), 110.toByte(),
            200.toByte(), 210.toByte(),
        )
    val nv12 = ByteArray(i420.size)
    VideoFrameConverter.i420ToNv12(i420, width, height, nv12)

    val expected =
        byteArrayOf(
            10, 20, 30, 40,
            50, 60, 70, 80,
            100.toByte(), 200.toByte(),
            110.toByte(), 210.toByte(),
        )
    assertArrayEquals(expected, nv12)
  }

  @Test
  fun transformI420ForEncoder_rotates90AndEnforcesEvenDimensions() {
    // Frame 4x2 rotado 90° debe pasar a ser 2x4 con dimensiones pares
    val i420 =
        byteArrayOf(
            1, 2, 3, 4,
            5, 6, 7, 8,
            100.toByte(), 110.toByte(),
            200.toByte(), 210.toByte(),
        )
    val rotated = VideoFrameConverter.transformI420ForEncoder(i420, 4, 2, rotationDegrees = 90)
    assertEquals(2, rotated.width)
    assertEquals(4, rotated.height)
    assertEquals(2 * 4 + 1 * 2 * 2, rotated.data.size)
  }
}
