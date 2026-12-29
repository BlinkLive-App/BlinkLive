package com.raybandiscord.stream.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Comparador semántico de versiones compatible con sufijos pre-release (`1.0.0-beta.2` < `1.0.0`). */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<SemanticVersion> {

  companion object {
    fun parse(raw: String): SemanticVersion? {
      val clean = raw.trim().removePrefix("v").removePrefix("V")
      if (clean.isEmpty()) return null
      val mainAndPre = clean.substringBefore('+').split('-', limit = 2)
      val nums = mainAndPre[0].split('.')
      val major = nums.getOrNull(0)?.toIntOrNull() ?: return null
      val minor = nums.getOrNull(1)?.toIntOrNull() ?: 0
      val patch = nums.getOrNull(2)?.toIntOrNull() ?: 0
      val pre = mainAndPre.getOrNull(1)?.takeIf { it.isNotBlank() }
      return SemanticVersion(major, minor, patch, pre)
    }

    fun isRemoteNewer(currentVersion: String, remoteTag: String): Boolean {
      val cur = parse(currentVersion) ?: return false
      val rem = parse(remoteTag) ?: return false
      return rem > cur
    }
  }

  override fun compareTo(other: SemanticVersion): Int {
    if (major != other.major) return major.compareTo(other.major)
    if (minor != other.minor) return minor.compareTo(other.minor)
    if (patch != other.patch) return patch.compareTo(other.patch)

    // Una versión estable (sin preRelease) es mayor que una beta/rc de los mismos números
    if (preRelease == null && other.preRelease == null) return 0
    if (preRelease == null) return 1
    if (other.preRelease == null) return -1

    val partsA = preRelease.split('.')
    val partsB = other.preRelease.split('.')
    val maxLen = maxOf(partsA.size, partsB.size)
    for (i in 0 until maxLen) {
      val a = partsA.getOrNull(i) ?: return -1
      val b = partsB.getOrNull(i) ?: return 1
      val numA = a.toIntOrNull()
      val numB = b.toIntOrNull()
      val cmp =
          if (numA != null && numB != null) {
            numA.compareTo(numB)
          } else {
            a.compareTo(b, ignoreCase = true)
          }
      if (cmp != 0) return cmp
    }
    return 0
  }
}

data class ReleaseUpdateInfo(
    val versionTag: String,
    val title: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val expectedSizeBytes: Long,
    val htmlUrl: String,
)

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val availableUpdate: ReleaseUpdateInfo? = null,
    val isDownloading: Boolean = false,
    val downloadProgressPercent: Int = 0,
    val showDialog: Boolean = false,
    val errorMessage: String? = null,
    val checkedUpToDate: Boolean = false,
)

/**
 * Gestor de auto-actualización en 1 toque bajo confirmación explícita del usuario desde las
 * Releases oficiales de GitHub (`BlinkLive-App/BlinkLive`).
 */
