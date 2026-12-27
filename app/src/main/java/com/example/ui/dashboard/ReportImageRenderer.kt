package com.example.ui.dashboard

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.example.data.local.AvatarStorage
import com.example.data.local.BudgetSummary
import com.example.data.local.CategoryWithItems
import com.example.data.local.PaymentStatus
import com.example.data.local.effectivePaidAmount
import com.example.data.local.paymentStatus
import com.example.data.local.dueDate
import com.example.data.local.isClosed
import com.example.data.local.paidDate
import com.example.data.local.receivedDate
import com.example.data.local.recurrence
import com.example.data.local.remainingAmount
import com.example.data.local.salaryReceived
import com.example.data.local.salaryReceivedDate
import com.example.util.formatCurrency
import com.example.util.formatFullArabicDate
import com.example.util.formatPercent
import com.example.util.formatShortArabicDate
import com.example.util.isOverdueDate
import com.example.util.parseHexColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Renders the complete monthly budget report onto a crisp 1080px-wide Bitmap
 * using Android Canvas + RTL Arabic StaticLayout (never clipped by scroll viewports).
 */
object ReportImageRenderer {
    private const val REPORT_WIDTH = 1080
    private const val OUTER_PAD = 36f
    private const val CARD_PAD = 28f
    private const val CARD_GAP = 22f
    private const val MAX_BITMAP_HEIGHT = 14_000
    private const val SHARED_REPORTS_DIR = "shared_reports"

    // Material3 Light palette matching AsserWallet card styling
    private val COLOR_BG = Color.parseColor("#F4F7F6")
    private val COLOR_CARD = Color.WHITE
    private val COLOR_BORDER = Color.parseColor("#D9E3DF")
    private val COLOR_PRIMARY = Color.parseColor("#0B7A58")
    private val COLOR_PRIMARY_SOFT = Color.parseColor("#E3F4EE")
    private val COLOR_SURPLUS = Color.parseColor("#0F8B62")
    private val COLOR_DEFICIT = Color.parseColor("#C93B3B")
    private val COLOR_DEFICIT_SOFT = Color.parseColor("#FCEBEB")
    private val COLOR_GOLD = Color.parseColor("#B88416")
    private val COLOR_GOLD_SOFT = Color.parseColor("#FBF3DF")
    private val COLOR_TEXT_MAIN = Color.parseColor("#13242B")
    private val COLOR_TEXT_MUTED = Color.parseColor("#546B73")
    private val COLOR_DIVIDER = Color.parseColor("#E6ECEA")
    private val COLOR_TRACK = Color.parseColor("#E1EBE7")

