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
import kotlin.math.abs
import kotlin.math.sin

/**
 * Lightweight zero-asset procedural sound & vibration engine for Neon City 3D.
 * Mixes a continuous speed-reactive jet hum with polyphonic synthesized SFX in real time.
 */
class NeonCityAudioHaptics(context: Context) {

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
        var time = 0f
        var duration = 0.25f
        var freqStart = 440f
        var freqEnd = 880f
        var gain = 0.3f
        var noiseMix = 0f
        var phase = 0.0
    }

    private val voices = Array(10) { SynthVoice() }
    private var voiceCursor = 0
    private val voiceLock = Any()

    @Volatile var muted: Boolean = false
    @Volatile var engineSpeedFactor: Float = 0.2f // 0f..1f
    @Volatile var engineActive: Boolean = true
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
            var humPhase1 = 0.0
            var humPhase2 = 0.0
            var lfsr = 0x5A391F23

            while (!released) {
                if (muted) {
                    pcm.fill(0)
                    runCatching { Thread.sleep(30) }
                    continue
                }

                val spd = engineSpeedFactor.coerceIn(0f, 1.5f)
                val humFreq = 72.0 + spd * 94.0
                val humGain = if (engineActive) (0.045f + spd * 0.04f) else 0f

                for (i in 0 until chunkSamples) {
                    // Subtle dual-oscillator futuristic turbine hum
                    humPhase1 += (2.0 * PI * humFreq) / sampleRate
                    humPhase2 += (2.0 * PI * humFreq * 1.5) / sampleRate
                    if (humPhase1 > 2.0 * PI) humPhase1 -= 2.0 * PI
                    if (humPhase2 > 2.0 * PI) humPhase2 -= 2.0 * PI

                    var sample = (sin(humPhase1) * 0.65 + sin(humPhase2) * 0.35).toFloat() * humGain

                    // White noise LFSR for whooshes & impacts
                    val bit = ((lfsr ushr 0) xor (lfsr ushr 2) xor (lfsr ushr 3) xor (lfsr ushr 5)) and 1
                    lfsr = (lfsr ushr 1) or (bit shl 30)
                    val white = ((lfsr and 0xFFFF) / 32768f) - 1f

                    for (v in voices) {
                        if (!v.active) continue
                        val tNorm = (v.time / v.duration).coerceIn(0f, 1f)
                        val env = (1f - tNorm) * (1f - tNorm) * (if (tNorm < 0.04f) tNorm / 0.04f else 1f)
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

                    val clamped = (sample * 32767f).toInt().coerceIn(-32767, 32767)
                    pcm[i] = clamped.toShort()
                }

                val written = runCatching { track.write(pcm, 0, chunkSamples) }.getOrDefault(-1)
                if (written < 0) break
            }
        }, "NeonCitySynthAudio").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY - 1
            start()
        }
    }

    private fun triggerTone(
        freqStart: Float,
        freqEnd: Float,
        duration: Float,
        gain: Float,
        noiseMix: Float = 0f
    ) {
        if (muted || released) return
        synchronized(voiceLock) {
            val v = voices[voiceCursor]
            voiceCursor = (voiceCursor + 1) % voices.size
            v.time = 0f
            v.duration = duration.coerceAtLeast(0.03f)
            v.freqStart = freqStart
            v.freqEnd = freqEnd
            v.gain = gain
            v.noiseMix = noiseMix.coerceIn(0f, 1f)
            v.phase = 0.0
            v.active = true
        }
    }

    fun playRingCollect(combo: Int, isGold: Boolean, isShield: Boolean) {
        val pitchShift = 1f + (combo - 1).coerceIn(0, 4) * 0.11f
        when {
            isGold -> {
                triggerTone(587f * pitchShift, 1175f * pitchShift, 0.22f, 0.24f)
                triggerTone(880f * pitchShift, 1568f * pitchShift, 0.28f, 0.20f)
                vibrateWaveform(longArrayOf(0, 18, 28, 28), intArrayOf(0, 180, 0, 240))
            }
            isShield -> {
                triggerTone(330f, 660f, 0.26f, 0.24f)
                triggerTone(495f, 990f, 0.30f, 0.18f)
                vibrateWaveform(longArrayOf(0, 22, 24, 30), intArrayOf(0, 160, 0, 220))
            }
            else -> {
                triggerTone(440f * pitchShift, 880f * pitchShift, 0.17f, 0.22f)
                vibrateOneShot(16L, 140)
            }
        }
    }

    fun playBoostEngage() {
        triggerTone(110f, 420f, 0.32f, 0.26f, noiseMix = 0.35f)
        triggerTone(220f, 740f, 0.24f, 0.16f, noiseMix = 0.15f)
        vibrateWaveform(longArrayOf(0, 28, 18, 42), intArrayOf(0, 180, 0, 255))
    }

    fun playNearMissOrSkim() {
        triggerTone(920f, 210f, 0.19f, 0.18f, noiseMix = 0.72f)
        vibrateOneShot(12L, 110)
    }

    fun playCrashImpact(fatal: Boolean) {
        triggerTone(160f, 42f, if (fatal) 0.48f else 0.32f, 0.38f, noiseMix = 0.68f)
        triggerTone(420f, 140f, 0.24f, 0.24f, noiseMix = 0.35f)
        if (fatal) {
            vibrateWaveform(longArrayOf(0, 70, 35, 110), intArrayOf(0, 255, 0, 255))
        } else {
            vibrateWaveform(longArrayOf(0, 50, 28, 65), intArrayOf(0, 220, 0, 240))
        }
    }

    fun playVictoryFanfare() {
        triggerTone(523f, 523f, 0.14f, 0.22f)
        triggerTone(659f, 784f, 0.22f, 0.22f)
        triggerTone(784f, 1046f, 0.34f, 0.24f)
        vibrateWaveform(longArrayOf(0, 22, 30, 22, 30, 40), intArrayOf(0, 180, 0, 200, 0, 255))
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
