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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.data.local.IncomeEntryEntity
import com.example.data.local.PRESET_INCOME_TYPES
import com.example.data.local.PaymentStatus
import com.example.data.local.SubItemEntity
import com.example.data.local.effectivePaidAmount
import com.example.data.local.paymentStatus
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.util.formatCurrency
import com.example.util.formatPlainNumberForInput
import com.example.util.parseLocalizedDouble
import kotlin.math.max
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentStatusDialog(
    item: SubItemEntity,
    onDismiss: () -> Unit,
    onSave: (paidAmount: Double, isMarkedPaid: Boolean) -> Unit
) {
    val initialStatus = item.paymentStatus()
    var selectedStatus by remember(item.id) { mutableStateOf(initialStatus) }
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
                        onClick = { selectedStatus = PaymentStatus.PAID },
                        modifier = Modifier.weight(1f)
                    )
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
                        PaymentStatus.UNPAID -> onSave(0.0, false)
                        PaymentStatus.PARTIAL -> onSave(parsedPartial, false)
                        PaymentStatus.PAID -> onSave(item.amount, true)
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
    onSave: (name: String, type: String, amount: Double, isReceived: Boolean, isRecurring: Boolean, applyToFutureMonths: Boolean) -> Unit,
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
    var isReceived by remember(existingEntry) {
        mutableStateOf(existingEntry?.isReceived ?: false)
    }
    var isRecurring by remember(existingEntry) {
        mutableStateOf(existingEntry?.isRecurring ?: false)
    }
    var applyToFutureMonths by remember(existingEntry) { mutableStateOf(false) }

    val showScopeChoice = existingEntry != null && existingEntry.isRecurring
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
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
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

                // Received vs Expected toggle
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = AsserTheme.colors.inputBackground,
                    border = BorderStroke(
                        1.dp,
                        if (isReceived) AsserTheme.colors.surplus.copy(alpha = 0.5f)
                        else AsserTheme.colors.gold.copy(alpha = 0.5f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isReceived) "تم الاستلام فعلياً (كاش)" else "دخل متوقع (لم يُستلم بعد)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isReceived) AsserTheme.colors.surplus else AsserTheme.colors.gold
                            )
                            Text(
                                text = if (isReceived) "يدخل في الرصيد الفعلي الكاش" else "يظهر في الوضع المتوقع فقط",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = isReceived,
                            onCheckedChange = { isReceived = it },
                            modifier = Modifier.testTag("income_received_switch")
                        )
                    }
                }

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

                // Recurring monthly income checkbox
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AsserTheme.colors.inputBackground,
                    border = BorderStroke(1.dp, AsserTheme.colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { isRecurring = !isRecurring }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isRecurring,
                            onCheckedChange = { isRecurring = it },
                            modifier = Modifier.testTag("income_recurring_checkbox")
                        )
                        Text(
                            text = "دخل / حافز شهري متكرر تلقائياً",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (showScopeChoice) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                Text(
                                    text = "هذا الشهر فقط",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (!applyToFutureMonths) FontWeight.Bold else FontWeight.Normal,
                                    color = if (!applyToFutureMonths) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp)
                                )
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
                                Text(
                                    text = "هذا الشهر وجميع الشهور القادمة",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (applyToFutureMonths) FontWeight.Bold else FontWeight.Normal,
                                    color = if (applyToFutureMonths) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                )
                            }
                        }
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
                            isRecurring,
                            applyToFutureMonths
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
}
