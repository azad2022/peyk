package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.InstalledGameEntity
import com.example.games.PeykGameStandardSpec
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.SpotlightTourState
import com.example.ui.spotlight.rememberGamesHubSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.GameLaunchMode
import com.example.ui.viewmodel.GamesHubUiState
import kotlinx.coroutines.launch
import java.io.File

private val ArcadeCardDarkTop = Color(0xFF0B1526)
private val ArcadeCardDarkBottom = Color(0xFF13243E)
private val ArcadeCyan = Color(0xFF38BDF8)
private val AiStudioViolet = Color(0xFFA855F7)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesHubScreen(
    uiState: GamesHubUiState,
    onBack: () -> Unit,
    onImportPackageUri: (android.net.Uri) -> Unit,
    onInstallSampleGame: () -> Unit,
    onShareSampleTemplate: () -> Unit,
    onLaunchTicTacToe: (GameLaunchMode) -> Unit,
    onLaunchCustomGame: (InstalledGameEntity, multiplayer: Boolean) -> Unit,
    onShareInstalledGame: (InstalledGameEntity) -> Unit,
    onUninstallGame: (String) -> Unit,
    onOpenGuide: () -> Unit,
    onClearFeedback: () -> Unit,
    onLaunchNeonCity: (GameLaunchMode, Int) -> Unit = { _, _ -> },
    completedSpotlightSections: Set<String> = emptySet(),
    isPreferencesHydrated: Boolean = false,
    onCompleteSpotlightSection: (String) -> Unit = {}
) {
    val palette = LocalChatPalette.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var pendingDeleteGame by remember { mutableStateOf<InstalledGameEntity?>(null) }
    var showAiCreatorSheet by remember { mutableStateOf(false) }
    var spotlightRestartTrigger by remember { mutableLongStateOf(0L) }

    val spotlightSteps = rememberGamesHubSpotlightSteps()
    val spotlightState = rememberSpotlightTourState(
        steps = spotlightSteps,
        onPersistCompleted = { onCompleteSpotlightSection(PeykSpotlightSections.GAMES_HUB) }
    )
    SectionSpotlightAutoLauncher(
        sectionId = PeykSpotlightSections.GAMES_HUB,
        spotlightState = spotlightState,
        completedSections = completedSpotlightSections,
        isPreferencesHydrated = isPreferencesHydrated,
        restartTrigger = spotlightRestartTrigger
    )

    val packagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onImportPackageUri)
    }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onClearFeedback()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .spotlightOverlayRoot(spotlightState)
    ) {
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
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("games_hub_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "مرکز بازی‌های آفلاین پیک",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (uiState.connection.isSocketConnected) OnlineGreen
                                        else palette.topBarContent.copy(alpha = 0.55f)
                                    )
                            )
                            val connSub = if (uiState.connection.isSocketConnected) {
                                "متصل به ${uiState.connection.peerName} (${uiState.connection.connectedPeerCount})"
                            } else {
                                "آفلاین • تک‌گوشی یا Wi-Fi Direct"
                            }
                            Text(
                                text = connSub,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.topBarContent.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { spotlightRestartTrigger++ },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("games_hub_spotlight_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.TipsAndUpdates,
                            contentDescription = stringResource(R.string.spotlight_button_cd)
                        )
                    }
                    IconButton(
                        onClick = onOpenGuide,
                        modifier = Modifier
                            .size(48.dp)
                            .spotlightTarget(spotlightState, "games_hub_guide_button")
                            .testTag("games_hub_guide_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = "راهنمای استاندارد بازی"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .testTag("games_hub_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (uiState.isImporting) {
                item {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }

            // 0. Flagship Neon City 3D Flight Race Card (4 Themes, 60fps, 2-4 Players)
            item {
                FeaturedNeonCityCard(
                    accent = palette.accent,
                    onLaunchNeonCity = onLaunchNeonCity,
                    spotlightState = spotlightState
                )
            }

            // 1. Featured Built-In Tic-Tac-Toe Card (Clean, Scannable, Zero Clutter)
            item {
                FeaturedTicTacToeCard(
                    accent = palette.accent,
                    onLaunchTicTacToe = onLaunchTicTacToe,
                    spotlightState = spotlightState
                )
            }

            // 2. Sleek 3-Action Studio Strip (Replaces cluttered wall of text)
            item {
                QuickGameStudioBar(
                    accent = palette.accent,
                    onImportFile = { packagePickerLauncher.launch(arrayOf("*/*")) },
                    onInstallSample = onInstallSampleGame,
                    onOpenAiStudio = { showAiCreatorSheet = true },
                    spotlightState = spotlightState
                )
            }

            // 3. Installed Custom Games Library Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .spotlightTarget(spotlightState, "games_library_header")
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "کتابخانه بازی‌های شما",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = palette.accent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "${uiState.installedGames.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = palette.accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    TextButton(
                        onClick = onOpenGuide,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "استاندارد peykgame",
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            if (uiState.installedGames.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .testTag("no_custom_games_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.accent.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SportsEsports,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "هنوز بازی اختصاصی نصب نکرده‌اید",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "از نوار بالا «بازی نمونه» را نصب کنید یا فایل .peykgame وارد نمایید.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                items(uiState.installedGames, key = { it.gameId }) { game ->
                    InstalledGameCard(
                        game = game,
                        accentColor = palette.accent,
                        onPlayMultiplayer = { onLaunchCustomGame(game, true) },
                        onPlayLocal = { onLaunchCustomGame(game, false) },
                        onShare = { onShareInstalledGame(game) },
                        onDelete = { pendingDeleteGame = game }
                    )
                }
            }
        }
    }

    if (showAiCreatorSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAiCreatorSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            AiGameCreatorSheetContent(
                accent = palette.accent,
                onAccent = palette.onAccent,
                onCopyPrompt = {
                    clipboard.setText(AnnotatedString(PeykGameStandardSpec.AI_PROMPT_TEMPLATE))
                    showAiCreatorSheet = false
                    scope.launch {
                        snackbarHostState.showSnackbar("پرامپت استاندارد ساخت بازی کپی شد!")
                    }
                },
                onShareSampleTemplate = {
                    showAiCreatorSheet = false
                    onShareSampleTemplate()
                },
                onImportPackage = {
                    showAiCreatorSheet = false
                    packagePickerLauncher.launch(arrayOf("*/*"))
                }
            )
        }
    }

    pendingDeleteGame?.let { targetGame ->
        AlertDialog(
            onDismissRequest = { pendingDeleteGame = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurface,
            title = { Text("حذف بازی") },
            text = { Text("آیا مطمئن هستید که می‌خواهید بازی «${targetGame.title}» را حذف کنید؟") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUninstallGame(targetGame.gameId)
                        pendingDeleteGame = null
                    },
                    modifier = Modifier.testTag("confirm_delete_game_button")
                ) {
                    Text("حذف", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteGame = null }) {
                    Text("انصراف")
                }
            }
        )
    }

        PeykCenterNoticeHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.Center)
        )

        SpotlightTourOverlay(state = spotlightState)
    }
}

