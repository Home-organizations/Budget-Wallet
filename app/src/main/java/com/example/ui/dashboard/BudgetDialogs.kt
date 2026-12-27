package com.example.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.CategoryEntity
import com.example.data.local.MonthEntity
import com.example.data.local.SubItemEntity
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.PresetCategoryColors
import com.example.util.formatCurrency
import com.example.util.formatPlainNumberForInput
import com.example.util.parseHexColor
import com.example.util.parseLocalizedDouble

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryEditorDialog(
    existingCategory: CategoryEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, colorHex: String) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var name by remember(existingCategory) { mutableStateOf(existingCategory?.name.orEmpty()) }
    var selectedHex by remember(existingCategory) {
        mutableStateOf(existingCategory?.colorHex ?: PresetCategoryColors.first().second)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (existingCategory == null) "إضافة قسم رئيسي جديد" else "تعديل القسم",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم القسم الرئيسي") },
                    placeholder = { Text("مثال: فواتير واشتراكات") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("category_name_input")
                )

                Text(
                    text = "اختر لون القسم:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PresetCategoryColors.forEach { (label, hex) ->
                        val color = parseHexColor(hex)
                        val isSelected = selectedHex.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(color.copy(alpha = if (isSelected) 1f else 0.78f))
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { selectedHex = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "تم اختيار اللون $label",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                if (existingCategory != null && onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = AsserTheme.colors.deficit
                        ),
                        border = BorderStroke(1.dp, AsserTheme.colors.deficit.copy(alpha = 0.5f))
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("حذف هذا القسم وجميع بنوده")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(name.trim(), selectedHex)
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("save_category_button")
            ) {
                Text(if (existingCategory == null) "إضافة" else "حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}

@Composable
fun SubItemEditorDialog(
    categoryName: String,
    activeYearMonth: String?,
    existingItem: SubItemEntity?,
    onDismiss: () -> Unit,
    onSave: (spec: com.example.data.local.SubItemSpec, applyToFutureMonths: Boolean) -> Unit
) {
    var name by remember(existingItem) { mutableStateOf(existingItem?.name.orEmpty()) }
    var amountText by remember(existingItem) {
        mutableStateOf(
            if (existingItem != null) formatPlainNumberForInput(existingItem.amount) else ""
        )
    }
    var maxSliderText by remember(existingItem) {
        mutableStateOf(
            if (existingItem != null) formatPlainNumberForInput(existingItem.maxSlider) else ""
        )
    }
    var isRecurring by remember(existingItem) { mutableStateOf(existingItem?.isRecurring ?: false) }
    var isInstallment by remember(existingItem) { mutableStateOf(existingItem?.isInstallment ?: false) }
    var totalMonthsText by remember(existingItem) {
        mutableStateOf(existingItem?.installmentTotalMonths?.toString().orEmpty())
    }
    var remainingMonthsText by remember(existingItem) {
        mutableStateOf(existingItem?.installmentRemainingMonths?.toString().orEmpty())
    }
    var dueDayText by remember(existingItem) {
        mutableStateOf(existingItem?.dueDayOfMonth?.toString().orEmpty())
    }
    var applyToFutureMonths by remember(existingItem) { mutableStateOf(false) }

    val parsedTotalMonths = totalMonthsText.toIntOrNull()?.takeIf { it > 0 }
    val parsedRemainingMonths = remainingMonthsText.toIntOrNull()?.takeIf { it > 0 } ?: parsedTotalMonths
    val previewEndYm = if (isInstallment) {
        com.example.data.local.computeInstallmentEndMonth(activeYearMonth, parsedRemainingMonths)
    } else null
    val showScopeChoice = existingItem != null && (existingItem.isRecurring || existingItem.isInstallment)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Column {
                Text(
                    text = if (existingItem == null) "إضافة بند فرعي" else "تعديل البند الفرعي",
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = categoryName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("اسم البند") },
                        placeholder = { Text("مثال: اشتراك الإنترنت أو قسط تلفاز") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("subitem_name_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it },
                            label = { Text("القيمة (ج)") },
                            placeholder = { Text("0") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("subitem_amount_input")
                        )
                        OutlinedTextField(
                            value = dueDayText,
                            onValueChange = { raw ->
                                dueDayText = raw.filter { it.isDigit() }.take(2)
                            },
                            label = { Text("يوم الاستحقاق") },
                            placeholder = { Text("20") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(108.dp)
                        )
                    }

                    OutlinedTextField(
                        value = maxSliderText,
                        onValueChange = { maxSliderText = it },
                        label = { Text("الحد الأقصى للسلايدر (اختياري)") },
                        placeholder = { Text("يحسب تلقائياً") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Recurrence / Installment controls
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AsserTheme.colors.inputBackground,
                        border = BorderStroke(1.dp, AsserTheme.colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        isRecurring = !isRecurring
                                        if (isRecurring) isInstallment = false
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isRecurring,
                                    onCheckedChange = {
                                        isRecurring = it
                                        if (it) isInstallment = false
                                    }
                                )
                                Text(
                                    text = "التزام شهري متكرر تلقائياً",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        isInstallment = !isInstallment
                                        if (isInstallment) isRecurring = false
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isInstallment,
                                    onCheckedChange = {
                                        isInstallment = it
                                        if (it) isRecurring = false
                                    }
                                )
                                Text(
                                    text = "قسط محدد المدة (يتوقف تلقائياً)",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                            }

                            if (isInstallment) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    OutlinedTextField(
                                        value = totalMonthsText,
                                        onValueChange = { raw ->
                                            totalMonthsText = raw.filter { it.isDigit() }.take(3)
                                            if (remainingMonthsText.isBlank()) {
                                                remainingMonthsText = totalMonthsText
                                            }
                                        },
                                        label = { Text("إجمالي الشهور") },
                                        placeholder = { Text("15") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = remainingMonthsText,
                                        onValueChange = { raw ->
                                            remainingMonthsText = raw.filter { it.isDigit() }.take(3)
                                        },
                                        label = { Text("المتبقي") },
                                        placeholder = { Text("15") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                com.example.data.local.formatYearMonthArabic(previewEndYm)?.let { endLabel ->
                                    Text(
                                        text = "ينتهي القسط تلقائياً بعد: $endLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Edit scope prompt for recurring / installment items
                    if (showScopeChoice) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "نطاق تطبيق التعديل:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    onClick = { applyToFutureMonths = false },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (!applyToFutureMonths) MaterialTheme.colorScheme.primaryContainer else AsserTheme.colors.inputBackground,
                                    border = BorderStroke(
                                        1.dp,
                                        if (!applyToFutureMonths) MaterialTheme.colorScheme.primary else AsserTheme.colors.cardBorder
                                    )
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "هذا الشهر فقط",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (!applyToFutureMonths) FontWeight.Bold else FontWeight.Normal,
                                            color = if (!applyToFutureMonths) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { applyToFutureMonths = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (applyToFutureMonths) MaterialTheme.colorScheme.primaryContainer else AsserTheme.colors.inputBackground,
                                    border = BorderStroke(
                                        1.dp,
                                        if (applyToFutureMonths) MaterialTheme.colorScheme.primary else AsserTheme.colors.cardBorder
                                    )
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "هذا الشهر وجميع الشهور القادمة",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (applyToFutureMonths) FontWeight.Bold else FontWeight.Normal,
                                            color = if (applyToFutureMonths) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = parseLocalizedDouble(amountText) ?: 0.0
                    val maxSlider = parseLocalizedDouble(maxSliderText)
                    val dueDay = dueDayText.toIntOrNull()?.takeIf { it in 1..31 }
                    if (name.isNotBlank()) {
                        onSave(
                            com.example.data.local.SubItemSpec(
                                name = name.trim(),
                                amount = amount,
                                maxSlider = maxSlider,
                                isRecurring = isRecurring,
                                isInstallment = isInstallment,
                                installmentTotalMonths = parsedTotalMonths,
                                installmentRemainingMonths = parsedRemainingMonths,
                                dueDayOfMonth = dueDay
                            ),
                            applyToFutureMonths
                        )
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("save_subitem_button")
            ) {
                Text(if (existingItem == null) "إضافة" else "حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}

@Composable
fun CreateMonthDialog(
    currentMonth: MonthEntity?,
    onDismiss: () -> Unit,
    onCreate: (title: String, baseSalary: Double, cloneCurrent: Boolean) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var salaryText by remember(currentMonth) {
        mutableStateOf(
            formatPlainNumberForInput(currentMonth?.monthlyIncome ?: 20200.0)
        )
    }
    var cloneCurrent by remember(currentMonth) { mutableStateOf(currentMonth != null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text("دورة شهرية جديدة", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("اسم الدورة الشهرية") },
                    placeholder = { Text("مثال: يناير 2027 (حتى 20 فبراير)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("month_title_input")
                )

                OutlinedTextField(
                    value = salaryText,
                    onValueChange = { salaryText = it },
                    label = { Text("الراتب الأساسي لهذا الشهر (ج)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                if (currentMonth != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { cloneCurrent = !cloneCurrent }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = cloneCurrent,
                            onCheckedChange = { cloneCurrent = it }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "نسخ جميع أقسام وبنود الشهر الحالي",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val salary = parseLocalizedDouble(salaryText) ?: (currentMonth?.monthlyIncome ?: 20200.0)
                    onCreate(title.trim().ifEmpty { "دورة شهرية جديدة" }, salary, cloneCurrent)
                },
                modifier = Modifier.testTag("create_month_button")
            ) {
                Text("إنشاء")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}

@Composable
fun MonthPickerDialog(
    months: List<MonthEntity>,
    activeMonthId: Long?,
    onSelect: (Long) -> Unit,
    onAddNew: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text("اختر الدورة الشهرية", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                months.forEach { month ->
                    val selected = month.id == activeMonthId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelect(month.id)
                                onDismiss()
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            AsserTheme.colors.elevatedCard
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else AsserTheme.colors.cardBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = month.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                val extraText = month.extraIncentives?.takeIf { it > 0 }?.let {
                                    " + حوافز ${formatCurrency(it)}"
                                }.orEmpty()
                                Text(
                                    text = "الراتب: ${formatCurrency(month.monthlyIncome)}$extraText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "الشهر النشط",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onAddNew()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("+ إنشاء أو نسخ شهر جديد")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق")
            }
        }
    )
}
