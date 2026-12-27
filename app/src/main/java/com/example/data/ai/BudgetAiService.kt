package com.example.data.ai

import android.util.Base64
import android.util.Log
import com.example.data.local.ChatMessageEntity
import com.example.data.local.isValidYearMonth
import com.example.data.local.nextYearMonth
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "BudgetAiService"
const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"
val SUPPORTED_GEMINI_MODELS = listOf(
    "gemini-3.5-flash-lite",
    "gemini-3.1-flash-lite",
    "gemini-2.5-flash-lite"
)
private const val PRIMARY_MODEL = DEFAULT_GEMINI_MODEL
private const val FALLBACK_MODEL = "gemini-3.1-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 28_000L
private const val FALLBACK_TIMEOUT_MS = 30_000L
private const val STATEMENT_PRIMARY_TIMEOUT_MS = 32_000L
private const val STATEMENT_FALLBACK_TIMEOUT_MS = 35_000L

private val geminiHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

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
    SET_INCOME_ENTRY,
    UPDATE_SUB_ITEM_AMOUNT,
    ADJUST_SUB_ITEM_AMOUNT,
    ADD_SUB_ITEM,
    DELETE_SUB_ITEM,
    ADD_CATEGORY,
    GET_BUDGET_SUMMARY
}

data class BudgetToolAction(
    val type: BudgetToolType,
    val incomeEntryId: Long? = null,
    val itemName: String? = null,
    val categoryName: String? = null,
    val incomeType: String? = null,
    val amount: Double? = null,
    val delta: Double? = null,
    val colorHex: String? = null,
    val isReceived: Boolean? = null,
    val isRecurring: Boolean? = null,
    val isInstallment: Boolean? = null,
    val installmentTotalMonths: Int? = null,
    val dueDayOfMonth: Int? = null,
    val applyToFutureMonths: Boolean = false
)

data class AiBudgetResult(
    val reply: String,
    val actions: List<BudgetToolAction>,
    val modelUsed: String,
    val latencyMs: Long,
    val usedFallback: Boolean = false,
    val fallbackNotice: String? = null
)

private val SYSTEM_INSTRUCTION_TEXT = """
أنت مساعد إدارة الميزانية المنزلية داخل تطبيق AsserWallet.
قواعد الحسابات الصارمة (مصدر الحقيقة الوحيد - إلزامي):
- ممنوع منعاً باتاً إجراء أي عمليات جمع أو طرح أو حساب ذهني للإجماليات أو الفائض أو العجز داخل ردك النصي.
- جميع الأرقام الإجمالية محسوبة مسبقاً بدقة في Kotlin/Room ومرفقة لك في كائن JSON:
  * totalExpectedIncome (إجمالي الدخل المتوقع)
  * actualReceivedIncome (الدخل المحصل فعلياً)
  * totalCommitments (إجمالي الالتزامات)
  * actualPaid (المدفوع فعلياً)
  * unpaidCommitments (المتبقي للسداد)
  * expectedBalance (الوضع المتوقع = المتوقع - الالتزامات)
  * actualCashBalance (الوضع الفعلي الكاش = المحصل - المدفوع)
- انقل هذه الأرقام كما هي بالضبط فقط دون تعديل أو استنتاج، أو اكتفِ بشرح التعديل المنفذ وسيضيف التطبيق ملخص الرصيد المحدث تلقائياً بعد تنفيذ الأدوات.
- عند تعديل حافز أو دخل إضافي: استخدم setIncomeEntry (أو setExtraIncentives) بقيمة الاستبدال الكاملة الجديدة فقط — لا تجمع القيمة الجديدة مع القديمة أبداً.

قواعد الأسلوب:
- تحدث باللغة العربية العملية والمباشرة والمختصرة فقط.
- ممنوع استخدام أي ألقاب أو مجاملات أو مبالغات.
- استخدم رمز العملة «ج» والأرقام القياسية (مثل 20,200 ج).

قواعد الأدوات:
1. setMonthlyIncome: تعديل الراتب الأساسي (amount).
2. setExtraIncentives: استبدال قيمة «حوافز إضافية من العمل» (amount، أو 0 لمسحها، وisReceived).
3. setIncomeEntry: استبدال أو إضافة بند دخل إضافي محدد (incomeEntryId إن كان موجوداً، itemName، incomeType، amount، isReceived). لا يُجمع أبداً بل يُستبدل.
4. updateSubItemAmount: تعيين مبلغ جديد لبند فرعي (itemName، amount، وapplyToFutureMonths عند طلب التعديل للشهور القادمة).
5. adjustSubItemAmount: زيادة أو خصم نسبي من بند فرعي (itemName، delta، وapplyToFutureMonths).
6. addSubItem: إضافة بند فرعي جديد (categoryName، itemName، amount، وخيارات isRecurring/isInstallment/installmentTotalMonths/dueDayOfMonth).
7. deleteSubItem: حذف بند فرعي (itemName).
8. addCategory: إضافة قسم رئيسي (categoryName، colorHex).
9. getBudgetSummary: عند طلب ملخص الميزانية دون تعديل.
""".trimIndent()

