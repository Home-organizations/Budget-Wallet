package com.example.diagnostics

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CrashRecord(
    val id: Long,
    val timestampMs: Long,
    val threadName: String,
    val exceptionType: String,
    val message: String,
    val stackTrace: String,
    val appVersion: String,
    val versionCode: Long,
    val deviceInfo: String,
    val breadcrumbs: String
) {
    fun formattedTime(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return formatter.format(Date(timestampMs))
    }
}

data class ApkIdentityInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val sha1Fingerprint: String,
    val sha256Fingerprint: String
)

/**
 * Installs an uncaught exception handler that persists crash reports locally
 * so the user can inspect, copy, or share full stack traces after reopening the app.
 */
object CrashReportManager {
    private const val TAG = "CrashReportManager"
    private const val FILE_NAME = "crash_reports.json"
    private const val MAX_REPORTS = 15

    private var installed = false
    private var appContext: Context? = null

    private val _crashes = MutableStateFlow<List<CrashRecord>>(emptyList())
    val crashes: StateFlow<List<CrashRecord>> = _crashes.asStateFlow()

    @Synchronized
    fun install(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        _crashes.value = loadFromDisk(ctx)

        if (installed) return
        installed = true

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                saveCrashSynchronously(ctx, thread, throwable)
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to persist crash report", e)
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun recordHandledError(source: String, throwable: Throwable) {
        val ctx = appContext ?: return
        DiagnosticLogger.log(
            DiagnosticCategory.ERROR,
            "$source: ${throwable.javaClass.simpleName}: ${throwable.localizedMessage ?: "بدون تفاصيل"}"
        )
        try {
            saveCrashSynchronously(
                ctx = ctx,
                thread = Thread.currentThread(),
                throwable = throwable,
                overrideType = "[Handled] $source • ${throwable.javaClass.simpleName}"
            )
            _crashes.value = loadFromDisk(ctx)
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to save handled error", e)
        }
    }

    fun clearAll(context: Context) {
        try {
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            if (file.exists()) file.delete()
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to delete crash file", e)
        }
        _crashes.value = emptyList()
    }

    fun getApkIdentityInfo(context: Context): ApkIdentityInfo {
        val pm = context.packageManager
        val pkgName = context.packageName
        var versionName = BuildConfig.VERSION_NAME
        var versionCode = BuildConfig.VERSION_CODE.toLong()
        var sha1 = "غير متاح"
        var sha256 = "غير متاح"

        try {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            }
            versionName = pkgInfo.versionName ?: BuildConfig.VERSION_NAME
            versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)

            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = pkgInfo.signingInfo
                val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            }

            if (certBytes != null) {
                sha1 = digestHex(certBytes, "SHA-1")
                sha256 = digestHex(certBytes, "SHA-256")
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Could not inspect APK signature", e)
        }

