package com.example.p2p

import com.example.data.local.FileDownloadState
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles binary file and game-package transfers over [P2pTransportEngine.PORT_FILE].
 * Preserves exact authentication checks, manual download approvals, path-traversal guards,
 * progress reporting, and Group Owner relay semantics.
 */
internal class P2pFileTransferEngine(
    private val scope: CoroutineScope,
    private val chatRepository: ChatRepository,
    private val prefsRepository: UserPreferencesRepository,
    private val wifiDirectManager: WifiDirectManager,
    private val sessions: ConcurrentHashMap<String, ClientSession>,
    private val gameEvents: MutableSharedFlow<GameSignalingEvent>,
    private val localDeviceIdProvider: () -> String,
    private val primaryPeerIdProvider: () -> String?,
    private val primaryPeerIpProvider: () -> String?,
    private val activeOpenChatIdProvider: () -> String?,
    private val gamePackageInstallerProvider: () -> (suspend (sessionId: String, gameId: String, file: File) -> Result<Unit>)?,
    private val sendPacketToSession: (ClientSession, P2pPacket) -> Unit,
    private val sendPacketToPeer: (String, P2pPacket) -> Unit
) {
    private val _fileProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val fileProgress: StateFlow<Map<String, Float>> = _fileProgress.asStateFlow()

    private val approvedDownloadIds = ConcurrentHashMap.newKeySet<String>()
    private var fileServerSocket: ServerSocket? = null
    private var fileServerJob: Job? = null

    fun ensureServerStarted() {
        if (fileServerSocket != null && fileServerSocket?.isClosed == false) return
        fileServerJob?.cancel()
        fileServerJob = scope.launch {
            var bindAttempt = 0
            while (isActive && bindAttempt < 6) {
                bindAttempt++
                val boundResult = runCatching {
                    fileServerSocket?.close()
                    val server = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(P2pTransportEngine.PORT_FILE))
                    }
                    fileServerSocket = server
                    bindAttempt = 0
                    while (isActive && !server.isClosed) {
                        val client = server.accept()
                        launch { receiveFileStream(client) }
                    }
                }
                if (boundResult.isSuccess || !isActive) break
                delay(800L)
            }
        }
    }

    fun approveDownloadId(messageId: String) {
        approvedDownloadIds.add(messageId)
    }

    fun revokeApprovedDownloadId(messageId: String) {
        approvedDownloadIds.remove(messageId)
    }

    private suspend fun receiveFileStream(socket: Socket) {
        var outFile: File? = null
        try {
            socket.soTimeout = 30_000
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val headerJson = P2pWireIo.readLengthPrefixedString(input) ?: return
            val header = P2pJson.decodeFileHeader(headerJson) ?: return
            if (header.fileSizeBytes <= 0L || header.fileSizeBytes > P2pWireIo.MAX_TRANSFER_FILE_BYTES) {
                return
            }

            val senderIp = socket.inetAddress?.hostAddress
            val fallbackPeerId = header.senderPeerId.ifBlank {
                primaryPeerIdProvider() ?: senderIp ?: "peer"
            }
            val destChatId = header.targetChatId.ifBlank { fallbackPeerId }
            val settings = prefsRepository.settingsFlow.first()

            val isGamePkg = header.typeName == com.example.games.TYPE_GAME_PACKAGE
            if (settings.requireConnectionPassword && settings.connectionPassword.isNotBlank()) {
                val isSenderAuthed = sessions.values.any {
                    !it.socket.isClosed && it.isAuthenticated &&
                        (it.remoteIp == senderIp || it.peerId == fallbackPeerId)
                }
                if (!isSenderAuthed) return
            }

            if (!isGamePkg && header.targetChatId.isNotBlank() &&
                !chatRepository.canRemoteSenderPostInRoom(header.targetChatId, fallbackPeerId)
            ) {
                return
            }

            if (!isGamePkg) {
                val requiresManualConfirm = if (header.targetChatId.isBlank()) {
                    settings.confirmDownloadPrivate
                } else {
                    settings.confirmDownloadRooms
                }
                val wasApproved = approvedDownloadIds.remove(header.messageId)
                if (requiresManualConfirm && !wasApproved) {
                    val isChatOpen = activeOpenChatIdProvider() == destChatId
                    val ackStatus = if (isChatOpen && settings.sendReadReceipts) MessageStatus.READ else MessageStatus.DELIVERED
                    val pendingMsg = P2pWireIo.buildIncomingFileMessage(
                        header = header,
                        destChatId = destChatId,
                        senderId = fallbackPeerId,
                        filePath = null,
                        status = ackStatus,
                        downloadState = FileDownloadState.PENDING_APPROVAL
                    )
                    chatRepository.saveMessage(pendingMsg, incrementUnread = !isChatOpen)
                    if (header.targetChatId.isBlank()) {
                        sendPacketToPeer(fallbackPeerId, P2pPacket.MessageAck(header.messageId, ackStatus.name))
                    }
                    return
                }
            }

            val mediaDir = chatRepository.getMediaDir()
            val normalizedName = com.example.media.ApkInstallerHelper.normalizeApkDiskFileName(
                rawName = header.fileName,
                mimeType = header.mimeType
            )
            val safeName = "${System.currentTimeMillis()}_$normalizedName"
            val targetFile = File(mediaDir, safeName)
            if (!targetFile.canonicalPath.startsWith(mediaDir.canonicalPath + File.separator)) {
                return
            }
            outFile = targetFile

            var received = 0L
            val total = header.fileSizeBytes.coerceAtLeast(1L)
            val buffer = ByteArray(16384)

            FileOutputStream(targetFile).use { fos ->
                while (received < header.fileSizeBytes) {
                    val toRead = minOf(buffer.size.toLong(), header.fileSizeBytes - received).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) break
                    fos.write(buffer, 0, read)
                    received += read
                    _fileProgress.update { it + (header.messageId to (received.toFloat() / total.toFloat())) }
                }
            }
            _fileProgress.update { it - header.messageId }

            if (received != header.fileSizeBytes) {
                runCatching { targetFile.delete() }
                return
            }

            if (isGamePkg) {
                handleReceivedGamePackage(header, senderIp, targetFile)
                return
            }

            val existingPending = chatRepository.getMessageById(header.messageId)
            if (existingPending != null && existingPending.filePath.isNullOrBlank()) {
                chatRepository.completeApprovedFileDownload(header.messageId, targetFile.absolutePath)
                return
            }

            val isChatOpen = activeOpenChatIdProvider() == destChatId
            val ackStatus = if (isChatOpen && settings.sendReadReceipts) MessageStatus.READ else MessageStatus.DELIVERED
            val msg = P2pWireIo.buildIncomingFileMessage(
                header = header,
                destChatId = destChatId,
                senderId = fallbackPeerId,
                filePath = targetFile.absolutePath,
                status = ackStatus,
                downloadState = FileDownloadState.DOWNLOADED
            )
            chatRepository.saveMessage(msg, incrementUnread = !isChatOpen)
            if (header.targetChatId.isBlank()) {
                sendPacketToPeer(fallbackPeerId, P2pPacket.MessageAck(header.messageId, ackStatus.name))
            } else if (wifiDirectManager.state.value.isGroupOwner) {
                relayFileToOtherSessions(senderIp, msg, header.targetChatId)
            }
        } catch (_: Exception) {
            _fileProgress.update { it }
            outFile?.let { runCatching { it.delete() } }
        } finally {
            runCatching { socket.close() }
        }
    }

    private suspend fun handleReceivedGamePackage(
        header: FileTransferHeader,
        senderIp: String?,
        targetFile: File
    ) {
        val localDeviceId = localDeviceIdProvider()
        val gameSessionId = header.targetChatId
        val gameId = header.caption
        val targetPeerId = header.forwardedFromName.orEmpty()
        val installer = gamePackageInstallerProvider()
        val shouldInstallHere = targetPeerId.isBlank() || targetPeerId == localDeviceId
        if (shouldInstallHere) {
            val installResult = if (installer != null) {
                installer.invoke(gameSessionId, gameId, targetFile)
            } else {
                Result.failure(IllegalStateException("نصب‌کننده بسته بازی آماده نیست."))
            }
            gameEvents.emit(
                GameSignalingEvent.PackageInstalled(
                    gameId = gameId,
                    sessionId = gameSessionId,
                    success = installResult.isSuccess,
                    errorMessage = installResult.exceptionOrNull()?.message
                )
            )
        }
        if (wifiDirectManager.state.value.isGroupOwner && targetPeerId != localDeviceId) {
            relayGamePackageToPeers(
                excludeIp = senderIp,
                targetPeerId = targetPeerId,
                header = header,
                archiveFile = targetFile
            )
        }
        runCatching { targetFile.delete() }
    }

    fun relayFileToOtherSessions(excludeIp: String?, message: MessageEntity, roomChatId: String) {
        val others = sessions.values.filter {
            !it.socket.isClosed && it.isAuthenticated && !it.remoteIp.isNullOrBlank() && it.remoteIp != excludeIp
        }
        val manualSessions = others.filter { it.confirmDownloadRooms }
        val autoIps = others.filter { !it.confirmDownloadRooms }.mapNotNull { it.remoteIp }.distinct()
        if (manualSessions.isNotEmpty()) {
            val file = message.filePath?.let { File(it) }
            if (file != null && file.exists()) {
                val header = P2pWireIo.buildFileHeader(message, file, roomChatId, message.senderId, message.senderName)
                manualSessions.forEach { sendPacketToSession(it, P2pPacket.FileOffer(header)) }
            }
        }
        if (autoIps.isNotEmpty()) {
            dispatchFileBytesToIps(autoIps, message, roomChatId, message.senderId, message.senderName) {}
        }
    }

    fun sendFileToActivePeer(
        message: MessageEntity,
        targetRoomChatId: String = "",
        targetDirectPeerId: String = "",
        onComplete: (Boolean) -> Unit = {}
    ) {
        val targetSessions = if (targetRoomChatId.isNotBlank()) {
            sessions.values.filter { !it.socket.isClosed && it.isAuthenticated && !it.remoteIp.isNullOrBlank() }
        } else if (targetDirectPeerId.isNotBlank()) {
            sessions.values.filter {
                !it.socket.isClosed && it.isAuthenticated && !it.remoteIp.isNullOrBlank() && it.peerId == targetDirectPeerId
            }
        } else {
            val primaryIp = primaryPeerIpProvider()?.takeIf { it.isNotBlank() }
            sessions.values.filter {
                !it.socket.isClosed && it.isAuthenticated && !it.remoteIp.isNullOrBlank() &&
                    (primaryIp == null || it.remoteIp == primaryIp)
            }
        }
        if (targetSessions.isEmpty()) {
            onComplete(false)
            return
        }
        val filePath = message.filePath
        val file = if (!filePath.isNullOrBlank()) File(filePath) else null
        if (file == null || !file.exists()) {
            onComplete(false)
            return
        }
        scope.launch {
            val settings = prefsRepository.settingsFlow.first()
            val localDeviceId = localDeviceIdProvider()
            val isRoom = targetRoomChatId.isNotBlank()
            val manualSessions = targetSessions.filter {
                if (isRoom) it.confirmDownloadRooms else it.confirmDownloadPrivate
            }
            val autoIps = targetSessions.filter {
                if (isRoom) !it.confirmDownloadRooms else !it.confirmDownloadPrivate
            }.mapNotNull { it.remoteIp }.distinct()

            var offerSent = false
            if (manualSessions.isNotEmpty()) {
                val header = P2pWireIo.buildFileHeader(message, file, targetRoomChatId, localDeviceId, settings.displayName)
                manualSessions.forEach { s ->
                    sendPacketToSession(s, P2pPacket.FileOffer(header))
                    offerSent = true
                }
            }

            if (autoIps.isNotEmpty()) {
                dispatchFileBytesToIps(
                    targetIps = autoIps,
                    message = message,
                    targetRoomChatId = targetRoomChatId,
                    senderPeerId = localDeviceId,
                    senderDisplayName = settings.displayName,
                    onComplete = { ok -> onComplete(ok || offerSent) }
                )
            } else {
                chatRepository.updateMessageStatus(
                    message.id,
                    if (offerSent) MessageStatus.SENT else MessageStatus.FAILED
                )
                onComplete(offerSent)
            }
        }
    }

    fun sendGamePackageToPeer(
        targetPeerId: String,
        gameSessionId: String,
        gameId: String,
        archiveFile: File,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (!archiveFile.exists() || archiveFile.length() == 0L) {
            onComplete(false)
            return
        }
        val specificIp = sessions.values
            .firstOrNull { !it.socket.isClosed && it.peerId == targetPeerId }
            ?.remoteIp
        val targetIps = if (!specificIp.isNullOrBlank()) {
            listOf(specificIp)
        } else {
            sessions.values.mapNotNull { it.remoteIp }.filter { it.isNotBlank() }.distinct()
        }
        if (targetIps.isEmpty()) {
            onComplete(false)
            return
        }
        scope.launch {
            val settings = prefsRepository.settingsFlow.first()
            val header = FileTransferHeader(
                messageId = "game_pkg_${gameSessionId}_$gameId",
                targetChatId = gameSessionId,
                senderPeerId = localDeviceIdProvider(),
                senderName = settings.displayName,
                typeName = com.example.games.TYPE_GAME_PACKAGE,
                fileName = archiveFile.name,
                fileSizeBytes = archiveFile.length(),
                mimeType = com.example.games.GAME_PACKAGE_MIME,
                caption = gameId,
                forwardedFromName = targetPeerId,
                timestamp = System.currentTimeMillis()
            )
            val anySuccess = streamFileToIps(targetIps, header, archiveFile, trackProgress = true)
            onComplete(anySuccess)
        }
    }

    private fun relayGamePackageToPeers(
        excludeIp: String?,
        targetPeerId: String,
        header: FileTransferHeader,
        archiveFile: File
    ) {
        val specificIp = if (targetPeerId.isNotBlank()) {
            sessions.values.firstOrNull {
                !it.socket.isClosed && it.peerId == targetPeerId && it.remoteIp != excludeIp
            }?.remoteIp
        } else null
        val targetIps = if (!specificIp.isNullOrBlank()) {
            listOf(specificIp)
        } else {
            sessions.values
                .mapNotNull { it.remoteIp }
                .filter { it.isNotBlank() && it != excludeIp }
                .distinct()
        }
        if (targetIps.isEmpty() || !archiveFile.exists()) return
        val copyFile = File(archiveFile.parentFile, "relay_${System.currentTimeMillis()}_${archiveFile.name}")
        if (!runCatching { archiveFile.copyTo(copyFile, overwrite = true) }.isSuccess) return
        scope.launch {
            try {
                streamFileToIps(targetIps, header, copyFile, trackProgress = false)
            } finally {
                runCatching { copyFile.delete() }
            }
        }
    }

    fun dispatchFileBytesToIps(
        targetIps: List<String>,
        message: MessageEntity,
        targetRoomChatId: String,
        senderPeerId: String,
        senderDisplayName: String,
        onComplete: (Boolean) -> Unit
    ) {
        val filePath = message.filePath
        if (targetIps.isEmpty() || filePath.isNullOrBlank()) {
            onComplete(false)
            return
        }
        val file = File(filePath)
        if (!file.exists()) {
            onComplete(false)
            return
        }

        scope.launch {
            val header = P2pWireIo.buildFileHeader(
                message = message,
                file = file,
                targetRoomChatId = targetRoomChatId,
                senderPeerId = senderPeerId,
                senderDisplayName = senderDisplayName
            )
            val anySuccess = streamFileToIps(targetIps, header, file, trackProgress = true)
            chatRepository.updateMessageStatus(
                message.id,
                if (anySuccess) MessageStatus.SENT else MessageStatus.FAILED
            )
            onComplete(anySuccess)
        }
    }

    private fun streamFileToIps(
        targetIps: List<String>,
        header: FileTransferHeader,
        file: File,
        trackProgress: Boolean
    ): Boolean {
        val headerJson = P2pJson.encodeFileHeader(header)
        var anySuccess = false
        targetIps.forEach { ip ->
            val ok = runCatching {
                P2pWireIo.connectSocketWithP2pFallback(ip, P2pTransportEngine.PORT_FILE, 6000).use { socket ->
                    socket.soTimeout = 30_000
                    val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                    P2pWireIo.writeLengthPrefixedString(out, headerJson)
                    val buffer = ByteArray(16384)
                    var sent = 0L
                    val total = file.length().coerceAtLeast(1L)
                    FileInputStream(file).use { fis ->
                        while (true) {
                            val read = fis.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            sent += read
                            if (trackProgress) {
                                _fileProgress.update { it + (header.messageId to (sent.toFloat() / total.toFloat())) }
                            }
                        }
                    }
                    out.flush()
                    true
                }
            }.getOrDefault(false)
            if (ok) anySuccess = true
        }
        if (trackProgress) {
            _fileProgress.update { it - header.messageId }
        }
        return anySuccess
    }
}