    suspend fun renderFullReportBitmap(
        summary: BudgetSummary,
        filteredCategories: List<CategoryWithItems>,
        filterLabel: String,
        userAvatarPath: String? = null
    ): Bitmap = withContext(Dispatchers.Default) {
        val avatarBitmap = AvatarStorage.loadAvatarBitmap(userAvatarPath)
        try {
            val contentWidth = (REPORT_WIDTH - OUTER_PAD * 2f).roundToInt()
            val innerWidth = (contentWidth - CARD_PAD * 2f).roundToInt()

            val titlePaint = textPaint(38f, COLOR_TEXT_MAIN, bold = true)
            val subtitlePaint = textPaint(24f, COLOR_TEXT_MUTED, bold = false)
            val sectionPaint = textPaint(27f, COLOR_TEXT_MAIN, bold = true)
            val bodyPaint = textPaint(23f, COLOR_TEXT_MAIN, bold = false)
            val bodyBoldPaint = textPaint(23f, COLOR_TEXT_MAIN, bold = true)
            val labelPaint = textPaint(20f, COLOR_TEXT_MUTED, bold = false)
            val valueLargePaint = textPaint(27f, COLOR_PRIMARY, bold = true)
            val badgePaint = textPaint(19f, COLOR_PRIMARY, bold = true)
            val footerPaint = textPaint(20f, COLOR_TEXT_MUTED, bold = false)

            val dateGenerated = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            val monthState = if (summary.month.isClosed) "مقفل 🔒" else "مفتوح"

            // Dry-run measurement pass so we allocate exact height with zero clipping
            val measuredHeight = drawContent(
                canvas = null,
                summary = summary,
                filteredCategories = filteredCategories,
                filterLabel = filterLabel,
                dateGenerated = dateGenerated,
                monthState = monthState,
                avatarBitmap = avatarBitmap,
                contentWidth = contentWidth,
                innerWidth = innerWidth,
                titlePaint = titlePaint,
                subtitlePaint = subtitlePaint,
                sectionPaint = sectionPaint,
                bodyPaint = bodyPaint,
                bodyBoldPaint = bodyBoldPaint,
                labelPaint = labelPaint,
                valueLargePaint = valueLargePaint,
                badgePaint = badgePaint,
                footerPaint = footerPaint
            )

            val safeRawHeight = max(measuredHeight, 400)
            val scale = if (safeRawHeight > MAX_BITMAP_HEIGHT) {
                MAX_BITMAP_HEIGHT.toFloat() / safeRawHeight.toFloat()
            } else {
                1f
            }
            val finalWidth = (REPORT_WIDTH * scale).roundToInt().coerceAtLeast(360)
            val finalHeight = ceil(safeRawHeight * scale).toInt().coerceIn(400, MAX_BITMAP_HEIGHT)

            val bitmap = Bitmap.createBitmap(finalWidth, finalHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(COLOR_BG)
            if (scale != 1f) {
                canvas.scale(scale, scale)
            }

            drawContent(
                canvas = canvas,
                summary = summary,
                filteredCategories = filteredCategories,
                filterLabel = filterLabel,
                dateGenerated = dateGenerated,
                monthState = monthState,
                avatarBitmap = avatarBitmap,
                contentWidth = contentWidth,
                innerWidth = innerWidth,
                titlePaint = titlePaint,
                subtitlePaint = subtitlePaint,
                sectionPaint = sectionPaint,
                bodyPaint = bodyPaint,
                bodyBoldPaint = bodyBoldPaint,
                labelPaint = labelPaint,
                valueLargePaint = valueLargePaint,
                badgePaint = badgePaint,
                footerPaint = footerPaint
            )

            bitmap
        } finally {
            if (avatarBitmap != null && !avatarBitmap.isRecycled) {
                avatarBitmap.recycle()
            }
        }
    }

    private fun drawContent(
        canvas: Canvas?,
        summary: BudgetSummary,
        filteredCategories: List<CategoryWithItems>,
        filterLabel: String,
        dateGenerated: String,
        monthState: String,
        avatarBitmap: Bitmap?,
        contentWidth: Int,
        innerWidth: Int,
        titlePaint: TextPaint,
        subtitlePaint: TextPaint,
        sectionPaint: TextPaint,
        bodyPaint: TextPaint,
        bodyBoldPaint: TextPaint,
        labelPaint: TextPaint,
        valueLargePaint: TextPaint,
        badgePaint: TextPaint,
        footerPaint: TextPaint
    ): Int {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = COLOR_BORDER
        }

        var y = OUTER_PAD
        val left = OUTER_PAD
        val right = OUTER_PAD + contentWidth

        // --- 1. Header Card ---
        val avatarSize = 84f
        val headerTextWidth = if (avatarBitmap != null) (innerWidth - avatarSize - 20f).roundToInt() else innerWidth
        val headerTitle = makeRtlLayout("التقرير النهائي للميزانية • AsserWallet", titlePaint, headerTextWidth)
        val headerSub = makeRtlLayout(
            "الشهر: ${summary.month.title} (${summary.month.yearMonth})  •  الحالة: $monthState\nالفلتر: $filterLabel  •  التاريخ: $dateGenerated",
            subtitlePaint,
            headerTextWidth
        )
        val headerTextBlockH = headerTitle.height + 10f + headerSub.height
        val headerCardH = CARD_PAD + max(headerTextBlockH, if (avatarBitmap != null) avatarSize else 0f) + CARD_PAD
        if (canvas != null) {
            drawRoundedCard(canvas, RectF(left, y, right, y + headerCardH), 26f, COLOR_PRIMARY_SOFT, COLOR_PRIMARY, fillPaint, strokePaint, strokeWidth = 2.5f)
            if (avatarBitmap != null) {
                val cx = right - CARD_PAD - avatarSize / 2f
                val cyAvatar = y + headerCardH / 2f
                drawCircularBitmap(canvas, avatarBitmap, cx, cyAvatar, avatarSize / 2f, COLOR_PRIMARY)
            }
            val textLeft = left + CARD_PAD
            val textTop = y + (headerCardH - headerTextBlockH) / 2f
            drawLayout(canvas, headerTitle, textLeft, textTop)
            drawLayout(canvas, headerSub, textLeft, textTop + headerTitle.height + 10f)
        }
        y += headerCardH + CARD_GAP

        // --- 2. Progress Bar + 6 KPI Tiles Card ---
        val pctPaid = (summary.paidProgressFraction * 100f).roundToInt()
        val kpiHeaderLayout = makeRtlLayout(
            "نسبة سداد الالتزامات: $pctPaid%  (${summary.paidItemsCount}/${summary.totalItemsCount} مدفوع)",
            sectionPaint,
            innerWidth
        )
        val kpiTileGap = 14f
        val kpiTileW = (innerWidth - kpiTileGap) / 2f
        val kpiTileH = 92f
        val kpiCardH = CARD_PAD + kpiHeaderLayout.height + 16f + 16f + 22f + (kpiTileH * 3f) + (kpiTileGap * 2f) + CARD_PAD
        if (canvas != null) {
            drawRoundedCard(canvas, RectF(left, y, right, y + kpiCardH), 26f, COLOR_CARD, COLOR_BORDER, fillPaint, strokePaint)
            var cy = y + CARD_PAD
            drawLayout(canvas, kpiHeaderLayout, left + CARD_PAD, cy)
            cy += kpiHeaderLayout.height + 16f

            // Progress bar
            val trackRect = RectF(left + CARD_PAD, cy, right - CARD_PAD, cy + 16f)
            fillPaint.color = COLOR_TRACK
            canvas.drawRoundRect(trackRect, 99f, 99f, fillPaint)
            val frac = summary.paidProgressFraction.coerceIn(0f, 1f)
            if (frac > 0f) {
                val progW = trackRect.width() * frac
                val progRect = RectF(trackRect.right - progW, trackRect.top, trackRect.right, trackRect.bottom)
                fillPaint.color = COLOR_SURPLUS
                canvas.drawRoundRect(progRect, 99f, 99f, fillPaint)
            }
            cy += 16f + 22f

            val surplusColor = if (summary.isDeficit) COLOR_DEFICIT else COLOR_SURPLUS
            val tiles = listOf(
                Triple("إجمالي الدخل المتوقع", formatCurrency(summary.totalIncome), COLOR_PRIMARY),
                Triple("المحصل فعلياً", formatCurrency(summary.totalReceivedIncome), COLOR_SURPLUS),
                Triple("إجمالي الالتزامات", formatCurrency(summary.totalCommitments), COLOR_TEXT_MAIN),
                Triple("تم دفعه فعلياً", formatCurrency(summary.totalPaid), COLOR_SURPLUS),
                Triple("المتبقي للسداد", formatCurrency(summary.totalRemaining), COLOR_GOLD),
                Triple(
                    if (summary.isDeficit) "العجز المتوقع (${formatPercent(summary.ratioPercent)})" else "الفائض المتوقع (${formatPercent(summary.ratioPercent)})",
                    formatCurrency(summary.surplusOrDeficit, showPositiveSign = true),
                    surplusColor
                )
            )
            for (row in 0..2) {
                val rightTile = tiles[row * 2]
                val leftTile = tiles[row * 2 + 1]
                val ry = cy + row * (kpiTileH + kpiTileGap)
                drawKpiTile(canvas, RectF(right - CARD_PAD - kpiTileW, ry, right - CARD_PAD, ry + kpiTileH), rightTile.first, rightTile.second, rightTile.third, labelPaint, valueLargePaint, fillPaint)
                drawKpiTile(canvas, RectF(left + CARD_PAD, ry, left + CARD_PAD + kpiTileW, ry + kpiTileH), leftTile.first, leftTile.second, leftTile.third, labelPaint, valueLargePaint, fillPaint)
            }
        }
        y += kpiCardH + CARD_GAP

        // --- 3. Income Sources Card ---
        val incTitle = makeRtlLayout("مصادر الدخل وحالة الاستلام", sectionPaint, innerWidth)
        val salaryStatusText = if (summary.month.salaryReceived) {
            val dt = summary.month.salaryReceivedDate?.let { " • نزل ${formatShortArabicDate(it)}" }.orEmpty()
            "تم الاستلام$dt"
        } else {
            "لم ينزل بعد"
        }
        val salaryRowH = 62f
        val entryRowH = 64f
        val incomeBodyH = salaryRowH + if (summary.incomeEntries.isEmpty()) 44f else summary.incomeEntries.size * entryRowH
        val incomeCardH = CARD_PAD + incTitle.height + 16f + incomeBodyH + CARD_PAD
        if (canvas != null) {
            drawRoundedCard(canvas, RectF(left, y, right, y + incomeCardH), 26f, COLOR_CARD, COLOR_BORDER, fillPaint, strokePaint)
            var cy = y + CARD_PAD
            drawLayout(canvas, incTitle, left + CARD_PAD, cy)
            cy += incTitle.height + 16f

            drawIncomeLine(
                canvas = canvas,
                left = left + CARD_PAD,
                right = right - CARD_PAD,
                top = cy,
                title = "الراتب الشهري الأساسي",
                subtitle = salaryStatusText,
                amount = formatCurrency(summary.baseSalary),
                received = summary.month.salaryReceived,
                bodyBoldPaint = bodyBoldPaint,
                labelPaint = labelPaint,
                valueColor = if (summary.month.salaryReceived) COLOR_SURPLUS else COLOR_PRIMARY
            )
            cy += salaryRowH

            if (summary.incomeEntries.isEmpty()) {
                val emptyInc = makeRtlLayout("لا توجد حوافز أو مصادر دخل إضافية مسجلة لهذا الشهر.", subtitlePaint, innerWidth)
                drawLayout(canvas, emptyInc, left + CARD_PAD, cy + 8f)
            } else {
                summary.incomeEntries.forEach { entry ->
                    fillPaint.color = COLOR_DIVIDER
                    canvas.drawRect(left + CARD_PAD, cy, right - CARD_PAD, cy + 1.5f, fillPaint)
                    val status = if (entry.isReceived) {
                        val dt = entry.receivedDate?.let { " • نزل ${formatShortArabicDate(it)}" }.orEmpty()
                        "${entry.type} • تم الاستلام$dt"
                    } else {
                        "${entry.type} • متوقع"
                    }
                    drawIncomeLine(
                        canvas = canvas,
                        left = left + CARD_PAD,
                        right = right - CARD_PAD,
                        top = cy + 6f,
                        title = entry.name,
                        subtitle = status,
                        amount = formatCurrency(entry.amount),
                        received = entry.isReceived,
                        bodyBoldPaint = bodyBoldPaint,
                        labelPaint = labelPaint,
                        valueColor = if (entry.isReceived) COLOR_SURPLUS else COLOR_GOLD
                    )
                    cy += entryRowH
                }
            }
        }
        y += incomeCardH + CARD_GAP

        // --- 4. Filtered Expense Categories & Items ---
        if (filteredCategories.isEmpty()) {
            val emptyCat = makeRtlLayout("لا توجد بنود مصروفات مطابقة للفلتر الحالي ($filterLabel).", subtitlePaint, innerWidth)
            val emptyH = CARD_PAD + emptyCat.height + CARD_PAD
            if (canvas != null) {
                drawRoundedCard(canvas, RectF(left, y, right, y + emptyH), 24f, COLOR_CARD, COLOR_BORDER, fillPaint, strokePaint)
                drawLayout(canvas, emptyCat, left + CARD_PAD, y + CARD_PAD)
            }
            y += emptyH + CARD_GAP
        } else {
            filteredCategories.forEach { cw ->
                val catTitle = makeRtlLayout(
                    "${cw.category.name}  (${formatCurrency(cw.paidAmount)} / ${formatCurrency(cw.totalAmount)})",
                    sectionPaint,
                    innerWidth - 28
                )
                val itemHeights = cw.items.map { item ->
                    val nameLayout = makeRtlLayout(item.name, bodyBoldPaint, (innerWidth * 0.66f).roundToInt())
                    val sub = buildItemMetaText(item)
                    val subLayout = makeRtlLayout(sub, labelPaint, (innerWidth * 0.66f).roundToInt())
                    max(64f, nameLayout.height + subLayout.height + 24f)
                }
                val catCardH = CARD_PAD + catTitle.height + 16f + itemHeights.sum() + CARD_PAD
                val accent = parseHexColor(cw.category.colorHex).toArgb()

                if (canvas != null) {
                    drawRoundedCard(canvas, RectF(left, y, right, y + catCardH), 24f, COLOR_CARD, accent, fillPaint, strokePaint, strokeWidth = 2f)
                    var cy = y + CARD_PAD
                    // Category color dot on the right (RTL start)
                    fillPaint.color = accent
                    canvas.drawCircle(right - CARD_PAD - 8f, cy + catTitle.height / 2f, 9f, fillPaint)
                    drawLayout(canvas, catTitle, left + CARD_PAD, cy)
                    cy += catTitle.height + 14f

                    cw.items.forEachIndexed { idx, item ->
                        fillPaint.color = COLOR_DIVIDER
                        canvas.drawRect(left + CARD_PAD, cy, right - CARD_PAD, cy + 1.5f, fillPaint)

                        val rowH = itemHeights[idx]
                        val status = item.paymentStatus()
                        val statusColor = when (status) {
                            PaymentStatus.PAID -> COLOR_SURPLUS
                            PaymentStatus.PARTIAL -> COLOR_GOLD
                            PaymentStatus.UNPAID -> {
                                val due = item.dueDate
                                if (due != null && isOverdueDate(due)) COLOR_DEFICIT else COLOR_TEXT_MUTED
                            }
                        }
                        val nameW = (innerWidth * 0.66f).roundToInt()
                        val nameLayout = makeRtlLayout(item.name, bodyBoldPaint, nameW)
                        val metaLayout = makeRtlLayout(
                            buildItemMetaText(item),
                            TextPaint(labelPaint).apply { color = statusColor },
                            nameW
                        )

                        val nameX = right - CARD_PAD - nameW
                        drawLayout(canvas, nameLayout, nameX, cy + 10f)
                        drawLayout(canvas, metaLayout, nameX, cy + 12f + nameLayout.height)

                        val amountText = formatCurrency(item.amount)
                        val amtPaint = TextPaint(bodyBoldPaint).apply {
                            color = statusColor
                            textAlign = Paint.Align.LEFT
                        }
                        canvas.drawText(amountText, left + CARD_PAD, cy + rowH / 2f + 8f, amtPaint)

                        cy += rowH
                    }
                }
                y += catCardH + CARD_GAP
            }
        }

        // --- 5. Footer ---
        val footer = makeRtlLayout("تم التصدير من تطبيق AsserWallet • بيانات محلية آمنة", footerPaint, innerWidth)
        if (canvas != null) {
            drawLayout(canvas, footer, left + CARD_PAD, y + 6f)
        }
        y += footer.height + OUTER_PAD + 12f

        return ceil(y).toInt()
    }