        return ApkIdentityInfo(
            packageName = pkgName,
            versionName = versionName,
            versionCode = versionCode,
            sha1Fingerprint = sha1,
            sha256Fingerprint = sha256
        )
    }

    fun buildFullBugReportText(context: Context, userNote: String = ""): String {
        val identity = getApkIdentityInfo(context)
        val diag = DiagnosticLogger.snapshot.value
        val crashList = _crashes.value
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

        val sb = StringBuilder()
        sb.appendLine("=== AsserWallet Bug & Fault Report ===")
        sb.appendLine("Time: $now")
        sb.appendLine("Package (applicationId): ${identity.packageName}")
        sb.appendLine("Version: v${identity.versionName} (versionCode=${identity.versionCode})")
        sb.appendLine("Signing SHA-1: ${identity.sha1Fingerprint}")
        sb.appendLine("Signing SHA-256: ${identity.sha256Fingerprint}")
        val fbReady = runCatching { com.example.auth.isFirebaseReady(context) }.getOrDefault(false)
        val googleReady = runCatching { com.example.auth.isGoogleSignInConfigured(context) }.getOrDefault(false)
        sb.appendLine("Mode: Hybrid (Room v3 Local + FirebaseReady=$fbReady + GoogleSignIn=$googleReady)")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("Memory: ${diag.usedHeapMb}/${diag.maxHeapMb} MB | Clicks=${diag.totalClicks} | DB ops=${diag.totalDbOps} (avg ${diag.avgDbLatencyMs}ms) | AI calls=${diag.totalAiCalls} (last ${diag.lastAiLatencyMs ?: "-"}ms) | Jank=${diag.jankFrameCount}")
        if (userNote.isNotBlank()) {
            sb.appendLine()
            sb.appendLine("--- User Note ---")
            sb.appendLine(userNote.trim())
        }
        sb.appendLine()
        sb.appendLine("--- Saved Crashes (${crashList.size}) ---")
        if (crashList.isEmpty()) {
            sb.appendLine("None recorded.")
        } else {
            crashList.take(5).forEachIndexed { idx, rec ->
                sb.appendLine("[#${idx + 1}] ${rec.formattedTime()} | v${rec.appVersion} (${rec.versionCode}) | Thread: ${rec.threadName}")
                sb.appendLine("${rec.exceptionType}: ${rec.message}")
                sb.appendLine(rec.stackTrace.take(3500))
                if (rec.breadcrumbs.isNotBlank()) {
                    sb.appendLine("Breadcrumbs:")
                    sb.appendLine(rec.breadcrumbs.take(1000))
                }
                sb.appendLine()
            }
        }
        sb.appendLine("--- Recent Diagnostic Logs (${diag.recentEntries.size}) ---")
        diag.recentEntries.forEach { entry ->
            val dur = entry.durationMs?.let { " (${it}ms)" }.orEmpty()
            sb.appendLine("${entry.formattedTime()} [${entry.category.name}] ${DiagnosticLogger.redactSecrets(entry.message)}$dur")
        }
        return DiagnosticLogger.redactSecrets(sb.toString())
    }

    private fun saveCrashSynchronously(
        ctx: Context,
        thread: Thread,
        throwable: Throwable,
        overrideType: String? = null
    ) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val stack = sw.toString()

        val breadcrumbs = DiagnosticLogger.snapshot.value.recentEntries
            .take(12)
            .joinToString("\n") { "${it.formattedTime()} [${it.category.name}] ${it.message}" }

        val record = CrashRecord(
            id = System.currentTimeMillis(),
            timestampMs = System.currentTimeMillis(),
            threadName = thread.name,
            exceptionType = overrideType ?: throwable.javaClass.name,
            message = throwable.message ?: "(no message)",
            stackTrace = stack,
            appVersion = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE.toLong(),
            deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            breadcrumbs = breadcrumbs
        )

        val existing = loadFromDisk(ctx).toMutableList()
        existing.add(0, record)
        val trimmed = existing.take(MAX_REPORTS)

        val array = JSONArray()
        trimmed.forEach { r ->
            val obj = JSONObject().apply {
                put("id", r.id)
                put("timestampMs", r.timestampMs)
                put("threadName", r.threadName)
                put("exceptionType", r.exceptionType)
                put("message", r.message)
                put("stackTrace", r.stackTrace)
                put("appVersion", r.appVersion)
                put("versionCode", r.versionCode)
                put("deviceInfo", r.deviceInfo)
                put("breadcrumbs", r.breadcrumbs)
            }
            array.put(obj)
        }

        File(ctx.filesDir, FILE_NAME).writeText(array.toString(), Charsets.UTF_8)
    }

    private fun loadFromDisk(ctx: Context): List<CrashRecord> {
        val file = File(ctx.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        CrashRecord(
                            id = obj.optLong("id", i.toLong()),
                            timestampMs = obj.optLong("timestampMs", 0L),
                            threadName = obj.optString("threadName", "main"),
                            exceptionType = obj.optString("exceptionType", "Exception"),
                            message = obj.optString("message", ""),
                            stackTrace = obj.optString("stackTrace", ""),
                            appVersion = obj.optString("appVersion", BuildConfig.VERSION_NAME),
                            versionCode = obj.optLong("versionCode", BuildConfig.VERSION_CODE.toLong()),
                            deviceInfo = obj.optString("deviceInfo", ""),
                            breadcrumbs = obj.optString("breadcrumbs", "")
                        )
                    )
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to parse saved crash reports", e)
            emptyList()
        }
    }

    private fun digestHex(bytes: ByteArray, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(bytes)
        return digest.joinToString(":") { b -> "%02X".format(b) }
    }
}
