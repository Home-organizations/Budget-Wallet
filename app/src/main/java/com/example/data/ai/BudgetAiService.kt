package com.example.data.ai

import android.util.Log
import com.example.data.local.ChatMessageEntity
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "BudgetAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class BudgetToolType {
    SET_MONTHLY_INCOME,
    SET_EXTRA_INCENTIVES,
    UPDATE_SUB_ITEM_AMOUNT,
    ADJUST_SUB_ITEM_AMOUNT,
    ADD_SUB_ITEM,
    DELETE_SUB_ITEM,
    ADD_CATEGORY,
    GET_BUDGET_SUMMARY
}

data class BudgetToolAction(
    val type: BudgetToolType,
    val itemName: String? = null,
    val categoryName: String? = null,
    val amount: Double? = null,
    val delta: Double? = null,
    val colorHex: String? = null
)

data class AiBudgetResult(
    val reply: String,
    val actions: List<BudgetToolAction>,
    val modelUsed: String,
    val latencyMs: Long
)

private val SYSTEM_INSTRUCTION_TEXT = """
أنت مساعد إدارة الميزانية المنزلية داخل تطبيق AsserWallet.
قواعد الأسلوب الصارمة (إلزامية):
- تحدث باللغة العربية المهنية والعملية والمباشرة والمختصرة فقط (أسلوب مصري أو فصحى مبسطة واضح).
- ممنوع منعاً باتاً استخدام أي ألقاب أو مجاملات أو مبالغات مثل: "سيدي الفاضل"، "سيدي العظيم"، "محاربي المفضل"، "محارب"، "المبجل"، "جنابك"، "سيادتك"، "مولاي"، أو أي عبارات مديح وتفخيم.
- ادخل في المعلومة الرقمية مباشرة بوضوح ودقة.
- استخدم رمز العملة «ج» والأرقام القياسية (مثل 20,200 ج).

قواعد الأدوات وتعديل الميزانية:
عندما يطلب المستخدم تعديل الدخل أو الحوافز الإضافية أو أي بند فرعي أو إضافة أو حذف بند أو قسم، أضف الإجراء المطلوب في مصفوفة actions بدقة:
1. setMonthlyIncome: تعديل الراتب الشهري الأساسي (ضع القيمة في amount).
2. setExtraIncentives: تعديل أو إضافة «حوافز إضافية من العمل» (ضع القيمة في amount، أو 0 لمسحها).
3. updateSubItemAmount: تعيين مبلغ جديد محدد لبند فرعي (ضع اسم البند الأقرب في itemName والمبلغ في amount).
4. adjustSubItemAmount: زيادة أو خصم مبلغ نسبي من بند فرعي (ضع itemName وقيمة موجبة أو سالبة في delta).
5. addSubItem: إضافة بند فرعي جديد داخل قسم رئيسي (ضع categoryName و itemName و amount).
6. deleteSubItem: حذف بند فرعي (ضع itemName).
7. addCategory: إضافة قسم رئيسي جديد (ضع categoryName و colorHex مثل #14B8A6).
8. getBudgetSummary: عند طلب ملخص أو تحليل الميزانية دون تعديل.

إذا كان السؤال نصيحة مالية أو تحليلاً دون أمر تعديل، اترك مصفوفة actions فارغة وأجب باختصار مستنداً إلى أرقام الميزانية الفعلية المرفقة فقط.
لا تخترع بنوداً أو أرقاماً غير موجودة في حالة الميزانية المرفقة.
""".trimIndent()

class BudgetAiService {

