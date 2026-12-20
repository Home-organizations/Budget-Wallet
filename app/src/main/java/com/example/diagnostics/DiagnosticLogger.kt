package com.example.diagnostics

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class DiagnosticCategory(val labelAr: String) {
    NAV("تنقل"),
    CLICK("تفاعل"),
    DB("قاعدة البيانات"),
    AI("الذكاء الاصطناعي"),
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
        val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)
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
    private const val MAX_ENTRIES = 80
    private val nextId = AtomicLong(1L)

    private val _snapshot = MutableStateFlow(DiagnosticSnapshot())
    val snapshot: StateFlow<DiagnosticSnapshot> = _snapshot.asStateFlow()

    private var dbDurationTotal = 0L
    private var dbCount = 0

    fun log(category: DiagnosticCategory, message: String, durationMs: Long? = null) {
        val entry = DiagnosticEntry(
            id = nextId.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            category = category,
            message = message,
            durationMs = durationMs
        )
        val suffix = durationMs?.let { " (${it}ms)" }.orEmpty()
        if (category == DiagnosticCategory.ERROR) {
            Log.e(TAG, "[${category.name}] $message$suffix")
        } else {
            Log.d(TAG, "[${category.name}] $message$suffix")
        }

        val runtime = Runtime.getRuntime()
        val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)
        val maxMb = runtime.maxMemory() / (1024L * 1024L)

        _snapshot.update { current ->
            val newEntries = (listOf(entry) + current.recentEntries).take(MAX_ENTRIES)
            var clicks = current.totalClicks
            var dbOps = current.totalDbOps
            var avgDb = current.avgDbLatencyMs
            var aiCalls = current.totalAiCalls
            var lastAi = current.lastAiLatencyMs
            var janks = current.jankFrameCount

            when (category) {
                DiagnosticCategory.CLICK -> clicks += 1
                DiagnosticCategory.DB -> {
                    dbOps += 1
                    if (durationMs != null) {
                        dbCount += 1
                        dbDurationTotal += durationMs
                        avgDb = dbDurationTotal / dbCount
                    }
                }
                DiagnosticCategory.AI -> {
                    aiCalls += 1
                    if (durationMs != null) lastAi = durationMs
                }
                DiagnosticCategory.FRAME -> janks += 1
                else -> Unit
            }

            current.copy(
                totalClicks = clicks,
                totalDbOps = dbOps,
                avgDbLatencyMs = avgDb,
                totalAiCalls = aiCalls,
                lastAiLatencyMs = lastAi,
                jankFrameCount = janks,
                usedHeapMb = usedMb,
                maxHeapMb = maxMb,
                recentEntries = newEntries
            )
        }
    }

    fun refreshMemory() {
        val runtime = Runtime.getRuntime()
        val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)
        val maxMb = runtime.maxMemory() / (1024L * 1024L)
        _snapshot.update { it.copy(usedHeapMb = usedMb, maxHeapMb = maxMb) }
    }

    fun clear() {
        dbDurationTotal = 0L
        dbCount = 0
        _snapshot.value = DiagnosticSnapshot()
        refreshMemory()
    }
}
