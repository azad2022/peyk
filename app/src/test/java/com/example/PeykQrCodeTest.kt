package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.local.ChatType
import com.example.data.local.PeerChatEntity
import com.example.data.prefs.UserSettings
import com.example.p2p.PeykQrCodec
import com.example.p2p.PeykQrTarget
import com.example.p2p.QrShareHint
import com.example.ui.components.PeykQrCardModel
import com.example.ui.components.PeykQrCodeDialog
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.PeykTheme
import com.example.ui.viewmodel.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h880dp-xhdpi")
class PeykQrCodeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `account QR encodes to bitmap and decodes back cleanly`() {
        val hint = QrShareHint(
            localPeerId = "peer_987654321",
            wifiDeviceName = "Galaxy_A54_Azad",
            wifiMac = "AA:BB:CC:DD:EE:FF",
            lanIp = "192.168.43.10",
            publicKeyBase64 = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8A"
        )
        val encoded = PeykQrCodec.encodeAccount(
            peerId = hint.localPeerId,
            displayName = "آزاد آذرخش",
            hint = hint
        )
        val bitmap = PeykQrCodec.generateQrBitmap(encoded, sizePx = 512)
        assertNotNull(bitmap)

        val decodedRaw = PeykQrCodec.decodeQrFromBitmap(bitmap!!)
        assertNotNull(decodedRaw)

        val parsed = PeykQrCodec.decode(decodedRaw!!)
        assertTrue(parsed is PeykQrTarget.AccountQr)
        val account = parsed as PeykQrTarget.AccountQr
        assertEquals("peer_987654321", account.peerId)
        assertEquals("آزاد آذرخش", account.displayName)
        assertEquals("Galaxy_A54_Azad", account.wifiDeviceName)
        assertEquals("AA:BB:CC:DD:EE:FF", account.wifiMac)
        assertEquals("192.168.43.10", account.lanIp)
        assertEquals("MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8A", account.publicKeyBase64)
    }

    @Test
    fun `group and channel QR encode to bitmap and decode back cleanly`() {
        val hint = QrShareHint(
            localPeerId = "host_112233",
            wifiDeviceName = "Pixel_8_Host",
            wifiMac = "02:00:00:00:00:00", // dummy MAC should be ignored
            lanIp = "192.168.1.44",
            publicKeyBase64 = ""
        )
        val channel = PeerChatEntity(
            peerId = "ch_kurd_tech",
            displayName = "کانال فناوری کورد",
            description = "اخبار فناوری و برنامه‌نویسی آفلاین",
            inviteLink = "peyk.offline/kurd_tech",
            chatType = ChatType.CHANNEL,
            ownerId = "me",
            isPublic = true,
            onlyAdminsCanPost = true,
            signMessages = true
        )
        val encodedChannel = PeykQrCodec.encodeRoom(
            chat = channel,
            localDisplayName = "آزاد",
            hint = hint
        )
        val bmp = PeykQrCodec.generateQrBitmap(encodedChannel, sizePx = 560)
        assertNotNull(bmp)

        val decodedText = PeykQrCodec.decodeQrFromBitmap(bmp!!)
        val parsed = PeykQrCodec.decode(decodedText.orEmpty())
        assertTrue(parsed is PeykQrTarget.RoomQr)
        val room = parsed as PeykQrTarget.RoomQr
        assertEquals("ch_kurd_tech", room.chatId)
        assertEquals(ChatType.CHANNEL, room.chatType)
        assertEquals("کانال فناوری کورد", room.title)
        assertEquals("peyk.offline/kurd_tech", room.inviteLink)
        assertEquals("host_112233", room.hostPeerId)
        assertEquals("host_112233", room.ownerPeerId)
        assertEquals("آزاد", room.hostName)
        assertEquals("Pixel_8_Host", room.wifiDeviceName)
        assertEquals("", room.wifiMac)
        assertEquals("192.168.1.44", room.lanIp)
        assertTrue(room.isPublic)
        assertTrue(room.signMessages)
    }

    @Test
    fun `pencil FAB menu exposes QR scanner option below nearby scan`() {
        var qrScannerOpened = false
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                PeykTheme {
                    HomeScreen(
                        uiState = HomeUiState(
                            settings = UserSettings(
                                displayName = "کاربر تست",
                                isPreferencesHydrated = true,
                                completedSpotlightSections = setOf("home_chats")
                            )
                        ),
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
                        createAvatarCameraFile = { kotlin.io.path.createTempFile().toFile() },
                        onSetVisualStyle = {},
                        onSetDarkMode = {},
                        onStartCallFromLog = {},
                        onClearCallLogs = {},
                        onOpenQrScanner = { qrScannerOpened = true },
                        suspendAutoSpotlightTour = true
                    )
                }
            }
        }

        composeRule.onNodeWithTag("scan_peers_fab").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("اسکن دستگاه‌های نزدیک").assertIsDisplayed()
        composeRule.onNodeWithTag("fab_menu_qr_scanner").assertIsDisplayed()
        composeRule.onNodeWithText("اسکن QR کد").assertIsDisplayed().performClick()
        assertTrue(qrScannerOpened)
    }

    @Test
    fun `QR code dialog displays title badge and rendered QR bitmap`() {
        val model = PeykQrCardModel(
            title = "گروه برنامه‌نویسان",
            badgeLabel = "گروه عمومی پیک",
            subtitle = "۵ عضو",
            copyValue = "peyk.offline/devs",
            copyLabel = "لینک دعوت آفلاین",
            qrPayload = "peyk://v1/room?id=grp_test1&ct=GROUP&t=%DA%AF%D8%B1%D9%88%D9%87",
            chatType = ChatType.GROUP
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                PeykTheme {
                    PeykQrCodeDialog(
                        model = model,
                        onDismiss = {},
                        onOpenScanner = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("peyk_qr_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("گروه برنامه‌نویسان").assertIsDisplayed()
        composeRule.onNodeWithText("گروه عمومی پیک").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_code_bitmap_image").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_dialog_share_button").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_dialog_scan_button").assertIsDisplayed()
    }
}
