package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PeykDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import com.example.games.ActiveGameSession
import com.example.games.BUILT_IN_CHESS_ID
import com.example.games.ChessEngine
import com.example.games.GamePlayerInfo
import com.example.games.GameSessionManager
import com.example.games.PeykGamePackageManager
import com.example.p2p.P2pTransportEngine
import com.example.p2p.WifiDirectManager
import com.example.ui.components.Chess3DGameView
import com.example.ui.theme.PeykTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h880dp-xhdpi")
class ChessAndBackgammonUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: PeykDatabase
    private lateinit var sessionManager: GameSessionManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PeykDatabase::class.java)
            .allowMainThreadQueries()
            .build()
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
        val packageManager = PeykGamePackageManager(context, db.installedGameDao())
        sessionManager = GameSessionManager(transport, prefs, packageManager)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun projectChessUV(width: Float, height: Float, pitchDeg: Float, u: Float, v: Float): Offset {
        val cx = width * 0.5f
        val cy = height * 0.53f
        val pitchRad = pitchDeg * (PI.toFloat() / 180f)
        val sinA = sin(pitchRad)
        val cosA = cos(pitchRad)
        val camDist = 4.6f
        val focal = camDist
        val nearSpan = camDist - 1.18f * sinA
        val pNear = focal / max(nearSpan, 1.2f)
        val maxScaleX = (width * 0.475f) / (1.13f * pNear)
        val maxScaleY = (height * 0.425f) / (1.13f * max(cosA, 0.55f) * pNear)
        val unit = min(maxScaleX, maxScaleY)
        val scaleX = unit
        val scaleY = if (height > width * 1.15f) min(unit * 1.08f, maxScaleY) else unit
        val ry = v * scaleY * cosA
        val rz = (camDist - v * sinA).coerceAtLeast(1.2f)
        val p = focal / rz
        return Offset(cx + u * scaleX * p, cy + ry * p)
    }

    @Test
    fun `chess board handles sequential tap-to-select and tap-to-move without stale closures`() {
        val session = ActiveGameSession(
            sessionId = "local_chess_test",
            gameId = BUILT_IN_CHESS_ID,
            gameTitle = "شطرنج سه‌بعدی",
            isBuiltIn = true,
            isLocalOnly = true,
            isBotMode = false,
            myPeerId = "p1",
            myName = "سفید",
            hostPeerId = "p1",
            isHost = true,
            syncMode = "turn_based",
            minPlayers = 2,
            maxPlayers = 2,
            players = listOf(
                GamePlayerInfo("p1", "سفید", 0, isHost = true),
                GamePlayerInfo("p2", "مشکی", 1, isHost = false)
            ),
            turnPeerId = "p1",
            stateJson = ChessEngine.encodeState(ChessEngine.createInitialState())
        )

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(modifier = Modifier.size(width = 412.dp, height = 800.dp)) {
                        Chess3DGameView(
                            session = session,
                            sessionManager = sessionManager
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("chess_status_banner").assertTextContains("نوبت مهره سفید", substring = true)
        val boardBounds = composeRule.onNodeWithTag("chess_board").fetchSemanticsNode().boundsInRoot
        val w = boardBounds.width
        val h = boardBounds.height

        // Tap e2 pawn (col 4 -> u = +0.125, row 6 -> v = +0.625)
        val e2 = projectChessUV(w, h, 24f, u = 0.125f, v = 0.625f)
        // Tap e4 destination (col 4 -> u = +0.125, row 4 -> v = +0.125)
        val e4 = projectChessUV(w, h, 24f, u = 0.125f, v = 0.125f)

        composeRule.onNodeWithTag("chess_board").performTouchInput { click(e2) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chess_board").performTouchInput { click(e4) }
        composeRule.waitForIdle()

        // Verify White actually moved e2 -> e4 and turn flipped to Black!
        composeRule.onNodeWithTag("chess_status_banner").assertTextContains("نوبت مهره مشکی", substring = true)
        composeRule.onNodeWithTag("chess_status_banner").assertTextContains("e4", substring = true)
        composeRule.onNodeWithTag("chess_undo_button").assertIsDisplayed()

        // Now tap Black pawn at e7 (col 4 -> u = +0.125, row 1 -> v = -0.625) and move to e5 (row 3 -> v = -0.125)
        val e7 = projectChessUV(w, h, 24f, u = 0.125f, v = -0.625f)
        val e5 = projectChessUV(w, h, 24f, u = 0.125f, v = -0.125f)
        composeRule.onNodeWithTag("chess_board").performTouchInput { click(e7) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chess_board").performTouchInput { click(e5) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chess_status_banner").assertTextContains("نوبت مهره سفید", substring = true)
        composeRule.onNodeWithTag("chess_status_banner").assertTextContains("e5", substring = true)

        // Now verify drag-and-drop: drag White d2 pawn (col 3 -> u = -0.125, row 6 -> v = +0.625) to d4 (row 4 -> v = +0.125)
        val d2 = projectChessUV(w, h, 24f, u = -0.125f, v = 0.625f)
        val d4 = projectChessUV(w, h, 24f, u = -0.125f, v = 0.125f)
        composeRule.onNodeWithTag("chess_board").performTouchInput {
            down(d2)
            moveTo(d4)
            up()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chess_status_banner").assertTextContains("نوبت مهره مشکی", substring = true)
        composeRule.onNodeWithTag("chess_status_banner").assertTextContains("d4", substring = true)
    }
}
