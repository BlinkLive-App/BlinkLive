package com.raybandiscord.stream.twitch

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import com.raybandiscord.stream.stream.AutoReconnectPolicy
import com.raybandiscord.stream.stream.VideoFrameConverter
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class TwitchPublishStatus {
  IDLE,
  CONNECTING,
  LIVE,
  RECONNECTING,
  ERROR,
}

data class TwitchLiveState(
    val status: TwitchPublishStatus = TwitchPublishStatus.IDLE,
    val reconnectAttempt: Int = 0,
    val isMicMuted: Boolean = false,
    val usingBluetoothMic: Boolean = false,
    val liveSeconds: Long = 0L,
    val errorMessage: String? = null,
) {
  val isActiveOrConnecting: Boolean
    get() =
        status == TwitchPublishStatus.CONNECTING ||
            status == TwitchPublishStatus.LIVE ||
            status == TwitchPublishStatus.RECONNECTING
}

/**
 * Motor de emisión directa RTMP/RTMPS (Twitch, YouTube, Kick) desde el móvil sin PC:
 * - Codificación H.264 por hardware (`MediaCodec` con soporte multi-stride vía `getInputImage`)
 * - Audio AAC-LC (`AudioRecord` + micrófono Bluetooth de las gafas con fallback al móvil)
 * - Repetidor de fotograma keep-alive (10 FPS) si las gafas pausan un instante
 * - Reconexión automática en segundo plano si cae la cobertura móvil o cambia Wi-Fi ↔ 5G
 */
class TwitchLivePublisher(private val appContext: Context) {

  companion object {
    private const val TAG = "TwitchLivePublisher"
    private const val VIDEO_MIME = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val AUDIO_MIME = MediaFormat.MIMETYPE_AUDIO_AAC
    private const val SAMPLE_RATE = 44_100
    private const val AUDIO_BITRATE = 128_000
    private const val I_FRAME_INTERVAL_SEC = 2
    private const val MAX_SEND_QUEUE = 90
  }

  private sealed interface OutPacket {
    data class Video(val payload: ByteArray, val timestampMs: Long, val isKeyframe: Boolean) : OutPacket
    data class Audio(val payload: ByteArray, val timestampMs: Long) : OutPacket
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val _state = MutableStateFlow(TwitchLiveState())
  val state: StateFlow<TwitchLiveState> = _state.asStateFlow()

  private val running = AtomicBoolean(false)
  private val micMuted = AtomicBoolean(false)
  private val latestFrame = AtomicReference<VideoFrameConverter.I420Frame?>(null)
  private val sendQueue = LinkedBlockingQueue<OutPacket>(MAX_SEND_QUEUE)

  private var supervisorJob: Job? = null
  private var tickerJob: Job? = null
  private var currentIngestUrl: String = ""
  private var currentStreamKey: String = ""
  private var targetFps: Int = 24

  @Volatile private var avcSeqHeader: ByteArray? = null
  @Volatile private var aacSeqHeader: ByteArray =
      FlvMuxer.buildAacSequenceHeader(FlvMuxer.buildDefaultAacSpecificConfig(SAMPLE_RATE, 1))
  @Volatile private var activeVideoCodec: MediaCodec? = null
  @Volatile private var activeEncoderWidth = 0
  @Volatile private var activeEncoderHeight = 0
  @Volatile private var streamStartElapsedMs = 0L

  fun setMicMuted(muted: Boolean) {
    micMuted.set(muted)
    _state.value = _state.value.copy(isMicMuted = muted)
  }

  fun toggleMicMuted() {
    setMicMuted(!micMuted.get())
  }

  /** Recibe cada frame I420 de las gafas (incluso con la pantalla apagada). */
  fun submitI420Frame(
      i420: ByteArray,
      width: Int,
      height: Int,
      rotationDegrees: Int,
      mirrored: Boolean,
  ) {
    if (!running.get()) return
    val transformed =
        VideoFrameConverter.transformI420ForEncoder(
            src = i420.copyOf(),
            srcWidth = width,
            srcHeight = height,
            rotationDegrees = rotationDegrees,
            mirrored = mirrored,
        )
    latestFrame.set(transformed)
  }

