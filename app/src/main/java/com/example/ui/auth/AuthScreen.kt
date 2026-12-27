package com.example.ui.auth

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.GoogleSignInOutcome
import com.example.auth.signInWithGoogleCredentialManager
import com.example.data.local.AsserWalletDatabase
import com.example.data.local.LocalBackupManager
import com.example.data.local.PreferencesRepository
import com.example.diagnostics.CrashReportManager
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.ui.diagnostics.FaultPanelSheet
import com.example.ui.theme.AsserTheme
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    onContinueAsGuest: () -> Unit,
    preferences: PreferencesRepository
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val crashes by CrashReportManager.crashes.collectAsStateWithLifecycle()

    var isSigningIn by remember { mutableStateOf(false) }
    var isRestoringBackup by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<GoogleSignInOutcome.Error?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var showFaultPanel by remember { mutableStateOf(false) }

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isRestoringBackup = true
        statusMessage = null
        authError = null
        scope.launch {
            val db = AsserWalletDatabase.getInstance(context.applicationContext)
            val result = LocalBackupManager.restoreFromUri(context, db, uri, preferences)
            isRestoringBackup = false
            result.onSuccess { backup ->
                statusMessage = "تمت استعادة النسخة الاحتياطية (${backup.monthsCount} شهور، ${backup.subItemsCount} بنداً)."
            }.onFailure { err ->
                statusMessage = "فشلت الاستعادة: ${err.localizedMessage ?: "ملف غير صالح"}"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Quick Diagnostics button in top corner
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = { showFaultPanel = true },
                    modifier = Modifier.testTag("auth_fault_panel_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BugReport,
                        contentDescription = "بجز ولوحة الأعطال",
                        tint = if (crashes.isNotEmpty()) AsserTheme.colors.deficit else AsserTheme.colors.gold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (crashes.isNotEmpty()) "بجز (${crashes.size})" else "لوحة الأعطال",
                        color = if (crashes.isNotEmpty()) AsserTheme.colors.deficit else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Brand emblem
            Surface(
                modifier = Modifier.size(84.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.AccountBalanceWallet,
                        contentDescription = "شعار AsserWallet",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "AsserWallet",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "إدارة الميزانية الشهرية والأقساط ببياناتك المحلية على جهازك بأمان كامل",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            // Primary Auth Actions Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, AsserTheme.colors.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Google Sign-In button
                    Button(
                        onClick = {
                            if (isSigningIn) return@Button
                            isSigningIn = true
                            authError = null
                            statusMessage = null
                            scope.launch {
                                val outcome = signInWithGoogleCredentialManager(context, credentialManager)
                                isSigningIn = false
                                when (outcome) {
                                    is GoogleSignInOutcome.Success -> onAuthSuccess()
                                    is GoogleSignInOutcome.Cancelled -> statusMessage = outcome.message
                                    is GoogleSignInOutcome.Error -> authError = outcome
                                }
                            }
                        },
                        enabled = !isSigningIn && !isRestoringBackup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("google_sign_in_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        if (isSigningIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("جاري تسجيل الدخول...")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Login,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "تسجيل الدخول بحساب Google",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Prominent Guest / Local mode button — NEVER blocks app entry
                    OutlinedButton(
                        onClick = {
                            DiagnosticLogger.log(
                                DiagnosticCategory.AUTH,
                                "User selected Guest / Local Mode"
                            )
                            onContinueAsGuest()
                        },
                        enabled = !isSigningIn && !isRestoringBackup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("guest_login_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, AsserTheme.colors.gold.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = AsserTheme.colors.gold
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PersonOutline,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "الدخول كضيف (الوضع المحلي)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Restore local backup button
                    TextButton(
                        onClick = {
                            DiagnosticLogger.log(DiagnosticCategory.AUTH, "User tapped restore backup from AuthScreen")
                            restoreBackupLauncher.launch(arrayOf("application/json", "*/*"))
                        },
                        enabled = !isSigningIn && !isRestoringBackup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("auth_restore_backup_button")
                    ) {
                        if (isRestoringBackup) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("جاري استعادة النسخة الاحتياطية...")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("استعادة نسخة احتياطية محلية (JSON)")
                        }
                    }

                    Text(
                        text = "جميع بيانات الميزانية محفوظة محلياً 100% داخل قاعدة بيانات Room على جهازك ولن تُفقد عند الدخول كضيف.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Status message (e.g. cancelled / backup restored)
            statusMessage?.let { msg ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Actionable Error Card with SHA-1 copy helper
            authError?.let { err ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_error_card"),
                    shape = RoundedCornerShape(16.dp),
                    color = AsserTheme.colors.deficitBackground,
                    border = BorderStroke(1.dp, AsserTheme.colors.deficit.copy(alpha = 0.55f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = AsserTheme.colors.deficit,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = err.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = AsserTheme.colors.deficit
                            )
                        }
                        if (!err.code.isNullOrBlank()) {
                            Text(
                                text = "كود الخطأ: ${err.code}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = err.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        err.sha1Hint?.takeIf { it.isNotBlank() }?.let { sha1 ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = "SHA-1: $sha1",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .weight(1f)
                                            .horizontalScroll(rememberScrollState())
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("AsserWallet SHA-1", sha1))
                                        statusMessage = "تم نسخ بصمة SHA-1 للحافظة."
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = "نسخ SHA-1",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("نسخ")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFaultPanel) {
        FaultPanelSheet(onDismiss = { showFaultPanel = false })
    }
}
