package com.example.ui.components

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.MessageEntity
import com.example.media.ApkInstallerHelper
import com.example.media.FileOpenResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Coordinates APK installation feedback across screens:
 * - Shows a clear permission prompt when Android 8.0+ "Install unknown apps" is off.
 * - Automatically retries launching the package installer when the user returns from Settings.
 * - Presents accurate feedback and a share fallback for missing, corrupt, or blocked APKs.
 */
@Composable
fun rememberApkInstallHandler(
    context: Context,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    onOpenMessage: (MessageEntity, Context) -> FileOpenResult,
    onShareMessage: (MessageEntity) -> Unit
): (MessageEntity) -> Unit {
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionDialogTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var awaitingSettingsReturnFor by remember { mutableStateOf<MessageEntity?>(null) }

    val handleResult: (MessageEntity, FileOpenResult) -> Unit = { target, result ->
        when (result) {
            FileOpenResult.Opened -> Unit
            FileOpenResult.NeedsInstallPermission -> {
                permissionDialogTarget = target
            }
            FileOpenResult.CorruptOrUnreadableApk -> {
                scope.launch {
                    val action = snackbarHostState.showSnackbar(
                        message = "فایل APK ناقص یا آسیب‌دیده است؛ لطفاً دوباره دریافت کنید یا آن را بررسی نمایید",
                        actionLabel = "اشتراک‌گذاری",
                        duration = SnackbarDuration.Long
                    )
                    if (action == SnackbarResult.ActionPerformed) {
                        onShareMessage(target)
                    }
                }
            }
            FileOpenResult.FileMissingOrInvalid -> {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = "فایل روی حافظه گوشی پیدا نشد؛ در صورت امکان دوباره دریافت کنید",
                        duration = SnackbarDuration.Short
                    )
                }
            }
            is FileOpenResult.InstallerUnavailable -> {
                scope.launch {
                    val action = snackbarHostState.showSnackbar(
                        message = if (result.isApk) {
                            "نصب‌کننده برنامه روی گوشی ظاهر نشد یا توسط تنظیمات دستگاه محدود است؛ می‌توانید فایل را اشتراک‌گذاری و از مدیریت فایل نصب کنید"
                        } else {
                            "برنامه‌ای برای باز کردن این فرمت نصب نیست"
                        },
                        actionLabel = "اشتراک‌گذاری",
                        duration = SnackbarDuration.Long
                    )
                    if (action == SnackbarResult.ActionPerformed) {
                        onShareMessage(target)
                    }
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, awaitingSettingsReturnFor) {
        val pending = awaitingSettingsReturnFor
        if (pending == null) {
            return@DisposableEffect onDispose {}
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (ApkInstallerHelper.canRequestPackageInstalls(context)) {
                    awaitingSettingsReturnFor = null
                    val retryResult = onOpenMessage(pending, context)
                    handleResult(pending, retryResult)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    permissionDialogTarget?.let { target ->
        val displayName = target.fileName?.takeIf { it.isNotBlank() } ?: "برنامه"
        ApkInstallPermissionDialog(
            appFileName = displayName,
            onDismiss = {
                permissionDialogTarget = null
            },
            onOpenSettings = {
                permissionDialogTarget = null
                awaitingSettingsReturnFor = target
                val openedSettings = ApkInstallerHelper.openUnknownSourcesSettings(context)
                if (!openedSettings) {
                    awaitingSettingsReturnFor = null
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            message = "امکان باز کردن تنظیمات نبود؛ از تنظیمات گوشی گزینه «نصب برنامه‌های ناشناس» را برای پیک فعال کنید",
                            duration = SnackbarDuration.Long
                        )
                    }
                }
            }
        )
    }

    return { targetMsg ->
        val result = onOpenMessage(targetMsg, context)
        handleResult(targetMsg, result)
    }
}

@Composable
fun ApkInstallPermissionDialog(
    appFileName: String,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = {
            Text(
                text = "مجوز نصب برنامه لازم است",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = "برای نصب «$appFileName»، لازم است در تنظیمات گوشی گزینه «نصب برنامه‌های ناشناس» را برای پیام‌رسان پیک فعال کنید. پس از فعال‌سازی و بازگشت به برنامه، نصب به‌صورت خودکار شروع می‌شود."
            )
        },
        confirmButton = {
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("open_unknown_sources_settings_button")
            ) {
                Text("باز کردن تنظیمات", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_apk_install_permission_button")
            ) {
                Text("انصراف")
            }
        }
    )
}
