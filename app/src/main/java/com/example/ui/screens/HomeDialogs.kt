package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import com.example.p2p.PeykQrCodec
import com.example.p2p.ScanReadinessState
import com.example.ui.components.AvatarCropDialog
import com.example.ui.components.AvatarCropInput
import com.example.ui.components.CafeBazaarRateDialog
import com.example.ui.components.PeerAvatar
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.PeykQrCodeDialog
import com.example.ui.components.ScanPrerequisitesDialog
import com.example.ui.theme.ChatVisualStyle
import com.example.ui.theme.LocalChatPalette
import com.example.ui.viewmodel.HomeUiState
import java.io.File

/**
 * Single mutually-exclusive dialog state for HomeScreen, replacing scattered booleans.
 */
internal sealed interface HomeDialogState {
    data object None : HomeDialogState
    data object EditProfile : HomeDialogState
    data object MyQr : HomeDialogState
    data object VisualStyle : HomeDialogState
    data object ScanPrerequisites : HomeDialogState
    data object RateBazaar : HomeDialogState
}

@Composable
internal fun HomeDialogsHost(
    dialogState: HomeDialogState,
    pendingAvatarCropInput: AvatarCropInput?,
    uiState: HomeUiState,
    hasAttemptedPermissionPrompt: Boolean,
    requiredWifiPermissions: () -> Array<String>,
    onRefreshScanReadiness: () -> ScanReadinessState,
    onRequestWifiPermissions: () -> Unit,
    onDiscoverPeers: () -> Unit,
    onSetDialogState: (HomeDialogState) -> Unit,
    onPickAvatarGallery: () -> Unit,
    onPickAvatarCamera: () -> Unit,
    onRemoveProfileAvatar: () -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onUpdateProfileAvatarFile: (File) -> Unit,
    onClearPendingAvatarCrop: () -> Unit,
    onSetVisualStyle: (ChatVisualStyle) -> Unit,
    onBuildMyQrCardModel: (() -> PeykQrCardModel)?,
    onOpenQrScanner: () -> Unit,
    onRateNow: () -> Unit,
    onSnoozeRating: () -> Unit,
    onNeverShowRating: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current

    fun openSafeSettingsIntent(primaryAction: String, fallbackAction: String? = null) {
        val launched = runCatching {
            context.startActivity(Intent(primaryAction).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            true
        }.getOrDefault(false)
        if (!launched && fallbackAction != null) {
            runCatching {
                context.startActivity(Intent(fallbackAction).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            }
        }
    }

    when (dialogState) {
        HomeDialogState.None -> Unit

        HomeDialogState.EditProfile -> HomeEditProfileDialog(
            displayName = uiState.settings.displayName,
            avatarPath = uiState.settings.avatarPath,
            onDismiss = { onSetDialogState(HomeDialogState.None) },
            onPickGallery = onPickAvatarGallery,
            onPickCamera = onPickAvatarCamera,
            onRemoveAvatar = onRemoveProfileAvatar,
            onOpenMyQr = { onSetDialogState(HomeDialogState.MyQr) },
            onSaveName = { name ->
                onUpdateDisplayName(name)
                onSetDialogState(HomeDialogState.None)
            }
        )

        HomeDialogState.MyQr -> {
            val qrModel = remember(
                uiState.settings.displayName,
                uiState.settings.avatarPath,
                uiState.wifiState.localDeviceName
            ) {
                onBuildMyQrCardModel?.invoke() ?: PeykQrCardModel(
                    title = uiState.settings.displayName,
                    badgeLabel = "اکانت شخصی پیک",
                    subtitle = "دستگاه: ${uiState.wifiState.localDeviceName}",
                    copyValue = uiState.wifiState.localDeviceName,
                    copyLabel = "نام دستگاه Wi-Fi Direct",
                    qrPayload = PeykQrCodec.encodeAccount(
                        peerId = uiState.wifiState.localDeviceAddress.ifBlank { uiState.wifiState.localDeviceName },
                        displayName = uiState.settings.displayName
                    ),
                    avatarPath = uiState.settings.avatarPath,
                    isAccount = true
                )
            }
            PeykQrCodeDialog(
                model = qrModel,
                onDismiss = { onSetDialogState(HomeDialogState.None) },
                onOpenScanner = onOpenQrScanner
            )
        }

        HomeDialogState.VisualStyle -> HomeVisualStyleDialog(
            currentStyle = uiState.settings.chatVisualStyle,
            onSelectStyle = { style ->
                onSetVisualStyle(style)
                onSetDialogState(HomeDialogState.None)
            },
            onDismiss = { onSetDialogState(HomeDialogState.None) }
        )

        HomeDialogState.ScanPrerequisites -> {
            val activity = context as? Activity
            val showSettingsFallback = hasAttemptedPermissionPrompt &&
                activity != null &&
                !uiState.scanReadiness.hasAllPermissions &&
                requiredWifiPermissions().none { perm ->
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
                }

            ScanPrerequisitesDialog(
                readiness = uiState.scanReadiness,
                showAppSettingsHint = showSettingsFallback,
                onDismiss = { onSetDialogState(HomeDialogState.None) },
                onRequestPermissions = onRequestWifiPermissions,
                onOpenAppSettings = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        )
                    }
                },
                onOpenLocationSettings = {
                    openSafeSettingsIntent(
                        Settings.ACTION_LOCATION_SOURCE_SETTINGS,
                        Settings.ACTION_SETTINGS
                    )
                },
                onOpenVpnSettings = {
                    openSafeSettingsIntent(
                        Settings.ACTION_VPN_SETTINGS,
                        Settings.ACTION_WIRELESS_SETTINGS
                    )
                },
                onOpenWifiSettings = {
                    val wifiAction = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Settings.Panel.ACTION_WIFI
                    } else {
                        Settings.ACTION_WIFI_SETTINGS
                    }
                    openSafeSettingsIntent(wifiAction, Settings.ACTION_WIFI_SETTINGS)
                },
                onRecheck = { onRefreshScanReadiness() },
                onStartScan = {
                    val latest = onRefreshScanReadiness()
                    if (latest.isReadyToScan) {
                        onSetDialogState(HomeDialogState.None)
                        onDiscoverPeers()
                    }
                }
            )
        }

        HomeDialogState.RateBazaar -> CafeBazaarRateDialog(
            onRateNow = {
                onSetDialogState(HomeDialogState.None)
                onRateNow()
            },
            onRemindLater = {
                onSetDialogState(HomeDialogState.None)
                onSnoozeRating()
            },
            onNeverShowAgain = {
                onSetDialogState(HomeDialogState.None)
                onNeverShowRating()
            },
            onDismiss = {
                onSetDialogState(HomeDialogState.None)
                onSnoozeRating()
            }
        )
    }

    pendingAvatarCropInput?.let { cropInput ->
        AvatarCropDialog(
            input = cropInput,
            onDismiss = onClearPendingAvatarCrop,
            onCroppedFileReady = { croppedFile ->
                onClearPendingAvatarCrop()
                onUpdateProfileAvatarFile(croppedFile)
            },
            onError = { msg ->
                onClearPendingAvatarCrop()
                onShowMessage(msg)
            }
        )
    }
}

