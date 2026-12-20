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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.BudgetSummary
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryWithItems
import com.example.data.local.MonthEntity
import com.example.data.local.SubItemEntity
import com.example.ui.diagnostics.BugQuickButton
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.util.CURRENCY_SYMBOL
import com.example.util.formatCurrency
import com.example.util.formatPercent
import com.example.util.formatPlainNumberForInput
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
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectMonth: (Long) -> Unit,
    onCreateMonth: (title: String, baseSalary: Double, cloneCurrent: Boolean) -> Unit,
    onBaseSalaryChange: (Double) -> Unit,
    onExtraIncentivesChange: (Double?) -> Unit,
    onToggleCategoryExpanded: (Long, Boolean) -> Unit,
    onAddCategory: (name: String, colorHex: String) -> Unit,
    onUpdateCategory: (id: Long, name: String, colorHex: String) -> Unit,
    onDeleteCategory: (Long) -> Unit,
    onAddSubItem: (categoryId: Long, name: String, amount: Double, maxSlider: Double?) -> Unit,
    onUpdateSubItemAmount: (itemId: Long, amount: Double, currentMax: Double) -> Unit,
    onUpdateSubItemDetails: (itemId: Long, name: String, amount: Double, maxSlider: Double) -> Unit,
    onDeleteSubItem: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var showMonthPicker by remember { mutableStateOf(false) }
    var showCreateMonthDialog by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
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
                onToggleTheme = { onToggleDarkTheme(!isDarkTheme) }
            )
        }

        // 2. Top Summary Card (Live 3-column metrics + Dual Income fields + Segmented Bar)
        item(key = "summary_card") {
            SummaryHeaderCard(
                summary = summary,
                onMonthPillClick = { showMonthPicker = true },
                onBaseSalaryChange = onBaseSalaryChange,
                onExtraIncentivesChange = onExtraIncentivesChange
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
                    text = "${summary.categories.size} أقسام رئيسية",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
            existingItem = null,
            onDismiss = { addingItemForCategory = null },
            onSave = { name, amount, maxSlider ->
                addingItemForCategory = null
                onAddSubItem(category.id, name, amount, maxSlider)
            }
        )
    }

    editingItemPair?.let { (category, item) ->
        SubItemEditorDialog(
            categoryName = category.name,
            existingItem = item,
            onDismiss = { editingItemPair = null },
            onSave = { name, amount, maxSlider ->
                editingItemPair = null
                onUpdateSubItemDetails(item.id, name, amount, maxSlider ?: item.maxSlider)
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
            modifier = Modifier.weight(1f)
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

@Composable
private fun SummaryHeaderCard(
    summary: BudgetSummary,
    onMonthPillClick: () -> Unit,
    onBaseSalaryChange: (Double) -> Unit,
    onExtraIncentivesChange: (Double?) -> Unit
) {
    // Keep editable input strings locally so cursor & typing never jump during recomposition.
    var salaryText by remember(summary.month.id) {
        mutableStateOf(formatPlainNumberForInput(summary.month.monthlyIncome))
    }
    var incentivesText by remember(summary.month.id) {
        mutableStateOf(formatPlainNumberForInput(summary.month.extraIncentives))
    }

    // Sync external updates (e.g., from AI Chat tool execution) when values drift from parsed text.
    LaunchedEffect(summary.month.monthlyIncome) {
        val currentParsed = parseLocalizedDouble(salaryText) ?: 0.0
        if (kotlin.math.abs(currentParsed - summary.month.monthlyIncome) > 0.5) {
            salaryText = formatPlainNumberForInput(summary.month.monthlyIncome)
        }
    }
    LaunchedEffect(summary.month.extraIncentives) {
        val currentParsed = parseLocalizedDouble(incentivesText)
        val dbVal = summary.month.extraIncentives
        if (dbVal == null && currentParsed != null && currentParsed > 0.0) {
            incentivesText = ""
        } else if (dbVal != null && kotlin.math.abs((currentParsed ?: 0.0) - dbVal) > 0.5) {
            incentivesText = formatPlainNumberForInput(dbVal)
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

            // Dual Editable Income Inputs: Base Salary + Extra Work Incentives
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

                IncomeInputBox(
                    label = "حوافز إضافية من العمل",
                    placeholder = "فارغ (اختياري)",
                    text = incentivesText,
                    onTextChange = { input ->
                        incentivesText = input
                        val parsed = parseLocalizedDouble(input)
                        onExtraIncentivesChange(parsed?.takeIf { it > 0.0 })
                    },
                    accentColor = AsserTheme.colors.gold,
                    leadingIcon = Icons.Outlined.WorkOutline,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("extra_incentives_input")
                )
            }

            // Total Available Income Strip (only when extra incentives are present, always crisp zero-reflow row)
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

            // Segmented Proportional Progress Bar
            SegmentedCategoryBar(categories = summary.categories)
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
    onAmountChange: (Double) -> Unit,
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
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
