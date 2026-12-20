package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.BudgetAiService
import com.example.data.ai.BudgetToolAction
import com.example.data.ai.BudgetToolType
import com.example.data.ai.DEFAULT_GEMINI_MODEL
import com.example.data.ai.MissingGeminiApiKeyException
import com.example.data.local.AvatarStorage
import com.example.data.local.BudgetRepository
import com.example.data.local.BudgetSummary
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MonthEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SecureKeyStore
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.util.currentYear
import com.example.util.currentYearMonth
import com.example.util.formatCurrency
import com.example.util.formatPercent
import com.example.util.formatYearMonth
import com.example.util.monthTitleAr
import com.example.util.parseYearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ChatSendState {
    data object Idle : ChatSendState
    data object Sending : ChatSendState
    data object MissingApiKey : ChatSendState
    data class Error(val message: String) : ChatSendState
}

class BudgetViewModel(
    private val repository: BudgetRepository,
    private val preferences: PreferencesRepository,
    private val secureKeyStore: SecureKeyStore? = null,
    private val aiService: BudgetAiService = BudgetAiService()
) : ViewModel() {

    private val _selectedYear = MutableStateFlow(currentYear())
    val selectedYear: StateFlow<Int> = _selectedYear.asStateFlow()

    private val _selectedYearMonth = MutableStateFlow(currentYearMonth())
    val selectedYearMonth: StateFlow<String> = _selectedYearMonth.asStateFlow()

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

    val localAvatarPath: StateFlow<String> = preferences.localAvatarPath
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ""
        )

    val avatarUpdatedAt: StateFlow<Long> = preferences.avatarUpdatedAt
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0L
        )

    private val _geminiApiKey = MutableStateFlow(secureKeyStore?.getGeminiApiKey().orEmpty())
    val geminiApiKey: StateFlow<String> = _geminiApiKey.asStateFlow()

    val geminiModel: StateFlow<String> = preferences.geminiModel
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DEFAULT_GEMINI_MODEL
        )

    private var salaryWriteJob: Job? = null

    val allMonths: StateFlow<List<MonthEntity>> = repository.months
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val monthsByYearMonth: StateFlow<Map<String, MonthEntity>> = allMonths
        .map { list -> list.associateBy { it.yearMonth } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val budgetSummary: StateFlow<BudgetSummary?> = _selectedYearMonth
        .flatMapLatest { ym ->
            repository.observeBudgetSummaryByYearMonth(ym)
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

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        viewModelScope.launch {
            val activeMonth = repository.ensureSeeded()
            _activeMonthId.value = activeMonth.id
            _selectedYearMonth.value = activeMonth.yearMonth
            _selectedYear.value = activeMonth.year
            preferences.setActiveMonthId(activeMonth.id)
            DiagnosticLogger.refreshMemory()
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun toggleDarkTheme(isDark: Boolean) {
        DiagnosticLogger.log(DiagnosticCategory.OPTION, "Theme dark=$isDark")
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

    fun saveAvatarFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = AvatarStorage.saveAvatarFromUri(context, uri)
            result.onSuccess { savedPath ->
                preferences.setLocalAvatar(savedPath, System.currentTimeMillis())
                _snackbarMessage.value = "تم تحديث الصورة الشخصية"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر حفظ الصورة الشخصية."
            }
        }
    }

    fun removeAvatar(context: Context) {
        viewModelScope.launch {
            AvatarStorage.deleteAvatar(context)
            preferences.clearLocalAvatar()
            _snackbarMessage.value = "تم حذف الصورة والعودة للحرف الافتراضي"
        }
    }

    fun saveGeminiSettings(apiKey: String, model: String) {
        val cleanedKey = apiKey.trim()
        val cleanedModel = model.trim().removePrefix("models/").ifBlank { DEFAULT_GEMINI_MODEL }
        secureKeyStore?.saveGeminiApiKey(cleanedKey)
        _geminiApiKey.value = cleanedKey
        if (cleanedKey.isNotEmpty() && _chatSendState.value is ChatSendState.MissingApiKey) {
            _chatSendState.value = ChatSendState.Idle
        }
        DiagnosticLogger.log(
            DiagnosticCategory.OPTION,
            "Saved Gemini settings: model=$cleanedModel keySet=${cleanedKey.isNotEmpty()} keyLen=${cleanedKey.length}"
        )
        viewModelScope.launch {
            preferences.setGeminiModel(cleanedModel)
            _snackbarMessage.value = if (cleanedKey.isNotEmpty()) {
                "تم حفظ مفتاح Gemini API والنموذج ($cleanedModel)"
            } else {
                "تم حفظ النموذج ($cleanedModel) بدون مفتاح API"
            }
        }
    }

    fun clearGeminiApiKey() {
        secureKeyStore?.clearGeminiApiKey()
        _geminiApiKey.value = ""
        DiagnosticLogger.log(DiagnosticCategory.OPTION, "Cleared Gemini API key")
        _snackbarMessage.value = "تم حذف مفتاح Gemini API من الجهاز"
    }

    suspend fun exportBackupJson(): Result<String> {
        return try {
            Result.success(repository.exportBackupJson())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("BudgetViewModel", "Backup export failed", e)
            Result.failure(e)
        }
    }

    fun notifyMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            try {
                val stats = repository.importBackupJson(rawJson)
                _activeMonthId.value = stats.activeMonthId
                _selectedYearMonth.value = stats.activeYearMonth
                _selectedYear.value = parseYearMonth(stats.activeYearMonth).first
                preferences.setActiveMonthId(stats.activeMonthId)
                _snackbarMessage.value = "تمت الاستعادة: ${stats.monthsCount} دورة، ${stats.itemsCount} بند، ${stats.incomeEntriesCount} دخل إضافي"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("BudgetViewModel", "Backup import failed", e)
                _snackbarMessage.value = e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "تعذر استيراد ملف النسخة الاحتياطية."
            }
        }
    }

    fun selectYear(year: Int) {
        val safeYear = year.coerceIn(2020, 2100)
        DiagnosticLogger.log(DiagnosticCategory.NAV, "Year switched -> $safeYear")
        _selectedYear.value = safeYear
        val (_, curMonth) = parseYearMonth(_selectedYearMonth.value)
        selectYearMonth(formatYearMonth(safeYear, curMonth))
    }

    fun selectYearMonth(yearMonth: String) {
        DiagnosticLogger.log(DiagnosticCategory.NAV, "Month tab -> $yearMonth")
        val (y, _) = parseYearMonth(yearMonth)
        _selectedYear.value = y
        _selectedYearMonth.value = yearMonth
        viewModelScope.launch {
            val existing = repository.getMonthByYearMonth(yearMonth)
            _activeMonthId.value = existing?.id
            if (existing != null) {
                preferences.setActiveMonthId(existing.id)
            }
        }
    }

    fun selectMonth(monthId: Long) {
        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Selected month #$monthId")
        _activeMonthId.value = monthId
        viewModelScope.launch {
            val m = repository.getMonthById(monthId)
            if (m != null) {
                _selectedYearMonth.value = m.yearMonth
                _selectedYear.value = m.year
            }
            preferences.setActiveMonthId(monthId)
        }
    }

    fun createEmptyMonthForYearMonth(yearMonth: String) {
        viewModelScope.launch {
            val latest = allMonths.value.firstOrNull()
            val salary = latest?.monthlyIncome ?: 20200.0
            val title = monthTitleAr(yearMonth)
            val newId = repository.createMonth(title, salary, null, explicitYearMonth = yearMonth)
            _activeMonthId.value = newId
            _selectedYearMonth.value = yearMonth
            _selectedYear.value = parseYearMonth(yearMonth).first
            preferences.setActiveMonthId(newId)
            _snackbarMessage.value = "تم إنشاء ميزانية فارغة لشهر $title"
        }
    }

    fun cloneIntoYearMonth(targetYearMonth: String, sourceMonthId: Long? = null) {
        viewModelScope.launch {
            val source = sourceMonthId
                ?: allMonths.value.find { it.yearMonth == currentYearMonth() }?.id
                ?: allMonths.value.firstOrNull()?.id
            val title = monthTitleAr(targetYearMonth)
            val newId = if (source != null) {
                repository.cloneMonth(source, title, null, targetYearMonth = targetYearMonth)
            } else {
                repository.createMonth(title, 20200.0, null, explicitYearMonth = targetYearMonth)
            }
            _activeMonthId.value = newId
            _selectedYearMonth.value = targetYearMonth
            _selectedYear.value = parseYearMonth(targetYearMonth).first
            preferences.setActiveMonthId(newId)
            _snackbarMessage.value = "تم إنشاء ميزانية $title بنسخ البنود (مع تصفير حالة السداد والاستلام)"
        }
    }

    fun closeMonthAndRollover(monthId: Long, cloneToNext: Boolean) {
        viewModelScope.launch {
            val nextMonth = repository.closeMonthAndRollover(monthId, cloneToNext)
            if (nextMonth != null && cloneToNext) {
                _activeMonthId.value = nextMonth.id
                _selectedYearMonth.value = nextMonth.yearMonth
                _selectedYear.value = nextMonth.year
                preferences.setActiveMonthId(nextMonth.id)
                _snackbarMessage.value = "تم إقفال الشهر وترحيل البنود إلى ${nextMonth.title}"
            } else {
                _snackbarMessage.value = "تم إقفال الشهر وحفظ سجله"
            }
        }
    }

    fun reopenMonth(monthId: Long) {
        viewModelScope.launch {
            repository.reopenMonth(monthId)
            _snackbarMessage.value = "تم إعادة فتح الشهر للتعديل"
        }
    }

    fun createNewMonth(title: String, baseSalary: Double, extraIncentives: Double?) {
        viewModelScope.launch {
            val newId = repository.createMonth(title, baseSalary, extraIncentives)
            val m = repository.getMonthById(newId)
            _activeMonthId.value = newId
            if (m != null) {
                _selectedYearMonth.value = m.yearMonth
                _selectedYear.value = m.year
            }
            preferences.setActiveMonthId(newId)
            _snackbarMessage.value = "تم إنشاء دورة «${m?.title ?: title}»"
        }
    }

    fun cloneCurrentMonth(newTitle: String, newBaseSalary: Double?) {
        val currentId = _activeMonthId.value ?: allMonths.value.firstOrNull()?.id ?: return
        viewModelScope.launch {
            val newId = repository.cloneMonth(currentId, newTitle, newBaseSalary)
            val m = repository.getMonthById(newId)
            _activeMonthId.value = newId
            if (m != null) {
                _selectedYearMonth.value = m.yearMonth
                _selectedYear.value = m.year
            }
            preferences.setActiveMonthId(newId)
            _snackbarMessage.value = "تم نسخ البنود إلى «${m?.title ?: newTitle}»"
        }
    }

    fun deleteMonth(monthId: Long) {
        viewModelScope.launch {
            val remaining = repository.deleteMonth(monthId)
            val nextMonth = remaining ?: repository.ensureSeeded()
            _activeMonthId.value = nextMonth.id
            _selectedYearMonth.value = nextMonth.yearMonth
            _selectedYear.value = nextMonth.year
            preferences.setActiveMonthId(nextMonth.id)
            _snackbarMessage.value = "تم حذف الدورة الشهرية"
        }
    }

    fun createDefaultDecemberTemplate() {
        viewModelScope.launch {
            val newId = repository.resetToDefaultDecember()
            val m = repository.getMonthById(newId)
            _activeMonthId.value = newId
            if (m != null) {
                _selectedYearMonth.value = m.yearMonth
                _selectedYear.value = m.year
            }
            preferences.setActiveMonthId(newId)
            _snackbarMessage.value = "تم إضافة قالب ${m?.title.orEmpty()}"
        }
    }

    fun setSalaryReceipt(received: Boolean, receivedDate: Long? = null) {
        val monthId = _activeMonthId.value ?: return
        DiagnosticLogger.log(DiagnosticCategory.OPTION, "Salary received=$received date=${receivedDate ?: "none"}")
        viewModelScope.launch {
            repository.setSalaryReceipt(monthId, received, receivedDate)
        }
    }

    fun updateMonthlyIncome(amount: Double) {
        val monthId = _activeMonthId.value ?: return
        salaryWriteJob?.cancel()
        salaryWriteJob = viewModelScope.launch {
            delay(300L)
            repository.setMonthlyIncome(monthId, amount)
        }
    }

    fun updateExtraIncentives(amount: Double?) {
        val monthId = _activeMonthId.value ?: return
        viewModelScope.launch {
            repository.setExtraIncentives(monthId, amount)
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

    fun addSubItem(
        categoryId: Long,
        name: String,
        amount: Double,
        maxSlider: Double?,
        dueDate: Long? = null,
        recurrenceMonths: Int = 1
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.addSubItem(categoryId, name, amount, maxSlider, dueDate, recurrenceMonths)
            _snackbarMessage.value = "تم إضافة «${name.trim()}»"
        }
    }

    fun updateSubItemAmount(itemId: Long, amount: Double, currentMax: Double) {
        DiagnosticLogger.log(DiagnosticCategory.OPTION, "Item #$itemId amount=$amount")
        viewModelScope.launch {
            repository.updateSubItemAmount(itemId, amount, currentMax)
        }
    }

    fun updateSubItemDetails(
        itemId: Long,
        name: String,
        amount: Double,
        maxSlider: Double,
        dueDate: Long? = null,
        recurrenceMonths: Int? = null
    ) {
        if (name.isBlank()) return
        DiagnosticLogger.log(
            DiagnosticCategory.OPTION,
            "Updated item #$itemId rec=${recurrenceMonths ?: "unchanged"} due=${dueDate ?: "none"}"
        )
        viewModelScope.launch {
            repository.updateSubItemDetails(itemId, name, amount, maxSlider, dueDate, recurrenceMonths)
            _snackbarMessage.value = "تم تحديث «${name.trim()}»"
        }
    }

    fun updateSubItemDueDate(itemId: Long, dueDate: Long?) {
        DiagnosticLogger.log(DiagnosticCategory.OPTION, "Item #$itemId dueDate=${dueDate ?: "cleared"}")
        viewModelScope.launch {
            repository.updateSubItemDueDate(itemId, dueDate)
        }
    }

    fun addIncomeEntry(
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean = false,
        receivedDate: Long? = null
    ) {
        val monthId = _activeMonthId.value ?: return
        if (name.isBlank() || amount <= 0.0) return
        viewModelScope.launch {
            repository.addIncomeEntry(monthId, name, type, amount, isReceived, receivedDate)
            _snackbarMessage.value = "تم إضافة دخل «${name.trim()}»"
        }
    }

    fun updateIncomeEntry(
        entryId: Long,
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean? = null,
        receivedDate: Long? = null
    ) {
        if (name.isBlank() || amount <= 0.0) return
        viewModelScope.launch {
            repository.updateIncomeEntry(entryId, name, type, amount, isReceived, receivedDate)
            _snackbarMessage.value = "تم تحديث بند الدخل"
        }
    }

    fun setIncomeEntryReceipt(entryId: Long, isReceived: Boolean, receivedDate: Long? = null) {
        DiagnosticLogger.log(DiagnosticCategory.OPTION, "Income #$entryId received=$isReceived date=${receivedDate ?: "none"}")
        viewModelScope.launch {
            repository.setIncomeEntryReceipt(entryId, isReceived, receivedDate)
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

    fun setSubItemPayment(itemId: Long, paidAmount: Double, isMarkedPaid: Boolean, paidDate: Long? = null) {
        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Set payment item #$itemId paid=$paidAmount full=$isMarkedPaid")
        viewModelScope.launch {
            repository.setSubItemPayment(itemId, paidAmount, isMarkedPaid, paidDate)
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
            _chatSendState.value = ChatSendState.Idle
        }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        val monthId = _activeMonthId.value ?: return
        if (text.isEmpty() || _chatSendState.value is ChatSendState.Sending) return

        val apiKey = _geminiApiKey.value.trim()
        if (apiKey.isEmpty()) {
            _chatSendState.value = ChatSendState.MissingApiKey
            _snackbarMessage.value = "أضف مفتاح Gemini API من الإعدادات أولاً"
            return
        }

        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Sent AI chat prompt (${text.length} chars)")
        _chatSendState.value = ChatSendState.Sending

        viewModelScope.launch {
            try {
                repository.addChatMessage(role = "user", content = text)
                val currentSummary = repository.getBudgetSummarySnapshot(monthId)
                    ?: throw IllegalStateException("لا توجد دورة شهرية نشطة حالياً.")
                val recentHistory = repository.getRecentChatMessages(limit = 10)
                val snapshotText = repository.formatSummaryForPrompt(currentSummary)
                val multiMonthHistory = repository.formatMultiMonthHistoryForPrompt(monthId)

                val result = aiService.processBudgetMessage(
                    apiKey = apiKey,
                    modelName = geminiModel.value,
                    userMessage = text,
                    budgetSnapshotText = snapshotText,
                    recentHistory = recentHistory,
                    multiMonthHistoryText = multiMonthHistory
                )

                val executedNotes = mutableListOf<String>()
                var mutated = false
                for (action in result.actions) {
                    val outcome = executeBudgetAction(monthId, action)
                    if (outcome != null) {
                        executedNotes.add(outcome.first)
                        if (outcome.second) mutated = true
                    }
                }

                val finalReply = if (mutated) {
                    val updated = repository.getBudgetSummarySnapshot(monthId)
                    if (updated != null) {
                        val label = if (updated.isDeficit) "العجز" else "الفائض"
                        "${result.reply}\n\nالوضع المحدث: الالتزامات ${formatCurrency(updated.totalCommitments)} | الدخل ${formatCurrency(updated.totalIncome)} | $label ${formatCurrency(updated.surplusOrDeficit, showPositiveSign = true)} (${formatPercent(updated.ratioPercent)})."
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
            } catch (_: MissingGeminiApiKeyException) {
                _chatSendState.value = ChatSendState.MissingApiKey
                _snackbarMessage.value = "أضف مفتاح Gemini API من الإعدادات أولاً"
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
                repository.setExtraIncentives(monthId, if (value <= 0.0) null else value)
                val label = if (value <= 0.0) "مسح الحوافز الإضافية" else "حوافز عمل: ${formatCurrency(value)}"
                label to true
            }
            BudgetToolType.UPDATE_SUB_ITEM_AMOUNT -> {
                val name = action.itemName ?: return null
                val value = action.amount ?: return null
                val res = repository.findAndSetSubItemAmount(monthId, name, value)
                res.getOrElse { it.message ?: "تعذر التعديل" } to res.isSuccess
            }
            BudgetToolType.ADJUST_SUB_ITEM_AMOUNT -> {
                val name = action.itemName ?: return null
                val delta = action.delta ?: action.amount ?: return null
                val res = repository.findAndAdjustSubItemAmount(monthId, name, delta)
                res.getOrElse { it.message ?: "تعذر التعديل" } to res.isSuccess
            }
            BudgetToolType.ADD_SUB_ITEM -> {
                val name = action.itemName ?: return null
                val value = action.amount ?: 0.0
                val category = action.categoryName ?: "الالتزامات العائلية الثابتة"
                val res = repository.findAndAddSubItem(monthId, category, name, value)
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