    private val responseSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(description = "Concise, professional Arabic reply with zero honorifics or flattery"),
            "actions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(
                            values = listOf(
                                "setMonthlyIncome",
                                "setExtraIncentives",
                                "updateSubItemAmount",
                                "adjustSubItemAmount",
                                "addSubItem",
                                "deleteSubItem",
                                "addCategory",
                                "getBudgetSummary"
                            ),
                            description = "Action tool name to execute against local Room database"
                        ),
                        "itemName" to Schema.string(description = "Target or new sub-item label", nullable = true),
                        "categoryName" to Schema.string(description = "Target or new category name", nullable = true),
                        "amount" to Schema.double(description = "Absolute amount in EGP", nullable = true),
                        "delta" to Schema.double(description = "Relative adjustment amount (+/-) in EGP", nullable = true),
                        "colorHex" to Schema.string(description = "Hex color for new category like #14B8A6", nullable = true)
                    ),
                    optionalProperties = listOf("itemName", "categoryName", "amount", "delta", "colorHex")
                ),
                description = "Zero or more mutations to execute immediately on the local budget database"
            )
        )
    )

    private fun createConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = this@BudgetAiService.responseSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = createConfig(level),
            systemInstruction = content { text(SYSTEM_INSTRUCTION_TEXT) }
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen rejects MINIMAL with HTTP 400; LOW minimizes latency safely.
        buildModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    suspend fun processBudgetMessage(
        userMessage: String,
        budgetSnapshotText: String,
        recentHistory: List<ChatMessageEntity>
    ): AiBudgetResult {
        try {
            FirebaseApp.getInstance()
        } catch (_: IllegalStateException) {
            throw IllegalStateException(
                "مساعد Gemini غير مفعّل في هذه النسخة لأن ملف google-services.json غير مضاف. أضف سر GOOGLE_SERVICES_JSON_BASE64 في GitHub Secrets وأعد البناء لتشغيل المساعد."
            )
        }
        val startMs = System.currentTimeMillis()
        var modelUsed = PRIMARY_MODEL

        val historyText = if (recentHistory.isEmpty()) {
            "لا توجد رسائل سابقة."
        } else {
            recentHistory.takeLast(8).joinToString("\n") { msg ->
                val sender = if (msg.role == "user") "المستخدم" else "المساعد"
                "$sender: ${msg.content}"
            }
        }

        val fullPrompt = """
حالة الميزانية الحالية:
$budgetSnapshotText

آخر رسائل المحادثة:
$historyText

رسالة المستخدم الجديدة:
$userMessage
        """.trimIndent()

        val rawJson = try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                streamJson(primaryModel, fullPrompt)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to $FALLBACK_MODEL", e)
            modelUsed = FALLBACK_MODEL
            withTimeout(FALLBACK_TIMEOUT_MS) {
                streamJson(fallbackModel, fullPrompt)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                DiagnosticLogger.log(
                    DiagnosticCategory.ERROR,
                    "AI call failed ($PRIMARY_MODEL): ${e.localizedMessage}",
                    System.currentTimeMillis() - startMs
                )
                throw e
            }
            Log.w(TAG, "Primary model transient error; falling back to $FALLBACK_MODEL", e)
            modelUsed = FALLBACK_MODEL
            withTimeout(FALLBACK_TIMEOUT_MS) {
                streamJson(fallbackModel, fullPrompt)
            }
        }

        val latency = System.currentTimeMillis() - startMs
        DiagnosticLogger.log(
            DiagnosticCategory.AI,
            "Gemini response via $modelUsed (${rawJson.length} chars)",
            latency
        )

        if (rawJson.isBlank()) {
            throw IllegalStateException("عاد المساعد برد فارغ. حاول مرة أخرى.")
        }

        val parsed = parseAiResponse(rawJson)
        return parsed.copy(modelUsed = modelUsed, latencyMs = latency)
    }

    private suspend fun streamJson(model: GenerativeModel, prompt: String): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    private fun parseAiResponse(rawJson: String): AiBudgetResult {
        val obj = JSONObject(rawJson)
        val reply = obj.optString("reply", "").trim()
        val actionsArray = obj.optJSONArray("actions")
        val actions = mutableListOf<BudgetToolAction>()

        if (actionsArray != null) {
            for (i in 0 until actionsArray.length()) {
                val item = actionsArray.optJSONObject(i) ?: continue
                val typeStr = item.optString("type", "")
                val type = when (typeStr) {
                    "setMonthlyIncome" -> BudgetToolType.SET_MONTHLY_INCOME
                    "setExtraIncentives" -> BudgetToolType.SET_EXTRA_INCENTIVES
                    "updateSubItemAmount" -> BudgetToolType.UPDATE_SUB_ITEM_AMOUNT
                    "adjustSubItemAmount" -> BudgetToolType.ADJUST_SUB_ITEM_AMOUNT
                    "addSubItem" -> BudgetToolType.ADD_SUB_ITEM
                    "deleteSubItem" -> BudgetToolType.DELETE_SUB_ITEM
                    "addCategory" -> BudgetToolType.ADD_CATEGORY
                    "getBudgetSummary" -> BudgetToolType.GET_BUDGET_SUMMARY
                    else -> continue
                }
                actions.add(
                    BudgetToolAction(
                        type = type,
                        itemName = item.optString("itemName").takeIf { it.isNotBlank() && it != "null" },
                        categoryName = item.optString("categoryName").takeIf { it.isNotBlank() && it != "null" },
                        amount = if (item.has("amount") && !item.isNull("amount")) item.optDouble("amount") else null,
                        delta = if (item.has("delta") && !item.isNull("delta")) item.optDouble("delta") else null,
                        colorHex = item.optString("colorHex").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }

        val cleanedReply = stripForbiddenHonorifics(reply)
            .ifBlank { "تم تنفيذ الطلب." }

        return AiBudgetResult(
            reply = cleanedReply,
            actions = actions,
            modelUsed = PRIMARY_MODEL,
            latencyMs = 0L
        )
    }

    private fun stripForbiddenHonorifics(text: String): String {
        val forbiddenPatterns = listOf(
            Regex("سيدي\\s+الفاضل[،,!]?\\s*"),
            Regex("سيدي\\s+العظيم[،,!]?\\s*"),
            Regex("محاربي\\s+المفضل[،,!]?\\s*"),
            Regex("يا\\s+محارب[،,!]?\\s*"),
            Regex("المبجل[،,!]?\\s*"),
            Regex("جنابك[،,!]?\\s*"),
            Regex("سيادتك[،,!]?\\s*"),
            Regex("مولاي[،,!]?\\s*")
        )
        var result = text
        forbiddenPatterns.forEach { regex ->
            result = result.replace(regex, "")
        }
        return result.trim()
    }
}