private val STATEMENT_SYSTEM_INSTRUCTION = """
أنت محلل كشوف حسابات بنكية وبطاقات ائتمان البنك الأهلي المصري (NBE) ورسائل SMS البنكية باللغتين العربية والإنجليزية.
مهمتك استخراج البيانات الرقمية بدقة من الصورة أو ملف PDF المرفق وإرجاعها بصيغة JSON فقط:
1. ابحث عن أقساط RLOP أو خطط التقسيط: اسم التاجر (merchant)، رقم القسط الحالي (currentInstallment)، إجمالي عدد الأقساط (totalInstallments)، عدد الشهور المتبقية (remainingMonths)، وقيمة القسط الشهري (amount).
2. احسب أو استخرج المعاملات بعد يوم الإقفال (يوم 20 من الشهر) إن ظهرت (postCutoffTotal).
3. استخرج إجمالي المبلغ المستحق للدورة القادمة يوم 20 (totalDueAmount) وتاريخ الاستحقاق (statementDueDate).
4. لا تخترع أي معاملات غير ظاهرة في المرفق؛ إذا لم يظهر حقل اتركه null أو مصفوفة فارغة.
5. اكتب summaryAr مختصراً ومباشراً باللغة العربية يوضح ما تم استخراجه.
""".trimIndent()

