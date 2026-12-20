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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.AsserWalletDatabase
import com.example.data.local.BudgetRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.SecureKeyStore
import com.example.diagnostics.CrashReportManager
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.ui.chat.BudgetChatPanel
import com.example.ui.chat.ChatScreen
import com.example.ui.dashboard.DashboardScreen
import com.example.ui.diagnostics.FaultPanelSheet
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.AsserTheme
import com.example.ui.theme.AsserWalletTheme
import com.example.ui.viewmodel.BudgetViewModel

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
    val appContext = context.applicationContext
    val preferences = remember(appContext) { PreferencesRepository(appContext) }
    val secureKeyStore = remember(appContext) { SecureKeyStore(appContext) }
    val isDarkTheme by preferences.isDarkTheme.collectAsStateWithLifecycle(initialValue = true)

    AsserWalletTheme(darkTheme = isDarkTheme) {
        val budgetViewModel: BudgetViewModel = viewModel(
            key = "local_standalone",
            factory = viewModelFactory {
                initializer {
                    val db = AsserWalletDatabase.getInstance(appContext)
                    BudgetViewModel(
                        repository = BudgetRepository(db.budgetDao()),
                        preferences = preferences,
                        secureKeyStore = secureKeyStore
                    )
                }
            }
        )

        MainBudgetShell(viewModel = budgetViewModel)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainBudgetShell(
    viewModel: BudgetViewModel
) {
    val summary by viewModel.budgetSummary.collectAsStateWithLifecycle()
    val allMonths by viewModel.allMonths.collectAsStateWithLifecycle()
    val monthsByYearMonth by viewModel.monthsByYearMonth.collectAsStateWithLifecycle()
    val selectedYear by viewModel.selectedYear.collectAsStateWithLifecycle()
    val selectedYearMonth by viewModel.selectedYearMonth.collectAsStateWithLifecycle()
    val activeMonthId by viewModel.activeMonthId.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val chatSendState by viewModel.chatSendState.collectAsStateWithLifecycle()
    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
    val localDisplayName by viewModel.localDisplayName.collectAsStateWithLifecycle()
    val localSubtitle by viewModel.localSubtitle.collectAsStateWithLifecycle()
    val localAvatarPath by viewModel.localAvatarPath.collectAsStateWithLifecycle()
    val avatarUpdatedAt by viewModel.avatarUpdatedAt.collectAsStateWithLifecycle()
    val geminiApiKey by viewModel.geminiApiKey.collectAsStateWithLifecycle()
    val geminiModel by viewModel.geminiModel.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val crashes by CrashReportManager.crashes.collectAsStateWithLifecycle()

    val hasGeminiApiKey = geminiApiKey.isNotBlank()

    var currentTab by remember { mutableStateOf(AppTab.DASHBOARD) }
    var showQuickChatSheet by remember { mutableStateOf(false) }
    var showFaultPanelSheet by remember { mutableStateOf(false) }

    val context = LocalContext.current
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
                userName = localDisplayName,
                userAvatarUrl = null,
                localAvatarPath = localAvatarPath,
                avatarUpdatedAt = avatarUpdatedAt,
                onPickAvatarUri = { uri -> viewModel.saveAvatarFromUri(context, uri) },
                onRemoveAvatar = { viewModel.removeAvatar(context) },
                summary = summary,
                allMonths = allMonths,
                monthsByYearMonth = monthsByYearMonth,
                selectedYear = selectedYear,
                selectedYearMonth = selectedYearMonth,
                isDarkTheme = isDarkTheme,
                crashCount = crashes.size,
                onOpenFaultPanel = { showFaultPanelSheet = true },
                onEditProfileClick = { currentTab = AppTab.SETTINGS },
                onToggleDarkTheme = viewModel::toggleDarkTheme,
                onSelectYear = viewModel::selectYear,
                onSelectYearMonth = viewModel::selectYearMonth,
                onSelectMonth = viewModel::selectMonth,
                onCreateEmptyForYearMonth = viewModel::createEmptyMonthForYearMonth,
                onCloneIntoYearMonth = { targetYm -> viewModel.cloneIntoYearMonth(targetYm) },
                onCloseMonthAndRollover = viewModel::closeMonthAndRollover,
                onReopenMonth = viewModel::reopenMonth,
                onCreateMonth = { title, salary, clone ->
                    if (clone) {
                        viewModel.cloneCurrentMonth(title, salary)
                    } else {
                        viewModel.createNewMonth(title, salary, null)
                    }
                },
                onBaseSalaryChange = viewModel::updateMonthlyIncome,
                onSalaryReceiptChange = viewModel::setSalaryReceipt,
                onExtraIncentivesChange = viewModel::updateExtraIncentives,
                onAddIncomeEntry = viewModel::addIncomeEntry,
                onUpdateIncomeEntry = viewModel::updateIncomeEntry,
                onIncomeEntryReceiptChange = viewModel::setIncomeEntryReceipt,
                onDeleteIncomeEntry = viewModel::deleteIncomeEntry,
                onToggleSubItemPaid = viewModel::toggleSubItemPaid,
                onSetSubItemPayment = viewModel::setSubItemPayment,
                onUpdateSubItemDueDate = viewModel::updateSubItemDueDate,
                onToggleCategoryExpanded = viewModel::toggleCategoryExpanded,
                onAddCategory = viewModel::addCategory,
                onUpdateCategory = viewModel::updateCategory,
                onDeleteCategory = viewModel::deleteCategory,
                onAddSubItem = viewModel::addSubItem,
                onUpdateSubItemAmount = viewModel::updateSubItemAmount,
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
                hasGeminiApiKey = hasGeminiApiKey,
                geminiModel = geminiModel,
                onOpenSettings = { currentTab = AppTab.SETTINGS },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )

            AppTab.SETTINGS -> SettingsScreen(
                userName = localDisplayName,
                userEmail = localSubtitle,
                localAvatarPath = localAvatarPath,
                avatarUpdatedAt = avatarUpdatedAt,
                onPickAvatarUri = { uri -> viewModel.saveAvatarFromUri(context, uri) },
                onRemoveAvatar = { viewModel.removeAvatar(context) },
                isDarkTheme = isDarkTheme,
                geminiApiKey = geminiApiKey,
                geminiModel = geminiModel,
                onSaveGeminiSettings = viewModel::saveGeminiSettings,
                onClearGeminiApiKey = viewModel::clearGeminiApiKey,
                onExportBackupJson = viewModel::exportBackupJson,
                onImportBackupJson = viewModel::importBackupJson,
                onNotifyMessage = viewModel::notifyMessage,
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
                    hasGeminiApiKey = hasGeminiApiKey,
                    onOpenSettings = {
                        showQuickChatSheet = false
                        currentTab = AppTab.SETTINGS
                    },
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
