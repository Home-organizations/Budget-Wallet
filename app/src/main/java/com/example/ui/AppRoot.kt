package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.isFirebaseReady
import com.example.auth.signOutFromGoogle
import com.example.data.ai.BudgetAiService
import com.example.data.local.AsserWalletDatabase
import com.example.data.local.BudgetRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.SecureKeyStore
import com.example.diagnostics.CrashReportManager
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.ui.auth.AuthScreen
import com.example.ui.chat.BudgetChatPanel
import com.example.ui.chat.ChatScreen
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.diagnostics.FaultPanelSheet
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.AsserWalletTheme
import com.example.ui.viewmodel.BudgetViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

private enum class AppTab(
    val route: String,
    val labelAr: String
) {
    DASHBOARD("dashboard", "الميزانية"),
    CHAT("chat", "المساعد"),
    SETTINGS("settings", "الإعدادات")
}

@Composable
fun AsserWalletAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { PreferencesRepository(context.applicationContext) }
    val secureKeyStore = remember(context) { SecureKeyStore(context.applicationContext) }
    var hasPersonalApiKey by remember(secureKeyStore) {
        mutableStateOf(secureKeyStore.getGeminiApiKey().isNotBlank())
    }
    val isDarkTheme by preferences.isDarkTheme.collectAsStateWithLifecycle(initialValue = true)
    val isGuestMode by preferences.isGuestMode.collectAsStateWithLifecycle(initialValue = false)
    val firebaseReady = remember(context) { isFirebaseReady(context) }

    var currentUser by remember(firebaseReady) {
        mutableStateOf<FirebaseUser?>(
            if (firebaseReady) {
                try {
                    Firebase.auth.currentUser
                } catch (_: Throwable) {
                    null
                }
            } else {
                null
            }
        )
    }

    if (firebaseReady) {
        DisposableEffect(Unit) {
            val auth = Firebase.auth
            val listener = FirebaseAuth.AuthStateListener { state ->
                currentUser = state.currentUser
            }
            auth.addAuthStateListener(listener)
            onDispose { auth.removeAuthStateListener(listener) }
        }
    }

    AsserWalletTheme(darkTheme = isDarkTheme) {
        if (firebaseReady && currentUser == null && !isGuestMode) {
            AuthScreen(
                preferences = preferences,
                onAuthSuccess = {
                    scope.launch { preferences.setGuestMode(false) }
                    currentUser = try {
                        Firebase.auth.currentUser
                    } catch (_: Throwable) {
                        null
                    }
                },
                onContinueAsGuest = {
                    scope.launch { preferences.setGuestMode(true) }
                }
            )
        } else {
            val signedInWithGoogle = firebaseReady && currentUser != null
            val uid = if (signedInWithGoogle) currentUser!!.uid else "local_offline"
            val userName = if (signedInWithGoogle) {
                currentUser?.displayName.orEmpty()
            } else {
                "مستخدم محلي"
            }
            val userEmail = if (signedInWithGoogle) {
                currentUser?.email.orEmpty()
            } else if (firebaseReady) {
                "وضع الضيف (محلي 100%)"
            } else {
                "وضع محلي (بدون google-services.json)"
            }
            val userAvatarUrl = if (signedInWithGoogle) {
                currentUser?.photoUrl?.toString()
            } else {
                null
            }

            key(uid) {
                val appContext = context.applicationContext
                val budgetViewModel: BudgetViewModel = viewModel(
                    key = uid,
                    factory = viewModelFactory {
                        initializer {
                            val db = AsserWalletDatabase.getInstance(appContext)
                            BudgetViewModel(
                                repository = BudgetRepository(db.budgetDao()),
                                preferences = preferences,
                                aiService = BudgetAiService(
                                    personalApiKeyProvider = { secureKeyStore.getGeminiApiKey() }
                                )
                            )
                        }
                    }
                )

                MainAuthenticatedShell(
                    userName = userName,
                    userEmail = userEmail,
                    userAvatarUrl = userAvatarUrl,
                    isFirebaseReady = firebaseReady,
                    hasPersonalApiKey = hasPersonalApiKey,
                    secureKeyStore = secureKeyStore,
                    onGeminiKeyChanged = { hasPersonalApiKey = it },
                    isSignedInWithGoogle = signedInWithGoogle,
                    preferences = preferences,
                    onSwitchToGoogleSignIn = {
                        scope.launch {
                            DiagnosticLogger.log(DiagnosticCategory.AUTH, "Leaving guest mode to open AuthScreen")
                            preferences.setGuestMode(false)
                        }
                    },
                    viewModel = budgetViewModel
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainAuthenticatedShell(
    userName: String,
    userEmail: String,
    userAvatarUrl: String?,
    isFirebaseReady: Boolean,
    hasPersonalApiKey: Boolean,
    secureKeyStore: SecureKeyStore,
    onGeminiKeyChanged: (Boolean) -> Unit,
    isSignedInWithGoogle: Boolean,
    preferences: PreferencesRepository,
    onSwitchToGoogleSignIn: () -> Unit,
    viewModel: BudgetViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val summary by viewModel.budgetSummary.collectAsStateWithLifecycle()
    val allMonths by viewModel.allMonths.collectAsStateWithLifecycle()
    val activeMonthId by viewModel.activeMonthId.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val chatSendState by viewModel.chatSendState.collectAsStateWithLifecycle()
    val fallbackNotice by viewModel.lastFallbackNotice.collectAsStateWithLifecycle()
    val pendingStatementPreviews by viewModel.pendingStatementPreviews.collectAsStateWithLifecycle()
    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
    val localDisplayName by viewModel.localDisplayName.collectAsStateWithLifecycle()
    val localSubtitle by viewModel.localSubtitle.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val crashes by CrashReportManager.crashes.collectAsStateWithLifecycle()

    val effectiveUserName = if (isSignedInWithGoogle) userName else localDisplayName
    val effectiveUserEmail = if (isSignedInWithGoogle) userEmail else localSubtitle

    var currentTab by remember { mutableStateOf(AppTab.DASHBOARD) }
    var showQuickChatSheet by remember { mutableStateOf(false) }
    var showFaultPanelSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Secondary tabs return cleanly to the main Dashboard on system back.
    if (currentTab != AppTab.DASHBOARD) {
        BackHandler {
            currentTab = AppTab.DASHBOARD
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                AppTab.entries.forEach { tab ->
                    val selected = tab == currentTab
                    val icon = when (tab) {
                        AppTab.DASHBOARD -> if (selected) Icons.Filled.AccountBalanceWallet else Icons.Outlined.AccountBalanceWallet
                        AppTab.CHAT -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
                        AppTab.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (currentTab != tab) {
                                DiagnosticLogger.log(DiagnosticCategory.NAV, "Tab -> ${tab.route}")
                                currentTab = tab
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = tab.labelAr
                            )
                        },
                        label = {
                            Text(
                                text = tab.labelAr,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag("nav_tab_${tab.route}")
                    )
                }
            }
        },
        floatingActionButton = {
            if (currentTab == AppTab.DASHBOARD) {
                ExtendedFloatingActionButton(
                    onClick = {
                        DiagnosticLogger.log(DiagnosticCategory.CLICK, "Opened quick AI chat bottom sheet")
                        showQuickChatSheet = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.testTag("quick_ai_chat_fab"),
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "فتح شات المساعد الذكي"
                        )
                    },
                    text = {
                        Text(
                            text = "مساعد الميزانية",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                )
            }
        }
    ) { innerPadding ->
        when (currentTab) {
            AppTab.DASHBOARD -> DashboardScreen(
                userName = effectiveUserName,
                userAvatarUrl = userAvatarUrl,
                summary = summary,
                allMonths = allMonths,
                isDarkTheme = isDarkTheme,
                isFirebaseReady = isFirebaseReady,
                crashCount = crashes.size,
                onOpenFaultPanel = { showFaultPanelSheet = true },
                onEditProfileClick = { currentTab = AppTab.SETTINGS },
                onToggleDarkTheme = viewModel::toggleDarkTheme,
                onSelectMonth = viewModel::selectMonth,
                onCreateMonth = { title, salary, clone ->
                    if (clone) {
                        viewModel.cloneCurrentMonth(title, salary)
                    } else {
                        viewModel.createNewMonth(title, salary, null)
                    }
                },
                onBaseSalaryChange = viewModel::updateMonthlyIncome,
                onBaseSalaryCommitNow = viewModel::commitMonthlyIncomeNow,
                onExtraIncentivesChange = viewModel::updateExtraIncentives,
                onAddIncomeEntry = viewModel::addIncomeEntry,
                onUpdateIncomeEntry = viewModel::updateIncomeEntry,
                onToggleIncomeReceived = viewModel::toggleIncomeReceived,
                onDeleteIncomeEntry = viewModel::deleteIncomeEntry,
                onToggleSubItemPaid = viewModel::toggleSubItemPaid,
                onSetSubItemPayment = viewModel::setSubItemPayment,
                onToggleCategoryExpanded = viewModel::toggleCategoryExpanded,
                onAddCategory = viewModel::addCategory,
                onUpdateCategory = viewModel::updateCategory,
                onDeleteCategory = viewModel::deleteCategory,
                onAddSubItem = viewModel::addSubItem,
                onUpdateSubItemAmountDebounced = viewModel::updateSubItemAmountDebounced,
                onCommitSubItemAmountNow = viewModel::commitSubItemAmountNow,
                onUpdateSubItemDetails = viewModel::updateSubItemDetails,
                onDeleteSubItem = viewModel::deleteSubItem,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )

            AppTab.CHAT -> ChatScreen(
                summary = summary,
                messages = chatMessages,
                sendState = chatSendState,
                onSendMessage = viewModel::sendChatMessage,
                onClearHistory = viewModel::clearChatHistory,
                isFirebaseReady = isFirebaseReady,
                hasPersonalApiKey = hasPersonalApiKey,
                fallbackNotice = fallbackNotice,
                onDismissFallbackNotice = viewModel::dismissFallbackNotice,
                pendingPreviews = pendingStatementPreviews,
                onAttachFile = { uri, mime, name ->
                    viewModel.analyzeChatAttachment(context.contentResolver, uri, mime, name)
                },
                onApplyPreview = viewModel::applyStatementPreview,
                onDismissPreview = viewModel::dismissStatementPreview,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )

            AppTab.SETTINGS -> SettingsScreen(
                userName = effectiveUserName,
                userEmail = effectiveUserEmail,
                userAvatarUrl = userAvatarUrl,
                isDarkTheme = isDarkTheme,
                isFirebaseReady = isFirebaseReady,
                hasPersonalApiKey = hasPersonalApiKey,
                secureKeyStore = secureKeyStore,
                onGeminiKeyChanged = onGeminiKeyChanged,
                isSignedInWithGoogle = isSignedInWithGoogle,
                preferences = preferences,
                crashCount = crashes.size,
                onOpenFaultPanel = { showFaultPanelSheet = true },
                onUpdateLocalProfile = viewModel::updateLocalProfile,
                allMonths = allMonths,
                activeMonthId = activeMonthId,
                onToggleDarkTheme = viewModel::toggleDarkTheme,
                onSelectMonth = viewModel::selectMonth,
                onCreateMonth = { title, salary, clone ->
                    if (clone) {
                        viewModel.cloneCurrentMonth(title, salary)
                    } else {
                        viewModel.createNewMonth(title, salary, null)
                    }
                },
                onDeleteMonth = viewModel::deleteMonth,
                onRestoreDefaultDecember = viewModel::createDefaultDecemberTemplate,
                onSwitchToGoogleSignIn = onSwitchToGoogleSignIn,
                onSignOut = {
                    signOutFromGoogle(context, credentialManager, scope) {
                        scope.launch { preferences.setGuestMode(false) }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
    }

    if (showQuickChatSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQuickChatSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.76f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = AsserTheme.colors.gold,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "شات تعديل الميزانية السريع",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                BudgetChatPanel(
                    messages = chatMessages,
                    sendState = chatSendState,
                    onSendMessage = viewModel::sendChatMessage,
                    isFirebaseReady = isFirebaseReady,
                    hasPersonalApiKey = hasPersonalApiKey,
                    fallbackNotice = fallbackNotice,
                    onDismissFallbackNotice = viewModel::dismissFallbackNotice,
                    pendingPreviews = pendingStatementPreviews,
                    onAttachFile = { uri, mime, name ->
                        viewModel.analyzeChatAttachment(context.contentResolver, uri, mime, name)
                    },
                    onApplyPreview = viewModel::applyStatementPreview,
                    onDismissPreview = viewModel::dismissStatementPreview,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showFaultPanelSheet) {
        FaultPanelSheet(
            onDismiss = { showFaultPanelSheet = false }
        )
    }
}