class AppUpdateManager(
    private val appContext: Context,
    private val currentVersionName: String,
) {

  companion object {
    const val RELEASES_LATEST_API =
        "https://api.github.com/repos/BlinkLive-App/BlinkLive/releases/latest"
    const val RELEASES_LIST_API =
        "https://api.github.com/repos/BlinkLive-App/BlinkLive/releases?per_page=5"

    /** Parsea el JSON de una Release de GitHub y extrae el primer asset `.apk` válido. */
    fun parseReleaseJson(jsonText: String, currentVersion: String): ReleaseUpdateInfo? {
      val parsed = SimpleJson.parse(jsonText.trim()) ?: return null
      when (parsed) {
        is List<*> -> {
          for (item in parsed) {
            val map = item as? Map<*, *> ?: continue
            val candidate = parseSingleReleaseObject(map, currentVersion)
            if (candidate != null) return candidate
          }
          return null
        }
        is Map<*, *> -> return parseSingleReleaseObject(parsed, currentVersion)
        else -> return null
      }
    }

    private fun parseSingleReleaseObject(
        obj: Map<*, *>,
        currentVersion: String,
    ): ReleaseUpdateInfo? {
      if (obj["draft"] == true) return null
      val tag = (obj["tag_name"] as? String)?.trim().orEmpty()
      if (tag.isEmpty() || !SemanticVersion.isRemoteNewer(currentVersion, tag)) return null

      val assets = obj["assets"] as? List<*> ?: return null
      var apkUrl = ""
      var apkSize = 0L
      for (entry in assets) {
        val asset = entry as? Map<*, *> ?: continue
        val name = (asset["name"] as? String).orEmpty()
        val url = (asset["browser_download_url"] as? String).orEmpty()
        if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
          apkUrl = url
          apkSize = (asset["size"] as? Number)?.toLong() ?: 0L
          break
        }
      }
      if (apkUrl.isEmpty()) return null

      val title = (obj["name"] as? String)?.ifBlank { tag } ?: tag
      val notes = (obj["body"] as? String)?.trim().orEmpty()
      val htmlUrl =
          (obj["html_url"] as? String)
              ?.takeIf { it.isNotBlank() }
              ?: "https://github.com/BlinkLive-App/BlinkLive/releases"
      return ReleaseUpdateInfo(
          versionTag = tag,
          title = title,
          releaseNotes = notes,
          apkDownloadUrl = apkUrl,
          expectedSizeBytes = apkSize,
          htmlUrl = htmlUrl,
      )
    }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val _state = MutableStateFlow(AppUpdateUiState())
  val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

  fun checkForUpdates(manualTrigger: Boolean = false) {
    if (_state.value.isChecking || _state.value.isDownloading) return
    _state.update {
      it.copy(
          isChecking = true,
          errorMessage = null,
          checkedUpToDate = false,
          showDialog = manualTrigger || it.showDialog,
      )
    }

    scope.launch {
      try {
        val latest = fetchUpdateFromEndpoint(RELEASES_LATEST_API) ?: fetchUpdateFromEndpoint(RELEASES_LIST_API)
        if (latest != null) {
          _state.update {
            it.copy(
                isChecking = false,
                availableUpdate = latest,
                showDialog = true,
                checkedUpToDate = false,
            )
          }
        } else {
          _state.update {
            it.copy(
                isChecking = false,
                availableUpdate = null,
                checkedUpToDate = manualTrigger,
                showDialog = manualTrigger,
            )
          }
        }
      } catch (e: Exception) {
        _state.update {
          it.copy(
              isChecking = false,
              errorMessage = if (manualTrigger) (e.message ?: "Error de red") else null,
              showDialog = manualTrigger,
          )
        }
      }
    }
  }

  fun dismissDialog() {
    if (_state.value.isDownloading) return
    _state.update { it.copy(showDialog = false, errorMessage = null, checkedUpToDate = false) }
  }

  fun confirmDownloadAndInstall() {
    val info = _state.value.availableUpdate ?: return
    if (_state.value.isDownloading) return

    if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
    ) {
      val permIntent =
          Intent(
              Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
              Uri.parse("package:${appContext.packageName}"),
          ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
      runCatching { appContext.startActivity(permIntent) }
      return
    }

    _state.update { it.copy(isDownloading = true, downloadProgressPercent = 0, errorMessage = null) }

    scope.launch {
      try {
        val apkFile = downloadVerifiedApk(info)
        withContext(Dispatchers.Main) {
          _state.update { it.copy(isDownloading = false, showDialog = false) }
          launchPackageInstaller(apkFile)
        }
      } catch (e: Exception) {
        _state.update {
          it.copy(
              isDownloading = false,
              errorMessage = e.message ?: "Error descargando actualización",
          )
        }
      }
    }
  }

  private fun fetchUpdateFromEndpoint(apiUrl: String): ReleaseUpdateInfo? {
    val conn = (URL(apiUrl).openConnection() as HttpURLConnection)
    conn.requestMethod = "GET"
    conn.connectTimeout = 8_000
    conn.readTimeout = 8_000
    conn.setRequestProperty("Accept", "application/vnd.github+json")
    conn.setRequestProperty("User-Agent", "BlinkLive-Android/$currentVersionName")
    return try {
      if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
      val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
      parseReleaseJson(body, currentVersionName)
    } finally {
      conn.disconnect()
    }
  }

  private fun downloadVerifiedApk(info: ReleaseUpdateInfo): File {
    val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
    updatesDir.listFiles()?.forEach { it.delete() }
    val outFile = File(updatesDir, "BlinkLive-${info.versionTag}.apk")

    val conn = (URL(info.apkDownloadUrl).openConnection() as HttpURLConnection)
    conn.instanceFollowRedirects = true
    conn.connectTimeout = 15_000
    conn.readTimeout = 30_000
    conn.setRequestProperty("User-Agent", "BlinkLive-Android/$currentVersionName")

    try {
      val code = conn.responseCode
      if (code !in 200..299) {
        throw IllegalStateException("HTTP $code al descargar APK")
      }
      val total = conn.contentLengthLong.takeIf { it > 0 } ?: info.expectedSizeBytes
      var downloaded = 0L
      val buf = ByteArray(16 * 1024)

      BufferedInputStream(conn.inputStream).use { input ->
        FileOutputStream(outFile).use { output ->
          while (true) {
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            downloaded += n
            if (total > 0) {
              val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
              _state.update { it.copy(downloadProgressPercent = pct) }
            }
          }
          output.flush()
        }
      }

      if (info.expectedSizeBytes > 0 && outFile.length() != info.expectedSizeBytes) {
        outFile.delete()
        throw IllegalStateException("Tamaño del APK descargado no coincide con la Release.")
      }

      // Verificar firma mágica ZIP/APK (PK\x03\x04)
      RandomAccessFile(outFile, "r").use { raf ->
        if (raf.length() < 4 || raf.readInt() != 0x504B0304) {
          outFile.delete()
          throw IllegalStateException("El archivo descargado no es un paquete APK válido.")
        }
      }
      return outFile
    } finally {
      conn.disconnect()
    }
  }

  private fun launchPackageInstaller(apkFile: File) {
    val uri =
        FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile,
        )
    val installIntent =
        Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(uri, "application/vnd.android.package-archive")
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    appContext.startActivity(installIntent)
  }
}
