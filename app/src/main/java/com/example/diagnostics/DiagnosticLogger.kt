package com.example.diagnostics

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class DiagnosticCategory(val labelAr: String) {
    NAV("تنقل"),
    CLICK("تفاعل"),
    OPTION("خيار"),
    AVATAR("الصورة"),
    DB("قاعدة البيانات"),
    AI("الذكاء الاصطناعي"),
    REPORT("التقرير"),
    UPDATE("التحديث"),
    AUTH("الحساب"),
    FRAME("إطارات"),
    ERROR("خطأ")
}

data class DiagnosticEntry(
    val id: Long,
    val timestampMs: Long,
    val category: DiagnosticCategory,
    val message: String,
    val durationMs: Long? = null
) {
    fun formattedTime(): String {
        val formatter = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        return formatter.format(Date(timestampMs))
    }
}

data class DiagnosticSnapshot(
    val totalClicks: Int = 0,
    val totalDbOps: Int = 0,
    val avgDbLatencyMs: Long = 0L,
    val totalAiCalls: Int = 0,
    val lastAiLatencyMs: Long? = null,
    val jankFrameCount: Int = 0,
    val usedHeapMb: Long = 0L,
    val maxHeapMb: Long = 0L,
    val recentEntries: List<DiagnosticEntry> = emptyList()
)

object DiagnosticLogger {
    private const val TAG = "AsserWalletDiag"
    private const val MAX_ENTRIES = 250
    private const val PERSIST_FILE_NAME = "diagnostic_logs.json"

    private val lock = Any()
    private val nextId = AtomicLong(1L)
    private val persistExecutor = Executors.newSingleThreadExecutor()

    private val entriesDeque = ArrayDeque<DiagnosticEntry>(MAX_ENTRIES)
    private var totalClicks = 0
    private var totalDbOps = 0
    private var dbDurationTotal = 0L
    private var dbDurationCount = 0
    private var totalAiCalls = 0
    private var lastAiLatencyMs: Long? = null
    private var jankFrameCount = 0

    @Volatile
    private var appContext: Context? = null

    private val _snapshot = MutableStateFlow(DiagnosticSnapshot())
    val snapshot: StateFlow<DiagnosticSnapshot> = _snapshot.asStateFlow()

    // Strict redaction regexes so API keys / tokens never appear in logs or exported reports.
    private val GOOGLE_KEY_REGEX = Regex("AIza[0-9A-Za-z_\\-]{8,}")
    private val BEARER_REGEX = Regex("(?i)Bearer\\s+[0-9A-Za-z._\\-]{8,}")
    private val HEADER_KEY_REGEX = Regex("(?i)(x-goog-api-key|api[_-]?key)\\s*[:=]\\s*[^\\s,;\"']+")
    private val QUERY_KEY_REGEX = Regex("(?i)([?&]key=)[^&\\s]+")

