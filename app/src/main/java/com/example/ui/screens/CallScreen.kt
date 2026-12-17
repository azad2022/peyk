package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.ChatRepository
import com.example.ui.components.PeerAvatar
import com.example.ui.theme.CallAcceptGreen
import com.example.ui.theme.CallRejectRed
import com.example.ui.viewmodel.CallStage
import com.example.ui.viewmodel.CallUiState
import com.example.ui.viewmodel.CallViewModel
import java.util.concurrent.Executors

@Composable
fun CallScreen(
    uiState: CallUiState,
    viewModel: CallViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val currentView = LocalView.current
    val remoteFrame by viewModel.remoteVideoFrame.collectAsStateWithLifecycle()

    DisposableEffect(currentView, uiState.keepScreenOnInCalls) {
        currentView.keepScreenOn = uiState.keepScreenOnInCalls
        onDispose {
            currentView.keepScreenOn = false
        }
    }

    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasAudioPerm = result[Manifest.permission.RECORD_AUDIO] == true || hasAudioPerm
        hasCameraPerm = result[Manifest.permission.CAMERA] == true || hasCameraPerm
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasNotifPerm = result[Manifest.permission.POST_NOTIFICATIONS] == true || hasNotifPerm
        }
    }

    val mediaProjectionManager = remember(context) {
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.onScreenSharePermissionResult(result.resultCode, result.data)
        } else {
            viewModel.onScreenSharePermissionResult(result.resultCode, null)
        }
    }

    LaunchedEffect(hasAudioPerm, hasCameraPerm, uiState.stage) {
        if (uiState.stage == CallStage.CONNECTED) {
            viewModel.onPermissionsUpdated(hasAudioPerm, hasCameraPerm)
        }
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (!hasAudioPerm) add(Manifest.permission.RECORD_AUDIO)
            if (uiState.isVideo && !hasCameraPerm) add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            permLauncher.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(uiState.stage) {
        if (uiState.stage == CallStage.ENDED) {
            kotlinx.coroutines.delay(900)
            onNavigateBack()
        }
    }

    BackHandler {
        if (uiState.stage == CallStage.ENDED) {
            onNavigateBack()
        } else {
            viewModel.minimizeCall()
            onNavigateBack()
        }
    }

    val backgroundBrush = if (uiState.isRemoteScreenSharing) {
        Brush.verticalGradient(listOf(Color(0xFF060A10), Color(0xFF0B111A), Color(0xFF060A10)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF0F2027), Color(0xFF203A43), Color(0xFF2C5364)))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush)
    ) {
        val showRemoteVideo = uiState.isVideo &&
            (uiState.isRemoteCameraOn || uiState.isRemoteScreenSharing) &&
            remoteFrame != null
        if (showRemoteVideo) {
            Image(
                bitmap = remoteFrame!!,
                contentDescription = if (uiState.isRemoteScreenSharing) "صفحه به اشتراک گذاشته‌شده مخاطب" else "ویدیوی مخاطب",
                contentScale = if (uiState.isRemoteScreenSharing) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.45f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.65f)
                            )
                        )
                    )
            )
        }

        if (!showRemoteVideo) {
            val infinite = rememberInfiniteTransition(label = "callRings")
            val ringScale by infinite.animateFloat(
                initialValue = 1f,
                targetValue = 1.32f,
                animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
                label = "ringScale"
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 86.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (uiState.stage != CallStage.ENDED) {
                        Box(
                            modifier = Modifier
                                .size(138.dp)
                                .scale(ringScale)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.1f))
                        )
                    }
                    PeerAvatar(
                        name = uiState.peerName,
                        colorIndex = uiState.peerId.hashCode(),
                        size = 112.dp
                    )
                }
                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = uiState.peerName,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                val sub = if (uiState.stage == CallStage.CONNECTED) {
                    ChatRepository.formatDuration(uiState.elapsedSeconds)
                } else {
                    uiState.statusText
                }
                Text(
                    text = sub,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                if (uiState.isRemoteMuted) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = Color.Black.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "میکروفون طرف مقابل بی‌صدا است",
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                if (uiState.isVideo && uiState.stage == CallStage.CONNECTED &&
                    !uiState.isRemoteCameraOn && !uiState.isRemoteScreenSharing
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        color = Color.Black.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "دوربین طرف مقابل خاموش است",
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                if (uiState.isRemoteScreenSharing && remoteFrame == null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = Color(0xFF0EA5E9).copy(alpha = 0.25f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ScreenShare,
                                contentDescription = null,
                                tint = Color(0xFF7DD3FC),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "در حال دریافت تصویر صفحه مخاطب...",
                                color = Color.White,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        } else {
            val hasTopEndWidget = uiState.isScreenSharing || (uiState.isCameraOn && hasCameraPerm)
            val pipEndPadding = if (hasTopEndWidget) 136.dp else 20.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 18.dp, start = 122.dp, end = pipEndPadding),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = uiState.peerName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (uiState.stage == CallStage.CONNECTED) {
                        ChatRepository.formatDuration(uiState.elapsedSeconds)
                    } else {
                        uiState.statusText
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (uiState.isRemoteScreenSharing) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        color = Color(0xFF0284C7).copy(alpha = 0.85f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ScreenShare,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "نمایش صفحه گوشی مخاطب",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (uiState.isVideo && uiState.isScreenSharing) {
            Surface(
                color = Color(0xFF0284C7).copy(alpha = 0.92f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 16.dp, end = 16.dp)
                    .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = viewModel::stopScreenShare)
                    .testTag("call_screen_share_active_pill")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Filled.ScreenShare,
                        contentDescription = "در حال اشتراک‌گذاری صفحه",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "صفحه فعال",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "لمس برای توقف",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 9.sp
                    )
                }
            }
        } else if (uiState.isVideo && uiState.isCameraOn && hasCameraPerm) {
            LocalCameraPipPreview(
                isFrontCamera = uiState.isFrontCamera,
                onFrameCaptured = viewModel::pushCameraFrame,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 16.dp, end = 16.dp)
                    .size(width = 108.dp, height = 152.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(2.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
            )
        }

        if (uiState.stage != CallStage.ENDED) {
            Surface(
                color = Color.Black.copy(alpha = 0.36f),
                contentColor = Color.White,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 14.dp, start = 14.dp)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable {
                        viewModel.minimizeCall()
                        onNavigateBack()
                    }
                    .testTag("call_minimize_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = "کوچک کردن صفحه تماس",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "کوچک کردن",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp, start = 14.dp, end = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(visible = !uiState.screenShareNotice.isNullOrBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Text(
                        text = uiState.screenShareNotice.orEmpty(),
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            if (uiState.stage == CallStage.RINGING_INCOMING) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    CallCircleControl(
                        icon = Icons.Filled.CallEnd,
                        label = "رد تماس",
                        containerColor = CallRejectRed,
                        testTag = "call_reject_button",
                        size = 66.dp,
                        onClick = viewModel::rejectIncomingCall
                    )
                    CallCircleControl(
                        icon = if (uiState.isVideo) Icons.Filled.Videocam else Icons.Filled.Call,
                        label = "پاسخ",
                        containerColor = CallAcceptGreen,
                        testTag = "call_accept_button",
                        size = 66.dp,
                        onClick = viewModel::acceptIncomingCall
                    )
                }
            } else {
                val controlSize = if (uiState.isVideo) 48.dp else 54.dp
                val endSize = if (uiState.isVideo) 56.dp else 62.dp
                val isConnected = uiState.stage == CallStage.CONNECTED
                Surface(
                    color = Color.Black.copy(alpha = 0.34f),
                    shape = RoundedCornerShape(30.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallCircleControl(
                            icon = if (uiState.isSpeakerOn) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                            label = "بلندگو",
                            containerColor = if (uiState.isSpeakerOn) Color.White.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.16f),
                            testTag = "call_speaker_button",
                            size = controlSize,
                            onClick = viewModel::toggleSpeaker
                        )
                        if (uiState.isVideo) {
                            CallCircleControl(
                                icon = if (uiState.isCameraOn && !uiState.isScreenSharing) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                label = "دوربین",
                                containerColor = if (uiState.isCameraOn && !uiState.isScreenSharing) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.35f),
                                testTag = "call_camera_toggle",
                                size = controlSize,
                                onClick = viewModel::toggleCamera
                            )
                            if (!uiState.isScreenSharing) {
                                CallCircleControl(
                                    icon = Icons.Filled.Cameraswitch,
                                    label = "چرخش",
                                    containerColor = Color.White.copy(alpha = 0.16f),
                                    testTag = "call_flip_camera",
                                    size = controlSize,
                                    onClick = viewModel::flipCamera
                                )
                            }
                            CallCircleControl(
                                icon = if (uiState.isScreenSharing) Icons.Filled.StopScreenShare else Icons.Filled.ScreenShare,
                                label = if (uiState.isScreenSharing) "توقف" else "صفحه",
                                containerColor = if (uiState.isScreenSharing) {
                                    Color(0xFF0284C7)
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                },
                                testTag = "call_screen_share_button",
                                size = controlSize,
                                modifier = if (isConnected) Modifier else Modifier.alpha(0.55f),
                                onClick = {
                                    if (!isConnected) {
                                        viewModel.notifyScreenShareRequiresConnection()
                                    } else if (uiState.isScreenSharing) {
                                        viewModel.stopScreenShare()
                                    } else {
                                        val captureIntent = mediaProjectionManager?.createScreenCaptureIntent()
                                        if (captureIntent != null) {
                                            screenCaptureLauncher.launch(captureIntent)
                                        }
                                    }
                                }
                            )
                        }
                        CallCircleControl(
                            icon = if (uiState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            label = if (uiState.isMuted) "با صدا" else "بی‌صدا",
                            containerColor = if (uiState.isMuted) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.16f),
                            testTag = "call_mute_button",
                            size = controlSize,
                            onClick = viewModel::toggleMute
                        )
                        CallCircleControl(
                            icon = Icons.Filled.CallEnd,
                            label = "قطع",
                            containerColor = CallRejectRed,
                            testTag = "call_end_button",
                            size = endSize,
                            onClick = {
                                viewModel.endCall()
                                onNavigateBack()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallCircleControl(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    testTag: String,
    size: Dp = 54.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val iconSize = if (size <= 48.dp) 22.dp else 26.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(containerColor)
                .clickable(onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(iconSize)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LocalCameraPipPreview(
    isFrontCamera: Boolean,
    onFrameCaptured: (ImageProxy) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnFrame by androidx.compose.runtime.rememberUpdatedState(onFrameCaptured)
    val previewView = remember {
        PreviewView(context).apply {
            // Legacy Android 7-8 GPUs/SurfaceViews glitch with rounded Compose clipping
            implementationMode = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                PreviewView.ImplementationMode.COMPATIBLE
            } else {
                PreviewView.ImplementationMode.PERFORMANCE
            }
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var isDisposed by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed = true
            runCatching { boundProvider?.unbindAll() }
            executor.shutdown()
        }
    }

    LaunchedEffect(isFrontCamera) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            if (isDisposed) return@addListener
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                boundProvider = cameraProvider

                val preview = Preview.Builder()
                    .build()
                    .also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }

                val lowResSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(320, 240),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val selector = if (isFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                val rgbaAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(lowResSelector)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also {
                        it.setAnalyzer(executor) { imageProxy ->
                            latestOnFrame(imageProxy)
                        }
                    }

                cameraProvider.unbindAll()
                val boundRgba = runCatching {
                    cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, rgbaAnalysis)
                    true
                }.getOrDefault(false)

                if (!boundRgba) {
                    val yuvAnalysis = ImageAnalysis.Builder()
                        .setResolutionSelector(lowResSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also {
                            it.setAnalyzer(executor) { imageProxy ->
                                latestOnFrame(imageProxy)
                            }
                        }
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, yuvAnalysis)
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