@Composable
private fun HomeEditProfileDialog(
    displayName: String,
    avatarPath: String?,
    onDismiss: () -> Unit,
    onPickGallery: () -> Unit,
    onPickCamera: () -> Unit,
    onRemoveAvatar: () -> Unit,
    onOpenMyQr: () -> Unit,
    onSaveName: (String) -> Unit
) {
    val palette = LocalChatPalette.current
    var nameInput by remember(displayName) { mutableStateOf(displayName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = { Text("ویرایش پروفایل") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onPickGallery)
                ) {
                    Box(
                        modifier = Modifier
                            .border(2.dp, palette.accent.copy(alpha = 0.7f), CircleShape)
                            .padding(3.dp)
                    ) {
                        PeerAvatar(
                            name = nameInput.ifBlank { displayName },
                            colorIndex = 3,
                            avatarPath = avatarPath,
                            useAppIconFallback = true,
                            size = 88.dp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(palette.accent)
                            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = "انتخاب تصویر پروفایل",
                            tint = palette.onAccent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = if (avatarPath.isNullOrBlank()) {
                        "پیش‌فرض: آیکن رسمی پیام‌رسان پیک"
                    } else {
                        "برای تعویض تصویر از گالری یا دوربین استفاده کنید"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPickGallery,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("pick_profile_gallery")
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("گالری", fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onPickCamera,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("pick_profile_camera")
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("دوربین", fontSize = 12.sp, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!avatarPath.isNullOrBlank()) {
                    TextButton(onClick = onRemoveAvatar) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("بازگشت به آیکن رسمی پیک", color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("نام نمایشی") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_name_input")
                )
                OutlinedButton(
                    onClick = onOpenMyQr,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("profile_dialog_qr_button")
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("نمایش QR کد اکانت من", maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveName(nameInput) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent
                ),
                modifier = Modifier.testTag("save_profile_button")
            ) {
                Text("ذخیره", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("بستن")
            }
        }
    )
}

@Composable
private fun HomeVisualStyleDialog(
    currentStyle: ChatVisualStyle,
    onSelectStyle: (ChatVisualStyle) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = {
            Text(
                text = "انتخاب ظاهر پیام‌رسان",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StyleChoiceCard(
                    title = "تلگرام کلاسیک",
                    subtitle = "نوار آبی و حباب‌های سبز-آبی",
                    swatchColor = Color(0xFF517DA2),
                    selected = currentStyle == ChatVisualStyle.TELEGRAM,
                    testTag = "style_option_telegram",
                    onClick = { onSelectStyle(ChatVisualStyle.TELEGRAM) }
                )
                StyleChoiceCard(
                    title = "واتساپ",
                    subtitle = "نوار سبز یشمی و حباب‌های زمردی",
                    swatchColor = Color(0xFF008069),
                    selected = currentStyle == ChatVisualStyle.WHATSAPP,
                    testTag = "style_option_whatsapp",
                    onClick = { onSelectStyle(ChatVisualStyle.WHATSAPP) }
                )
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
private fun StyleChoiceCard(
    title: String,
    subtitle: String,
    swatchColor: Color,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val palette = LocalChatPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            palette.accent.copy(alpha = if (palette.isDark) 0.20f else 0.12f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) palette.accent else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(swatchColor)
                    .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "انتخاب شده",
                    tint = palette.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
