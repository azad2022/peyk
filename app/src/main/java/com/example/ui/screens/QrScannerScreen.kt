package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.ChatType
import com.example.media.rememberPeykMediaLauncher
import com.example.p2p.PeykQrCodec
import com.example.p2p.PeykQrTarget
import com.example.p2p.ZxingQrImageAnalyzer
import com.example.ui.components.PeerAvatar
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.PeykQrCodeDialog
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@Composable
fun QrScannerScreen(
    localPeerId: String,
    myQrCardModel: PeykQrCardModel,
    onBack: () -> Unit,
    onConnectAccountQr: suspend (PeykQrTarget.AccountQr) -> String,
    onJoinRoomQr: suspend (PeykQrTarget.RoomQr) -> String,
    onOpenChat: (String) -> Unit,
    onFindInviteSlug: suspend (String) -> String? = { null }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalChatPalette.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequestedOnce by remember { mutableStateOf(false) }
    var flashEnabled by remember { mutableStateOf(false) }
    var scannedRawValue by remember { mutableStateOf<String?>(null) }
    var parsedTarget by remember { mutableStateOf<PeykQrTarget?>(null) }
    var isProcessingAction by remember { mutableStateOf(false) }
    var isDecodingGallery by remember { mutableStateOf(false) }
    var showMyQrDialog by remember { mutableStateOf(false) }

    fun handleDecodedRawQr(raw: String) {
        if (scannedRawValue != null) return
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scannedRawValue = trimmed
        parsedTarget = PeykQrCodec.decode(trimmed)
        flashEnabled = false
    }

    val currentHandleDecoded by rememberUpdatedState(::handleDecodedRawQr)

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !permissionRequestedOnce) {
            permissionRequestedOnce = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val galleryMediaLauncher = rememberPeykMediaLauncher(
        onUriSelected = { uri ->
            scope.launch {
                isDecodingGallery = true
                val decoded = PeykQrCodec.decodeQrFromImageUri(context, uri)
                isDecodingGallery = false
                if (!decoded.isNullOrBlank()) {
                    handleDecodedRawQr(decoded)
                } else {
                    snackbarHostState.showSnackbar("در تصویر انتخاب‌شده QR کد معتبری یافت نشد")
                }
            }
        },
        onPickerUnavailable = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    )

    BackHandler(enabled = scannedRawValue != null) {
        scannedRawValue = null
        parsedTarget = null
    }

    val isScanPaused by rememberUpdatedState(scannedRawValue != null)

    val cameraController = remember(context) {
        LifecycleCameraController(context).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        }
    }

    LaunchedEffect(cameraController, flashEnabled, hasCameraPermission, scannedRawValue) {
        if (hasCameraPermission) {
            runCatching {
                cameraController.enableTorch(flashEnabled && scannedRawValue == null)
            }
        }
    }

    DisposableEffect(hasCameraPermission, lifecycleOwner) {
        if (!hasCameraPermission) {
            onDispose { }
        } else {
            val mainExecutor = ContextCompat.getMainExecutor(context)
            val analysisExecutor = Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "peyk-qr-zxing").apply { isDaemon = true }
            }
            val analyzer = ZxingQrImageAnalyzer(
                minFrameIntervalMs = 140L,
                isPaused = { isScanPaused },
                onQrDecoded = { decoded ->
                    mainExecutor.execute {
                        if (!isScanPaused) {
                            currentHandleDecoded(decoded)
                        }
                    }
                }
            )
            cameraController.setImageAnalysisAnalyzer(analysisExecutor, analyzer)
            runCatching { cameraController.bindToLifecycle(lifecycleOwner) }

            onDispose {
                analyzer.stop()
                runCatching { cameraController.enableTorch(false) }
                runCatching { cameraController.clearImageAnalysisAnalyzer() }
                runCatching { cameraController.unbind() }
                runCatching { analysisExecutor.shutdownNow() }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070C12))
            .testTag("qr_scanner_screen")
    ) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        controller = cameraController
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Animated Viewfinder Cutout Overlay
            QrViewfinderOverlay(
                accentColor = palette.accent,
                isPaused = scannedRawValue != null
            )
        } else {
            // Permission rationale state
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = Color(0xFF111C28),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.widthIn(max = 420.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(palette.accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = "دسترسی به دوربین برای اسکن QR",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "برای یافتن اکانت کاربران، گروه‌ها و کانال‌ها از طریق اسکن QR کد، دسترسی دوربین را فعال کنید یا تصویر QR را از گالری انتخاب کنید.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            textAlign = TextAlign.Center,
                            lineHeight = 20.sp
                        )
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("qr_request_camera_button")
                        ) {
                            Text("فعال‌سازی دوربین", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null)
                                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                    )
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("باز کردن تنظیمات برنامه")
                        }
                    }
                }
            }
        }

        // Top Overlay Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.45f),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f))
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("qr_scanner_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "بازگشت",
                        tint = Color.White
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "اسکن QR کد",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = "یافتن اکانت، گروه یا کانال پیک با دوربین",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Center-bottom Guidance & Controls Dock (when no scan result is open)
        if (scannedRawValue == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.56f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f))
                ) {
                    Text(
                        text = if (isDecodingGallery) {
                            "در حال بررسی QR کد تصویر..."
                        } else {
                            "QR کد اکانت، گروه یا کانال را داخل کادر قرار دهید"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasCameraPermission) {
                        ScannerActionChipButton(
                            icon = if (flashEnabled) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                            label = if (flashEnabled) "چراغ روشن" else "چراغ قوه",
                            highlighted = flashEnabled,
                            accent = palette.accent,
                            testTag = "qr_torch_button",
                            modifier = Modifier.weight(1f),
                            onClick = { flashEnabled = !flashEnabled }
                        )
                    }
                    ScannerActionChipButton(
                        icon = Icons.Filled.PhotoLibrary,
                        label = "از گالری",
                        highlighted = false,
                        accent = palette.accent,
                        testTag = "qr_gallery_button",
                        modifier = Modifier.weight(1f),
                        onClick = { galleryMediaLauncher.launchImagePicker() }
                    )
                    ScannerActionChipButton(
                        icon = Icons.Filled.QrCode2,
                        label = "QR کد من",
                        highlighted = false,
                        accent = palette.accent,
                        testTag = "qr_my_code_button",
                        modifier = Modifier.weight(1f),
                        onClick = { showMyQrDialog = true }
                    )
                }
            }
        } else {
            // Scanned Result Card
            QrScanResultCard(
                rawValue = scannedRawValue.orEmpty(),
                target = parsedTarget,
                localPeerId = localPeerId,
                isBusy = isProcessingAction,
                accent = palette.accent,
                onAccent = palette.onAccent,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp),
                onRescan = {
                    scannedRawValue = null
                    parsedTarget = null
                    isProcessingAction = false
                },
                onActionClick = { resolved ->
                    when (resolved) {
                        is PeykQrTarget.AccountQr -> {
                            if (resolved.peerId == localPeerId) {
                                scope.launch {
                                    snackbarHostState.showSnackbar("این QR کد مربوط به اکانت خود شماست")
                                }
                            } else {
                                isProcessingAction = true
                                scope.launch {
                                    val chatId = onConnectAccountQr(resolved)
                                    isProcessingAction = false
                                    onOpenChat(chatId)
                                }
                            }
                        }

                        is PeykQrTarget.RoomQr -> {
                            isProcessingAction = true
                            scope.launch {
                                val chatId = onJoinRoomQr(resolved)
                                isProcessingAction = false
                                onOpenChat(chatId)
                            }
                        }

                        is PeykQrTarget.InviteSlugQr -> {
                            isProcessingAction = true
                            scope.launch {
                                val existingChatId = onFindInviteSlug(resolved.inviteLink)
                                isProcessingAction = false
                                if (existingChatId != null) {
                                    onOpenChat(existingChatId)
                                } else {
                                    clipboard.setText(AnnotatedString(resolved.inviteLink))
                                    snackbarHostState.showSnackbar("برای عضویت در اتاق، QR کد کامل گروه یا کانال را از سازنده اسکن کنید")
                                }
                            }
                        }

                        null -> {
                            clipboard.setText(AnnotatedString(scannedRawValue.orEmpty()))
                            scope.launch {
                                snackbarHostState.showSnackbar("متن QR کد کپی شد")
                            }
                        }
                    }
                }
            )
        }

        PeykCenterNoticeHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.Center)
        )
    }

    if (showMyQrDialog) {
        PeykQrCodeDialog(
            model = myQrCardModel,
            onDismiss = { showMyQrDialog = false }
        )
    }
}

