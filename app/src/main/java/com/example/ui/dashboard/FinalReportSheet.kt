package com.example.ui.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import android.graphics.Bitmap
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BudgetSummary
import com.example.data.local.CategoryWithItems
import com.example.data.local.PaymentStatus
import com.example.data.local.SubItemEntity
import com.example.data.local.effectivePaidAmount
import com.example.data.local.dueDate
import com.example.data.local.isClosed
import com.example.data.local.paidDate
import com.example.data.local.paymentStatus
import com.example.data.local.receivedDate
import com.example.data.local.recurrence
import com.example.data.local.remainingAmount
import com.example.data.local.salaryReceived
import com.example.data.local.salaryReceivedDate
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.util.formatCurrency
import com.example.util.formatFullArabicDate
import com.example.util.formatPercent
import com.example.util.formatShortArabicDate
import com.example.util.parseHexColor
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ReportFilter(val labelAr: String) {
    ALL("الكل"),
    PAID("مدفوع"),
    PARTIAL("جزئي"),
    UNPAID("غير مدفوع")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FinalReportSheet(
    summary: BudgetSummary,
    userAvatarPath: String? = null,
    onDismiss: () -> Unit,
    onEditItemPayment: (SubItemEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFilter by remember { mutableStateOf(ReportFilter.ALL) }
    var notice by remember { mutableStateOf<String?>(null) }
    var isRenderingImage by remember { mutableStateOf(false) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap?.let { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    val filteredCategories = remember(summary, selectedFilter) {
        summary.categories.mapNotNull { cw ->
            val items = when (selectedFilter) {
                ReportFilter.ALL -> cw.items
                ReportFilter.PAID -> cw.items.filter { it.paymentStatus() == PaymentStatus.PAID }
                ReportFilter.PARTIAL -> cw.items.filter { it.paymentStatus() == PaymentStatus.PARTIAL }
                ReportFilter.UNPAID -> cw.items.filter { it.paymentStatus() == PaymentStatus.UNPAID }
            }
            if (items.isEmpty()) null else cw.copy(items = items)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Assessment,
                        contentDescription = null,
                        tint = AsserTheme.colors.gold,
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            text = "التقرير النهائي للميزانية",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = summary.month.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "إغلاق التقرير"
                    )
                }
            }

            notice?.let { msg ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Copy / Text Share / Long Screenshot Share Actions
                item(key = "report_actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val text = buildShareableReportText(summary, filteredCategories, selectedFilter.labelAr)
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("AsserWallet Final Report", text))
                                    DiagnosticLogger.log(DiagnosticCategory.REPORT, "Copied report text (filter=${selectedFilter.name}, chars=${text.length})")
                                    notice = "تم نسخ التقرير النهائي."
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("copy_final_report_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("نسخ التقرير")
                            }
                            OutlinedButton(
                                onClick = {
                                    val text = buildShareableReportText(summary, filteredCategories, selectedFilter.labelAr)
                                    DiagnosticLogger.log(DiagnosticCategory.REPORT, "Sharing report text (filter=${selectedFilter.name}, chars=${text.length})")
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "التقرير النهائي - ${summary.month.title}")
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(sendIntent, "مشاركة التقرير كنص")
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("share_final_report_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("مشاركة كنص")
                            }
                        }

                        Button(
                            onClick = {
                                if (isRenderingImage) return@Button
                                isRenderingImage = true
                                notice = null
                                scope.launch {
                                    val renderStart = System.currentTimeMillis()
                                    val res = runCatching {
                                        ReportImageRenderer.renderFullReportBitmap(
                                            summary = summary,
                                            filteredCategories = filteredCategories,
                                            filterLabel = selectedFilter.labelAr,
                                            userAvatarPath = userAvatarPath
                                        )
                                    }
                                    val renderMs = System.currentTimeMillis() - renderStart
                                    isRenderingImage = false
                                    res.onSuccess { bmp ->
                                        DiagnosticLogger.log(
                                            DiagnosticCategory.REPORT,
                                            "Rendered long PNG: ${bmp.width}x${bmp.height} (filter=${selectedFilter.name})",
                                            renderMs
                                        )
                                        previewBitmap?.let { old -> if (!old.isRecycled) old.recycle() }
                                        previewBitmap = bmp
                                    }.onFailure { err ->
                                        DiagnosticLogger.log(
                                            DiagnosticCategory.ERROR,
                                            "[REPORT] PNG render failed: ${err.javaClass.simpleName}: ${err.message}",
                                            renderMs
                                        )
                                        notice = "تعذر إنشاء صورة التقرير: ${err.localizedMessage ?: "خطأ"}"
                                    }
                                }
                            },
                            enabled = !isRenderingImage,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("share_long_image_report_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isRenderingImage) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("جاري تجهيز الصورة الطويلة...")
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Image,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("مشاركة كصورة طويلة (مع قص قبل الإرسال)")
                            }
                        }
                    }
                }

                // 2. Executive KPI Summary Card
                item(key = "report_kpi_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val pctPaid = (summary.paidProgressFraction * 100f).toInt()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "نسبة سداد الالتزامات",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "$pctPaid% (${summary.paidItemsCount}/${summary.totalItemsCount} مدفوع)",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_NUMS),
                                    color = AsserTheme.colors.surplus,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            LinearProgressIndicator(
                                progress = { summary.paidProgressFraction },
                                color = AsserTheme.colors.surplus,
                                trackColor = AsserTheme.colors.inputBackground,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(99.dp))
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReportKpiTile(
                                    label = "إجمالي الدخل",
                                    value = formatCurrency(summary.totalIncome),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                ReportKpiTile(
                                    label = "إجمالي الالتزامات",
                                    value = formatCurrency(summary.totalCommitments),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReportKpiTile(
                                    label = "تم دفعه فعلياً",
                                    value = formatCurrency(summary.totalPaid),
                                    color = AsserTheme.colors.surplus,
                                    modifier = Modifier.weight(1f)
                                )
                                ReportKpiTile(
                                    label = "المتبقي للسداد",
                                    value = formatCurrency(summary.totalRemaining),
                                    color = AsserTheme.colors.gold,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReportKpiTile(
                                    label = if (summary.isDeficit) "العجز المتوقع" else "الفائض المتوقع",
                                    value = formatCurrency(summary.surplusOrDeficit, showPositiveSign = true),
                                    color = if (summary.isDeficit) AsserTheme.colors.deficit else AsserTheme.colors.surplus,
                                    modifier = Modifier.weight(1f)
                                )
                                ReportKpiTile(
                                    label = "المتبقي حالياً بعد المدفوع",
                                    value = formatCurrency(summary.cashOnHandAfterPaid, showPositiveSign = true),
                                    color = if (summary.cashOnHandAfterPaid < 0) AsserTheme.colors.deficit else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // 3. Income Breakdown Card
                item(key = "report_income_breakdown") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "تفصيل مصادر الدخل",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            val salaryStatusLabel = if (summary.month.salaryReceived) {
                                val dt = summary.month.salaryReceivedDate?.let { " • نزل ${formatShortArabicDate(it)}" }.orEmpty()
                                "الراتب الشهري الأساسي (تم الاستلام$dt)"
                            } else {
                                "الراتب الشهري الأساسي (لم ينزل بعد)"
                            }
                            ReportSimpleRow(
                                salaryStatusLabel,
                                formatCurrency(summary.baseSalary),
                                if (summary.month.salaryReceived) AsserTheme.colors.surplus else MaterialTheme.colorScheme.primary
                            )
                            if (summary.incomeEntries.isEmpty()) {
                                Text(
                                    text = "لا توجد مبالغ دخل إضافية مسجلة لهذا الشهر.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AsserTheme.colors.subtleText
                                )
                            } else {
                                summary.incomeEntries.forEach { entry ->
                                    HorizontalDivider(color = AsserTheme.colors.cardBorder.copy(alpha = 0.45f))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = (if (entry.isReceived) AsserTheme.colors.surplus else AsserTheme.colors.gold).copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = entry.type,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (entry.isReceived) AsserTheme.colors.surplus else AsserTheme.colors.gold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = entry.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (entry.isReceived) {
                                                        val dt = entry.receivedDate?.let { " • نزل ${formatShortArabicDate(it)}" }.orEmpty()
                                                        "تم الاستلام$dt"
                                                    } else {
                                                        "متوقع / لم يُستلم"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (entry.isReceived) AsserTheme.colors.surplus else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = formatCurrency(entry.amount),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR_NUMS),
                                            fontWeight = FontWeight.Bold,
                                            color = if (entry.isReceived) AsserTheme.colors.surplus else AsserTheme.colors.gold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Filter chips
                item(key = "report_filter_chips") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val counts = mapOf(
                            ReportFilter.ALL to summary.totalItemsCount,
                            ReportFilter.PAID to summary.paidItemsCount,
                            ReportFilter.PARTIAL to summary.partialItemsCount,
                            ReportFilter.UNPAID to summary.unpaidItemsCount
                        )
                        ReportFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = {
                                    DiagnosticLogger.log(DiagnosticCategory.OPTION, "Report filter -> ${filter.name}")
                                    selectedFilter = filter
                                },
                                label = { Text("${filter.labelAr} (${counts[filter] ?: 0})") }
                            )
                        }
                    }
                }

                if (filteredCategories.isEmpty()) {
                    item(key = "report_empty_filter") {
                        Text(
                            text = "لا توجد بنود مطابقة لهذا الفلتر.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AsserTheme.colors.subtleText,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                } else {
                    items(
                        items = filteredCategories,
                        key = { "rep_cat_${it.category.id}" }
                    ) { cw ->
                        val catColor = parseHexColor(cw.category.colorHex)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, catColor.copy(alpha = 0.35f))
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(catColor)
                                        )
                                        Text(
                                            text = cw.category.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "مدفوع ${formatCurrency(cw.paidAmount)} / ${formatCurrency(cw.totalAmount)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                cw.items.forEachIndexed { idx, item ->
                                    if (idx > 0) {
                                        HorizontalDivider(color = AsserTheme.colors.cardBorder.copy(alpha = 0.35f))
                                    }
                                    val status = item.paymentStatus()
                                    val statusColor = when (status) {
                                        PaymentStatus.PAID -> AsserTheme.colors.surplus
                                        PaymentStatus.PARTIAL -> AsserTheme.colors.gold
                                        PaymentStatus.UNPAID -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    val statusIcon = when (status) {
                                        PaymentStatus.PAID -> Icons.Outlined.CheckCircle
                                        PaymentStatus.PARTIAL -> Icons.Outlined.HourglassBottom
                                        PaymentStatus.UNPAID -> Icons.Outlined.RadioButtonUnchecked
                                    }

                                    Surface(
                                        onClick = { onEditItemPayment(item) },
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = statusIcon,
                                                contentDescription = status.labelAr,
                                                tint = statusColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val subBase = when (status) {
                                                    PaymentStatus.PAID -> {
                                                        val pd = item.paidDate?.let { " (${formatShortArabicDate(it)})" }.orEmpty()
                                                        "تم الدفع بالكامل$pd"
                                                    }
                                                    PaymentStatus.PARTIAL -> "مدفوع ${formatCurrency(item.effectivePaidAmount())} • متبقي ${formatCurrency(item.remainingAmount())}"
                                                    PaymentStatus.UNPAID -> "غير مدفوع • متبقي ${formatCurrency(item.amount)}"
                                                }
                                                val recPart = item.recurrence().shortBadgeAr
                                                val duePart = item.dueDate?.let { " • استحقاق: ${formatShortArabicDate(it)}" }.orEmpty()
                                                Text(
                                                    text = "$subBase • $recPart$duePart",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                                    color = statusColor
                                                )
                                            }
                                            Text(
                                                text = formatCurrency(item.amount),
                                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "report_footer_space") {
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }
    }

    previewBitmap?.let { bmp ->
        ReportCropDialog(
            reportBitmap = bmp,
            yearMonth = summary.month.yearMonth ?: "2026-12",
            reportTitle = summary.month.title,
            onDismiss = {
                val old = previewBitmap
                previewBitmap = null
                if (old != null && !old.isRecycled) old.recycle()
            },
            onFeedback = { msg -> notice = msg }
        )
    }
}

@Composable
private fun ReportKpiTile(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = AsserTheme.colors.inputBackground
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ReportSimpleRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR_NUMS),
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}

private fun buildShareableReportText(
    summary: BudgetSummary,
    filteredCategories: List<CategoryWithItems>,
    filterLabel: String
): String {
    val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
    val sb = StringBuilder()
    sb.appendLine("التقرير النهائي لميزانية AsserWallet")
    sb.appendLine("الدورة: ${summary.month.title} (${summary.month.yearMonth})")
    sb.appendLine("الحالة: ${if (summary.month.isClosed) "مقفل" else "مفتوح"} | الفلتر: $filterLabel")
    sb.appendLine("التاريخ: $dateStr")
    sb.appendLine("--------------------------")
    val salaryStatus = if (summary.month.salaryReceived) {
        val dt = summary.month.salaryReceivedDate?.let { " - نزل ${formatShortArabicDate(it)}" }.orEmpty()
        "تم الاستلام$dt"
    } else {
        "لم ينزل بعد"
    }
    sb.appendLine("الراتب الأساسي: ${formatCurrency(summary.baseSalary)} [$salaryStatus]")
    summary.incomeEntries.forEach { entry ->
        val eStatus = if (entry.isReceived) {
            val dt = entry.receivedDate?.let { " - نزل ${formatShortArabicDate(it)}" }.orEmpty()
            "تم الاستلام$dt"
        } else {
            "متوقع"
        }
        sb.appendLine("+ ${entry.name} (${entry.type}): ${formatCurrency(entry.amount)} [$eStatus]")
    }
    sb.appendLine("إجمالي الدخل المتوقع: ${formatCurrency(summary.totalIncome)}")
    sb.appendLine("المحصل فعلياً: ${formatCurrency(summary.totalReceivedIncome)}")
    sb.appendLine("إجمالي الالتزامات: ${formatCurrency(summary.totalCommitments)}")
    sb.appendLine("تم دفعه فعلياً: ${formatCurrency(summary.totalPaid)} (${(summary.paidProgressFraction * 100).toInt()}%)")
    sb.appendLine("المتبقي للسداد: ${formatCurrency(summary.totalRemaining)}")
    val statusLabel = if (summary.isDeficit) "العجز المتوقع" else "الفائض المتوقع"
    sb.appendLine("$statusLabel: ${formatCurrency(summary.surplusOrDeficit, showPositiveSign = true)} (${formatPercent(summary.ratioPercent)})")
    sb.appendLine("المتبقي حالياً بعد المدفوع: ${formatCurrency(summary.cashOnHandAfterPaid, showPositiveSign = true)}")
    sb.appendLine("--------------------------")
    if (filteredCategories.isEmpty()) {
        sb.appendLine("لا توجد بنود مطابقة للفلتر ($filterLabel).")
    } else {
        filteredCategories.forEach { cw ->
            sb.appendLine("• ${cw.category.name} (${formatCurrency(cw.paidAmount)} / ${formatCurrency(cw.totalAmount)})")
            cw.items.forEach { item ->
                val badge = when (item.paymentStatus()) {
                    PaymentStatus.PAID -> {
                        val pd = item.paidDate?.let { " ${formatShortArabicDate(it)}" }.orEmpty()
                        "✔️ مدفوع$pd"
                    }
                    PaymentStatus.PARTIAL -> "جزئي (مدفوع ${formatCurrency(item.effectivePaidAmount())} • متبقي ${formatCurrency(item.remainingAmount())})"
                    PaymentStatus.UNPAID -> "غير مدفوع"
                }
                val recStr = item.recurrence().shortBadgeAr
                val dueStr = item.dueDate?.let { " | استحقاق: ${formatFullArabicDate(it)}" }.orEmpty()
                sb.appendLine("  - ${item.name}: ${formatCurrency(item.amount)} [$badge • $recStr]$dueStr")
            }
        }
    }
    return sb.toString()
}
