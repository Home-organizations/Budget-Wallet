package com.example.ui.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.IndeterminateCheckBox
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import java.io.File
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.BudgetSummary
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryWithItems
import com.example.data.local.ExpenseRecurrence
import com.example.data.local.IncomeEntryEntity
import com.example.data.local.MonthEntity
import com.example.data.local.PaymentStatus
import com.example.data.local.SubItemEntity
import com.example.data.local.effectivePaidAmount
import com.example.data.local.paymentStatus
import com.example.data.local.recurrence
import com.example.data.local.remainingAmount
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.ui.diagnostics.BugQuickButton
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.util.ARABIC_MONTH_NAMES
import com.example.util.CURRENCY_SYMBOL
import com.example.util.currentYearMonth
import com.example.util.formatCurrency
import com.example.util.formatPercent
import com.example.util.formatPlainNumberForInput
import com.example.util.formatShortArabicDate
import com.example.util.formatTodayArabicFull
import com.example.util.formatYearMonth
import com.example.util.isDueSoon
import com.example.util.isOverdueDate
import com.example.util.monthTitleAr
import com.example.util.parseHexColor
import com.example.util.parseLocalizedDouble
import com.example.util.parseYearMonth
import com.example.util.shiftYearMonth
import com.example.util.startOfTodayMillis
import kotlin.math.roundToLong