  /** Fuerza reconexión inmediata tras detectar cambio de interfaz de red (Wi-Fi ↔ 5G). */
  fun notifyNetworkChanged() {
    if (!running.get()) return
    // Reiniciar el bucle de sesión activa cancelando el socket actual mediante flag o recreación
    val url = currentIngestUrl
    val key = currentStreamKey
    val fps = targetFps
    if (url.isNotBlank() && key.isNotBlank()) {
      start(url, key, fps, hasAudioPermission = hasRecordAudioPermission())
    }
  }

  fun start(
      ingestUrl: String,
      streamKey: String,
      fps: Int,
      hasAudioPermission: Boolean,
  ) {
    val cleanUrl = ingestUrl.trim()
    val cleanKey = streamKey.trim()
    if (cleanKey.isBlank()) {
      _state.value =
          TwitchLiveState(
              status = TwitchPublishStatus.ERROR,
              errorMessage = "Introduce tu clave de transmisión de Twitch antes de emitir.",
          )
      return
    }

    stop()
    currentIngestUrl = cleanUrl
    currentStreamKey = cleanKey
    targetFps = fps.coerceIn(15, 30)
    running.set(true)
    sendQueue.clear()
    avcSeqHeader = null
    streamStartElapsedMs = SystemClock.elapsedRealtime()

    _state.value =
        TwitchLiveState(
            status = TwitchPublishStatus.CONNECTING,
            isMicMuted = micMuted.get(),
        )

    tickerJob =
        scope.launch {
          while (isActive && running.get()) {
            delay(1_000L)
            if (_state.value.status == TwitchPublishStatus.LIVE) {
              val secs = ((SystemClock.elapsedRealtime() - streamStartElapsedMs) / 1000L).coerceAtLeast(0L)
              _state.value = _state.value.copy(liveSeconds = secs)
            }
          }
        }

    supervisorJob =
        scope.launch {
          runStreamingSupervisor(cleanUrl, cleanKey, targetFps, hasAudioPermission)
        }
  }

  fun stop() {
    running.set(false)
    supervisorJob?.cancel()
    supervisorJob = null
    tickerJob?.cancel()
    tickerJob = null
    sendQueue.clear()
    activeVideoCodec = null
    restoreAudioRouting()
    _state.value = TwitchLiveState(isMicMuted = micMuted.get())
  }

