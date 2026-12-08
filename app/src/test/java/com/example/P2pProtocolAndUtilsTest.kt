package com.example

import com.example.data.local.PollData
import com.example.data.local.PollOption
import com.example.data.repository.ChatRepository
import com.example.p2p.FileTransferHeader
import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import com.example.p2p.RemoteMemberDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pProtocolAndUtilsTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `all P2pPacket subtypes serialize and deserialize losslessly`() {
        val packets: List<P2pPacket> = listOf(
            P2pPacket.Handshake(peerId = "peer_1", displayName = "علی", avatarBase64 = "AAAA"),
            P2pPacket.ProfileUpdate(peerId = "peer_1", displayName = "سارا", avatarBase64 = null),
            P2pPacket.Heartbeat,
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
            P2pPacket.CallMediaState(callId = "c1", isMuted = true, isCameraOn = false)
        )

        packets.forEach { original ->
            val encoded = P2pJson.encodePacket(original)
            val decoded = P2pJson.decodePacket(encoded)
            assertEquals(original, decoded)
        }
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
}
