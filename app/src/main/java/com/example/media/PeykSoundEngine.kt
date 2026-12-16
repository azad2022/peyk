package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.prefs.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Unified sound & haptic feedback engine for incoming/outgoing calls, P2P peer connection,
 * multiplayer game invites, and in-game alerts. Observes UserPreferencesRepository live so
 * toggling sounds off in Settings takes effect immediately.
 */
class PeykSoundEngine(
    context: Context,
    prefsRepository: UserPreferencesRepository
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Suppress("DEPRECATION")
    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    @Volatile
    private var callSoundsEnabled: Boolean = true

    @Volatile
    private var gameAndConnectionSoundsEnabled: Boolean = true

    private val toneLock = Any()
    private var loopJob: Job? = null
    private var loopTrack: AudioTrack? = null
    private var activeCallToneMode: CallToneMode = CallToneMode.NONE

    private enum class CallToneMode {
        NONE,
        INCOMING_RING,
        OUTGOING_RINGBACK
    }

    init {
        scope.launch {
            prefsRepository.settingsFlow.collect { prefs ->
                callSoundsEnabled = prefs.callRingtoneEnabled
                gameAndConnectionSoundsEnabled = prefs.soundEffectsEnabled
                if (!prefs.callRingtoneEnabled) {
                    stopCallTone()
                }
            }
        }
    }

    fun isCallSoundEnabled(): Boolean = callSoundsEnabled

    fun isSoundEffectsEnabled(): Boolean = gameAndConnectionSoundsEnabled

    fun startIncomingRingtone(isVideo: Boolean) {
        if (!callSoundsEnabled) {
            stopCallTone()
            return
        }
        synchronized(toneLock) {
            if (activeCallToneMode == CallToneMode.INCOMING_RING && loopJob?.isActive == true) {
                return
            }
            stopCallToneLocked()
            activeCallToneMode = CallToneMode.INCOMING_RING

            val ringPcm = if (isVideo) {
                buildChimePcm(
                    sampleRate = SAMPLE_RATE,
                    notes = listOf(
                        ToneNote(587.3f, 587.3f, 0.00f, 0.16f, 0.34f),
                        ToneNote(740.0f, 740.0f, 0.14f, 0.16f, 0.36f),
                        ToneNote(880.0f, 880.0f, 0.28f, 0.24f, 0.38f),
                        ToneNote(740.0f, 740.0f, 0.50f, 0.20f, 0.32f),
                        ToneNote(880.0f, 987.8f, 0.72f, 0.32f, 0.36f)
                    ),
                    totalSec = 1.15f
                )
            } else {
                buildChimePcm(
                    sampleRate = SAMPLE_RATE,
                    notes = listOf(
                        ToneNote(523.3f, 523.3f, 0.00f, 0.18f, 0.34f),
                        ToneNote(659.3f, 659.3f, 0.16f, 0.18f, 0.36f),
                        ToneNote(784.0f, 784.0f, 0.32f, 0.28f, 0.38f),
                        ToneNote(659.3f, 784.0f, 0.62f, 0.32f, 0.34f)
                    ),
                    totalSec = 1.05f
                )
            }

            loopJob = scope.launch {
                while (isActive && callSoundsEnabled) {
                    val ringerMode = runCatching { audioManager?.ringerMode }.getOrNull()
                        ?: AudioManager.RINGER_MODE_NORMAL
                    if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
                        vibrateBurst(longArrayOf(0, 240, 140, 240))
                    }
                    if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                        runCatching { audioManager?.mode = AudioManager.MODE_RINGTONE }
                        playStaticPcmSync(
                            pcm = ringPcm,
                            usage = AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
                            contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                            registerAsLoopTrack = true
                        )
                    } else {
                        delay(1100L)
                    }
                    delay(1250L)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun startOutgoingRingback(speakerOn: Boolean) {
        if (!callSoundsEnabled) {
            stopCallTone()
            return
        }
        synchronized(toneLock) {
            if (activeCallToneMode == CallToneMode.OUTGOING_RINGBACK && loopJob?.isActive == true) {
                runCatching { audioManager?.isSpeakerphoneOn = speakerOn }
                return
            }
            stopCallToneLocked()
            activeCallToneMode = CallToneMode.OUTGOING_RINGBACK

            val ringbackPcm = buildDualSinePcm(
                sampleRate = SAMPLE_RATE,
                freqA = 425f,
                freqB = 450f,
                durationSec = 0.90f,
                gain = 0.20f
            )

            loopJob = scope.launch {
                runCatching {
                    audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
                    audioManager?.isSpeakerphoneOn = speakerOn
                }
                while (isActive && callSoundsEnabled) {
                    playStaticPcmSync(
                        pcm = ringbackPcm,
                        usage = AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING,
                        contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                        registerAsLoopTrack = true
                    )
                    delay(1950L)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun updateOutgoingRingbackSpeaker(speakerOn: Boolean) {
        synchronized(toneLock) {
            if (activeCallToneMode == CallToneMode.OUTGOING_RINGBACK) {
                runCatching { audioManager?.isSpeakerphoneOn = speakerOn }
            }
        }
    }

    fun stopCallTone() {
        synchronized(toneLock) {
            stopCallToneLocked()
        }
    }

    private fun stopCallToneLocked() {
        activeCallToneMode = CallToneMode.NONE
        loopJob?.cancel()
        loopJob = null
        val track = loopTrack
        loopTrack = null
        if (track != null) {
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
        }
        runCatching { vibrator?.cancel() }
    }

    fun playCallConnected() {
        if (!callSoundsEnabled) return
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(523.3f, 523.3f, 0.00f, 0.11f, 0.28f),
                ToneNote(659.3f, 784.0f, 0.09f, 0.18f, 0.30f)
            ),
            totalSec = 0.30f
        )
        playOneShot(
            pcm = pcm,
            usage = AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING
        )
    }

    fun playCallEnded() {
        if (!callSoundsEnabled) return
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(493.9f, 440.0f, 0.00f, 0.12f, 0.24f),
                ToneNote(392.0f, 293.7f, 0.11f, 0.18f, 0.24f)
            ),
            totalSec = 0.32f
        )
        playOneShot(
            pcm = pcm,
            usage = AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING
        )
    }

    fun playPeerConnected() {
        if (!gameAndConnectionSoundsEnabled) return
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(587.3f, 587.3f, 0.00f, 0.10f, 0.24f),
                ToneNote(880.0f, 880.0f, 0.08f, 0.18f, 0.26f)
            ),
            totalSec = 0.28f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_NOTIFICATION)
        vibrateOneShot(18L, 140)
    }

    fun playGameInvite() {
        if (!gameAndConnectionSoundsEnabled) return
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(523.3f, 523.3f, 0.00f, 0.11f, 0.28f),
                ToneNote(659.3f, 659.3f, 0.09f, 0.11f, 0.30f),
                ToneNote(784.0f, 1046.5f, 0.18f, 0.22f, 0.32f)
            ),
            totalSec = 0.42f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_NOTIFICATION)
        vibrateBurst(longArrayOf(0, 40, 60, 55))
    }

    fun playGameConnected() {
        if (!gameAndConnectionSoundsEnabled) return
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(659.3f, 659.3f, 0.00f, 0.10f, 0.26f),
                ToneNote(987.8f, 987.8f, 0.08f, 0.20f, 0.28f)
            ),
            totalSec = 0.30f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_GAME)
        vibrateOneShot(16L, 140)
    }

    fun playGameMove() {
        if (!gameAndConnectionSoundsEnabled) return
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(480f, 620f, 0.00f, 0.065f, 0.22f)
            ),
            totalSec = 0.08f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_GAME)
    }

    fun playGameWin() {
        if (!gameAndConnectionSoundsEnabled) return
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(523.3f, 523.3f, 0.00f, 0.11f, 0.24f),
                ToneNote(659.3f, 659.3f, 0.09f, 0.12f, 0.26f),
                ToneNote(784.0f, 1046.5f, 0.19f, 0.26f, 0.28f)
            ),
            totalSec = 0.46f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_GAME)
        vibrateBurst(longArrayOf(0, 24, 36, 38))
    }

    private fun playOneShot(
        pcm: ShortArray,
        usage: Int,
        contentType: Int = AudioAttributes.CONTENT_TYPE_SONIFICATION
    ) {
        if (pcm.isEmpty()) return
        scope.launch {
            playStaticPcmSync(
                pcm = pcm,
                usage = usage,
                contentType = contentType,
                registerAsLoopTrack = false
            )
        }
    }

    private suspend fun playStaticPcmSync(
        pcm: ShortArray,
        usage: Int,
        contentType: Int,
        registerAsLoopTrack: Boolean
    ) {
        val byteLen = pcm.size * 2
        if (byteLen <= 0) return

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(contentType)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(byteLen)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            return
        }

        if (registerAsLoopTrack) {
            synchronized(toneLock) {
                if (activeCallToneMode == CallToneMode.NONE) {
                    runCatching { track.release() }
                    return
                }
                loopTrack = track
            }
        }

        try {
            val written = runCatching { track.write(pcm, 0, pcm.size) }.getOrDefault(-1)
            if (written <= 0) return
            runCatching { track.play() }
            val durationMs = ((pcm.size * 1000L) / SAMPLE_RATE) + 60L
            delay(durationMs)
        } finally {
            if (registerAsLoopTrack) {
                synchronized(toneLock) {
                    if (loopTrack === track) loopTrack = null
                }
            }
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateOneShot(millis: Long, amplitude: Int) {
        val vib = vibrator ?: return
        runCatching {
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(millis, amplitude.coerceIn(1, 255)))
            } else {
                vib.vibrate(millis)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateBurst(timings: LongArray) {
        val vib = vibrator ?: return
        runCatching {
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                vib.vibrate(timings, -1)
            }
        }
    }

    fun release() {
        stopCallTone()
    }

    private data class ToneNote(
        val freqStart: Float,
        val freqEnd: Float,
        val startSec: Float,
        val durationSec: Float,
        val gain: Float
    )

    companion object {
        private const val SAMPLE_RATE = 22_050

        private fun buildChimePcm(
            sampleRate: Int,
            notes: List<ToneNote>,
            totalSec: Float
        ): ShortArray {
            val totalSamples = (sampleRate * totalSec).toInt().coerceAtLeast(1)
            val out = ShortArray(totalSamples)
            val phases = DoubleArray(notes.size)
            val dt = 1f / sampleRate

            for (i in 0 until totalSamples) {
                val t = i * dt
                var mix = 0f
                for (nIdx in notes.indices) {
                    val note = notes[nIdx]
                    val localT = t - note.startSec
                    if (localT < 0f || localT > note.durationSec) continue
                    val norm = (localT / note.durationSec).coerceIn(0f, 1f)
                    val attack = if (norm < 0.06f) norm / 0.06f else 1f
                    val env = attack * exp(-5.5 * norm).toFloat() * (1f - norm * 0.65f)
                    val freq = note.freqStart + (note.freqEnd - note.freqStart) * norm
                    phases[nIdx] += (2.0 * PI * freq) / sampleRate
                    val fundamental = sin(phases[nIdx]).toFloat()
                    val harmonic = sin(phases[nIdx] * 2.0).toFloat() * 0.16f
                    mix += (fundamental + harmonic) * env * note.gain
                }
                out[i] = (mix * 32767f).toInt().coerceIn(-32767, 32767).toShort()
            }
            return out
        }

        private fun buildDualSinePcm(
            sampleRate: Int,
            freqA: Float,
            freqB: Float,
            durationSec: Float,
            gain: Float
        ): ShortArray {
            val totalSamples = (sampleRate * durationSec).toInt().coerceAtLeast(1)
            val out = ShortArray(totalSamples)
            val fadeSamples = (sampleRate * 0.035f).toInt().coerceAtLeast(1)
            var phaseA = 0.0
            var phaseB = 0.0

            for (i in 0 until totalSamples) {
                phaseA += (2.0 * PI * freqA) / sampleRate
                phaseB += (2.0 * PI * freqB) / sampleRate
                val fadeIn = if (i < fadeSamples) i.toFloat() / fadeSamples else 1f
                val fadeOut = if (i > totalSamples - fadeSamples) {
                    (totalSamples - i).toFloat() / fadeSamples
                } else {
                    1f
                }
                val env = minOf(fadeIn, fadeOut).coerceIn(0f, 1f)
                val sig = ((sin(phaseA) + sin(phaseB)) * 0.5).toFloat() * gain * env
                out[i] = (sig * 32767f).toInt().coerceIn(-32767, 32767).toShort()
            }
            return out
        }
    }
}