    fun redactSecrets(raw: String): String {
        return raw
            .replace(GOOGLE_KEY_REGEX, "***")
            .replace(BEARER_REGEX, "Bearer ***")
            .replace(HEADER_KEY_REGEX) { mr -> "${mr.groupValues[1]}=***" }
            .replace(QUERY_KEY_REGEX) { mr -> "${mr.groupValues[1]}***" }
    }

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        persistExecutor.execute {
            runCatching { loadPersistedLogs(ctx) }
        }
        refreshMemory()
    }

    fun log(category: DiagnosticCategory, message: String, durationMs: Long? = null) {
        val safeMessage = redactSecrets(message)
        val now = System.currentTimeMillis()
        val entry = DiagnosticEntry(
            id = nextId.getAndIncrement(),
            timestampMs = now,
            category = category,
            message = safeMessage,
            durationMs = durationMs
        )

        val suffix = durationMs?.let { " (${it}ms)" }.orEmpty()
        if (category == DiagnosticCategory.ERROR) {
            Log.e(TAG, "[${category.name}] $safeMessage$suffix")
        } else {
            Log.d(TAG, "[${category.name}] $safeMessage$suffix")
        }

        val (usedMb, maxMb) = readMemoryMb()
        val updatedSnapshot = synchronized(lock) {
            entriesDeque.addFirst(entry)
            while (entriesDeque.size > MAX_ENTRIES) {
                entriesDeque.removeLast()
            }
            when (category) {
                DiagnosticCategory.CLICK -> totalClicks += 1
                DiagnosticCategory.DB -> {
                    totalDbOps += 1
                    if (durationMs != null) {
                        dbDurationCount += 1
                        dbDurationTotal += durationMs
                    }
                }
                DiagnosticCategory.AI -> {
                    totalAiCalls += 1
                    if (durationMs != null) lastAiLatencyMs = durationMs
                }
                DiagnosticCategory.FRAME -> jankFrameCount += 1
                else -> Unit
            }
            val avgDb = if (dbDurationCount > 0) dbDurationTotal / dbDurationCount else 0L
            DiagnosticSnapshot(
                totalClicks = totalClicks,
                totalDbOps = totalDbOps,
                avgDbLatencyMs = avgDb,
                totalAiCalls = totalAiCalls,
                lastAiLatencyMs = lastAiLatencyMs,
                jankFrameCount = jankFrameCount,
                usedHeapMb = usedMb,
                maxHeapMb = maxMb,
                recentEntries = entriesDeque.toList()
            )
        }
        _snapshot.value = updatedSnapshot

        // Persist critical/recent events safely off the main thread so logs survive quick restarts
        if (category == DiagnosticCategory.ERROR ||
            category == DiagnosticCategory.AUTH ||
            category == DiagnosticCategory.AVATAR ||
            category == DiagnosticCategory.AI ||
            category == DiagnosticCategory.REPORT ||
            category == DiagnosticCategory.UPDATE ||
            updatedSnapshot.recentEntries.size % 5 == 0
        ) {
            persistAsync(updatedSnapshot.recentEntries)
        }
    }

    fun recordJankFrame(frameMs: Long) {
        log(DiagnosticCategory.FRAME, "Slow frame detected", frameMs)
    }

    fun logFirebaseStartupCheck(
        hasGoogleAppId: Boolean,
        hasDefaultWebClientId: Boolean,
        firebaseAppsCount: Int,
        firebaseReady: Boolean,
        googleSignInConfigured: Boolean,
        reason: String
    ) {
        log(
            DiagnosticCategory.AUTH,
            "Startup Firebase check: firebaseReady=$firebaseReady googleSignInConfigured=$googleSignInConfigured " +
                "hasGoogleAppId=$hasGoogleAppId hasDefaultWebClientId=$hasDefaultWebClientId " +
                "firebaseAppsCount=$firebaseAppsCount reason=$reason"
        )
    }

    fun refreshMemory() {
        val (usedMb, maxMb) = readMemoryMb()
        _snapshot.update { it.copy(usedHeapMb = usedMb, maxHeapMb = maxMb) }
    }

    fun clear() {
        val (usedMb, maxMb) = readMemoryMb()
        synchronized(lock) {
            entriesDeque.clear()
            totalClicks = 0
            totalDbOps = 0
            dbDurationTotal = 0L
            dbDurationCount = 0
            totalAiCalls = 0
            lastAiLatencyMs = null
            jankFrameCount = 0
        }
        _snapshot.value = DiagnosticSnapshot(usedHeapMb = usedMb, maxHeapMb = maxMb)
        appContext?.let { ctx ->
            persistExecutor.execute {
                runCatching { File(ctx.filesDir, PERSIST_FILE_NAME).delete() }
            }
        }
    }

    private fun readMemoryMb(): Pair<Long, Long> {
        val runtime = Runtime.getRuntime()
        val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)
        val maxMb = runtime.maxMemory() / (1024L * 1024L)
        return usedMb to maxMb
    }

    private fun persistAsync(entries: List<DiagnosticEntry>) {
        val ctx = appContext ?: return
        persistExecutor.execute {
            runCatching {
                val arr = JSONArray()
                entries.take(MAX_ENTRIES).forEach { e ->
                    arr.put(
                        JSONObject().apply {
                            put("id", e.id)
                            put("ts", e.timestampMs)
                            put("cat", e.category.name)
                            put("msg", e.message)
                            if (e.durationMs != null) put("dur", e.durationMs)
                        }
                    )
                }
                val file = File(ctx.filesDir, PERSIST_FILE_NAME)
                val tmp = File(ctx.filesDir, "$PERSIST_FILE_NAME.tmp")
                tmp.writeText(arr.toString(), Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(arr.toString(), Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    private fun loadPersistedLogs(ctx: Context) {
        val file = File(ctx.filesDir, PERSIST_FILE_NAME)
        if (!file.exists() || file.length() == 0L) return
        val arr = JSONArray(file.readText(Charsets.UTF_8))
        val loaded = mutableListOf<DiagnosticEntry>()
        var maxId = 0L
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val catName = obj.optString("cat", "CLICK")
            val cat = runCatching { DiagnosticCategory.valueOf(catName) }
                .getOrDefault(DiagnosticCategory.CLICK)
            val id = obj.optLong("id", i + 1L)
            if (id > maxId) maxId = id
            val dur = if (obj.has("dur") && !obj.isNull("dur")) obj.optLong("dur") else null
            loaded.add(
                DiagnosticEntry(
                    id = id,
                    timestampMs = obj.optLong("ts", System.currentTimeMillis()),
                    category = cat,
                    message = redactSecrets(obj.optString("msg", "")),
                    durationMs = dur
                )
            )
        }
        if (loaded.isEmpty()) return
        val (usedMb, maxMb) = readMemoryMb()
        val merged = synchronized(lock) {
            val currentLive = entriesDeque.toList()
            val usedIds = mutableSetOf<Long>()
            val combined = mutableListOf<DiagnosticEntry>()

            currentLive.forEach { entry ->
                if (usedIds.add(entry.id)) {
                    combined.add(entry)
                }
            }

            if (maxId >= nextId.get()) nextId.set(maxId + 1L)

            loaded.forEach { entry ->
                val isDuplicateContent = combined.any {
                    it.timestampMs == entry.timestampMs &&
                        it.category == entry.category &&
                        it.message == entry.message
                }
                if (isDuplicateContent) return@forEach
                val uniqueId = if (usedIds.add(entry.id)) {
                    entry.id
                } else {
                    var candidate = nextId.getAndIncrement()
                    while (!usedIds.add(candidate)) {
                        candidate = nextId.getAndIncrement()
                    }
                    candidate
                }
                combined.add(if (uniqueId == entry.id) entry else entry.copy(id = uniqueId))
            }

            entriesDeque.clear()
            combined
                .sortedByDescending { it.timestampMs }
                .take(MAX_ENTRIES)
                .forEach { entriesDeque.addLast(it) }

            DiagnosticSnapshot(
                totalClicks = totalClicks,
                totalDbOps = totalDbOps,
                avgDbLatencyMs = if (dbDurationCount > 0) dbDurationTotal / dbDurationCount else 0L,
                totalAiCalls = totalAiCalls,
                lastAiLatencyMs = lastAiLatencyMs,
                jankFrameCount = jankFrameCount,
                usedHeapMb = usedMb,
                maxHeapMb = maxMb,
                recentEntries = entriesDeque.toList()
            )
        }
        _snapshot.value = merged
    }
}
