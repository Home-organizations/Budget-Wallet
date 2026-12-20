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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.ui.unit.dp
import com.example.data.local.CategoryEntity
import com.example.data.local.ExpenseRecurrence
import com.example.data.local.MonthEntity
import com.example.data.local.SubItemEntity
import com.example.data.local.recurrence
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.PresetCategoryColors
import com.example.util.formatCurrency
import com.example.util.formatFullArabicDate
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubItemEditorDialog(
    categoryName: String,
    existingItem: SubItemEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, amount: Double, maxSlider: Double?, dueDate: Long?, recurrenceMonths: Int) -> Unit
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
    var dueDate by remember(existingItem) { mutableStateOf(existingItem?.dueDate) }
    var showDueDatePicker by remember { mutableStateOf(false) }
    var selectedRecurrence by remember(existingItem) {
        mutableStateOf(existingItem?.recurrence() ?: ExpenseRecurrence.MONTHLY)
    }
    var recurrenceMenuExpanded by remember { mutableStateOf(false) }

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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم البند") },
                    placeholder = { Text("مثال: اشتراك الإنترنت") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("subitem_name_input")
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("القيمة (ج)") },
                    placeholder = { Text("0") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("subitem_amount_input")
                )

                OutlinedTextField(
                    value = maxSliderText,
                    onValueChange = { maxSliderText = it },
                    label = { Text("الحد الأقصى للسلايدر (اختياري)") },
                    placeholder = { Text("يحسب تلقائياً عند تركه فارغاً") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                // Recurrence / Frequency Dropdown (تكرار الالتزام)
                ExposedDropdownMenuBox(
                    expanded = recurrenceMenuExpanded,
                    onExpandedChange = { recurrenceMenuExpanded = !recurrenceMenuExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    @Suppress("DEPRECATION")
                    OutlinedTextField(
                        value = selectedRecurrence.labelAr,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("تكرار الالتزام") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = recurrenceMenuExpanded)
                        },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                            .testTag("subitem_recurrence_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = recurrenceMenuExpanded,
                        onDismissRequest = { recurrenceMenuExpanded = false }
                    ) {
                        ExpenseRecurrence.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.labelAr) },
                                onClick = {
                                    selectedRecurrence = option
                                    recurrenceMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showDueDatePicker = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarToday,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = dueDate?.let { "تاريخ الاستحقاق: ${formatFullArabicDate(it)}" }
                            ?: "تحديد تاريخ الاستحقاق (اختياري)"
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = parseLocalizedDouble(amountText) ?: 0.0
                    val maxSlider = parseLocalizedDouble(maxSliderText)
                    if (name.isNotBlank()) {
                        onSave(name.trim(), amount, maxSlider, dueDate, selectedRecurrence.months)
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

    if (showDueDatePicker) {
        ArabicDatePickerModal(
            initialLocalDateMillis = dueDate,
            onDateSelected = { picked -> dueDate = picked },
            onDismiss = { showDueDatePicker = false },
            onClearDate = { dueDate = null }
        )
    }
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
