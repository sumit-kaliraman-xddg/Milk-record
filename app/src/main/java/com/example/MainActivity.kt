package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.auth.signOutUser
import com.example.data.MilkRepository
import com.example.export.MilkReportExporter
import com.example.ui.components.MilkTopHeader
import com.example.ui.components.UpdateAvailableBanner
import com.example.ui.components.UpdateAvailableDialog
import com.example.ui.components.openUpdateDownloadUrl
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ExportBottomSheet
import com.example.ui.screens.PaymentsScreen
import com.example.ui.screens.SettingsBottomSheet
import com.example.ui.screens.SummaryScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.theme.MilkRecordTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.AppTab
import com.example.ui.viewmodel.MilkRecordViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MilkRecordRoot()
        }
    }
}

@Composable
private fun MilkRecordRoot() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        MilkRecordTheme(themeMode = ThemeMode.DARK) {
            AuthScreen(onAuthSuccess = {})
        }
    } else {
        key(user.uid) {
            AuthenticatedMilkRecordApp(user = user)
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val AppDestinations = listOf(
    NavDestination(
        tab = AppTab.TODAY,
        labelRes = R.string.nav_today,
        selectedIcon = Icons.Rounded.Today,
        unselectedIcon = Icons.Outlined.Today,
        testTag = "nav_tab_today",
    ),
    NavDestination(
        tab = AppTab.SUMMARY,
        labelRes = R.string.nav_summary,
        selectedIcon = Icons.Rounded.Analytics,
        unselectedIcon = Icons.Outlined.Analytics,
        testTag = "nav_tab_summary",
    ),
    NavDestination(
        tab = AppTab.PAYMENTS,
        labelRes = R.string.nav_payments,
        selectedIcon = Icons.Rounded.AccountBalanceWallet,
        unselectedIcon = Icons.Outlined.AccountBalanceWallet,
        testTag = "nav_tab_payments",
    ),
)

@Composable
private fun AuthenticatedMilkRecordApp(user: FirebaseUser) {
    val uid = user.uid
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: MilkRecordViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                MilkRecordViewModel(MilkRepository(db), uid)
            }
        }
    )

    val snapshot by viewModel.uiSnapshot.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val dayDraft by viewModel.dayDraft.collectAsStateWithLifecycle()
    val paymentDraft by viewModel.paymentDraft.collectAsStateWithLifecycle()
    val availableUpdate by viewModel.availableUpdate.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(snapshot.errorMessage) {
        val err = snapshot.errorMessage
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
        }
    }

    // Flush any pending auto-save edits immediately when app goes to background or closes
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.flushAutoSave()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.flushAutoSave()
        }
    }

    // Back from secondary tabs returns to Today
    BackHandler(enabled = selectedTab != AppTab.TODAY) {
        viewModel.selectTab(AppTab.TODAY)
    }

    MilkRecordTheme(themeMode = snapshot.settings.resolvedThemeMode()) {
        val pendingUpdate = availableUpdate
        if (showUpdateDialog && pendingUpdate != null) {
            val openErrorMsg = stringResource(R.string.update_open_error)
            UpdateAvailableDialog(
                release = pendingUpdate,
                onDownloadClick = {
                    openUpdateDownloadUrl(
                        context = context,
                        url = pendingUpdate.downloadUrl,
                        onError = { viewModel.emitMessage(openErrorMsg) },
                    )
                },
                onDismiss = viewModel::dismissUpdateDialog,
            )
        }

        if (showSettingsSheet) {
            SettingsBottomSheet(
                settings = snapshot.settings,
                userEmail = user.email,
                availableUpdate = availableUpdate,
                isCheckingUpdate = isCheckingUpdate,
                onCheckForUpdates = {
                    if (availableUpdate != null) {
                        viewModel.openUpdateDialog()
                    } else {
                        viewModel.checkForUpdatesManually()
                    }
                },
                onDismiss = { showSettingsSheet = false },
                onSaveSettings = { rate, dairy, theme, overrides ->
                    viewModel.saveSettings(rate, dairy, theme, overrides)
                },
                onOpenExport = {
                    viewModel.flushAutoSave()
                    showExportSheet = true
                },
                onSignOut = {
                    signOutUser(credentialManager, scope)
                },
            )
        }

        if (showExportSheet) {
            ExportBottomSheet(
                monthLabel = snapshot.monthSummary.monthDate.formatMonthYear(),
                isExporting = isExporting,
                onDismiss = {
                    if (!isExporting) showExportSheet = false
                },
                onExportPdf = { exportScope ->
                    scope.launch {
                        isExporting = true
                        val reportData = viewModel.buildExportReportData(exportScope)
                        val result = MilkReportExporter.exportPdf(context, reportData)
                        isExporting = false
                        result.fold(
                            onSuccess = { file ->
                                showExportSheet = false
                                MilkReportExporter.shareExportedFile(
                                    context = context,
                                    file = file,
                                    mimeType = "application/pdf",
                                    chooserTitle = "Share or Save Milk Record PDF",
                                )
                            },
                            onFailure = { err ->
                                viewModel.emitMessage(err.localizedMessage ?: "Failed to create PDF")
                            }
                        )
                    }
                },
                onExportImage = { exportScope ->
                    scope.launch {
                        isExporting = true
                        val reportData = viewModel.buildExportReportData(exportScope)
                        val result = MilkReportExporter.exportImage(context, reportData)
                        isExporting = false
                        result.fold(
                            onSuccess = { file ->
                                showExportSheet = false
                                MilkReportExporter.shareExportedFile(
                                    context = context,
                                    file = file,
                                    mimeType = "image/png",
                                    chooserTitle = "Share or Save Milk Record Image",
                                )
                            },
                            onFailure = { err ->
                                viewModel.emitMessage(err.localizedMessage ?: "Failed to create image")
                            }
                        )
                    }
                },
                onExportCsv = { exportScope ->
                    scope.launch {
                        isExporting = true
                        val reportData = viewModel.buildExportReportData(exportScope)
                        val result = MilkReportExporter.exportCsv(context, reportData)
                        isExporting = false
                        result.fold(
                            onSuccess = { file ->
                                showExportSheet = false
                                MilkReportExporter.shareExportedFile(
                                    context = context,
                                    file = file,
                                    mimeType = "text/csv",
                                    chooserTitle = "Share or Save Milk Record CSV",
                                )
                            },
                            onFailure = { err ->
                                viewModel.emitMessage(err.localizedMessage ?: "Failed to create CSV")
                            }
                        )
                    }
                },
                onShareText = { exportScope ->
                    val text = viewModel.buildShareableSummary(exportScope)
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        putExtra(Intent.EXTRA_TEXT, text)
                        type = "text/plain"
                    }
                    context.startActivity(
                        Intent.createChooser(sendIntent, "Share Milk Summary")
                    )
                },
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            modifier = Modifier.navigationBarsPadding(),
                        ) {
                            AppDestinations.forEach { dest ->
                                val selected = selectedTab == dest.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.testTag(dest.testTag),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding(),
                        ) {
                            AppDestinations.forEach { dest ->
                                val selected = selectedTab == dest.tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(dest.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    modifier = Modifier.testTag(dest.testTag),
                                )
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            MilkTopHeader(
                                dairyName = snapshot.settings.dairyName,
                                isSyncing = snapshot.isLoading || dayDraft.isSaving || paymentDraft.isSubmitting,
                                onSettingsClick = { showSettingsSheet = true },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            AnimatedVisibility(
                                visible = availableUpdate != null && !showUpdateDialog,
                                enter = expandVertically(),
                                exit = shrinkVertically(),
                            ) {
                                availableUpdate?.let { release ->
                                    UpdateAvailableBanner(
                                        release = release,
                                        onClick = viewModel::openUpdateDialog,
                                    )
                                }
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                Crossfade(
                                    targetState = selectedTab,
                                    label = "tab_crossfade",
                                ) { tab ->
                                    when (tab) {
                                        AppTab.TODAY -> {
                                            val dateKey = dayDraft.date.toIsoKey()
                                            TodayScreen(
                                                draft = dayDraft,
                                                rateMultiplier = snapshot.settings.rateForDate(dateKey),
                                                isCustomRateForDate = snapshot.settings.hasCustomRateForDate(dateKey),
                                                recentRecords = snapshot.recentRecords,
                                                onPrevDay = { viewModel.shiftDate(-1) },
                                                onNextDay = { viewModel.shiftDate(1) },
                                                onSelectDate = { viewModel.selectDate(it) },
                                                onUpdateMorningRow = viewModel::updateMorningRow,
                                                onAddMorningRow = viewModel::addMorningRow,
                                                onRemoveMorningRow = viewModel::removeMorningRow,
                                                onUpdateEveningRow = viewModel::updateEveningRow,
                                                onAddEveningRow = viewModel::addEveningRow,
                                                onRemoveEveningRow = viewModel::removeEveningRow,
                                                onSaveDay = viewModel::saveCurrentDay,
                                                onClearDay = viewModel::clearCurrentDay,
                                                onRateBadgeClick = { showSettingsSheet = true },
                                            )
                                        }

                                        AppTab.SUMMARY -> SummaryScreen(
                                            summary = snapshot.monthSummary,
                                            onPrevMonth = { viewModel.shiftMonth(-1) },
                                            onNextMonth = { viewModel.shiftMonth(1) },
                                            onShareSummary = {
                                                viewModel.flushAutoSave()
                                                showExportSheet = true
                                            },
                                            onOpenDay = { date ->
                                                viewModel.selectDate(date, switchToTodayTab = true)
                                            },
                                        )

                                        AppTab.PAYMENTS -> PaymentsScreen(
                                            totalEarned = snapshot.totalEarnedAllTime,
                                            totalReceived = snapshot.totalReceivedAllTime,
                                            balanceDue = snapshot.balanceDue,
                                            payments = snapshot.allPayments,
                                            draft = paymentDraft,
                                            onUpdateDate = viewModel::updatePaymentDate,
                                            onUpdateAmount = viewModel::updatePaymentAmount,
                                            onUpdateMode = viewModel::updatePaymentMode,
                                            onUpdateNote = viewModel::updatePaymentNote,
                                            onSubmitPayment = viewModel::submitPayment,
                                            onDeletePayment = viewModel::deletePayment,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
