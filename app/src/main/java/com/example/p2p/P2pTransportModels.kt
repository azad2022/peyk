package com.example.p2p

import com.example.data.local.FileDownloadState
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import kotlinx.coroutines.channels.Channel
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.charset.StandardCharsets

data class ActivePeerConnection(
    val isSocketConnected: Boolean = false,
    val peerId: String? = null,
    val peerName: String = "",
    val peerIp: String? = null,
    val connectedPeerCount: Int = 0,
    val isPeerTyping: Boolean = false,
    val isPeerRecordingVoice: Boolean = false,
    val typingChatId: String = ""
)

sealed interface CallSignalingEvent {
    data class IncomingInvite(val callId: String, val peerId: String, val peerName: String, val isVideo: Boolean) : CallSignalingEvent
    data class Accepted(val callId: String) : CallSignalingEvent
    data class Rejected(val callId: String) : CallSignalingEvent
    data class Ended(val callId: String, val durationSec: Int) : CallSignalingEvent
    data class MediaStateChanged(
        val callId: String,
        val isMuted: Boolean,
        val isCameraOn: Boolean,
        val isScreenSharing: Boolean = false
    ) : CallSignalingEvent
}

sealed interface GameSignalingEvent {
    data class InviteReceived(val invite: P2pPacket.GameInvite, val fromPeerId: String) : GameSignalingEvent
    data class JoinReceived(val packet: P2pPacket.GameJoin, val fromSessionId: String, val fromPeerId: String = packet.peerId) : GameSignalingEvent
    data class PackageRequested(val packet: P2pPacket.GamePackageRequest, val fromSessionId: String, val fromPeerId: String = packet.requesterPeerId) : GameSignalingEvent
    data class PackageInstalled(
        val gameId: String,
        val sessionId: String,
        val success: Boolean,
        val errorMessage: String? = null
    ) : GameSignalingEvent
    data class ReadyReceived(val packet: P2pPacket.GameReady, val fromPeerId: String = packet.peerId) : GameSignalingEvent
    data class ActionReceived(val packet: P2pPacket.GameAction, val fromPeerId: String = packet.senderPeerId) : GameSignalingEvent
    data class ActionAckReceived(val packet: P2pPacket.GameActionAck, val fromPeerId: String) : GameSignalingEvent
    data class StateReceived(val packet: P2pPacket.GameState, val fromPeerId: String = "") : GameSignalingEvent
    data class PrivateStateReceived(val packet: P2pPacket.GamePrivateState, val fromPeerId: String) : GameSignalingEvent
    data class SyncRequested(val packet: P2pPacket.GameSyncRequest, val fromPeerId: String) : GameSignalingEvent
    data class PingReceived(val packet: P2pPacket.GamePing, val fromPeerId: String) : GameSignalingEvent
    data class PongReceived(val packet: P2pPacket.GamePong, val fromPeerId: String) : GameSignalingEvent
    data class RematchRequested(val packet: P2pPacket.GameRematchRequest, val fromPeerId: String) : GameSignalingEvent
    data class EndReceived(val packet: P2pPacket.GameEnd, val fromPeerId: String = "") : GameSignalingEvent
    data class LeaveReceived(val packet: P2pPacket.GameLeave, val fromPeerId: String = packet.peerId) : GameSignalingEvent
}

sealed interface AuthSignalingEvent {
    data class ChallengeReceived(val peerId: String, val displayName: String) : AuthSignalingEvent
    data class ResultReceived(
        val peerId: String,
        val displayName: String,
        val accepted: Boolean,
        val message: String
    ) : AuthSignalingEvent
}

internal enum class TransportLinkType {
    WIFI_DIRECT,
    LAN_BRIDGE
}

internal class ClientSession(
    val sessionId: String,
    val socket: Socket,
    val remoteIp: String?,
    val output: DataOutputStream,
    val transportType: TransportLinkType,
    val isOutgoing: Boolean,
    var peerId: String? = null,
    var peerName: String = "",
    @Volatile var hasCompletedHandshake: Boolean = false,
    @Volatile var isAuthenticated: Boolean = true,
    var failedAuthAttempts: Int = 0,
    @Volatile var confirmDownloadPrivate: Boolean = false,
    @Volatile var confirmDownloadRooms: Boolean = false
) {
    val writeLock = Any()
    val outboundQueue = Channel<P2pPacket>(Channel.UNLIMITED)
}

internal object P2pWireIo {
    const val MAX_FRAME_BYTES = 2 * 1024 * 1024
    const val MAX_TRANSFER_FILE_BYTES = 512L * 1024L * 1024L

