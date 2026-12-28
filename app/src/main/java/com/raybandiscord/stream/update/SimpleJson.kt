package com.raybandiscord.stream.update

/** Parser JSON RFC-8259 puro en Kotlin sin dependencia de `org.json` de `android.jar`. */
internal object SimpleJson {

  fun parse(text: String): Any? {
    if (text.isBlank()) return null
    val reader = Reader(text)
    reader.skipWs()
    return if (reader.hasMore()) reader.readValue() else null
  }

  private class Reader(private val s: String) {
    private var i = 0

    fun hasMore(): Boolean = i < s.length

    fun skipWs() {
      while (i < s.length && s[i].isWhitespace()) i++
    }

    fun readValue(): Any? {
      skipWs()
      if (i >= s.length) return null
      return when (s[i]) {
        '{' -> readObject()
        '[' -> readArray()
        '"' -> readString()
        't' -> {
          expectLiteral("true")
          true
        }
        'f' -> {
          expectLiteral("false")
          false
        }
        'n' -> {
          expectLiteral("null")
          null
        }
        else -> readNumber()
      }
    }

    private fun readObject(): Map<String, Any?> {
      i++ // '{'
      val map = LinkedHashMap<String, Any?>()
      skipWs()
      if (i < s.length && s[i] == '}') {
        i++
        return map
      }
      while (i < s.length) {
        skipWs()
        val key = readString()
        skipWs()
        if (i < s.length && s[i] == ':') i++
        val value = readValue()
        map[key] = value
        skipWs()
        if (i < s.length && s[i] == ',') {
          i++
        } else if (i < s.length && s[i] == '}') {
          i++
          break
        } else {
          break
        }
      }
      return map
    }

    private fun readArray(): List<Any?> {
      i++ // '['
      val list = ArrayList<Any?>()
      skipWs()
      if (i < s.length && s[i] == ']') {
        i++
        return list
      }
      while (i < s.length) {
        list.add(readValue())
        skipWs()
        if (i < s.length && s[i] == ',') {
          i++
        } else if (i < s.length && s[i] == ']') {
          i++
          break
        } else {
          break
        }
      }
      return list
    }

    private fun readString(): String {
      if (i >= s.length || s[i] != '"') return ""
      i++
      val sb = StringBuilder()
      while (i < s.length) {
        val c = s[i++]
        if (c == '"') break
        if (c == '\\' && i < s.length) {
          when (val esc = s[i++]) {
            '"', '\\', '/' -> sb.append(esc)
            'b' -> sb.append('\b')
            'f' -> sb.append('\u000C')
            'n' -> sb.append('\n')
            'r' -> sb.append('\r')
            't' -> sb.append('\t')
            'u' -> {
              if (i + 4 <= s.length) {
                val hex = s.substring(i, i + 4)
                hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                i += 4
              }
            }
            else -> sb.append(esc)
          }
        } else {
          sb.append(c)
        }
      }
      return sb.toString()
    }

    private fun readNumber(): Number {
      val start = i
      while (i < s.length && s[i] in "0123456789+-eE.") i++
      val token = s.substring(start, i)
      return if (token.contains('.') || token.contains('e', ignoreCase = true)) {
        token.toDoubleOrNull() ?: 0.0
      } else {
        token.toLongOrNull() ?: 0L
      }
    }

    private fun expectLiteral(lit: String) {
      if (s.regionMatches(i, lit, 0, lit.length)) {
        i += lit.length
      } else {
        i = s.length
      }
    }
  }
}
