package com.example.media

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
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
import com.example.p2p.P2pTransportEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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

class CallMediaEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var audioSendJob: Job? = null
    private var audioRecvJob: Job? = null
    private var videoServerJob: Job? = null
    private var videoClientJob: Job? = null

    private var udpSendSocket: DatagramSocket? = null
    private var udpRecvSocket: DatagramSocket? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private var videoServerSocket: ServerSocket? = null
    private var videoOutSocket: Socket? = null
    private var videoOutStream: DataOutputStream? = null

    @Volatile
    private var isMicMuted: Boolean = false

    @Volatile
    private var isVideoCallActive: Boolean = false

    @Volatile
    private var lastFrameSentMs: Long = 0L

    private val _remoteVideoFrame = MutableStateFlow<ImageBitmap?>(null)
    val remoteVideoFrame: StateFlow<ImageBitmap?> = _remoteVideoFrame.asStateFlow()

    @SuppressLint("MissingPermission")
    fun startAudioCall(peerIp: String?) {
        stopAudioCall()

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

    fun startVideoStream(peerIp: String?) {
        stopVideoStream()
        isVideoCallActive = true

        videoServerJob = scope.launch {
            runCatching {
                val server = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(P2pTransportEngine.PORT_VIDEO_TCP))
                }
                videoServerSocket = server
                while (isActive && !server.isClosed) {
                    val client = server.accept()
                    launch {
                        runCatching {
                            val dis = DataInputStream(BufferedInputStream(client.getInputStream()))
                            while (isActive && !client.isClosed) {
                                val len = dis.readInt()
                                if (len <= 0 || len > 512_000) break
                                val bytes = ByteArray(len)
                                dis.readFully(bytes)
                                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                if (bmp != null) {
                                    _remoteVideoFrame.value = bmp.asImageBitmap()
                                }
                            }
                        }
                        runCatching { client.close() }
                    }
                }
            }
        }

        if (!peerIp.isNullOrBlank()) {
            videoClientJob = scope.launch {
                var attempts = 0
                while (isActive && isVideoCallActive && attempts < 25) {
                    attempts++
                    val connected = runCatching {
                        val socket = Socket()
                        socket.connect(InetSocketAddress(peerIp, P2pTransportEngine.PORT_VIDEO_TCP), 2500)
                        videoOutSocket = socket
                        videoOutStream = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                        true
                    }.getOrDefault(false)
                    if (connected) break
                    delay(350)
                }
            }
        }
    }

    fun pushLocalVideoFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        val out = videoOutStream
        if (!isVideoCallActive || out == null) {
            imageProxy.close()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastFrameSentMs < 80L) {
            imageProxy.close()
            return
        }
        lastFrameSentMs = now

        val jpegBytes = runCatching {
            val nv21 = yuv420ToNv21StrideAware(imageProxy)
            val yuvImage = YuvImage(nv21, ImageFormat.NV21, imageProxy.width, imageProxy.height, null)
            val baos = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, imageProxy.width, imageProxy.height), 48, baos)
            val rawBmp = BitmapFactory.decodeByteArray(baos.toByteArray(), 0, baos.size())
                ?: return@runCatching null
            val matrix = Matrix().apply {
                postRotate(imageProxy.imageInfo.rotationDegrees.toFloat())
                if (isFrontCamera) postScale(-1f, 1f)
            }
            val rotated = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, matrix, true)
            val scaled = Bitmap.createScaledBitmap(rotated, 240, 320, true)
            val outBaos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 58, outBaos)
            rawBmp.recycle()
            if (rotated != rawBmp) rotated.recycle()
            if (scaled != rotated) scaled.recycle()
            outBaos.toByteArray()
        }.getOrNull()

        imageProxy.close()

        if (jpegBytes != null && jpegBytes.isNotEmpty()) {
            scope.launch {
                runCatching {
                    synchronized(out) {
                        out.writeInt(jpegBytes.size)
                        out.write(jpegBytes)
                        out.flush()
                    }
                }
            }
        }
    }

    private fun yuv420ToNv21StrideAware(image: ImageProxy): ByteArray {
        val width = image.width
        val height = image.height
        val ySize = width * height
        val uvSize = width * height / 2
        val nv21 = ByteArray(ySize + uvSize)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuffer = yPlane.buffer
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        var pos = 0
        for (row in 0 until height) {
            val rowStart = row * yRowStride
            if (yPixelStride == 1) {
                yBuffer.position(rowStart)
                yBuffer.get(nv21, pos, width)
                pos += width
            } else {
                for (col in 0 until width) {
                    nv21[pos++] = yBuffer.get(rowStart + col * yPixelStride)
                }
            }
        }

        val chromaHeight = height / 2
        val chromaWidth = width / 2
        val uRowStride = uPlane.rowStride
        val vRowStride = vPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vPixelStride = vPlane.pixelStride

        for (row in 0 until chromaHeight) {
            val uRowStart = row * uRowStride
            val vRowStart = row * vRowStride
            for (col in 0 until chromaWidth) {
                nv21[pos++] = vBuffer.get(vRowStart + col * vPixelStride)
                nv21[pos++] = uBuffer.get(uRowStart + col * uPixelStride)
            }
        }
        return nv21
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
        videoClientJob?.cancel()
        videoServerJob?.cancel()
        runCatching { videoOutSocket?.close() }
        runCatching { videoServerSocket?.close() }
        videoOutStream = null
        videoOutSocket = null
        videoServerSocket = null
        _remoteVideoFrame.value = null
    }

    fun stopAll() {
        stopAudioCall()
        stopVideoStream()
        setSpeakerphoneOn(false)
        runCatching { audioManager.mode = AudioManager.MODE_NORMAL }
    }
}