    private fun buildItemMetaText(item: com.example.data.local.SubItemEntity): String {
        val status = item.paymentStatus()
        val statusPart = when (status) {
            PaymentStatus.PAID -> {
                val pd = item.paidDate?.let { " (${formatShortArabicDate(it)})" }.orEmpty()
                "✔️ تم الدفع بالكامل$pd"
            }
            PaymentStatus.PARTIAL -> "جزئي • مدفوع ${formatCurrency(item.effectivePaidAmount())} • متبقي ${formatCurrency(item.remainingAmount())}"
            PaymentStatus.UNPAID -> {
                val due = item.dueDate
                if (due != null && isOverdueDate(due)) "متأخر عن الاستحقاق" else "غير مدفوع"
            }
        }
        val duePart = item.dueDate?.let { " • استحقاق: ${formatFullArabicDate(it)}" }.orEmpty()
        val recPart = item.recurrence().shortBadgeAr
        return "$statusPart • $recPart$duePart"
    }

    private fun drawKpiTile(
        canvas: Canvas,
        rect: RectF,
        label: String,
        value: String,
        valueColor: Int,
        labelPaint: TextPaint,
        valuePaint: TextPaint,
        fillPaint: Paint
    ) {
        fillPaint.color = COLOR_BG
        canvas.drawRoundRect(rect, 16f, 16f, fillPaint)
        val w = (rect.width() - 24f).roundToInt().coerceAtLeast(60)
        val lLayout = makeRtlLayout(label, labelPaint, w)
        val vPaint = TextPaint(valuePaint).apply { color = valueColor }
        val vLayout = makeRtlLayout(value, vPaint, w)
        drawLayout(canvas, lLayout, rect.left + 12f, rect.top + 12f)
        drawLayout(canvas, vLayout, rect.left + 12f, rect.top + 16f + lLayout.height)
    }

