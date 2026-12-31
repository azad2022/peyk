package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.local.InstalledPluginEntity
import com.example.media.rememberPeykMediaLauncher
import com.example.plugins.PeykPluginConstants
import com.example.plugins.PluginCapability
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.rememberPluginsHubSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import com.example.ui.viewmodel.PluginsHubUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsHubScreen(
    uiState: PluginsHubUiState,
    incomingPackageUri: Uri?,
    onConsumeIncomingPackageUri: () -> Unit,
    onBack: () -> Unit,
    onInspectPackageUri: (Uri) -> Unit,
    onConfirmPendingInstall: (Set<PluginCapability>) -> Unit,
    onDismissPendingPreview: () -> Unit,
    onLaunchPlugin: (String) -> Unit,
    onLaunchPluginSession: (pluginId: String, chatId: String, sessionId: String) -> Unit = { pid, _, _ -> onLaunchPlugin(pid) },
    onTogglePluginEnabled: (pluginId: String, enabled: Boolean) -> Unit = { _, _ -> },
    onToggleCapabilityPermission: (InstalledPluginEntity, PluginCapability, Boolean) -> Unit = { _, _, _ -> },
    onClearErrorLogs: () -> Unit = {},
    onUninstallPlugin: (pluginId: String, deletePrivateData: Boolean) -> Unit,
    onSharePlugin: (InstalledPluginEntity) -> Unit,
    onShareStarterTemplate: () -> Unit,
    onEnsureOfficialPlugin: () -> Unit,
    onRefreshMetrics: () -> Unit = {},
    onClearFeedback: () -> Unit,
    completedSpotlightSections: Set<String> = emptySet(),
    isPreferencesHydrated: Boolean = false,
    onCompleteSpotlightSection: (String) -> Unit = {}
) {
    val palette = LocalChatPalette.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestRefreshMetrics by rememberUpdatedState(onRefreshMetrics)

    // Store pluginId instead of snapshot so open dialogs stay live when metrics refresh
    var infoDialogPluginId by remember { mutableStateOf<String?>(null) }
    var uninstallDialogPluginId by remember { mutableStateOf<String?>(null) }
    var showDevGuideDialog by remember { mutableStateOf(false) }
    var showAiPromptDialog by remember { mutableStateOf(false) }
    var selectedHubTab by remember { mutableStateOf(0) } // 0=plugins, 1=sessions, 2=logs
    var spotlightRestartTrigger by remember { mutableLongStateOf(0L) }

    val listState = rememberLazyListState()
    val scrollToItem: suspend (Int) -> Unit = remember(listState) {
        { logicalIndex ->
            if (selectedHubTab != 0) {
                selectedHubTab = 0
                androidx.compose.runtime.withFrameNanos { }
                androidx.compose.runtime.withFrameNanos { }
            }
            listState.animateScrollToItem(logicalIndex)
        }
    }
    val spotlightSteps = rememberPluginsHubSpotlightSteps(onScrollToItem = scrollToItem)
    val spotlightState = rememberSpotlightTourState(
        steps = spotlightSteps,
        onPersistCompleted = { onCompleteSpotlightSection(PeykSpotlightSections.PLUGINS_HUB) }
    )
    SectionSpotlightAutoLauncher(
        sectionId = PeykSpotlightSections.PLUGINS_HUB,
        spotlightState = spotlightState,
        completedSections = completedSpotlightSections,
        isPreferencesHydrated = isPreferencesHydrated,
        suspendAutoStart = showDevGuideDialog || showAiPromptDialog || uiState.pendingPreview != null ||
            infoDialogPluginId != null || uninstallDialogPluginId != null,
        restartTrigger = spotlightRestartTrigger
    )

    val infoDialogItem = remember(infoDialogPluginId, uiState.plugins) {
        infoDialogPluginId?.let { id -> uiState.plugins.firstOrNull { it.entity.pluginId == id } }
    }
    val uninstallDialogItem = remember(uninstallDialogPluginId, uiState.plugins) {
        uninstallDialogPluginId?.let { id -> uiState.plugins.firstOrNull { it.entity.pluginId == id } }
    }

    val packagePickerLauncher = rememberPeykMediaLauncher(
        onUriSelected = onInspectPackageUri,
        onPickerUnavailable = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    )

    // Refresh storage metrics when returning from PluginRuntimeScreen
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                latestRefreshMetrics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(incomingPackageUri) {
        if (incomingPackageUri != null) {
            onInspectPackageUri(incomingPackageUri)
            onConsumeIncomingPackageUri()
        }
    }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onClearFeedback()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .spotlightOverlayRoot(spotlightState)
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.topBarContainer,
                        titleContentColor = palette.topBarContent,
                        navigationIconContentColor = palette.topBarContent,
                        actionIconContentColor = palette.topBarContent
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("plugins_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "بازگشت"
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = "افزونه‌ها",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "موتور افزونه‌های پیک (API v${toPersianDigits(PeykPluginConstants.PEYK_PLUGIN_API_VERSION.toString())})",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.topBarContent.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                selectedHubTab = 0
                                spotlightRestartTrigger++
                            },
                            modifier = Modifier
                                .spotlightTarget(spotlightState, "plugins_spotlight_button")
                                .testTag("plugins_spotlight_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.TipsAndUpdates,
                                contentDescription = stringResource(R.string.spotlight_button_cd)
                            )
                        }
                        IconButton(
                            onClick = { showDevGuideDialog = true },
                            modifier = Modifier
                                .spotlightTarget(spotlightState, "plugins_dev_guide_button")
                                .testTag("plugins_dev_guide_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = "راهنمای استاندارد افزونه"
                            )
                        }
                    }
                )
            },
            floatingActionButton = {
                if (uiState.plugins.isNotEmpty()) {
                    FloatingActionButton(
                        onClick = {
                            if (!uiState.isBusy) {
                                packagePickerLauncher.launchDocumentPicker(arrayOf("*/*"))
                            }
                        },
                        containerColor = palette.accent,
                        contentColor = palette.onAccent,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .testTag("plugins_install_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "نصب افزونه جدید"
                        )
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (uiState.isBusy) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = palette.accent
                    )
                }

                PluginsHubTabsRow(
                    uiState = uiState,
                    selectedHubTab = selectedHubTab,
                    onSelectTab = { selectedHubTab = it },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                when (selectedHubTab) {
                    1 -> PluginsSessionsTabList(
                        uiState = uiState,
                        onLaunchPluginSession = onLaunchPluginSession,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    2 -> PluginsErrorLogsTabList(
                        uiState = uiState,
                        onClearErrorLogs = onClearErrorLogs,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 680.dp)
                            .align(Alignment.CenterHorizontally),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "install_action_card") {
                            PluginInstallActionCard(
                                isBusy = uiState.isBusy,
                                spotlightState = spotlightState,
                                onPickPackage = { packagePickerLauncher.launchDocumentPicker(arrayOf("*/*")) },
                                onOpenDevGuide = { showDevGuideDialog = true },
                                onOpenAiPrompt = { showAiPromptDialog = true }
                            )
                        }

                        item(key = "section_header") {
                            Text(
                                text = "افزونه‌های نصب‌شده (${toPersianDigits(uiState.plugins.size.toString())})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .spotlightTarget(spotlightState, "plugins_list_section")
                                    .padding(top = 4.dp, start = 4.dp)
                            )
                        }

                        if (uiState.plugins.isEmpty()) {
                            item(key = "empty_plugins") {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Extension,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(40.dp)
                                        )
                                        Text(
                                            text = "هنوز افزونه‌ای نصب نشده است",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        OutlinedButton(
                                            onClick = onEnsureOfficialPlugin,
                                            enabled = !uiState.isBusy,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("plugins_restore_official_button")
                                        ) {
                                            Text(
                                                text = "نصب / بازیابی افزونه‌های رسمی پیک",
                                                textAlign = TextAlign.Center,
                                                maxLines = 2
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            items(uiState.plugins, key = { it.entity.pluginId }) { item ->
                                InstalledPluginCard(
                                    item = item,
                                    isBusy = uiState.isBusy,
                                    onToggleEnabled = { enabled -> onTogglePluginEnabled(item.entity.pluginId, enabled) },
                                    onLaunch = { onLaunchPlugin(item.entity.pluginId) },
                                    onInfo = { infoDialogPluginId = item.entity.pluginId },
                                    onShare = { onSharePlugin(item.entity) },
                                    onUninstall = { uninstallDialogPluginId = item.entity.pluginId }
                                )
                            }
                        }

                        item(key = "bottom_spacer") {
                            Spacer(modifier = Modifier.height(80.dp))
                        }
                    }
                }
            }
        }

        PeykCenterNoticeHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.Center)
        )

        SpotlightTourOverlay(state = spotlightState)
    }

    uiState.pendingPreview?.let { preview ->
        val existingGranted = remember(preview.validated.manifest.pluginId, uiState.plugins) {
            uiState.plugins.firstOrNull { it.entity.pluginId == preview.validated.manifest.pluginId }?.effectiveCapabilities
        }
        PendingPluginInstallDialog(
            preview = preview,
            existingGrantedCapabilities = existingGranted,
            isBusy = uiState.isBusy,
            onConfirm = onConfirmPendingInstall,
            onDismiss = onDismissPendingPreview
        )
    }

    infoDialogItem?.let { item ->
        PluginInfoPermissionsDialog(
            item = item,
            onToggleCapability = { cap, allow ->
                onToggleCapabilityPermission(item.entity, cap, allow)
            },
            onDismiss = { infoDialogPluginId = null }
        )
    }

    uninstallDialogItem?.let { item ->
        UninstallPluginDialog(
            item = item,
            onDismiss = { uninstallDialogPluginId = null },
            onConfirm = { deleteData ->
                uninstallDialogPluginId = null
                onUninstallPlugin(item.entity.pluginId, deleteData)
            }
        )
    }

    if (showDevGuideDialog) {
        PluginDeveloperGuideDialog(
            onOpenAiPrompt = {
                showDevGuideDialog = false
                showAiPromptDialog = true
            },
            onShareTemplate = {
                showDevGuideDialog = false
                onShareStarterTemplate()
            },
            onDismiss = { showDevGuideDialog = false }
        )
    }

    if (showAiPromptDialog) {
        PluginAiPromptDialog(
            onPromptCopied = {
                scope.launch {
                    snackbarHostState.showSnackbar("پرامپت تخصصی ساخت افزونه کپی شد!")
                }
            },
            onShareTemplate = {
                showAiPromptDialog = false
                onShareStarterTemplate()
            },
            onDismiss = { showAiPromptDialog = false }
        )
    }
}
