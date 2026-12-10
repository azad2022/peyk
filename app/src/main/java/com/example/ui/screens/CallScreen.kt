package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
    val remoteFrame by viewModel.remoteVideoFrame.collectAsStateWithLifecycle()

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

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasAudioPerm = result[Manifest.permission.RECORD_AUDIO] == true || hasAudioPerm
        hasCameraPerm = result[Manifest.permission.CAMERA] == true || hasCameraPerm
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
        if (uiState.stage == CallStage.RINGING_INCOMING) {
            viewModel.rejectIncomingCall()
        } else {
            viewModel.endCall()
        }
        onNavigateBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0F2027), Color(0xFF203A43), Color(0xFF2C5364))
                )
            )
    ) {
        if (uiState.isVideo && remoteFrame != null) {
            Image(
                bitmap = remoteFrame!!,
                contentDescription = "ویدیوی مخاطب",
                contentScale = ContentScale.Crop,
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

        if (!uiState.isVideo || remoteFrame == null) {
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
            }
        } else {
            val pipEndPadding = if (uiState.isCameraOn && hasCameraPerm) 136.dp else 20.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 18.dp, start = 20.dp, end = pipEndPadding),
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
            }
        }

        if (uiState.isVideo && uiState.isCameraOn && hasCameraPerm) {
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

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 32.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallCircleControl(
                        icon = if (uiState.isSpeakerOn) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                        label = "بلندگو",
                        containerColor = if (uiState.isSpeakerOn) Color.White.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.16f),
                        testTag = "call_speaker_button",
                        onClick = viewModel::toggleSpeaker
                    )
                    if (uiState.isVideo) {
                        CallCircleControl(
                            icon = if (uiState.isCameraOn) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            label = "دوربین",
                            containerColor = if (uiState.isCameraOn) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.35f),
                            testTag = "call_camera_toggle",
                            onClick = viewModel::toggleCamera
                        )
                        CallCircleControl(
                            icon = Icons.Filled.Cameraswitch,
                            label = "چرخش",
                            containerColor = Color.White.copy(alpha = 0.16f),
                            testTag = "call_flip_camera",
                            onClick = viewModel::flipCamera
                        )
                    }
                    CallCircleControl(
                        icon = if (uiState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        label = if (uiState.isMuted) "با صدا" else "بی‌صدا",
                        containerColor = if (uiState.isMuted) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.16f),
                        testTag = "call_mute_button",
                        onClick = viewModel::toggleMute
                    )
                    CallCircleControl(
                        icon = Icons.Filled.CallEnd,
                        label = "قطع",
                        containerColor = CallRejectRed,
                        testTag = "call_end_button",
                        size = 62.dp,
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

@Composable
private fun CallCircleControl(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    testTag: String,
    size: Dp = 54.dp,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f),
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
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    LaunchedEffect(isFrontCamera) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also {
                        it.setAnalyzer(executor) { imageProxy ->
                            onFrameCaptured(imageProxy)
                        }
                    }
                val selector = if (isFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