    private fun drawIncomeLine(
        canvas: Canvas,
        left: Float,
        right: Float,
        top: Float,
        title: String,
        subtitle: String,
        amount: String,
        received: Boolean,
        bodyBoldPaint: TextPaint,
        labelPaint: TextPaint,
        valueColor: Int
    ) {
        val totalW = right - left
        val textW = (totalW * 0.68f).roundToInt()
        val titleLayout = makeRtlLayout(title, bodyBoldPaint, textW)
        val subPaint = TextPaint(labelPaint).apply {
            color = if (received) COLOR_SURPLUS else COLOR_TEXT_MUTED
        }
        val subLayout = makeRtlLayout(subtitle, subPaint, textW)
        drawLayout(canvas, titleLayout, right - textW, top + 2f)
        drawLayout(canvas, subLayout, right - textW, top + 4f + titleLayout.height)
        val amtPaint = TextPaint(bodyBoldPaint).apply {
            color = valueColor
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(amount, left, top + 34f, amtPaint)
    }

    private fun drawCircularBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        cx: Float,
        cy: Float,
        radius: Float,
        borderColor: Int
    ) {
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = max((radius * 2f) / bitmap.width.toFloat(), (radius * 2f) / bitmap.height.toFloat())
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(cx - (bitmap.width * scale) / 2f, cy - (bitmap.height * scale) / 2f)
        }
        shader.setLocalMatrix(matrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        canvas.drawCircle(cx, cy, radius, paint)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = borderColor
        }
        canvas.drawCircle(cx, cy, radius, borderPaint)
    }

    private fun drawRoundedCard(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        bgColor: Int,
        borderColor: Int,
        fillPaint: Paint,
        strokePaint: Paint,
        strokeWidth: Float = 1.6f
    ) {
        fillPaint.color = bgColor
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        strokePaint.color = borderColor
        strokePaint.strokeWidth = strokeWidth
        canvas.drawRoundRect(rect, radius, radius, strokePaint)
    }

    private fun textPaint(size: Float, color: Int, bold: Boolean): TextPaint {
        return TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun makeRtlLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
        val safeWidth = width.coerceAtLeast(10)
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, safeWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(2f, 1.05f)
            .setIncludePad(false)
            .build()
    }

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    fun cropBitmap(
        source: Bitmap,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): Bitmap {
        val l = (leftFrac.coerceIn(0f, 1f) * source.width).roundToInt()
        val t = (topFrac.coerceIn(0f, 1f) * source.height).roundToInt()
        val r = (rightFrac.coerceIn(0f, 1f) * source.width).roundToInt()
        val b = (bottomFrac.coerceIn(0f, 1f) * source.height).roundToInt()
        val safeW = (r - l).coerceAtLeast(1).coerceAtMost(source.width - l)
        val safeH = (b - t).coerceAtLeast(1).coerceAtMost(source.height - t)
        return Bitmap.createBitmap(source, l, t, safeW, safeH)
    }

    suspend fun saveAndShareReportPng(
        context: Context,
        bitmap: Bitmap,
        yearMonth: String,
        title: String
    ): Result<Unit> = runCatching {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, SHARED_REPORTS_DIR)
            if (!dir.exists()) dir.mkdirs()
            val safeYm = yearMonth.replace(Regex("[^0-9A-Za-z_-]"), "_")
            val target = File(dir, "asser_report_${safeYm}.png")
            FileOutputStream(target).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            target
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "تقرير ميزانية $title")
            clipData = ClipData.newUri(context.contentResolver, "AsserWallet Report", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, "مشاركة صورة التقرير")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    suspend fun saveReportToGallery(
        context: Context,
        bitmap: Bitmap,
        yearMonth: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeYm = yearMonth.replace(Regex("[^0-9A-Za-z_-]"), "_")
            val fileName = "AsserWallet_${safeYm}_${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AsserWallet")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("تعذر إنشاء ملف الصورة في المعرض")
            resolver.openOutputStream(uri)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    error("فشل حفظ بيانات الصورة")
                }
                out.flush()
            } ?: error("تعذر فتح مسار الحفظ")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            "Pictures/AsserWallet/$fileName"
        }
    }
}