@Composable
private fun MiniNeonCityEmblem() {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF070A1C), Color(0xFF231144))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Cyber sun
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFFE066), Color(0xFFFF2A85))
                ),
                radius = w * 0.24f,
                center = Offset(w * 0.50f, h * 0.42f)
            )
            // Neon skyscrapers flanking corridor
            drawRect(Color(0xFF10203F), Offset(w * 0.08f, h * 0.46f), Size(w * 0.20f, h * 0.54f))
            drawLine(Color(0xFF00E5FF), Offset(w * 0.08f, h * 0.46f), Offset(w * 0.28f, h * 0.46f), strokeWidth = 2.4f)
            drawRect(Color(0xFF1A153F), Offset(w * 0.72f, h * 0.36f), Size(w * 0.20f, h * 0.64f))
            drawLine(Color(0xFFFF2A85), Offset(w * 0.72f, h * 0.36f), Offset(w * 0.92f, h * 0.36f), strokeWidth = 2.4f)
            // Energy ring
            drawCircle(
                color = Color(0xFFFFCA3A),
                radius = w * 0.20f,
                center = Offset(w * 0.50f, h * 0.54f),
                style = Stroke(width = 2.6f)
            )
            // Origami Cyber-Jet silhouette
            val jet = Path().apply {
                moveTo(w * 0.50f, h * 0.48f)
                lineTo(w * 0.68f, h * 0.80f)
                lineTo(w * 0.50f, h * 0.71f)
                lineTo(w * 0.32f, h * 0.80f)
                close()
            }
            drawPath(jet, Color.White)
            drawPath(jet, Color(0xFF00E5FF), style = Stroke(width = 1.6f))
        }
    }
}

