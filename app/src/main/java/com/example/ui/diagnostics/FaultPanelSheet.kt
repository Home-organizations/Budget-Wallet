package com.example.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.diagnostics.CrashRecord
import com.example.diagnostics.CrashReportManager
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.updater.AppUpdateManager
import com.example.updater.UpdateState
import kotlinx.coroutines.launch

/**
 * Unified "بجز ولوحة الأعطال والتحديث الداخلي" modal bottom sheet.
 * Accessible from the Dashboard top bar Bug button, AuthScreen, and Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FaultPanelSheet(
    onDismiss: () -> Unit,
    onFeedbackMessage: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val crashes by CrashReportManager.crashes.collectAsStateWithLifecycle()
    val diag by DiagnosticLogger.snapshot.collectAsStateWithLifecycle()
    val updateState by AppUpdateManager.state.collectAsStateWithLifecycle()
    val identity = remember(context) { CrashReportManager.getApkIdentityInfo(context) }

    var bugNote by remember { mutableStateOf("") }
    var expandedCrashId by remember { mutableStateOf<Long?>(null) }
    var localNotice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        DiagnosticLogger.refreshMemory()
        if (crashes.isNotEmpty() && expandedCrashId == null) {
            expandedCrashId = crashes.first().id
        }
    }

    fun notify(msg: String) {
        localNotice = msg
        onFeedbackMessage?.invoke(msg)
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
                .fillMaxHeight(0.88f)
        ) {
            // Sheet Header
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
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (crashes.isNotEmpty()) {
                            AsserTheme.colors.deficitBackground
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.BugReport,
                                contentDescription = null,
                                tint = if (crashes.isNotEmpty()) {
                                    AsserTheme.colors.deficit
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "لوحة الأعطال والبجز",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "v${identity.versionName} (Build ${identity.versionCode}) • ${crashes.size} أعطال محفوظة",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "إغلاق"
                    )
                }
            }

            localNotice?.let { notice ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // Pinned, always-visible primary action outside LazyColumn
            Button(
                onClick = {
                    val report = CrashReportManager.buildFullBugReportText(context, bugNote)
                    copyToClipboard(context, "AsserWallet Full Diagnostic Report", report)
                    notify("تم نسخ التقرير الكامل للحافظة بنجاح.")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(48.dp)
                    .testTag("pinned_copy_full_report_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "نسخ التقرير الكامل",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "نسخ التقرير الكامل",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }

            HorizontalDivider(color = AsserTheme.colors.cardBorder.copy(alpha = 0.6f))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. In-App Updater Card
                item(key = "fault_updater_card") {
                    InAppUpdaterCard(
                        updateState = updateState,
                        currentVersion = identity.versionName,
                        onCheck = { scope.launch { AppUpdateManager.checkForUpdates() } },
                        onInstall = { release ->
                            scope.launch { AppUpdateManager.downloadAndInstall(context, release) }
                        },
                        onRetryInstall = { release, file ->
                            AppUpdateManager.triggerInstall(context, release, file)
                        }
                    )
                }

                // 2. App Identity & Same-Signature Verification Card
                item(key = "fault_identity_card") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.VerifiedUser,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "هوية التطبيق والترويسة (للتحديث المباشر)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        copyToClipboard(
                                            context,
                                            "AsserWallet Header",
                                            "Package: ${identity.packageName}\nVersion: v${identity.versionName} (${identity.versionCode})\nSHA-1: ${identity.sha1Fingerprint}\nSHA-256: ${identity.sha256Fingerprint}"
                                        )
                                        notify("تم نسخ بصمة الترويسة والتوقيع.")
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("نسخ")
                                }
                            }

                            IdentityRow(label = "المعرّف (Package)", value = identity.packageName)
                            IdentityRow(
                                label = "الإصدار الحالي",
                                value = "v${identity.versionName} (Build ${identity.versionCode})"
                            )
                            IdentityRow(
                                label = "وضع التشغيل",
                                value = "محلي مستقل (Room + Gemini REST مباشر)"
                            )
                            IdentityRow(label = "SHA-1 التوقيع", value = identity.sha1Fingerprint)
                            IdentityRow(label = "SHA-256 التوقيع", value = identity.sha256Fingerprint)
                        }
                    }
                }

                // 3. Bug Report Note & Copy/Share Actions
                item(key = "fault_report_actions") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "إرسال / نسخ تقرير بجز",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedTextField(
                                value = bugNote,
                                onValueChange = { bugNote = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bug_note_input"),
                                placeholder = { Text("اكتب وصفاً سريعاً للعطل أو المشكلة (اختياري)...") },
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val report = CrashReportManager.buildFullBugReportText(context, bugNote)
                                        copyToClipboard(context, "AsserWallet Bug Report", report)
                                        notify("تم نسخ التقرير الكامل للحافظة.")
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("copy_bug_report_button"),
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
                                        val report = CrashReportManager.buildFullBugReportText(context, bugNote)
                                        shareReport(context, report)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("share_bug_report_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("مشاركة")
                                }
                            }
                        }
                    }
                }

                // 4. Saved Crash Logs Section Header
                item(key = "crashes_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "سجل الأعطال السابقة (${crashes.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (crashes.isNotEmpty()) AsserTheme.colors.deficit else MaterialTheme.colorScheme.onBackground
                        )
                        if (crashes.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    CrashReportManager.clearAll(context)
                                    notify("تم مسح سجل الأعطال المحفوظ.")
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("مسح الأعطال")
                            }
                        }
                    }
                }

                if (crashes.isEmpty()) {
                    item(key = "no_crashes") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = AsserTheme.colors.surplusBackground,
                            border = BorderStroke(1.dp, AsserTheme.colors.surplus.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = AsserTheme.colors.surplus
                                )
                                Text(
                                    text = "لا توجد أعطال مسجلة. التطبيق يعمل باستقرار.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AsserTheme.colors.surplus
                                )
                            }
                        }
                    }
                } else {
                    items(items = crashes, key = { "crash_${it.id}" }) { record ->
                        CrashRecordCard(
                            record = record,
                            expanded = expandedCrashId == record.id,
                            onToggle = {
                                expandedCrashId = if (expandedCrashId == record.id) null else record.id
                            },
                            onCopy = {
                                val text = "${record.formattedTime()} | v${record.appVersion} (${record.versionCode})\n${record.exceptionType}: ${record.message}\n\n${record.stackTrace}"
                                copyToClipboard(context, "Crash Stack Trace", text)
                                notify("تم نسخ تفاصيل العطل.")
                            }
                        )
                    }
                }

                // 5. Live Diagnostic Breadcrumbs
                item(key = "live_diag_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "السجل المباشر (${diag.recentEntries.size}/250)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = { DiagnosticLogger.clear() }) {
                            Text("مسح")
                        }
                    }
                }

                item(key = "live_diag_stats") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MiniMetric("النقرات", "${diag.totalClicks}", Modifier.weight(1f))
                            MiniMetric("DB", "${diag.totalDbOps} (${diag.avgDbLatencyMs}ms)", Modifier.weight(1f))
                            MiniMetric("AI", "${diag.totalAiCalls} (${diag.lastAiLatencyMs?.let { "${it}ms" } ?: "—"})", Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MiniMetric("الذاكرة", "${diag.usedHeapMb}/${diag.maxHeapMb}MB", Modifier.weight(1f))
                            MiniMetric("إطارات بطيئة", "${diag.jankFrameCount}", Modifier.weight(1f))
                        }
                    }
                }

                itemsIndexed(
                    items = diag.recentEntries.take(60),
                    key = { index, log -> "diag_${index}_${log.timestampMs}_${log.id}" }
                ) { _, entry ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = if (entry.category == DiagnosticCategory.ERROR) {
                            AsserTheme.colors.deficitBackground
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(0.5.dp, AsserTheme.colors.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = entry.formattedTime(),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                                color = AsserTheme.colors.subtleText
                            )
                            Text(
                                text = entry.category.labelAr,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (entry.category == DiagnosticCategory.ERROR) {
                                    AsserTheme.colors.deficit
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item(key = "fault_sheet_footer_space") {
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
fun InAppUpdaterCard(
    updateState: UpdateState,
    currentVersion: String,
    onCheck: () -> Unit,
    onInstall: (com.example.updater.ReleaseInfo) -> Unit,
    onRetryInstall: (com.example.updater.ReleaseInfo, java.io.File) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "التحديث الداخلي لعلاج الأخطاء",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "الإصدار المثبت حالياً: v$currentVersion",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (updateState is UpdateState.Checking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                }
            }

            when (updateState) {
                UpdateState.Idle -> {
                    Text(
                        text = "يفحص أحدث إصدار على GitHub ويثبّته فوق التطبيق مباشرة بنفس الترويسة دون فقدان بياناتك المحلية.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                UpdateState.Checking -> {
                    Text(
                        text = "جاري فحص أحدث إصدار على GitHub...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                is UpdateState.UpToDate -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = AsserTheme.colors.surplus,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "التطبيق محدث على آخر إصدار (v${updateState.currentVersion}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = AsserTheme.colors.surplus,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                is UpdateState.Available -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "يتوفر تحديث جديد: ${updateState.release.tagName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            if (updateState.release.releaseNotes.isNotBlank()) {
                                Text(
                                    text = updateState.release.releaseNotes.take(280),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Button(
                        onClick = { onInstall(updateState.release) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("download_update_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تنزيل وتثبيت ${updateState.release.tagName}")
                    }
                }

                is UpdateState.Downloading -> {
                    Text(
                        text = "جاري تنزيل ${updateState.release.tagName}... ${updateState.progressPercent}%",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = MaterialTheme.colorScheme.primary
                    )
                    LinearProgressIndicator(
                        progress = { updateState.progressPercent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp))
                    )
                }

                is UpdateState.ReadyToInstall -> {
                    Text(
                        text = "تم تنزيل ${updateState.release.tagName}. إذا لم تفتح شاشة التثبيت اضغط الزر بالأسفل.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AsserTheme.colors.surplus
                    )
                    Button(
                        onClick = { onRetryInstall(updateState.release, updateState.apkFile) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("تثبيت ${updateState.release.tagName} الآن")
                    }
                }

                is UpdateState.PermissionRequired -> {
                    Text(
                        text = "اسمح بتثبيت التطبيقات من هذا المصدر ثم ارجع واضغط «متابعة التثبيت».",
                        style = MaterialTheme.typography.bodySmall,
                        color = AsserTheme.colors.gold
                    )
                    Button(
                        onClick = { onRetryInstall(updateState.release, updateState.apkFile) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("متابعة التثبيت")
                    }
                }

                is UpdateState.Error -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = AsserTheme.colors.deficit,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = AsserTheme.colors.deficit
                        )
                    }
                }
            }

            if (updateState !is UpdateState.Checking && updateState !is UpdateState.Downloading) {
                OutlinedButton(
                    onClick = onCheck,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("check_updates_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("فحص التحديثات الآن")
                }
            }
        }
    }
}

@Composable
private fun IdentityRow(
    label: String,
    value: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            )
        }
    }
}

@Composable
private fun CrashRecordCard(
    record: CrashRecord,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(14.dp),
        color = AsserTheme.colors.deficitBackground,
        border = BorderStroke(1.dp, AsserTheme.colors.deficit.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.exceptionType.substringAfterLast('.'),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = AsserTheme.colors.deficit,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${record.formattedTime()} • v${record.appVersion} (${record.versionCode})",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onCopy) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "نسخ تفاصيل العطل",
                        tint = AsserTheme.colors.deficit,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = record.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = if (expanded) 8 else 2,
                overflow = TextOverflow.Ellipsis
            )
            if (expanded) {
                HorizontalDivider(color = AsserTheme.colors.deficit.copy(alpha = 0.25f))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.7f))
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp)
                    ) {
                        Text(
                            text = record.stackTrace.take(3000),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 14.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = AsserTheme.colors.inputBackground
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_NUMS),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

/**
 * Compact "بجز" button with red dot indicator when saved crashes are present.
 */
@Composable
fun BugQuickButton(
    crashCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (crashCount > 0) {
            AsserTheme.colors.deficitBackground
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            if (crashCount > 0) AsserTheme.colors.deficit.copy(alpha = 0.6f) else AsserTheme.colors.cardBorder
        ),
        modifier = modifier
            .height(48.dp)
            .testTag("bug_panel_button")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box {
                Icon(
                    imageVector = Icons.Outlined.BugReport,
                    contentDescription = "بجز ولوحة الأعطال",
                    tint = if (crashCount > 0) AsserTheme.colors.deficit else AsserTheme.colors.gold,
                    modifier = Modifier.size(18.dp)
                )
                if (crashCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(AsserTheme.colors.deficit)
                    )
                }
            }
            Text(
                text = if (crashCount > 0) "بجز ($crashCount)" else "بجز",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (crashCount > 0) AsserTheme.colors.deficit else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun shareReport(context: Context, report: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "AsserWallet Bug Report")
        putExtra(Intent.EXTRA_TEXT, report)
    }
    val chooser = Intent.createChooser(sendIntent, "مشاركة تقرير الأعطال")
    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}
