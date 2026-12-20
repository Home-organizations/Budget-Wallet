package com.example.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progressPercent: Int) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateState
    data class PermissionRequired(val release: ReleaseInfo, val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * Checks GitHub Releases for savant47/Budget-Wallet and downloads/installs newer APKs in-place
 * using the same package name and signing certificate.
 */
object AppUpdateManager {
    private const val REPO_LATEST_RELEASE_URL =
        "https://api.github.com/repos/savant47/Budget-Wallet/releases/latest"
    private const val UPDATES_SUBDIR = "updates"
    private const val APK_FILE_NAME = "AsserWallet-update.apk"
    private const val MIN_VALID_APK_BYTES = 100_000L

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    suspend fun checkForUpdates() {
        _state.value = UpdateState.Checking
        DiagnosticLogger.log(DiagnosticCategory.UPDATE, "Checking GitHub releases for updates")

        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(REPO_LATEST_RELEASE_URL)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "AsserWallet-Updater/${BuildConfig.VERSION_NAME}")
                }

                val code = connection.responseCode
                if (code !in 200..299) {
                    val msg = when (code) {
                        404 -> "لا توجد إصدارات منشورة على GitHub بعد."
                        403 -> "تم تجاوز حد طلبات GitHub مؤقتاً. حاول بعد قليل."
                        else -> "تعذر فحص التحديثات (رمز الاستجابة: $code)."
                    }
                    _state.value = UpdateState.Error(msg)
                    return@withContext
                }

                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "").trim()
                val remoteVersion = tagName.removePrefix("v").removePrefix("V").trim()
                val releaseNotes = json.optString("body", "").trim()

                val assets = json.optJSONArray("assets")
                var chosenUrl = ""
                var chosenName = ""
                var chosenSize = 0L

                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        val downloadUrl = asset.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                            // Prefer debug APK matching the default CI signing certificate if multiple exist.
                            if (chosenUrl.isBlank() || name.contains("debug", ignoreCase = true)) {
                                chosenUrl = downloadUrl
                                chosenName = name
                                chosenSize = asset.optLong("size", 0L)
                            }
                        }
                    }
                }

                if (chosenUrl.isBlank() || remoteVersion.isBlank()) {
                    _state.value = UpdateState.Error("لم يتم العثور على ملف APK في آخر إصدار ($tagName).")
                    return@withContext
                }

                val currentVersion = BuildConfig.VERSION_NAME
                if (compareVersions(remoteVersion, currentVersion) > 0) {
                    val info = ReleaseInfo(
                        tagName = tagName,
                        versionName = remoteVersion,
                        releaseNotes = releaseNotes,
                        apkName = chosenName,
                        apkDownloadUrl = chosenUrl,
                        apkSizeBytes = chosenSize
                    )
                    DiagnosticLogger.log(DiagnosticCategory.UPDATE, "Update available: $tagName (current v$currentVersion)")
                    _state.value = UpdateState.Available(info)
                } else {
                    DiagnosticLogger.log(DiagnosticCategory.UPDATE, "App is up to date (v$currentVersion / latest $tagName)")
                    _state.value = UpdateState.UpToDate(currentVersion)
                }
            } catch (e: Exception) {
                DiagnosticLogger.log(DiagnosticCategory.ERROR, "Update check failed: ${e.message}")
                _state.value = UpdateState.Error(
                    "تعذر الاتصال بـ GitHub لفحص التحديثات. تحقق من الإنترنت وحاول مجدداً."
                )
            } finally {
                connection?.disconnect()
            }
        }
    }

    suspend fun downloadAndInstall(context: Context, release: ReleaseInfo) {
        _state.value = UpdateState.Downloading(release, 0)
        val appContext = context.applicationContext

        val resultFile = withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val updatesDir = File(appContext.cacheDir, UPDATES_SUBDIR)
                if (!updatesDir.exists()) updatesDir.mkdirs()
                val targetFile = File(updatesDir, APK_FILE_NAME)
                if (targetFile.exists()) targetFile.delete()

                connection = followRedirectsOpen(release.apkDownloadUrl)
                val responseCode = connection.responseCode
                if (responseCode !in 200..299) {
                    throw IllegalStateException("فشل تنزيل التحديث (HTTP $responseCode).")
                }

                val totalBytes = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
                var downloadedBytes = 0L
                var lastReportedPercent = -1

                connection.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0) {
                                val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPercent) {
                                    lastReportedPercent = pct
                                    _state.value = UpdateState.Downloading(release, pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }

                if (targetFile.length() < MIN_VALID_APK_BYTES) {
                    targetFile.delete()
                    throw IllegalStateException("حجم ملف التحديث غير صالح. حاول مرة أخرى.")
                }

                DiagnosticLogger.log(
                    DiagnosticCategory.UPDATE,
                    "Downloaded update ${release.tagName} (${targetFile.length() / 1024} KB)"
                )
                targetFile
            } catch (e: Exception) {
                DiagnosticLogger.log(DiagnosticCategory.ERROR, "Update download failed: ${e.message}")
                _state.value = UpdateState.Error(e.localizedMessage ?: "فشل تنزيل ملف التحديث.")
                null
            } finally {
                connection?.disconnect()
            }
        } ?: return

        triggerInstall(context, release, resultFile)
    }

    fun triggerInstall(context: Context, release: ReleaseInfo, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            _state.value = UpdateState.PermissionRequired(release, apkFile)
            DiagnosticLogger.log(DiagnosticCategory.UPDATE, "Install permission required for ${release.tagName}")
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } catch (e: Exception) {
                DiagnosticLogger.log(DiagnosticCategory.ERROR, "Cannot open unknown sources settings: ${e.message}")
            }
            return
        }

        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            _state.value = UpdateState.ReadyToInstall(release, apkFile)
            DiagnosticLogger.log(DiagnosticCategory.UPDATE, "Launched APK installer for ${release.tagName}")
            context.startActivity(installIntent)
        } catch (e: Exception) {
            DiagnosticLogger.log(DiagnosticCategory.ERROR, "Failed to launch APK installer: ${e.message}")
            _state.value = UpdateState.Error("تعذر فتح مثبت التحديث: ${e.localizedMessage ?: "خطأ غير معروف"}")
        }
    }

    private fun followRedirectsOpen(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "AsserWallet-Updater/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (!next.isNullOrBlank()) {
                    currentUrl = next
                } else {
                    return conn
                }
            } else {
                return conn
            }
        }
        throw IllegalStateException("تجاوز عدد إعادة التوجيه أثناء تنزيل التحديث.")
    }

    internal fun compareVersions(a: String, b: String): Int {
        val partsA = a.split('.', '-', '_').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val partsB = b.split('.', '-', '_').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
