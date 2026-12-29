package com.raybandiscord.stream.stream

import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Utilidades de conversión de frames YUV I420 (YUV420P) entregados por Meta Wearables DAT
 * (`compressVideo = false`) hacia Bitmap (para vista previa/Discord Android) y NV21/JPEG
 * (para el servidor MJPEG Wi-Fi hacia OBS/Discord PC).
 *
 * Los métodos matemáticos (`i420ToArgbPixels`, `i420ToNv21`) son Kotlin puro para poder
 * probarse directamente en tests unitarios JVM.
 */
object VideoFrameConverter {

  /**
   * Extrae los bytes I420 de un [ByteBuffer] restaurando siempre su posición original.
   * Reutiliza [reuse] si tiene exactamente el tamaño esperado.
   */
  fun extractI420Bytes(buffer: ByteBuffer, expectedSize: Int, reuse: ByteArray? = null): ByteArray {
    val target = if (reuse != null && reuse.size == expectedSize) reuse else ByteArray(expectedSize)
    val originalPosition = buffer.position()
    val toCopy = minOf(buffer.remaining(), expectedSize)
    buffer.get(target, 0, toCopy)
    buffer.position(originalPosition)
    return target
  }

  /**
   * Convierte un frame planar I420 (`Y`, `U`, `V`) en un array de píxeles `ARGB_8888` usando
   * coeficientes enteros BT.601 (rápido y sin asignaciones).
   */
  fun i420ToArgbPixels(i420: ByteArray, width: Int, height: Int, outArgb: IntArray) {
    val frameSize = width * height
    val chromaWidth = width / 2
    val qFrameSize = chromaWidth * (height / 2)
    require(i420.size >= frameSize + qFrameSize * 2) {
      "Buffer I420 demasiado pequeño: ${i420.size} bytes para ${width}x${height}"
    }
    require(outArgb.size >= frameSize) {
      "Buffer ARGB demasiado pequeño: ${outArgb.size} píxeles para ${width}x${height}"
    }

    val uOffset = frameSize
    val vOffset = frameSize + qFrameSize

    for (y in 0 until height) {
      val rowOffset = y * width
      val uvRowOffset = (y shr 1) * chromaWidth
      for (x in 0 until width) {
        val uvIndex = uvRowOffset + (x shr 1)
        val yVal = (i420[rowOffset + x].toInt() and 0xFF) - 16
        val uVal = (i420[uOffset + uvIndex].toInt() and 0xFF) - 128
        val vVal = (i420[vOffset + uvIndex].toInt() and 0xFF) - 128

        val yClamped = if (yVal < 0) 0 else yVal
        val c = 298 * yClamped

        val r = (c + 409 * vVal + 128) shr 8
        val g = (c - 100 * uVal - 208 * vVal + 128) shr 8
        val b = (c + 516 * uVal + 128) shr 8

        val rC = r.coerceIn(0, 255)
        val gC = g.coerceIn(0, 255)
        val bC = b.coerceIn(0, 255)

        outArgb[rowOffset + x] = (0xFF shl 24) or (rC shl 16) or (gC shl 8) or bC
      }
    }
  }

  /**
   * Crea un [Bitmap] `ARGB_8888` a partir de un frame I420. Se devuelve un Bitmap nuevo por frame
   * para evitar tearing si Compose dibuja el anterior en paralelo.
   */
  fun i420ToBitmap(i420: ByteArray, width: Int, height: Int, scratchArgb: IntArray): Bitmap {
    i420ToArgbPixels(i420, width, height, scratchArgb)
    return Bitmap.createBitmap(scratchArgb, width, height, Bitmap.Config.ARGB_8888)
  }

  /**
   * Convierte un frame planar I420 (`YYYY..UU..VV..`) en semi-planar NV21 (`YYYY..VUVU..`).
   */
  fun i420ToNv21(i420: ByteArray, width: Int, height: Int, outNv21: ByteArray) {
    val frameSize = width * height
    val qFrameSize = (width / 2) * (height / 2)
    require(i420.size >= frameSize + qFrameSize * 2) {
      "Buffer I420 demasiado pequeño: ${i420.size} bytes para ${width}x${height}"
    }
    require(outNv21.size >= frameSize + qFrameSize * 2) {
      "Buffer NV21 demasiado pequeño: ${outNv21.size} bytes para ${width}x${height}"
    }

    // Copiar plano Y intacto
    System.arraycopy(i420, 0, outNv21, 0, frameSize)

    // Intercalar planos V y U (NV21 espera primero V y luego U)
    val uStart = frameSize
    val vStart = frameSize + qFrameSize
    var dst = frameSize
    for (i in 0 until qFrameSize) {
      outNv21[dst++] = i420[vStart + i]
      outNv21[dst++] = i420[uStart + i]
    }
  }

