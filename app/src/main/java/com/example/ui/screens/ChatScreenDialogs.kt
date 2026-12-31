package com.example.ui.screens

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.data.local.ChatType
import com.example.data.local.InstalledPluginEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.MessageType
import com.example.media.PeykFileFilters
import com.example.media.PeykMediaLauncher
import com.example.ui.components.ApkPickerBottomSheet
import com.example.ui.components.AttachmentBottomSheet
import com.example.ui.components.ChatPluginToolsSheet
import com.example.ui.components.CreatePollDialog
import com.example.ui.components.ForwardTargetSheet
import com.example.ui.components.MessageActionsBottomSheet
import com.example.ui.viewmodel.ChatUiState
import com.example.ui.viewmodel.ChatViewModel

@Composable
internal fun ChatOverlaySheetsAndDialogs(
    uiState: ChatUiState,
    viewModel: ChatViewModel,
    clipboard: ClipboardManager,
    chatMediaLauncher: PeykMediaLauncher,
    installedPlugins: List<InstalledPluginEntity>,
    enabledPluginIdsInChat: Set<String>,
    showAttachSheet: Boolean,
    showApkPickerSheet: Boolean,
    showPollDialog: Boolean,
    showClearHistoryDialog: Boolean,
    showPluginToolsSheet: Boolean,
    forwardTargetMessage: MessageEntity?,
    actionTargetMessage: MessageEntity?,
    onSetPendingForcedMediaType: (MessageType?) -> Unit,
    onDismissAttachSheet: () -> Unit,
    onShowApkPickerSheet: () -> Unit,
    onDismissApkPickerSheet: () -> Unit,
    onShowPollDialog: () -> Unit,
    onDismissPollDialog: () -> Unit,
    onDismissClearHistory: () -> Unit,
    onDismissPluginTools: () -> Unit,
    onSetForwardTarget: (MessageEntity?) -> Unit,
    onSetActionTarget: (MessageEntity?) -> Unit,
    onLaunchCameraCapture: (Boolean) -> Unit,
    onForwardedFeedback: (String) -> Unit,
    onTogglePluginInChat: (pluginId: String, enabled: Boolean) -> Unit,
    onLaunchPlugin: (pluginId: String, chatId: String?, sessionId: String?, cardActionId: String?) -> Unit,
    onOpenPluginsHub: () -> Unit
) {
    if (showAttachSheet) {
        AttachmentBottomSheet(
            onDismiss = onDismissAttachSheet,
            onPickGallery = {
                onSetPendingForcedMediaType(null)
                chatMediaLauncher.launchImageAndVideoPicker()
            },
            onPickFile = {
                onSetPendingForcedMediaType(MessageType.FILE)
                chatMediaLauncher.launchDocumentPicker(PeykFileFilters.ALL_FILES_MIME_TYPES)
            },
            onPickZip = {
                onSetPendingForcedMediaType(MessageType.FILE)
                chatMediaLauncher.launchDocumentPicker(PeykFileFilters.ZIP_MIME_TYPES)
            },
            onPickApk = {
                viewModel.loadInstalledApps()
                onShowApkPickerSheet()
            },
            onOpenCamera = { onLaunchCameraCapture(false) },
            onCaptureVideo = { onLaunchCameraCapture(true) },
            onPickAudio = {
                onSetPendingForcedMediaType(MessageType.FILE)
                chatMediaLauncher.launchDocumentPicker(arrayOf("audio/*"), fallbackMime = "audio/*")
            },
            showPollOption = uiState.isGroupOrChannel || uiState.isSavedMessages,
            onCreatePoll = onShowPollDialog
        )
    }

    if (showApkPickerSheet) {
        ApkPickerBottomSheet(
            apps = uiState.installedApps,
            isLoading = uiState.isLoadingInstalledApps,
            onDismiss = onDismissApkPickerSheet,
            onRefreshApps = { viewModel.loadInstalledApps(forceRefresh = true) },
            onPickApkFromStorage = {
                onSetPendingForcedMediaType(MessageType.FILE)
                chatMediaLauncher.launchDocumentPicker(PeykFileFilters.APK_MIME_TYPES)
            },
            onSelectInstalledApp = { app -> viewModel.sendInstalledApp(app) }
        )
    }

    if (showPollDialog) {
        CreatePollDialog(
            onDismiss = onDismissPollDialog,
            onCreatePoll = { question, options, allowMultiple ->
                viewModel.sendPoll(question, options, allowMultiple)
            }
        )
    }

    forwardTargetMessage?.let { msgToForward ->
        ForwardTargetSheet(
            chats = uiState.allChats,
            onDismiss = { onSetForwardTarget(null) },
            onSelectChat = { targetChat ->
                viewModel.forwardMessageToChat(msgToForward, targetChat)
                onForwardedFeedback("پیام به ${targetChat.displayName} هدایت شد")
            }
        )
    }

    actionTargetMessage?.let { target ->
        MessageActionsBottomSheet(
            message = target,
            isOutgoing = target.senderId == "me",
            onDismiss = { onSetActionTarget(null) },
            onReact = { emoji -> viewModel.toggleReaction(target, emoji) },
            onReply = { viewModel.setReplyingTo(target) },
            onForward = { onSetForwardTarget(target) },
            onCopy = { clipboard.setText(AnnotatedString(target.content)) },
            onPin = { viewModel.togglePin(target) },
            onEdit = { viewModel.setEditingMessage(target) },
            onShareFile = { viewModel.shareFile(target) },
            onDelete = { viewModel.deleteMessage(target) }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = onDismissClearHistory,
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("پاک کردن تاریخچه چت") },
            text = { Text("تمام پیام‌های این گفتگو از حافظه گوشی پاک خواهد شد. آیا ادامه می‌دهید؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearHistory()
                        onDismissClearHistory()
                    }
                ) {
                    Text("پاک کردن", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissClearHistory) {
                    Text("انصراف")
                }
            }
        )
    }

    if (showPluginToolsSheet) {
        val isRoom = uiState.isChannel || uiState.chat?.chatType == ChatType.GROUP
        val canManage = if (isRoom) {
            uiState.chat?.myRole == MemberRole.OWNER ||
                uiState.chat?.myRole == MemberRole.ADMIN
        } else true
        ChatPluginToolsSheet(
            isChannel = uiState.isChannel,
            canManageRoomPlugins = canManage,
            installedPlugins = installedPlugins,
            enabledPluginIds = enabledPluginIdsInChat,
            onTogglePluginForChat = onTogglePluginInChat,
            onLaunchPlugin = { pid -> onLaunchPlugin(pid, uiState.chat?.peerId, null, null) },
            onOpenPluginsHub = onOpenPluginsHub,
            onDismiss = onDismissPluginTools
        )
    }
}