    fun writeLengthPrefixedString(out: DataOutputStream, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    fun readLengthPrefixedString(input: DataInputStream): String? {
        val len = input.readInt()
        if (len <= 0 || len > MAX_FRAME_BYTES) return null
        val bytes = ByteArray(len)
        input.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }

    fun findLocalWifiP2pAddress(): InetAddress? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val ifName = iface.name.lowercase()
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address &&
                        (ifName.startsWith("p2p") || addr.hostAddress?.startsWith("192.168.49.") == true)
                    ) {
                        return@runCatching addr
                    }
                }
            }
            null
        }.getOrNull()
    }

    fun findLocalShareableLanIp(): String? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
            var fallbackSiteLocal: String? = null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val name = iface.name.lowercase()
                        if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) {
                            return@runCatching ip
                        }
                        if (fallbackSiteLocal == null) {
                            fallbackSiteLocal = ip
                        }
                    }
                }
            }
            fallbackSiteLocal
        }.getOrNull()
    }

    fun connectSocketWithP2pFallback(hostIp: String, port: Int, timeoutMs: Int): Socket {
        val localP2pAddr = if (hostIp.startsWith("192.168.49.")) findLocalWifiP2pAddress() else null
        if (localP2pAddr != null) {
            val p2pBound = Socket()
            try {
                p2pBound.bind(InetSocketAddress(localP2pAddr, 0))
                p2pBound.connect(InetSocketAddress(hostIp, port), timeoutMs)
                return p2pBound
            } catch (_: Exception) {
                runCatching { p2pBound.close() }
            }
        }
        val unbound = Socket()
        return try {
            unbound.connect(InetSocketAddress(hostIp, port), timeoutMs)
            unbound
        } catch (err: Exception) {
            runCatching { unbound.close() }
            throw err
        }
    }

    fun buildGroupSyncPacket(
        room: PeerChatEntity,
        members: List<GroupMemberEntity>,
        localDeviceId: String,
        avatarBase64: String?
    ): P2pPacket.GroupSync {
        val dtos = members.map { m ->
            RemoteMemberDto(
                memberId = if (m.memberId == "me") localDeviceId else m.memberId,
                displayName = m.displayName,
                roleName = m.role.name,
                isMuted = m.isMuted
            )
        }
        return P2pPacket.GroupSync(
            chatId = room.peerId,
            chatTypeName = room.chatType.name,
            title = room.displayName,
            description = room.description,
            inviteLink = room.inviteLink,
            ownerId = if (room.ownerId == "me") localDeviceId else room.ownerId,
            isPublic = room.isPublic,
            slowModeSec = room.slowModeSec,
            onlyAdminsCanPost = room.onlyAdminsCanPost,
            signMessages = room.signMessages,
            avatarBase64 = avatarBase64,
            members = dtos
        )
    }

    fun buildFileHeader(
        message: MessageEntity,
        file: File,
        targetRoomChatId: String,
        senderPeerId: String,
        senderDisplayName: String
    ) = FileTransferHeader(
        messageId = message.id,
        targetChatId = targetRoomChatId,
        senderPeerId = senderPeerId,
        senderName = senderDisplayName,
        typeName = message.type.name,
        fileName = message.fileName ?: file.name,
        fileSizeBytes = file.length(),
        mimeType = message.mimeType ?: "application/octet-stream",
        durationSec = message.durationSec,
        waveformCsv = message.waveformCsv,
        caption = message.content,
        isSilent = message.isSilent,
        authorSignature = message.authorSignature,
        forwardedFromName = message.forwardedFromName,
        replyToMessageId = message.replyToMessageId,
        replyToSenderName = message.replyToSenderName,
        replyToSnippet = message.replyToSnippet,
        timestamp = message.timestamp
    )

    fun buildIncomingFileMessage(
        header: FileTransferHeader,
        destChatId: String,
        senderId: String,
        filePath: String?,
        status: MessageStatus,
        downloadState: FileDownloadState
    ): MessageEntity {
        val msgType = runCatching { MessageType.valueOf(header.typeName) }.getOrDefault(MessageType.FILE)
        return MessageEntity(
            id = header.messageId,
            chatId = destChatId,
            senderId = senderId,
            senderName = header.senderName,
            type = msgType,
            content = header.caption,
            filePath = filePath,
            fileName = header.fileName,
            fileSizeBytes = header.fileSizeBytes,
            mimeType = header.mimeType,
            durationSec = header.durationSec,
            waveformCsv = header.waveformCsv,
            isSilent = header.isSilent,
            authorSignature = header.authorSignature,
            forwardedFromName = header.forwardedFromName,
            replyToMessageId = header.replyToMessageId,
            replyToSenderName = header.replyToSenderName,
            replyToSnippet = header.replyToSnippet,
            status = status,
            downloadState = downloadState,
            timestamp = header.timestamp
        )
    }
}
