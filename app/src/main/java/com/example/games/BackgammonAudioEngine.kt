package com.example.games

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Low-CPU procedural wood & dice sound + tactile haptic engine for 3D Backgammon.
 * Synthesizes realistic walnut clacks, ivory dice bounces, blot captures, and victory chords
 * with zero external audio assets.
 */
class BackgammonAudioEngine(context: Context) {

    private val appContext = context.applicationContext

    @Suppress("DEPRECATION")
    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    private class SynthVoice {
        @Volatile var active = false
        var delaySec = 0f
        var time = 0f
        var duration = 0.12f
        var freqStart = 240f
        var freqEnd = 95f
        var gain = 0.35f
        var noiseMix = 0.15f
        var decayRate = 18f
        var phase = 0.0
    }

    private val voices = Array(12) { SynthVoice() }
    private var voiceCursor = 0
    private val voiceLock = Any()

    @Volatile var muted: Boolean = false
    @Volatile private var released = false

    private var audioThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    init {
        startAudioLoop()
    }

    private fun startAudioLoop() {
        val sampleRate = 22050
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track?.release() }
            return
        }
        audioTrack = track
        runCatching { track.play() }

        audioThread = Thread({
            val chunkSamples = 512
            val pcm = ShortArray(chunkSamples)
            val dt = 1f / sampleRate
            var lfsr = 0x6D4B2A91

            while (!released) {
                var anyActive = false
                synchronized(voiceLock) {
                    for (v in voices) {
                        if (v.active) {
                            anyActive = true
                            break
                        }
                    }
                }
                if (muted || !anyActive) {
                    runCatching { Thread.sleep(20) }
                    continue
                }

                for (i in 0 until chunkSamples) {
                    var sample = 0f
                    val bit = ((lfsr ushr 0) xor (lfsr ushr 2) xor (lfsr ushr 3) xor (lfsr ushr 5)) and 1
                    lfsr = (lfsr ushr 1) or (bit shl 30)
                    val white = ((lfsr and 0xFFFF) / 32768f) - 1f

                    synchronized(voiceLock) {
                        for (v in voices) {
                            if (!v.active) continue
                            if (v.delaySec > 0f) {
                                v.delaySec -= dt
                                continue
                            }
                            val tNorm = (v.time / v.duration).coerceIn(0f, 1f)
                            val attack = if (tNorm < 0.03f) tNorm / 0.03f else 1f
                            val env = attack * exp((-v.decayRate * tNorm * v.duration).toDouble()).toFloat() * (1f - tNorm)
                            val freq = v.freqStart + (v.freqEnd - v.freqStart) * tNorm
                            v.phase += (2.0 * PI * freq) / sampleRate
                            if (v.phase > 2.0 * PI) v.phase -= 2.0 * PI

                            val tone = sin(v.phase).toFloat()
                            val sig = tone * (1f - v.noiseMix) + white * v.noiseMix
                            sample += sig * env * v.gain

                            v.time += dt
                            if (v.time >= v.duration) {
                                v.active = false
                            }
                        }
                    }

                    val clamped = (sample * 32767f).toInt().coerceIn(-32767, 32767)
                    pcm[i] = clamped.toShort()
                }

                val written = runCatching { track.write(pcm, 0, chunkSamples) }.getOrDefault(-1)
                if (written < 0) break
            }
        }, "BackgammonAudio").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY - 2
            start()
        }
    }

    private fun triggerPulse(
        freqStart: Float,
        freqEnd: Float,
        duration: Float,
        gain: Float,
        noiseMix: Float = 0.2f,
        decayRate: Float = 24f,
        delaySec: Float = 0f
    ) {
        if (muted || released) return
        synchronized(voiceLock) {
            val v = voices[voiceCursor]
            voiceCursor = (voiceCursor + 1) % voices.size
            v.delaySec = delaySec.coerceAtLeast(0f)
            v.time = 0f
            v.duration = duration.coerceAtLeast(0.025f)
            v.freqStart = freqStart
            v.freqEnd = freqEnd
            v.gain = gain
            v.noiseMix = noiseMix.coerceIn(0f, 1f)
            v.decayRate = decayRate
            v.phase = 0.0
            v.active = true
        }
    }

    fun playDiceRoll(isDoubles: Boolean = false) {
        // Organic bouncing ivory dice rattle across 340ms
        val offsets = floatArrayOf(0.0f, 0.065f, 0.13f, 0.195f, 0.255f, 0.32f)
        offsets.forEachIndexed { idx, d ->
            val f = 760f + (idx % 3) * 180f
            val g = 0.26f * (1f - idx * 0.11f)
            triggerPulse(f, f * 0.55f, duration = 0.048f, gain = g, noiseMix = 0.42f, decayRate = 40f, delaySec = d)
        }
        if (isDoubles) {
            triggerPulse(523f, 784f, duration = 0.14f, gain = 0.16f, noiseMix = 0.05f, decayRate = 12f, delaySec = 0.36f)
        }
        vibrateWaveform(
            longArrayOf(0, 14, 42, 16, 46, 14, 42, 18),
            intArrayOf(0, 140, 0, 180, 0, 150, 0, 210)
        )
    }

    fun playCheckerClack(isHit: Boolean = false, isBearOff: Boolean = false) {
        when {
            isHit -> {
                // Sharp wooden smack + secondary blot rattle
                triggerPulse(340f, 92f, duration = 0.11f, gain = 0.48f, noiseMix = 0.36f, decayRate = 28f)
                triggerPulse(620f, 210f, duration = 0.07f, gain = 0.28f, noiseMix = 0.28f, decayRate = 34f, delaySec = 0.045f)
                vibrateWaveform(longArrayOf(0, 28, 30, 38), intArrayOf(0, 220, 0, 255))
            }
            isBearOff -> {
                triggerPulse(440f, 660f, duration = 0.12f, gain = 0.24f, noiseMix = 0.08f, decayRate = 16f)
                triggerPulse(280f, 110f, duration = 0.075f, gain = 0.28f, noiseMix = 0.22f, decayRate = 30f, delaySec = 0.03f)
                vibrateOneShot(18L, 165)
            }
            else -> {
                // Warm walnut wood knock
                triggerPulse(290f, 105f, duration = 0.085f, gain = 0.36f, noiseMix = 0.24f, decayRate = 30f)
                vibrateOneShot(12L, 120)
            }
        }
    }

    fun playSelectChecker() {
        triggerPulse(540f, 620f, duration = 0.038f, gain = 0.15f, noiseMix = 0.12f, decayRate = 36f)
        vibrateOneShot(8L, 80)
    }

    fun playTurnConfirm() {
        triggerPulse(392f, 523f, duration = 0.09f, gain = 0.18f, noiseMix = 0.05f, decayRate = 18f)
        vibrateOneShot(14L, 130)
    }

    fun playVictoryFanfare() {
        triggerPulse(523f, 523f, duration = 0.16f, gain = 0.24f, noiseMix = 0.02f, decayRate = 10f, delaySec = 0f)
        triggerPulse(659f, 659f, duration = 0.18f, gain = 0.24f, noiseMix = 0.02f, decayRate = 10f, delaySec = 0.11f)
        triggerPulse(784f, 1046f, duration = 0.32f, gain = 0.28f, noiseMix = 0.02f, decayRate = 7f, delaySec = 0.22f)
        vibrateWaveform(longArrayOf(0, 22, 30, 22, 30, 44), intArrayOf(0, 170, 0, 200, 0, 255))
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
    private fun vibrateWaveform(timings: LongArray, amplitudes: IntArray) {
        val vib = vibrator ?: return
        runCatching {
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vib.hasAmplitudeControl()) {
                vib.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                vib.vibrate(timings, -1)
            }
        }
    }

    fun release() {
        released = true
        runCatching { audioThread?.interrupt() }
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
    }
}