@Composable
private fun FeaturedNeonCityCard(
    accent: Color,
    onLaunchNeonCity: (GameLaunchMode, Int) -> Unit,
    spotlightState: SpotlightTourState? = null
) {
    val cyberGold = Color(0xFFFFCA3A)
    var botRaceCount by remember { mutableIntStateOf(4) }
    val onAccent = LocalChatPalette.current.onAccent

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(1.2.dp, cyberGold.copy(alpha = 0.48f)),
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .then(
                if (spotlightState != null) {
                    Modifier.spotlightTarget(spotlightState, "builtin_neon_city_card")
                } else {
                    Modifier
                }
            )
            .testTag("builtin_neon_city_card")
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF0A0F1E), Color(0xFF1A1438), Color(0xFF102542))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MiniNeonCityEmblem()

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "پرواز شهر نئونی ۳بعدی",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = cyberGold.copy(alpha = 0.20f),
                                border = BorderStroke(1.dp, cyberGold.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = "۴ تم • ۶۰ فریم",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cyberGold,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "عبور از میان برج‌های نئونی، شکار حلقه‌های کمبو، سپر برخورد و ۴ تم رنگی",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "تعداد رقیب در مسابقه:",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.weight(1f)
                    )
                    listOf(2 to "۲ خلبان", 4 to "۴ خلبان").forEach { (count, label) ->
                        val selected = botRaceCount == count
                        Surface(
                            onClick = { botRaceCount = count },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) cyberGold.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, if (selected) cyberGold else Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("neon_city_count_${count}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) cyberGold else Color.White.copy(alpha = 0.85f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = { onLaunchNeonCity(GameLaunchMode.MULTIPLAYER_P2P, 4) },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("play_neon_multiplayer_button")
                ) {
                    Icon(Icons.Filled.WifiTethering, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "مسابقه هم‌زمان با Wi-Fi Direct (۲ تا ۴ نفر)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.SmartToy,
                        label = "مسابقه با ربات ($botRaceCount×)",
                        iconTint = cyberGold,
                        onClick = { onLaunchNeonCity(GameLaunchMode.VS_BOT, botRaceCount) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_neon_bot_button")
                    )
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.PlayArrow,
                        label = "پرواز آزاد آفلاین",
                        iconTint = ArcadeCyan,
                        onClick = { onLaunchNeonCity(GameLaunchMode.LOCAL_TWO_PLAYER, 2) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_neon_local_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturedTicTacToeCard(
    accent: Color,
    onLaunchTicTacToe: (GameLaunchMode) -> Unit,
    spotlightState: SpotlightTourState? = null
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, ArcadeCyan.copy(alpha = 0.24f)),
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .then(
                if (spotlightState != null) {
                    Modifier.spotlightTarget(spotlightState, "builtin_tictactoe_card")
                } else {
                    Modifier
                }
            )
            .testTag("builtin_tictactoe_card")
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        colors = listOf(ArcadeCardDarkTop, ArcadeCardDarkBottom)
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    MiniTicTacToeBoardEmblem(accent = accent)

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "دوز حرفه‌ای",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = OnlineGreen.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, OnlineGreen.copy(alpha = 0.50f))
                            ) {
                                Text(
                                    text = "۳×۳ • ۴×۴",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnlineGreen,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "رقابت مستقیم با دوستان یا تمرین آفلاین با هوش مصنوعی",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.76f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Primary Mode CTA
                val onAccent = LocalChatPalette.current.onAccent
                Button(
                    onClick = { onLaunchTicTacToe(GameLaunchMode.MULTIPLAYER_P2P) },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("play_ttt_multiplayer_button")
                ) {
                    Icon(Icons.Filled.WifiTethering, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "بازی دونفره با Wi-Fi Direct",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Secondary Quick Mode Tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.SmartToy,
                        label = "با ربات هوشمند",
                        iconTint = ArcadeCyan,
                        onClick = { onLaunchTicTacToe(GameLaunchMode.VS_BOT) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_ttt_bot_button")
                    )
                    ArcadeSecondaryModeButton(
                        icon = Icons.Filled.Group,
                        label = "دونفره روی گوشی",
                        iconTint = OnlineGreen,
                        onClick = { onLaunchTicTacToe(GameLaunchMode.LOCAL_TWO_PLAYER) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("play_ttt_local_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun ArcadeSecondaryModeButton(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MiniTicTacToeBoardEmblem(accent: Color) {
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(34.dp)) {
            val w = size.width
            val h = size.height
            val gridColor = Color.White.copy(alpha = 0.28f)
            // 2x2 grid lines
            drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(gridColor, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(gridColor, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), strokeWidth = 2f, cap = StrokeCap.Round)

            // X mark at top-left cell
            val pad = w * 0.08f
            val cell = w / 3f
            drawLine(
                color = ArcadeCyan,
                start = Offset(pad, pad),
                end = Offset(cell - pad, cell - pad),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = ArcadeCyan,
                start = Offset(cell - pad, pad),
                end = Offset(pad, cell - pad),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )

            // X mark at center cell
            drawLine(
                color = accent,
                start = Offset(cell + pad, cell + pad),
                end = Offset(2f * cell - pad, 2f * cell - pad),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = accent,
                start = Offset(2f * cell - pad, cell + pad),
                end = Offset(cell + pad, 2f * cell - pad),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )

            // O mark at top-right cell
            drawCircle(
                color = OnlineGreen,
                radius = cell * 0.28f,
                center = Offset(2.5f * cell, 0.5f * cell),
                style = Stroke(width = 2.6f)
            )
        }
    }
}

@Composable
private fun QuickGameStudioBar(
    accent: Color,
    onImportFile: () -> Unit,
    onInstallSample: () -> Unit,
    onOpenAiStudio: () -> Unit,
    spotlightState: SpotlightTourState? = null
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .then(
                if (spotlightState != null) {
                    Modifier.spotlightTarget(spotlightState, "games_studio_bar")
                } else {
                    Modifier
                }
            )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Extension,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "افزودن یا ساخت بازی جدید",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = ".peykgame",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioQuickActionTile(
                    icon = Icons.Filled.AddCircleOutline,
                    label = "وارد کردن فایل",
                    tint = accent,
                    onClick = onImportFile,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("import_peykgame_button")
                )
                StudioQuickActionTile(
                    icon = Icons.Filled.SportsEsports,
                    label = "بازی نمونه",
                    tint = OnlineGreen,
                    onClick = onInstallSample,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("install_sample_game_button")
                )
                StudioQuickActionTile(
                    icon = Icons.Filled.AutoAwesome,
                    label = "ساخت با AI",
                    tint = AiStudioViolet,
                    onClick = onOpenAiStudio,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_ai_game_studio_button")
                )
            }
        }
    }
}

@Composable
private fun StudioQuickActionTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = tint.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.28f)),
        modifier = modifier
            .heightIn(min = 66.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AiGameCreatorSheetContent(
    accent: Color,
    onAccent: Color,
    onCopyPrompt: () -> Unit,
    onShareSampleTemplate: () -> Unit,
    onImportPackage: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(AiStudioViolet.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = AiStudioViolet,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "استودیو ساخت بازی با هوش مصنوعی",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "با ChatGPT، Claude یا Gemini بازی آفلاین بسازید",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "۱. پرامپت استاندارد را کپی کرده و نام بازی دلخواه (مثلاً مارپله، اسم‌فامیل یا سنگ‌کاغذقیچی) را به هوش مصنوعی بدهید.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "۲. فایل خروجی ZIP را با پسوند .peykgame یا .zip ذخیره کنید.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "۳. فایل را در پیک وارد کنید تا هنگام دعوت، به‌صورت خودکار برای دوستان هم ارسال شود.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Button(
            onClick = onCopyPrompt,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = onAccent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag("games_copy_ai_prompt_button")
        ) {
            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("کپی پرامپت استاندارد ساخت بازی", fontWeight = FontWeight.Bold)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onShareSampleTemplate,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("share_sample_template_button")
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("خروجی نمونه", fontSize = 12.sp, maxLines = 1)
            }
            OutlinedButton(
                onClick = onImportPackage,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Filled.AddCircleOutline, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("وارد کردن فایل", fontSize = 12.sp, maxLines = 1)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun InstalledGameCard(
    game: InstalledGameEntity,
    accentColor: Color,
    onPlayMultiplayer: () -> Unit,
    onPlayLocal: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("installed_game_card_${game.gameId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    val iconFile = game.iconPath?.let { File(it) }?.takeIf { it.exists() }
                    if (iconFile != null) {
                        AsyncImage(
                            model = iconFile,
                            contentDescription = game.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.SportsEsports,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = game.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val modeLabel = if (game.syncMode == "realtime_state") "هم‌زمان" else "نوبتی"
                    Text(
                        text = "${game.minPlayers} تا ${game.maxPlayers} نفره • $modeLabel • نسخه ${game.version}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "اشتراک‌گذاری بسته بازی")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "حذف بازی",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (game.description.isNotBlank()) {
                Text(
                    text = game.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val onAccent = LocalChatPalette.current.onAccent
                Button(
                    onClick = onPlayMultiplayer,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = onAccent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("play_custom_multiplayer_${game.gameId}")
                ) {
                    Icon(Icons.Filled.WifiTethering, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "بازی دونفره",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onPlayLocal,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("play_custom_local_${game.gameId}")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "اجرای آزمایشی",
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
