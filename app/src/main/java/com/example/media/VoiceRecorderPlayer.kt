package com.example.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    val currentSeconds: Int = 0,
    val speedMultiplier: Float = 1f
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
    private val maxAmplitudeSamples = 1024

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
                val norm = kotlin.math.sqrt((amp / 32767f).coerceIn(0f, 1f))
                val normalized = (12f + norm * 86f).toInt().coerceIn(12, 98)
                if (collectedAmplitudes.size >= maxAmplitudeSamples) {
                    val decimated = collectedAmplitudes.filterIndexed { idx, _ -> idx % 2 == 0 }
                    collectedAmplitudes.clear()
                    collectedAmplitudes.addAll(decimated)
                }
                collectedAmplitudes.add(normalized)
                val secs = ((System.currentTimeMillis() - recordingStartMs) / 1000L).toInt()
                _recorderState.update {
                    it.copy(
                        elapsedSeconds = secs,
                        liveAmplitudes = collectedAmplitudes.takeLast(32)
                    )
                }
                delay(65)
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

        val sampledWaveform = downsampleWaveform(collectedAmplitudes, 32)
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

    fun togglePlayVoice(
        messageId: String,
        filePath: String,
        initialSeekFraction: Float? = null
    ) {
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

        val currentSpeed = current.speedMultiplier
        val mp = MediaPlayer()
        mediaPlayer = mp
        val setupOk = runCatching {
            mp.setDataSource(file.absolutePath)
            mp.setOnErrorListener { failedPlayer, _, _ ->
                if (mediaPlayer === failedPlayer) {
                    stopPlayback()
                } else {
                    runCatching { failedPlayer.release() }
                }
                true
            }
            mp.setOnCompletionListener { completedPlayer ->
                if (mediaPlayer === completedPlayer) {
                    stopPlayback()
                } else {
                    runCatching { completedPlayer.release() }
                }
            }
            mp.setOnPreparedListener { preparedPlayer ->
                if (mediaPlayer !== preparedPlayer) {
                    runCatching { preparedPlayer.release() }
                    return@setOnPreparedListener
                }
                runCatching {
                    if (currentSpeed != 1f) {
                        runCatching { preparedPlayer.playbackParams = preparedPlayer.playbackParams.setSpeed(currentSpeed) }
                    }
                    val seekTarget = initialSeekFraction?.coerceIn(0f, 1f)
                    val dur = runCatching { preparedPlayer.duration }.getOrDefault(0)
                    var startSec = 0
                    var startProg = 0f
                    if (seekTarget != null && dur > 0) {
                        val targetMs = (dur * seekTarget).toInt()
                        runCatching { preparedPlayer.seekTo(targetMs) }
                        startSec = targetMs / 1000
                        startProg = seekTarget
                    }
                    preparedPlayer.start()
                    _playbackState.value = VoicePlaybackState(
                        playingMessageId = messageId,
                        isPlaying = true,
                        progress = startProg,
                        currentSeconds = startSec,
                        speedMultiplier = currentSpeed
                    )
                    startPlaybackTicker(messageId)
                }.onFailure {
                    stopPlayback()
                }
            }
            mp.prepareAsync()
            true
        }.getOrDefault(false)

        if (!setupOk) {
            mediaPlayer = null
            runCatching { mp.release() }
            return
        }

        _playbackState.value = VoicePlaybackState(
            playingMessageId = messageId,
            isPlaying = false,
            progress = initialSeekFraction?.coerceIn(0f, 1f) ?: 0f,
            currentSeconds = 0,
            speedMultiplier = currentSpeed
        )
    }

    fun cyclePlaybackSpeed(): Float {
        val current = _playbackState.value
        val nextSpeed = when {
            current.speedMultiplier < 1.25f -> 1.5f
            current.speedMultiplier < 1.75f -> 2f
            else -> 1f
        }
        val mp = mediaPlayer
        if (mp != null) {
            runCatching {
                val wasPlaying = mp.isPlaying
                mp.playbackParams = mp.playbackParams.setSpeed(nextSpeed)
                if (!wasPlaying && mp.isPlaying) {
                    mp.pause()
                }
            }
        }
        _playbackState.update { it.copy(speedMultiplier = nextSpeed) }
        return nextSpeed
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
                val speed = _playbackState.value.speedMultiplier
                _playbackState.value = VoicePlaybackState(
                    playingMessageId = messageId,
                    isPlaying = true,
                    progress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                    currentSeconds = pos / 1000,
                    speedMultiplier = speed
                )
                delay(60)
            }
        }
    }

    fun seekTo(messageId: String, filePath: String, fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        val current = _playbackState.value
        if (current.playingMessageId != messageId || mediaPlayer == null) {
            togglePlayVoice(messageId, filePath, initialSeekFraction = clamped)
            return
        }
        val mp = mediaPlayer ?: return
        val dur = runCatching { mp.duration }.getOrDefault(0)
        if (dur > 0) {
            val targetMs = (dur * clamped).toInt()
            runCatching { mp.seekTo(targetMs) }
            _playbackState.update {
                it.copy(
                    progress = clamped,
                    currentSeconds = targetMs / 1000
                )
            }
        }
    }

    fun stopPlayback() {
        playbackTickerJob?.cancel()
        playbackTickerJob = null
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        _playbackState.value = VoicePlaybackState(speedMultiplier = _playbackState.value.speedMultiplier)
    }

    fun release() {
        cancelRecording()
        stopPlayback()
        collectedAmplitudes.clear()
        scope.cancel()
    }

    private fun downsampleWaveform(source: List<Int>, targetCount: Int): List<Int> {
        if (source.isEmpty()) return List(targetCount) { 26 }
        if (source.size == targetCount) return source
        if (source.size < targetCount) {
            return (0 until targetCount).map { i ->
                val srcPos = (i.toFloat() / (targetCount - 1).coerceAtLeast(1)) * (source.size - 1)
                val lo = srcPos.toInt().coerceIn(0, source.lastIndex)
                val hi = (lo + 1).coerceIn(0, source.lastIndex)
                val frac = srcPos - lo
                (source[lo] * (1f - frac) + source[hi] * frac).toInt().coerceIn(12, 98)
            }
        }
        val step = source.size.toFloat() / targetCount
        return (0 until targetCount).map { i ->
            val start = (i * step).toInt().coerceIn(0, source.lastIndex)
            val end = ((i + 1) * step).toInt().coerceIn(start + 1, source.size)
            val avg = source.subList(start, end).average().toInt()
            avg.coerceIn(12, 98)
        }
    }
}
