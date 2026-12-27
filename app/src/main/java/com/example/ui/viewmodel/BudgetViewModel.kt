package com.example.ui.viewmodel

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.BudgetAiService
import com.example.data.ai.BudgetToolAction
import com.example.data.ai.BudgetToolType
import com.example.data.ai.DEFAULT_GEMINI_MODEL
import com.example.data.ai.ParsedStatementPreview
import com.example.data.local.BudgetRepository
import com.example.data.local.BudgetSummary
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MonthEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SubItemSpec
import com.example.data.local.formatYearMonthArabic
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.util.formatCurrency
import com.example.util.formatPercent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val INPUT_DEBOUNCE_MS = 500L

sealed interface ChatSendState {
    data object Idle : ChatSendState
    data object Sending : ChatSendState
    data object AnalyzingAttachment : ChatSendState
    data class Error(val message: String) : ChatSendState
}

class BudgetViewModel(
    private val repository: BudgetRepository,
    private val preferences: PreferencesRepository,
    private val aiService: BudgetAiService = BudgetAiService()
) : ViewModel() {

    private val _activeMonthId = MutableStateFlow<Long?>(null)
    val activeMonthId: StateFlow<Long?> = _activeMonthId.asStateFlow()

    val isDarkTheme: StateFlow<Boolean> = preferences.isDarkTheme
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val localDisplayName: StateFlow<String> = preferences.localDisplayName
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "مستخدم محلي"
        )

    val localSubtitle: StateFlow<String> = preferences.localSubtitle
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "حساب محلي • اضغط لتعديل الاسم"
        )

    val selectedGeminiModel: StateFlow<String> = preferences.geminiModel
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_GEMINI_MODEL
        )

    private var salaryWriteJob: Job? = null
    private var lastQueuedSalary: Pair<Long, Double>? = null
    private val subItemWriteJobs = mutableMapOf<Long, Job>()

    val allMonths: StateFlow<List<MonthEntity>> = repository.months
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val budgetSummary: StateFlow<BudgetSummary?> = _activeMonthId
        .filterNotNull()
        .flatMapLatest { monthId ->
            repository.observeBudgetSummary(monthId)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val chatMessages: StateFlow<List<ChatMessageEntity>> = repository.chatMessages
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _chatSendState = MutableStateFlow<ChatSendState>(ChatSendState.Idle)
    val chatSendState: StateFlow<ChatSendState> = _chatSendState.asStateFlow()

    private val _lastFallbackNotice = MutableStateFlow<String?>(null)
    val lastFallbackNotice: StateFlow<String?> = _lastFallbackNotice.asStateFlow()

    private val _pendingStatementPreviews = MutableStateFlow<List<ParsedStatementPreview>>(emptyList())
    val pendingStatementPreviews: StateFlow<List<ParsedStatementPreview>> = _pendingStatementPreviews.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        viewModelScope.launch {
            val seededOrLatestId = repository.ensureSeeded()
            if (!preferences.jan2027SalaryResetDone.first()) {
                repository.resetFutureUnreceivedSalariesOnce()
                preferences.setJan2027SalaryResetDone(true)
                DiagnosticLogger.log(
                    DiagnosticCategory.OPTION,
                    "Applied one-time future salary received reset (>= 2027-01)"
                )
            }
            repository.ensureRecurringCarriedOverToMonth(seededOrLatestId)
            _activeMonthId.value = seededOrLatestId
            preferences.setActiveMonthId(seededOrLatestId)
            DiagnosticLogger.refreshMemory()
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun dismissFallbackNotice() {
        _lastFallbackNotice.value = null
    }

    fun toggleDarkTheme(isDark: Boolean) {
        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Switched theme dark=$isDark")
        viewModelScope.launch {
            preferences.setDarkTheme(isDark)
        }
    }

    fun updateLocalProfile(displayName: String, subtitle: String) {
        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Updated local profile name")
        viewModelScope.launch {
            preferences.setLocalProfile(displayName, subtitle)
            _snackbarMessage.value = "تم حفظ اسم الملف الشخصي"
        }
    }

    fun updateGeminiModel(model: String) {
        val cleaned = model.trim().ifBlank { DEFAULT_GEMINI_MODEL }
        DiagnosticLogger.log(DiagnosticCategory.OPTION, "Selected Gemini model: $cleaned")
        viewModelScope.launch {
            preferences.setGeminiModel(cleaned)
        }
    }

    fun selectMonth(monthId: Long) {
        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Selected month #$monthId")
        _activeMonthId.value = monthId
        viewModelScope.launch {
            repository.ensureRecurringCarriedOverToMonth(monthId)
            preferences.setActiveMonthId(monthId)
        }
    }

    fun createNewMonth(title: String, baseSalary: Double, extraIncentives: Double?) {
        viewModelScope.launch {
            val newId = repository.createMonth(title, baseSalary, extraIncentives)
            _activeMonthId.value = newId
            preferences.setActiveMonthId(newId)
            _snackbarMessage.value = "تم إنشاء دورة «$title»"
        }
    }

    fun cloneCurrentMonth(newTitle: String, newBaseSalary: Double?) {
        val currentId = _activeMonthId.value ?: return
        viewModelScope.launch {
            val newId = repository.cloneMonth(currentId, newTitle, newBaseSalary)
            _activeMonthId.value = newId
            preferences.setActiveMonthId(newId)
            _snackbarMessage.value = "تم ترحيل البنود المتكررة والأقساط إلى «$newTitle»"
        }
    }

    fun deleteMonth(monthId: Long) {
        viewModelScope.launch {
            val remainingId = repository.deleteMonth(monthId)
            val nextId = remainingId ?: repository.resetToDefaultDecember()
            _activeMonthId.value = nextId
            preferences.setActiveMonthId(nextId)
            _snackbarMessage.value = "تم حذف الدورة الشهرية"
        }
    }

    fun createDefaultDecemberTemplate() {
        viewModelScope.launch {
            val newId = repository.resetToDefaultDecember()
            _activeMonthId.value = newId
            preferences.setActiveMonthId(newId)
            _snackbarMessage.value = "تم إضافة قالب ديسمبر 2026 الافتراضي"
        }
    }

    fun updateMonthlyIncome(amount: Double) {
        val monthId = _activeMonthId.value ?: return
        lastQueuedSalary = monthId to amount
        salaryWriteJob?.cancel()
        salaryWriteJob = viewModelScope.launch {
            delay(INPUT_DEBOUNCE_MS)
            repository.setMonthlyIncome(monthId, amount)
            if (lastQueuedSalary?.first == monthId && lastQueuedSalary?.second == amount) {
                lastQueuedSalary = null
            }
        }
    }

    fun commitMonthlyIncomeNow(amount: Double) {
        val monthId = _activeMonthId.value ?: return
        salaryWriteJob?.cancel()
        lastQueuedSalary = null
        viewModelScope.launch {
            repository.setMonthlyIncome(monthId, amount)
        }
    }

    fun updateExtraIncentives(amount: Double?) {
        val monthId = _activeMonthId.value ?: return
        viewModelScope.launch {
            repository.setExtraIncentives(monthId, amount)
        }
    }

    fun toggleSalaryReceived(received: Boolean, dateMillis: Long? = null) {
        val monthId = _activeMonthId.value ?: return
        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Salary received=$received for month #$monthId")
        viewModelScope.launch {
            repository.setSalaryReceived(monthId, received, dateMillis)
            _snackbarMessage.value = if (received) {
                "تم تأكيد استلام الراتب الأساسي"
            } else {
                "تم تحديث الراتب الأساسي: لم يُستلم بعد"
            }
        }
    }

    fun toggleCategoryExpanded(categoryId: Long, expanded: Boolean) {
        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Toggle category #$categoryId expanded=$expanded")
        viewModelScope.launch {
            repository.toggleCategoryExpanded(categoryId, expanded)
        }
    }

    fun addCategory(name: String, colorHex: String) {
        val monthId = _activeMonthId.value ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.addCategory(monthId, name, colorHex)
            _snackbarMessage.value = "تم إضافة قسم «${name.trim()}»"
        }
    }

    fun updateCategory(categoryId: Long, name: String, colorHex: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.updateCategoryDetails(categoryId, name, colorHex)
            _snackbarMessage.value = "تم تحديث القسم"
        }
    }

    fun deleteCategory(categoryId: Long) {
        viewModelScope.launch {
            repository.deleteCategory(categoryId)
            _snackbarMessage.value = "تم حذف القسم وبنوده"
        }
    }

    fun addSubItem(categoryId: Long, spec: SubItemSpec) {
        if (spec.name.isBlank()) return
        viewModelScope.launch {
            repository.addSubItem(categoryId, spec)
            _snackbarMessage.value = "تم إضافة «${spec.name.trim()}»"
        }
    }

    fun updateSubItemAmountDebounced(itemId: Long, amount: Double, currentMax: Double) {
        subItemWriteJobs[itemId]?.cancel()
        subItemWriteJobs[itemId] = viewModelScope.launch {
            delay(INPUT_DEBOUNCE_MS)
            repository.updateSubItemAmount(itemId, amount, currentMax)
            subItemWriteJobs.remove(itemId)
        }
    }

    fun commitSubItemAmountNow(itemId: Long, amount: Double, currentMax: Double) {
        subItemWriteJobs[itemId]?.cancel()
        subItemWriteJobs.remove(itemId)
        viewModelScope.launch {
            repository.updateSubItemAmount(itemId, amount, currentMax)
        }
    }

    fun updateSubItemDetails(
        itemId: Long,
        spec: SubItemSpec,
        applyToFutureMonths: Boolean = false
    ) {
        if (spec.name.isBlank()) return
        viewModelScope.launch {
            repository.updateSubItemDetails(itemId, spec, applyToFutureMonths)
            val suffix = if (applyToFutureMonths) " (ولجميع الشهور القادمة)" else ""
            _snackbarMessage.value = "تم تحديث «${spec.name.trim()}»$suffix"
        }
    }

    fun addIncomeEntry(
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean = false,
        isRecurring: Boolean = false
    ) {
        val monthId = _activeMonthId.value ?: return
        if (name.isBlank() || amount <= 0.0) return
        viewModelScope.launch {
            repository.addIncomeEntry(monthId, name, type, amount, isReceived, isRecurring)
            val label = if (isReceived) "مستلم" else "متوقع"
            val recLabel = if (isRecurring) " • متكرر" else ""
            _snackbarMessage.value = "تم إضافة دخل «${name.trim()}» ($label$recLabel)"
        }
    }

    fun updateIncomeEntry(
        entryId: Long,
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean = false,
        isRecurring: Boolean = false,
        applyToFutureMonths: Boolean = false
    ) {
        if (name.isBlank() || amount <= 0.0) return
        viewModelScope.launch {
            repository.updateIncomeEntry(
                entryId = entryId,
                name = name,
                type = type,
                amount = amount,
                isReceived = isReceived,
                isRecurring = isRecurring,
                applyToFutureMonths = applyToFutureMonths
            )
            val suffix = if (applyToFutureMonths) " (ولجميع الشهور القادمة)" else ""
            _snackbarMessage.value = "تم تحديث بند الدخل$suffix"
        }
    }

    fun toggleIncomeReceived(entryId: Long, isReceived: Boolean) {
        viewModelScope.launch {
            repository.setIncomeEntryReceived(entryId, isReceived)
            _snackbarMessage.value = if (isReceived) "تم تحديد الدخل كمستلم فعلياً" else "تم تحديد الدخل كمتوقع (لم يُستلم بعد)"
        }
    }

    fun deleteIncomeEntry(entryId: Long) {
        viewModelScope.launch {
            repository.deleteIncomeEntry(entryId)
            _snackbarMessage.value = "تم حذف بند الدخل"
        }
    }

    fun toggleSubItemPaid(itemId: Long) {
        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Toggle paid status for item #$itemId")
        viewModelScope.launch {
            repository.toggleSubItemPaid(itemId)
        }
    }

    fun setSubItemPayment(itemId: Long, paidAmount: Double, isMarkedPaid: Boolean) {
        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Set payment item #$itemId paid=$paidAmount full=$isMarkedPaid")
        viewModelScope.launch {
            repository.setSubItemPayment(itemId, paidAmount, isMarkedPaid)
            _snackbarMessage.value = when {
                isMarkedPaid -> "تم تسجيل البند: مدفوع بالكامل ✔️"
                paidAmount > 0.0 -> "تم تسجيل دفع جزئي: ${formatCurrency(paidAmount)}"
                else -> "تم تحديث حالة البند إلى غير مدفوع"
            }
        }
    }

    fun deleteSubItem(itemId: Long) {
        viewModelScope.launch {
            repository.deleteSubItem(itemId)
            _snackbarMessage.value = "تم حذف البند"
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            repository.clearChatHistory()
            _pendingStatementPreviews.value = emptyList()
            _lastFallbackNotice.value = null
            _chatSendState.value = ChatSendState.Idle
        }
    }

    fun dismissStatementPreview(previewId: String) {
        _pendingStatementPreviews.update { list -> list.filterNot { it.id == previewId } }
    }

    fun applyStatementPreview(preview: ParsedStatementPreview) {
        val currentMonthId = _activeMonthId.value ?: return
        if (preview.isApplied) return
        viewModelScope.launch {
            val result = repository.applyParsedStatementToNextMonth(currentMonthId, preview)
            result.onSuccess { (_, message) ->
                _pendingStatementPreviews.update { list ->
                    list.map { if (it.id == preview.id) it.copy(isApplied = true) else it }
                }
                repository.addChatMessage(
                    role = "assistant",
                    content = message,
                    actionsSummary = "تحديث دورة ${formatYearMonthArabic(preview.targetYearMonth) ?: preview.targetYearMonth}"
                )
                _snackbarMessage.value = message
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "تعذر تطبيق الكشف على الشهر القادم."
            }
        }
    }

    fun analyzeChatAttachment(
        contentResolver: ContentResolver,
        uri: Uri,
        mimeType: String,
        fileName: String
    ) {
        val monthId = _activeMonthId.value ?: return
        if (_chatSendState.value is ChatSendState.Sending || _chatSendState.value is ChatSendState.AnalyzingAttachment) {
            return
        }

        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Attached statement ($mimeType): $fileName")
        _chatSendState.value = ChatSendState.AnalyzingAttachment
        _lastFallbackNotice.value = null

        viewModelScope.launch {
            try {
                val rawBytes = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("تعذر قراءة الملف المرفق.")
                }

                repository.addChatMessage(
                    role = "user",
                    content = "تم إرفاق ملف للتحليل: $fileName"
                )

                val currentSummary = repository.getBudgetSummarySnapshot(monthId)
                val persistedModel = preferences.geminiModel.first()
                val preview = aiService.parseBankStatementAttachment(
                    rawBytes = rawBytes,
                    mimeType = mimeType,
                    fileName = fileName,
                    activeMonthYearMonth = currentSummary?.month?.yearMonth,
                    modelOverride = persistedModel
                )

                if (preview.usedFallback) {
                    _lastFallbackNotice.value = "تم التحويل تلقائياً للنموذج السريع (${preview.modelUsed}) لقراءة المرفق."
                }

                _pendingStatementPreviews.update { it + preview }
                repository.addChatMessage(
                    role = "assistant",
                    content = preview.summaryAr,
                    actionsSummary = "معاينة جاهزة للتطبيق على دورة ${formatYearMonthArabic(preview.targetYearMonth) ?: preview.targetYearMonth}"
                )
                _chatSendState.value = ChatSendState.Idle
            } catch (e: TimeoutCancellationException) {
                val msg = "انتهت مهلة تحليل المرفق. حاول مرة أخرى بصورة أوضح أو حجم أصغر."
                repository.addChatMessage(role = "assistant", content = msg, isError = true)
                _chatSendState.value = ChatSendState.Error(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("BudgetViewModel", "Attachment analysis error", e)
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر تحليل المرفق البنكي."
                repository.addChatMessage(role = "assistant", content = msg, isError = true)
                _chatSendState.value = ChatSendState.Error(msg)
            }
        }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        val monthId = _activeMonthId.value ?: return
        if (text.isEmpty() || _chatSendState.value is ChatSendState.Sending || _chatSendState.value is ChatSendState.AnalyzingAttachment) {
            return
        }

        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Sent AI chat prompt (${text.length} chars)")
        _chatSendState.value = ChatSendState.Sending
        _lastFallbackNotice.value = null

        viewModelScope.launch {
            try {
                repository.addChatMessage(role = "user", content = text)
                val currentSummary = repository.getBudgetSummarySnapshot(monthId)
                    ?: throw IllegalStateException("لا توجد دورة شهرية نشطة حالياً.")
                val recentHistory = repository.getRecentChatMessages(limit = 6)
                val compactJson = repository.buildCompactBudgetJson(currentSummary)
                val persistedModel = preferences.geminiModel.first()

                val result = aiService.processBudgetMessage(
                    userMessage = text,
                    compactBudgetJson = compactJson,
                    recentHistory = recentHistory,
                    modelOverride = persistedModel
                )

                if (result.fallbackNotice != null) {
                    _lastFallbackNotice.value = result.fallbackNotice
                }

                val executedNotes = mutableListOf<String>()
                var mutated = false
                for (action in result.actions) {
                    val outcome = executeBudgetAction(monthId, action)
                    if (outcome != null) {
                        executedNotes.add(outcome.first)
                        if (outcome.second) mutated = true
                    }
                }

                // Always append Kotlin-computed authoritative dual-balance line after mutations.
                val finalReply = if (mutated) {
                    val updated = repository.getBudgetSummarySnapshot(monthId)
                    if (updated != null) {
                        val expectedLabel = if (updated.isDeficit) "عجز متوقع" else "فائض متوقع"
                        val cashLabel = if (updated.isCashDeficit) "عجز كاش فعلي" else "رصيد كاش فعلي"
                        "${result.reply}\n\nملخص Kotlin المعتمد:\n" +
                            "• الوضع المتوقع: $expectedLabel ${formatCurrency(updated.expectedBalance, showPositiveSign = true)} (${formatPercent(updated.ratioPercent)}) — دخل متوقع ${formatCurrency(updated.totalExpectedIncome)} مقابل التزامات ${formatCurrency(updated.totalCommitments)}\n" +
                            "• الوضع الفعلي الكاش: $cashLabel ${formatCurrency(updated.actualCashBalance, showPositiveSign = true)} — محصل ${formatCurrency(updated.actualReceivedIncome)} مقابل مدفوع ${formatCurrency(updated.actualPaid)}"
                    } else {
                        result.reply
                    }
                } else {
                    result.reply
                }

                val summaryChip = executedNotes.takeIf { it.isNotEmpty() }?.joinToString(" • ")
                repository.addChatMessage(
                    role = "assistant",
                    content = finalReply,
                    actionsSummary = summaryChip
                )
                _chatSendState.value = ChatSendState.Idle
            } catch (e: TimeoutCancellationException) {
                Log.e("BudgetViewModel", "AI chat timed out", e)
                val msg = "انتهت مهلة الاتصال بالمساعد. تحقق من الشبكة وأعد المحاولة."
                repository.addChatMessage(role = "assistant", content = msg, isError = true)
                _chatSendState.value = ChatSendState.Error(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("BudgetViewModel", "AI chat error", e)
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر تنفيذ طلب المساعد الذكي."
                repository.addChatMessage(role = "assistant", content = msg, isError = true)
                _chatSendState.value = ChatSendState.Error(msg)
            }
        }
    }

    private suspend fun executeBudgetAction(
        monthId: Long,
        action: BudgetToolAction
    ): Pair<String, Boolean>? {
        return when (action.type) {
            BudgetToolType.SET_MONTHLY_INCOME -> {
                val value = action.amount ?: return null
                repository.setMonthlyIncome(monthId, value)
                "تحديث الراتب: ${formatCurrency(value)}" to true
            }
            BudgetToolType.SET_EXTRA_INCENTIVES -> {
                val value = action.amount ?: return null
                val received = action.isReceived ?: true
                repository.setExtraIncentives(monthId, if (value <= 0.0) null else value, isReceived = received)
                val label = if (value <= 0.0) {
                    "مسح الحوافز الإضافية"
                } else {
                    "تعيين حوافز عمل: ${formatCurrency(value)}"
                }
                label to true
            }
            BudgetToolType.SET_INCOME_ENTRY -> {
                val value = action.amount ?: return null
                val name = action.itemName ?: "حوافز إضافية من العمل"
                val type = action.incomeType ?: "حافز عمل"
                val received = action.isReceived ?: true
                val res = repository.setIncomeEntryByIdOrName(
                    monthId = monthId,
                    incomeEntryId = action.incomeEntryId,
                    name = name,
                    type = type,
                    amount = value,
                    isReceived = received
                )
                res.getOrElse { it.message ?: "تعذر تحديث الدخل" } to res.isSuccess
            }
            BudgetToolType.UPDATE_SUB_ITEM_AMOUNT -> {
                val name = action.itemName ?: return null
                val value = action.amount ?: return null
                val res = repository.findAndSetSubItemAmount(
                    monthId = monthId,
                    itemName = name,
                    newAmount = value,
                    applyToFutureMonths = action.applyToFutureMonths
                )
                res.getOrElse { it.message ?: "تعذر التعديل" } to res.isSuccess
            }
            BudgetToolType.ADJUST_SUB_ITEM_AMOUNT -> {
                val name = action.itemName ?: return null
                val delta = action.delta ?: action.amount ?: return null
                val res = repository.findAndAdjustSubItemAmount(
                    monthId = monthId,
                    itemName = name,
                    delta = delta,
                    applyToFutureMonths = action.applyToFutureMonths
                )
                res.getOrElse { it.message ?: "تعذر التعديل" } to res.isSuccess
            }
            BudgetToolType.ADD_SUB_ITEM -> {
                val name = action.itemName ?: return null
                val value = action.amount ?: 0.0
                val category = action.categoryName ?: "الالتزامات العائلية الثابتة"
                val res = repository.findAndAddSubItem(
                    monthId = monthId,
                    categoryName = category,
                    itemName = name,
                    amount = value,
                    isRecurring = action.isRecurring == true,
                    isInstallment = action.isInstallment == true,
                    installmentTotalMonths = action.installmentTotalMonths,
                    dueDayOfMonth = action.dueDayOfMonth
                )
                res.getOrElse { it.message ?: "تعذرت الإضافة" } to res.isSuccess
            }
            BudgetToolType.DELETE_SUB_ITEM -> {
                val name = action.itemName ?: return null
                val res = repository.findAndDeleteSubItem(monthId, name)
                res.getOrElse { it.message ?: "تعذر الحذف" } to res.isSuccess
            }
            BudgetToolType.ADD_CATEGORY -> {
                val name = action.categoryName ?: return null
                val hex = action.colorHex ?: "#14B8A6"
                repository.addCategory(monthId, name, hex)
                "إضافة قسم: $name" to true
            }
            BudgetToolType.GET_BUDGET_SUMMARY -> {
                "عرض ملخص الميزانية" to false
            }
        }
    }
}