  /**
   * Convierte un frame planar I420 (`YYYY..UU..VV..`) en semi-planar NV12 (`YYYY..UVUV..`) para
   * codificadores H.264 hardware que solicitan `COLOR_FormatYUV420SemiPlanar`.
   */
  fun i420ToNv12(i420: ByteArray, width: Int, height: Int, outNv12: ByteArray) {
    val frameSize = width * height
    val qFrameSize = (width / 2) * (height / 2)
    require(i420.size >= frameSize + qFrameSize * 2) {
      "Buffer I420 demasiado pequeño: ${i420.size} bytes para ${width}x${height}"
    }
    require(outNv12.size >= frameSize + qFrameSize * 2) {
      "Buffer NV12 demasiado pequeño: ${outNv12.size} bytes para ${width}x${height}"
    }

    System.arraycopy(i420, 0, outNv12, 0, frameSize)
    val uStart = frameSize
    val vStart = frameSize + qFrameSize
    var dst = frameSize
    for (i in 0 until qFrameSize) {
      outNv12[dst++] = i420[uStart + i]
      outNv12[dst++] = i420[vStart + i]
    }
  }

  data class I420Frame(val data: ByteArray, val width: Int, val height: Int)

  /**
   * Rota un frame I420 (0°, 90°, 180°, 270°) y garantiza dimensiones pares exigidas por H.264.
   */
  fun transformI420ForEncoder(
      src: ByteArray,
      srcWidth: Int,
      srcHeight: Int,
      rotationDegrees: Int,
      mirrored: Boolean = false,
  ): I420Frame {
    val evenW = srcWidth and 1.inv()
    val evenH = srcHeight and 1.inv()
    if (evenW <= 0 || evenH <= 0) return I420Frame(src, srcWidth, srcHeight)

    val normRot = ((rotationDegrees % 360) + 360) % 360
    if (normRot == 0 && !mirrored && evenW == srcWidth && evenH == srcHeight) {
      return I420Frame(src, srcWidth, srcHeight)
    }

    val dstW = if (normRot == 90 || normRot == 270) evenH else evenW
    val dstH = if (normRot == 90 || normRot == 270) evenW else evenH
    val outSize = dstW * dstH + (dstW / 2) * (dstH / 2) * 2
    val dst = ByteArray(outSize)

    val srcYSize = srcWidth * srcHeight
    val srcChromaW = srcWidth / 2
    val srcQSize = srcChromaW * (srcHeight / 2)
    val dstYSize = dstW * dstH
    val dstChromaW = dstW / 2
    val dstQSize = dstChromaW * (dstH / 2)

    for (dy in 0 until dstH) {
      for (dx in 0 until dstW) {
        val mx = if (mirrored) (dstW - 1 - dx) else dx
        val (sx, sy) =
            when (normRot) {
              90 -> dy to (evenH - 1 - mx)
              180 -> (evenW - 1 - mx) to (evenH - 1 - dy)
              270 -> (evenW - 1 - dy) to mx
              else -> mx to dy
            }
        dst[dy * dstW + dx] = src[sy * srcWidth + sx]
        if ((dx and 1) == 0 && (dy and 1) == 0) {
          val scx = sx shr 1
          val scy = sy shr 1
          val dcx = dx shr 1
          val dcy = dy shr 1
          val sIdx = scy * srcChromaW + scx
          val dIdx = dcy * dstChromaW + dcx
          dst[dstYSize + dIdx] = src[srcYSize + sIdx]
          dst[dstYSize + dstQSize + dIdx] = src[srcYSize + srcQSize + sIdx]
        }
      }
    }
    return I420Frame(dst, dstW, dstH)
  }

  /**
   * Comprime un buffer NV21 a JPEG usando [YuvImage] de Android.
   */
  fun nv21ToJpeg(
      nv21: ByteArray,
      width: Int,
      height: Int,
      quality: Int = 75,
      outputStream: ByteArrayOutputStream = ByteArrayOutputStream(32 * 1024),
  ): ByteArray {
    outputStream.reset()
    val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
    yuvImage.compressToJpeg(Rect(0, 0, width, height), quality.coerceIn(10, 100), outputStream)
    return outputStream.toByteArray()
  }
}
