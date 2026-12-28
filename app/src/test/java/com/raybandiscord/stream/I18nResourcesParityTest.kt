package com.raybandiscord.stream

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifica que los 15 idiomas obligatorios existen en `res/`, son XML UTF-8 sin BOM válidos y
 * mantienen paridad 100 % de claves y placeholders (`%1$s`, `%1$d`, `%2$d`) respecto al idioma base.
 */
class I18nResourcesParityTest {

  private val requiredResourceDirs =
      listOf(
          "values",
          "values-es",
          "values-en",
          "values-zh-rCN",
          "values-ja",
          "values-ko",
          "values-de",
          "values-fr",
          "values-pt",
          "values-hi",
          "values-ar",
          "values-ru",
          "values-it",
          "values-in",
          "values-tr",
          "values-pl",
      )

  private val placeholderRegex = Regex("""%\d+\$[sd]|%%""")

  @Test
  fun `los 15 idiomas existen sin BOM y tienen el 100 por cien de claves y placeholders`() {
    val resRoot = resolveResDir()
    val baseFile = File(resRoot, "values/strings.xml")
    assertTrue("No se encontró values/strings.xml en ${baseFile.absolutePath}", baseFile.isFile)

    val baseMap = parseStringsXml(baseFile)
    assertTrue("strings.xml base tiene muy pocas claves", baseMap.size >= 80)

    for (dirName in requiredResourceDirs) {
      val f = File(resRoot, "$dirName/strings.xml")
      assertTrue("Falta archivo de idioma: $dirName/strings.xml", f.isFile)

      val rawBytes = f.readBytes()
      val hasBom =
          rawBytes.size >= 3 &&
              rawBytes[0] == 0xEF.toByte() &&
              rawBytes[1] == 0xBB.toByte() &&
              rawBytes[2] == 0xBF.toByte()
      assertFalse("BOM UTF-8 prohibido en $dirName/strings.xml", hasBom)

      val langMap = parseStringsXml(f)
      val missingKeys = baseMap.keys - langMap.keys
      assertTrue("Claves faltantes en $dirName/strings.xml: $missingKeys", missingKeys.isEmpty())

      for ((key, baseVal) in baseMap) {
        val translated = langMap[key].orEmpty()
        assertTrue("Valor vacío para '$key' en $dirName", translated.isNotBlank())
        val expectedPlaceholders = placeholderRegex.findAll(baseVal).map { it.value }.toList().sorted()
        val actualPlaceholders =
            placeholderRegex.findAll(translated).map { it.value }.toList().sorted()
        assertEquals(
            "Placeholders distintos en $dirName -> clave '$key'",
            expectedPlaceholders,
            actualPlaceholders,
        )
      }
    }
  }

  private fun resolveResDir(): File {
    val candidates =
        listOf(
            File("src/main/res"),
            File("app/src/main/res"),
        )
    return candidates.firstOrNull { it.isDirectory }
        ?: error("No se pudo localizar el directorio src/main/res desde ${File(".").absolutePath}")
  }

  private fun parseStringsXml(file: File): Map<String, String> {
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
    val nodes = doc.getElementsByTagName("string")
    val out = LinkedHashMap<String, String>(nodes.length)
    for (i in 0 until nodes.length) {
      val el = nodes.item(i)
      val name = el.attributes?.getNamedItem("name")?.nodeValue ?: continue
      out[name] = el.textContent ?: ""
    }
    return out
  }
}
