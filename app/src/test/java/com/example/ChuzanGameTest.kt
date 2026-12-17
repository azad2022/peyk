package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PeykDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.games.ActiveGameSession
import com.example.games.BUILT_IN_CHUZAN_ID
import com.example.games.ChuzanActionPayload
import com.example.games.ChuzanAi
import com.example.games.ChuzanBoardGraph
import com.example.games.ChuzanCodec
import com.example.games.ChuzanColor
import com.example.games.ChuzanEngine
import com.example.games.ChuzanGameState
import com.example.games.ChuzanMillType
import com.example.games.ChuzanMode
import com.example.games.ChuzanPhase
import com.example.games.ChuzanPlayerStats
import com.example.games.ChuzanWinReason
import com.example.games.GamePlayerInfo
import com.example.games.GameSessionManager
import com.example.games.PeykGamePackageManager
import com.example.p2p.P2pTransportEngine
import com.example.p2p.WifiDirectManager
import com.example.ui.screens.ChuzanGameView
import com.example.ui.screens.GamesHubScreen
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.GameLaunchMode
import com.example.ui.viewmodel.GamesHubUiState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChuzanGameTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: PeykDatabase
    private lateinit var sessionManager: GameSessionManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PeykDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefs = UserPreferencesRepository(context)
        runBlocking { prefs.setDisplayName("شیرکو") }
        val chatRepo = ChatRepository(
            context,
            db.chatDao(),
            db.groupMemberDao(),
            db.messageDao(),
            db.callLogDao()
        )
        val wifi = WifiDirectManager(context)
        val transport = P2pTransportEngine(context, chatRepo, prefs, wifi)
        val pkgMgr = PeykGamePackageManager(context, db.installedGameDao())
        sessionManager = GameSessionManager(transport, prefs, pkgMgr)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `board topology has exactly 24 points, 20 straight mill lines including 4 diagonals, and valid degrees`() {
        assertEquals(24, ChuzanBoardGraph.NODE_COUNT)
        assertEquals(24, ChuzanBoardGraph.nodes.size)
        assertEquals(20, ChuzanBoardGraph.millLines.size)

        assertTrue(listOf(0, 8, 16) in ChuzanBoardGraph.millLines)
        assertTrue(listOf(2, 10, 18) in ChuzanBoardGraph.millLines)
        assertTrue(listOf(4, 12, 20) in ChuzanBoardGraph.millLines)
        assertTrue(listOf(6, 14, 22) in ChuzanBoardGraph.millLines)

        for (i in 0 until 24) {
            val deg = ChuzanBoardGraph.adjacency[i].size
            if (i in 8..15) {
                assertEquals("Middle node $i should have degree 4", 4, deg)
            } else {
                assertEquals("Outer/inner node $i should have degree 3", 3, deg)
            }
            for (n in ChuzanBoardGraph.adjacency[i]) {
                assertTrue("Symmetric edge $n -> $i missing", i in ChuzanBoardGraph.adjacency[n])
            }
        }
    }

    @Test
    fun `diagonal mill triggers capture and allows capturing piece inside opponent mill`() {
        var state = ChuzanEngine.newMatch(
            mode = ChuzanMode.LOCAL_TWO_PLAYER,
            playerOneName = "شیرکو",
            forcedStarter = ChuzanColor.RED
        )
        state = ChuzanEngine.placePiece(state, 0) // R
        state = ChuzanEngine.placePiece(state, 2) // B
        state = ChuzanEngine.placePiece(state, 8) // R
        state = ChuzanEngine.placePiece(state, 3) // B
        state = ChuzanEngine.placePiece(state, 1) // R
        state = ChuzanEngine.placePiece(state, 4) // B forms mill (2,3,4)
        assertEquals(ChuzanPhase.CAPTURE, state.phase)
        state = ChuzanEngine.capturePiece(state, 1)
        assertEquals(ChuzanPhase.PLACEMENT, state.phase)
        assertEquals(ChuzanColor.RED, state.currentTurn)

        // Red places 16 -> forms diagonal mill (0, 8, 16)
        state = ChuzanEngine.placePiece(state, 16)
        assertEquals(ChuzanPhase.CAPTURE, state.phase)
        assertEquals(ChuzanMillType.CHUZ, state.lastMillEvent?.type)
        assertEquals(1, state.redStats.chuzCount)

        // Red can capture node 3 inside Blue's mill (2,3,4)
        val afterCaptureInMill = ChuzanEngine.capturePiece(state, 3)
        assertNull(afterCaptureInMill.board[3])
        assertEquals(1, afterCaptureInMill.redStats.capturedCount)
        assertEquals(1, afterCaptureInMill.blueStats.lostCount)
        assertEquals(ChuzanColor.BLUE, afterCaptureInMill.currentTurn)
    }

    @Test
    fun `double mill doberchuzan grants 2 sequential captures and stops immediately if opponent hits 2 pieces`() {
        val board = MutableList<ChuzanColor?>(24) { null }
        board[1] = ChuzanColor.RED
        board[2] = ChuzanColor.RED
        board[8] = ChuzanColor.RED
        board[16] = ChuzanColor.RED
        board[10] = ChuzanColor.BLUE
        board[12] = ChuzanColor.BLUE
        board[14] = ChuzanColor.BLUE
        board[20] = ChuzanColor.BLUE

        var state = ChuzanGameState(
            mode = ChuzanMode.WIFI_DIRECT,
            board = board,
            phase = ChuzanPhase.PLACEMENT,
            currentTurn = ChuzanColor.RED,
            redStats = ChuzanPlayerStats(ChuzanColor.RED, "شیرکو", inHand = 1, onBoard = 4),
            blueStats = ChuzanPlayerStats(ChuzanColor.BLUE, "آرش", inHand = 0, onBoard = 4)
        )

        state = ChuzanEngine.placePiece(state, 0)
        assertEquals(ChuzanPhase.CAPTURE, state.phase)
        assertEquals(2, state.pendingCaptures)
        assertEquals(ChuzanMillType.DOBER_CHUZAN, state.lastMillEvent?.type)
        assertEquals(2, state.redStats.chuzCount)
        assertEquals(1, state.redStats.doberChuzanCount)

        state = ChuzanEngine.capturePiece(state, 10)
        assertEquals(ChuzanPhase.CAPTURE, state.phase)
        assertEquals(1, state.pendingCaptures)

        state = ChuzanEngine.capturePiece(state, 12)
        assertEquals(ChuzanPhase.GAME_OVER, state.phase)
        assertEquals(ChuzanColor.RED, state.winner)
        assertEquals(ChuzanWinReason.REDUCED_TO_TWO, state.winReason)
    }

    @Test
    fun `breaking and reforming a mill scores again while untouched mills never re-score`() {
        val board = MutableList<ChuzanColor?>(24) { null }
        board[0] = ChuzanColor.RED
        board[1] = ChuzanColor.RED
        board[2] = ChuzanColor.RED
        board[11] = ChuzanColor.RED
        board[20] = ChuzanColor.BLUE
        board[21] = ChuzanColor.BLUE
        board[22] = ChuzanColor.BLUE
        board[14] = ChuzanColor.BLUE

        var state = ChuzanGameState(
            mode = ChuzanMode.LOCAL_TWO_PLAYER,
            board = board,
            phase = ChuzanPhase.MOVEMENT,
            currentTurn = ChuzanColor.RED,
            redStats = ChuzanPlayerStats(ChuzanColor.RED, "قرمز", inHand = 0, onBoard = 4, chuzCount = 1),
            blueStats = ChuzanPlayerStats(ChuzanColor.BLUE, "آبی", inHand = 0, onBoard = 4)
        )

        state = ChuzanEngine.movePiece(state, 11, 12)
        assertEquals(ChuzanPhase.MOVEMENT, state.phase)
        assertEquals(1, state.redStats.chuzCount)

        state = ChuzanEngine.movePiece(state, 14, 15)
        state = ChuzanEngine.movePiece(state, 1, 9)
        state = ChuzanEngine.movePiece(state, 15, 14)
        state = ChuzanEngine.movePiece(state, 9, 1)
        assertEquals(ChuzanPhase.CAPTURE, state.phase)
        assertEquals(2, state.redStats.chuzCount)
    }

    @Test
    fun `flying activates strictly at exact 3 remaining pieces independently per player`() {
        val board = MutableList<ChuzanColor?>(24) { null }
        board[0] = ChuzanColor.RED
        board[4] = ChuzanColor.RED
        board[16] = ChuzanColor.RED
        board[2] = ChuzanColor.BLUE
        board[6] = ChuzanColor.BLUE
        board[18] = ChuzanColor.BLUE
        board[22] = ChuzanColor.BLUE

        var state = ChuzanGameState(
            mode = ChuzanMode.LOCAL_TWO_PLAYER,
            board = board,
            phase = ChuzanPhase.MOVEMENT,
            currentTurn = ChuzanColor.RED,
            redStats = ChuzanPlayerStats(ChuzanColor.RED, "قرمز", inHand = 0, onBoard = 3),
            blueStats = ChuzanPlayerStats(ChuzanColor.BLUE, "آبی", inHand = 0, onBoard = 4)
        )

        assertTrue(state.isCurrentPlayerFlying())
        state = ChuzanEngine.movePiece(state, 0, 20)
        assertEquals(ChuzanColor.RED, state.board[20])
        assertEquals(ChuzanColor.BLUE, state.currentTurn)

        assertFalse(state.isCurrentPlayerFlying())
        val unchanged = ChuzanEngine.movePiece(state, 2, 13)
        assertEquals(state, unchanged)
    }

    @Test
    fun `player with zero legal moves in movement phase loses immediately`() {
        val board = MutableList<ChuzanColor?>(24) { null }
        board[0] = ChuzanColor.BLUE
        board[2] = ChuzanColor.BLUE
        board[16] = ChuzanColor.BLUE
        board[18] = ChuzanColor.BLUE
        listOf(1, 3, 8, 10, 17, 19, 23, 15).forEach { board[it] = ChuzanColor.RED }

        val state = ChuzanGameState(
            mode = ChuzanMode.LOCAL_TWO_PLAYER,
            board = board,
            phase = ChuzanPhase.MOVEMENT,
            currentTurn = ChuzanColor.RED,
            redStats = ChuzanPlayerStats(ChuzanColor.RED, "قرمز", inHand = 0, onBoard = 8),
            blueStats = ChuzanPlayerStats(ChuzanColor.BLUE, "آبی", inHand = 0, onBoard = 4)
        )

        val endState = ChuzanEngine.movePiece(state, 15, 7)
        assertEquals(ChuzanPhase.GAME_OVER, endState.phase)
        assertEquals(ChuzanColor.RED, endState.winner)
        assertEquals(ChuzanWinReason.NO_LEGAL_MOVES, endState.winReason)
    }

    @Test
    fun `ChuzanCodec round-trips full game state and actions cleanly for Wi-Fi Direct sync`() {
        val state = ChuzanEngine.newMatch(
            mode = ChuzanMode.WIFI_DIRECT,
            playerOneName = "شیرکو",
            playerTwoName = "دارا",
            forcedStarter = ChuzanColor.BLUE
        ).let { ChuzanEngine.placePiece(it, 10) }

        val encoded = ChuzanCodec.encodeState(state)
        val decoded = ChuzanCodec.decodeState(encoded)
        assertEquals(state, decoded)

        val action = ChuzanActionPayload(type = "TAP_NODE", nodeId = 18)
        val decodedAction = ChuzanCodec.decodeAction(ChuzanCodec.encodeAction(action))
        assertEquals(action, decodedAction)
    }

    @Test
    fun `strategic AI completes immediate mill or blocks urgent threat`() {
        val board = MutableList<ChuzanColor?>(24) { null }
        board[0] = ChuzanColor.BLUE
        board[8] = ChuzanColor.BLUE
        board[1] = ChuzanColor.RED
        board[9] = ChuzanColor.RED

        val state = ChuzanGameState(
            mode = ChuzanMode.VS_AI,
            board = board,
            phase = ChuzanPhase.PLACEMENT,
            currentTurn = ChuzanColor.BLUE,
            redStats = ChuzanPlayerStats(ChuzanColor.RED, "شیرکو", inHand = 10, onBoard = 2),
            blueStats = ChuzanPlayerStats(ChuzanColor.BLUE, "هوش مصنوعی", inHand = 10, onBoard = 2)
        )

        assertEquals(16, ChuzanAi.choosePlacement(state, Random(42)))

        val blockBoard = MutableList<ChuzanColor?>(24) { null }
        blockBoard[4] = ChuzanColor.RED
        blockBoard[5] = ChuzanColor.RED
        blockBoard[10] = ChuzanColor.BLUE
        assertEquals(6, ChuzanAi.choosePlacement(state.copy(board = blockBoard), Random(42)))
    }

    @Test
    fun `GamesHubScreen displays Chuzan Wi-Fi Direct, Bot, and Local buttons without name prompts`() {
        val launched = mutableListOf<GameLaunchMode>()
        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GamesHubScreen(
                        uiState = GamesHubUiState(),
                        onBack = {},
                        onImportPackageUri = {},
                        onInstallSampleGame = {},
                        onShareSampleTemplate = {},
                        onLaunchTicTacToe = {},
                        onLaunchChuzan = { launched.add(it) },
                        onLaunchCustomGame = { _, _ -> },
                        onShareInstalledGame = {},
                        onUninstallGame = {},
                        onOpenGuide = {},
                        onClearFeedback = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("builtin_chuzan_card").assertIsDisplayed()
        composeRule.onNodeWithTag("play_chuzan_multiplayer_button").performClick()
        composeRule.onNodeWithTag("play_chuzan_bot_button").performClick()
        composeRule.onNodeWithTag("play_chuzan_local_button").performClick()

        assertEquals(
            listOf(
                GameLaunchMode.MULTIPLAYER_P2P,
                GameLaunchMode.VS_BOT,
                GameLaunchMode.LOCAL_TWO_PLAYER
            ),
            launched
        )
    }

    @Test
    fun `ChuzanGameView preserves exact LTR board geometry under RTL, shows user name, chuz banner, and replay`() {
        val session = ActiveGameSession(
            sessionId = "local_chuzan_test",
            gameId = BUILT_IN_CHUZAN_ID,
            gameTitle = "چوزان",
            isBuiltIn = true,
            isLocalOnly = true,
            isBotMode = false,
            myPeerId = "local_p1",
            myName = "شیرکو",
            hostPeerId = "local_p1",
            isHost = true,
            syncMode = "turn_based",
            minPlayers = 2,
            maxPlayers = 2,
            players = listOf(
                GamePlayerInfo("local_p1", "شیرکو", 0, isHost = true),
                GamePlayerInfo("local_p2", "بازیکن دوم", 1, isHost = false)
            ),
            turnPeerId = "local_p1"
        )

        val board = MutableList<ChuzanColor?>(24) { null }
        board[0] = ChuzanColor.RED
        board[1] = ChuzanColor.RED
        board[20] = ChuzanColor.RED
        board[10] = ChuzanColor.BLUE
        board[12] = ChuzanColor.BLUE
        board[14] = ChuzanColor.BLUE

        val nearWinState = ChuzanGameState(
            mode = ChuzanMode.LOCAL_TWO_PLAYER,
            board = board,
            phase = ChuzanPhase.PLACEMENT,
            currentTurn = ChuzanColor.RED,
            redStats = ChuzanPlayerStats(ChuzanColor.RED, "شیرکو", inHand = 1, onBoard = 3),
            blueStats = ChuzanPlayerStats(ChuzanColor.BLUE, "بازیکن دوم", inHand = 0, onBoard = 3)
        )

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ChuzanGameView(
                        session = session,
                        sessionManager = sessionManager,
                        initialForcedState = nearWinState
                    )
                }
            }
        }

        // Verify user's Peyk display name appears automatically without any form
        composeRule.onNodeWithTag("chuzan_red_stats_card").assertIsDisplayed()
        composeRule.onNodeWithTag("chuzan_blue_stats_card").assertIsDisplayed()
        composeRule.onNodeWithTag("chuzan_turn_timer").assertIsDisplayed()

        // CRITICAL RTL REGRESSION CHECK:
        // Under RTL root layout, node 0 (top-left) MUST still be physically to the LEFT of node 2 (top-right)!
        val bounds0 = composeRule.onNodeWithTag("chuzan_node_0").getBoundsInRoot()
        val bounds2 = composeRule.onNodeWithTag("chuzan_node_2").getBoundsInRoot()
        val bounds7 = composeRule.onNodeWithTag("chuzan_node_7").getBoundsInRoot()
        val bounds3 = composeRule.onNodeWithTag("chuzan_node_3").getBoundsInRoot()
        assertTrue("node 0 must be physically left of node 2 even in RTL", bounds0.left < bounds2.left)
        assertTrue("node 7 must be physically left of node 3 even in RTL", bounds7.left < bounds3.left)

        // Prohibited UI must not exist
        composeRule.onAllNodesWithText("برگشت حرکت").assertCountEquals(0)
        composeRule.onAllNodesWithText("رد کردن نوبت").assertCountEquals(0)

        // Tap node 2 -> forms mill (0,1,2) -> «چوز!» banner appears
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("chuzan_node_2").performClick()
        repeat(4) { composeRule.mainClock.advanceTimeBy(50L) }
        composeRule.onNodeWithText("چوز! شیرکو یک مهره حریف را برای حذف انتخاب کند").assertIsDisplayed()
        composeRule.onNodeWithTag("chuzan_chuz_banner").assertIsDisplayed()

        // Capture node 10 -> Blue drops to 2 -> Game Over overlay displays winner + ONLY «بازی مجدد»
        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithTag("chuzan_node_10").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chuzan_gameover_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("برنده: شیرکو (قرمز)").assertIsDisplayed()
        composeRule.onNodeWithTag("chuzan_replay_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chuzan_gameover_overlay").assertDoesNotExist()
        assertNotNull(composeRule.onNodeWithTag("chuzan_turn_timer"))
    }

    @Test
    fun `tapping a piece in movement phase previews legal destination points only`() {
        val session = ActiveGameSession(
            sessionId = "local_chuzan_preview_test",
            gameId = BUILT_IN_CHUZAN_ID,
            gameTitle = "چوزان",
            isBuiltIn = true,
            isLocalOnly = true,
            isBotMode = false,
            myPeerId = "local_p1",
            myName = "شیرکو",
            hostPeerId = "local_p1",
            isHost = true,
            syncMode = "turn_based",
            minPlayers = 2,
            maxPlayers = 2,
            players = listOf(
                GamePlayerInfo("local_p1", "شیرکو", 0, isHost = true),
                GamePlayerInfo("local_p2", "دارا", 1, isHost = false)
            ),
            turnPeerId = "local_p1"
        )

        val board = MutableList<ChuzanColor?>(24) { null }
        board[0] = ChuzanColor.RED
        board[3] = ChuzanColor.RED
        board[5] = ChuzanColor.RED
        board[12] = ChuzanColor.RED
        board[1] = ChuzanColor.BLUE // blocks node 1 adjacent to node 0
        board[18] = ChuzanColor.BLUE
        board[20] = ChuzanColor.BLUE
        board[22] = ChuzanColor.BLUE

        val moveState = ChuzanGameState(
            mode = ChuzanMode.LOCAL_TWO_PLAYER,
            board = board,
            phase = ChuzanPhase.MOVEMENT,
            currentTurn = ChuzanColor.RED,
            redStats = ChuzanPlayerStats(ChuzanColor.RED, "شیرکو", inHand = 0, onBoard = 4),
            blueStats = ChuzanPlayerStats(ChuzanColor.BLUE, "دارا", inHand = 0, onBoard = 4)
        )

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ChuzanGameView(
                        session = session,
                        sessionManager = sessionManager,
                        initialForcedState = moveState
                    )
                }
            }
        }

        // Before selecting a piece, node 7 and node 8 are plain empty points
        composeRule.onNodeWithTag("chuzan_node_7").assertContentDescriptionEquals("خانه 7 خالی")
        composeRule.onNodeWithTag("chuzan_node_8").assertContentDescriptionEquals("خانه 8 خالی")

        // Tap RED piece at node 0 (neighbors are 1[occupied by BLUE], 7[empty], 8[empty])
        composeRule.onNodeWithTag("chuzan_node_0").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chuzan_node_7").assertContentDescriptionEquals("خانه 7 مقصد مجاز")
        composeRule.onNodeWithTag("chuzan_node_8").assertContentDescriptionEquals("خانه 8 مقصد مجاز")
        composeRule.onNodeWithTag("chuzan_node_1").assertContentDescriptionEquals("خانه 1 مهره آبی")
        composeRule.onNodeWithTag("chuzan_node_2").assertContentDescriptionEquals("خانه 2 خالی")
    }
}
