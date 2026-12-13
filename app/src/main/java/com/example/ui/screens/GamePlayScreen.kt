package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.games.BUILT_IN_BACKGAMMON_ID
import com.example.games.BUILT_IN_CHESS_ID
import com.example.games.GameSessionManager
import com.example.ui.components.Backgammon3DGameView
import com.example.ui.components.Chess3DGameView
import com.example.ui.components.SandboxedGameWebView
import com.example.ui.components.TicTacToeGameView
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamePlayScreen(
    sessionManager: GameSessionManager,
    onExit: () -> Unit
) {
    val palette = LocalChatPalette.current
    val session by sessionManager.activeSession.collectAsStateWithLifecycle()

    BackHandler {
        sessionManager.leaveSession()
        onExit()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.topBarContainer,
                    titleContentColor = palette.topBarContent,
                    navigationIconContentColor = palette.topBarContent,
                    actionIconContentColor = palette.topBarContent
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            sessionManager.leaveSession()
                            onExit()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("game_exit_button")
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
                }
            )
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
                    Text(
                        text = "جلسه بازی به پایان رسیده است.",
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onExit,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent
                        ),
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
                .navigationBarsPadding()
        ) {
            // Connected Players Strip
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
                                imageVector = if (player.isReady) Icons.Filled.CheckCircle else Icons.Filled.HourglassTop,
                                contentDescription = null,
                                tint = if (player.isReady) OnlineGreen else palette.accent,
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

            // Package auto-transfer / room status notice
            if (currentSession.isTransferringPackage || !currentSession.transferStatusMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (currentSession.isTransferringPackage) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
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
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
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
                            modifier = Modifier.weight(1f)
                        )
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
                            BUILT_IN_BACKGAMMON_ID -> {
                                Backgammon3DGameView(
                                    session = currentSession,
                                    sessionManager = sessionManager,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            BUILT_IN_CHESS_ID -> {
                                Chess3DGameView(
                                    session = currentSession,
                                    sessionManager = sessionManager,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            else -> {
                                TicTacToeGameView(
                                    session = currentSession,
                                    sessionManager = sessionManager,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                    currentSession.isTransferringPackage -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = currentSession.transferStatusMessage
                                        ?: "در حال دریافت و نصب خودکار بسته بازی...",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    currentSession.installedGame == null -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .padding(24.dp)
                                    .testTag("game_transfer_error_state")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = currentSession.transferStatusMessage
                                        ?: "فایل بسته بازی روی دستگاه یافت نشد یا دریافت آن ناموفق بود.",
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
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = palette.accent,
                                                contentColor = palette.onAccent
                                            ),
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
            }
        }
    }
}