@Composable
fun DashboardScreen(
    userName: String,
    userAvatarUrl: String?,
    localAvatarPath: String = "",
    avatarUpdatedAt: Long = 0L,
    onPickAvatarUri: (android.net.Uri) -> Unit = {},
    onRemoveAvatar: () -> Unit = {},
    summary: BudgetSummary?,
    allMonths: List<MonthEntity>,
    monthsByYearMonth: Map<String, MonthEntity> = emptyMap(),
    selectedYear: Int = parseYearMonth(currentYearMonth()).first,
    selectedYearMonth: String = currentYearMonth(),
    isDarkTheme: Boolean,
    crashCount: Int = 0,
    onOpenFaultPanel: () -> Unit = {},
    onEditProfileClick: () -> Unit = {},
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectYear: (Int) -> Unit = {},
    onSelectYearMonth: (String) -> Unit = {},
    onSelectMonth: (Long) -> Unit,
    onCreateEmptyForYearMonth: (String) -> Unit = {},
    onCloneIntoYearMonth: (String) -> Unit = {},
    onCloseMonthAndRollover: (monthId: Long, cloneToNext: Boolean) -> Unit = { _, _ -> },
    onReopenMonth: (Long) -> Unit = {},
    onCreateMonth: (title: String, baseSalary: Double, cloneCurrent: Boolean) -> Unit,
    onBaseSalaryChange: (Double) -> Unit,
    onSalaryReceiptChange: (received: Boolean, dateMillis: Long?) -> Unit = { _, _ -> },
    onExtraIncentivesChange: (Double?) -> Unit,
    onAddIncomeEntry: (name: String, type: String, amount: Double, isReceived: Boolean, receivedDate: Long?) -> Unit = { _, _, _, _, _ -> },
    onUpdateIncomeEntry: (id: Long, name: String, type: String, amount: Double, isReceived: Boolean?, receivedDate: Long?) -> Unit = { _, _, _, _, _, _ -> },
    onIncomeEntryReceiptChange: (id: Long, isReceived: Boolean, receivedDate: Long?) -> Unit = { _, _, _ -> },
    onDeleteIncomeEntry: (Long) -> Unit = {},
    onToggleSubItemPaid: (Long) -> Unit = {},
    onSetSubItemPayment: (itemId: Long, paidAmount: Double, isMarkedPaid: Boolean, paidDate: Long?) -> Unit = { _, _, _, _ -> },
    onUpdateSubItemDueDate: (itemId: Long, dueDate: Long?) -> Unit = { _, _ -> },
    onToggleCategoryExpanded: (Long, Boolean) -> Unit,
    onAddCategory: (name: String, colorHex: String) -> Unit,
    onUpdateCategory: (id: Long, name: String, colorHex: String) -> Unit,
    onDeleteCategory: (Long) -> Unit,
    onAddSubItem: (categoryId: Long, name: String, amount: Double, maxSlider: Double?, dueDate: Long?, recurrenceMonths: Int) -> Unit,
    onUpdateSubItemAmount: (itemId: Long, amount: Double, currentMax: Double) -> Unit,
    onUpdateSubItemDetails: (itemId: Long, name: String, amount: Double, maxSlider: Double, dueDate: Long?, recurrenceMonths: Int) -> Unit,
    onDeleteSubItem: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var showMonthPicker by remember { mutableStateOf(false) }
    var showCreateMonthDialog by remember { mutableStateOf(false) }
    var showCloseMonthDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showFinalReportSheet by remember { mutableStateOf(false) }
    var showAddIncomeDialog by remember { mutableStateOf(false) }
    var showSalaryDatePicker by remember { mutableStateOf(false) }
    var showAvatarActionsDialog by remember { mutableStateOf(false) }
    var incomeDatePickerTarget by remember { mutableStateOf<IncomeEntryEntity?>(null) }
    var dueDatePickerTarget by remember { mutableStateOf<SubItemEntity?>(null) }
    var editingIncomeEntry by remember { mutableStateOf<IncomeEntryEntity?>(null) }
    var paymentEditingItem by remember { mutableStateOf<SubItemEntity?>(null) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var addingItemForCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var editingItemPair by remember { mutableStateOf<Pair<CategoryEntity, SubItemEntity>?>(null) }

    val realCurrentYm = remember { currentYearMonth() }
    val todayLabel = remember { formatTodayArabicFull() }
    val launchAvatarPicker = rememberAvatarPickerLauncher(onImagePicked = onPickAvatarUri)
    val hasCustomAvatar = remember(localAvatarPath, avatarUpdatedAt) {
        localAvatarPath.isNotBlank() && File(localAvatarPath).let { it.exists() && it.length() > 0L }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = 104.dp // Room for Floating Action Button
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. User Top Header
        item(key = "header_user") {
            DashboardTopBar(
                userName = userName,
                localAvatarPath = localAvatarPath,
                avatarUpdatedAt = avatarUpdatedAt,
                isDarkTheme = isDarkTheme,
                crashCount = crashCount,
                onAvatarClick = {
                    DiagnosticLogger.log(DiagnosticCategory.CLICK, "Header avatar tapped (hasCustom=$hasCustomAvatar)")
                    if (hasCustomAvatar) {
                        showAvatarActionsDialog = true
                    } else {
                        launchAvatarPicker()
                    }
                },
                onOpenFaultPanel = onOpenFaultPanel,
                onEditProfileClick = onEditProfileClick,
                onToggleTheme = { onToggleDarkTheme(!isDarkTheme) }
            )
        }

        // 1b. Live Today Header + Year Switcher + 12-Month Calendar Tabs
        item(key = "calendar_bar") {
            CalendarHeaderAndMonthTabs(
                todayLabel = todayLabel,
                selectedYear = selectedYear,
                selectedYearMonth = selectedYearMonth,
                realCurrentYearMonth = realCurrentYm,
                monthsByYearMonth = monthsByYearMonth,
                onSelectYear = onSelectYear,
                onSelectYearMonth = onSelectYearMonth
            )
        }

        if (summary == null) {
            item(key = "empty_month_card") {
                EmptyMonthPromptCard(
                    targetYearMonth = selectedYearMonth,
                    hasAnySourceMonth = allMonths.isNotEmpty(),
                    onCloneFromCurrent = { onCloneIntoYearMonth(selectedYearMonth) },
                    onStartEmpty = { onCreateEmptyForYearMonth(selectedYearMonth) }
                )
            }
        } else {
            // Closed Month Notice Banner (with Reopen option)
            if (summary.month.isClosed) {
                item(key = "closed_month_banner") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = AsserTheme.colors.gold.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, AsserTheme.colors.gold.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = AsserTheme.colors.gold,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "هذا الشهر مقفل ومؤرشف",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = AsserTheme.colors.gold
                                )
                                val closedDateStr = summary.month.closedAt?.let { formatShortArabicDate(it) }
                                if (closedDateStr != null) {
                                    Text(
                                        text = "تم الإقفال في $closedDateStr",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TextButton(onClick = { onReopenMonth(summary.month.id) }) {
                                Icon(
                                    imageVector = Icons.Outlined.LockOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("إعادة فتح")
                            }
                        }
                    }
                }
            }

            // 2. Top Summary Card (Live 3-column metrics + Dual Income fields + Receipt checkboxes)
            item(key = "summary_card") {
                SummaryHeaderCard(
                    summary = summary,
                    onMonthPillClick = { showMonthPicker = true },
                    onBaseSalaryChange = onBaseSalaryChange,
                    onSalaryReceiptToggle = { checked ->
                        onSalaryReceiptChange(
                            checked,
                            if (checked) (summary.month.salaryReceivedDate ?: startOfTodayMillis()) else null
                        )
                    },
                    onOpenSalaryDatePicker = { showSalaryDatePicker = true },
                    onAddIncomeClick = { showAddIncomeDialog = true },
                    onIncomeReceiptToggle = { entry, checked ->
                        onIncomeEntryReceiptChange(
                            entry.id,
                            checked,
                            if (checked) (entry.receivedDate ?: startOfTodayMillis()) else null
                        )
                    },
                    onOpenIncomeDatePicker = { entry -> incomeDatePickerTarget = entry },
                    onEditIncomeClick = { entry -> editingIncomeEntry = entry },
                    onOpenFinalReport = { showFinalReportSheet = true },
                    onOpenCloseMonthDialog = { showCloseMonthDialog = true }
                )
            }

            // 3. Section header
            item(key = "categories_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "تفصيل بنود الصرف",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${summary.paidItemsCount}/${summary.totalItemsCount} مدفوع",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = AsserTheme.colors.surplus,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // 4. Expandable Categories & Sub-Items
            items(
                items = summary.categories,
                key = { it.category.id }
            ) { categoryWithItems ->
                CategoryAccordionCard(
                    data = categoryWithItems,
                    onToggleExpand = {
                        onToggleCategoryExpanded(
                            categoryWithItems.category.id,
                            !categoryWithItems.category.isExpanded
                        )
                    },
                    onEditCategory = { editingCategory = categoryWithItems.category },
                    onAddSubItemClick = { addingItemForCategory = categoryWithItems.category },
                    onSubItemAmountChange = onUpdateSubItemAmount,
                    onToggleSubItemPaid = { item -> onToggleSubItemPaid(item.id) },
                    onOpenPaymentDialog = { item -> paymentEditingItem = item },
                    onOpenDueDatePicker = { item -> dueDatePickerTarget = item },
                    onEditSubItem = { item -> editingItemPair = categoryWithItems.category to item },
                    onDeleteSubItem = { item -> onDeleteSubItem(item.id) }
                )
            }

            // 5. Add new main category button
            item(key = "add_category_btn") {
                OutlinedButton(
                    onClick = { showAddCategoryDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("add_category_button"),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "إضافة قسم رئيسي جديد",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }

    if (showMonthPicker) {
        MonthPickerDialog(
            months = allMonths,
            activeMonthId = summary?.month?.id,
            onSelect = onSelectMonth,
            onAddNew = { showCreateMonthDialog = true },
            onDismiss = { showMonthPicker = false }
        )
    }

    if (showCreateMonthDialog) {
        CreateMonthDialog(
            currentMonth = summary?.month,
            onDismiss = { showCreateMonthDialog = false },
            onCreate = { title, salary, clone ->
                showCreateMonthDialog = false
                onCreateMonth(title, salary, clone)
            }
        )
    }

    if (showCloseMonthDialog && summary != null) {
        val nextYm = shiftYearMonth(summary.month.yearMonth, 1)
        AlertDialog(
            onDismissRequest = { showCloseMonthDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "إقفال شهر ${summary.month.title}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "سيتم حفظ أرقام هذا الشهر كسجل مؤرشف (🔒) مع إمكانية إعادة الفتح لاحقاً. هل تريد ترحيل البنود إلى ${monthTitleAr(nextYm)} تلقائياً (مع تصفير حالة السداد والاستلام وترحيل تواريخ الاستحقاق)؟",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Close month dialog -> close & rollover")
                        showCloseMonthDialog = false
                        onCloseMonthAndRollover(summary.month.id, true)
                    }
                ) {
                    Text("إقفال وترحيل")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            DiagnosticLogger.log(DiagnosticCategory.CLICK, "Close month dialog -> close only")
                            showCloseMonthDialog = false
                            onCloseMonthAndRollover(summary.month.id, false)
                        }
                    ) {
                        Text("إقفال فقط")
                    }
                    TextButton(onClick = {
                        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Close month dialog -> cancel")
                        showCloseMonthDialog = false
                    }) {
                        Text("إلغاء")
                    }
                }
            }
        )
    }

    if (showAddCategoryDialog) {
        CategoryEditorDialog(
            existingCategory = null,
            onDismiss = { showAddCategoryDialog = false },
            onSave = { name, hex ->
                showAddCategoryDialog = false
                onAddCategory(name, hex)
            }
        )
    }

    editingCategory?.let { category ->
        CategoryEditorDialog(
            existingCategory = category,
            onDismiss = { editingCategory = null },
            onSave = { name, hex ->
                editingCategory = null
                onUpdateCategory(category.id, name, hex)
            },
            onDelete = {
                editingCategory = null
                onDeleteCategory(category.id)
            }
        )
    }

    addingItemForCategory?.let { category ->
        SubItemEditorDialog(
            categoryName = category.name,
            existingItem = null,
            onDismiss = { addingItemForCategory = null },
            onSave = { name, amount, maxSlider, dueDate, recurrenceMonths ->
                addingItemForCategory = null
                onAddSubItem(category.id, name, amount, maxSlider, dueDate, recurrenceMonths)
            }
        )
    }

    editingItemPair?.let { (category, item) ->
        SubItemEditorDialog(
            categoryName = category.name,
            existingItem = item,
            onDismiss = { editingItemPair = null },
            onSave = { name, amount, maxSlider, dueDate, recurrenceMonths ->
                editingItemPair = null
                onUpdateSubItemDetails(item.id, name, amount, maxSlider ?: item.maxSlider, dueDate, recurrenceMonths)
            }
        )
    }

    if (showAddIncomeDialog) {
        IncomeEntryDialog(
            existingEntry = null,
            onDismiss = { showAddIncomeDialog = false },
            onSave = { name, type, amount, isReceived, receivedDate ->
                showAddIncomeDialog = false
                onAddIncomeEntry(name, type, amount, isReceived, receivedDate)
            }
        )
    }

    editingIncomeEntry?.let { entry ->
        IncomeEntryDialog(
            existingEntry = entry,
            onDismiss = { editingIncomeEntry = null },
            onSave = { name, type, amount, isReceived, receivedDate ->
                editingIncomeEntry = null
                onUpdateIncomeEntry(entry.id, name, type, amount, isReceived, receivedDate)
            },
            onDelete = {
                editingIncomeEntry = null
                onDeleteIncomeEntry(entry.id)
            }
        )
    }

    if (showSalaryDatePicker && summary != null) {
        ArabicDatePickerModal(
            initialLocalDateMillis = summary.month.salaryReceivedDate ?: startOfTodayMillis(),
            onDateSelected = { picked -> onSalaryReceiptChange(true, picked) },
            onDismiss = { showSalaryDatePicker = false },
            onClearDate = { onSalaryReceiptChange(false, null) }
        )
    }

    incomeDatePickerTarget?.let { entry ->
        ArabicDatePickerModal(
            initialLocalDateMillis = entry.receivedDate ?: startOfTodayMillis(),
            onDateSelected = { picked -> onIncomeEntryReceiptChange(entry.id, true, picked) },
            onDismiss = { incomeDatePickerTarget = null },
            onClearDate = { onIncomeEntryReceiptChange(entry.id, false, null) }
        )
    }

    dueDatePickerTarget?.let { item ->
        ArabicDatePickerModal(
            initialLocalDateMillis = item.dueDate,
            onDateSelected = { picked -> onUpdateSubItemDueDate(item.id, picked) },
            onDismiss = { dueDatePickerTarget = null },
            onClearDate = { onUpdateSubItemDueDate(item.id, null) }
        )
    }

    paymentEditingItem?.let { item ->
        PaymentStatusDialog(
            item = item,
            onDismiss = { paymentEditingItem = null },
            onSave = { paidAmount, isMarkedPaid, paidDate ->
                paymentEditingItem = null
                onSetSubItemPayment(item.id, paidAmount, isMarkedPaid, paidDate)
            }
        )
    }

    if (showAvatarActionsDialog) {
        AlertDialog(
            onDismissRequest = { showAvatarActionsDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "الصورة الشخصية",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            DiagnosticLogger.log(DiagnosticCategory.CLICK, "Avatar dialog -> change photo")
                            showAvatarActionsDialog = false
                            launchAvatarPicker()
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoCamera,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تغيير الصورة الشخصية")
                    }
                    OutlinedButton(
                        onClick = {
                            DiagnosticLogger.log(DiagnosticCategory.CLICK, "Avatar dialog -> remove photo")
                            showAvatarActionsDialog = false
                            onRemoveAvatar()
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AsserTheme.colors.deficit),
                        border = BorderStroke(1.dp, AsserTheme.colors.deficit.copy(alpha = 0.5f))
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("حذف الصورة (العودة للحرف)")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAvatarActionsDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }

    if (showFinalReportSheet && summary != null) {
        FinalReportSheet(
            summary = summary,
            userAvatarPath = localAvatarPath,
            onDismiss = { showFinalReportSheet = false },
            onEditItemPayment = { item ->
                paymentEditingItem = item
            }
        )
    }
}

@Composable
private fun CalendarHeaderAndMonthTabs(
    todayLabel: String,
    selectedYear: Int,
    selectedYearMonth: String,
    realCurrentYearMonth: String,
    monthsByYearMonth: Map<String, MonthEntity>,
    onSelectYear: (Int) -> Unit,
    onSelectYearMonth: (String) -> Unit
) {
    val listState = rememberLazyListState()
    val (_, selectedMonthNum) = parseYearMonth(selectedYearMonth)

    LaunchedEffect(selectedYear, selectedMonthNum) {
        val targetIndex = (selectedMonthNum - 1).coerceIn(0, 11)
        listState.animateScrollToItem(targetIndex)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Today full Arabic date + Compact Year Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CalendarToday,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = todayLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Surface(
                shape = RoundedCornerShape(99.dp),
                color = AsserTheme.colors.inputBackground,
                border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = { onSelectYear(selectedYear - 1) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = "السنة السابقة",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = selectedYear.toString(),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMS),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    IconButton(
                        onClick = { onSelectYear(selectedYear + 1) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronLeft,
                            contentDescription = "السنة التالية",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Scrollable 12-Month Horizontal Tab Bar (RTL Arabic)
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            itemsIndexed(ARABIC_MONTH_NAMES) { index, monthLabel ->
                val mNum = index + 1
                val ym = formatYearMonth(selectedYear, mNum)
                val isSelected = ym == selectedYearMonth
                val isRealCurrent = ym == realCurrentYearMonth
                val monthRecord = monthsByYearMonth[ym]
                val hasData = monthRecord != null
                val isClosed = monthRecord?.isClosed == true

                Surface(
                    onClick = { onSelectYearMonth(ym) },
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isSelected -> MaterialTheme.colorScheme.primary
                        isRealCurrent -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = if (isSelected || isRealCurrent) 1.5.dp else 1.dp,
                        color = when {
                            isSelected -> MaterialTheme.colorScheme.primary
                            isRealCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                            else -> AsserTheme.colors.cardBorder
                        }
                    ),
                    modifier = Modifier.testTag("month_tab_$ym")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isClosed) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = "مقفل",
                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else AsserTheme.colors.gold,
                                    modifier = Modifier.size(12.dp)
                                )
                            } else if (hasData) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.onPrimary
                                            else AsserTheme.colors.surplus
                                        )
                                )
                            }
                            Text(
                                text = monthLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected || isRealCurrent) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                        if (isRealCurrent) {
                            Text(
                                text = "الشهر الحالي",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyMonthPromptCard(
    targetYearMonth: String,
    hasAnySourceMonth: Boolean,
    onCloneFromCurrent: () -> Unit,
    onStartEmpty: () -> Unit
) {
    val title = monthTitleAr(targetYearMonth)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CalendarToday,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = "لا توجد ميزانية مسجلة لشهر $title",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "يمكنك نسخ الراتب والحوافز والأقسام والبنود من الشهر الحالي (مع تصفير حالة الاستلام والسداد وترحيل تواريخ الاستحقاق)، أو بدء شهر فارغ.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (hasAnySourceMonth) {
                Button(
                    onClick = onCloneFromCurrent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("clone_into_month_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إنشاء ميزانية $title بنسخ بنود الشهر الحالي")
                }
            }
            OutlinedButton(
                onClick = onStartEmpty,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("start_empty_month_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("بدء شهر فارغ")
            }
        }
    }
}

@Composable
private fun DashboardTopBar(
    userName: String,
    localAvatarPath: String,
    avatarUpdatedAt: Long,
    isDarkTheme: Boolean,
    crashCount: Int,
    onAvatarClick: () -> Unit,
    onOpenFaultPanel: () -> Unit,
    onEditProfileClick: () -> Unit,
    onToggleTheme: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 2.dp)
        ) {
            ProfileAvatarCircle(
                userName = userName,
                avatarPath = localAvatarPath,
                avatarUpdatedAt = avatarUpdatedAt,
                size = 44.dp,
                borderWidth = 1.5.dp,
                showStatusDot = true,
                onClick = onAvatarClick,
                modifier = Modifier.testTag("header_profile_avatar")
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onEditProfileClick)
                    .padding(vertical = 2.dp, horizontal = 4.dp)
            ) {
                Text(
                    text = userName.ifBlank { "مستخدم محلي" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "AsserWallet • محلي 100%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BugQuickButton(
                crashCount = crashCount,
                onClick = onOpenFaultPanel
            )
            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier.testTag("theme_toggle_button")
            ) {
                Icon(
                    imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                    contentDescription = if (isDarkTheme) "التبديل للوضع الفاتح" else "التبديل للوضع الداكن",
                    tint = AsserTheme.colors.gold,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryHeaderCard(
    summary: BudgetSummary,
    onMonthPillClick: () -> Unit,
    onBaseSalaryChange: (Double) -> Unit,
    onSalaryReceiptToggle: (Boolean) -> Unit,
    onOpenSalaryDatePicker: () -> Unit,
    onAddIncomeClick: () -> Unit,
    onIncomeReceiptToggle: (IncomeEntryEntity, Boolean) -> Unit,
    onOpenIncomeDatePicker: (IncomeEntryEntity) -> Unit,
    onEditIncomeClick: (IncomeEntryEntity) -> Unit,
    onOpenFinalReport: () -> Unit,
    onOpenCloseMonthDialog: () -> Unit
) {
    // Keep editable input strings locally so cursor & typing never jump during recomposition.
    var salaryText by remember(summary.month.id) {
        mutableStateOf(formatPlainNumberForInput(summary.month.monthlyIncome))
    }

    // Sync external updates (e.g., from AI Chat tool execution) when values drift from parsed text.
    LaunchedEffect(summary.month.monthlyIncome) {
        val currentParsed = parseLocalizedDouble(salaryText) ?: 0.0
        if (kotlin.math.abs(currentParsed - summary.month.monthlyIncome) > 0.5) {
            salaryText = formatPlainNumberForInput(summary.month.monthlyIncome)
        }
    }

    val statusColor = if (summary.isDeficit) AsserTheme.colors.deficit else AsserTheme.colors.surplus
    val cardGradient = if (AsserTheme.colors.isDark) {
        Brush.verticalGradient(
            listOf(
                Color(0xFF122A3E),
                Color(0xFF0C1E2D)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color(0xFFFFFFFF),
                Color(0xFFF3F8F6)
            )
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, AsserTheme.colors.cardBorder),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .background(cardGradient)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Month Switcher Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AsserTheme.colors.inputBackground.copy(alpha = 0.65f))
                    .clickable(onClick = onMonthPillClick)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("month_switcher_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ميزانية مرتب ${summary.month.title}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "تبديل الشهر",
                    tint = AsserTheme.colors.gold
                )
            }

            // 3-Column Live Metrics
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MetricColumn(
                    label = "إجمالي الالتزامات",
                    value = formatCurrency(summary.totalCommitments),
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(44.dp)
                        .background(AsserTheme.colors.cardBorder)
                )
                MetricColumn(
                    label = if (summary.isDeficit) "العجز الشهري" else "الفائض الشهري",
                    value = formatCurrency(summary.surplusOrDeficit, showPositiveSign = true),
                    valueColor = statusColor,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(44.dp)
                        .background(AsserTheme.colors.cardBorder)
                )
                MetricColumn(
                    label = if (summary.isDeficit) "نسبة العجز" else "نسبة الوفر",
                    value = formatPercent(summary.ratioPercent),
                    valueColor = statusColor,
                    modifier = Modifier.weight(0.82f)
                )
            }

            // Dual Income Section: Base Salary + Multiple Additional Income Sources
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IncomeInputBox(
                    label = "الراتب الشهري الأساسي",
                    placeholder = "20,200",
                    text = salaryText,
                    onTextChange = { input ->
                        salaryText = input
                        val parsed = parseLocalizedDouble(input) ?: 0.0
                        onBaseSalaryChange(parsed)
                    },
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("base_salary_input")
                )

                // Additional Income Summary / Add Trigger Card
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WorkOutline,
                            contentDescription = null,
                            tint = AsserTheme.colors.gold,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "دخل إضافي (${summary.incomeEntries.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Surface(
                        onClick = onAddIncomeClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("add_income_entry_button"),
                        shape = RoundedCornerShape(14.dp),
                        color = AsserTheme.colors.inputBackground,
                        border = BorderStroke(1.dp, AsserTheme.colors.gold.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (summary.extraIncentives > 0.0) {
                                    formatCurrency(summary.extraIncentives)
                                } else {
                                    "إضافة دخل"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                fontWeight = FontWeight.Bold,
                                color = AsserTheme.colors.gold,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "إضافة دخل إضافي",
                                tint = AsserTheme.colors.gold,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Chips/Rows listing all additional income entries (checkbox + date + name + type + amount)
            // Plus Base Salary receipt checkbox & deposit date pill
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = AsserTheme.colors.inputBackground.copy(alpha = 0.65f),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Checkbox(
                        checked = summary.month.salaryReceived,
                        onCheckedChange = onSalaryReceiptToggle,
                        modifier = Modifier.testTag("salary_received_checkbox")
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (summary.month.salaryReceived) "الراتب الأساسي: تم الاستلام" else "الراتب الأساسي: لم ينزل بعد",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (summary.month.salaryReceived) AsserTheme.colors.surplus else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Surface(
                        onClick = onOpenSalaryDatePicker,
                        shape = RoundedCornerShape(8.dp),
                        color = if (summary.month.salaryReceived) {
                            AsserTheme.colors.surplusBackground
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            0.8.dp,
                            if (summary.month.salaryReceived) AsserTheme.colors.surplus.copy(alpha = 0.5f) else AsserTheme.colors.cardBorder
                        )
                    ) {
                        Text(
                            text = if (summary.month.salaryReceived) {
                                "نزل: ${formatShortArabicDate(summary.month.salaryReceivedDate ?: startOfTodayMillis())}"
                            } else {
                                "تحديد التاريخ"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (summary.month.salaryReceived) AsserTheme.colors.surplus else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (summary.incomeEntries.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    summary.incomeEntries.forEach { entry ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = if (entry.isReceived) {
                                AsserTheme.colors.surplusBackground.copy(alpha = 0.7f)
                            } else {
                                AsserTheme.colors.gold.copy(alpha = 0.1f)
                            },
                            border = BorderStroke(
                                0.8.dp,
                                if (entry.isReceived) {
                                    AsserTheme.colors.surplus.copy(alpha = 0.45f)
                                } else {
                                    AsserTheme.colors.gold.copy(alpha = 0.4f)
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 10.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Checkbox(
                                    checked = entry.isReceived,
                                    onCheckedChange = { checked -> onIncomeReceiptToggle(entry, checked) },
                                    modifier = Modifier.testTag("income_received_checkbox_${entry.id}")
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onEditIncomeClick(entry) }
                                ) {
                                    Text(
                                        text = "${entry.name} (${entry.type})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        onClick = { onOpenIncomeDatePicker(entry) },
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                                    ) {
                                        Text(
                                            text = if (entry.isReceived) {
                                                "نزل: ${formatShortArabicDate(entry.receivedDate ?: startOfTodayMillis())}"
                                            } else {
                                                "تم الاستلام؟ حدد التاريخ"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (entry.isReceived) AsserTheme.colors.surplus else AsserTheme.colors.gold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = formatCurrency(entry.amount),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMS),
                                    fontWeight = FontWeight.Bold,
                                    color = if (entry.isReceived) AsserTheme.colors.surplus else AsserTheme.colors.gold,
                                    modifier = Modifier.clickable { onEditIncomeClick(entry) }
                                )
                            }
                        }
                    }
                }
            }

            // Collected vs Expected Income Summary Strip
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "المحصل فعلياً: ${formatCurrency(summary.totalReceivedIncome)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = AsserTheme.colors.surplus,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "المتوقع: ${formatCurrency(summary.totalIncome)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                LinearProgressIndicator(
                    progress = { summary.receivedProgressFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = AsserTheme.colors.inputBackground,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(99.dp))
                )
            }

            // Total Available Income Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (summary.isDeficit) AsserTheme.colors.deficitBackground
                        else AsserTheme.colors.surplusBackground
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "إجمالي الدخل المتاح للشهر",
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor
                )
                Text(
                    text = formatCurrency(summary.totalIncome),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMS),
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }

            // Paid vs Remaining Strip + Final Report Button
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "المدفوع: ${formatCurrency(summary.totalPaid)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = AsserTheme.colors.surplus,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "المتبقي للسداد: ${formatCurrency(summary.totalRemaining)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = AsserTheme.colors.gold,
                        fontWeight = FontWeight.Bold
                    )
                }
                LinearProgressIndicator(
                    progress = { summary.paidProgressFraction },
                    color = AsserTheme.colors.surplus,
                    trackColor = AsserTheme.colors.inputBackground,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(99.dp))
                )
            }

            // Segmented Proportional Progress Bar
            SegmentedCategoryBar(categories = summary.categories)

            // Final Report & Close Month Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenFinalReport,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("open_final_report_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AsserTheme.colors.gold.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AsserTheme.colors.gold)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Assessment,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "التقرير النهائي",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                if (!summary.month.isClosed) {
                    OutlinedButton(
                        onClick = onOpenCloseMonthDialog,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("close_month_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "إقفال وترحيل",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_NUMS),
            fontWeight = FontWeight.Bold,
            color = valueColor,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun IncomeInputBox(
    label: String,
    placeholder: String,
    text: String,
    onTextChange: (String) -> Unit,
    accentColor: Color,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            color = AsserTheme.colors.inputBackground,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { raw ->
                        val cleaned = raw.filter { it.isDigit() || it == '.' || it == ',' || it in '٠'..'٩' }
                        onTextChange(cleaned)
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = TABULAR_NUMS
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier.weight(1f),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (text.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AsserTheme.colors.subtleText
                                )
                            }
                            innerTextField()
                        }
                    }
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = CURRENCY_SYMBOL,
                    style = MaterialTheme.typography.labelLarge,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun SegmentedCategoryBar(
    categories: List<CategoryWithItems>
) {
    val active = categories.filter { it.totalAmount > 0.0 }
    val total = active.sumOf { it.totalAmount }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(AsserTheme.colors.inputBackground)
    ) {
        if (total > 0.0) {
            Row(modifier = Modifier.fillMaxSize()) {
                active.forEach { cw ->
                    val fraction = (cw.totalAmount / total).toFloat().coerceAtLeast(0.015f)
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(fraction)
                            .background(parseHexColor(cw.category.colorHex))
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryAccordionCard(
    data: CategoryWithItems,
    onToggleExpand: () -> Unit,
    onEditCategory: () -> Unit,
    onAddSubItemClick: () -> Unit,
    onSubItemAmountChange: (itemId: Long, amount: Double, currentMax: Double) -> Unit,
    onToggleSubItemPaid: (SubItemEntity) -> Unit,
    onOpenPaymentDialog: (SubItemEntity) -> Unit,
    onOpenDueDatePicker: (SubItemEntity) -> Unit,
    onEditSubItem: (SubItemEntity) -> Unit,
    onDeleteSubItem: (SubItemEntity) -> Unit
) {
    val categoryColor = remember(data.category.colorHex) {
        parseHexColor(data.category.colorHex)
    }
    val rotation by animateFloatAsState(
        targetValue = if (data.category.isExpanded) 180f else 0f,
        animationSpec = spring(),
        label = "chevron_rotation"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("category_card_${data.category.id}"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (data.category.isExpanded) {
                categoryColor.copy(alpha = 0.45f)
            } else {
                AsserTheme.colors.cardBorder
            }
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Accordion Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(categoryColor)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = data.category.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = categoryColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = formatPercent(data.sharePercent),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = categoryColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatCurrency(data.totalAmount),
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = onEditCategory,
                    modifier = Modifier.testTag("edit_category_${data.category.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "تعديل قسم ${data.category.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (data.category.isExpanded) "طي القسم" else "عرض التفاصيل",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(rotation)
                )
            }

            // Expanded Sub-Items
            AnimatedVisibility(
                visible = data.category.isExpanded,
                enter = expandVertically(spring()) + fadeIn(),
                exit = shrinkVertically(spring()) + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                ) {
                    HorizontalDivider(color = AsserTheme.colors.cardBorder.copy(alpha = 0.7f))
                    Spacer(modifier = Modifier.height(6.dp))

                    if (data.items.isEmpty()) {
                        Text(
                            text = "لا توجد بنود فرعية بعد. أضف أول بند للبدء.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AsserTheme.colors.subtleText,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                    } else {
                        data.items.forEachIndexed { index, item ->
                            SubItemRow(
                                item = item,
                                accentColor = categoryColor,
                                onAmountChange = { newAmount ->
                                    onSubItemAmountChange(item.id, newAmount, item.maxSlider)
                                },
                                onTogglePaid = { onToggleSubItemPaid(item) },
                                onOpenPaymentDialog = { onOpenPaymentDialog(item) },
                                onOpenDueDatePicker = { onOpenDueDatePicker(item) },
                                onEdit = { onEditSubItem(item) },
                                onDelete = { onDeleteSubItem(item) }
                            )
                            if (index < data.items.lastIndex) {
                                HorizontalDivider(
                                    color = AsserTheme.colors.cardBorder.copy(alpha = 0.45f),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = onAddSubItemClick,
                        modifier = Modifier
                            .align(Alignment.Start)
                            .testTag("add_subitem_${data.category.id}"),
                        colors = ButtonDefaults.textButtonColors(contentColor = categoryColor)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "إضافة بند فرعي",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubItemRow(
    item: SubItemEntity,
    accentColor: Color,
    onAmountChange: (Double) -> Unit,
    onTogglePaid: () -> Unit,
    onOpenPaymentDialog: () -> Unit,
    onOpenDueDatePicker: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    // Local slider/text states prevent any UI jitter/reflow during rapid drags.
    var sliderValue by remember(item.id) { mutableFloatStateOf(item.amount.toFloat()) }
    var textValue by remember(item.id) { mutableStateOf(formatPlainNumberForInput(item.amount)) }
    var isDragging by remember(item.id) { mutableStateOf(false) }

    LaunchedEffect(item.amount, isDragging) {
        if (!isDragging) {
            sliderValue = item.amount.toFloat()
            val parsed = parseLocalizedDouble(textValue) ?: 0.0
            if (kotlin.math.abs(parsed - item.amount) > 0.5) {
                textValue = formatPlainNumberForInput(item.amount)
            }
        }
    }

    val effectiveMax = maxOf(item.maxSlider.toFloat(), sliderValue, 500f)
    val payStatus = item.paymentStatus()
    val statusColor = when (payStatus) {
        PaymentStatus.PAID -> AsserTheme.colors.surplus
        PaymentStatus.PARTIAL -> AsserTheme.colors.gold
        PaymentStatus.UNPAID -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val checkboxIcon = when (payStatus) {
        PaymentStatus.PAID -> Icons.Filled.CheckBox
        PaymentStatus.PARTIAL -> Icons.Filled.IndeterminateCheckBox
        PaymentStatus.UNPAID -> Icons.Filled.CheckBoxOutlineBlank
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onTogglePaid,
                modifier = Modifier.testTag("toggle_paid_${item.id}")
            ) {
                Icon(
                    imageVector = checkboxIcon,
                    contentDescription = payStatus.labelAr,
                    tint = statusColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (payStatus == PaymentStatus.PAID) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textDecoration = if (payStatus == PaymentStatus.PAID) {
                        TextDecoration.LineThrough
                    } else {
                        TextDecoration.None
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "تعديل ${item.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "حذف ${item.name}",
                    tint = AsserTheme.colors.deficit.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Compact Payment Status, Recurrence Badge & Due Date Pill Row
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                onClick = onOpenPaymentDialog,
                shape = RoundedCornerShape(10.dp),
                color = when (payStatus) {
                    PaymentStatus.PAID -> AsserTheme.colors.surplusBackground
                    PaymentStatus.PARTIAL -> AsserTheme.colors.gold.copy(alpha = 0.16f)
                    PaymentStatus.UNPAID -> AsserTheme.colors.inputBackground
                },
                border = BorderStroke(
                    0.8.dp,
                    when (payStatus) {
                        PaymentStatus.PAID -> AsserTheme.colors.surplus.copy(alpha = 0.55f)
                        PaymentStatus.PARTIAL -> AsserTheme.colors.gold.copy(alpha = 0.55f)
                        PaymentStatus.UNPAID -> AsserTheme.colors.cardBorder
                    }
                ),
                modifier = Modifier.testTag("payment_badge_${item.id}")
            ) {
                val badgeText = when (payStatus) {
                    PaymentStatus.PAID -> {
                        val pd = item.paidDate?.let { " • ${formatShortArabicDate(it)}" }.orEmpty()
                        "✔️ مدفوع$pd"
                    }
                    PaymentStatus.PARTIAL -> "جزئي • مدفوع ${formatCurrency(item.effectivePaidAmount())}"
                    PaymentStatus.UNPAID -> "سداد / جزئي"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // External Recurrence Badge (visible at a glance without opening edit dialog)
            val rec = item.recurrence()
            val recColor = when (rec) {
                ExpenseRecurrence.ONE_TIME -> AsserTheme.colors.gold
                ExpenseRecurrence.MONTHLY -> Color(0xFF3B82F6)
                else -> Color(0xFF8B5CF6)
            }
            Surface(
                onClick = onEdit,
                shape = RoundedCornerShape(10.dp),
                color = recColor.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, recColor.copy(alpha = 0.45f)),
                modifier = Modifier.testTag("recurrence_badge_${item.id}")
            ) {
                Text(
                    text = rec.shortBadgeAr,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = recColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    maxLines = 1
                )
            }

            val dueDate = item.dueDate
            val overdue = dueDate != null && payStatus != PaymentStatus.PAID && isOverdueDate(dueDate)
            val soon = dueDate != null && payStatus != PaymentStatus.PAID && !overdue && isDueSoon(dueDate)
            val dueColor = when {
                overdue -> AsserTheme.colors.deficit
                soon -> AsserTheme.colors.gold
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                onClick = onOpenDueDatePicker,
                shape = RoundedCornerShape(10.dp),
                color = when {
                    overdue -> AsserTheme.colors.deficitBackground
                    soon -> AsserTheme.colors.gold.copy(alpha = 0.14f)
                    else -> AsserTheme.colors.inputBackground
                },
                border = BorderStroke(
                    0.8.dp,
                    when {
                        overdue -> AsserTheme.colors.deficit.copy(alpha = 0.5f)
                        soon -> AsserTheme.colors.gold.copy(alpha = 0.5f)
                        else -> AsserTheme.colors.cardBorder
                    }
                ),
                modifier = Modifier.testTag("due_date_badge_${item.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarToday,
                        contentDescription = null,
                        tint = dueColor,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = if (dueDate != null) {
                            "${if (overdue) "متأخر: " else "استحقاق: "}${formatShortArabicDate(dueDate)}"
                        } else {
                            "استحقاق"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = dueColor,
                        maxLines = 1
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Slider(
                value = sliderValue.coerceIn(0f, effectiveMax),
                onValueChange = { next ->
                    isDragging = true
                    val stepped = (next / 50f).roundToLong() * 50f
                    sliderValue = stepped
                    textValue = if (stepped == 0f) "" else stepped.roundToLong().toString()
                },
                onValueChangeFinished = {
                    isDragging = false
                    onAmountChange(sliderValue.toDouble())
                },
                valueRange = 0f..effectiveMax,
                colors = SliderDefaults.colors(
                    thumbColor = accentColor,
                    activeTrackColor = accentColor,
                    inactiveTrackColor = AsserTheme.colors.inputBackground
                ),
                modifier = Modifier.weight(1f)
            )

            // Fixed-width direct numeric input prevents row reflow while sliding/typing.
            Surface(
                modifier = Modifier
                    .width(108.dp)
                    .height(44.dp),
                shape = RoundedCornerShape(12.dp),
                color = AsserTheme.colors.inputBackground,
                border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = textValue,
                        onValueChange = { raw ->
                            val cleaned = raw.filter { it.isDigit() || it == '.' || it in '٠'..'٩' }
                            textValue = cleaned
                            val parsed = parseLocalizedDouble(cleaned) ?: 0.0
                            sliderValue = parsed.toFloat()
                            onAmountChange(parsed)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End,
                            fontFeatureSettings = TABULAR_NUMS
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        cursorBrush = SolidColor(accentColor),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterEnd) {
                                if (textValue.isEmpty()) {
                                    Text(
                                        text = "0",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = AsserTheme.colors.subtleText,
                                            fontFeatureSettings = TABULAR_NUMS
                                        )
                                    )
                                }
                                inner()
                            }
                        }
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = CURRENCY_SYMBOL,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
