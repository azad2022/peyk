package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.example.data.prefs.UserPreferencesRepository
import com.example.media.PeykSoundEngine
import com.example.media.PeykSoundEngine.SoundCue
import com.example.p2p.CallSignalingEvent
import com.example.p2p.P2pPacket
import com.example.ui.components.ActiveCallMiniBar
import com.example.ui.components.IncomingCallBanner
import com.example.ui.components.IncomingGameBanner
import com.example.ui.screens.CallScreen
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.CallStage
import com.example.ui.viewmodel.CallUiState
import com.example.ui.viewmodel.CallViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h880dp-xhdpi")
class CallBackgroundAndOverlayTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `PeykSoundEngine plays distinct cues per event and stops safely`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = UserPreferencesRepository(context)
        prefs.setCallRingtoneEnabled(true)
        prefs.setSoundEffectsEnabled(true)
        val engine = PeykSoundEngine(context, prefs)
        try {
            val deadline = System.currentTimeMillis() + 3000L
            while ((!engine.isCallSoundEnabled() || !engine.isSoundEffectsEnabled()) &&
                System.currentTimeMillis() < deadline
            ) {
                delay(20L)
            }

            engine.playConnectionRequest()
            assertEquals(SoundCue.CONNECTION_REQUEST, engine.lastPlayedCue.value)

            engine.playPeerConnected()
            assertEquals(SoundCue.PEER_CONNECTED, engine.lastPlayedCue.value)

            engine.playGameInviteSent()
            assertEquals(SoundCue.GAME_INVITE_SENT, engine.lastPlayedCue.value)

            engine.startIncomingGameRingtone()
            assertEquals(SoundCue.GAME_INVITE_INCOMING, engine.lastPlayedCue.value)
            assertEquals(SoundCue.GAME_INVITE_INCOMING, engine.activeLoopCue.value)
            engine.stopGameInviteTone()
            assertNull(engine.activeLoopCue.value)

            engine.startIncomingRingtone(isVideo = false)
            assertEquals(SoundCue.VOICE_CALL_INCOMING, engine.lastPlayedCue.value)
            assertEquals(SoundCue.VOICE_CALL_INCOMING, engine.activeLoopCue.value)

            engine.startIncomingRingtone(isVideo = true)
            assertEquals(SoundCue.VIDEO_CALL_INCOMING, engine.lastPlayedCue.value)
            assertEquals(SoundCue.VIDEO_CALL_INCOMING, engine.activeLoopCue.value)

            engine.startOutgoingRingback(speakerOn = false, isVideo = false)
            assertEquals(SoundCue.VOICE_CALL_OUTGOING, engine.lastPlayedCue.value)
            assertEquals(SoundCue.VOICE_CALL_OUTGOING, engine.activeLoopCue.value)

            // Stopping incoming ringtone must NOT interrupt active outgoing ringback
            engine.stopIncomingRingtone()
            assertEquals(SoundCue.VOICE_CALL_OUTGOING, engine.activeLoopCue.value)

            engine.startOutgoingRingback(speakerOn = true, isVideo = true)
            assertEquals(SoundCue.VIDEO_CALL_OUTGOING, engine.lastPlayedCue.value)
            assertEquals(SoundCue.VIDEO_CALL_OUTGOING, engine.activeLoopCue.value)

            engine.stopCallTone()
            assertNull(engine.activeLoopCue.value)

            engine.playCallConnected()
            assertEquals(SoundCue.CALL_CONNECTED, engine.lastPlayedCue.value)

            engine.playCallEnded()
            assertEquals(SoundCue.CALL_ENDED, engine.lastPlayedCue.value)
        } finally {
            engine.release()
        }
    }

    @Test
    fun `IncomingCallBanner and IncomingGameBanner display centered modals and trigger actions`() {
        var rootCenterY = 0f
        var callDialogCenterY = 0f
        var gameDialogCenterY = 0f
        var callAccepted = false
        var gameAccepted = false

        val callEvent = CallSignalingEvent.IncomingInvite(
            callId = "call_1",
            peerId = "peer_1",
            peerName = "سارا احمدی",
            isVideo = true
        )
        val gameInvite = P2pPacket.GameInvite(
            sessionId = "game_1",
            gameId = "builtin_chuzan",
            gameTitle = "چوزان",
            isBuiltIn = true,
            hostPeerId = "peer_2",
            hostName = "کاوه"
        )

        var showCall by androidx.compose.runtime.mutableStateOf(true)
        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInRoot()
                                rootCenterY = (b.top + b.bottom) / 2f
                            }
                    ) {
                        if (showCall) {
                            IncomingCallBanner(
                                event = callEvent,
                                onAccept = {
                                    callAccepted = true
                                    showCall = false
                                },
                                onReject = { showCall = false },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            IncomingGameBanner(
                                invite = gameInvite,
                                onAccept = { gameAccepted = true },
                                onReject = {},
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val callBounds = composeRule.onNodeWithTag("incoming_call_dialog")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        callDialogCenterY = (callBounds.top + callBounds.bottom) / 2f
        assertTrue(
            "Call modal must be centered vertically (root=$rootCenterY, dialog=$callDialogCenterY)",
            abs(callDialogCenterY - rootCenterY) < 90f
        )
        composeRule.onNodeWithText("تماس تصویری ورودی").assertIsDisplayed()
        composeRule.onNodeWithTag("incoming_call_accept").performClick()
        assertTrue(callAccepted)

        composeRule.waitForIdle()
        val gameBounds = composeRule.onNodeWithTag("incoming_game_dialog")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        gameDialogCenterY = (gameBounds.top + gameBounds.bottom) / 2f
        assertTrue(
            "Game invite modal must be centered vertically (root=$rootCenterY, dialog=$gameDialogCenterY)",
            abs(gameDialogCenterY - rootCenterY) < 90f
        )
        composeRule.onNodeWithText("دعوت به بازی آنلاین محلی").assertIsDisplayed()
        composeRule.onNodeWithTag("incoming_game_accept").performClick()
        assertTrue(gameAccepted)
    }

    @Test
    fun `Minimizing CallScreen preserves active call and ActiveCallMiniBar controls restore and end`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val container = AppContainer(app)
        val viewModel = CallViewModel(
            callId = "call_bg_1",
            peerId = "peer_bg_1",
            peerName = "آرش",
            isVideo = false,
            isIncoming = false,
            autoAccept = true,
            container = container
        )

        var navigatedBackCount = 0
        var restoreClicks = 0

        composeRule.setContent {
            val activeCall by container.callSessionManager.activeCall.collectAsState()
            val callState = activeCall
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (callState != null && !callState.isMinimized) {
                            CallScreen(
                                uiState = callState,
                                viewModel = viewModel,
                                onNavigateBack = { navigatedBackCount++ }
                            )
                        } else {
                            ActiveCallMiniBar(
                                callState = callState,
                                onRestore = {
                                    restoreClicks++
                                    container.callSessionManager.restoreCall()
                                },
                                onToggleMute = { container.callSessionManager.toggleMute() },
                                onEndCall = { container.callSessionManager.endCall() },
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val initialCall = container.callSessionManager.activeCall.value
        assertNotNull(initialCall)
        assertEquals(CallStage.CONNECTED, initialCall?.stage)
        assertFalse(initialCall?.isMinimized ?: true)

        // Minimize instead of hanging up
        composeRule.onNodeWithTag("call_minimize_button")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        assertEquals(1, navigatedBackCount)
        val minimizedCall = container.callSessionManager.activeCall.value
        assertNotNull(minimizedCall)
        assertEquals(CallStage.CONNECTED, minimizedCall?.stage)
        assertTrue(minimizedCall?.isMinimized == true)

        // Mini-bar appears while minimized and controls mute/restore/end cleanly
        composeRule.onNodeWithTag("active_call_mini_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("mini_call_mute_button").performClick()
        composeRule.waitForIdle()
        assertTrue(container.callSessionManager.activeCall.value?.isMuted == true)

        composeRule.onNodeWithTag("active_call_mini_bar").performClick()
        composeRule.waitForIdle()
        assertEquals(1, restoreClicks)
        assertFalse(container.callSessionManager.activeCall.value?.isMinimized ?: true)

        // Minimize again and end from mini-bar
        composeRule.onNodeWithTag("call_minimize_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mini_call_end_button").performClick()
        composeRule.waitForIdle()

        val afterEnd = container.callSessionManager.activeCall.value
        assertTrue(afterEnd == null || afterEnd.stage == CallStage.ENDED)
        container.soundEngine.release()
    }
}
