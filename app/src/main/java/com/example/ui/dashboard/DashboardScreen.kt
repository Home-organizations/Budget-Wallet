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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.IndeterminateCheckBox
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.WorkOutline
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.BudgetSummary
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryWithItems
import com.example.data.local.IncomeEntryEntity
import com.example.data.local.MonthEntity
import com.example.data.local.PaymentStatus
import com.example.data.local.SubItemEntity
import com.example.data.local.SubItemSpec
import com.example.data.local.effectivePaidAmount
import com.example.data.local.installmentDisplayLabel
import com.example.data.local.paymentStatus
import com.example.data.local.remainingAmount
import com.example.ui.diagnostics.BugQuickButton
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.util.CURRENCY_SYMBOL
import com.example.util.formatCurrency
import com.example.util.formatPercent
import com.example.util.formatPlainNumberForInput
import com.example.util.formatShortArabicDate
import com.example.util.parseHexColor
import com.example.util.parseLocalizedDouble
import kotlin.math.roundToLong

@Composable
fun DashboardScreen(
    userName: String,
    userAvatarUrl: String?,
    summary: BudgetSummary?,
    allMonths: List<MonthEntity>,
    isDarkTheme: Boolean,
    isFirebaseReady: Boolean = true,
    crashCount: Int = 0,
    onOpenFaultPanel: () -> Unit = {},
    onEditProfileClick: () -> Unit = {},
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectMonth: (Long) -> Unit,
    onCreateMonth: (title: String, baseSalary: Double, cloneCurrent: Boolean) -> Unit,
    onBaseSalaryChange: (Double) -> Unit,
    onBaseSalaryCommitNow: (Double) -> Unit = onBaseSalaryChange,
    onToggleSalaryReceived: (received: Boolean, dateMillis: Long?) -> Unit = { _, _ -> },
    onExtraIncentivesChange: (Double?) -> Unit,
    onAddIncomeEntry: (name: String, type: String, amount: Double, isReceived: Boolean, isRecurring: Boolean) -> Unit = { _, _, _, _, _ -> },
    onUpdateIncomeEntry: (id: Long, name: String, type: String, amount: Double, isReceived: Boolean, isRecurring: Boolean, applyToFutureMonths: Boolean) -> Unit = { _, _, _, _, _, _, _ -> },
    onToggleIncomeReceived: (id: Long, isReceived: Boolean) -> Unit = { _, _ -> },
    onDeleteIncomeEntry: (Long) -> Unit = {},
    onToggleSubItemPaid: (Long) -> Unit = {},
    onSetSubItemPayment: (itemId: Long, paidAmount: Double, isMarkedPaid: Boolean) -> Unit = { _, _, _ -> },
    onToggleCategoryExpanded: (Long, Boolean) -> Unit,
    onAddCategory: (name: String, colorHex: String) -> Unit,
    onUpdateCategory: (id: Long, name: String, colorHex: String) -> Unit,
    onDeleteCategory: (Long) -> Unit,
    onAddSubItem: (categoryId: Long, spec: SubItemSpec) -> Unit,
    onUpdateSubItemAmountDebounced: (itemId: Long, amount: Double, currentMax: Double) -> Unit,
    onCommitSubItemAmountNow: (itemId: Long, amount: Double, currentMax: Double) -> Unit = onUpdateSubItemAmountDebounced,
    onUpdateSubItemDetails: (itemId: Long, spec: SubItemSpec, applyToFutureMonths: Boolean) -> Unit,
    onDeleteSubItem: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var showMonthPicker by remember { mutableStateOf(false) }
    var showCreateMonthDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var showFinalReportSheet by remember { mutableStateOf(false) }
    var showAddIncomeDialog by remember { mutableStateOf(false) }
    var editingIncomeEntry by remember { mutableStateOf<IncomeEntryEntity?>(null) }
    var showSalaryDatePicker by remember { mutableStateOf(false) }
    var paymentEditingItem by remember { mutableStateOf<SubItemEntity?>(null) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var addingItemForCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var editingItemPair by remember { mutableStateOf<Pair<CategoryEntity, SubItemEntity>?>(null) }

    if (summary == null) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "جاري تجهيز الميزانية...",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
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
                userAvatarUrl = userAvatarUrl,
                isDarkTheme = isDarkTheme,
                isFirebaseReady = isFirebaseReady,
                crashCount = crashCount,
                onOpenFaultPanel = onOpenFaultPanel,
                onEditProfileClick = onEditProfileClick,
                onToggleTheme = { onToggleDarkTheme(!isDarkTheme) }
            )
        }

        // 2. Top Summary Card (Live 3-column metrics + Dual Income fields + Segmented Bar)
        item(key = "summary_card") {
            SummaryHeaderCard(
                summary = summary,
                onMonthPillClick = { showMonthPicker = true },
                onBaseSalaryChange = onBaseSalaryChange,
                onBaseSalaryCommitNow = onBaseSalaryCommitNow,
                onToggleSalaryReceived = { received ->
                    onToggleSalaryReceived(received, if (received) summary.month.salaryReceivedDate else null)
                },
                onPickSalaryDate = { showSalaryDatePicker = true },
                onAddIncomeClick = { showAddIncomeDialog = true },
                onEditIncomeClick = { entry -> editingIncomeEntry = entry },
                onOpenFinalReport = { showFinalReportSheet = true }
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
                onSubItemAmountDebounced = onUpdateSubItemAmountDebounced,
                onSubItemAmountCommitNow = onCommitSubItemAmountNow,
                onToggleSubItemPaid = { item -> onToggleSubItemPaid(item.id) },
                onOpenPaymentDialog = { item -> paymentEditingItem = item },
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

    if (showMonthPicker) {
        MonthPickerDialog(
            months = allMonths,
            activeMonthId = summary.month.id,
            onSelect = onSelectMonth,
            onAddNew = { showCreateMonthDialog = true },
            onDismiss = { showMonthPicker = false }
        )
    }

    if (showCreateMonthDialog) {
        CreateMonthDialog(
            currentMonth = summary.month,
            onDismiss = { showCreateMonthDialog = false },
            onCreate = { title, salary, clone ->
                showCreateMonthDialog = false
                onCreateMonth(title, salary, clone)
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
            activeYearMonth = summary.month.yearMonth,
            existingItem = null,
            onDismiss = { addingItemForCategory = null },
            onSave = { spec, _ ->
                addingItemForCategory = null
                onAddSubItem(category.id, spec)
            }
        )
    }

    editingItemPair?.let { (category, item) ->
        SubItemEditorDialog(
            categoryName = category.name,
            activeYearMonth = summary.month.yearMonth,
            existingItem = item,
            onDismiss = { editingItemPair = null },
            onSave = { spec, applyToFuture ->
                editingItemPair = null
                onUpdateSubItemDetails(item.id, spec, applyToFuture)
            }
        )
    }

    if (showAddIncomeDialog) {
        IncomeEntryDialog(
            existingEntry = null,
            onDismiss = { showAddIncomeDialog = false },
            onSave = { name, type, amount, isReceived, isRecurring, _ ->
                showAddIncomeDialog = false
                onAddIncomeEntry(name, type, amount, isReceived, isRecurring)
            }
        )
    }

    editingIncomeEntry?.let { entry ->
        IncomeEntryDialog(
            existingEntry = entry,
            onDismiss = { editingIncomeEntry = null },
            onSave = { name, type, amount, isReceived, isRecurring, applyToFuture ->
                editingIncomeEntry = null
                onUpdateIncomeEntry(entry.id, name, type, amount, isReceived, isRecurring, applyToFuture)
            },
            onDelete = {
                editingIncomeEntry = null
                onDeleteIncomeEntry(entry.id)
            }
        )
    }

    if (showSalaryDatePicker) {
        ArabicDatePickerModal(
            initialLocalDateMillis = summary.month.salaryReceivedDate,
            onDateSelected = { pickedMillis ->
                onToggleSalaryReceived(true, pickedMillis)
            },
            onClearDate = {
                onToggleSalaryReceived(summary.month.salaryReceived, null)
            },
            onDismiss = { showSalaryDatePicker = false }
        )
    }

    paymentEditingItem?.let { item ->
        PaymentStatusDialog(
            item = item,
            onDismiss = { paymentEditingItem = null },
            onSave = { paidAmount, isMarkedPaid ->
                paymentEditingItem = null
                onSetSubItemPayment(item.id, paidAmount, isMarkedPaid)
            }
        )
    }

    if (showFinalReportSheet) {
        FinalReportSheet(
            summary = summary,
            onDismiss = { showFinalReportSheet = false },
            onEditItemPayment = { item ->
                paymentEditingItem = item
            }
        )
    }
}

@Composable
private fun DashboardTopBar(
    userName: String,
    userAvatarUrl: String?,
    isDarkTheme: Boolean,
    isFirebaseReady: Boolean,
    crashCount: Int,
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
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onEditProfileClick)
                .padding(vertical = 2.dp)
        ) {
            Box {
                if (!userAvatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = userAvatarUrl,
                        contentDescription = "صورة حساب المستخدم",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    )
                } else {
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = userName.take(1).ifBlank { "أ" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .align(Alignment.BottomStart)
                        .clip(CircleShape)
                        .background(if (isFirebaseReady) AsserTheme.colors.surplus else AsserTheme.colors.gold)
                        .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                )
            }

            Column {
                Text(
                    text = userName.ifBlank { if (isFirebaseReady) "حساب Google" else "مستخدم محلي" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isFirebaseReady) "AsserWallet • متصل وحفظ محلي" else "AsserWallet • وضع محلي",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isFirebaseReady) MaterialTheme.colorScheme.primary else AsserTheme.colors.gold,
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
    onBaseSalaryCommitNow: (Double) -> Unit,
    onToggleSalaryReceived: (Boolean) -> Unit,
    onPickSalaryDate: () -> Unit,
    onAddIncomeClick: () -> Unit,
    onEditIncomeClick: (IncomeEntryEntity) -> Unit,
    onOpenFinalReport: () -> Unit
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

            // Dual-Balance Clarity Tiles: Expected vs Actual Cash Balance
            val cashStatusColor = if (summary.isCashDeficit) AsserTheme.colors.deficit else MaterialTheme.colorScheme.primary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("expected_balance_tile"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (summary.isDeficit) AsserTheme.colors.deficitBackground else AsserTheme.colors.surplusBackground,
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "الوضع المتوقع",
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = formatCurrency(summary.expectedBalance, showPositiveSign = true),
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_NUMS),
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            maxLines = 1
                        )
                        Text(
                            text = "الدخل المتوقع: ${formatCurrency(summary.totalExpectedIncome)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = "الالتزامات: ${formatCurrency(summary.totalCommitments)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("actual_cash_balance_tile"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (summary.isCashDeficit) AsserTheme.colors.deficitBackground else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, cashStatusColor.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "الوضع الفعلي الكاش",
                            style = MaterialTheme.typography.labelSmall,
                            color = cashStatusColor,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = formatCurrency(summary.actualCashBalance, showPositiveSign = true),
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_NUMS),
                            fontWeight = FontWeight.Bold,
                            color = cashStatusColor,
                            maxLines = 1
                        )
                        Text(
                            text = "المحصل فعلياً: ${formatCurrency(summary.actualReceivedIncome)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = "المدفوع فعلياً: ${formatCurrency(summary.actualPaid)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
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
                    onCommitNow = {
                        val parsed = parseLocalizedDouble(salaryText) ?: 0.0
                        onBaseSalaryCommitNow(parsed)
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

            // Base Salary Received toggle + Receipt Date chip
            val salaryReceived = summary.month.salaryReceived
            val salaryAccent = if (salaryReceived) AsserTheme.colors.surplus else AsserTheme.colors.gold
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = if (salaryReceived) {
                    AsserTheme.colors.surplusBackground
                } else {
                    AsserTheme.colors.inputBackground.copy(alpha = 0.85f)
                },
                border = BorderStroke(
                    1.dp,
                    salaryAccent.copy(alpha = if (salaryReceived) 0.55f else 0.38f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleSalaryReceived(!salaryReceived) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Checkbox(
                            checked = salaryReceived,
                            onCheckedChange = { onToggleSalaryReceived(it) },
                            modifier = Modifier.testTag("salary_received_checkbox")
                        )
                        Column {
                            Text(
                                text = "الراتب الأساسي: تم الاستلام",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (salaryReceived) AsserTheme.colors.surplus else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (salaryReceived) "مضاف للرصيد الفعلي الكاش" else "متوقع فقط (غير مضاف للكاش الفعلي)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        onClick = onPickSalaryDate,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        border = BorderStroke(0.8.dp, salaryAccent.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("salary_received_date_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarToday,
                                contentDescription = "اختيار تاريخ استلام الراتب",
                                tint = salaryAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = summary.month.salaryReceivedDate?.let { formatShortArabicDate(it) } ?: "تاريخ النزول",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                color = salaryAccent,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Chips listing all additional income entries (name + type + amount)
            if (summary.incomeEntries.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    summary.incomeEntries.forEach { entry ->
                        val chipColor = if (entry.isReceived) AsserTheme.colors.surplus else AsserTheme.colors.gold
                        Surface(
                            onClick = { onEditIncomeClick(entry) },
                            shape = RoundedCornerShape(10.dp),
                            color = chipColor.copy(alpha = 0.14f),
                            border = BorderStroke(0.8.dp, chipColor.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (entry.isReceived) "مستلم" else "متوقع",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = chipColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = "${entry.name} (${entry.type})" + if (entry.isRecurring) " • متكرر" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatCurrency(entry.amount),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                    fontWeight = FontWeight.Bold,
                                    color = chipColor
                                )
                            }
                        }
                    }
                }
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

            // Final Report Button
            OutlinedButton(
                onClick = onOpenFinalReport,
                modifier = Modifier
                    .fillMaxWidth()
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
                    text = "عرض التقرير النهائي ومشاركته",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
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
    onCommitNow: () -> Unit = {},
    accentColor: Color,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var hadFocus by remember { mutableStateOf(false) }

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
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            onCommitNow()
                            focusManager.clearFocus()
                        }
                    ),
                    cursorBrush = SolidColor(accentColor),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                hadFocus = true
                            } else if (hadFocus) {
                                hadFocus = false
                                onCommitNow()
                            }
                        },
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
    onSubItemAmountDebounced: (itemId: Long, amount: Double, currentMax: Double) -> Unit,
    onSubItemAmountCommitNow: (itemId: Long, amount: Double, currentMax: Double) -> Unit,
    onToggleSubItemPaid: (SubItemEntity) -> Unit,
    onOpenPaymentDialog: (SubItemEntity) -> Unit,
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
                                onAmountDebounced = { newAmount ->
                                    onSubItemAmountDebounced(item.id, newAmount, item.maxSlider)
                                },
                                onAmountCommitNow = { newAmount ->
                                    onSubItemAmountCommitNow(item.id, newAmount, item.maxSlider)
                                },
                                onTogglePaid = { onToggleSubItemPaid(item) },
                                onOpenPaymentDialog = { onOpenPaymentDialog(item) },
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

@Composable
private fun SubItemRow(
    item: SubItemEntity,
    accentColor: Color,
    onAmountDebounced: (Double) -> Unit,
    onAmountCommitNow: (Double) -> Unit,
    onTogglePaid: () -> Unit,
    onOpenPaymentDialog: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    // Local slider/text states prevent any UI jitter/reflow during rapid drags.
    var sliderValue by remember(item.id) { mutableFloatStateOf(item.amount.toFloat()) }
    var textValue by remember(item.id) { mutableStateOf(formatPlainNumberForInput(item.amount)) }
    var isDragging by remember(item.id) { mutableStateOf(false) }
    var hadFocus by remember(item.id) { mutableStateOf(false) }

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
                val instLabel = item.installmentDisplayLabel()
                val metaParts = buildList {
                    if (instLabel != null) add(instLabel)
                    else if (item.isRecurring) add("شهري متكرر")
                    item.dueDayOfMonth?.let { add("يوم $it") }
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = if (item.isInstallment) AsserTheme.colors.gold else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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

        // Compact Payment Status & Partial Payment Pill Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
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
                    PaymentStatus.PAID -> "✔️ تم الدفع بالكامل"
                    PaymentStatus.PARTIAL -> "دفع جزئي • مدفوع ${formatCurrency(item.effectivePaidAmount())} • متبقي ${formatCurrency(item.remainingAmount())}"
                    PaymentStatus.UNPAID -> "تحديد دفع جزئي / سداد"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                    onAmountCommitNow(sliderValue.toDouble())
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
                            onAmountDebounced(parsed)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.End,
                            fontFeatureSettings = TABULAR_NUMS
                        ),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val parsed = parseLocalizedDouble(textValue) ?: 0.0
                                onAmountCommitNow(parsed)
                                focusManager.clearFocus()
                            }
                        ),
                        cursorBrush = SolidColor(accentColor),
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    hadFocus = true
                                } else if (hadFocus) {
                                    hadFocus = false
                                    val parsed = parseLocalizedDouble(textValue) ?: 0.0
                                    onAmountCommitNow(parsed)
                                }
                            },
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
