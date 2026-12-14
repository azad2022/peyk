package com.example

import com.example.data.local.PollData
import com.example.data.local.PollOption
import com.example.data.repository.ChatRepository
import com.example.p2p.FileTransferHeader
import com.example.p2p.MeshPeerRouteDto
import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import com.example.p2p.RemoteMemberDto
import com.example.media.InstalledAppsHelper
import com.example.media.PeykFileFilters
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pProtocolAndUtilsTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `all P2pPacket subtypes serialize and deserialize losslessly`() {
        val packets: List<P2pPacket> = listOf(
            P2pPacket.Handshake(peerId = "peer_1", displayName = "علی", avatarBase64 = "AAAA", publicKeyBase64 = "PUB_KEY_B64"),
            P2pPacket.ProfileUpdate(peerId = "peer_1", displayName = "سارا", avatarBase64 = null, publicKeyBase64 = "PUB_KEY_B64"),
            P2pPacket.Heartbeat,
            P2pPacket.MeshPeerAnnouncement(
                senderPeerId = "peer_b",
                peers = listOf(
                    MeshPeerRouteDto(
                        peerId = "peer_c",
                        displayName = "رضا",
                        publicKeyBase64 = "PUB_C",
                        hopCount = 1,
                        viaPeerId = "peer_b",
                        lastSeenAt = 1700000001L
                    )
                )
            ),
            P2pPacket.MeshEnvelope(
                packetId = "env_1",
                originPeerId = "peer_a",
                originName = "علی",
                originPublicKeyBase64 = "PUB_A",
                targetPeerId = "peer_c",
                chatId = "peer_c",
                hopCount = 1,
                ttl = 5,
                visitedPeerIds = listOf("peer_a", "peer_b"),
                payloadKind = "TEXT_MSG",
                isEncrypted = true,
                ivBase64 = "IV_123",
                payloadBase64 = "CIPHER_XYZ",
                signatureBase64 = "SIG_ABC",
                timestamp = 1700000005L
            ),
            P2pPacket.TextMessage(
                messageId = "m1",
                senderName = "علی",
                content = "سلام خوبی؟",
                replyToMessageId = "m0",
                replyToSenderName = "رضا",
                replyToSnippet = "سلام",
                forwardedFromName = "کانال خبر",
                timestamp = 1700000000L
            ),
            P2pPacket.GroupSync(
                chatId = "ch_1",
                chatTypeName = "CHANNEL",
                title = "اخبار فناوری",
                description = "کانال آفلاین",
                inviteLink = "peyk.offline/tech",
                ownerId = "peer_1",
                isPublic = true,
                slowModeSec = 10,
                onlyAdminsCanPost = true,
                signMessages = true,
                avatarBase64 = null,
                members = listOf(RemoteMemberDto("peer_1", "علی", "OWNER", false))
            ),
            P2pPacket.GroupMessage(
                chatId = "grp_1",
                messageId = "gm_1",
                senderId = "peer_1",
                senderName = "علی",
                typeName = "POLL",
                content = "بهترین ابزار؟",
                pollJson = """{"question":"بهترین ابزار؟"}""",
                isSilent = true,
                authorSignature = "ادمین",
                timestamp = 1700000100L
            ),
            P2pPacket.PollVote(chatId = "grp_1", messageId = "gm_1", optionIndex = 1, delta = 1),
            P2pPacket.ChannelViewAck(chatId = "ch_1", messageId = "cm_1"),
            P2pPacket.GroupMemberAction(
                chatId = "grp_1",
                targetId = "peer_2",
                targetName = "مریم",
                action = "ROLE_ADMIN",
                senderPeerId = "peer_1"
            ),
            P2pPacket.TypingState(isTyping = true, isRecordingVoice = false, chatId = "grp_1"),
            P2pPacket.MessageAck(messageId = "m1", statusName = "DELIVERED"),
            P2pPacket.ChatRead,
            P2pPacket.EditMessage(messageId = "m1", newContent = "ویرایش شد"),
            P2pPacket.DeleteMessage(messageId = "m1"),
            P2pPacket.PinMessage(messageId = "m1", pinned = true),
            P2pPacket.ReactionUpdate(messageId = "m1", emoji = "❤️", added = true),
            P2pPacket.CallInvite(callId = "c1", callerName = "علی", isVideo = true),
            P2pPacket.CallAccept(callId = "c1"),
            P2pPacket.CallReject(callId = "c1"),
            P2pPacket.CallEnd(callId = "c1", durationSec = 42),
            P2pPacket.CallMediaState(callId = "c1", isMuted = true, isCameraOn = false),
            P2pPacket.CallMediaState(callId = "c2", isMuted = false, isCameraOn = true, isScreenSharing = true)
        )

        packets.forEach { original ->
            val encoded = P2pJson.encodePacket(original)
            val decoded = P2pJson.decodePacket(encoded)
            assertEquals(original, decoded)
        }

        val legacyHandshakeJson = """{"type":"com.example.p2p.P2pPacket.Handshake","peerId":"legacy_1","displayName":"قدیمی"}"""
        val legacyHandshake = P2pJson.decodePacket(legacyHandshakeJson) as P2pPacket.Handshake
        assertNull(legacyHandshake.publicKeyBase64)

        val legacyMediaJson = """{"type":"com.example.p2p.P2pPacket.CallMediaState","callId":"c9","isMuted":false,"isCameraOn":true}"""
        val legacyDecoded = P2pJson.decodePacket(legacyMediaJson)
        assertEquals(
            P2pPacket.CallMediaState(callId = "c9", isMuted = false, isCameraOn = true, isScreenSharing = false),
            legacyDecoded
        )
    }

    @Test
    fun `malformed JSON returns null safely without crashing`() {
        assertNull(P2pJson.decodePacket("{bad_json"))
        assertNull(P2pJson.decodeFileHeader("not_json"))
    }

    @Test
    fun `FileTransferHeader preserves APK ZIP Video and Voice metadata`() {
        val header = FileTransferHeader(
            messageId = "f_1",
            targetChatId = "grp_abc",
            senderPeerId = "peer_9",
            senderName = "نگار",
            typeName = "FILE",
            fileName = "peyk-release.apk",
            fileSizeBytes = 15_728_640L,
            mimeType = "application/vnd.android.package-archive",
            durationSec = 0,
            waveformCsv = "",
            caption = "نسخه جدید",
            isSilent = true,
            authorSignature = "نگار",
            forwardedFromName = "پشتیبانی",
            timestamp = 1700001234L
        )
        val raw = P2pJson.encodeFileHeader(header)
        val decoded = P2pJson.decodeFileHeader(raw)
        assertNotNull(decoded)
        assertEquals(header, decoded)
    }

    @Test
    fun `resolveMimeType handles apk zip rar pdf mp4 m4a and fallback correctly`() {
        assertEquals(
            "application/vnd.android.package-archive",
            ChatRepository.resolveMimeType("apk", null)
        )
        assertEquals(
            "application/vnd.android.package-archive",
            ChatRepository.resolveMimeType("APK", "application/octet-stream")
        )
        assertEquals("application/zip", ChatRepository.resolveMimeType("zip", null))
        assertEquals("application/x-rar-compressed", ChatRepository.resolveMimeType("rar", null))
        assertEquals("application/pdf", ChatRepository.resolveMimeType("pdf", null))
        assertEquals("video/mp4", ChatRepository.resolveMimeType("mp4", null))
        assertEquals("audio/mp4", ChatRepository.resolveMimeType("m4a", null))
        assertEquals("image/jpeg", ChatRepository.resolveMimeType("jpg", "image/jpeg"))
        assertEquals("application/octet-stream", ChatRepository.resolveMimeType("unknownextxyz", null))
    }

    @Test
    fun `reactions and poll serialization helpers work cleanly`() {
        val map = linkedMapOf("❤️" to 2, "🔥" to 1)
        val csv = ChatRepository.serializeReactions(map)
        val parsed = ChatRepository.parseReactions(csv)
        assertEquals(map, parsed)
        assertTrue(ChatRepository.parseReactions("").isEmpty())

        assertEquals("00:05", ChatRepository.formatDuration(5))
        assertEquals("02:05", ChatRepository.formatDuration(125))
        assertEquals("512 B", ChatRepository.formatFileSize(512))
        assertEquals("2 KB", ChatRepository.formatFileSize(2048))

        val poll = PollData(
            question = "آیا صدا واضح است؟",
            options = listOf(PollOption("بله", 3), PollOption("خیر", 1)),
            allowMultiple = false,
            mySelectedIndices = listOf(0)
        )
        val encoded = json.encodeToString(poll)
        val decoded = json.decodeFromString<PollData>(encoded)
        assertEquals(poll, decoded)
    }

    @Test
    fun `file filters separate ZIP archives from Android APK packages`() {
        val zipSet = PeykFileFilters.ZIP_MIME_TYPES.toSet()
        val apkSet = PeykFileFilters.APK_MIME_TYPES.toSet()
        assertTrue(zipSet.contains("application/zip"))
        assertTrue(apkSet.contains("application/vnd.android.package-archive"))
        assertFalse(zipSet.contains("application/vnd.android.package-archive"))
        assertFalse(apkSet.contains("application/zip"))
        assertTrue(PeykFileFilters.ALL_FILES_MIME_TYPES.contains("*/*"))
    }

    @Test
    fun `buildSafeApkFileName produces sanitized apk filenames for Persian and special names`() {
        val persianName = InstalledAppsHelper.buildSafeApkFileName(
            appName = "پیام‌رسان پیک",
            versionName = "2.4.1",
            packageName = "com.aistudio.wifichat.krmpzx"
        )
        assertEquals("پیام‌رسان_پیک_v2.4.1.apk", persianName)

        val unsafeChars = InstalledAppsHelper.buildSafeApkFileName(
            appName = "My:App/Tool*? v2",
            versionName = "1.0 (beta)",
            packageName = "com.example.tool"
        )
        assertTrue(unsafeChars.endsWith(".apk"))
        assertFalse(unsafeChars.contains('/'))
        assertFalse(unsafeChars.contains(':'))
        assertFalse(unsafeChars.contains('*'))

        val blankFallback = InstalledAppsHelper.buildSafeApkFileName(
            appName = "   ",
            versionName = "",
            packageName = "org.demo.messenger"
        )
        assertEquals("messenger.apk", blankFallback)
    }

    @Test
    fun `Quick Duel starter HTML v2 meets offline sandbox constraints and includes upgraded modes and guards`() {
        assertEquals("com.peyk.sample.mathduel", com.example.games.STARTER_SAMPLE_GAME_ID)
        assertEquals("2.0.0", com.example.games.STARTER_SAMPLE_GAME_VERSION)

        val html = com.example.games.STARTER_EXAMPLE_GAME_HTML
        assertTrue(html.contains("<html lang=\"fa\" dir=\"rtl\">"))
        assertTrue(html.contains("direction: ltr;"))
        assertTrue(html.contains("REQUEST_RESTART"))
        assertTrue(html.contains("wrongPlayers"))
        assertTrue(html.contains("roundLocked"))
        assertTrue(html.contains("buildRenderSignature"))
        assertTrue(html.contains("pendingByActor"))
        assertTrue(html.contains("local_p2"))
        assertTrue(html.contains("bot_peyk"))

        // Strict offline sandbox compliance: no external URLs, storage, or blocking dialogs
        assertFalse(html.contains("http://"))
        assertFalse(html.contains("https://"))
        assertFalse(html.contains("localStorage"))
        assertFalse(html.contains("sessionStorage"))
        assertFalse(html.contains("indexedDB"))
        assertFalse(html.contains("alert("))
        assertFalse(html.contains("confirm("))
        assertFalse(html.contains("prompt("))
        // Ensure Kotlin string interpolation did not leak '$ctx' or similar unresolved tokens
        assertFalse(html.contains("Instance@"))
    }

    @Test
    fun `splash duration constant is set to 6 seconds`() {
        assertEquals(6000, com.example.ui.components.SPLASH_DURATION_MS)
    }

    @Test
    fun `avatar crop transform preserves aspect ratio without black bars and swaps on rotation`() {
        assertEquals(800, com.example.media.PROFILE_AVATAR_OUTPUT_SIZE)
        assertEquals(384, com.example.media.P2P_AVATAR_WIRE_SIZE)
        assertTrue(com.example.media.PROFILE_AVATAR_JPEG_QUALITY >= 92)

        // 1920x1080 at zoom 1f into 800x800 viewport -> scale fills height (800/1080)
        val t0 = com.example.media.computeAvatarCropTransform(
            sourceWidth = 1920,
            sourceHeight = 1080,
            rotationDegrees = 0,
            viewportSize = 800f,
            zoom = 1f,
            panFractionX = 2.5f,
            panFractionY = 1.0f
        )
        assertEquals(1920f, t0.rotatedWidth, 0.01f)
        assertEquals(1080f, t0.rotatedHeight, 0.01f)
        assertEquals(0f, t0.maxShiftY, 0.01f)
        assertTrue(t0.maxShiftX > 300f)
        assertEquals(1f, t0.panFractionX, 0.001f)
        assertEquals(t0.maxShiftX, t0.clampedShiftX, 0.01f)

        // Rotating 90 degrees swaps rotatedWidth / rotatedHeight and vertical pan range
        val t90 = com.example.media.computeAvatarCropTransform(
            sourceWidth = 1920,
            sourceHeight = 1080,
            rotationDegrees = 90,
            viewportSize = 800f,
            zoom = 2f,
            panFractionX = -0.5f,
            panFractionY = -2.0f
        )
        assertEquals(1080f, t90.rotatedWidth, 0.01f)
        assertEquals(1920f, t90.rotatedHeight, 0.01f)
        assertTrue(t90.maxShiftX > 0f)
        assertTrue(t90.maxShiftY > t90.maxShiftX)
        assertEquals(-t90.maxShiftY, t90.clampedShiftY, 0.01f)
    }

    @Test
    fun `avatar decode sample size protects short edge on wide photos and bounds giant images`() {
        // Rectangular 4000x1200: short edge 1200 < 2048, so must keep sampleSize 1 instead of crushing to 400px
        assertEquals(
            1,
            com.example.media.computeAvatarDecodeSampleSize(
                width = 4000,
                height = 1200,
                minShortDim = 1024,
                maxLongDim = 2048
            )
        )
        // Standard 12MP 4096x3072 camera shot: cleanly subsamples to 2048x1536
        assertEquals(
            2,
            com.example.media.computeAvatarDecodeSampleSize(
                width = 4096,
                height = 3072,
                minShortDim = 1024,
                maxLongDim = 2048
            )
        )
        // Huge 12000x9000 photo: subsamples to 1500x1125 (still >= 1024px short edge)
        assertEquals(
            8,
            com.example.media.computeAvatarDecodeSampleSize(
                width = 12000,
                height = 9000,
                minShortDim = 1024,
                maxLongDim = 2048
            )
        )
    }
}