@Composable
private fun QrViewfinderOverlay(
    accentColor: Color,
    isPaused: Boolean
) {
    val transition = rememberInfiniteTransition(label = "qr_scan_beam")
    val beamProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "qr_scan_beam_pos"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val boxSide = (minOf(maxWidth, maxHeight) * 0.66f).coerceIn(220.dp, 290.dp)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            val sidePx = boxSide.toPx()
            val left = (size.width - sidePx) / 2f
            val top = (size.height - sidePx) * 0.44f
            val radiusPx = 24.dp.toPx()

            // Dark translucent mask outside finder square
            drawRect(color = Color.Black.copy(alpha = 0.56f))
            drawRoundRect(
                color = Color.Transparent,
                topLeft = Offset(left, top),
                size = Size(sidePx, sidePx),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                blendMode = BlendMode.Clear
            )

            // Crisp corner brackets
            val cornerLen = 30.dp.toPx()
            val strokePx = 4.dp.toPx()
            val bracketColor = if (isPaused) OnlineGreen else accentColor

            val path = Path().apply {
                // Top-Left
                moveTo(left, top + cornerLen)
                lineTo(left, top + radiusPx * 0.5f)
                quadraticTo(left, top, left + radiusPx * 0.5f, top)
                lineTo(left + cornerLen, top)

                // Top-Right
                moveTo(left + sidePx - cornerLen, top)
                lineTo(left + sidePx - radiusPx * 0.5f, top)
                quadraticTo(left + sidePx, top, left + sidePx, top + radiusPx * 0.5f)
                lineTo(left + sidePx, top + cornerLen)

                // Bottom-Left
                moveTo(left, top + sidePx - cornerLen)
                lineTo(left, top + sidePx - radiusPx * 0.5f)
                quadraticTo(left, top + sidePx, left + radiusPx * 0.5f, top + sidePx)
                lineTo(left + cornerLen, top + sidePx)

                // Bottom-Right
                moveTo(left + sidePx - cornerLen, top + sidePx)
                lineTo(left + sidePx - radiusPx * 0.5f, top + sidePx)
                quadraticTo(left + sidePx, top + sidePx, left + sidePx, top + sidePx - radiusPx * 0.5f)
                lineTo(left + sidePx, top + sidePx - cornerLen)
            }
            drawPath(
                path = path,
                color = bracketColor,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            if (!isPaused) {
                val beamY = top + 16.dp.toPx() + (sidePx - 32.dp.toPx()) * beamProgress
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            accentColor.copy(alpha = 0.85f),
                            Color.White.copy(alpha = 0.9f),
                            accentColor.copy(alpha = 0.85f),
                            Color.Transparent
                        ),
                        startX = left + 12.dp.toPx(),
                        endX = left + sidePx - 12.dp.toPx()
                    ),
                    start = Offset(left + 14.dp.toPx(), beamY),
                    end = Offset(left + sidePx - 14.dp.toPx(), beamY),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun ScannerActionChipButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean,
    accent: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) accent.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.58f),
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) accent else Color.White.copy(alpha = 0.20f)
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QrScanResultCard(
    rawValue: String,
    target: PeykQrTarget?,
    localPeerId: String,
    isBusy: Boolean,
    accent: Color,
    onAccent: Color,
    modifier: Modifier = Modifier,
    onRescan: () -> Unit,
    onActionClick: (PeykQrTarget?) -> Unit
) {
    val isSelfAccount = target is PeykQrTarget.AccountQr && target.peerId == localPeerId

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
            .widthIn(max = 520.dp)
            .testTag("qr_scan_result_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (target) {
                    is PeykQrTarget.AccountQr -> {
                        PeerAvatar(
                            name = target.displayName,
                            colorIndex = target.peerId.hashCode(),
                            size = 52.dp
                        )
                    }
                    is PeykQrTarget.RoomQr -> {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (target.chatType == ChatType.CHANNEL) Icons.Filled.Campaign else Icons.Filled.Groups,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.QrCode2,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val badgeText = when (target) {
                        is PeykQrTarget.AccountQr -> if (isSelfAccount) "اکانت شخصی خود شما" else "اکانت کاربر پیک"
                        is PeykQrTarget.RoomQr -> when {
                            target.chatType == ChatType.CHANNEL && target.isPublic -> "کانال عمومی پیک"
                            target.chatType == ChatType.CHANNEL -> "کانال خصوصی پیک"
                            target.isPublic -> "گروه عمومی پیک"
                            else -> "گروه خصوصی پیک"
                        }
                        is PeykQrTarget.InviteSlugQr -> "لینک دعوت پیک"
                        null -> "QR کد عمومی"
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when (target) {
                                is PeykQrTarget.AccountQr -> Icons.Filled.Person
                                is PeykQrTarget.RoomQr -> Icons.Filled.CheckCircle
                                else -> Icons.Filled.QrCode2
                            },
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                    }
                    Text(
                        text = when (target) {
                            is PeykQrTarget.AccountQr -> target.displayName
                            is PeykQrTarget.RoomQr -> target.title
                            is PeykQrTarget.InviteSlugQr -> target.inviteLink
                            null -> rawValue
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaLine = when (target) {
                        is PeykQrTarget.AccountQr -> buildString {
                            if (target.wifiDeviceName.isNotBlank()) append("دستگاه: ${target.wifiDeviceName}")
                            if (target.peerId.isNotBlank()) {
                                if (isNotEmpty()) append(" • ")
                                append("شناسه ${target.peerId.take(8)}")
                            }
                        }
                        is PeykQrTarget.RoomQr -> buildString {
                            if (target.description.isNotBlank()) append(target.description)
                            else if (target.hostName.isNotBlank()) append("میزبان: ${target.hostName}")
                            else if (target.inviteLink.isNotBlank()) append(target.inviteLink)
                        }
                        else -> ""
                    }
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val ctaLabel = when (target) {
                is PeykQrTarget.AccountQr -> if (isSelfAccount) "اکانت خودتان" else "اتصال و گفتگو"
                is PeykQrTarget.RoomQr -> if (target.chatType == ChatType.CHANNEL) "عضویت در کانال" else "عضویت در گروه"
                is PeykQrTarget.InviteSlugQr -> "جستجو / کپی"
                null -> "کپی متن"
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackResultButtons = maxWidth < 300.dp
                if (stackResultButtons) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onActionClick(target) },
                            enabled = !isBusy && !isSelfAccount,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = onAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("qr_confirm_action_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = onAccent
                                )
                            } else {
                                val ctaIcon = if (target == null) Icons.Filled.ContentCopy else Icons.Filled.CheckCircle
                                Icon(ctaIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = ctaLabel,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = onRescan,
                            enabled = !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("qr_rescan_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "اسکن مجدد",
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRescan,
                            enabled = !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(0.95f)
                                .heightIn(min = 48.dp)
                                .testTag("qr_rescan_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "اسکن مجدد",
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = { onActionClick(target) },
                            enabled = !isBusy && !isSelfAccount,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = onAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.3f)
                                .heightIn(min = 48.dp)
                                .testTag("qr_confirm_action_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = onAccent
                                )
                            } else {
                                val ctaIcon = if (target == null) Icons.Filled.ContentCopy else Icons.Filled.CheckCircle
                                Icon(ctaIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = ctaLabel,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
