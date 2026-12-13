package com.example.media

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import androidx.camera.core.ImageProxy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.data.prefs.VideoCallQuality
import com.example.p2p.P2pTransportEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class CallMediaEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var audioSendJob: Job? = null
    private var audioRecvJob: Job? = null
    private var videoServerJob: Job? = null
    private var videoClientJob: Job? = null
    private var activeVideoReaderJob: Job? = null

    private var udpSendSocket: DatagramSocket? = null
    private var udpRecvSocket: DatagramSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private var videoServerSocket: ServerSocket? = null
    private var videoOutSocket: Socket? = null

    @Volatile
    private var activeAudioPeerIp: String? = null

    @Volatile
    private var isAudioCallActive: Boolean = false

    @Volatile
    private var activeVideoPeerIp: String? = null

    @Volatile
    private var isMicMuted: Boolean = false

    @Volatile
    private var isVideoCallActive: Boolean = false

    @Volatile
    private var videoQuality: VideoCallQuality = VideoCallQuality.BALANCED

    private val isEncodingFrame = AtomicBoolean(false)
    private val lastFrameAcceptedMs = AtomicLong(0L)

    // Conflated capacity-1 channel ensures only the freshest video frame is ever queued,
    // eliminating multi-second lag and stale frame accumulation on slower devices.
    @Volatile
    private var latestFrameChannel = Channel<ByteArray>(Channel.CONFLATED)

    private val _remoteVideoFrame = MutableStateFlow<ImageBitmap?>(null)
    val remoteVideoFrame: StateFlow<ImageBitmap?> = _remoteVideoFrame.asStateFlow()

    @SuppressLint("MissingPermission")
    fun startAudioCall(peerIp: String?) {
        val samePeer = isAudioCallActive &&
            audioRecvJob?.isActive == true &&
            (peerIp.isNullOrBlank() || peerIp == activeAudioPeerIp) &&
            (peerIp.isNullOrBlank() || audioSendJob?.isActive == true)
        if (samePeer) return

        stopAudioCall()
        isAudioCallActive = true
        activeAudioPeerIp = peerIp

        runCatching { audioManager.mode = AudioManager.MODE_IN_COMMUNICATION }

        val sampleRate = 16000
        val minRecBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        val minPlayBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        audioRecvJob = scope.launch {
            runCatching {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minPlayBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                audioTrack = track
                track.play()

                val sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(P2pTransportEngine.PORT_AUDIO_UDP))
                }
                udpRecvSocket = sock
                val buf = ByteArray(2048)
                val packet = DatagramPacket(buf, buf.size)
                while (isActive && !sock.isClosed) {
                    sock.receive(packet)
                    if (packet.length > 0) {
                        track.write(packet.data, 0, packet.length)
                    }
                }
            }
        }

        if (!peerIp.isNullOrBlank()) {
            audioSendJob = scope.launch {
                runCatching {
                    val recorder = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minRecBuf
                    )
                    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                        recorder.release()
                        return@runCatching
                    }
                    audioRecord = recorder

                    if (AcousticEchoCanceler.isAvailable()) {
                        echoCanceler = runCatching {
                            AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
                        }.getOrNull()
                    }
                    if (NoiseSuppressor.isAvailable()) {
                        noiseSuppressor = runCatching {
                            NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true }
                        }.getOrNull()
                    }

                    recorder.startRecording()

                    val sock = DatagramSocket()
                    udpSendSocket = sock
                    val targetAddr = InetAddress.getByName(peerIp)
                    val buf = ByteArray(1024)

                    while (isActive && recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        val read = recorder.read(buf, 0, buf.size)
                        if (read > 0 && !isMicMuted) {
                            val dp = DatagramPacket(buf, read, targetAddr, P2pTransportEngine.PORT_AUDIO_UDP)
                            sock.send(dp)
                        }
                    }
                }
            }
        }
    }

    fun startVideoStream(peerIp: String?, peerIpProvider: (() -> String?)? = null) {
        val resolvedInitialIp = peerIp ?: peerIpProvider?.invoke()
        val alreadyRunningForPeer = isVideoCallActive &&
            videoServerJob?.isActive == true &&
            videoServerSocket?.isClosed == false &&
            (resolvedInitialIp.isNullOrBlank() || resolvedInitialIp == activeVideoPeerIp) &&
            (videoClientJob?.isActive == true)
        if (alreadyRunningForPeer) return

        stopVideoStream()
        isVideoCallActive = true
        activeVideoPeerIp = resolvedInitialIp
        latestFrameChannel = Channel(Channel.CONFLATED)

        videoServerJob = scope.launch {
            while (isActive && isVideoCallActive) {
                var server: ServerSocket? = null
                runCatching {
                    server = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(P2pTransportEngine.PORT_VIDEO_TCP))
                    }
                    videoServerSocket = server
                    val decodeOpts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    while (isActive && isVideoCallActive && server?.isClosed == false) {
                        val client = server!!.accept()
                        activeVideoReaderJob?.cancel()
                        activeVideoReaderJob = launch {
                            runCatching {
                                client.tcpNoDelay = true
                                client.soTimeout = 7000
                                client.receiveBufferSize = 32_768
                                val dis = DataInputStream(BufferedInputStream(client.getInputStream(), 16_384))
                                while (isActive && isVideoCallActive && !client.isClosed) {
                                    val len = dis.readInt()
                                    if (len == 0) {
                                        // Heartbeat keep-alive frame when remote camera is off
                                        continue
                                    }
                                    if (len < 0 || len > MAX_VIDEO_FRAME_BYTES) break
                                    val bytes = ByteArray(len)
                                    dis.readFully(bytes)
                                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                                    if (bmp != null) {
                                        _remoteVideoFrame.value = bmp.asImageBitmap()
                                    }
                                }
                            }
                            runCatching { client.close() }
                        }
                    }
                }
                runCatching { server?.close() }
                if (isActive && isVideoCallActive) delay(300L)
            }
        }

        videoClientJob = scope.launch {
            while (isActive && isVideoCallActive) {
                val targetIp = peerIpProvider?.invoke()?.takeIf { it.isNotBlank() }
                    ?: activeVideoPeerIp?.takeIf { it.isNotBlank() }
                if (targetIp == null) {
                    delay(300L)
                    continue
                }
                activeVideoPeerIp = targetIp

                var socket: Socket? = null
                val sessionOk = runCatching {
                    val s = Socket().apply {
                        tcpNoDelay = true
                        soTimeout = 5000
                        sendBufferSize = 24_576
                    }
                    s.connect(InetSocketAddress(targetIp, P2pTransportEngine.PORT_VIDEO_TCP), 2500)
                    socket = s
                    videoOutSocket = s
                    val out = DataOutputStream(BufferedOutputStream(s.getOutputStream(), 16_384))

                    // Drain any stale frame queued prior to socket connect
                    while (latestFrameChannel.tryReceive().isSuccess) {
                        // discard old frame
                    }

                    var lastWriteAt = System.currentTimeMillis()
                    while (isActive && isVideoCallActive && !s.isClosed) {
                        val queued = kotlinx.coroutines.withTimeoutOrNull(1800L) {
                            latestFrameChannel.receive()
                        }
                        if (queued != null) {
                            out.writeInt(queued.size)
                            out.write(queued)
                            out.flush()
                            lastWriteAt = System.currentTimeMillis()
                        } else if (System.currentTimeMillis() - lastWriteAt >= 1800L) {
                            // Keepalive ping keeps socket open without tripping reader timeout
                            out.writeInt(0)
                            out.flush()
                            lastWriteAt = System.currentTimeMillis()
                        }
                    }
                    true
                }.getOrDefault(false)

                runCatching { socket?.close() }
                if (videoOutSocket === socket) {
                    videoOutSocket = null
                }
                if (isActive && isVideoCallActive) {
                    delay(if (sessionOk) 200L else 350L)
                }
            }
        }
    }

    fun clearRemoteVideoFrame() {
        _remoteVideoFrame.value = null
    }

    fun setVideoQuality(quality: VideoCallQuality) {
        videoQuality = quality
    }

    fun currentVideoQuality(): VideoCallQuality = videoQuality

    fun pushLocalVideoFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        if (!isVideoCallActive) {
            imageProxy.close()
            return
        }
        val quality = videoQuality
        val now = System.currentTimeMillis()
        if (now - lastFrameAcceptedMs.get() < quality.minIntervalMs ||
            !isEncodingFrame.compareAndSet(false, true)
        ) {
            imageProxy.close()
            return
        }
        lastFrameAcceptedMs.set(now)

        try {
            val jpegBytes = encodeImageProxyToJpeg(imageProxy, isFrontCamera, quality)
            if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                latestFrameChannel.trySend(jpegBytes)
            }
        } finally {
            imageProxy.close()
            isEncodingFrame.set(false)
        }
    }

    fun pushScreenShareBitmap(bitmap: Bitmap) {
        if (!isVideoCallActive || bitmap.isRecycled) return
        val quality = videoQuality
        val minInterval = quality.minIntervalMs.coerceAtLeast(MIN_SCREEN_SHARE_INTERVAL_MS)
        val now = System.currentTimeMillis()
        if (now - lastFrameAcceptedMs.get() < minInterval ||
            !isEncodingFrame.compareAndSet(false, true)
        ) {
            return
        }
        lastFrameAcceptedMs.set(now)

        try {
            val targetMaxDim = screenShareMaxDimForQuality(quality)
            val targetQuality = screenShareJpegQualityForQuality(quality)
            val transformed = transformAndScaleBitmap(
                source = bitmap,
                rotationDegrees = 0,
                mirrorHorizontal = false,
                maxDim = targetMaxDim
            )
            try {
                val baos = ByteArrayOutputStream(24_576)
                transformed.compress(Bitmap.CompressFormat.JPEG, targetQuality, baos)
                var bytes = baos.toByteArray()
                if (bytes.size > MAX_VIDEO_FRAME_BYTES) {
                    baos.reset()
                    transformed.compress(Bitmap.CompressFormat.JPEG, 52, baos)
                    bytes = baos.toByteArray()
                }
                if (bytes.isNotEmpty() && bytes.size <= MAX_VIDEO_FRAME_BYTES) {
                    latestFrameChannel.trySend(bytes)
                }
            } finally {
                if (transformed !== bitmap && !transformed.isRecycled) {
                    transformed.recycle()
                }
            }
        } finally {
            isEncodingFrame.set(false)
        }
    }

    private fun encodeImageProxyToJpeg(
        imageProxy: ImageProxy,
        isFrontCamera: Boolean,
        quality: VideoCallQuality
    ): ByteArray? {
        return runCatching {
            val rawBmp = imageProxy.toBitmap()
            val transformed = transformAndScaleBitmap(
                source = rawBmp,
                rotationDegrees = imageProxy.imageInfo.rotationDegrees,
                mirrorHorizontal = isFrontCamera,
                maxDim = quality.maxDim
            )
            val baos = ByteArrayOutputStream(12_288)
            transformed.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, baos)
            if (transformed !== rawBmp) {
                rawBmp.recycle()
            }
            transformed.recycle()
            baos.toByteArray()
        }.getOrNull()
    }

    fun setMuted(muted: Boolean) {
        isMicMuted = muted
    }

    @Suppress("DEPRECATION")
    fun setSpeakerphoneOn(enabled: Boolean) {
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isSpeakerphoneOn = enabled
        }
    }

    fun stopAudioCall() {
        isAudioCallActive = false
        activeAudioPeerIp = null
        audioSendJob?.cancel()
        audioRecvJob?.cancel()
        runCatching { echoCanceler?.release() }
        runCatching { noiseSuppressor?.release() }
        runCatching { audioRecord?.stop(); audioRecord?.release() }
        runCatching { audioTrack?.stop(); audioTrack?.release() }
        runCatching { udpSendSocket?.close() }
        runCatching { udpRecvSocket?.close() }
        echoCanceler = null
        noiseSuppressor = null
        audioRecord = null
        audioTrack = null
        udpSendSocket = null
        udpRecvSocket = null
    }

    fun stopVideoStream() {
        isVideoCallActive = false
        activeVideoPeerIp = null
        videoClientJob?.cancel()
        activeVideoReaderJob?.cancel()
        videoServerJob?.cancel()
        runCatching { videoOutSocket?.close() }
        runCatching { videoServerSocket?.close() }
        videoOutSocket = null
        videoServerSocket = null
        latestFrameChannel.close()
        isEncodingFrame.set(false)
        _remoteVideoFrame.value = null
    }

    fun stopAll() {
        stopAudioCall()
        stopVideoStream()
        setSpeakerphoneOn(false)
        runCatching { audioManager.mode = AudioManager.MODE_NORMAL }
    }

    companion object {
        private const val MIN_FRAME_INTERVAL_MS = 66L
        private const val MIN_SCREEN_SHARE_INTERVAL_MS = 85L
        private const val TARGET_VIDEO_MAX_DIM = 320
        private const val TARGET_JPEG_QUALITY = 58
        private const val MAX_VIDEO_FRAME_BYTES = 512_000

        fun screenShareMaxDimForQuality(quality: VideoCallQuality): Int = when (quality) {
            VideoCallQuality.DATA_SAVER -> 480
            VideoCallQuality.BALANCED -> 640
            VideoCallQuality.HIGH -> 800
        }

        fun screenShareJpegQualityForQuality(quality: VideoCallQuality): Int = when (quality) {
            VideoCallQuality.DATA_SAVER -> 60
            VideoCallQuality.BALANCED -> 72
            VideoCallQuality.HIGH -> 80
        }

        /**
         * Computes aspect-preserving VirtualDisplay capture dimensions (always even >= 2)
         * so GPU buffers and codecs on legacy and modern Android devices work cleanly.
         */
        fun computeScreenCaptureSize(
            screenWidth: Int,
            screenHeight: Int,
            maxDim: Int
        ): Pair<Int, Int> {
            if (screenWidth <= 0 || screenHeight <= 0 || maxDim <= 0) {
                return 360 to 640
            }
            val scale = minOf(maxDim.toFloat() / screenWidth.toFloat(), maxDim.toFloat() / screenHeight.toFloat(), 1f)
            val rawW = (screenWidth * scale).toInt().coerceAtLeast(2)
            val rawH = (screenHeight * scale).toInt().coerceAtLeast(2)
            val evenW = (rawW / 2) * 2
            val evenH = (rawH / 2) * 2
            return evenW.coerceAtLeast(2) to evenH.coerceAtLeast(2)
        }

        data class VideoTransformSpec(
            val normalizedRotation: Int,
            val targetWidth: Int,
            val targetHeight: Int,
            val scale: Float
        )

        fun computeVideoTransformSpec(
            sourceWidth: Int,
            sourceHeight: Int,
            rotationDegrees: Int,
            maxDim: Int
        ): VideoTransformSpec {
            val normRot = ((rotationDegrees % 360) + 360) % 360
            val swapAxes = normRot == 90 || normRot == 270
            val postRotW = if (swapAxes) sourceHeight else sourceWidth
            val postRotH = if (swapAxes) sourceWidth else sourceHeight
            val scale = if (postRotW > 0 && postRotH > 0 && maxDim > 0) {
                minOf(maxDim.toFloat() / postRotW.toFloat(), maxDim.toFloat() / postRotH.toFloat(), 1f)
            } else {
                1f
            }
            val targetW = (postRotW * scale).toInt().coerceAtLeast(if (postRotW > 0) 1 else 0)
            val targetH = (postRotH * scale).toInt().coerceAtLeast(if (postRotH > 0) 1 else 0)
            return VideoTransformSpec(
                normalizedRotation = normRot,
                targetWidth = targetW,
                targetHeight = targetH,
                scale = scale
            )
        }

        /**
         * Rotates, optionally mirrors, and downscales a frame bitmap in a single Matrix pass
         * while preserving exact aspect ratio (never stretching landscape <-> portrait).
         */
        fun transformAndScaleBitmap(
            source: Bitmap,
            rotationDegrees: Int,
            mirrorHorizontal: Boolean,
            maxDim: Int
        ): Bitmap {
            val spec = computeVideoTransformSpec(source.width, source.height, rotationDegrees, maxDim)
            if (spec.normalizedRotation == 0 && !mirrorHorizontal && spec.scale >= 0.999f) {
                return source
            }
            val matrix = Matrix().apply {
                if (spec.normalizedRotation != 0) {
                    postRotate(spec.normalizedRotation.toFloat())
                }
                if (mirrorHorizontal) {
                    postScale(-1f, 1f)
                }
                if (spec.scale < 0.999f) {
                    postScale(spec.scale, spec.scale)
                }
            }
            return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }
    }
}
