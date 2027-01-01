package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bots.BotAiPromptBuilder
import com.example.bots.BotPermission
import com.example.data.local.InstalledBotEntity
import com.example.data.local.PeerChatEntity
import com.example.media.rememberPeykMediaLauncher
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.theme.LocalChatPalette
import com.example.ui.viewmodel.BotsHubUiState
import com.example.ui.viewmodel.InstalledBotUiItem
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotsHubScreen(
    uiState: BotsHubUiState,
    onBack: () -> Unit,
    onImportPackageUri: (Uri) -> Unit,
    onInstallSampleBot: () -> Unit,
    onShareSampleTemplate: () -> Unit,
    onShareInstalledBot: (InstalledBotEntity) -> Unit,
    onAttachBotToGroup: (chatId: String, bot: InstalledBotEntity, grantedPermissions: Set<BotPermission>) -> Unit,
    onUninstallBot: (String) -> Unit,
    onClearFeedback: () -> Unit
) {
    val palette = LocalChatPalette.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showAiCreatorSheet by remember { mutableStateOf(false) }
    var pendingDeleteBot by remember { mutableStateOf<InstalledBotEntity?>(null) }
    var pendingPickGroupBot by remember { mutableStateOf<InstalledBotUiItem?>(null) }
    var pendingPermissionsPair by remember { mutableStateOf<Pair<InstalledBotUiItem, PeerChatEntity>?>(null) }

    val packagePickerLauncher = rememberPeykMediaLauncher(
        onUriSelected = onImportPackageUri,
        onPickerUnavailable = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    )

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onClearFeedback()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("bots_hub_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = "مرکز ربات‌های گروهی پیک",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = uiState.targetGroup?.let { "انتخاب ربات برای «${it.displayName}»" }
                                    ?: "استاندارد باز و ایزوله \u200E.peykbot\u200E",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.topBarContent.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .testTag("bots_hub_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (uiState.isImporting) {
                    item {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }

                item {
                    BotStudioBar(
                        accent = palette.accent,
                        onImportFile = { packagePickerLauncher.launchDocumentPicker(arrayOf("*/*")) },
                        onInstallSample = onInstallSampleBot,
                        onOpenAiStudio = { showAiCreatorSheet = true }
                    )
                }

                item {
                    BotSandboxBanner()
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "کتابخانه ربات‌های نصب‌شده",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = palette.accent.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "${uiState.installedBots.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                if (uiState.installedBots.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 600.dp)
                                .testTag("no_custom_bots_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(BotAccentViolet.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.SmartToy,
                                        contentDescription = null,
                                        tint = BotAccentViolet,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "هنوز رباتی نصب نکرده‌اید",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "ربات نمونه را نصب کنید، فایل .peykbot وارد نمایید یا با هوش مصنوعی ربات دلخواه بسازید.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(uiState.installedBots, key = { it.entity.botId }) { item ->
                        InstalledBotCard(
                            item = item,
                            accentColor = palette.accent,
                            isAttachedToTargetGroup = item.entity.botId in uiState.attachedBotIdsInTargetGroup,
                            targetGroupName = uiState.targetGroup?.displayName,
                            onAddToGroup = {
                                val target = uiState.targetGroup
                                if (target != null) {
                                    pendingPermissionsPair = item to target
                                } else {
                                    pendingPickGroupBot = item
                                }
                            },
                            onShare = { onShareInstalledBot(item.entity) },
                            onDelete = { pendingDeleteBot = item.entity }
                        )
                    }
                }
            }
        }

        if (showAiCreatorSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showAiCreatorSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                AiBotCreatorSheetContent(
                    accent = palette.accent,
                    onAccent = palette.onAccent,
                    onCopyPrompt = { idea ->
                        clipboard.setText(AnnotatedString(BotAiPromptBuilder.buildSpecializedPrompt(idea)))
                        showAiCreatorSheet = false
                        scope.launch {
                            snackbarHostState.showSnackbar("پرامپت تخصصی ساخت ربات کپی شد!")
                        }
                    },
                    onCopyManifestTemplate = {
                        clipboard.setText(AnnotatedString(BotAiPromptBuilder.minimalManifestTemplate))
                        showAiCreatorSheet = false
                        scope.launch {
                            snackbarHostState.showSnackbar("قالب manifest.json کپی شد!")
                        }
                    },
                    onShareSampleTemplate = {
                        showAiCreatorSheet = false
                        onShareSampleTemplate()
                    },
                    onImportPackage = {
                        showAiCreatorSheet = false
                        packagePickerLauncher.launchDocumentPicker(arrayOf("*/*"))
                    }
                )
            }
        }

        pendingPickGroupBot?.let { botItem ->
            GroupPickerForBotDialog(
                botName = botItem.entity.name,
                groups = uiState.groups,
                onSelectGroup = { group ->
                    pendingPickGroupBot = null
                    pendingPermissionsPair = botItem to group
                },
                onDismiss = { pendingPickGroupBot = null }
            )
        }

        pendingPermissionsPair?.let { (botItem, group) ->
            val existingGranted = if (group.peerId == uiState.targetGroup?.peerId) {
                uiState.targetGroupPermissionsByBotId[botItem.entity.botId]
            } else null
            val initialGranted = remember(botItem.entity.botId, group.peerId, existingGranted, botItem.requestedPermissions) {
                existingGranted?.intersect(botItem.requestedPermissions.toSet())
                    ?: botItem.requestedPermissions.filter { !it.requiresAdmin }.toSet()
            }
            val isUpdating = existingGranted != null
            BotPermissionsApprovalDialog(
                botName = botItem.entity.name,
                groupName = group.displayName,
                requestedPermissions = botItem.requestedPermissions,
                initialGranted = initialGranted,
                confirmLabel = if (isUpdating) "ذخیره مجوزها" else "تایید و افزودن به گروه",
                onConfirm = { granted ->
                    onAttachBotToGroup(group.peerId, botItem.entity, granted)
                    pendingPermissionsPair = null
                },
                onDismiss = { pendingPermissionsPair = null }
            )
        }

        pendingDeleteBot?.let { targetBot ->
            AlertDialog(
                onDismissRequest = { pendingDeleteBot = null },
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = MaterialTheme.colorScheme.onSurface,
                title = { Text("حذف ربات") },
                text = { Text("آیا مطمئن هستید که می‌خواهید ربات «${targetBot.name}» را از دستگاه و تمام گروه‌ها حذف کنید؟") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onUninstallBot(targetBot.botId)
                            pendingDeleteBot = null
                        },
                        modifier = Modifier.testTag("confirm_delete_bot_button")
                    ) {
                        Text("حذف", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDeleteBot = null }) {
                        Text("انصراف")
                    }
                }
            )
        }

        PeykCenterNoticeHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}