class BudgetAiService(
    private val personalApiKeyProvider: () -> String = { "" },
    private val selectedModelProvider: () -> String = { DEFAULT_GEMINI_MODEL }
) {

    private val chatResponseSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(description = "Concise, factual Arabic reply with zero mental arithmetic or honorifics"),
            "actions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(
                            values = listOf(
                                "setMonthlyIncome",
                                "setExtraIncentives",
                                "setIncomeEntry",
                                "updateSubItemAmount",
                                "adjustSubItemAmount",
                                "addSubItem",
                                "deleteSubItem",
                                "addCategory",
                                "getBudgetSummary"
                            ),
                            description = "Action tool name to execute against local Room database"
                        ),
                        "incomeEntryId" to Schema.long(description = "Exact ID of an existing income entry when updating it", nullable = true),
                        "itemName" to Schema.string(description = "Target or new sub-item/income label", nullable = true),
                        "categoryName" to Schema.string(description = "Target or new category name", nullable = true),
                        "incomeType" to Schema.string(description = "Income category type in Arabic", nullable = true),
                        "amount" to Schema.double(description = "Exact replacement absolute amount in EGP", nullable = true),
                        "delta" to Schema.double(description = "Relative adjustment (+/-) in EGP", nullable = true),
                        "colorHex" to Schema.string(description = "Hex color for new category", nullable = true),
                        "isReceived" to Schema.boolean(description = "Whether income entry is already received as cash", nullable = true),
                        "isRecurring" to Schema.boolean(description = "True if monthly recurring commitment", nullable = true),
                        "isInstallment" to Schema.boolean(description = "True if fixed-term installment", nullable = true),
                        "installmentTotalMonths" to Schema.integer(description = "Total months for installment", nullable = true),
                        "dueDayOfMonth" to Schema.integer(description = "Due day of month 1..31", nullable = true),
                        "applyToFutureMonths" to Schema.boolean(description = "True to update all future months sharing this series", nullable = true)
                    ),
                    optionalProperties = listOf(
                        "incomeEntryId",
                        "itemName",
                        "categoryName",
                        "incomeType",
                        "amount",
                        "delta",
                        "colorHex",
                        "isReceived",
                        "isRecurring",
                        "isInstallment",
                        "installmentTotalMonths",
                        "dueDayOfMonth",
                        "applyToFutureMonths"
                    )
                ),
                description = "Zero or more mutations to execute against the Room database"
            )
        )
    )

    private val statementResponseSchema = Schema.obj(
        properties = mapOf(
            "statementDueDate" to Schema.string(description = "Due date text if visible (e.g. 2027-01-20)", nullable = true),
            "totalDueAmount" to Schema.double(description = "Total amount due for next cycle (day 20)", nullable = true),
            "postCutoffTotal" to Schema.double(description = "Total transactions made after cutoff day 20", nullable = true),
            "rlopInstallments" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "merchant" to Schema.string(description = "Merchant or installment name"),
                        "currentInstallment" to Schema.integer(description = "Current installment number X from X OF Y", nullable = true),
                        "totalInstallments" to Schema.integer(description = "Total installments Y from X OF Y", nullable = true),
                        "remainingMonths" to Schema.integer(description = "Remaining months including/after this cycle", nullable = true),
                        "amount" to Schema.double(description = "Monthly installment amount in EGP")
                    ),
                    optionalProperties = listOf("currentInstallment", "totalInstallments", "remainingMonths")
                ),
                description = "Extracted RLOP installment rows"
            ),
            "summaryAr" to Schema.string(description = "Short direct Arabic summary of extracted items")
        ),
        optionalProperties = listOf("statementDueDate", "totalDueAmount", "postCutoffTotal")
    )

    private fun createConfig(schema: Schema, level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        instruction: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = createConfig(schema, level),
        systemInstruction = content { text(instruction) }
    )

    private val primaryChatModel by lazy {
        buildModel(PRIMARY_MODEL, ThinkingLevel.LOW, chatResponseSchema, SYSTEM_INSTRUCTION_TEXT)
    }

    private val fallbackChatModel by lazy {
        buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, chatResponseSchema, SYSTEM_INSTRUCTION_TEXT)
    }

    private val primaryStatementModel by lazy {
        buildModel(PRIMARY_MODEL, ThinkingLevel.LOW, statementResponseSchema, STATEMENT_SYSTEM_INSTRUCTION)
    }

    private val fallbackStatementModel by lazy {
        buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, statementResponseSchema, STATEMENT_SYSTEM_INSTRUCTION)
    }

    private fun resolvePersonalApiKey(): String = personalApiKeyProvider().trim()

    private fun resolveSelectedModel(modelOverride: String? = null): String {
        val raw = (modelOverride ?: selectedModelProvider()).trim().removePrefix("models/")
        return if (raw.isBlank() || raw == "gemini-4-hydrogen") {
            DEFAULT_GEMINI_MODEL
        } else {
            raw
        }
    }

    private fun resolveFallbackModel(primary: String): String {
        return when (primary) {
            "gemini-3.1-flash-lite" -> "gemini-2.5-flash-lite"
            "gemini-2.5-flash-lite" -> "gemini-3.5-flash-lite"
            else -> FALLBACK_MODEL
        }
    }

    private fun ensureFirebaseReady() {
        try {
            FirebaseApp.getInstance()
        } catch (_: IllegalStateException) {
            throw IllegalStateException(
                "مساعد Gemini غير مفعّل حالياً. أضف مفتاح Gemini API الشخصي من (الإعدادات ← مفتاح Gemini الشخصي) ليعمل مباشرة على حسابك وحدك دون مشاركة وحداتك."
            )
        }
    }

    /**
     * Lightweight connection test for the user's personal Gemini API key & selected model.
     * Returns latency in ms + model name on success, or exact HTTP error details on failure.
     */
    suspend fun testPersonalApiKey(
        apiKey: String,
        modelName: String
    ): Result<Pair<Long, String>> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val cleanModel = modelName.trim().removePrefix("models/").ifBlank { DEFAULT_GEMINI_MODEL }
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("أدخل مفتاح Gemini API أولاً قبل الاختبار."))
        }
        val startMs = System.currentTimeMillis()
        DiagnosticLogger.log(DiagnosticCategory.AI, "TEST ping -> $cleanModel (keyLen=${cleanKey.length})")
        try {
            val parts = JSONArray().put(JSONObject().put("text", "Reply strictly with: OK"))
            val bodyJson = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().apply {
                            put("role", "user")
                            put("parts", parts)
                        }
                    )
                )
                put("generationConfig", JSONObject().put("maxOutputTokens", 16))
            }.toString()

            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent")
                .addHeader("Content-Type", "application/json; charset=UTF-8")
                .addHeader("x-goog-api-key", cleanKey)
                .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            geminiHttpClient.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - startMs
                val code = response.code
                val respText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val apiMsg = extractApiErrorMessage(respText)
                    DiagnosticLogger.log(
                        DiagnosticCategory.AI,
                        "TEST failed HTTP $code model=$cleanModel: $apiMsg",
                        latency
                    )
                    return@withContext Result.failure(
                        IllegalStateException("فشل الاختبار (HTTP $code • $cleanModel): $apiMsg")
                    )
                }
                DiagnosticLogger.log(
                    DiagnosticCategory.AI,
                    "TEST OK HTTP $code model=$cleanModel",
                    latency
                )
                Result.success(latency to cleanModel)
            }
        } catch (e: IOException) {
            val latency = System.currentTimeMillis() - startMs
            val msg = e.localizedMessage ?: e.javaClass.simpleName
            DiagnosticLogger.log(DiagnosticCategory.AI, "TEST IO error model=$cleanModel: $msg", latency)
            Result.failure(IllegalStateException("خطأ شبكة أثناء الاختبار: $msg"))
        } catch (e: Exception) {
            val latency = System.currentTimeMillis() - startMs
            val msg = e.localizedMessage ?: e.javaClass.simpleName
            DiagnosticLogger.log(DiagnosticCategory.AI, "TEST error model=$cleanModel: $msg", latency)
            Result.failure(IllegalStateException(msg))
        }
    }

    private fun extractApiErrorMessage(rawError: String): String {
        val redacted = DiagnosticLogger.redactSecrets(rawError)
        return runCatching {
            JSONObject(redacted).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("").ifBlank { redacted.take(220) }
    }

    private suspend fun callDirectGeminiRest(
        apiKey: String,
        modelName: String,
        systemInstruction: String,
        parts: JSONArray
    ): String = withContext(Dispatchers.IO) {
        val callStart = System.currentTimeMillis()
        val bodyJson = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", parts)
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("maxOutputTokens", 4096)
                }
            )
        }.toString()

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
            .addHeader("Content-Type", "application/json; charset=UTF-8")
            // Send user-supplied key strictly via HTTP header (never in URL query string).
            .addHeader("x-goog-api-key", apiKey)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        DiagnosticLogger.log(DiagnosticCategory.AI, "REST -> $modelName (keyLen=${apiKey.length})")
        try {
            geminiHttpClient.newCall(request).execute().use { response ->
                val latency = System.currentTimeMillis() - callStart
                val code = response.code
                val responseText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val apiMsg = extractApiErrorMessage(responseText)
                    DiagnosticLogger.log(
                        DiagnosticCategory.AI,
                        "REST HTTP $code model=$modelName: $apiMsg",
                        latency
                    )
                    if (code == 401 || code == 403) {
                        throw IllegalStateException("مفتاح Gemini API غير صالح أو مقيّد (HTTP $code): $apiMsg")
                    }
                    if (code == 404) {
                        val suggestion = if (modelName == DEFAULT_GEMINI_MODEL) {
                            "جرّب gemini-3.1-flash-lite أو نموذجاً آخر من الإعدادات."
                        } else {
                            "اختر $DEFAULT_GEMINI_MODEL من الإعدادات."
                        }
                        throw IllegalStateException("النموذج «$modelName» غير متاح (HTTP 404). $suggestion ($apiMsg)")
                    }
                    if (code == 429 || code == 503 || code == 504) {
                        throw RestTransientException("HTTP $code ($modelName): $apiMsg")
                    }
                    throw IllegalStateException("خطأ من Gemini (HTTP $code • $modelName): $apiMsg")
                }

                DiagnosticLogger.log(
                    DiagnosticCategory.AI,
                    "REST OK HTTP $code model=$modelName (${responseText.length}B)",
                    latency
                )

                val root = JSONObject(responseText)
                val candidates = root.optJSONArray("candidates")
                val firstParts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                val sb = StringBuilder()
                if (firstParts != null) {
                    for (i in 0 until firstParts.length()) {
                        val text = firstParts.optJSONObject(i)?.optString("text").orEmpty()
                        if (text.isNotBlank()) sb.append(text)
                    }
                }
                sb.toString().trim()
            }
        } catch (e: IOException) {
            val latency = System.currentTimeMillis() - callStart
            val msg = e.localizedMessage ?: e.javaClass.simpleName
            DiagnosticLogger.log(DiagnosticCategory.AI, "REST IO failure model=$modelName: $msg", latency)
            throw IllegalStateException("فشل الاتصال بـ Gemini ($modelName): $msg")
        }
    }

    private class RestTransientException(message: String) : Exception(message)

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
        compactBudgetJson: String,
        recentHistory: List<ChatMessageEntity>,
        modelOverride: String? = null
    ): AiBudgetResult {
        val personalKey = resolvePersonalApiKey()
        val usingPersonalKey = personalKey.isNotBlank()
        if (!usingPersonalKey) {
            ensureFirebaseReady()
        }
        val startMs = System.currentTimeMillis()
        val primaryModel = resolveSelectedModel(modelOverride)
        val fallbackModel = resolveFallbackModel(primaryModel)
        var modelUsed = primaryModel
        var usedFallback = false

        // Keep only the last 6 concise turns to minimize prompt bloat & latency.
        val historyText = if (recentHistory.isEmpty()) {
            "لا يوجد."
        } else {
            recentHistory.takeLast(6).joinToString("\n") { msg ->
                val sender = if (msg.role == "user") "U" else "A"
                val snippet = msg.content.replace("\n", " ").take(240)
                "$sender: $snippet"
            }
        }

        val fullPrompt = """
BUDGET_JSON_SSOT:
$compactBudgetJson

RECENT_TURNS:
$historyText

USER_MESSAGE:
$userMessage
        """.trimIndent()

        val rawJson = if (usingPersonalKey) {
            val parts = JSONArray().put(JSONObject().put("text", fullPrompt))
            val chatPromptWithSchema = "$SYSTEM_INSTRUCTION_TEXT\n\nأرجع JSON فقط بالشكل: {\"reply\": \"...\", \"actions\": [{\"type\": \"...\", \"incomeEntryId\": null, \"itemName\": null, \"categoryName\": null, \"incomeType\": null, \"amount\": null, \"delta\": null, \"colorHex\": null, \"isReceived\": null, \"isRecurring\": null, \"isInstallment\": null, \"installmentTotalMonths\": null, \"dueDayOfMonth\": null, \"applyToFutureMonths\": false}]}"
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    callDirectGeminiRest(personalKey, primaryModel, chatPromptWithSchema, parts)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                DiagnosticLogger.log(DiagnosticCategory.AI, "Timeout on $primaryModel; falling back to $fallbackModel", System.currentTimeMillis() - startMs)
                modelUsed = fallbackModel
                usedFallback = true
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    callDirectGeminiRest(personalKey, fallbackModel, chatPromptWithSchema, parts)
                }
            } catch (e: RestTransientException) {
                DiagnosticLogger.log(DiagnosticCategory.AI, "Transient error on $primaryModel (${e.message}); falling back to $fallbackModel", System.currentTimeMillis() - startMs)
                modelUsed = fallbackModel
                usedFallback = true
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    callDirectGeminiRest(personalKey, fallbackModel, chatPromptWithSchema, parts)
                }
            }
        } else {
            val requestContent = content { text(fullPrompt) }
            try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    streamJson(primaryChatModel, requestContent)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out; falling back to $FALLBACK_MODEL", e)
                modelUsed = FALLBACK_MODEL
                usedFallback = true
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    streamJson(fallbackChatModel, requestContent)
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
                usedFallback = true
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    streamJson(fallbackChatModel, requestContent)
                }
            }
        }

        val latency = System.currentTimeMillis() - startMs
        val routeLabel = if (usingPersonalKey) "personal-key" else "firebase-ai"
        DiagnosticLogger.log(
            DiagnosticCategory.AI,
            "Gemini reply via $modelUsed ($routeLabel) fallback=$usedFallback (${rawJson.length} chars)",
            latency
        )

        if (rawJson.isBlank()) {
            throw IllegalStateException("عاد المساعد برد فارغ. حاول مرة أخرى.")
        }

        val fallbackNotice = if (usedFallback) {
            "تم التحويل تلقائياً للنموذج السريع ($modelUsed) لضمان سرعة الاستجابة."
        } else {
            null
        }

        val parsed = parseAiResponse(rawJson)
        return parsed.copy(
            modelUsed = modelUsed,
            latencyMs = latency,
            usedFallback = usedFallback,
            fallbackNotice = fallbackNotice
        )
    }

    /**
     * Multimodal Vision parser for NBE credit card statements & bank debit SMS screenshots (Image/PDF).
     */
    suspend fun parseBankStatementAttachment(
        rawBytes: ByteArray,
        mimeType: String,
        fileName: String,
        activeMonthYearMonth: String?,
        modelOverride: String? = null
    ): ParsedStatementPreview {
        val personalKey = resolvePersonalApiKey()
        val usingPersonalKey = personalKey.isNotBlank()
        if (!usingPersonalKey) {
            ensureFirebaseReady()
        }
        val startMs = System.currentTimeMillis()
        val compressed = AttachmentCompressor.prepare(rawBytes, mimeType)

        val targetYm = activeMonthYearMonth
            ?.takeIf { isValidYearMonth(it) }
            ?.let { nextYearMonth(it) }
            ?: "2027-01"

        val promptText = "حلل هذا الكشف/الرسالة البنكية للبنك الأهلي المصري (NBE). " +
            "تاريخ الإقفال الشهري هو يوم 20. الدورة المستهدفة للتطبيق هي: $targetYm. " +
            "استخرج أقساط RLOP (إن وجدت) والمعاملات بعد يوم 20 وإجمالي المستحق للدورة القادمة."

        val primaryModel = resolveSelectedModel(modelOverride)
        val fallbackModel = resolveFallbackModel(primaryModel)
        var modelUsed = primaryModel
        var usedFallback = false

        val rawJson = if (usingPersonalKey) {
            val parts = JSONArray().apply {
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().apply {
                            put("mime_type", compressed.mimeType)
                            put("data", Base64.encodeToString(compressed.bytes, Base64.NO_WRAP))
                        }
                    )
                )
                put(JSONObject().put("text", promptText))
            }
            val stmtPromptWithSchema = "$STATEMENT_SYSTEM_INSTRUCTION\n\nأرجع JSON فقط بالشكل: {\"statementDueDate\": null, \"totalDueAmount\": null, \"postCutoffTotal\": null, \"rlopInstallments\": [{\"merchant\": \"...\", \"currentInstallment\": null, \"totalInstallments\": null, \"remainingMonths\": null, \"amount\": 0.0}], \"summaryAr\": \"...\"}"
            try {
                withTimeout(STATEMENT_PRIMARY_TIMEOUT_MS) {
                    callDirectGeminiRest(personalKey, primaryModel, stmtPromptWithSchema, parts)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                DiagnosticLogger.log(DiagnosticCategory.AI, "Statement timeout on $primaryModel; falling back to $fallbackModel", System.currentTimeMillis() - startMs)
                modelUsed = fallbackModel
                usedFallback = true
                withTimeout(STATEMENT_FALLBACK_TIMEOUT_MS) {
                    callDirectGeminiRest(personalKey, fallbackModel, stmtPromptWithSchema, parts)
                }
            } catch (e: RestTransientException) {
                DiagnosticLogger.log(DiagnosticCategory.AI, "Statement transient error on $primaryModel; falling back to $fallbackModel", System.currentTimeMillis() - startMs)
                modelUsed = fallbackModel
                usedFallback = true
                withTimeout(STATEMENT_FALLBACK_TIMEOUT_MS) {
                    callDirectGeminiRest(personalKey, fallbackModel, stmtPromptWithSchema, parts)
                }
            }
        } else {
            val multimodalContent = content {
                inlineData(compressed.bytes, compressed.mimeType)
                text(promptText)
            }
            try {
                withTimeout(STATEMENT_PRIMARY_TIMEOUT_MS) {
                    streamJson(primaryStatementModel, multimodalContent)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Statement vision primary timed out; falling back to $FALLBACK_MODEL", e)
                modelUsed = FALLBACK_MODEL
                usedFallback = true
                withTimeout(STATEMENT_FALLBACK_TIMEOUT_MS) {
                    streamJson(fallbackStatementModel, multimodalContent)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) {
                    DiagnosticLogger.log(
                        DiagnosticCategory.ERROR,
                        "Statement vision failed: ${e.localizedMessage}",
                        System.currentTimeMillis() - startMs
                    )
                    throw e
                }
                modelUsed = FALLBACK_MODEL
                usedFallback = true
                withTimeout(STATEMENT_FALLBACK_TIMEOUT_MS) {
                    streamJson(fallbackStatementModel, multimodalContent)
                }
            }
        }

        val latency = System.currentTimeMillis() - startMs
        DiagnosticLogger.log(
            DiagnosticCategory.AI,
            "Parsed statement via $modelUsed (${compressed.bytes.size / 1024}KB ${compressed.mimeType})",
            latency
        )

        if (rawJson.isBlank()) {
            throw IllegalStateException("لم يتمكن المساعد من قراءة بيانات واضحة من المرفق.")
        }

        return parseStatementJson(
            rawJson = rawJson,
            fileName = fileName,
            targetYearMonth = targetYm,
            modelUsed = modelUsed,
            usedFallback = usedFallback
        )
    }

    private suspend fun streamJson(model: GenerativeModel, content: Content): String {
        val buffer = StringBuilder()
        model.generateContentStream(content).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    private fun parseStatementJson(
        rawJson: String,
        fileName: String,
        targetYearMonth: String,
        modelUsed: String,
        usedFallback: Boolean
    ): ParsedStatementPreview {
        val obj = JSONObject(rawJson)
        val dueDate = obj.optString("statementDueDate").takeIf { it.isNotBlank() && it != "null" }
        val totalDue = if (obj.has("totalDueAmount") && !obj.isNull("totalDueAmount")) {
            obj.optDouble("totalDueAmount").takeIf { !it.isNaN() && it > 0.0 }
        } else {
            null
        }
        val postCutoff = if (obj.has("postCutoffTotal") && !obj.isNull("postCutoffTotal")) {
            obj.optDouble("postCutoffTotal").takeIf { !it.isNaN() && it > 0.0 }
        } else {
            null
        }

        val installments = mutableListOf<ParsedInstallment>()
        val arr = obj.optJSONArray("rlopInstallments")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                val merchant = row.optString("merchant").trim()
                val amount = row.optDouble("amount", Double.NaN)
                if (merchant.isBlank() || amount.isNaN() || amount <= 0.0) continue
                val cur = if (row.has("currentInstallment") && !row.isNull("currentInstallment")) row.optInt("currentInstallment") else null
                val tot = if (row.has("totalInstallments") && !row.isNull("totalInstallments")) row.optInt("totalInstallments") else null
                val rem = if (row.has("remainingMonths") && !row.isNull("remainingMonths")) {
                    row.optInt("remainingMonths")
                } else if (tot != null && cur != null) {
                    (tot - cur + 1).coerceAtLeast(1)
                } else {
                    null
                }
                installments.add(
                    ParsedInstallment(
                        merchant = merchant,
                        currentInstallment = cur,
                        totalInstallments = tot,
                        remainingMonths = rem,
                        amount = amount
                    )
                )
            }
        }

        val summaryAr = obj.optString("summaryAr").trim()
            .ifBlank { "تم تحليل المرفق واستخراج بيانات الدورة القادمة." }

        return ParsedStatementPreview(
            fileName = fileName,
            statementDueDate = dueDate,
            totalDueAmount = totalDue,
            postCutoffTotal = postCutoff,
            rlopInstallments = installments,
            targetYearMonth = targetYearMonth,
            summaryAr = summaryAr,
            modelUsed = modelUsed,
            usedFallback = usedFallback
        )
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
                    "setIncomeEntry" -> BudgetToolType.SET_INCOME_ENTRY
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
                        incomeEntryId = if (item.has("incomeEntryId") && !item.isNull("incomeEntryId")) item.optLong("incomeEntryId") else null,
                        itemName = item.optString("itemName").takeIf { it.isNotBlank() && it != "null" },
                        categoryName = item.optString("categoryName").takeIf { it.isNotBlank() && it != "null" },
                        incomeType = item.optString("incomeType").takeIf { it.isNotBlank() && it != "null" },
                        amount = if (item.has("amount") && !item.isNull("amount")) item.optDouble("amount") else null,
                        delta = if (item.has("delta") && !item.isNull("delta")) item.optDouble("delta") else null,
                        colorHex = item.optString("colorHex").takeIf { it.isNotBlank() && it != "null" },
                        isReceived = if (item.has("isReceived") && !item.isNull("isReceived")) item.optBoolean("isReceived") else null,
                        isRecurring = if (item.has("isRecurring") && !item.isNull("isRecurring")) item.optBoolean("isRecurring") else null,
                        isInstallment = if (item.has("isInstallment") && !item.isNull("isInstallment")) item.optBoolean("isInstallment") else null,
                        installmentTotalMonths = if (item.has("installmentTotalMonths") && !item.isNull("installmentTotalMonths")) item.optInt("installmentTotalMonths") else null,
                        dueDayOfMonth = if (item.has("dueDayOfMonth") && !item.isNull("dueDayOfMonth")) item.optInt("dueDayOfMonth") else null,
                        applyToFutureMonths = item.optBoolean("applyToFutureMonths", false)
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
