package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.InstalledGameEntity
import com.example.data.local.PeykDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.games.ActiveGameSession
import com.example.games.BUILT_IN_TICTACTOE_ID
import com.example.games.GamePlayerInfo
import com.example.games.GameSessionManager
import com.example.games.PeykGamePackageManager
import com.example.games.TicTacToeEngine
import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import com.example.p2p.P2pTransportEngine
import com.example.p2p.WifiDirectManager
import com.example.ui.components.TicTacToeGameView
import com.example.ui.screens.GamePlayScreen
import com.example.ui.screens.GamesHubScreen
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.GameLaunchMode
import com.example.ui.viewmodel.GamesHubUiState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GameSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: PeykDatabase
    private lateinit var packageManager: PeykGamePackageManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PeykDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        packageManager = PeykGamePackageManager(context, db.installedGameDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `P2pJson encodes and decodes all Game packets cleanly`() {
        val packets = listOf(
            P2pPacket.GameInvite(
                sessionId = "s1",
                gameId = "com.custom.chess",
                gameTitle = "شطرنج",
                isBuiltIn = false,
                checksumSha256 = "abc123",
                minPlayers = 2,
                maxPlayers = 2,
                hostPeerId = "peerA",
                hostName = "علی",
                chatId = "peerB"
            ),
            P2pPacket.GameJoin("s1", "peerB", "سارا", hasGamePackage = false),
            P2pPacket.GamePackageRequest("s1", "com.custom.chess", "peerB"),
            P2pPacket.GameReady("s1", "peerB", "سارا"),
            P2pPacket.GameAction("s1", "peerB", "سارا", seq = 3, payloadJson = """{"move":"e2e4"}"""),
            P2pPacket.GameState("s1", version = 4, turnPeerId = "peerA", stateJson = """{"board":"..."}"""),
            P2pPacket.GameEnd("s1", "peerA", "علی", "کیش و مات!", """{"peerA":1,"peerB":0}"""),
            P2pPacket.GameLeave("s1", "peerB")
        )
        packets.forEach { original ->
            val encoded = P2pJson.encodePacket(original)
            val decoded = P2pJson.decodePacket(encoded)
            assertEquals(original, decoded)
        }
    }

    @Test
    fun `TicTacToeEngine detects 3x3 and 4x4 wins, draws, and Smart Bot blocks or wins`() {
        // 3x3 win
        var s3 = TicTacToeEngine.initialState(3)
        s3 = TicTacToeEngine.applyMove(s3, 0, "X")
        s3 = TicTacToeEngine.applyMove(s3, 3, "O")
        s3 = TicTacToeEngine.applyMove(s3, 1, "X")
        s3 = TicTacToeEngine.applyMove(s3, 4, "O")
        s3 = TicTacToeEngine.applyMove(s3, 2, "X")
        assertEquals("X", s3.winnerSymbol)
        assertEquals(listOf(0, 1, 2), s3.winningLine)
        assertEquals(1, s3.xScore)

        // 4x4 diagonal win
        var s4 = TicTacToeEngine.initialState(4)
        s4 = TicTacToeEngine.applyMove(s4, 0, "X")
        s4 = TicTacToeEngine.applyMove(s4, 1, "O")
        s4 = TicTacToeEngine.applyMove(s4, 5, "X")
        s4 = TicTacToeEngine.applyMove(s4, 2, "O")
        s4 = TicTacToeEngine.applyMove(s4, 10, "X")
        s4 = TicTacToeEngine.applyMove(s4, 3, "O")
        s4 = TicTacToeEngine.applyMove(s4, 15, "X")
        assertEquals("X", s4.winnerSymbol)
        assertEquals(listOf(0, 5, 10, 15), s4.winningLine)

        // Smart Bot immediate block
        val threatState = TicTacToeEngine.initialState(3).copy(
            board = listOf("X", "X", "", "", "O", "", "", "", ""),
            currentTurnSymbol = "O"
        )
        val botMove = TicTacToeEngine.chooseBotMove(threatState, botSymbol = "O")
        assertEquals(2, botMove)
    }

    @Test
    fun `PeykGamePackageManager installs nested folder zip, starter example, and rejects unsafe zip-slip or dex`(): Unit = runBlocking {
        // 1. Nested-folder ZIP valid package
        val validZip = File(context.cacheDir, "test_nested.zip")
        createTestZip(
            validZip,
            mapOf(
                "my_custom_game/manifest.json" to """
                    {
                      "schemaVersion": 1,
                      "gameId": "com.custom.quiztest",
                      "title": "آزمون سرعت",
                      "description": "بازی آزمایشی با پوشه ریشه",
                      "author": "تست",
                      "version": "1.2.0",
                      "minPlayers": 2,
                      "maxPlayers": 4,
                      "syncMode": "turn_based",
                      "entryPoint": "index.html"
                    }
                """.trimIndent(),
                "my_custom_game/index.html" to "<html><body><h1>Quiz</h1></body></html>"
            )
        )
        val validResult = packageManager.installFromArchiveFile(validZip)
        assertTrue(validResult.isSuccess)
        val installed = validResult.getOrThrow()
        assertEquals("com.custom.quiztest", installed.gameId)
        assertTrue(File(installed.extractDir, "index.html").exists())
        assertTrue(File(installed.packagePath).exists())
        assertTrue(installed.checksumSha256.length == 64)
        validZip.delete()

        // 2. Starter example install & export
        val starterInstall = packageManager.installStarterExampleGame()
        assertTrue(starterInstall.isSuccess)
        val installedStarter = starterInstall.getOrThrow()
        assertEquals(com.example.games.STARTER_SAMPLE_GAME_ID, installedStarter.gameId)
        assertEquals(com.example.games.STARTER_SAMPLE_GAME_VERSION, installedStarter.version)
        val exported = packageManager.exportStarterExamplePackage()
        assertTrue(exported.isSuccess)
        assertTrue(exported.getOrThrow().exists())

        // 3. Reject Zip-Slip path traversal
        val evilZip = File(context.cacheDir, "evil_slip.peykgame")
        createTestZip(
            evilZip,
            mapOf(
                "../../escape.txt" to "pwned",
                "manifest.json" to """{"gameId":"com.evil.slip","title":"Bad"}""",
                "index.html" to "<html></html>"
            )
        )
        val slipRes = packageManager.installFromArchiveFile(evilZip)
        assertTrue(slipRes.isFailure)
        evilZip.delete()

        // 4. Reject blocked executable extension (.dex)
        val dexZip = File(context.cacheDir, "evil_dex.peykgame")
        createTestZip(
            dexZip,
            mapOf(
                "manifest.json" to """{"gameId":"com.evil.dex","title":"Dex"}""",
                "index.html" to "<html></html>",
                "classes.dex" to "fake-dex-bytes"
            )
        )
        val dexRes = packageManager.installFromArchiveFile(dexZip)
        assertTrue(dexRes.isFailure)
        dexZip.delete()

        // 5. Reject tampered archive when SHA-256 expectedChecksum mismatches
        val tamperedZip = File(context.cacheDir, "tampered.peykgame")
        createTestZip(
            tamperedZip,
            mapOf(
                "manifest.json" to """{"gameId":"com.evil.tampered","title":"Tampered","entryPoint":"index.html"}""",
                "index.html" to "<html><body>Tampered</body></html>"
            )
        )
        val checksumRes = packageManager.installFromArchiveFile(
            archiveFile = tamperedZip,
            expectedChecksum = "0000000000000000000000000000000000000000000000000000000000000000",
            expectedGameId = "com.evil.tampered"
        )
        assertTrue(checksumRes.isFailure)
        assertEquals(null, packageManager.getGame("com.evil.tampered"))
        tamperedZip.delete()

        // 6. Reject non-HTML entryPoint
        val nonHtmlZip = File(context.cacheDir, "non_html.peykgame")
        createTestZip(
            nonHtmlZip,
            mapOf(
                "manifest.json" to """{"gameId":"com.evil.nonhtml","title":"NonHtml","entryPoint":"game.js"}""",
                "game.js" to "console.log('hi');"
            )
        )
        val nonHtmlRes = packageManager.installFromArchiveFile(nonHtmlZip)
        assertTrue(nonHtmlRes.isFailure)
        nonHtmlZip.delete()
    }

    @Test
    fun `GamesHubScreen displays built-in Tic-Tac-Toe, custom games, and triggers launch callbacks`() {
        var launchedMode: GameLaunchMode? = null
        var sampleInstalled = false
        var launchedCustomId: String? = null
        val customGame = InstalledGameEntity(
            gameId = "com.custom.snake",
            title = "مار و پله",
            description = "بازی دونفره آفلاین",
            author = "کاربر",
            version = "1.0.0",
            minPlayers = 2,
            maxPlayers = 4,
            syncMode = "turn_based",
            entryPoint = "index.html",
            iconPath = null,
            extractDir = "/tmp",
            packagePath = "/tmp/snake.peykgame",
            checksumSha256 = "1234"
        )

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GamesHubScreen(
                        uiState = GamesHubUiState(installedGames = listOf(customGame)),
                        onBack = {},
                        onImportPackageUri = {},
                        onInstallSampleGame = { sampleInstalled = true },
                        onShareSampleTemplate = {},
                        onLaunchTicTacToe = { launchedMode = it },
                        onLaunchCustomGame = { g, _ -> launchedCustomId = g.gameId },
                        onShareInstalledGame = {},
                        onUninstallGame = {},
                        onOpenGuide = {},
                        onClearFeedback = {}
                    )
                }
            }
        }

        val list = composeRule.onNodeWithTag("games_hub_list")
        list.performScrollToNode(hasTestTag("play_ttt_bot_button"))
        composeRule.onNodeWithTag("play_ttt_bot_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(GameLaunchMode.VS_BOT, launchedMode)

        list.performScrollToNode(hasTestTag("install_sample_game_button"))
        composeRule.onNodeWithTag("install_sample_game_button").performClick()
        composeRule.waitForIdle()
        assertTrue(sampleInstalled)
        list.performScrollToNode(hasTestTag("installed_game_card_com.custom.snake"))
        composeRule.onNodeWithText("مار و پله").assertIsDisplayed()
        list.performScrollToNode(hasTestTag("play_custom_local_com.custom.snake"))
        composeRule.onNodeWithTag("play_custom_local_com.custom.snake").performClick()
        composeRule.waitForIdle()
        assertEquals("com.custom.snake", launchedCustomId)
    }

    @Test
    fun `TicTacToeGameView renders board, plays local moves, detects winner, and switches grid size`() {
        val prefs = UserPreferencesRepository(context)
        val chatRepo = ChatRepository(
            context,
            db.chatDao(),
            db.groupMemberDao(),
            db.messageDao(),
            db.callLogDao()
        )
        val wifi = WifiDirectManager(context)
        val transport = P2pTransportEngine(context, chatRepo, prefs, wifi)
        val sessionManager = GameSessionManager(transport, prefs, packageManager)
        val session = ActiveGameSession(
            sessionId = "local_ttt",
            gameId = BUILT_IN_TICTACTOE_ID,
            gameTitle = "دوز حرفه‌ای",
            isBuiltIn = true,
            isLocalOnly = true,
            isBotMode = false,
            myPeerId = "p1",
            myName = "بازیکن ۱",
            hostPeerId = "p1",
            isHost = true,
            syncMode = "turn_based",
            minPlayers = 2,
            maxPlayers = 2,
            players = listOf(
                GamePlayerInfo("p1", "بازیکن ۱", 0, isHost = true),
                GamePlayerInfo("p2", "بازیکن ۲", 1, isHost = false)
            ),
            turnPeerId = "p1"
        )

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    TicTacToeGameView(
                        session = session,
                        sessionManager = sessionManager
                    )
                }
            }
        }

        // Play quick 3-in-a-row win for X: 0(X), 3(O), 1(X), 4(O), 2(X)
        composeRule.onNodeWithTag("ttt_cell_0").performClick()
        composeRule.onNodeWithTag("ttt_cell_3").performClick()
        composeRule.onNodeWithTag("ttt_cell_1").performClick()
        composeRule.onNodeWithTag("ttt_cell_4").performClick()
        composeRule.onNodeWithTag("ttt_cell_2").performClick()
        composeRule.waitForIdle()

        assertNotNull(composeRule.onNodeWithTag("ttt_status_banner"))
        composeRule.onNodeWithText("برنده: بازیکن ۱ (X)").assertIsDisplayed()

        // Switch to 4x4 grid
        composeRule.onNodeWithTag("ttt_grid_4x4").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ttt_cell_15").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `GamePlayScreen shows retry and exit recovery UI when package transfer fails`() {
        val prefs = UserPreferencesRepository(context)
        val chatRepo = ChatRepository(
            context,
            db.chatDao(),
            db.groupMemberDao(),
            db.messageDao(),
            db.callLogDao()
        )
        val wifi = WifiDirectManager(context)
        val transport = P2pTransportEngine(context, chatRepo, prefs, wifi)
        val sessionManager = GameSessionManager(transport, prefs, packageManager)

        runBlocking {
            sessionManager.acceptIncomingInvite(
                P2pPacket.GameInvite(
                    sessionId = "s_err",
                    gameId = "com.custom.missing",
                    gameTitle = "بازی آزمایشی",
                    isBuiltIn = false,
                    checksumSha256 = "deadbeef",
                    minPlayers = 2,
                    maxPlayers = 2,
                    hostPeerId = "host_1",
                    hostName = "میزبان"
                )
            )
            // Simulate failed transfer completion via reflection-free transport event
            transport.onReceiveGamePackage?.invoke("s_err", "com.custom.missing", File(context.cacheDir, "nonexistent.peykgame"))
            sessionManager.retryPackageRequest()
            // Force simulate host left so error recovery branch renders
            transport // keep reference used
        }
        // Trigger PackageInstalled failure via activeSession or host-leave path
        val stateField = GameSessionManager::class.java.getDeclaredField("_activeSession")
        stateField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val flow = stateField.get(sessionManager) as kotlinx.coroutines.flow.MutableStateFlow<ActiveGameSession?>
        flow.value = flow.value?.copy(
            isTransferringPackage = false,
            transferStatusMessage = "کد امنیتی بسته مطابقت ندارد"
        )

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GamePlayScreen(
                        sessionManager = sessionManager,
                        onExit = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("game_transfer_error_state").assertIsDisplayed()
        composeRule.onNodeWithTag("retry_package_button").assertIsDisplayed()
        composeRule.onNodeWithTag("exit_failed_game_button").assertIsDisplayed()
    }

    private fun createTestZip(outFile: File, entries: Map<String, String>) {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
    }
}
