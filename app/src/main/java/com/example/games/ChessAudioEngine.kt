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
 * Low-CPU procedural wooden & stone chess sound + tactile haptic engine.
 */
class ChessAudioEngine(context: Context) {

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
        var duration = 0.1f
        var freqStart = 240f
        var freqEnd = 90f
        var gain = 0.35f
        var noiseMix = 0.2f
        var decayRate = 24f
        var phase = 0.0
    }

    private val voices = Array(10) { SynthVoice() }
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
            var lfsr = 0x5B2E9173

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

                    pcm[i] = (sample * 32767f).toInt().coerceIn(-32767, 32767).toShort()
                }

                val written = runCatching { track.write(pcm, 0, chunkSamples) }.getOrDefault(-1)
                if (written < 0) break
            }
        }, "ChessAudio").apply {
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

    fun playMove(isCapture: Boolean, isCastle: Boolean, isCheck: Boolean) {
        when {
            isCastle -> {
                triggerPulse(270f, 95f, 0.08f, 0.34f, noiseMix = 0.24f, decayRate = 30f, delaySec = 0f)
                triggerPulse(310f, 105f, 0.085f, 0.36f, noiseMix = 0.24f, decayRate = 30f, delaySec = 0.09f)
                vibrateWaveform(longArrayOf(0, 14, 48, 16), intArrayOf(0, 130, 0, 160))
            }
            isCapture -> {
                triggerPulse(360f, 88f, 0.11f, 0.46f, noiseMix = 0.38f, decayRate = 28f)
                vibrateOneShot(22L, 195)
            }
            else -> {
                triggerPulse(255f, 96f, 0.08f, 0.35f, noiseMix = 0.22f, decayRate = 32f)
                vibrateOneShot(12L, 120)
            }
        }
        if (isCheck) {
            triggerPulse(698f, 880f, 0.16f, 0.20f, noiseMix = 0.03f, decayRate = 14f, delaySec = 0.04f)
            vibrateWaveform(longArrayOf(0, 20, 32, 26), intArrayOf(0, 170, 0, 220))
        }
    }

    fun playSelect() {
        triggerPulse(520f, 600f, 0.035f, 0.14f, noiseMix = 0.10f, decayRate = 36f)
        vibrateOneShot(8L, 80)
    }

    fun playGameOver(isCheckmate: Boolean) {
        if (isCheckmate) {
            triggerPulse(523f, 523f, 0.15f, 0.22f, noiseMix = 0.02f, decayRate = 10f, delaySec = 0f)
            triggerPulse(659f, 659f, 0.17f, 0.22f, noiseMix = 0.02f, decayRate = 10f, delaySec = 0.11f)
            triggerPulse(784f, 1046f, 0.32f, 0.26f, noiseMix = 0.02f, decayRate = 7f, delaySec = 0.22f)
            vibrateWaveform(longArrayOf(0, 24, 30, 24, 30, 46), intArrayOf(0, 180, 0, 200, 0, 255))
        } else {
            triggerPulse(440f, 392f, 0.22f, 0.18f, noiseMix = 0.04f, decayRate = 12f)
            vibrateOneShot(24L, 150)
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
