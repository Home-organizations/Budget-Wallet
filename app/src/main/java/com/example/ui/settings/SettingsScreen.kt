package com.example.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.ai.DEFAULT_GEMINI_MODEL
import com.example.data.ai.SUGGESTED_GEMINI_MODELS
import com.example.data.local.MonthEntity
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.ui.dashboard.CreateMonthDialog
import com.example.ui.dashboard.ProfileAvatarCircle
import com.example.ui.dashboard.rememberAvatarPickerLauncher
import com.example.ui.diagnostics.InAppUpdaterCard
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.updater.AppUpdateManager
import com.example.util.formatCurrency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    userName: String,
    userEmail: String,
    localAvatarPath: String = "",
    avatarUpdatedAt: Long = 0L,
    onPickAvatarUri: (Uri) -> Unit = {},
    onRemoveAvatar: () -> Unit = {},
    isDarkTheme: Boolean,
    geminiApiKey: String = "",
    geminiModel: String = DEFAULT_GEMINI_MODEL,
    onSaveGeminiSettings: (apiKey: String, model: String) -> Unit = { _, _ -> },
    onClearGeminiApiKey: () -> Unit = {},
    onExportBackupJson: suspend () -> Result<String> = { Result.failure(IllegalStateException("غير متاح")) },
    onImportBackupJson: (String) -> Unit = {},
    onNotifyMessage: (String) -> Unit = {},
    crashCount: Int = 0,
    onOpenFaultPanel: () -> Unit = {},
    onUpdateLocalProfile: (name: String, subtitle: String) -> Unit = { _, _ -> },
    allMonths: List<MonthEntity>,
    activeMonthId: Long?,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectMonth: (Long) -> Unit,
    onCreateMonth: (title: String, baseSalary: Double, cloneCurrent: Boolean) -> Unit,
    onDeleteMonth: (Long) -> Unit,
    onRestoreDefaultDecember: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diag by DiagnosticLogger.snapshot.collectAsStateWithLifecycle()
    val updateState by AppUpdateManager.state.collectAsStateWithLifecycle()
    val launchAvatarPicker = rememberAvatarPickerLauncher(onImagePicked = onPickAvatarUri)
    val hasCustomAvatar = remember(localAvatarPath, avatarUpdatedAt) {
        localAvatarPath.isNotBlank() && File(localAvatarPath).let { it.exists() && it.length() > 0L }
    }
    var showCreateMonthDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }

    // Gemini Settings State
    var apiKeyInput by remember(geminiApiKey) { mutableStateOf(geminiApiKey) }
    var modelInput by remember(geminiModel) { mutableStateOf(geminiModel) }
    var showApiKey by remember { mutableStateOf(false) }

    // JSON Backup Import Confirmation State
    var pendingImportJson by remember { mutableStateOf<String?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val exportResult = onExportBackupJson()
            exportResult.onSuccess { jsonText ->
                val writeOk = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(jsonText.toByteArray(Charsets.UTF_8))
                            out.flush()
                        } ?: error("تعذر فتح ملف الحفظ")
                    }
                }
                if (writeOk.isSuccess) {
                    DiagnosticLogger.log(DiagnosticCategory.DB, "Exported JSON backup (${jsonText.length} chars)")
                    onNotifyMessage("تم تصدير النسخة الاحتياطية (JSON) بنجاح")
                } else {
                    DiagnosticLogger.log(DiagnosticCategory.ERROR, "[DB] Backup export write failed: ${writeOk.exceptionOrNull()?.localizedMessage}")
                    onNotifyMessage("فشل حفظ ملف النسخة الاحتياطية: ${writeOk.exceptionOrNull()?.localizedMessage ?: "خطأ"}")
                }
            }.onFailure { err ->
                onNotifyMessage("تعذر تجهيز النسخة الاحتياطية: ${err.localizedMessage ?: "خطأ"}")
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                        it.readText()
                    } ?: error("تعذر قراءة الملف المختار")
                }
            }
            readResult.onSuccess { text ->
                if (text.isBlank()) {
                    onNotifyMessage("الملف المختار فارغ.")
                } else {
                    pendingImportJson = text
                }
            }.onFailure { err ->
                onNotifyMessage("فشل قراءة ملف النسخة الاحتياطية: ${err.localizedMessage ?: "خطأ"}")
            }
        }
    }

    LaunchedEffect(Unit) {
        DiagnosticLogger.refreshMemory()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "settings_title") {
            Text(
                text = "الحساب والإعدادات",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        // Local Profile Card
        item(key = "account_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileAvatarCircle(
                            userName = userName,
                            avatarPath = localAvatarPath,
                            avatarUpdatedAt = avatarUpdatedAt,
                            size = 56.dp,
                            borderWidth = 1.5.dp,
                            onClick = launchAvatarPicker,
                            modifier = Modifier.testTag("settings_profile_avatar")
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userName.ifBlank { "مستخدم محلي" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = userEmail.ifBlank { "حساب محلي مستقل" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "التخزين: محلي 100% على الجهاز (Room)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                DiagnosticLogger.log(DiagnosticCategory.CLICK, "Settings -> pick/change avatar")
                                launchAvatarPicker()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("pick_avatar_settings_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhotoCamera,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (hasCustomAvatar) "تغيير الصورة" else "اختيار صورة")
                        }
                        if (hasCustomAvatar) {
                            OutlinedButton(
                                onClick = {
                                    DiagnosticLogger.log(DiagnosticCategory.CLICK, "Settings -> remove avatar")
                                    onRemoveAvatar()
                                },
                                modifier = Modifier
                                    .height(46.dp)
                                    .testTag("remove_avatar_settings_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = AsserTheme.colors.deficit
                                ),
                                border = BorderStroke(1.dp, AsserTheme.colors.deficit.copy(alpha = 0.5f))
                            ) {
                                Text("حذف")
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showEditProfileDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("edit_local_profile_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("تعديل الاسم وبيانات الحساب المحلي")
                    }
                }
            }
        }

        // Direct Gemini API Key Card
        item(key = "gemini_api_card") {
            val isConfigured = geminiApiKey.isNotBlank()
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (isConfigured) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else AsserTheme.colors.cardBorder
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = AsserTheme.colors.gold
                            )
                            Column {
                                Text(
                                    text = "مساعد Gemini الذكي (مباشر)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "بدون Firebase • المفتاح يُحفظ مشفّراً على جهازك فقط",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = if (isConfigured) {
                                AsserTheme.colors.surplusBackground
                            } else {
                                AsserTheme.colors.gold.copy(alpha = 0.14f)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isConfigured) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = AsserTheme.colors.surplus,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Text(
                                    text = if (isConfigured) "مفعّل" else "غير مُعدّ",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isConfigured) AsserTheme.colors.surplus else AsserTheme.colors.gold
                                )
                            }
                        }
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            label = { Text("Gemini API Key") },
                            placeholder = { Text("AIza...") },
                            singleLine = true,
                            visualTransformation = if (showApiKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Key,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) {
                                            Icons.Outlined.VisibilityOff
                                        } else {
                                            Icons.Outlined.Visibility
                                        },
                                        contentDescription = if (showApiKey) "إخفاء المفتاح" else "إظهار المفتاح"
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gemini_api_key_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = modelInput,
                            onValueChange = { modelInput = it },
                            label = { Text("Gemini Model") },
                            placeholder = { Text(DEFAULT_GEMINI_MODEL) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gemini_model_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SUGGESTED_GEMINI_MODELS.forEach { suggested ->
                            FilterChip(
                                selected = modelInput.trim() == suggested,
                                onClick = {
                                    DiagnosticLogger.log(DiagnosticCategory.OPTION, "Gemini model chip -> $suggested")
                                    modelInput = suggested
                                },
                                label = {
                                    Text(
                                        text = suggested,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onSaveGeminiSettings(apiKeyInput, modelInput) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_gemini_settings_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("حفظ إعدادات Gemini")
                        }
                        if (isConfigured) {
                            OutlinedButton(
                                onClick = {
                                    apiKeyInput = ""
                                    onClearGeminiApiKey()
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("clear_gemini_key_button"),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = AsserTheme.colors.deficit
                                ),
                                border = BorderStroke(1.dp, AsserTheme.colors.deficit.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("مسح")
                            }
                        }
                    }

                    Text(
                        text = "يمكنك إنشاء مفتاح مجاني من Google AI Studio (aistudio.google.com/apikey) ولصقه هنا. يُحفظ المفتاح مشفراً عبر Android Keystore ولا يتم تضمينه في ملفات النسخ الاحتياطي.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Local JSON Backup & Restore Card
        item(key = "backup_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Backup,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "النسخ الاحتياطي والاستعادة (JSON)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "حفظ واسترجاع كل الدورات والبنود والدخول الإضافية بضغطة واحدة (بدون مفتاح API).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                exportBackupLauncher.launch("AsserWallet-backup-$dateStamp.json")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_backup_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تصدير JSON")
                        }
                        OutlinedButton(
                            onClick = {
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("import_backup_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Upload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("استيراد JSON")
                        }
                    }
                }
            }
        }

        // In-App Updater Card
        item(key = "updater_card") {
            InAppUpdaterCard(
                updateState = updateState,
                currentVersion = BuildConfig.VERSION_NAME,
                onCheck = { scope.launch { AppUpdateManager.checkForUpdates() } },
                onInstall = { release ->
                    scope.launch { AppUpdateManager.downloadAndInstall(context, release) }
                },
                onRetryInstall = { release, file ->
                    AppUpdateManager.triggerInstall(context, release, file)
                }
            )
        }

        // Fault & Bug Panel Button Card
        item(key = "fault_panel_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (crashCount > 0) AsserTheme.colors.deficit.copy(alpha = 0.55f) else AsserTheme.colors.cardBorder
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BugReport,
                            contentDescription = null,
                            tint = if (crashCount > 0) AsserTheme.colors.deficit else AsserTheme.colors.gold
                        )
                        Column {
                            Text(
                                text = "لوحة الأعطال وتقارير البجز",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "عرض الأعطال المحفوظة، نسخ/مشاركة التقرير، والتحقق من بصمة الترويسة.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = onOpenFaultPanel,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_fault_panel_settings_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (crashCount > 0) AsserTheme.colors.deficit else MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BugReport,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (crashCount > 0) "فتح لوحة الأعطال ($crashCount)" else "فتح لوحة الأعطال والبجز"
                        )
                    }
                }
            }
        }

        // Appearance Toggle
        item(key = "theme_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "الوضع الداكن (زمردي وكحلي)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "مطابق لألوان أيقونة الجنيه المصري والحاسبة",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isDarkTheme,
                        onCheckedChange = onToggleDarkTheme,
                        modifier = Modifier.testTag("dark_theme_switch")
                    )
                }
            }
        }

        // Monthly Cycles Management
        item(key = "months_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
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
                                imageVector = Icons.Outlined.CalendarMonth,
                                contentDescription = null,
                                tint = AsserTheme.colors.gold
                            )
                            Text(
                                text = "الدورات الشهرية",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        TextButton(onClick = { showCreateMonthDialog = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("شهر جديد")
                        }
                    }

                    allMonths.forEach { month ->
                        val isActive = month.id == activeMonthId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectMonth(month.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                AsserTheme.colors.elevatedCard
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isActive) MaterialTheme.colorScheme.primary else AsserTheme.colors.cardBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = month.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Text(
                                        text = "الراتب: ${formatCurrency(month.monthlyIncome)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (allMonths.size > 1) {
                                    IconButton(onClick = { onDeleteMonth(month.id) }) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "حذف ${month.title}",
                                            tint = AsserTheme.colors.deficit,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onRestoreDefaultDecember,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إضافة نسخة قالب ديسمبر 2026 الافتراضي")
                    }
                }
            }
        }

        // Built-In Diagnostic Logger Card
        item(key = "diagnostics_card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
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
                                imageVector = Icons.Outlined.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "سجل التشخيص والأداء",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        TextButton(onClick = { DiagnosticLogger.clear() }) {
                            Text("مسح السجل")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiagStatTile(
                            label = "الذاكرة",
                            value = "${diag.usedHeapMb}/${diag.maxHeapMb} MB",
                            modifier = Modifier.weight(1f)
                        )
                        DiagStatTile(
                            label = "Room متوسط",
                            value = "${diag.avgDbLatencyMs} ms",
                            modifier = Modifier.weight(1f)
                        )
                        DiagStatTile(
                            label = "Gemini",
                            value = diag.lastAiLatencyMs?.let { "$it ms" } ?: "—",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiagStatTile(
                            label = "النقرات",
                            value = "${diag.totalClicks}",
                            modifier = Modifier.weight(1f)
                        )
                        DiagStatTile(
                            label = "استعلامات DB",
                            value = "${diag.totalDbOps}",
                            modifier = Modifier.weight(1f)
                        )
                        DiagStatTile(
                            label = "إطارات بطيئة",
                            value = "${diag.jankFrameCount}",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(color = AsserTheme.colors.cardBorder.copy(alpha = 0.6f))
                }
            }
        }

        items(
            items = diag.recentEntries.take(20),
            key = { it.id }
        ) { entry ->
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
                        .padding(horizontal = 12.dp, vertical = 8.dp),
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
                        color = if (entry.category == DiagnosticCategory.ERROR) {
                            AsserTheme.colors.deficit
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = entry.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    entry.durationMs?.let { ms ->
                        Text(
                            text = "${ms}ms",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_NUMS),
                            color = AsserTheme.colors.gold
                        )
                    }
                }
            }
        }

        item(key = "settings_bottom_space") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showCreateMonthDialog) {
        val currentMonth = allMonths.find { it.id == activeMonthId }
        CreateMonthDialog(
            currentMonth = currentMonth,
            onDismiss = { showCreateMonthDialog = false },
            onCreate = { title, salary, clone ->
                showCreateMonthDialog = false
                onCreateMonth(title, salary, clone)
            }
        )
    }

    if (showEditProfileDialog) {
        var nameInput by remember(userName) { mutableStateOf(userName) }
        var subtitleInput by remember(userEmail) { mutableStateOf(userEmail) }

        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "تعديل بيانات الحساب المحلي",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("الاسم المعروض") },
                        placeholder = { Text("مثال: آسر / أحمد") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_name_input")
                    )
                    OutlinedTextField(
                        value = subtitleInput,
                        onValueChange = { subtitleInput = it },
                        label = { Text("البريد أو الوصف (اختياري)") },
                        placeholder = { Text("مثال: ميزانية البيت") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEditProfileDialog = false
                        onUpdateLocalProfile(nameInput, subtitleInput)
                    },
                    modifier = Modifier.testTag("save_profile_button")
                ) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) {
                    Text("إلغاء")
                }
            }
        )
    }

    pendingImportJson?.let { jsonPayload ->
        AlertDialog(
            onDismissRequest = { pendingImportJson = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "تأكيد استيراد النسخة الاحتياطية",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "سيتم استبدال الدورات الشهرية والبنود والدخول الإضافية الحالية بالبيانات الموجودة في الملف المختار. هل تريد المتابعة؟",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingImportJson = null
                        onImportBackupJson(jsonPayload)
                    },
                    modifier = Modifier.testTag("confirm_import_backup_button")
                ) {
                    Text("استيراد واستبدال")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportJson = null }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun DiagStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = AsserTheme.colors.inputBackground
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_NUMS),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
