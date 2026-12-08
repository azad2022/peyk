package com.example.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class VoiceRecorderState(
    val isRecording: Boolean = false,
    val elapsedSeconds: Int = 0,
    val liveAmplitudes: List<Int> = emptyList()
)

data class VoicePlaybackState(
    val playingMessageId: String? = null,
    val isPlaying: Boolean = false,
    val progress: Float = 0f,
    val currentSeconds: Int = 0
)

data class RecordedVoiceResult(
    val filePath: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val durationSec: Int,
    val waveformCsv: String
)

class VoiceRecorderPlayer(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var recorder: MediaRecorder? = null
    private var currentOutputFile: File? = null
    private var recordingStartMs: Long = 0L
    private var recordingTickerJob: Job? = null
    private val collectedAmplitudes = mutableListOf<Int>()

    private var mediaPlayer: MediaPlayer? = null
    private var playbackTickerJob: Job? = null

    private val _recorderState = MutableStateFlow(VoiceRecorderState())
    val recorderState: StateFlow<VoiceRecorderState> = _recorderState.asStateFlow()

    private val _playbackState = MutableStateFlow(VoicePlaybackState())
    val playbackState: StateFlow<VoicePlaybackState> = _playbackState.asStateFlow()

    fun startRecording(mediaDir: File): Boolean {
        stopPlayback()
        cancelRecording()

        val fileName = "voice_${System.currentTimeMillis()}.m4a"
        val outFile = File(mediaDir, fileName)
        currentOutputFile = outFile
        collectedAmplitudes.clear()

        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        val started = runCatching {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(64000)
            mr.setAudioSamplingRate(32000)
            mr.setOutputFile(outFile.absolutePath)
            mr.prepare()
            mr.start()
            true
        }.getOrDefault(false)

        if (!started) {
            runCatching { mr.release() }
            currentOutputFile = null
            return false
        }

        recorder = mr
        recordingStartMs = System.currentTimeMillis()
        _recorderState.value = VoiceRecorderState(isRecording = true, elapsedSeconds = 0)

        recordingTickerJob = scope.launch {
            while (isActive) {
                val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                val normalized = ((amp / 32767f) * 100f).toInt().coerceIn(8, 100)
                collectedAmplitudes.add(normalized)
                val secs = ((System.currentTimeMillis() - recordingStartMs) / 1000L).toInt()
                _recorderState.update {
                    it.copy(
                        elapsedSeconds = secs,
                        liveAmplitudes = collectedAmplitudes.takeLast(28)
                    )
                }
                delay(70)
            }
        }
        return true
    }

    fun stopAndSaveRecording(): RecordedVoiceResult? {
        recordingTickerJob?.cancel()
        val mr = recorder ?: return null
        val file = currentOutputFile
        val durationSec = ((System.currentTimeMillis() - recordingStartMs) / 1000L).toInt().coerceAtLeast(1)

        val stopOk = runCatching { mr.stop() }.isSuccess
        runCatching { mr.release() }
        recorder = null
        currentOutputFile = null
        _recorderState.value = VoiceRecorderState()

        if (!stopOk || file == null || !file.exists() || file.length() == 0L) {
            file?.let { runCatching { it.delete() } }
            return null
        }

        val sampledWaveform = downsampleWaveform(collectedAmplitudes, 28)
        return RecordedVoiceResult(
            filePath = file.absolutePath,
            fileName = file.name,
            fileSizeBytes = file.length(),
            durationSec = durationSec,
            waveformCsv = sampledWaveform.joinToString(",")
        )
    }

    fun cancelRecording() {
        recordingTickerJob?.cancel()
        runCatching {
            recorder?.stop()
            recorder?.release()
        }
        recorder = null
        currentOutputFile?.let { runCatching { it.delete() } }
        currentOutputFile = null
        collectedAmplitudes.clear()
        _recorderState.value = VoiceRecorderState()
    }

    fun togglePlayVoice(messageId: String, filePath: String) {
        val current = _playbackState.value
        if (current.playingMessageId == messageId && mediaPlayer != null) {
            if (current.isPlaying) {
                runCatching { mediaPlayer?.pause() }
                _playbackState.update { it.copy(isPlaying = false) }
            } else {
                runCatching { mediaPlayer?.start() }
                _playbackState.update { it.copy(isPlaying = true) }
                startPlaybackTicker(messageId)
            }
            return
        }

        stopPlayback()
        val file = File(filePath)
        if (!file.exists()) return

        val mp = MediaPlayer()
        val ok = runCatching {
            mp.setDataSource(file.absolutePath)
            mp.prepare()
            mp.setOnCompletionListener {
                stopPlayback()
            }
            mp.start()
            true
        }.getOrDefault(false)

        if (!ok) {
            runCatching { mp.release() }
            return
        }

        mediaPlayer = mp
        _playbackState.value = VoicePlaybackState(
            playingMessageId = messageId,
            isPlaying = true,
            progress = 0f,
            currentSeconds = 0
        )
        startPlaybackTicker(messageId)
    }

    private fun startPlaybackTicker(messageId: String) {
        playbackTickerJob?.cancel()
        playbackTickerJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (!playing) break
                val pos = runCatching { mp.currentPosition }.getOrDefault(0)
                val dur = runCatching { mp.duration }.getOrDefault(1).coerceAtLeast(1)
                _playbackState.value = VoicePlaybackState(
                    playingMessageId = messageId,
                    isPlaying = true,
                    progress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                    currentSeconds = pos / 1000
                )
                delay(60)
            }
        }
    }

    fun seekTo(messageId: String, filePath: String, fraction: Float) {
        val current = _playbackState.value
        if (current.playingMessageId != messageId || mediaPlayer == null) {
            togglePlayVoice(messageId, filePath)
        }
        val mp = mediaPlayer ?: return
        val dur = runCatching { mp.duration }.getOrDefault(0)
        if (dur > 0) {
            val targetMs = (dur * fraction.coerceIn(0f, 1f)).toInt()
            runCatching { mp.seekTo(targetMs) }
            _playbackState.update {
                it.copy(
                    progress = fraction.coerceIn(0f, 1f),
                    currentSeconds = targetMs / 1000
                )
            }
        }
    }

    fun stopPlayback() {
        playbackTickerJob?.cancel()
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _playbackState.value = VoicePlaybackState()
    }

    private fun downsampleWaveform(source: List<Int>, targetCount: Int): List<Int> {
        if (source.isEmpty()) return List(targetCount) { 20 }
        if (source.size <= targetCount) return source
        val step = source.size.toFloat() / targetCount
        return (0 until targetCount).map { i ->
            val idx = (i * step).toInt().coerceIn(0, source.lastIndex)
            source[idx]
        }
    }
}
