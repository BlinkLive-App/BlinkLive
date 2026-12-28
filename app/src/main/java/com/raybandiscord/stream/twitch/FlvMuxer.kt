package com.raybandiscord.stream.twitch

import java.io.ByteArrayOutputStream

/**
 * Empaquetador FLV en memoria para vídeo H.264 (AVC Annex-B → AVCC) y audio AAC-LC compatible con
 * servidores de ingesta RTMP/RTMPS (Twitch, YouTube, Kick).
 */
object FlvMuxer {

  data class SpsPps(val sps: ByteArray, val pps: ByteArray)

  /** Divide un flujo H.264 Annex-B (`00 00 00 01` o `00 00 01`) en sus unidades NAL individuales. */
  fun splitAnnexBNalus(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): List<ByteArray> {
    val end = offset + length
    if (length <= 3 || end > data.size) return emptyList()

    val starts = mutableListOf<Pair<Int, Int>>() // (inicioCódigo, inicioDatosNal)
    var i = offset
    while (i <= end - 3) {
      if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
        if (i + 3 < end && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()) {
          starts.add(i to (i + 4))
          i += 4
          continue
        } else if (data[i + 2] == 1.toByte()) {
          starts.add(i to (i + 3))
          i += 3
          continue
        }
      }
      i++
    }

    if (starts.isEmpty()) return emptyList()

