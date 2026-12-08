package com.example

import android.net.wifi.p2p.WifiP2pDevice
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.local.ChatType
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.data.local.PollData
import com.example.data.local.PollOption
import com.example.media.VoicePlaybackState
import com.example.p2p.ScanReadinessState
import com.example.p2p.WifiDirectManager
import com.example.p2p.WifiDirectState
import com.example.ui.components.CreatePollDialog
import com.example.ui.components.ForwardTargetSheet
import com.example.ui.components.NearbyPeersRadarSection
import com.example.ui.components.ScanPrerequisitesDialog
import com.example.ui.components.TelegramMessageBubble
import com.example.ui.screens.CreateRoomScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.UserGuideScreen
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.ChatFolderFilter
import com.example.ui.viewmodel.HomeUiState
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PeykUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `CreateRoomScreen validates title and passes group options on submit`() {
        var submittedTitle: String? = null
        var submittedSlowMode = -1
        var submittedMembersCount = -1
        val peers = listOf(PeerChatEntity(peerId = "p1", displayName = "کیوان", chatType = ChatType.DIRECT))

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    CreateRoomScreen(
                        isChannel = false,
                        directPeers = peers,
                        onBack = {},
                        onCreate = { title, _, _, _, slowModeSec, _, _, selectedPeers ->
                            submittedTitle = title
                            submittedSlowMode = slowModeSec
                            submittedMembersCount = selectedPeers.size
                        }
                    )
                }
            }
        }

        val listNode = composeRule.onNode(hasScrollToNodeAction())
        listNode.performScrollToNode(hasTestTag("create_room_submit_button"))
        composeRule.onNodeWithTag("create_room_submit_button").assertIsNotEnabled()

        listNode.performScrollToNode(hasTestTag("room_title_input"))
        composeRule.onNodeWithTag("room_title_input").performTextInput("گروه برنامه‌نویسان")

        listNode.performScrollToNode(hasText("۱۰ ثانیه"))
        composeRule.onNodeWithText("۱۰ ثانیه").performClick()

        listNode.performScrollToNode(hasText("کیوان"))
        composeRule.onNodeWithText("کیوان").performClick()

        listNode.performScrollToNode(hasTestTag("create_room_submit_button"))
        composeRule.onNodeWithTag("create_room_submit_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals("گروه برنامه‌نویسان", submittedTitle)
        assertEquals(10, submittedSlowMode)
        assertEquals(1, submittedMembersCount)
    }

    @Test
    fun `HomeScreen folder chips filter direct, group, and channel chats accurately`() {
        val allChats = listOf(
            PeerChatEntity(peerId = PeykDatabase.SAVED_MESSAGES_ID, displayName = "پیام‌های ذخیره شده", chatType = ChatType.SAVED_MESSAGES),
            PeerChatEntity(peerId = "grp_1", displayName = "گروه دوستان", chatType = ChatType.GROUP),
            PeerChatEntity(peerId = "ch_1", displayName = "کانال اطلاع‌رسانی", chatType = ChatType.CHANNEL)
        )
        var folder by mutableStateOf(ChatFolderFilter.ALL)

        composeRule.setContent {
            val filtered = when (folder) {
                ChatFolderFilter.ALL -> allChats
                ChatFolderFilter.DIRECT -> allChats.filter { it.chatType == ChatType.DIRECT || it.chatType == ChatType.SAVED_MESSAGES }
                ChatFolderFilter.GROUPS -> allChats.filter { it.chatType == ChatType.GROUP }
                ChatFolderFilter.CHANNELS -> allChats.filter { it.chatType == ChatType.CHANNEL }
            }
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HomeScreen(
                        uiState = HomeUiState(chats = filtered, folderFilter = folder),
                        onOpenChat = {},
                        onCreateGroup = {},
                        onCreateChannel = {},
                        onSearchQueryChange = {},
                        onSelectTab = {},
                        onSelectFolder = { folder = it },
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
                        createAvatarCameraFile = { File("tmp.jpg") },
                        onSetVisualStyle = {},
                        onSetDarkMode = {},
                        onStartCallFromLog = {},
                        onClearCallLogs = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("chat_row_grp_1").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_row_ch_1").assertIsDisplayed()

        composeRule.onNodeWithTag("folder_chip_channels").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_row_ch_1").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_row_grp_1").assertDoesNotExist()

        composeRule.onNodeWithTag("folder_chip_groups").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_row_grp_1").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_row_ch_1").assertDoesNotExist()
    }

    @Test
    fun `CreatePollDialog validates question and at least two non-blank options`() {
        var createdQuestion = ""
        var createdOptions = emptyList<String>()

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    CreatePollDialog(
                        onDismiss = {},
                        onCreatePoll = { q, opts, _ ->
                            createdQuestion = q
                            createdOptions = opts
                        }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("create_poll_submit").assertIsNotEnabled()
        composeRule.onNodeWithTag("poll_question_input").performTextInput("کی جلسه بگذاریم؟")
        composeRule.onNodeWithTag("create_poll_submit").assertIsNotEnabled()
        composeRule.onNodeWithText("گزینه 1").performTextInput("شنبه")
        composeRule.onNodeWithText("گزینه 2").performTextInput("یکشنبه")
        composeRule.onNodeWithTag("create_poll_submit").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        assertEquals("کی جلسه بگذاریم؟", createdQuestion)
        assertEquals(listOf("شنبه", "یکشنبه"), createdOptions)
    }

    @Test
    fun `TelegramMessageBubble renders channel views, signature, and poll voting interaction`() {
        val poll = PollData(
            question = "نظر شما چیست؟",
            options = listOf(PollOption("موافقم", 2), PollOption("مخالفم", 1)),
            allowMultiple = false
        )
        val pollMsg = MessageEntity(
            id = "m_poll",
            chatId = "ch_1",
            senderId = "me",
            senderName = "ادمین",
            type = MessageType.POLL,
            content = poll.question,
            pollJson = json.encodeToString(poll),
            viewCount = 42,
            authorSignature = "امیر",
            status = MessageStatus.READ
        )
        var votedIndex = -1

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    TelegramMessageBubble(
                        message = pollMsg,
                        isOutgoing = true,
                        isGroup = false,
                        isChannel = true,
                        transferProgress = null,
                        playbackState = VoicePlaybackState(),
                        decodePoll = { raw -> raw?.let { json.decodeFromString<PollData>(it) } },
                        getVideoThumbnail = { null },
                        onSwipeReply = {},
                        onReplyQuoteClick = {},
                        onOpenImage = {},
                        onOpenVideo = {},
                        onOpenFile = {},
                        onToggleVoicePlay = {},
                        onSeekVoice = { _, _ -> },
                        onVotePoll = { _, idx -> votedIndex = idx },
                        onToggleReaction = { _, _ -> },
                        onShowActions = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("نظر شما چیست؟").assertIsDisplayed()
        composeRule.onNodeWithText("42").assertIsDisplayed()
        composeRule.onNodeWithText("امیر").assertIsDisplayed()
        composeRule.onNodeWithText("موافقم").performClick()
        composeRule.waitForIdle()

        assertEquals(0, votedIndex)
    }

    @Test
    fun `ForwardTargetSheet excludes read-only channels and admin-only groups`() {
        val targets = listOf(
            PeerChatEntity(
                peerId = "ch_ro",
                displayName = "کانال فقط خواندنی",
                chatType = ChatType.CHANNEL,
                myRole = MemberRole.MEMBER,
                onlyAdminsCanPost = true
            ),
            PeerChatEntity(
                peerId = "grp_rw",
                displayName = "گروه آزاد",
                chatType = ChatType.GROUP,
                myRole = MemberRole.MEMBER,
                onlyAdminsCanPost = false
            )
        )
        var selectedId: String? = null

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ForwardTargetSheet(
                        chats = targets,
                        onDismiss = {},
                        onSelectChat = { selectedId = it.peerId }
                    )
                }
            }
        }

        composeRule.onNodeWithText("کانال فقط خواندنی").assertDoesNotExist()
        composeRule.onNodeWithText("گروه آزاد").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("grp_rw", selectedId)
    }

    @Test
    fun `HomeScreen drawer displays games hub and user guide items and triggers callbacks`() {
        var guideOpened = false
        var gamesOpened = false

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HomeScreen(
                        uiState = HomeUiState(),
                        onOpenChat = {},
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
                        createAvatarCameraFile = { File("tmp.jpg") },
                        onSetVisualStyle = {},
                        onSetDarkMode = {},
                        onStartCallFromLog = {},
                        onClearCallLogs = {},
                        onOpenUserGuide = { guideOpened = true },
                        onOpenGamesHub = { gamesOpened = true }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("drawer_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_games_hub").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(gamesOpened)

        composeRule.onNodeWithTag("drawer_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_user_guide").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(guideOpened)
    }

    @Test
    fun `UserGuideScreen stepper, category filters, AI prompt card, and navigation actions work accurately`() {
        var wentToNearby = false
        var openedGames = false

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    UserGuideScreen(
                        onBack = {},
                        onGoToNearbyPeers = { wentToNearby = true },
                        onOpenGamesHub = { openedGames = true }
                    )
                }
            }
        }

        composeRule.onNodeWithText("مرور گام‌به‌گام: مرحله 1 از 8").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_prev_step_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("guide_next_step_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("مرور گام‌به‌گام: مرحله 2 از 8").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_prev_step_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("مرور گام‌به‌گام: مرحله 1 از 8").assertIsDisplayed()

        val guideList = composeRule.onNodeWithTag("guide_list")
        guideList.performScrollToNode(hasTestTag("guide_filter_games"))
        composeRule.onNodeWithTag("guide_filter_games").performScrollTo().performClick()
        composeRule.waitForIdle()
        guideList.performScrollToNode(hasTestTag("guide_section_multiplayer_games_standard"))
        composeRule.onNodeWithTag("guide_copy_ai_prompt_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guide_open_games_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(openedGames)

        guideList.performScrollToNode(hasTestTag("guide_filter_rooms"))
        composeRule.onNodeWithTag("guide_filter_rooms").performClick()
        composeRule.waitForIdle()
        guideList.performScrollToNode(hasTestTag("guide_section_groups_channels"))
        composeRule.onNodeWithTag("guide_section_groups_channels").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_section_profile_theme").assertDoesNotExist()

        guideList.performScrollToNode(hasTestTag("guide_open_nearby_button"))
        composeRule.onNodeWithTag("guide_open_nearby_button").performClick()
        composeRule.waitForIdle()
        assertTrue(wentToNearby)
    }

    @Test
    fun `NearbyPeersRadarSection renders 3D radar controls and discovered peer cards`() {
        var hasPermission by mutableStateOf(false)
        var requestedPerms = false
        var scanClicked = false
        var hostClicked = false
        var connectedAddress: String? = null
        val peer = WifiP2pDevice().apply {
            deviceName = "Pixel 9 Peyk"
            deviceAddress = "02:11:22:33:44:55"
            status = WifiP2pDevice.AVAILABLE
        }

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    NearbyPeersRadarSection(
                        uiState = HomeUiState(
                            wifiState = WifiDirectState(
                                isWifiP2pEnabled = true,
                                isDiscovering = hasPermission,
                                localDeviceName = "Galaxy S24",
                                peers = if (hasPermission) listOf(peer) else emptyList()
                            )
                        ),
                        hasPermissions = hasPermission,
                        onRequestPermissions = {
                            requestedPerms = true
                            hasPermission = true
                        },
                        onDiscoverPeers = { scanClicked = true },
                        onConnectPeer = { connectedAddress = it.deviceAddress },
                        onCreateHostGroup = { hostClicked = true },
                        onDisconnect = {},
                        onOpenActiveChat = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("nearby_3d_radar_card").assertIsDisplayed()
        composeRule.onNodeWithTag("grant_wifi_permission_button").performClick()
        composeRule.waitForIdle()
        assertTrue(requestedPerms)

        composeRule.onNodeWithTag("discover_peers_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("host_or_disconnect_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(scanClicked)
        assertTrue(hostClicked)

        val nearbyList = composeRule.onNodeWithTag("nearby_peers_list")
        nearbyList.performScrollToNode(hasTestTag("peer_card_02:11:22:33:44:55"))
        composeRule.onNodeWithText("Pixel 9 Peyk").assertIsDisplayed()
        composeRule.onNodeWithText("اتصال").performClick()
        composeRule.waitForIdle()
        assertEquals("02:11:22:33:44:55", connectedAddress)
    }

    @Test
    fun `ScanPrerequisitesDialog enforces GPS permission, GPS service, Wi-Fi, and VPN off before enabling scan`() {
        var readiness by mutableStateOf(
            ScanReadinessState(
                hasLocationPermission = false,
                hasNearbyWifiPermission = false,
                isGpsLocationEnabled = false,
                isWifiEnabled = false,
                isVpnActive = true
            )
        )
        var permRequested = false
        var gpsOpened = false
        var vpnOpened = false
        var scanStarted = false

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    ScanPrerequisitesDialog(
                        readiness = readiness,
                        showAppSettingsHint = false,
                        onDismiss = {},
                        onRequestPermissions = { permRequested = true },
                        onOpenAppSettings = {},
                        onOpenLocationSettings = { gpsOpened = true },
                        onOpenVpnSettings = { vpnOpened = true },
                        onOpenWifiSettings = {},
                        onRecheck = {},
                        onStartScan = { scanStarted = true }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("scan_prerequisites_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("scan_dialog_start_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("grant_gps_perm_dialog_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("enable_gps_settings_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("disable_vpn_settings_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(permRequested)
        assertTrue(gpsOpened)
        assertTrue(vpnOpened)
        assertFalse(scanStarted)

        // Complete GPS permission & service + Wi-Fi, but keep VPN active -> must STILL block scan
        readiness = ScanReadinessState(
            hasLocationPermission = true,
            hasNearbyWifiPermission = true,
            isGpsLocationEnabled = true,
            isWifiEnabled = true,
            isVpnActive = true
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scan_dialog_start_button").assertIsNotEnabled()

        // Turn VPN off -> scan enabled and triggers callback
        readiness = readiness.copy(isVpnActive = false)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scan_dialog_start_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertTrue(scanStarted)
    }

    @Test
    fun `HomeScreen scan action blocks scan and opens prerequisite popup when VPN is active or GPS missing`() {
        var discoverCalled = false
        var readiness = ScanReadinessState(
            hasLocationPermission = true,
            hasNearbyWifiPermission = true,
            isGpsLocationEnabled = false,
            isWifiEnabled = true,
            isVpnActive = true
        )

        composeRule.setContent {
            PeykTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HomeScreen(
                        uiState = HomeUiState(
                            selectedTab = 1,
                            scanReadiness = readiness
                        ),
                        onOpenChat = {},
                        onCreateGroup = {},
                        onCreateChannel = {},
                        onSearchQueryChange = {},
                        onSelectTab = {},
                        onSelectFolder = {},
                        onDiscoverPeers = { discoverCalled = true },
                        onConnectPeer = {},
                        onCreateHostGroup = {},
                        onDisconnectWifiDirect = {},
                        hasWifiPermissions = { true },
                        requiredWifiPermissions = { emptyArray() },
                        onRefreshScanReadiness = { readiness },
                        onUpdateDisplayName = {},
                        onUpdateProfileAvatar = {},
                        onUpdateProfileAvatarFile = {},
                        onRemoveProfileAvatar = {},
                        createAvatarCameraFile = { File("tmp.jpg") },
                        onSetVisualStyle = {},
                        onSetDarkMode = {},
                        onStartCallFromLog = {},
                        onClearCallLogs = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("nearby_vpn_warning_chip").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("nearby_gps_warning_chip").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("scan_peers_fab").performClick()
        composeRule.waitForIdle()

        assertFalse(discoverCalled)
        composeRule.onNodeWithTag("scan_prerequisites_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("scan_dialog_start_button").assertIsNotEnabled()

        // Engine-level hard gate check
        val manager = WifiDirectManager(ApplicationProvider.getApplicationContext())
        assertFalse(manager.discoverPeers())
    }
}
