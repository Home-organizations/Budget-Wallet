package com.example.ui.dashboard

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-screen interactive crop preview dialog for the generated long report image.
 * Supports smooth draggable Top, Bottom, Left, and Right handles before sharing/saving.
 */
@Composable
fun ReportCropDialog(
    reportBitmap: Bitmap,
    yearMonth: String,
    reportTitle: String,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var leftFrac by remember(reportBitmap) { mutableFloatStateOf(0f) }
    var topFrac by remember(reportBitmap) { mutableFloatStateOf(0f) }
    var rightFrac by remember(reportBitmap) { mutableFloatStateOf(1f) }
    var bottomFrac by remember(reportBitmap) { mutableFloatStateOf(1f) }
    var isBusy by remember { mutableStateOf(false) }

    val imageBitmap = remember(reportBitmap) { reportBitmap.asImageBitmap() }
    val minCropSpan = 0.08f

    val croppedW = ((rightFrac - leftFrac) * reportBitmap.width).roundToInt().coerceAtLeast(1)
    val croppedH = ((bottomFrac - topFrac) * reportBitmap.height).roundToInt().coerceAtLeast(1)

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0A1419)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF102028))
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (!isBusy) onDismiss() }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "إغلاق",
                                tint = Color.White
                            )
                        }
                        Column {
                            Text(
                                text = "قص قبل المشاركة",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$croppedW × $croppedH px • اسحب المقابض لتحديد الجزء المطلوب",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFB3C7C0)
                            )
                        }
                    }

                    TextButton(
                        onClick = {
                            leftFrac = 0f
                            topFrac = 0f
                            rightFrac = 1f
                            bottomFrac = 1f
                            DiagnosticLogger.log(DiagnosticCategory.REPORT, "Crop reset to full report")
                        },
                        enabled = !isBusy,
                        modifier = Modifier.testTag("crop_select_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CropFree,
                            contentDescription = null,
                            tint = Color(0xFF4ADEA7),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("تحديد الكل", color = Color(0xFF4ADEA7))
                    }
                }

                // Crop Stage
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val containerW = with(density) { maxWidth.toPx() }
                    val containerH = with(density) { maxHeight.toPx() }
                    val bmpAspect = reportBitmap.width.toFloat() / reportBitmap.height.toFloat().coerceAtLeast(1f)
                    val fitScale = min(containerW / reportBitmap.width, containerH / reportBitmap.height)
                    val displayW = (reportBitmap.width * fitScale).coerceAtLeast(1f)
                    val displayH = (reportBitmap.height * fitScale).coerceAtLeast(1f)
                    val displayWDp = with(density) { displayW.toDp() }
                    val displayHDp = with(density) { displayH.toDp() }

                    Box(
                        modifier = Modifier
                            .width(displayWDp)
                            .height(displayHDp)
                    ) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "معاينة التقرير الطويل",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Dimmed mask outside crop rect + crisp bright border
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val l = leftFrac * size.width
                            val t = topFrac * size.height
                            val r = rightFrac * size.width
                            val b = bottomFrac * size.height
                            val dim = Color.Black.copy(alpha = 0.56f)

                            // Top dim
                            drawRect(dim, Offset.Zero, Size(size.width, t))
                            // Bottom dim
                            drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
                            // Left dim
                            drawRect(dim, Offset(0f, t), Size(l, b - t))
                            // Right dim
                            drawRect(dim, Offset(r, t), Size(size.width - r, b - t))

                            // Crop frame border
                            drawRect(
                                color = Color(0xFF4ADEA7),
                                topLeft = Offset(l, t),
                                size = Size(r - l, b - t),
                                style = Stroke(width = 3f)
                            )
                        }

                        val handleThicknessPx = with(density) { 44.dp.toPx() }
                        val handleBarW = 56.dp
                        val handleBarH = 6.dp
                        val centerX = ((leftFrac + rightFrac) / 2f) * displayW
                        val centerY = ((topFrac + bottomFrac) / 2f) * displayH

                        // TOP draggable handle
                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = (centerX - handleThicknessPx).roundToInt(),
                                        y = (topFrac * displayH - handleThicknessPx / 2f).roundToInt()
                                    )
                                }
                                .size(width = 88.dp, height = 44.dp)
                                .pointerInput(displayH) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        topFrac = (topFrac + dragAmount.y / displayH)
                                            .coerceIn(0f, bottomFrac - minCropSpan)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = handleBarW, height = handleBarH)
                                    .background(Color(0xFF4ADEA7), RoundedCornerShape(99.dp))
                            )
                        }

                        // BOTTOM draggable handle
                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = (centerX - handleThicknessPx).roundToInt(),
                                        y = (bottomFrac * displayH - handleThicknessPx / 2f).roundToInt()
                                    )
                                }
                                .size(width = 88.dp, height = 44.dp)
                                .pointerInput(displayH) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        bottomFrac = (bottomFrac + dragAmount.y / displayH)
                                            .coerceIn(topFrac + minCropSpan, 1f)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = handleBarW, height = handleBarH)
                                    .background(Color(0xFF4ADEA7), RoundedCornerShape(99.dp))
                            )
                        }

                        // LEFT draggable handle
                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = (leftFrac * displayW - handleThicknessPx / 2f).roundToInt(),
                                        y = (centerY - handleThicknessPx).roundToInt()
                                    )
                                }
                                .size(width = 44.dp, height = 88.dp)
                                .pointerInput(displayW) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        leftFrac = (leftFrac + dragAmount.x / displayW)
                                            .coerceIn(0f, rightFrac - minCropSpan)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = handleBarH, height = handleBarW)
                                    .background(Color(0xFF4ADEA7), RoundedCornerShape(99.dp))
                            )
                        }

                        // RIGHT draggable handle
                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = (rightFrac * displayW - handleThicknessPx / 2f).roundToInt(),
                                        y = (centerY - handleThicknessPx).roundToInt()
                                    )
                                }
                                .size(width = 44.dp, height = 88.dp)
                                .pointerInput(displayW) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        rightFrac = (rightFrac + dragAmount.x / displayW)
                                            .coerceIn(leftFrac + minCropSpan, 1f)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = handleBarH, height = handleBarW)
                                    .background(Color(0xFF4ADEA7), RoundedCornerShape(99.dp))
                            )
                        }
                    }

                    if (isBusy) {
                        CircularProgressIndicator(color = Color(0xFF4ADEA7))
                    }
                }

                // Bottom Action Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF102028))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isBusy) return@OutlinedButton
                            isBusy = true
                            scope.launch {
                                val cropped = ReportImageRenderer.cropBitmap(
                                    reportBitmap, leftFrac, topFrac, rightFrac, bottomFrac
                                )
                                val res = ReportImageRenderer.saveReportToGallery(context, cropped, yearMonth)
                                if (cropped !== reportBitmap) cropped.recycle()
                                isBusy = false
                                res.onSuccess { path ->
                                    DiagnosticLogger.log(DiagnosticCategory.REPORT, "Saved report to gallery: $path (${croppedW}x${croppedH})")
                                    onFeedback("تم حفظ الصورة في المعرض ($path)")
                                }.onFailure { err ->
                                    DiagnosticLogger.log(DiagnosticCategory.ERROR, "[REPORT] Gallery save failed: ${err.javaClass.simpleName}: ${err.message}")
                                    onFeedback("فشل حفظ الصورة: ${err.localizedMessage ?: "خطأ"}")
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_report_gallery_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SaveAlt,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("حفظ في المعرض", color = Color.White, maxLines = 1)
                    }

                    Button(
                        onClick = {
                            if (isBusy) return@Button
                            isBusy = true
                            scope.launch {
                                val cropped = ReportImageRenderer.cropBitmap(
                                    reportBitmap, leftFrac, topFrac, rightFrac, bottomFrac
                                )
                                val res = ReportImageRenderer.saveAndShareReportPng(
                                    context = context,
                                    bitmap = cropped,
                                    yearMonth = yearMonth,
                                    title = reportTitle
                                )
                                if (cropped !== reportBitmap) cropped.recycle()
                                isBusy = false
                                res.onSuccess {
                                    DiagnosticLogger.log(DiagnosticCategory.REPORT, "Shared cropped report PNG (${croppedW}x${croppedH})")
                                }.onFailure { err ->
                                    DiagnosticLogger.log(DiagnosticCategory.ERROR, "[REPORT] Share PNG failed: ${err.javaClass.simpleName}: ${err.message}")
                                    onFeedback("فشل مشاركة الصورة: ${err.localizedMessage ?: "خطأ"}")
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_cropped_report_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مشاركة الصورة", maxLines = 1)
                    }
                }
            }
        }
    }
}
