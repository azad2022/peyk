package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.data.prefs.UserSettings
import com.example.ui.screens.GamesHubScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.spotlight.PeykSpotlightSections
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.GamesHubUiState
import com.example.ui.viewmodel.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h880dp-xhdpi")
class HomeAndGamesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun homeScreen_longPressChatShowsDeleteDialogAndConfirmsDelete() {
        var deletedChatId: String? = null
        val savedChat = PeerChatEntity(
            peerId = PeykDatabase.SAVED_MESSAGES_ID,
            displayName = "پیام‌های ذخیره‌شده",
            chatType = ChatType.SAVED_MESSAGES
        )
        val groupChat = PeerChatEntity(
            peerId = "grp_123",
            displayName = "گروه تست",
            chatType = ChatType.GROUP
        )

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PeykTheme {
                HomeScreen(
                    uiState = HomeUiState(
                        chats = listOf(savedChat, groupChat),
                        settings = UserSettings(
                            isPreferencesHydrated = true,
                            completedSpotlightSections = setOf(PeykSpotlightSections.HOME_CHATS)
                        )
                    ),
                    onOpenChat = {},
                    onDeleteChat = { deletedChatId = it },
                    onCreateGroup = {},
                    onCreateChannel = {},
                    onSearchQueryChange = {},
                    onSelectTab = {},
                    onSelectFolder = {},
                    onDiscoverPeers = {},
                    onConnectPeer = {},
                    onCreateHostGroup = {},
                    onDisconnectWifiDirect = {},
                    hasWifiPermissions = { true },
                    requiredWifiPermissions = { emptyArray() },
                    onUpdateDisplayName = {},
                    onUpdateProfileAvatar = {},
                    onUpdateProfileAvatarFile = {},
                    onRemoveProfileAvatar = {},
                    createAvatarCameraFile = { error("not needed") },
                    onSetVisualStyle = {},
                    onSetDarkMode = {},
                    onStartCallFromLog = {},
                    onClearCallLogs = {}
                )
            }
        }

        repeat(4) { composeRule.mainClock.advanceTimeBy(80L) }

        // Long-pressing Saved Messages must NOT open delete dialog
        composeRule.onNodeWithTag("chat_row_${PeykDatabase.SAVED_MESSAGES_ID}")
            .performTouchInput { longClick() }
        repeat(4) { composeRule.mainClock.advanceTimeBy(120L) }
        assertTrue(
            composeRule.onAllNodes(hasTestTag("confirm_delete_chat_button"))
                .fetchSemanticsNodes().isEmpty()
        )
        assertNull(deletedChatId)

        // Long-pressing group chat opens confirmation dialog and deletes on confirm
        composeRule.onNodeWithTag("chat_row_grp_123")
            .performTouchInput { longClick() }
        repeat(4) { composeRule.mainClock.advanceTimeBy(120L) }
        composeRule.onNodeWithText("حذف گروه").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete_chat_button").performClick()
        repeat(3) { composeRule.mainClock.advanceTimeBy(80L) }
        assertEquals("grp_123", deletedChatId)
    }

    @Test
    fun gamesHubScreen_spotlightTourCompletesAndKeepsReplayButtonVisible() {
        var completedSection: String? = null
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PeykTheme {
                GamesHubScreen(
                    uiState = GamesHubUiState(),
                    onBack = {},
                    onImportPackageUri = {},
                    onInstallSampleGame = {},
                    onShareSampleTemplate = {},
                    onLaunchTicTacToe = {},
                    onLaunchCustomGame = { _, _ -> },
                    onShareInstalledGame = {},
                    onUninstallGame = {},
                    onOpenGuide = {},
                    onClearFeedback = {},
                    completedSpotlightSections = emptySet(),
                    isPreferencesHydrated = true,
                    onCompleteSpotlightSection = { completedSection = it }
                )
            }
        }

        repeat(8) { composeRule.mainClock.advanceTimeBy(100L) }
        composeRule.onNodeWithTag("spotlight_tour_overlay").assertIsDisplayed()

        // Step through all steps cleanly
        var stepsAdvanced = 0
        while (stepsAdvanced < 8) {
            val finishNodes = composeRule.onAllNodes(hasTestTag("spotlight_finish_button"))
                .fetchSemanticsNodes()
            if (finishNodes.isNotEmpty()) break
            composeRule.onNodeWithTag("spotlight_next_button").performClick()
            repeat(18) { composeRule.mainClock.advanceTimeBy(80L) }
            stepsAdvanced++
        }
        assertTrue("Expected at least 4 step transitions, got $stepsAdvanced", stepsAdvanced >= 4)
        composeRule.onNodeWithTag("spotlight_finish_button").performClick()
        repeat(4) { composeRule.mainClock.advanceTimeBy(80L) }
        assertEquals(PeykSpotlightSections.GAMES_HUB, completedSection)

        // Replay button remains visible and can reopen the tour after completion
        composeRule.onNodeWithTag("games_hub_spotlight_button").assertIsDisplayed()
        composeRule.onNodeWithTag("games_hub_spotlight_button").performClick()
        repeat(10) { composeRule.mainClock.advanceTimeBy(100L) }
        composeRule.onNodeWithTag("spotlight_tour_overlay").assertIsDisplayed()
    }
}