  private suspend fun runStreamingSupervisor(
      ingestUrl: String,
      streamKey: String,
      fps: Int,
      hasAudioPermission: Boolean,
  ) {
    // Esperamos hasta tener el primer frame real de las gafas (o usamos 504x896 negro de reserva)
    val initialFrame = awaitInitialFrameOrFallback()
    var encoderW = initialFrame.width
    var encoderH = initialFrame.height

    val videoJob =
        scope.launch {
          runVideoEncoderLoop(encoderW, encoderH, fps)
        }
    val audioJob =
        scope.launch {
          runAudioEncoderLoop(hasAudioPermission)
        }

    var attempt = 0
    try {
      while (scope.isActive && running.get()) {
        val client = RtmpClient()
        try {
          if (attempt > 0) {
            _state.value =
                _state.value.copy(
                    status = TwitchPublishStatus.RECONNECTING,
                    reconnectAttempt = attempt,
                )
          }
          client.connectAndPublish(ingestUrl, streamKey)

          val w = activeEncoderWidth.takeIf { it > 0 } ?: encoderW
          val h = activeEncoderHeight.takeIf { it > 0 } ?: encoderH
          encoderW = w
          encoderH = h
          client.sendMetadata(
              FlvMuxer.buildOnMetaDataPayload(
                  width = w,
                  height = h,
                  fps = fps,
                  videoBitrateKbps = recommendedBitrateKbps(w, h),
                  audioBitrateKbps = AUDIO_BITRATE / 1000,
              ),
          )
          aacSeqHeader.let { client.sendAudio(it, currentStreamTimestampMs()) }
          avcSeqHeader?.let { client.sendVideo(it, currentStreamTimestampMs()) }
          requestInstantKeyframe()

          if (attempt == 0) {
            streamStartElapsedMs = SystemClock.elapsedRealtime()
          }
          attempt = 0
          _state.value =
              _state.value.copy(
                  status = TwitchPublishStatus.LIVE,
                  reconnectAttempt = 0,
                  errorMessage = null,
              )

          var sentAvcHeader = avcSeqHeader != null
          while (scope.isActive && running.get()) {
            if (!sentAvcHeader) {
              val hdr = avcSeqHeader
              if (hdr != null) {
                client.sendVideo(hdr, currentStreamTimestampMs())
                sentAvcHeader = true
              }
            }
            val pkt = sendQueue.poll(250, TimeUnit.MILLISECONDS) ?: continue
            when (pkt) {
              is OutPacket.Video -> {
                if (sentAvcHeader) {
                  client.sendVideo(pkt.payload, pkt.timestampMs)
                }
              }
              is OutPacket.Audio -> client.sendAudio(pkt.payload, pkt.timestampMs)
            }
          }
        } catch (e: Exception) {
          if (!running.get()) break
          val rawMsg = e.message?.trim().orEmpty()
          val msg = if (rawMsg.isNotEmpty()) rawMsg else e::class.java.simpleName
          Log.w(TAG, "Corte o fallo en sesión RTMP: $msg")
          // Si Twitch rechazó explícitamente la Stream Key o cerró en publish, paramos y avisamos sin bucle infinito
          if (msg.contains("rechazó", ignoreCase = true) ||
              msg.contains("Rejected", ignoreCase = true) ||
              msg.contains("BadName", ignoreCase = true)
          ) {
            _state.value =
                _state.value.copy(
                    status = TwitchPublishStatus.ERROR,
                    errorMessage = msg,
                )
            running.set(false)
            break
          }
          attempt++
          _state.value =
              _state.value.copy(
                  status = TwitchPublishStatus.RECONNECTING,
                  reconnectAttempt = attempt,
                  errorMessage = msg,
              )
          sendQueue.clear()
          delay(AutoReconnectPolicy.backoffDelayMs(attempt))
        } finally {
          client.close()
        }
      }
    } finally {
      videoJob.cancelAndJoin()
      audioJob.cancelAndJoin()
    }
  }

  private suspend fun awaitInitialFrameOrFallback(): VideoFrameConverter.I420Frame {
    val deadline = SystemClock.elapsedRealtime() + 2_500L
    while (SystemClock.elapsedRealtime() < deadline && running.get()) {
      val f = latestFrame.get()
      if (f != null && f.width > 0 && f.height > 0) return f
      delay(40L)
    }
    // Frame negro I420 (Y=16, U=128, V=128) de 504x896 si aún está arrancando la cámara
    val w = 504
    val h = 896
    val ySize = w * h
    val uvSize = (w / 2) * (h / 2) * 2
    val black = ByteArray(ySize + uvSize)
    black.fill(16.toByte(), 0, ySize)
    black.fill(128.toByte(), ySize, ySize + uvSize)
    return VideoFrameConverter.I420Frame(black, w, h).also { latestFrame.compareAndSet(null, it) }
  }

