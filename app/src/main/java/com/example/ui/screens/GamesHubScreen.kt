package com.example.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.InstalledGameEntity
import com.example.games.BUNDLED_PEYK_MENSCH_ID
import com.example.games.BUNDLED_PEYK_RACING_ID
import com.example.games.PeykGameStandardSpec
import com.example.ui.components.PeykCenterNoticeHost
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.spotlight.SectionSpotlightAutoLauncher
import com.example.ui.spotlight.SpotlightTourOverlay
import com.example.ui.spotlight.rememberGamesHubSpotlightSteps
import com.example.ui.spotlight.rememberSpotlightTourState
import com.example.ui.spotlight.spotlightOverlayRoot
import com.example.ui.spotlight.spotlightTarget
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.OnlineGreen
import com.example.ui.viewmodel.GameLaunchMode
import com.example.ui.viewmodel.GamesHubUiState
import kotlinx.coroutines.launch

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
    onLaunchChess: (GameLaunchMode) -> Unit = {},
    onLaunchChuzan: (GameLaunchMode) -> Unit = {},
    onLaunchPeykRacing: (multiplayer: Boolean) -> Unit = {},
    onLaunchPeykMensch: (multiplayer: Boolean) -> Unit = {},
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
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val scrollOffset = if (uiState.isImporting) 1 else 0
    val topBreathingPx = with(density) { 14.dp.roundToPx() }
    val scrollToCard: suspend (Int) -> Unit = remember(listState, scrollOffset, topBreathingPx) {
        { logicalIndex ->
            val targetIndex = logicalIndex + scrollOffset
            val layoutInfo = listState.layoutInfo
            val visibleInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            val safeStart = layoutInfo.viewportStartOffset + topBreathingPx
            val safeEnd = layoutInfo.viewportEndOffset - topBreathingPx
            val alreadyComfortablyVisible = visibleInfo != null &&
                visibleInfo.offset >= safeStart &&
                (visibleInfo.offset + visibleInfo.size) <= safeEnd
            if (!alreadyComfortablyVisible) {
                listState.animateScrollToItem(
                    index = targetIndex,
                    scrollOffset = if (targetIndex > 0) -topBreathingPx else 0
                )
            }
        }
    }

    val spotlightSteps = rememberGamesHubSpotlightSteps(onScrollToItem = scrollToCard)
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

    val packagePickerLauncher = com.example.media.rememberPeykMediaLauncher(
        onUriSelected = onImportPackageUri,
        onPickerUnavailable = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    )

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
        val safeTopPx = with(density) { innerPadding.calculateTopPadding().toPx() }
        LaunchedEffect(safeTopPx) {
            spotlightState.safeContentTopPx = safeTopPx
        }
        LazyColumn(
            state = listState,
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

            // 0. Add / Import / AI Create Game Bar pinned at the top so it never gets buried
            item {
                QuickGameStudioBar(
                    accent = palette.accent,
                    onImportFile = { packagePickerLauncher.launchDocumentPicker(arrayOf("*/*")) },
                    onInstallSample = onInstallSampleGame,
                    onOpenAiStudio = { showAiCreatorSheet = true },
                    spotlightState = spotlightState
                )
            }

            // 1. Flagship 3D Racing Card (PEYK RACING — bundled .peykgame package, WebGL2, 1-4 players)
            item {
                val racingGame = uiState.installedGames.firstOrNull { it.gameId == BUNDLED_PEYK_RACING_ID }
                FeaturedPeykRacingCard(
                    accent = palette.accent,
                    installedGame = racingGame,
                    onLaunchSolo = { onLaunchPeykRacing(false) },
                    onLaunchMultiplayer = { onLaunchPeykRacing(true) },
                    onShare = racingGame?.let { game -> { onShareInstalledGame(game) } }
                )
            }

            // 1b. Flagship 3D Mensch Card (bundled .peykgame package, WebGL2, 1-4 players)
            item {
                val menschGame = uiState.installedGames.firstOrNull { it.gameId == BUNDLED_PEYK_MENSCH_ID }
                FeaturedPeykMenschCard(
                    accent = palette.accent,
                    installedGame = menschGame,
                    onLaunchSolo = { onLaunchPeykMensch(false) },
                    onLaunchMultiplayer = { onLaunchPeykMensch(true) },
                    onShare = menschGame?.let { game -> { onShareInstalledGame(game) } }
                )
            }

            // 2. Traditional Kurdish Chuzan Card (24-point 3-square board, Red vs Blue, Wi-Fi Direct / AI / Local)
            item {
                FeaturedChuzanCard(
                    accent = palette.accent,
                    onLaunchChuzan = onLaunchChuzan,
                    spotlightState = spotlightState
                )
            }

            // 2. Flagship 3D Official Chess Card (FIDE Rules + Tactical AI + P2P)
            item {
                FeaturedChessCard(
                    accent = palette.accent,
                    onLaunchChess = onLaunchChess,
                    spotlightState = spotlightState
                )
            }

            // 3. Featured Built-In Tic-Tac-Toe Card (Clean, Scannable, Zero Clutter)
            item {
                FeaturedTicTacToeCard(
                    accent = palette.accent,
                    onLaunchTicTacToe = onLaunchTicTacToe,
                    spotlightState = spotlightState
                )
            }

            // 3. Installed Custom Games Library Header
            val extraInstalledGames = uiState.installedGames.filterNot {
                it.gameId == BUNDLED_PEYK_RACING_ID || it.gameId == BUNDLED_PEYK_MENSCH_ID
            }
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
                                text = "${extraInstalledGames.size}",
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

            if (extraInstalledGames.isEmpty()) {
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
                items(extraInstalledGames, key = { it.gameId }) { game ->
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
                    packagePickerLauncher.launchDocumentPicker(arrayOf("*/*"))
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


