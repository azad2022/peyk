package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.media.grantCameraUriPermissions
import com.example.media.rememberPeykMediaLauncher
import java.io.File

@Immutable
class ProfileAvatarPickerController internal constructor(
    val launchGallery: () -> Unit,
    val launchCamera: () -> Unit
)

/**
 * Shared profile avatar gallery + camera permission + FileProvider capture controller.
 * Keeps HomeScreen and SettingsScreen free of duplicated ActivityResult boilerplate.
 */
@Composable
fun rememberProfileAvatarPicker(
    createCameraTempFile: () -> File,
    onCropInputReady: (AvatarCropInput) -> Unit,
    onFeedback: (String) -> Unit,
    cameraEmptyMessage: String? = null,
    cameraPermissionDeniedMessage: String = "دسترسی دوربین برای عکس پروفایل داده نشد",
    cameraUnavailableMessage: String = "دوربین در دسترس نیست؛ از گالری استفاده کنید",
    cameraPrepareErrorMessage: String = "خطا در آماده‌سازی دوربین"
): ProfileAvatarPickerController {
    val context = LocalContext.current
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    val mediaLauncher = rememberPeykMediaLauncher(
        onUriSelected = { uri -> onCropInputReady(AvatarCropInput.FromUri(uri)) },
        onPickerUnavailable = onFeedback
    )

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        if (success && file != null && file.exists() && file.length() > 0L) {
            onCropInputReady(AvatarCropInput.FromFile(file, deleteSourceAfter = true))
        } else {
            file?.let { runCatching { it.delete() } }
            if (success && cameraEmptyMessage != null) {
                onFeedback(cameraEmptyMessage)
            }
        }
        pendingCameraFile = null
    }

    fun startCameraCapture(errorMsg: String) {
        runCatching {
            val file = createCameraTempFile()
            pendingCameraFile = file
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            grantCameraUriPermissions(context, uri, isVideo = false)
            cameraLauncher.launch(uri)
        }.onFailure {
            pendingCameraFile?.let { f -> runCatching { f.delete() } }
            pendingCameraFile = null
            onFeedback(errorMsg)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCameraCapture(cameraPrepareErrorMessage)
        } else {
            onFeedback(cameraPermissionDeniedMessage)
        }
    }

    return remember(mediaLauncher, cameraPermissionLauncher, context) {
        ProfileAvatarPickerController(
            launchGallery = { mediaLauncher.launchImagePicker() },
            launchCamera = {
                val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                if (hasCam) {
                    startCameraCapture(cameraUnavailableMessage)
                } else {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            }
        )
    }
}