  private suspend fun runVideoEncoderLoop(initialWidth: Int, initialHeight: Int, fps: Int) {
    var curW = initialWidth
    var curH = initialHeight
    while (scope.isActive && running.get()) {
      var codec: MediaCodec? = null
      try {
        activeEncoderWidth = curW
        activeEncoderHeight = curH
        val bitrate = recommendedBitrateKbps(curW, curH) * 1000
        val format =
            MediaFormat.createVideoFormat(VIDEO_MIME, curW, curH).apply {
              setInteger(
                  MediaFormat.KEY_COLOR_FORMAT,
                  MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
              )
              setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
              setInteger(MediaFormat.KEY_FRAME_RATE, fps)
              setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL_SEC)
            }

        codec = MediaCodec.createEncoderByType(VIDEO_MIME)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        activeVideoCodec = codec
        extractCodecFormatHeaders(codec.outputFormat)

        val bufferInfo = MediaCodec.BufferInfo()
        val frameIntervalMs = (1000L / fps.coerceAtLeast(10)).coerceAtLeast(25L)
        var nextFeedAt = SystemClock.elapsedRealtime()
        var nv12Scratch: ByteArray? = null

        while (scope.isActive && running.get()) {
          val frame = latestFrame.get()
          if (frame != null && (frame.width != curW || frame.height != curH)) {
            // La resolución cambió (por ejemplo rotación 90° o ajuste de calidad): recrear encoder
            curW = frame.width
            curH = frame.height
            avcSeqHeader = null
            break
          }

          val now = SystemClock.elapsedRealtime()
          if (frame != null && now >= nextFeedAt) {
            nextFeedAt = now + frameIntervalMs
            val inIdx = codec.dequeueInputBuffer(10_000L)
            if (inIdx >= 0) {
              val ptsUs = currentStreamTimestampMs() * 1000L
              val image = runCatching { codec.getInputImage(inIdx) }.getOrNull()
              if (image != null) {
                fillInputImageFromI420(image, frame.data, curW, curH)
                image.close()
                val sizeBytes = curW * curH * 3 / 2
                codec.queueInputBuffer(inIdx, 0, sizeBytes, ptsUs, 0)
              } else {
                val inBuf = codec.getInputBuffer(inIdx)
                if (inBuf != null) {
                  inBuf.clear()
                  val needed = curW * curH * 3 / 2
                  val nv12 =
                      nv12Scratch?.takeIf { it.size == needed }
                          ?: ByteArray(needed).also { nv12Scratch = it }
                  VideoFrameConverter.i420ToNv12(frame.data, curW, curH, nv12)
                  inBuf.put(nv12, 0, minOf(inBuf.remaining(), nv12.size))
                  codec.queueInputBuffer(inIdx, 0, minOf(inBuf.capacity(), nv12.size), ptsUs, 0)
                }
              }
            }
          }

          // Drenar paquetes H.264 codificados
          while (running.get()) {
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
              extractCodecFormatHeaders(codec.outputFormat)
            } else if (outIdx >= 0) {
              val outBuf = codec.getOutputBuffer(outIdx)
              if (outBuf != null && bufferInfo.size > 0) {
                val bytes = ByteArray(bufferInfo.size)
                outBuf.position(bufferInfo.offset)
                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                outBuf.get(bytes)

                val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                if (isConfig) {
                  FlvMuxer.extractSpsPps(bytes)?.let {
                    avcSeqHeader = FlvMuxer.buildAvcSequenceHeader(it.sps, it.pps)
                  }
                } else {
                  if (avcSeqHeader == null) {
                    FlvMuxer.extractSpsPps(bytes)?.let {
                      avcSeqHeader = FlvMuxer.buildAvcSequenceHeader(it.sps, it.pps)
                    }
                  }
                  val isKey = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0
                  val flvPair = FlvMuxer.buildAvcNaluPayload(bytes, forceKeyframe = isKey)
                  if (flvPair != null) {
                    enqueuePacket(
                        OutPacket.Video(
                            payload = flvPair.first,
                            timestampMs = (bufferInfo.presentationTimeUs / 1000L).coerceAtLeast(0L),
                            isKeyframe = flvPair.second,
                        ),
                    )
                  }
                }
              }
              codec.releaseOutputBuffer(outIdx, false)
            } else {
              break
            }
          }
          delay(4L)
        }
      } catch (e: Exception) {
        if (!running.get()) break
        Log.w(TAG, "Reinicio del codificador H.264: ${e.message}")
        delay(500L)
      } finally {
        activeVideoCodec = null
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
      }
    }
  }

  private fun extractCodecFormatHeaders(outputFormat: MediaFormat) {
    val csd0 = outputFormat.getByteBuffer("csd-0")?.toByteArrayCopy() ?: return
    val csd1 = outputFormat.getByteBuffer("csd-1")?.toByteArrayCopy()
    FlvMuxer.extractSpsPps(csd0, csd1)?.let {
      avcSeqHeader = FlvMuxer.buildAvcSequenceHeader(it.sps, it.pps)
    }
  }

  private fun fillInputImageFromI420(image: Image, i420: ByteArray, width: Int, height: Int) {
    val planes = image.planes
    if (planes.size < 3) return

    val ySize = width * height
    val chromaW = width / 2
    val chromaH = height / 2
    val qSize = chromaW * chromaH

    // Plano Y
    copyPlane(
        src = i420,
        srcOffset = 0,
        planeWidth = width,
        planeHeight = height,
        plane = planes[0],
    )
    // Plano U
    copyPlane(
        src = i420,
        srcOffset = ySize,
        planeWidth = chromaW,
        planeHeight = chromaH,
        plane = planes[1],
    )
    // Plano V
    copyPlane(
        src = i420,
        srcOffset = ySize + qSize,
        planeWidth = chromaW,
        planeHeight = chromaH,
        plane = planes[2],
    )
  }

  private fun copyPlane(
      src: ByteArray,
      srcOffset: Int,
      planeWidth: Int,
      planeHeight: Int,
      plane: Image.Plane,
  ) {
    val buf = plane.buffer
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val basePos = buf.position()

    if (pixelStride == 1 && rowStride == planeWidth) {
      buf.put(src, srcOffset, planeWidth * planeHeight)
      buf.position(basePos)
      return
    }

    for (row in 0 until planeHeight) {
      val srcRowStart = srcOffset + row * planeWidth
      val dstRowStart = basePos + row * rowStride
      if (pixelStride == 1) {
        buf.position(dstRowStart)
        buf.put(src, srcRowStart, planeWidth)
      } else {
        for (col in 0 until planeWidth) {
          val dstIdx = dstRowStart + col * pixelStride
          if (dstIdx < buf.limit()) {
            buf.put(dstIdx, src[srcRowStart + col])
          }
        }
      }
    }
    buf.position(basePos)
  }

  @SuppressLint("MissingPermission")
  private suspend fun runAudioEncoderLoop(hasAudioPermission: Boolean) {
    var codec: MediaCodec? = null
    var audioRecord: AudioRecord? = null
    try {
      val format =
          MediaFormat.createAudioFormat(AUDIO_MIME, SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
          }
      codec = MediaCodec.createEncoderByType(AUDIO_MIME)
      codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      codec.start()

      var usingBt = false
      if (hasAudioPermission) {
        usingBt = routeBluetoothGlassesMic()
        val minBuf =
            AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                .coerceAtLeast(4096)
        val record =
            runCatching {
                  AudioRecord(
                      if (usingBt) MediaRecorder.AudioSource.VOICE_COMMUNICATION
                      else MediaRecorder.AudioSource.MIC,
                      SAMPLE_RATE,
                      AudioFormat.CHANNEL_IN_MONO,
                      AudioFormat.ENCODING_PCM_16BIT,
                      minBuf * 2,
                  )
                }
                .getOrNull()
        if (record?.state == AudioRecord.STATE_INITIALIZED) {
          record.startRecording()
          audioRecord = record
          _state.value = _state.value.copy(usingBluetoothMic = usingBt)
        }
      }

      val pcmChunk = ByteArray(2048) // ~23.2 ms @ 44.1 kHz 16-bit mono
      val silenceChunk = ByteArray(2048)
      val bufferInfo = MediaCodec.BufferInfo()

      while (scope.isActive && running.get()) {
        val rec = audioRecord
        val readBytes =
            if (rec != null && !micMuted.get()) {
              val n = rec.read(pcmChunk, 0, pcmChunk.size)
              if (n > 0) n else 0
            } else {
              // Si no hay permiso de micro o está silenciado, enviamos silencio para mantener audio fluido en Twitch
              delay(23L)
              silenceChunk.copyInto(pcmChunk)
              pcmChunk.size
            }

        if (readBytes > 0) {
          val inIdx = codec.dequeueInputBuffer(10_000L)
          if (inIdx >= 0) {
            val inBuf = codec.getInputBuffer(inIdx)
            if (inBuf != null) {
              inBuf.clear()
              val toPut = minOf(inBuf.remaining(), readBytes)
              inBuf.put(pcmChunk, 0, toPut)
              codec.queueInputBuffer(inIdx, 0, toPut, currentStreamTimestampMs() * 1000L, 0)
            }
          }
        }

        while (running.get()) {
          val outIdx = codec.dequeueOutputBuffer(bufferInfo, 0L)
          if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            codec.outputFormat.getByteBuffer("csd-0")?.toByteArrayCopy()?.let {
              aacSeqHeader = FlvMuxer.buildAacSequenceHeader(it)
            }
          } else if (outIdx >= 0) {
            val outBuf = codec.getOutputBuffer(outIdx)
            if (outBuf != null && bufferInfo.size > 0) {
              val bytes = ByteArray(bufferInfo.size)
              outBuf.position(bufferInfo.offset)
              outBuf.limit(bufferInfo.offset + bufferInfo.size)
              outBuf.get(bytes)
              if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                aacSeqHeader = FlvMuxer.buildAacSequenceHeader(bytes)
              } else {
                FlvMuxer.buildAacRawPayload(bytes)?.let { flvAudio ->
                  enqueuePacket(
                      OutPacket.Audio(
                          payload = flvAudio,
                          timestampMs = (bufferInfo.presentationTimeUs / 1000L).coerceAtLeast(0L),
                      ),
                  )
                }
              }
            }
            codec.releaseOutputBuffer(outIdx, false)
          } else {
            break
          }
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Error en bucle de audio AAC: ${e.message}")
    } finally {
      runCatching { audioRecord?.stop() }
      runCatching { audioRecord?.release() }
      restoreAudioRouting()
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
    }
  }

  private fun routeBluetoothGlassesMic(): Boolean {
    return try {
      val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
      val btDevice =
          am.availableCommunicationDevices.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
          }
      if (btDevice != null) {
        am.setCommunicationDevice(btDevice)
      } else {
        false
      }
    } catch (_: Exception) {
      false
    }
  }

  private fun restoreAudioRouting() {
    runCatching {
      val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
      am.clearCommunicationDevice()
    }
  }

  private fun requestInstantKeyframe() {
    runCatching {
      val params =
          Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }
      activeVideoCodec?.setParameters(params)
    }
  }

  private fun enqueuePacket(packet: OutPacket) {
    if (sendQueue.offer(packet)) return
    // Si la red móvil se atasca un segundo, priorizamos audio y keyframes descartando vídeo intermedio antiguo
    if (packet is OutPacket.Audio || (packet is OutPacket.Video && packet.isKeyframe)) {
      val iterator = sendQueue.iterator()
      while (iterator.hasNext()) {
        val item = iterator.next()
        if (item is OutPacket.Video && !item.isKeyframe) {
          iterator.remove()
          break
        }
      }
      sendQueue.offer(packet)
    }
  }

  private fun currentStreamTimestampMs(): Long =
      (SystemClock.elapsedRealtime() - streamStartElapsedMs).coerceAtLeast(0L)

  private fun recommendedBitrateKbps(width: Int, height: Int): Int {
    val pixels = width * height
    return when {
      pixels >= 700 * 1200 -> 3_400
      pixels >= 480 * 800 -> 2_200
      else -> 1_300
    }
  }

  private fun hasRecordAudioPermission(): Boolean =
      appContext.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
          android.content.pm.PackageManager.PERMISSION_GRANTED

  private fun ByteBuffer.toByteArrayCopy(): ByteArray {
    val dup = duplicate()
    val out = ByteArray(dup.remaining())
    dup.get(out)
    return out
  }
}
