package com.example.games

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Low-latency synthesized sci-fi SFX generator for Light Wars AR.
 * Zero external sound files needed; fully silenced when [isMuted] is true.
 */
class LightWarsArAudio {
    private val sampleRate = 22_050
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isMuted: Boolean = false

    fun playShot(weapon: ArWeaponType) {
        if (isMuted) return
        when (weapon) {
            ArWeaponType.PULSE_LASER -> playSweep(startHz = 1120f, endHz = 280f, durationMs = 95, gain = 0.24f)
            ArWeaponType.PLASMA_BURST -> playSweep(startHz = 680f, endHz = 140f, durationMs = 155, gain = 0.30f)
            ArWeaponType.RAIL_BEAM -> playSweep(startHz = 1480f, endHz = 95f, durationMs = 260, gain = 0.36f)
        }
    }

    fun playHit(isCrit: Boolean) {
        if (isMuted) return
        if (isCrit) {
            playSweep(startHz = 880f, endHz = 1660f, durationMs = 110, gain = 0.28f)
        } else {
            playSweep(startHz = 520f, endHz = 740f, durationMs = 65, gain = 0.20f)
        }
    }

    fun playKill() {
        if (isMuted) return
        playSweep(startHz = 360f, endHz = 70f, durationMs = 220, gain = 0.34f)
    }

    fun playShield() {
        if (isMuted) return
        playSweep(startHz = 240f, endHz = 620f, durationMs = 240, gain = 0.25f)
    }

    fun playDamage() {
        if (isMuted) return
        playSweep(startHz = 180f, endHz = 55f, durationMs = 190, gain = 0.35f)
    }

    fun playWave() {
        if (isMuted) return
        scope.launch {
            playToneBlocking(440f, 660f, 120, 0.24f)
            playToneBlocking(660f, 990f, 160, 0.26f)
        }
    }

    fun release() {
        scope.cancel()
    }

    private fun playSweep(startHz: Float, endHz: Float, durationMs: Int, gain: Float) {
        scope.launch {
            playToneBlocking(startHz, endHz, durationMs, gain)
        }
    }

    private fun playToneBlocking(startHz: Float, endHz: Float, durationMs: Int, gain: Float) {
        runCatching {
            val count = ((sampleRate * durationMs) / 1000).coerceAtLeast(128)
            val buffer = ShortArray(count)
            var phase = 0.0
            for (i in 0 until count) {
                val t = i.toFloat() / count.toFloat()
                val freq = startHz + (endHz - startHz) * t
                val env = exp(-t * 4.2f) * (1f - (if (t > 0.85f) (t - 0.85f) / 0.15f else 0f))
                phase += (2.0 * PI * freq) / sampleRate
                val sample = (sin(phase) * env * gain * Short.MAX_VALUE).toInt()
                buffer[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            val track = AudioTrack.Builder()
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
                .setBufferSizeInBytes(buffer.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(buffer, 0, buffer.size)
            track.play()
            Thread.sleep(durationMs.toLong() + 25L)
            track.stop()
            track.release()
        }
    }
}
