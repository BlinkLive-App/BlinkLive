package com.raybandiscord.stream.twitch

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.nio.charset.StandardCharsets

/** Codificador y decodificador AMF0 ligero para comandos de control RTMP. */
object Amf0 {

  private const val TYPE_NUMBER = 0x00
  private const val TYPE_BOOLEAN = 0x01
  private const val TYPE_STRING = 0x02
  private const val TYPE_OBJECT = 0x03
  private const val TYPE_NULL = 0x05
  private const val TYPE_UNDEFINED = 0x06
  private const val TYPE_ECMA_ARRAY = 0x08
  private const val TYPE_OBJECT_END = 0x09
  private const val TYPE_LONG_STRING = 0x0C

  data class EcmaArray(val entries: Map<String, Any?>)

  fun encodeAll(vararg values: Any?): ByteArray {
    val bos = ByteArrayOutputStream(256)
    val out = DataOutputStream(bos)
    for (v in values) {
      writeValue(out, v)
    }
    out.flush()
    return bos.toByteArray()
  }

  fun writeValue(out: DataOutputStream, value: Any?) {
    when (value) {
      null -> out.writeByte(TYPE_NULL)
      is Number -> {
        out.writeByte(TYPE_NUMBER)
        out.writeDouble(value.toDouble())
      }
      is Boolean -> {
        out.writeByte(TYPE_BOOLEAN)
        out.writeByte(if (value) 1 else 0)
      }
      is String -> {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size <= 0xFFFF) {
          out.writeByte(TYPE_STRING)
          out.writeShort(bytes.size)
          out.write(bytes)
        } else {
          out.writeByte(TYPE_LONG_STRING)
          out.writeInt(bytes.size)
          out.write(bytes)
        }
      }
      is EcmaArray -> {
        out.writeByte(TYPE_ECMA_ARRAY)
        out.writeInt(value.entries.size)
        for ((k, v) in value.entries) {
          writeKey(out, k)
          writeValue(out, v)
        }
        out.writeShort(0)
        out.writeByte(TYPE_OBJECT_END)
      }
      is Map<*, *> -> {
        out.writeByte(TYPE_OBJECT)
        for ((k, v) in value) {
          val keyStr = k?.toString() ?: continue
          writeKey(out, keyStr)
          writeValue(out, v)
        }
        out.writeShort(0)
        out.writeByte(TYPE_OBJECT_END)
      }
      else -> throw IllegalArgumentException("Tipo AMF0 no soportado: ${value::class.java.name}")
    }
  }

  private fun writeKey(out: DataOutputStream, key: String) {
    val bytes = key.toByteArray(StandardCharsets.UTF_8)
    out.writeShort(bytes.size)
    out.write(bytes)
  }

  fun decodeAll(payload: ByteArray): List<Any?> {
    val input = DataInputStream(ByteArrayInputStream(payload))
    val result = mutableListOf<Any?>()
    while (input.available() > 0) {
      try {
        result.add(readValue(input))
      } catch (_: EOFException) {
        break
      }
    }
    return result
  }

  fun readValue(input: DataInputStream): Any? {
    return when (val marker = input.readUnsignedByte()) {
      TYPE_NUMBER -> input.readDouble()
      TYPE_BOOLEAN -> input.readUnsignedByte() != 0
      TYPE_STRING -> readShortString(input)
      TYPE_LONG_STRING -> {
        val len = input.readInt()
        require(len in 0..(4 * 1024 * 1024)) { "Cadena AMF0 demasiado larga: $len" }
        val buf = ByteArray(len)
        input.readFully(buf)
        String(buf, StandardCharsets.UTF_8)
      }
      TYPE_NULL,
      TYPE_UNDEFINED -> null
      TYPE_OBJECT -> readObjectProperties(input)
      TYPE_ECMA_ARRAY -> {
        input.readInt() // associative count orientativo
        readObjectProperties(input)
      }
      else -> throw IllegalArgumentException("Marcador AMF0 desconocido: 0x${marker.toString(16)}")
    }
  }

  private fun readShortString(input: DataInputStream): String {
    val len = input.readUnsignedShort()
    val buf = ByteArray(len)
    input.readFully(buf)
    return String(buf, StandardCharsets.UTF_8)
  }

  private fun readObjectProperties(input: DataInputStream): Map<String, Any?> {
    val map = LinkedHashMap<String, Any?>()
    while (true) {
      val keyLen = input.readUnsignedShort()
      if (keyLen == 0) {
        val endMarker = input.readUnsignedByte()
        if (endMarker == TYPE_OBJECT_END) break
      }
      val keyBytes = ByteArray(keyLen)
      input.readFully(keyBytes)
      val key = String(keyBytes, StandardCharsets.UTF_8)
      map[key] = readValue(input)
    }
    return map
  }
}
