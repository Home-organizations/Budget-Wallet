package com.example.data.ai

import android.util.Log
import com.example.data.local.ChatMessageEntity
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder

private const val TAG = "BudgetAiService"
const val DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"
const val FALLBACK_GEMINI_MODEL = "gemini-3.5-flash-lite"
val SUGGESTED_GEMINI_MODELS = listOf(
    "gemini-3.8-flash",
    "gemini-3.5-flash-lite",
    "gemini-3.1-flash-lite"
)

private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private const val CONNECT_TIMEOUT_MS = 15_000
private const val READ_TIMEOUT_MS = 35_000

class MissingGeminiApiKeyException : IllegalStateException(
    "أضف مفتاح Gemini API من الإعدادات لتفعيل مساعد الميزانية الذكي."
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

private class GeminiHttpException(
    val statusCode: Int,
    val errorBody: String
) : IOException("Gemini API HTTP $statusCode: $errorBody")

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

إذا كان السؤال نصيحة مالية أو تحليلاً أو مقارنة مع شهور سابقة دون أمر تعديل، اترك مصفوفة actions فارغة وأجب باختصار مستنداً إلى أرقام الميزانية الفعلية وتاريخ الشهور المرفق فقط.
انتبه لحالة الاستلام للراتب والحوافز (محصّل فعلياً مقابل متوقع) وتواريخ الاستحقاق والسداد وحالة إقفال الشهر وتكرار كل التزام (مرة واحدة فقط مقابل مكرر شهرياً أو كل شهرين/ربع سنوي/نصف سنوي/سنوياً) عند الإجابة والتنبؤ بالشهور القادمة.
لا تخترع بنوداً أو أرقاماً غير موجودة في حالة الميزانية المرفقة.
""".trimIndent()

/**
 * Connects directly to the Gemini REST API using the user's on-device API key.
 * Zero Firebase / google-services.json dependency required.
 */
class BudgetAiService {

    suspend fun processBudgetMessage(
        apiKey: String,
        modelName: String,
        userMessage: String,
        budgetSnapshotText: String,
        recentHistory: List<ChatMessageEntity>,
        multiMonthHistoryText: String = ""
    ): AiBudgetResult {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            throw MissingGeminiApiKeyException()
        }

        val primaryModel = normalizeModelName(modelName)
        val startMs = System.currentTimeMillis()
        var modelUsed = primaryModel

        val historyText = if (recentHistory.isEmpty()) {
            "لا توجد رسائل سابقة."
        } else {
            recentHistory.takeLast(8).joinToString("\n") { msg ->
                val sender = if (msg.role == "user") "المستخدم" else "المساعد"
                "$sender: ${msg.content}"
            }
        }

        val historySection = if (multiMonthHistoryText.isNotBlank()) {
            "\n\nملخص الشهور الأخرى والتاريخ المالي:\n$multiMonthHistoryText"
        } else {
            ""
        }

        val fullPrompt = """
حالة الميزانية للشهر النشط:
$budgetSnapshotText$historySection

آخر رسائل المحادثة:
$historyText

رسالة المستخدم الجديدة:
$userMessage
        """.trimIndent()

        val requestPayload = buildRequestBody(fullPrompt)
        DiagnosticLogger.log(
            DiagnosticCategory.AI,
            "Request started: model=$primaryModel promptChars=${fullPrompt.length} history=${recentHistory.size}"
        )

        val rawJson = try {
            callGeminiRest(cleanKey, primaryModel, requestPayload)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val shouldFallback = primaryModel != FALLBACK_GEMINI_MODEL && isTransientFailure(e)
            if (!shouldFallback) {
                DiagnosticLogger.log(
                    DiagnosticCategory.ERROR,
                    "[AI] Call failed ($primaryModel): ${e.javaClass.simpleName}: ${e.localizedMessage}",
                    System.currentTimeMillis() - startMs
                )
                throw IllegalStateException(formatUserErrorMessage(e, primaryModel), e)
            }
            Log.w(TAG, "Primary model $primaryModel failed transiently; falling back to $FALLBACK_GEMINI_MODEL", e)
            DiagnosticLogger.log(
                DiagnosticCategory.AI,
                "Retrying with fallback model=$FALLBACK_GEMINI_MODEL after ${e.javaClass.simpleName}"
            )
            modelUsed = FALLBACK_GEMINI_MODEL
            try {
                callGeminiRest(cleanKey, FALLBACK_GEMINI_MODEL, requestPayload)
            } catch (fallbackErr: CancellationException) {
                throw fallbackErr
            } catch (fallbackErr: Exception) {
                DiagnosticLogger.log(
                    DiagnosticCategory.ERROR,
                    "[AI] Fallback failed ($FALLBACK_GEMINI_MODEL): ${fallbackErr.javaClass.simpleName}: ${fallbackErr.localizedMessage}",
                    System.currentTimeMillis() - startMs
                )
                throw IllegalStateException(formatUserErrorMessage(fallbackErr, FALLBACK_GEMINI_MODEL), fallbackErr)
            }
        }

        val latency = System.currentTimeMillis() - startMs
        if (rawJson.isBlank()) {
            DiagnosticLogger.log(DiagnosticCategory.ERROR, "[AI] Empty response via $modelUsed", latency)
            throw IllegalStateException("عاد المساعد برد فارغ. حاول مرة أخرى.")
        }

        val parsed = parseAiResponse(rawJson)
        DiagnosticLogger.log(
            DiagnosticCategory.AI,
            "Response OK via $modelUsed (${rawJson.length} chars, actions=${parsed.actions.size})",
            latency
        )
        return parsed.copy(modelUsed = modelUsed, latencyMs = latency)
    }

    private suspend fun callGeminiRest(
        apiKey: String,
        modelName: String,
        payloadJson: String
    ): String = withContext(Dispatchers.IO) {
        val encodedModel = URLEncoder.encode(modelName, "UTF-8")
        val endpoint = URL("$GEMINI_API_BASE/$encodedModel:generateContent")
        var connection: HttpURLConnection? = null
        try {
            connection = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
            }

            connection.outputStream.use { out ->
                out.write(payloadJson.toByteArray(Charsets.UTF_8))
                out.flush()
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                throw GeminiHttpException(code, body)
            }

            extractTextFromGeminiResponse(body)
        } finally {
            connection?.disconnect()
        }
    }

    private fun buildRequestBody(prompt: String): String {
        val actionTypeEnum = JSONArray(
            listOf(
                "setMonthlyIncome",
                "setExtraIncentives",
                "updateSubItemAmount",
                "adjustSubItemAmount",
                "addSubItem",
                "deleteSubItem",
                "addCategory",
                "getBudgetSummary"
            )
        )

        val actionProperties = JSONObject().apply {
            put(
                "type",
                JSONObject()
                    .put("type", "STRING")
                    .put("enum", actionTypeEnum)
                    .put("description", "Action tool name to execute against local Room database")
            )
            put("itemName", JSONObject().put("type", "STRING").put("nullable", true))
            put("categoryName", JSONObject().put("type", "STRING").put("nullable", true))
            put("amount", JSONObject().put("type", "NUMBER").put("nullable", true))
            put("delta", JSONObject().put("type", "NUMBER").put("nullable", true))
            put("colorHex", JSONObject().put("type", "STRING").put("nullable", true))
        }

        val responseSchema = JSONObject().apply {
            put("type", "OBJECT")
            put(
                "properties",
                JSONObject()
                    .put(
                        "reply",
                        JSONObject()
                            .put("type", "STRING")
                            .put("description", "Concise, professional Arabic reply with zero honorifics or flattery")
                    )
                    .put(
                        "actions",
                        JSONObject()
                            .put("type", "ARRAY")
                            .put(
                                "items",
                                JSONObject()
                                    .put("type", "OBJECT")
                                    .put("properties", actionProperties)
                                    .put("required", JSONArray(listOf("type")))
                            )
                    )
            )
            put("required", JSONArray(listOf("reply", "actions")))
        }

        return JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", SYSTEM_INSTRUCTION_TEXT))
                )
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                )
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("responseSchema", responseSchema)
                    .put("maxOutputTokens", 4096)
                    .put("temperature", 0.2)
            )
        }.toString()
    }

    private fun extractTextFromGeminiResponse(responseBody: String): String {
        val root = JSONObject(responseBody)
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason", "")
            if (!blockReason.isNullOrBlank()) {
                throw IllegalStateException("تم رفض الطلب من سياسة الأمان ($blockReason).")
            }
            return ""
        }
        val first = candidates.optJSONObject(0) ?: return ""
        val parts = first.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val buffer = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            // Skip any internal thought parts if a thinking model emits them.
            if (part.optBoolean("thought", false)) continue
            val text = part.optString("text", "")
            if (text.isNotEmpty()) {
                buffer.append(text)
            }
        }
        return stripMarkdownCodeFences(buffer.toString())
    }

    private fun stripMarkdownCodeFences(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            val firstNewline = text.indexOf('\n')
            if (firstNewline >= 0) {
                text = text.substring(firstNewline + 1)
            }
            if (text.endsWith("```")) {
                text = text.removeSuffix("```")
            }
        }
        return text.trim()
    }

    private fun isTransientFailure(e: Exception): Boolean {
        return when (e) {
            is SocketTimeoutException -> true
            is GeminiHttpException -> e.statusCode in setOf(429, 500, 503, 504)
            else -> false
        }
    }

    private fun formatUserErrorMessage(e: Exception, modelName: String): String {
        if (e is SocketTimeoutException) {
            return "انتهت مهلة الاتصال بخادم Gemini. تحقق من الإنترنت وحاول مجدداً."
        }
        if (e is GeminiHttpException) {
            val apiMsg = runCatching {
                JSONObject(e.errorBody).optJSONObject("error")?.optString("message", "").orEmpty()
            }.getOrDefault("")
            return when (e.statusCode) {
                400 -> "طلب غير صالح أو اسم النموذج «$modelName» غير مدعوم. راجع الإعدادات.${if (apiMsg.isNotBlank()) "\n($apiMsg)" else ""}"
                401, 403 -> "مفتاح Gemini API غير صحيح أو غير مصرّح له. تحقق من المفتاح في الإعدادات."
                404 -> "النموذج «$modelName» غير متوفر. جرّب $DEFAULT_GEMINI_MODEL أو $FALLBACK_GEMINI_MODEL من الإعدادات."
                429 -> "تم تجاوز حد الطلبات (Quota/Rate Limit) لمفتاح API مؤقتاً. حاول بعد قليل."
                500, 503, 504 -> "خدمة Gemini مزدحمة مؤقتاً (HTTP ${e.statusCode}). حاول مرة أخرى."
                else -> "فشل الاتصال بـ Gemini (HTTP ${e.statusCode}).${if (apiMsg.isNotBlank()) "\n$apiMsg" else ""}"
            }
        }
        return e.localizedMessage?.takeIf { it.isNotBlank() }
            ?: "تعذر الاتصال بمساعد Gemini. تحقق من الإنترنت وإعدادات المفتاح."
    }

    private fun normalizeModelName(raw: String): String {
        return raw.trim()
            .removePrefix("models/")
            .ifBlank { DEFAULT_GEMINI_MODEL }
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
            modelUsed = DEFAULT_GEMINI_MODEL,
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
