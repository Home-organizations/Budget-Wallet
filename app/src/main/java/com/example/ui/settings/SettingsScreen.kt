package com.example.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.data.ai.BudgetAiService
import com.example.data.ai.DEFAULT_GEMINI_MODEL
import com.example.data.ai.SUPPORTED_GEMINI_MODELS
import com.example.data.local.AsserWalletDatabase
import com.example.data.local.LocalBackupManager
import com.example.data.local.MonthEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SecureKeyStore
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.ui.dashboard.CreateMonthDialog
import com.example.ui.diagnostics.InAppUpdaterCard
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.TABULAR_NUMS
import com.example.updater.AppUpdateManager
import com.example.util.formatCurrency
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    userName: String,
    userEmail: String,
    userAvatarUrl: String?,
    isDarkTheme: Boolean,
    isFirebaseReady: Boolean = true,
    hasPersonalApiKey: Boolean = false,
    secureKeyStore: SecureKeyStore? = null,
    onGeminiKeyChanged: (Boolean) -> Unit = {},
    selectedGeminiModel: String = DEFAULT_GEMINI_MODEL,
    onGeminiModelChanged: (String) -> Unit = {},
    isSignedInWithGoogle: Boolean = false,
    preferences: PreferencesRepository? = null,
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
    onSwitchToGoogleSignIn: () -> Unit = {},
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyStore = remember(secureKeyStore, context) { secureKeyStore ?: SecureKeyStore(context.applicationContext) }
    val diag by DiagnosticLogger.snapshot.collectAsStateWithLifecycle()
    val updateState by AppUpdateManager.state.collectAsStateWithLifecycle()
    var showCreateMonthDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var geminiKeyInput by remember { mutableStateOf("") }
    var showGeminiKeyText by remember { mutableStateOf(false) }
    var geminiKeyStatus by remember { mutableStateOf<String?>(null) }
    var geminiKeyStatusIsError by remember { mutableStateOf(false) }
    var isTestingGeminiKey by remember { mutableStateOf(false) }
    var customModelInput by remember(selectedGeminiModel) { mutableStateOf(selectedGeminiModel) }
    var storedKeySuffix by remember(hasPersonalApiKey, keyStore) {
        mutableStateOf(
            keyStore.getGeminiApiKey().takeIf { it.isNotBlank() }?.let { raw ->
                if (raw.length >= 4) raw.takeLast(4) else "****"
            }
        )
    }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var isBackupBusy by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isBackupBusy = true
        backupStatus = null
        scope.launch {
            val db = AsserWalletDatabase.getInstance(context.applicationContext)
            val result = LocalBackupManager.exportToUri(context, db, uri)
            isBackupBusy = false
            result.onSuccess { summary ->
                backupStatus = "تم تصدير النسخة الاحتياطية بنجاح (${summary.monthsCount} شهور، ${summary.subItemsCount} بنداً)."
            }.onFailure { err ->
                backupStatus = "فشل التصدير: ${err.localizedMessage ?: "خطأ"}"
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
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

        // Google Account Card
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
                        if (!userAvatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = userAvatarUrl,
                                contentDescription = "صورة الحساب",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            )
                        } else {
                            Surface(
                                modifier = Modifier.size(54.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = userName.take(1).ifBlank { "أ" },
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = userName.ifBlank { "مستخدم Google" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSignedInWithGoogle) {
                                        AsserTheme.colors.surplusBackground
                                    } else {
                                        AsserTheme.colors.gold.copy(alpha = 0.16f)
                                    },
                                    border = BorderStroke(
                                        0.8.dp,
                                        if (isSignedInWithGoogle) AsserTheme.colors.surplus.copy(alpha = 0.5f)
                                        else AsserTheme.colors.gold.copy(alpha = 0.5f)
                                    )
                                ) {
                                    Text(
                                        text = when {
                                            isSignedInWithGoogle -> "مفعّل"
                                            isFirebaseReady -> "ضيف"
                                            else -> "محلي"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSignedInWithGoogle) AsserTheme.colors.surplus else AsserTheme.colors.gold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Visible,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Text(
                                text = userEmail.ifBlank { if (isSignedInWithGoogle) "حساب Google مرتبط" else "وضع محلي" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "التخزين: محلي 100% على الجهاز (Room v6)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (isSignedInWithGoogle) {
                        OutlinedButton(
                            onClick = onSignOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sign_out_button"),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = AsserTheme.colors.deficit
                            ),
                            border = BorderStroke(1.dp, AsserTheme.colors.deficit.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("تسجيل الخروج من حساب Google")
                        }
                    } else {
                        Button(
                            onClick = onSwitchToGoogleSignIn,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("switch_to_google_sign_in_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Login,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("تسجيل الدخول بحساب Google")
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
                        if (!isFirebaseReady) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = AsserTheme.colors.inputBackground
                            ) {
                                Text(
                                    text = "يعمل التطبيق حالياً في الوضع المحلي بالكامل. لتفعيل تسجيل الدخول بحساب Google ومساعد Gemini وتثبيت التحديثات فوق بعضها بدون حذف: أضف السرّين GOOGLE_SERVICES_JSON_BASE64 و DEBUG_KEYSTORE_BASE64 في GitHub Secrets.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AsserTheme.colors.gold,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Personal Encrypted Gemini API Key Card
        item(key = "gemini_api_key_card") {
            val isKeySaved = hasPersonalApiKey || !storedKeySuffix.isNullOrBlank()
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (isKeySaved) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    else AsserTheme.colors.cardBorder
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = if (isKeySaved) MaterialTheme.colorScheme.primary else AsserTheme.colors.gold
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "مفتاح Gemini API الشخصي (محلي مشفّر)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isKeySaved) {
                                    "محفوظ مشفّراً على هذا الجهاز فقط (${"••••${storedKeySuffix ?: "****"}"})"
                                } else {
                                    "اختياري: أدخل مفتاحك الخاص لتعمل المحادثة على حصتك الشخصية فقط"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isKeySaved) {
                                AsserTheme.colors.surplusBackground
                            } else {
                                AsserTheme.colors.gold.copy(alpha = 0.16f)
                            },
                            border = BorderStroke(
                                0.8.dp,
                                if (isKeySaved) AsserTheme.colors.surplus.copy(alpha = 0.5f)
                                else AsserTheme.colors.gold.copy(alpha = 0.5f)
                            )
                        ) {
                            Text(
                                text = if (isKeySaved) "مُضاف" else "اختياري",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isKeySaved) AsserTheme.colors.surplus else AsserTheme.colors.gold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Visible,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = AsserTheme.colors.inputBackground
                    ) {
                        Text(
                            text = "خصوصية المفتاح: يُحفظ محلياً بتشفير Android Keystore AES-256-GCM، ولا يُدمج في ملف APK، ولا يُشارك مع أي مستخدم آخر، ومستثنى من النسخ الاحتياطي. عند تركه فارغاً يُستخدم Firebase AI Logic المرتبط بملف google-services.json إن كان مفعّلاً.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }

                    OutlinedTextField(
                        value = geminiKeyInput,
                        onValueChange = {
                            geminiKeyInput = it
                            geminiKeyStatus = null
                            geminiKeyStatusIsError = false
                        },
                        label = { Text(if (isKeySaved) "تحديث المفتاح الشخصي" else "أدخل مفتاح Gemini API") },
                        placeholder = { Text("الصق مفتاحك الشخصي هنا") },
                        singleLine = true,
                        visualTransformation = if (showGeminiKeyText) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showGeminiKeyText = !showGeminiKeyText },
                                modifier = Modifier.testTag("toggle_gemini_key_visibility_button")
                            ) {
                                Icon(
                                    imageVector = if (showGeminiKeyText) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = if (showGeminiKeyText) "إخفاء المفتاح" else "إظهار المفتاح"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_api_key_input")
                    )

                    // Gemini Model Selector (chips + custom model input)
                    Text(
                        text = "نموذج Gemini المستخدم: $selectedGeminiModel",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("active_gemini_model_label")
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SUPPORTED_GEMINI_MODELS.forEach { modelId ->
                            FilterChip(
                                selected = selectedGeminiModel == modelId,
                                onClick = {
                                    customModelInput = modelId
                                    onGeminiModelChanged(modelId)
                                    geminiKeyStatus = "تم اختيار النموذج: $modelId"
                                    geminiKeyStatusIsError = false
                                },
                                label = { Text(modelId, maxLines = 1) },
                                modifier = Modifier.testTag("gemini_model_chip_$modelId")
                            )
                        }
                        if (selectedGeminiModel.isNotBlank() && selectedGeminiModel !in SUPPORTED_GEMINI_MODELS) {
                            FilterChip(
                                selected = true,
                                onClick = { customModelInput = selectedGeminiModel },
                                label = { Text("$selectedGeminiModel (مخصص)", maxLines = 1) },
                                modifier = Modifier.testTag("gemini_model_chip_custom")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customModelInput,
                            onValueChange = { customModelInput = it },
                            label = { Text("اسم نموذج مخصص") },
                            placeholder = { Text(DEFAULT_GEMINI_MODEL) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gemini_custom_model_input")
                        )
                        OutlinedButton(
                            onClick = {
                                val cleaned = customModelInput.trim().ifBlank { DEFAULT_GEMINI_MODEL }
                                customModelInput = cleaned
                                onGeminiModelChanged(cleaned)
                                geminiKeyStatus = "تم حفظ النموذج: $cleaned"
                                geminiKeyStatusIsError = false
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("save_gemini_model_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("تطبيق")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val trimmed = geminiKeyInput.trim()
                                if (trimmed.isEmpty()) {
                                    geminiKeyStatus = "الرجاء لصق مفتاح Gemini API صحيح قبل الحفظ."
                                    geminiKeyStatusIsError = true
                                } else {
                                    keyStore.saveGeminiApiKey(trimmed)
                                    storedKeySuffix = if (trimmed.length >= 4) trimmed.takeLast(4) else "****"
                                    geminiKeyInput = ""
                                    showGeminiKeyText = false
                                    onGeminiKeyChanged(true)
                                    DiagnosticLogger.log(
                                        DiagnosticCategory.OPTION,
                                        "Personal Gemini API key saved locally (length=${trimmed.length})"
                                    )
                                    geminiKeyStatus = "تم حفظ المفتاح الشخصي محلياً بتشفير AES-256-GCM بنجاح."
                                    geminiKeyStatusIsError = false
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_gemini_key_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Key,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("حفظ المفتاح")
                        }

                        if (isKeySaved) {
                            OutlinedButton(
                                onClick = {
                                    keyStore.clearGeminiApiKey()
                                    storedKeySuffix = null
                                    geminiKeyInput = ""
                                    showGeminiKeyText = false
                                    onGeminiKeyChanged(false)
                                    DiagnosticLogger.log(
                                        DiagnosticCategory.OPTION,
                                        "Personal Gemini API key removed from local store"
                                    )
                                    geminiKeyStatus = "تم حذف المفتاح الشخصي من الجهاز."
                                    geminiKeyStatusIsError = false
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("clear_gemini_key_button"),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = AsserTheme.colors.deficit
                                ),
                                border = BorderStroke(1.dp, AsserTheme.colors.deficit.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("حذف المفتاح")
                            }
                        }
                    }

                    // Test connection & API key button
                    OutlinedButton(
                        onClick = {
                            if (isTestingGeminiKey) return@OutlinedButton
                            val keyToTest = geminiKeyInput.trim().ifBlank { keyStore.getGeminiApiKey().trim() }
                            val modelToTest = customModelInput.trim().ifBlank { selectedGeminiModel }
                            if (keyToTest.isEmpty()) {
                                geminiKeyStatus = "أدخل أو احفظ مفتاح Gemini API أولاً لاختبار الاتصال."
                                geminiKeyStatusIsError = true
                                return@OutlinedButton
                            }
                            isTestingGeminiKey = true
                            geminiKeyStatus = null
                            geminiKeyStatusIsError = false
                            scope.launch {
                                val res = BudgetAiService().testPersonalApiKey(keyToTest, modelToTest)
                                isTestingGeminiKey = false
                                res.onSuccess { (latencyMs, usedModel) ->
                                    geminiKeyStatus = "نجح الاتصال بمفتاح Gemini! النموذج: $usedModel (${latencyMs} ms)"
                                    geminiKeyStatusIsError = false
                                }.onFailure { err ->
                                    geminiKeyStatus = "فشل اختبار الاتصال: ${err.localizedMessage ?: "خطأ غير معروف"}"
                                    geminiKeyStatusIsError = true
                                }
                            }
                        },
                        enabled = !isTestingGeminiKey,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("test_gemini_key_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                    ) {
                        if (isTestingGeminiKey) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("جاري اختبار الاتصال والمفتاح...")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.NetworkCheck,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("اختبار الاتصال والمفتاح")
                        }
                    }

                    geminiKeyStatus?.let { status ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = if (geminiKeyStatusIsError) {
                                AsserTheme.colors.deficitBackground
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            }
                        ) {
                            Text(
                                text = status,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (geminiKeyStatusIsError) {
                                    AsserTheme.colors.deficit
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        // Local JSON Backup & Restore Card
        item(key = "local_backup_card") {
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
                                text = "النسخ الاحتياطي والاستعادة المحلية (JSON)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "حفظ أو استعادة جميع الشهور والالتزامات والأقساط وسجل المحادثات محلياً بدون أي مفاتيح أو أسرار.",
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
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                exportBackupLauncher.launch("asserwallet_backup_$stamp.json")
                            },
                            enabled = !isBackupBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_backup_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Backup,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تصدير نسخة")
                        }
                        OutlinedButton(
                            onClick = { openBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                            enabled = !isBackupBusy,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("restore_backup_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("استعادة")
                        }
                    }

                    backupStatus?.let { status ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = status,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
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

        itemsIndexed(
            items = diag.recentEntries.take(20),
            key = { index, entry -> "settings_diag_${index}_${entry.timestampMs}_${entry.id}" }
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

    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "تأكيد استعادة النسخة الاحتياطية",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "سيتم استبدال الشهور والبنود الحالية ببيانات ملف النسخة الاحتياطية المختار. يُنصح بتصدير نسخة من بياناتك الحالية أولاً إن لزم الأمر.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreUri = null
                        val prefs = preferences ?: PreferencesRepository(context.applicationContext)
                        isBackupBusy = true
                        backupStatus = null
                        scope.launch {
                            val db = AsserWalletDatabase.getInstance(context.applicationContext)
                            val res = LocalBackupManager.restoreFromUri(context, db, uri, prefs)
                            isBackupBusy = false
                            res.onSuccess { summary ->
                                backupStatus = "تمت الاستعادة بنجاح (${summary.monthsCount} شهور، ${summary.subItemsCount} بنداً)."
                            }.onFailure { err ->
                                backupStatus = "فشلت الاستعادة: ${err.localizedMessage ?: "ملف غير صالح"}"
                            }
                        }
                    },
                    modifier = Modifier.testTag("confirm_restore_backup_button")
                ) {
                    Text("استعادة الآن")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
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
