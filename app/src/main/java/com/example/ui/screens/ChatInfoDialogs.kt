package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.ChatType
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.PeerChatEntity
import com.example.media.rememberPeykMediaLauncher
import com.example.p2p.PeykQrCodec
import com.example.p2p.QrShareHint
import com.example.ui.components.PeerAvatar
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.PeykQrCodeDialog
import com.example.ui.theme.CallRejectRed
import com.example.ui.theme.LocalChatPalette
import com.example.ui.viewmodel.AttachedGroupBotUiItem
import com.example.ui.viewmodel.ChatInfoUiState
import com.example.ui.viewmodel.ChatInfoViewModel

@Composable
internal fun ChatInfoDialogsHost(
    chat: PeerChatEntity,
    uiState: ChatInfoUiState,
    viewModel: ChatInfoViewModel,
    isRoom: Boolean,
    isChannel: Boolean,
    isAdmin: Boolean,
    showQrDialog: Boolean,
    showEditDialog: Boolean,
    showAddMemberDialog: Boolean,
    selectedMemberForAction: GroupMemberEntity?,
    showDeleteConfirm: Boolean,
    selectedBotForManage: AttachedGroupBotUiItem?,
    onBuildChatQrCardModel: ((PeerChatEntity) -> PeykQrCardModel)?,
    onShowNotice: (String) -> Unit,
    onDismissQr: () -> Unit,
    onDismissEdit: () -> Unit,
    onDismissAddMember: () -> Unit,
    onDismissMemberAction: () -> Unit,
    onDismissDeleteConfirm: () -> Unit,
    onDismissBotManage: () -> Unit,
    onRoomDeleted: () -> Unit
) {
    val palette = LocalChatPalette.current

    if (showQrDialog && chat.chatType != ChatType.SAVED_MESSAGES) {
        val qrModel = remember(chat.peerId, chat.displayName, chat.description, chat.inviteLink, uiState.members.size) {
            onBuildChatQrCardModel?.invoke(chat) ?: run {
                val badge = when (chat.chatType) {
                    ChatType.CHANNEL -> if (chat.isPublic) "کانال عمومی پیک" else "کانال خصوصی پیک"
                    ChatType.GROUP -> if (chat.isPublic) "گروه عمومی پیک" else "گروه خصوصی پیک"
                    else -> "اکانت مخاطب پیک"
                }
                val payload = if (chat.chatType == ChatType.DIRECT) {
                    PeykQrCodec.encodeAccount(peerId = chat.peerId, displayName = chat.displayName)
                } else {
                    PeykQrCodec.encodeRoom(
                        chat = chat,
                        localDisplayName = chat.displayName,
                        hint = QrShareHint(
                            localPeerId = chat.ownerId.ifBlank { "me" },
                            wifiDeviceName = "",
                            wifiMac = "",
                            lanIp = "",
                            publicKeyBase64 = ""
                        )
                    )
                }
                PeykQrCardModel(
                    title = chat.displayName,
                    badgeLabel = badge,
                    subtitle = when (chat.chatType) {
                        ChatType.CHANNEL -> "${uiState.members.size.coerceAtLeast(chat.memberCount)} مشترک"
                        ChatType.GROUP -> "${uiState.members.size.coerceAtLeast(chat.memberCount)} عضو"
                        else -> "شناسه: ${chat.peerId.take(8)}"
                    },
                    copyValue = if (isRoom) chat.inviteLink else chat.peerId,
                    copyLabel = if (isRoom) "لینک دعوت آفلاین" else "شناسه کاربر پیک",
                    qrPayload = payload,
                    avatarPath = chat.avatarPath,
                    avatarColorIndex = chat.avatarColorIndex,
                    chatType = chat.chatType,
                    isAccount = chat.chatType == ChatType.DIRECT
                )
            }
        }
        PeykQrCodeDialog(model = qrModel, onDismiss = onDismissQr)
    }

    if (showEditDialog) {
        ChatInfoEditRoomDialog(
            chat = chat,
            isChannel = isChannel,
            onPickerUnavailable = onShowNotice,
            onSave = { title, desc, slow, onlyAdmin, sign, isPublic, avatarUri ->
                viewModel.updateRoomSettings(
                    title = title,
                    description = desc,
                    slowModeSec = slow,
                    onlyAdminsCanPost = onlyAdmin,
                    signMessages = sign,
                    isPublic = isPublic,
                    newAvatarUri = avatarUri
                )
                onDismissEdit()
            },
            onDismiss = onDismissEdit
        )
    }

    if (showAddMemberDialog) {
        val existingIds = uiState.members.map { it.memberId }.toSet()
        val candidates = uiState.availableDirectPeers.filter { !existingIds.contains(it.peerId) }
        AlertDialog(
            onDismissRequest = onDismissAddMember,
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("افزودن از دستگاه‌های شناخته‌شده") },
            text = {
                if (candidates.isEmpty()) {
                    Text("همه مخاطبین Wi-Fi Direct قبلاً اضافه شده‌اند یا هنوز دستگاهی متصل نشده است.")
                } else {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        candidates.forEach { peer ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        viewModel.addMember(peer)
                                        onDismissAddMember()
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PeerAvatar(peer.displayName, peer.avatarColorIndex, peer.avatarPath, size = 38.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = peer.displayName,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissAddMember) { Text("بستن") }
            }
        )
    }

    selectedMemberForAction?.let { member ->
        AlertDialog(
            onDismissRequest = onDismissMemberAction,
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text(text = member.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.toggleMemberAdmin(member)
                            onDismissMemberAction()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (member.role == MemberRole.ADMIN) "برکناری از ادمینی" else "ارتقا به ادمین",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.toggleMemberMute(member)
                            onDismissMemberAction()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (member.isMuted) "رفع بی‌صدایی (اجازه ارسال)" else "محدود کردن ارسال (Mute)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.removeMember(member)
                            onDismissMemberAction()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CallRejectRed),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "حذف از ${if (isChannel) "کانال" else "گروه"}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissMemberAction) { Text("بستن") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = onDismissDeleteConfirm,
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("تأیید حذف / خروج") },
            text = { Text("آیا مطمئن هستید می‌خواهید این ${if (isChannel) "کانال" else "گروه"} و تاریخچه آن را پاک کنید؟") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CallRejectRed, contentColor = Color.White),
                    onClick = {
                        onDismissDeleteConfirm()
                        viewModel.leaveOrDeleteRoom(onRoomDeleted)
                    }
                ) {
                    Text("تأیید")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDeleteConfirm) { Text("انصراف") }
            }
        )
    }

    selectedBotForManage?.let { managed ->
        val fresh = uiState.attachedBots.firstOrNull { it.bot.botId == managed.bot.botId } ?: managed
        GroupBotManageDialog(
            item = fresh,
            canManage = isAdmin,
            onSavePermissions = { granted ->
                viewModel.updateGroupBotPermissions(fresh.bot.botId, granted)
                onDismissBotManage()
            },
            onClearStorage = { viewModel.clearGroupBotStorage(fresh.bot.botId) },
            onRemove = {
                viewModel.removeGroupBot(fresh.bot.botId)
                onDismissBotManage()
            },
            onDismiss = onDismissBotManage
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatInfoEditRoomDialog(
    chat: PeerChatEntity,
    isChannel: Boolean,
    onPickerUnavailable: (String) -> Unit,
    onSave: (String, String, Int, Boolean, Boolean, Boolean, Uri?) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalChatPalette.current
    var titleInput by remember(chat.displayName) { mutableStateOf(chat.displayName) }
    var descInput by remember(chat.description) { mutableStateOf(chat.description) }
    var slowInput by remember(chat.slowModeSec) { mutableIntStateOf(chat.slowModeSec) }
    var onlyAdminInput by remember(chat.onlyAdminsCanPost) { mutableStateOf(chat.onlyAdminsCanPost) }
    var signInput by remember(chat.signMessages) { mutableStateOf(chat.signMessages) }
    var publicInput by remember(chat.isPublic) { mutableStateOf(chat.isPublic) }
    var pickedAvatarUri by remember { mutableStateOf<Uri?>(null) }

    val avatarPicker = rememberPeykMediaLauncher(
        onUriSelected = { uri -> pickedAvatarUri = uri },
        onPickerUnavailable = onPickerUnavailable
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = { Text("ویرایش تنظیمات") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .clickable { avatarPicker.launchImagePicker() }
                    ) {
                        if (pickedAvatarUri != null) {
                            AsyncImage(
                                model = pickedAvatarUri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            PeerAvatar(chat.displayName, chat.avatarColorIndex, chat.avatarPath, size = 54.dp)
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("نام") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = descInput,
                    onValueChange = { descInput = it },
                    label = { Text("توضیحات") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("عمومی (Public)")
                    Switch(checked = publicInput, onCheckedChange = { publicInput = it })
                }
                if (isChannel) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("امضای پیام‌ها")
                        Switch(checked = signInput, onCheckedChange = { signInput = it })
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("فقط ادمین‌ها پیام دهند")
                        Switch(checked = onlyAdminInput, onCheckedChange = { onlyAdminInput = it })
                    }
                    Text("حالت کند (Slow Mode)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "خاموش", 10 to "۱۰ث", 30 to "۳۰ث", 60 to "۱د").forEach { (sec, label) ->
                            FilterChip(
                                selected = slowInput == sec,
                                onClick = { slowInput = sec },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = palette.accent.copy(alpha = if (palette.isDark) 0.22f else 0.16f),
                                    selectedLabelColor = palette.accent,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                onClick = { onSave(titleInput, descInput, slowInput, onlyAdminInput, signInput, publicInput, pickedAvatarUri) }
            ) {
                Text("ذخیره")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}
