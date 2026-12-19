package com.example.ui.screens

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.p2p.PeykQrCodec
import com.example.ui.components.AvatarCropDialog
import com.example.ui.components.AvatarCropInput
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.PeykQrCodeDialog
import com.example.ui.viewmodel.SettingsUiState
import com.example.ui.viewmodel.SettingsViewModel

/**
 * Single mutually-exclusive dialog state for SettingsScreen, replacing 8 separate booleans.
 */
internal sealed interface SettingsDialogState {
    data object None : SettingsDialogState
    data object EditProfile : SettingsDialogState
    data object MyQr : SettingsDialogState
    data object ConnectionPassword : SettingsDialogState
    data object AppLockPin : SettingsDialogState
    data object ClearMediaConfirm : SettingsDialogState
    data object ClearCallsConfirm : SettingsDialogState
    data object ClearAllConfirm : SettingsDialogState
    data object PrivacyPolicy : SettingsDialogState
}

@Composable
internal fun SettingsDialogHost(
    dialogState: SettingsDialogState,
    pendingAvatarCropInput: AvatarCropInput?,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onSetDialogState: (SettingsDialogState) -> Unit,
    onPickGallery: () -> Unit,
    onPickCamera: () -> Unit,
    onClearPendingAvatarCrop: () -> Unit,
    onOpenQrScanner: (() -> Unit)?,
    onBuildMyQrCardModel: (() -> PeykQrCardModel)?
) {
    val settings = uiState.settings
    val dismiss: () -> Unit = { onSetDialogState(SettingsDialogState.None) }

    when (dialogState) {
        SettingsDialogState.None -> Unit

        SettingsDialogState.EditProfile -> SettingsEditProfileDialog(
            currentName = settings.displayName,
            avatarPath = settings.avatarPath,
            onDismiss = dismiss,
            onPickGallery = onPickGallery,
            onPickCamera = onPickCamera,
            onRemoveAvatar = { viewModel.removeProfileAvatar() },
            onSaveName = { viewModel.setDisplayName(it) }
        )

        SettingsDialogState.ConnectionPassword -> ConnectionPasswordDialog(
            initialPassword = settings.connectionPassword,
            isCurrentlyEnabled = settings.requireConnectionPassword,
            onDismiss = dismiss,
            onSave = { enabled, pass ->
                viewModel.setConnectionPasswordConfig(enabled, pass)
                dismiss()
            }
        )

        SettingsDialogState.AppLockPin -> AppLockPinDialog(
            initialPin = settings.appLockPin,
            isCurrentlyEnabled = settings.appLockEnabled,
            onDismiss = dismiss,
            onSave = { enabled, pin ->
                viewModel.setAppLockConfig(enabled, pin)
                dismiss()
            }
        )

        SettingsDialogState.ClearMediaConfirm -> AlertDialog(
            onDismissRequest = dismiss,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("پاکسازی فایل‌ها و رسانه‌های چت") },
            text = {
                Text("تمام عکس‌ها، ویدیوها، فایل‌ها و ویس‌های دانلودشده در گفتگوها حذف می‌شوند اما متن پیام‌ها و تصویر پروفایل شما باقی می‌ماند.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearChatMediaFiles()
                        dismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("پاکسازی رسانه")
                }
            },
            dismissButton = {
                TextButton(onClick = dismiss) { Text("انصراف") }
            }
        )

        SettingsDialogState.ClearCallsConfirm -> AlertDialog(
            onDismissRequest = dismiss,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("پاکسازی تاریخچه تماس‌ها") },
            text = { Text("تمام سوابق تماس‌های صوتی و تصویری ثبت‌شده حذف خواهند شد.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearCallLogs()
                        dismiss()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("پاک کردن")
                }
            },
            dismissButton = {
                TextButton(onClick = dismiss) { Text("انصراف") }
            }
        )

        SettingsDialogState.ClearAllConfirm -> ClearDataConfirmDialog(
            onDismiss = dismiss,
            onConfirm = { resetPrefs ->
                viewModel.clearAllAppData(resetPrefs)
                dismiss()
            }
        )

        SettingsDialogState.PrivacyPolicy -> PrivacyPolicyDialog(
            onDismiss = dismiss
        )

        SettingsDialogState.MyQr -> {
            val qrModel = remember(
                settings.displayName,
                settings.avatarPath,
                uiState.localDeviceId,
                uiState.localWifiDeviceName
            ) {
                onBuildMyQrCardModel?.invoke() ?: PeykQrCardModel(
                    title = settings.displayName,
                    badgeLabel = "اکانت شخصی پیک",
                    subtitle = "شناسه: ${uiState.localDeviceId.take(8)}",
                    copyValue = uiState.localDeviceId,
                    copyLabel = "شناسه اکانت پیک",
                    qrPayload = PeykQrCodec.encodeAccount(
                        peerId = uiState.localDeviceId,
                        displayName = settings.displayName
                    ),
                    avatarPath = settings.avatarPath,
                    isAccount = true
                )
            }
            PeykQrCodeDialog(
                model = qrModel,
                onDismiss = dismiss,
                onOpenScanner = onOpenQrScanner
            )
        }
    }

    pendingAvatarCropInput?.let { cropInput ->
        AvatarCropDialog(
            input = cropInput,
            onDismiss = onClearPendingAvatarCrop,
            onCroppedFileReady = { croppedFile ->
                onClearPendingAvatarCrop()
                viewModel.updateProfileAvatarFromFile(croppedFile)
            },
            onError = { msg ->
                onClearPendingAvatarCrop()
                viewModel.showFeedback(msg)
            }
        )
    }
}