    val nalus = ArrayList<ByteArray>(starts.size)
    for (idx in starts.indices) {
      val nalStart = starts[idx].second
      val nalEnd = if (idx + 1 < starts.size) starts[idx + 1].first else end
      if (nalEnd > nalStart) {
        nalus.add(data.copyOfRange(nalStart, nalEnd))
      }
    }
    return nalus
  }

  /** Extrae SPS (NAL tipo 7) y PPS (NAL tipo 8) desde buffers CSD o Annex-B. */
  fun extractSpsPps(csd0: ByteArray, csd1: ByteArray? = null): SpsPps? {
    val allNalus = ArrayList<ByteArray>(4)
    allNalus.addAll(splitAnnexBNalus(csd0))
    if (csd1 != null) {
      allNalus.addAll(splitAnnexBNalus(csd1))
    }
    var sps: ByteArray? = null
    var pps: ByteArray? = null
    for (nal in allNalus) {
      if (nal.isEmpty()) continue
      when (nal[0].toInt() and 0x1F) {
        7 -> if (sps == null && nal.size >= 4) sps = nal
        8 -> if (pps == null) pps = nal
      }
    }
    return if (sps != null && pps != null) SpsPps(sps, pps) else null
  }

  /**
   * Construye la cabecera FLV AVC Sequence Header (`0x17 0x00 ... + AVCDecoderConfigurationRecord`).
   */
  fun buildAvcSequenceHeader(sps: ByteArray, pps: ByteArray): ByteArray {
    require(sps.size >= 4) { "SPS inválido: longitud ${sps.size}" }
    require(pps.isNotEmpty()) { "PPS vacío" }

    val out = ByteArrayOutputStream(16 + sps.size + pps.size)
    // FLV VideoTagHeader: Keyframe (1) | AVC (7) -> 0x17, AVCPacketType = 0 (seq header), CTS = 0
    out.write(0x17)
    out.write(0x00)
    out.write(0x00)
    out.write(0x00)
    out.write(0x00)

    // AVCDecoderConfigurationRecord (ISO/IEC 14496-15)
    out.write(0x01) // configurationVersion
    out.write(sps[1].toInt() and 0xFF) // AVCProfileIndication
    out.write(sps[2].toInt() and 0xFF) // profile_compatibility
    out.write(sps[3].toInt() and 0xFF) // AVCLevelIndication
    out.write(0xFF) // 6 bits reserved (111111) + lengthSizeMinusOne (3 -> 4 bytes)
    out.write(0xE1) // 3 bits reserved (111) + numOfSequenceParameterSets (1)
    out.write((sps.size ushr 8) and 0xFF)
    out.write(sps.size and 0xFF)
    out.write(sps)
    out.write(0x01) // numOfPictureParameterSets (1)
    out.write((pps.size ushr 8) and 0xFF)
    out.write(pps.size and 0xFF)
    out.write(pps)
    return out.toByteArray()
  }

  /**
   * Convierte un frame H.264 Annex-B en carga de vídeo FLV AVCC (`0x17/0x27 0x01 ...`).
   * Devuelve `null` si el buffer solo contenía SPS/PPS/AUD sin datos de imagen.
   */
  fun buildAvcNaluPayload(annexB: ByteArray, forceKeyframe: Boolean = false): Pair<ByteArray, Boolean>? {
    val nalus = splitAnnexBNalus(annexB)
    val frameNalus = ArrayList<ByteArray>(nalus.size.coerceAtLeast(1))
    var isKeyframe = forceKeyframe

    if (nalus.isEmpty()) {
      // Algunos codificadores entregan un único NALU sin start-code
      if (annexB.isEmpty()) return null
      val type = annexB[0].toInt() and 0x1F
      if (type == 7 || type == 8 || type == 9) return null
      if (type == 5) isKeyframe = true
      frameNalus.add(annexB)
    } else {
      for (nal in nalus) {
        if (nal.isEmpty()) continue
        when (nal[0].toInt() and 0x1F) {
          7, 8, 9 -> continue // SPS, PPS y AUD no van como slices de vídeo
          5 -> {
            isKeyframe = true
            frameNalus.add(nal)
          }
          else -> frameNalus.add(nal)
        }
      }
    }

    if (frameNalus.isEmpty()) return null

    val totalBytes = 5 + frameNalus.sumOf { 4 + it.size }
    val out = ByteArrayOutputStream(totalBytes)
    out.write(if (isKeyframe) 0x17 else 0x27)
    out.write(0x01) // AVC NALU
    out.write(0x00) // CompositionTime offset = 0 (Baseline/sin B-frames)
    out.write(0x00)
    out.write(0x00)

    for (nal in frameNalus) {
      val len = nal.size
      out.write((len ushr 24) and 0xFF)
      out.write((len ushr 16) and 0xFF)
      out.write((len ushr 8) and 0xFF)
      out.write(len and 0xFF)
      out.write(nal)
    }
    return out.toByteArray() to isKeyframe
  }

  /**
   * Construye el AudioSpecificConfig de 2 bytes para AAC-LC (por defecto 44100 Hz Mono = `0x12 0x08`).
   */
  fun buildDefaultAacSpecificConfig(sampleRateHz: Int = 44_100, channels: Int = 1): ByteArray {
    val freqIdx =
        when (sampleRateHz) {
          96_000 -> 0
          88_200 -> 1
          64_000 -> 2
          48_000 -> 3
          44_100 -> 4
          32_000 -> 5
          24_000 -> 6
          22_050 -> 7
          16_000 -> 8
          else -> 4
        }
    val audioObjectType = 2 // AAC-LC
    val ch = channels.coerceIn(1, 2)
    val b0 = ((audioObjectType shl 3) or (freqIdx ushr 1)) and 0xFF
    val b1 = (((freqIdx and 0x01) shl 7) or (ch shl 3)) and 0xFF
    return byteArrayOf(b0.toByte(), b1.toByte())
  }

  /** Cabecera FLV AAC Sequence Header (`0xAF 0x00` + `AudioSpecificConfig`). */
  fun buildAacSequenceHeader(audioSpecificConfig: ByteArray): ByteArray {
    val out = ByteArray(2 + audioSpecificConfig.size)
    // SoundFormat=10 (AAC), SoundRate=3 (44kHz), SoundSize=1 (16-bit), SoundType=1 (AAC always 1 in FLV tag)
    out[0] = 0xAF.toByte()
    out[1] = 0x00
    System.arraycopy(audioSpecificConfig, 0, out, 2, audioSpecificConfig.size)
    return out
  }

  /** Carga FLV de frame de audio AAC crudo (`0xAF 0x01` + raw AAC, eliminando ADTS si existiera). */
  fun buildAacRawPayload(aacFrame: ByteArray, offset: Int = 0, length: Int = aacFrame.size - offset): ByteArray? {
    if (length <= 0 || offset + length > aacFrame.size) return null
    var start = offset
    var len = length
    // Si algún fabricante añade cabecera ADTS (0xFFF...), la retiramos antes de muxear en FLV
    if (len > 7 && (aacFrame[start].toInt() and 0xFF) == 0xFF && (aacFrame[start + 1].toInt() and 0xF0) == 0xF0) {
      val protectionAbsent = aacFrame[start + 1].toInt() and 0x01
      val adtsLen = if (protectionAbsent == 1) 7 else 9
      if (len <= adtsLen) return null
      start += adtsLen
      len -= adtsLen
    }
    val out = ByteArray(2 + len)
    out[0] = 0xAF.toByte()
    out[1] = 0x01
    System.arraycopy(aacFrame, start, out, 2, len)
    return out
  }

  /** Construye el mensaje AMF0 `@setDataFrame` / `onMetaData` para anunciar pista de vídeo y audio. */
  fun buildOnMetaDataPayload(
      width: Int,
      height: Int,
      fps: Int,
      videoBitrateKbps: Int,
      audioBitrateKbps: Int,
      sampleRateHz: Int = 44_100,
      stereo: Boolean = false,
  ): ByteArray {
    val meta =
        linkedMapOf<String, Any?>(
            "width" to width.toDouble(),
            "height" to height.toDouble(),
            "videodatarate" to videoBitrateKbps.toDouble(),
            "framerate" to fps.toDouble(),
            "videocodecid" to 7.0, // AVC (H.264)
            "audiodatarate" to audioBitrateKbps.toDouble(),
            "audiosamplerate" to sampleRateHz.toDouble(),
            "audiosamplesize" to 16.0,
            "stereo" to stereo,
            "audiocodecid" to 10.0, // AAC
            "encoder" to "BlinkLive Android",
        )
    return Amf0.encodeAll("@setDataFrame", "onMetaData", Amf0.EcmaArray(meta))
  }
}
