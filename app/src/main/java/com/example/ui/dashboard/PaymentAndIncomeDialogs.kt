package com.example.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.IncomeEntryEntity
import com.example.data.local.PRESET_INCOME_TYPES
import com.example.data.local.PaymentStatus
import com.example.data.local.SubItemEntity
import com.example.data.local.effectivePaidAmount
import com.example.data.local.paymentStatus
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.util.formatCurrency
import com.example.util.formatFullArabicDate
import com.example.util.formatPlainNumberForInput
import com.example.util.parseLocalizedDouble
import com.example.util.startOfTodayMillis
import kotlin.math.max
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentStatusDialog(
    item: SubItemEntity,
    onDismiss: () -> Unit,
    onSave: (paidAmount: Double, isMarkedPaid: Boolean, paidDate: Long?) -> Unit
) {
    val initialStatus = item.paymentStatus()
    var selectedStatus by remember(item.id) { mutableStateOf(initialStatus) }
    var paidDate by remember(item.id) { mutableStateOf(item.paidDate) }
    var showPaidDatePicker by remember { mutableStateOf(false) }
    var paidText by remember(item.id) {
        mutableStateOf(
            when (initialStatus) {
                PaymentStatus.PARTIAL -> formatPlainNumberForInput(item.effectivePaidAmount())
                PaymentStatus.PAID -> formatPlainNumberForInput(item.amount)
                PaymentStatus.UNPAID -> ""
            }
        )
    }

    val parsedPartial = (parseLocalizedDouble(paidText) ?: 0.0).coerceIn(0.0, item.amount)
    val previewPaid = when (selectedStatus) {
        PaymentStatus.UNPAID -> 0.0
        PaymentStatus.PARTIAL -> parsedPartial
        PaymentStatus.PAID -> item.amount
    }
    val previewRemaining = max(0.0, item.amount - previewPaid)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "حالة السداد",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${item.name} • الإجمالي ${formatCurrency(item.amount)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Status selector cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusChoiceChip(
                        label = "غير مدفوع",
                        selected = selectedStatus == PaymentStatus.UNPAID,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = { selectedStatus = PaymentStatus.UNPAID },
                        modifier = Modifier.weight(1f)
                    )
                    StatusChoiceChip(
                        label = "جزئي",
                        selected = selectedStatus == PaymentStatus.PARTIAL,
                        color = AsserTheme.colors.gold,
                        onClick = {
                            selectedStatus = PaymentStatus.PARTIAL
                            if (paidDate == null) paidDate = startOfTodayMillis()
                            if (paidText.isBlank() && item.amount > 0.0) {
                                paidText = formatPlainNumberForInput((item.amount * 0.5).roundToLong().toDouble())
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    StatusChoiceChip(
                        label = "تم الدفع",
                        selected = selectedStatus == PaymentStatus.PAID,
                        color = AsserTheme.colors.surplus,
                        onClick = {
                            selectedStatus = PaymentStatus.PAID
                            if (paidDate == null) paidDate = startOfTodayMillis()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (selectedStatus != PaymentStatus.UNPAID) {
                    OutlinedButton(
                        onClick = { showPaidDatePicker = true },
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
                            text = "تاريخ الدفع: ${formatFullArabicDate(paidDate ?: startOfTodayMillis())}"
                        )
                    }
                }

                if (selectedStatus == PaymentStatus.PARTIAL) {
                    OutlinedTextField(
                        value = paidText,
                        onValueChange = { raw ->
                            paidText = raw.filter { it.isDigit() || it == '.' || it in '٠'..'٩' }
                        },
                        label = { Text("المبلغ المدفوع حتى الآن (ج)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("partial_paid_input")
                    )

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(25, 50, 75).forEach { pct ->
                            val quickVal = ((item.amount * pct) / 100.0).roundToLong().toDouble()
                            FilterChip(
                                selected = kotlin.math.abs(parsedPartial - quickVal) < 1.0,
                                onClick = { paidText = formatPlainNumberForInput(quickVal) },
                                label = { Text("$pct%") }
                            )
                        }
                    }
                }

                // Live summary preview
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = AsserTheme.colors.inputBackground,
                    border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "المدفوع",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatCurrency(previewPaid),
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                fontWeight = FontWeight.Bold,
                                color = AsserTheme.colors.surplus
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "المتبقي للسداد",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatCurrency(previewRemaining),
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                fontWeight = FontWeight.Bold,
                                color = if (previewRemaining > 0.0) AsserTheme.colors.gold else AsserTheme.colors.surplus
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (selectedStatus) {
                        PaymentStatus.UNPAID -> onSave(0.0, false, null)
                        PaymentStatus.PARTIAL -> onSave(parsedPartial, false, paidDate ?: startOfTodayMillis())
                        PaymentStatus.PAID -> onSave(item.amount, true, paidDate ?: startOfTodayMillis())
                    }
                },
                modifier = Modifier.testTag("save_payment_button")
            ) {
                Text("حفظ الحالة")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )

    if (showPaidDatePicker) {
        ArabicDatePickerModal(
            initialLocalDateMillis = paidDate ?: startOfTodayMillis(),
            onDateSelected = { picked -> paidDate = picked },
            onDismiss = { showPaidDatePicker = false }
        )
    }
}

@Composable
private fun StatusChoiceChip(
    label: String,
    selected: Boolean,
    color: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) color.copy(alpha = 0.2f) else AsserTheme.colors.inputBackground,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) color else AsserTheme.colors.cardBorder
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) color else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IncomeEntryDialog(
    existingEntry: IncomeEntryEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, type: String, amount: Double, isReceived: Boolean, receivedDate: Long?) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var name by remember(existingEntry) { mutableStateOf(existingEntry?.name.orEmpty()) }
    var selectedType by remember(existingEntry) {
        mutableStateOf(existingEntry?.type ?: PRESET_INCOME_TYPES.first())
    }
    var amountText by remember(existingEntry) {
        mutableStateOf(
            if (existingEntry != null) formatPlainNumberForInput(existingEntry.amount) else ""
        )
    }
    var isReceived by remember(existingEntry) { mutableStateOf(existingEntry?.isReceived ?: false) }
    var receivedDate by remember(existingEntry) { mutableStateOf(existingEntry?.receivedDate) }
    var showDatePicker by remember { mutableStateOf(false) }

    val parsedAmount = parseLocalizedDouble(amountText) ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = if (existingEntry == null) "إضافة دخل إضافي" else "تعديل الدخل الإضافي",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم الدخل / المصدر") },
                    placeholder = { Text("مثال: حافز الربع الرابع أو عمل حر") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("income_entry_name_input")
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { raw ->
                        amountText = raw.filter { it.isDigit() || it == '.' || it in '٠'..'٩' }
                    },
                    label = { Text("المبلغ (ج)") },
                    placeholder = { Text("مثال: 3500") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("income_entry_amount_input")
                )

                Text(
                    text = "نوع الدخل:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PRESET_INCOME_TYPES.forEach { typeLabel ->
                        FilterChip(
                            selected = selectedType == typeLabel,
                            onClick = { selectedType = typeLabel },
                            label = { Text(typeLabel) }
                        )
                    }
                }

                // Receipt checkbox + deposit date selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            isReceived = !isReceived
                            receivedDate = if (isReceived) (receivedDate ?: startOfTodayMillis()) else null
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = isReceived,
                        onCheckedChange = { checked ->
                            isReceived = checked
                            receivedDate = if (checked) (receivedDate ?: startOfTodayMillis()) else null
                        }
                    )
                    Text(
                        text = "تم الاستلام / نزل في الحساب",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                if (isReceived) {
                    OutlinedButton(
                        onClick = { showDatePicker = true },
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
                            text = "تاريخ النزول: ${formatFullArabicDate(receivedDate ?: startOfTodayMillis())}"
                        )
                    }
                }

                if (existingEntry != null && onDelete != null) {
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
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("حذف بند الدخل")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && parsedAmount > 0.0) {
                        onSave(
                            name.trim(),
                            selectedType,
                            parsedAmount,
                            isReceived,
                            if (isReceived) (receivedDate ?: startOfTodayMillis()) else null
                        )
                    }
                },
                enabled = name.isNotBlank() && parsedAmount > 0.0,
                modifier = Modifier.testTag("save_income_entry_button")
            ) {
                Text(if (existingEntry == null) "إضافة" else "حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )

    if (showDatePicker) {
        ArabicDatePickerModal(
            initialLocalDateMillis = receivedDate ?: startOfTodayMillis(),
            onDateSelected = { picked -> receivedDate = picked },
            onDismiss = { showDatePicker = false }
        )
    }
}
