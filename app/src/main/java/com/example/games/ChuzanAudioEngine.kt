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
 * Fixed, non-configurable sound-effects synthesizer for «چوزان» (Chuzan).
 *
 * Strictly obeys spec:
 * - No background music.
 * - No mute/volume toggle or settings control.
 * - Plays crisp wooden tactile sound effects for:
 *   1. Piece selection (`playSelect`)
 *   2. Piece placement / movement (`playMove`)
 *   3. Double-mill «دوبرچوزان» achievement (`playDoberChuzan`)
 */
class ChuzanAudioEngine(context: Context) {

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
        var duration = 0.08f
        var freqStart = 320f
        var freqEnd = 120f
        var gain = 0.35f
        var noiseMix = 0.2f
        var decayRate = 28f
        var phase = 0.0
    }

    private val voices = Array(10) { SynthVoice() }
    private var voiceCursor = 0
    private val voiceLock = Any()

    @Volatile private var released = false
    private var audioThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    init {
        startAudioLoop()
    }

    private fun startAudioLoop() {
        val sampleRate = 22050
        val minBuf = runCatching {
            AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
        }.getOrDefault(2048).coerceAtLeast(2048)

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
            var lfsr = 0x3D91A75B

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
                if (!anyActive) {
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
        }, "ChuzanAudio").apply {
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
        if (released) return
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

    fun playSelect() {
        triggerPulse(
            freqStart = 540f,
            freqEnd = 660f,
            duration = 0.042f,
            gain = 0.16f,
            noiseMix = 0.08f,
            decayRate = 34f
        )
        vibrateOneShot(8L, 80)
    }

    fun playMove() {
        // Warm wooden coin tap onto a hardwood board
        triggerPulse(
            freqStart = 295f,
            freqEnd = 108f,
            duration = 0.085f,
            gain = 0.36f,
            noiseMix = 0.24f,
            decayRate = 30f
        )
        triggerPulse(
            freqStart = 175f,
            freqEnd = 78f,
            duration = 0.075f,
            gain = 0.22f,
            noiseMix = 0.12f,
            decayRate = 26f
        )
        vibrateOneShot(14L, 125)
    }

    fun playDoberChuzan() {
        // Celebratory rising harmonic chord for «دوبرچوزان»
        triggerPulse(523.25f, 523.25f, 0.16f, 0.24f, noiseMix = 0.02f, decayRate = 10f, delaySec = 0f)
        triggerPulse(659.25f, 659.25f, 0.18f, 0.24f, noiseMix = 0.02f, decayRate = 10f, delaySec = 0.09f)
        triggerPulse(783.99f, 783.99f, 0.22f, 0.25f, noiseMix = 0.02f, decayRate = 9f, delaySec = 0.18f)
        triggerPulse(1046.5f, 1046.5f, 0.34f, 0.28f, noiseMix = 0.02f, decayRate = 7f, delaySec = 0.27f)
        vibrateWaveform(longArrayOf(0, 22, 34, 24, 34, 42), intArrayOf(0, 175, 0, 200, 0, 245))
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
