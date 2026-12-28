package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.media.rememberPeykMediaLauncher
import com.example.plugins.PendingPluginPreview
import com.example.plugins.PeykPluginConstants
import com.example.plugins.PluginPermissionManager
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.rememberPluginsHubSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.WarningContainerDark
import com.example.ui.theme.WarningContainerLight
import com.example.ui.theme.WarningContentDark
import com.example.ui.theme.WarningContentLight
import com.example.ui.viewmodel.PluginUiItem
import com.example.ui.viewmodel.PluginsHubUiState
import kotlinx.coroutines.launch
import java.io.File

private fun formatPluginStorageSizeFa(bytes: Long): String {
    if (bytes <= 0L) return "۰ کیلوبایت"
    if (bytes < 1024L) return "کمتر از ۱ کیلوبایت"
    val kb = bytes / 1024L
    return if (kb < 1024L) {
        "حدود ${toPersianDigits(kb.toString())} کیلوبایت"
    } else {
        val mbTenths = (bytes * 10L) / (1024L * 1024L)
        val whole = mbTenths / 10L
        val frac = mbTenths % 10L
        "حدود ${toPersianDigits("$whole.$frac")} مگابایت"
    }
}

private fun toPersianDigits(input: String): String =
    buildString(input.length) {
        for (ch in input) {
            if (ch in '0'..'9') append(('۰'.code + (ch - '0')).toChar())
            else append(ch)
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginsHubScreen(
    uiState: PluginsHubUiState,
    incomingPackageUri: Uri?,
    onConsumeIncomingPackageUri: () -> Unit,
    onBack: () -> Unit,
    onInspectPackageUri: (Uri) -> Unit,
    onConfirmPendingInstall: (Set<com.example.plugins.PluginCapability>) -> Unit,
    onDismissPendingPreview: () -> Unit,
    onLaunchPlugin: (String) -> Unit,
    onLaunchPluginSession: (pluginId: String, chatId: String, sessionId: String) -> Unit = { pid, _, _ -> onLaunchPlugin(pid) },
    onTogglePluginEnabled: (pluginId: String, enabled: Boolean) -> Unit = { _, _ -> },
    onToggleCapabilityPermission: (com.example.data.local.InstalledPluginEntity, com.example.plugins.PluginCapability, Boolean) -> Unit = { _, _, _ -> },
    onClearErrorLogs: () -> Unit = {},
    onUninstallPlugin: (pluginId: String, deletePrivateData: Boolean) -> Unit,
    onSharePlugin: (com.example.data.local.InstalledPluginEntity) -> Unit,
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
        { logicalIndex -> listState.animateScrollToItem(logicalIndex) }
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
                            onClick = { spotlightRestartTrigger++ },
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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val tabs = listOf(
                        "افزونه‌ها (${toPersianDigits(uiState.plugins.size.toString())})",
                        "جلسات (${toPersianDigits(uiState.activeSessions.size.toString())})",
                        "خطاها (${toPersianDigits(uiState.errorLogs.size.toString())})"
                    )
                    tabs.forEachIndexed { idx, label ->
                        val active = selectedHubTab == idx
                        Surface(
                            onClick = { selectedHubTab = idx },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) palette.accent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("plugins_hub_tab_$idx")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) palette.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (selectedHubTab == 1) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 680.dp)
                            .align(Alignment.CenterHorizontally),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (uiState.activeSessions.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "در حال حاضر هیچ جلسه مشارکتی فعالی وجود ندارد.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(20.dp)
                                    )
                                }
                            }
                        } else {
                            items(uiState.activeSessions, key = { it.sessionId }) { session ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(session.title.ifBlank { session.pluginId }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "میزبان: ${session.hostName} • نسخه وضعیت ${toPersianDigits(session.stateVersion.toString())}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        val isPluginInstalled = uiState.plugins.any { it.entity.pluginId == session.pluginId }
                                        Button(
                                            onClick = { onLaunchPluginSession(session.pluginId, session.chatId, session.sessionId) },
                                            enabled = isPluginInstalled,
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(if (isPluginInstalled) "ورود" else "نصب نیست", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (selectedHubTab == 2) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 680.dp)
                            .align(Alignment.CenterHorizontally),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (uiState.errorLogs.isNotEmpty()) {
                            item {
                                OutlinedButton(
                                    onClick = onClearErrorLogs,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("پاک‌سازی همه خطاها")
                                }
                            }
                        }
                        if (uiState.errorLogs.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "هیچ خطایی ثبت نشده است.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(20.dp)
                                    )
                                }
                            }
                        } else {
                            items(uiState.errorLogs, key = { it.id }) { log ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            text = "${log.pluginId} • ${log.stage} (${log.code})",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        Text(text = log.message, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                } else LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .align(Alignment.CenterHorizontally),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "install_action_card") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = palette.accent.copy(alpha = if (palette.isDark) 0.14f else 0.08f),
                            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Extension,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "نصب بسته افزونه (.peykplugin)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "افزونه‌ها در فضای ایزوله، آفلاین و بدون نیاز به اینترنت اجرا می‌شوند.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                    val stackButtons = maxWidth < 290.dp
                                    if (stackButtons) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { packagePickerLauncher.launchDocumentPicker(arrayOf("*/*")) },
                                                enabled = !uiState.isBusy,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.accent,
                                                    contentColor = palette.onAccent
                                                ),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .spotlightTarget(spotlightState, "plugins_install_button")
                                                    .testTag("plugins_install_button")
                                            ) {
                                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "نصب افزونه",
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { showDevGuideDialog = true },
                                                enabled = !uiState.isBusy,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("plugins_template_guide_button")
                                            ) {
                                                Text(
                                                    text = "راهنما و قالب",
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { packagePickerLauncher.launchDocumentPicker(arrayOf("*/*")) },
                                                enabled = !uiState.isBusy,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = palette.accent,
                                                    contentColor = palette.onAccent
                                                ),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .spotlightTarget(spotlightState, "plugins_install_button")
                                                    .testTag("plugins_install_button")
                                            ) {
                                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = "نصب افزونه",
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { showDevGuideDialog = true },
                                                enabled = !uiState.isBusy,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("plugins_template_guide_button")
                                            ) {
                                                Text(
                                                    text = "راهنما و قالب",
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = { showAiPromptDialog = true },
                                    enabled = !uiState.isBusy,
                                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .spotlightTarget(spotlightState, "plugins_ai_prompt_button")
                                        .testTag("plugins_ai_prompt_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "ساخت افزونه با هوش مصنوعی",
                                        color = palette.accent,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        softWrap = true,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstalledPluginCard(
    item: PluginUiItem,
    isBusy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onLaunch: () -> Unit,
    onInfo: () -> Unit,
    onShare: () -> Unit,
    onUninstall: () -> Unit
) {
    val palette = LocalChatPalette.current
    val plugin = item.entity
    val iconFile = remember(plugin.iconPath) {
        plugin.iconPath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
    }
    val cautionBg = if (palette.isDark) WarningContainerDark else WarningContainerLight
    val cautionFg = if (palette.isDark) WarningContentDark else WarningContentLight

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("plugin_card_${plugin.pluginId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (iconFile != null) {
                    AsyncImage(
                        model = iconFile,
                        contentDescription = plugin.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Extension,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = plugin.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (plugin.isOfficial) {
                            Icon(
                                imageVector = Icons.Filled.Verified,
                                contentDescription = "افزونه رسمی پیک",
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        text = "نسخه ${toPersianDigits(plugin.version)} • ${plugin.author}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        modifier = Modifier.padding(top = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val trustTier = com.example.plugins.PluginTrustTier.fromId(plugin.trustTier)
                        val badgeBg = when (trustTier) {
                            com.example.plugins.PluginTrustTier.OFFICIAL -> palette.accent.copy(alpha = 0.14f)
                            com.example.plugins.PluginTrustTier.SIGNED -> MaterialTheme.colorScheme.secondaryContainer
                            com.example.plugins.PluginTrustTier.UNVERIFIED -> cautionBg
                        }
                        val badgeFg = when (trustTier) {
                            com.example.plugins.PluginTrustTier.OFFICIAL -> palette.accent
                            com.example.plugins.PluginTrustTier.SIGNED -> MaterialTheme.colorScheme.onSecondaryContainer
                            com.example.plugins.PluginTrustTier.UNVERIFIED -> cautionFg
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = badgeBg
                        ) {
                            Text(
                                text = trustTier.titleFa,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (item.activeRoomCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = palette.accent.copy(alpha = 0.10f)
                            ) {
                                Text(
                                    text = "${toPersianDigits(item.activeRoomCount.toString())} گفتگو",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (item.storageRecordCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = "${toPersianDigits(item.storageRecordCount.toString())} رکورد",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                androidx.compose.material3.Switch(
                    checked = plugin.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("plugin_enable_switch_${plugin.pluginId}")
                )
            }

            if (plugin.description.isNotBlank()) {
                Text(
                    text = plugin.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = onLaunch,
                    enabled = !isBusy && plugin.isEnabled,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("plugin_launch_${plugin.pluginId}")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("اجرا", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(
                    onClick = onInfo,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("plugin_info_${plugin.pluginId}")
                ) {
                    Icon(Icons.Filled.Info, contentDescription = "اطلاعات و مجوزها")
                }
                IconButton(
                    onClick = onShare,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("plugin_share_${plugin.pluginId}")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "اشتراک‌گذاری و خروجی بسته")
                }
                IconButton(
                    onClick = onUninstall,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("plugin_uninstall_${plugin.pluginId}")
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "حذف افزونه",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingPluginInstallDialog(
    preview: PendingPluginPreview,
    existingGrantedCapabilities: Set<com.example.plugins.PluginCapability>?,
    isBusy: Boolean,
    onConfirm: (Set<com.example.plugins.PluginCapability>) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalChatPalette.current
    val cautionBg = if (palette.isDark) WarningContainerDark else WarningContainerLight
    val cautionFg = if (palette.isDark) WarningContentDark else WarningContentLight
    val manifest = preview.validated.manifest
    val trustEval = preview.trustEvaluation
    val isOfficial = trustEval.tier == com.example.plugins.PluginTrustTier.OFFICIAL
    val isSigned = trustEval.tier == com.example.plugins.PluginTrustTier.SIGNED
    val requestedCaps = preview.validated.grantedCapabilities

    // Fresh installs start with only non-sensitive permissions checked; upgrades keep prior grants only
    var selectedCaps by remember(preview.validated.checksumSha256, preview.isUpdate, existingGrantedCapabilities) {
        val initial = when {
            isOfficial -> requestedCaps.toSet()
            preview.isUpdate && existingGrantedCapabilities != null ->
                existingGrantedCapabilities.intersect(requestedCaps.toSet())
            else -> PluginPermissionManager.defaultSuggestedCapabilities(requestedCaps)
        }
        mutableStateOf(initial)
    }
    var acknowledgedKeyChange by remember(preview.validated.checksumSha256, preview.isPublisherKeyChanged) {
        mutableStateOf(!preview.isPublisherKeyChanged)
    }

    val trustBg = when {
        isOfficial -> palette.accent.copy(alpha = 0.14f)
        isSigned -> MaterialTheme.colorScheme.secondaryContainer
        else -> cautionBg
    }
    val trustFg = when {
        isOfficial -> palette.accent
        isSigned -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> cautionFg
    }
    val trustIcon = when {
        isOfficial -> Icons.Filled.Verified
        isSigned -> Icons.Filled.Info
        else -> Icons.Filled.WarningAmber
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = trustIcon,
                contentDescription = null,
                tint = trustFg
            )
        },
        title = {
            Text(
                text = if (preview.isUpdate) "به‌روزرسانی افزونه" else "نصب افزونه جدید",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${manifest.name} (نسخه ${toPersianDigits(manifest.version)})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                LtrMetaLine(label = "شناسه", value = manifest.pluginId)
                Text(
                    text = "نویسنده: ${manifest.author}",
                    style = MaterialTheme.typography.bodySmall
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = trustBg
                ) {
                    Text(
                        text = "سطح اعتماد: ${trustEval.tier.titleFa}" +
                            (trustEval.publisherName?.let { " • $it" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = trustFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                if (preview.isUpdate && preview.existingVersion != null) {
                    Text(
                        text = "نسخه قبلی: ${toPersianDigits(preview.existingVersion)} — اطلاعات ذخیره‌شده قبلی این افزونه حفظ خواهد شد.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.accent
                    )
                }
                if (preview.isPublisherKeyChanged) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "توجه مهم: کلید امضای توسعه‌دهنده نسبت به نسخه نصب‌شده تغییر کرده است. فقط در صورتی که به منبع این بسته اطمینان کامل دارید به‌روزرسانی کنید.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .toggleable(
                                        value = acknowledgedKeyChange,
                                        role = Role.Checkbox,
                                        onValueChange = { acknowledgedKeyChange = it }
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = acknowledgedKeyChange,
                                    onCheckedChange = null,
                                    modifier = Modifier.testTag("plugin_ack_key_change_checkbox")
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "تغییر کلید امضا را بررسی کردم و می‌پذیرم",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
                if (trustEval.tier == com.example.plugins.PluginTrustTier.UNVERIFIED) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cautionBg
                    ) {
                        Text(
                            text = "هشدار امنیتی: این بسته بدون امضای دیجیتال معتبر است. فقط از منابع مورداعتماد نصب کنید. این افزونه بدون اینترنت و در محیط ایزوله اجرا می‌شود.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cautionFg,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else if (isSigned) {
                    Text(
                        text = trustEval.reasonFa,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "انتخاب مجوزهای اعطاشده:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                if (requestedCaps.isEmpty()) {
                    Text("هیچ مجوز خاصی درخواست نشده است.", style = MaterialTheme.typography.bodySmall)
                } else {
                    requestedCaps.forEach { cap ->
                        val checked = cap in selectedCaps
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = { allow ->
                                        selectedCaps = if (allow) selectedCaps + cap else selectedCaps - cap
                                    }
                                )
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cap.titleFa + if (cap.isSensitive) " (حساس)" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (cap.isSensitive) cautionFg else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = cap.descriptionFa,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                LtrMetaLine(
                    label = "SHA-256",
                    value = preview.validated.checksumSha256.take(24) + "...",
                    monospace = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedCaps) },
                enabled = !isBusy && acknowledgedKeyChange,
                modifier = Modifier.testTag("plugin_confirm_install_button")
            ) {
                Text(if (preview.isUpdate) "به‌روزرسانی" else "تأیید و نصب")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("انصراف")
            }
        }
    )
}

@Composable
private fun PluginInfoPermissionsDialog(
    item: PluginUiItem,
    onToggleCapability: (com.example.plugins.PluginCapability, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val plugin = item.entity
    val declaredCaps = PluginPermissionManager.parseGrantedCsv(plugin.capabilitiesCsv)
    val effectiveCaps = item.effectiveCapabilities ?: declaredCaps
    val trustTier = com.example.plugins.PluginTrustTier.fromId(plugin.trustTier)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = plugin.name,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = plugin.description.ifBlank { "بدون توضیحات." },
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(2.dp))
                LtrMetaLine(label = "شناسه", value = plugin.pluginId, monospace = true)
                LtrMetaLine(label = "نسخه", value = plugin.version)
                Text(
                    text = "نویسنده: ${plugin.author}\n" +
                        "حداقل API پیک: ${toPersianDigits(plugin.minPeykApiVersion.toString())} • SDK: ${toPersianDigits(plugin.sdkVersion.toString())}\n" +
                        "محیط اجرا: ${plugin.runtime} (کاملاً آفلاین)\n" +
                        "وضعیت اعتماد: ${trustTier.titleFa}\n" +
                        "داده ذخیره‌شده: ${toPersianDigits(item.storageRecordCount.toString())} رکورد (${formatPluginStorageSizeFa(item.storageSizeBytes)})",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "مدیریت و لغو مجوزها:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                if (declaredCaps.isEmpty()) {
                    Text("هیچ مجوزی درخواست نشده است.", style = MaterialTheme.typography.bodySmall)
                } else {
                    declaredCaps.forEach { cap ->
                        val granted = cap in effectiveCaps
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = granted,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggleCapability(cap, it) }
                                )
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = granted,
                                onCheckedChange = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cap.titleFa, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text(cap.descriptionFa, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "SHA-256:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = plugin.checksumSha256,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("بستن")
            }
        }
    )
}

@Composable
private fun LtrMetaLine(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodySmall
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

@Composable
private fun UninstallPluginDialog(
    item: PluginUiItem,
    onDismiss: () -> Unit,
    onConfirm: (deletePrivateData: Boolean) -> Unit
) {
    var deleteData by remember(item.entity.pluginId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "حذف افزونه «${item.entity.name}»",
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (item.storageRecordCount > 0) {
                        "این افزونه دارای ${toPersianDigits(item.storageRecordCount.toString())} رکورد داده اختصاصی (${formatPluginStorageSizeFa(item.storageSizeBytes)}) در دستگاه است."
                    } else {
                        "این افزونه داده ذخیره‌شده‌ای ندارد."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (item.storageRecordCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .toggleable(
                                value = deleteData,
                                role = Role.Checkbox,
                                onValueChange = { deleteData = it }
                            )
                            .padding(horizontal = 4.dp)
                    ) {
                        Checkbox(
                            checked = deleteData,
                            onCheckedChange = null,
                            modifier = Modifier.testTag("plugin_uninstall_delete_data_checkbox")
                        )
                        Text(
                            text = "حذف کامل داده‌های اختصاصی افزونه (غیرقابل بازگشت)",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(deleteData) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("plugin_confirm_uninstall_button")
            ) {
                Text("حذف")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("انصراف")
            }
        }
    )
}


