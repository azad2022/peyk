package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.games.BUILT_IN_CHESS_ID
import com.example.games.BUILT_IN_CHUZAN_ID
import com.example.games.BUILT_IN_LASERTAG_AR_ID
import com.example.games.BUILT_IN_LIGHT_WARS_AR_ID
import com.example.games.GameSessionManager
import com.example.ui.components.Chess3DGameView
import com.example.ui.components.GameDebugConsoleOverlay
import com.example.ui.components.LaserTagArGameView
import com.example.ui.components.LightWarsArGameView
import com.example.ui.components.SandboxedGameWebView
import com.example.ui.components.TicTacToeGameView
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.WarningContentDark

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamePlayScreen(
    sessionManager: GameSessionManager,
    onExit: () -> Unit
) {
    val palette = LocalChatPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val session by sessionManager.activeSession.collectAsStateWithLifecycle()
    val consoleLogs by sessionManager.consoleLogs.collectAsStateWithLifecycle()
    val telemetry by sessionManager.telemetry.collectAsStateWithLifecycle()
    var showDebugConsole by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }

    val keepScreenOn = session?.keepScreenOn ?: true
    val desiredOrientation = session?.orientation ?: "any"
    val isLightWarsAr = session?.gameId == BUILT_IN_LIGHT_WARS_AR_ID
    val isLaserTagAr = session?.gameId == BUILT_IN_LASERTAG_AR_ID
    val isFullscreen = (session?.fullscreen ?: false) || isLightWarsAr || isLaserTagAr

    // Wake lock & dynamic orientation control driven by manifest / JS SDK
    DisposableEffect(activity, keepScreenOn, desiredOrientation, isFullscreen) {
        val window = activity?.window
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (window != null) {
            if (keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (activity != null) {
            activity.requestedOrientation = when (desiredOrientation) {
                "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
            }
            if (activity != null) {
                activity.requestedOrientation = prevOrientation
            }
        }
    }

    fun requestExit() {
        val active = session
        if (active != null && active.endedSummary == null && !active.hostHasLeft) {
            showExitConfirm = true
        } else {
            sessionManager.leaveSession()
            onExit()
        }
    }

    BackHandler { requestExit() }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("خروج از بازی؟", fontWeight = FontWeight.Bold) },
            text = { Text("آیا مطمئن هستید که می‌خواهید جلسه فعلی بازی را ترک کنید؟") },
            confirmButton = {
                Button(
                    onClick = {
                        showExitConfirm = false
                        sessionManager.leaveSession()
                        onExit()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("game_confirm_exit_button")
                ) { Text("خروج") }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("ادامه بازی") }
            }
        )
    }

    Scaffold(
        contentWindowInsets = if (isFullscreen) WindowInsets(0, 0, 0, 0) else WindowInsets.statusBars,
        topBar = {
            if (!isFullscreen) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.topBarContainer,
                        titleContentColor = palette.topBarContent,
                        navigationIconContentColor = palette.topBarContent,
                        actionIconContentColor = palette.topBarContent
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = { requestExit() },
                            modifier = Modifier.testTag("game_exit_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                contentDescription = "خروج از بازی"
                            )
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = session?.gameTitle ?: "اتاق بازی",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val modeDesc = when {
                                session == null -> "جلسه بازی فعال نیست"
                                session!!.isBotMode -> "بازی با ربات هوشمند"
                                session!!.isLocalOnly -> "بازی محلی روی یک گوشی"
                                session!!.isHost -> "میزبان (${session!!.players.size}/${session!!.maxPlayers} بازیکن)"
                                else -> "متصل به میزبان (${session!!.players.size} بازیکن)"
                            }
                            Text(
                                text = modeDesc,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.topBarContent.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        val rtt = session?.rttMs ?: -1
                        if (rtt >= 0 && session?.isLocalOnly == false) {
                            val rttColor = when {
                                rtt < 80 -> OnlineGreen
                                rtt < 200 -> WarningContentDark
                                else -> Color(0xFFFF6B6B)
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = rttColor.copy(alpha = 0.2f),
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                Text(
                                    text = "${rtt}ms",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = rttColor,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (session != null && !session!!.isBuiltIn) {
                            IconButton(
                                onClick = { showDebugConsole = !showDebugConsole },
                                modifier = Modifier.testTag("game_debug_toggle_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BugReport,
                                    contentDescription = "کنسول توسعه‌دهنده بازی"
                                )
                            }
                            IconButton(
                                onClick = { sessionManager.updateDisplayPreference(fullscreen = true) },
                                modifier = Modifier.testTag("game_fullscreen_toggle_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Fullscreen,
                                    contentDescription = "تمام‌صفحه"
                                )
                            }
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        val currentSession = session
        if (currentSession == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("جلسه بازی به پایان رسیده است.", textAlign = TextAlign.Center)
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onExit,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("بازگشت", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (isFullscreen) Modifier else Modifier.navigationBarsPadding())
        ) {
            if (!isFullscreen) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(currentSession.players, key = { it.peerId }) { player ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (player.peerId == currentSession.myPeerId) {
                                palette.accent.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (player.isReady && !player.isDisconnected) Icons.Filled.CheckCircle else Icons.Filled.HourglassTop,
                                    contentDescription = null,
                                    tint = when {
                                        player.isDisconnected -> WarningContentDark
                                        player.isReady -> OnlineGreen
                                        else -> palette.accent
                                    },
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (player.isHost) "${player.name} (میزبان)" else player.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            if (!isLightWarsAr && (currentSession.isTransferringPackage || !currentSession.transferStatusMessage.isNullOrBlank())) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (currentSession.isTransferringPackage) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Text(
                            text = currentSession.transferStatusMessage ?: "در حال همگام‌سازی بازی...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            if (!currentSession.isBuiltIn && currentSession.endedSummary != null) {
                val summary = currentSession.endedSummary
                Surface(
                    color = OnlineGreen.copy(alpha = 0.16f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(OnlineGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = Color(0xFF042914), modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = summary.summaryText.ifBlank { "برنده: ${summary.winnerName}" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Button(
                            onClick = { sessionManager.requestRematch() },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("game_rematch_button")
                        ) {
                            Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("مسابقه مجدد", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    currentSession.isBuiltIn -> {
                        when (currentSession.gameId) {
                            BUILT_IN_CHESS_ID -> Chess3DGameView(
                                session = currentSession,
                                sessionManager = sessionManager,
                                modifier = Modifier.fillMaxSize()
                            )
                            BUILT_IN_CHUZAN_ID -> ChuzanGameView(
                                session = currentSession,
                                sessionManager = sessionManager,
                                modifier = Modifier.fillMaxSize()
                            )
                            BUILT_IN_LIGHT_WARS_AR_ID -> LightWarsArGameView(
                                session = currentSession,
                                sessionManager = sessionManager,
                                onRequestExit = { requestExit() },
                                modifier = Modifier.fillMaxSize()
                            )
                            BUILT_IN_LASERTAG_AR_ID -> LaserTagArGameView(
                                session = currentSession,
                                sessionManager = sessionManager,
                                onRequestExit = { requestExit() },
                                modifier = Modifier.fillMaxSize()
                            )
                            else -> TicTacToeGameView(
                                session = currentSession,
                                sessionManager = sessionManager,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    currentSession.isTransferringPackage -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = currentSession.transferStatusMessage ?: "در حال دریافت و نصب خودکار بسته بازی...",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    currentSession.installedGame == null -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .padding(24.dp)
                                    .testTag("game_transfer_error_state")
                            ) {
                                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(44.dp))
                                Text(
                                    text = currentSession.transferStatusMessage ?: "فایل بسته بازی روی دستگاه یافت نشد یا دریافت آن ناموفق بود.",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (!currentSession.hostHasLeft && !currentSession.isHost && !currentSession.isLocalOnly) {
                                        Button(
                                            onClick = { sessionManager.retryPackageRequest() },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("retry_package_button")
                                        ) {
                                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("تلاش مجدد", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            sessionManager.leaveSession()
                                            onExit()
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("exit_failed_game_button")
                                    ) {
                                        Text("خروج از اتاق", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        SandboxedGameWebView(
                            session = currentSession,
                            sessionManager = sessionManager,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Floating translucent controls in immersive fullscreen mode
                if (isFullscreen) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0x990D1117),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!currentSession.isBuiltIn) {
                                IconButton(
                                    onClick = { showDebugConsole = !showDebugConsole },
                                    modifier = Modifier.testTag("fullscreen_debug_button")
                                ) {
                                    Icon(Icons.Filled.BugReport, contentDescription = "کنسول توسعه‌دهنده", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                            IconButton(
                                onClick = { sessionManager.updateDisplayPreference(fullscreen = false) },
                                modifier = Modifier.testTag("fullscreen_exit_button")
                            ) {
                                Icon(Icons.Filled.FullscreenExit, contentDescription = "خروج از تمام‌صفحه", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = { requestExit() },
                                modifier = Modifier.testTag("fullscreen_leave_game_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "خروج از بازی", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = showDebugConsole && !currentSession.isBuiltIn,
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    GameDebugConsoleOverlay(
                        telemetry = telemetry,
                        rttMs = currentSession.rttMs,
                        logs = consoleLogs,
                        onClear = { sessionManager.clearConsoleLogs() },
                        onClose = { showDebugConsole = false }
                    )
                }
            }
        }
    }
}
