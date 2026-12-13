package com.example

import com.example.data.local.FileDownloadState
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.prefs.VideoCallQuality
import com.example.data.repository.PeykStorageManager
import com.example.p2p.FileTransferHeader
import com.example.p2p.P2pJson
import com.example.p2p.P2pPacket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SettingsAndSecurityTest {

    @Test
    fun `clampFontScale enforces min and max boundaries`() {
        assertEquals(UserPreferencesRepository.MIN_FONT_SCALE, UserPreferencesRepository.clampFontScale(0.4f), 0.0001f)
        assertEquals(UserPreferencesRepository.MAX_FONT_SCALE, UserPreferencesRepository.clampFontScale(2.2f), 0.0001f)
        assertEquals(1.15f, UserPreferencesRepository.clampFontScale(1.15f), 0.0001f)
    }

    @Test
    fun `VideoCallQuality presets scale resolution quality and frame interval monotonically`() {
        assertTrue(VideoCallQuality.DATA_SAVER.maxDim < VideoCallQuality.BALANCED.maxDim)
        assertTrue(VideoCallQuality.BALANCED.maxDim < VideoCallQuality.HIGH.maxDim)
        assertTrue(VideoCallQuality.DATA_SAVER.jpegQuality < VideoCallQuality.BALANCED.jpegQuality)
        assertTrue(VideoCallQuality.BALANCED.jpegQuality < VideoCallQuality.HIGH.jpegQuality)
        assertTrue(VideoCallQuality.DATA_SAVER.minIntervalMs > VideoCallQuality.BALANCED.minIntervalMs)
        assertTrue(VideoCallQuality.BALANCED.minIntervalMs > VideoCallQuality.HIGH.minIntervalMs)
    }

    @Test
    fun `security auth and manual download P2P packets serialize and deserialize losslessly`() {
        val sampleHeader = FileTransferHeader(
            messageId = "msg_dl_1",
            targetChatId = "grp_1",
            senderPeerId = "peer_a",
            senderName = "آرش",
            typeName = "FILE",
            fileName = "report.pdf",
            fileSizeBytes = 204_800L,
            mimeType = "application/pdf",
            timestamp = 1700005000L
        )
        val packets: List<P2pPacket> = listOf(
            P2pPacket.Handshake(
                peerId = "peer_1",
                displayName = "علی",
                requiresAuth = true,
                confirmDownloadPrivate = true,
                confirmDownloadRooms = true
            ),
            P2pPacket.PeerCapabilities(
                confirmDownloadPrivate = true,
                confirmDownloadRooms = false
            ),
            P2pPacket.AuthChallenge(peerId = "peer_1", displayName = "علی"),
            P2pPacket.AuthSubmit(password = "secret-pass-123"),
            P2pPacket.AuthResult(accepted = false, message = "رمز اشتباه است"),
            P2pPacket.FileOffer(header = sampleHeader),
            P2pPacket.FileDownloadRequest(messageId = "msg_dl_1", requesterPeerId = "peer_b")
        )

        packets.forEach { pkt ->
            val encoded = P2pJson.encodePacket(pkt)
            val decoded = P2pJson.decodePacket(encoded)
            assertEquals(pkt, decoded)
        }
    }

    @Test
    fun `directorySize sums nested files accurately and handles missing directories`() {
        val missing = File("/tmp/peyk_non_existent_${System.nanoTime()}")
        assertEquals(0L, PeykStorageManager.directorySize(missing))

        val tempRoot = Files.createTempDirectory("peyk_storage_test").toFile()
        try {
            val subDir = File(tempRoot, "nested").apply { mkdirs() }
            File(tempRoot, "a.bin").writeBytes(ByteArray(120))
            File(subDir, "b.bin").writeBytes(ByteArray(380))
            assertEquals(500L, PeykStorageManager.directorySize(tempRoot))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `FileDownloadState enum covers all approval states`() {
        assertEquals(
            setOf("NONE", "DOWNLOADED", "PENDING_APPROVAL", "DOWNLOADING"),
            FileDownloadState.entries.map { it.name }.toSet()
        )
    }
}
