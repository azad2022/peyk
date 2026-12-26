package com.example.games.ar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Generates offline unique player chest markers (`PEYK_AR:v1:<peerId>`) via bundled ZXing.
 * Zero internet or external assets needed; displays directly inside PEYK or can be printed.
 */
object PeykARMarkerGenerator {
    fun generateMarkerBitmap(peerId: String, sizePx: Int = 512): Bitmap? =
        encodeQrBitmap(PeykARMarkerCodec.buildPayload(peerId), sizePx)

    fun generateSpatialAnchorBitmap(sessionId: String, markerSizeCm: Float = 16f, sizePx: Int = 512): Bitmap? =
        encodeQrBitmap(PeykARMarkerCodec.buildSpatialAnchorPayload(sessionId, markerSizeCm), sizePx)

    private fun encodeQrBitmap(payload: String, sizePx: Int): Bitmap? = runCatching {
        val writer = QRCodeWriter()
        val hints = mapOf(EncodeHintType.MARGIN to 2)
        val matrix = writer.encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val rowOff = y * sizePx
            for (x in 0 until sizePx) {
                pixels[rowOff + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        }
    }.getOrNull()
}

enum class PeykARSfx {
    COUNTDOWN_TICK,
    MATCH_START,
    WEAPON_SELECT,
    FIRE_PULSE,
    FIRE_PLASMA,
    FIRE_RAIL,
    HIT_BODY,
    HIT_CRIT,
    DAMAGE_TAKEN,
    SHIELD_ACTIVATE,
    PLAYER_ELIMINATED,
    VICTORY,
    DEFEAT,
    WAVE_CLEAR,
    CONNECTION_LOST,
    CONNECTION_RESTORED
}

/**
 * Low-latency, multi-stream offline SoundPool SFX bank generated into app cache WAV files
 * on a background IO thread. Supports simultaneous overlapping audio, AudioFocus, mute, and volume.
 */
class PeykARSoundPool(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val soundIds = mutableMapOf<PeykARSfx, Int>()
    private var focusRequest: AudioFocusRequest? = null
    private var released = false

    @Volatile
    var isMuted: Boolean = false

    @Volatile
    var masterVolume: Float = 0.85f

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    init {
        scope.launch {
            requestFocus()
            val dir = File(appContext.cacheDir, "peyk_ar_sfx")
            if (!dir.exists()) dir.mkdirs()
            PeykARSfx.entries.forEach { sfx ->
                if (released) return@forEach
                runCatching {
                    val file = File(dir, "${sfx.name.lowercase()}.wav")
                    if (!file.exists() || file.length() == 0L) {
                        writeWavFile(file, synthesize(sfx))
                    }
                    if (!released) {
                        val id = soundPool.load(file.absolutePath, 1)
                        synchronized(soundIds) { soundIds[sfx] = id }
                    }
                }
            }
        }
    }

    fun play(sfx: PeykARSfx, volumeScale: Float = 1f) {
        if (isMuted || released) return
        val id = synchronized(soundIds) { soundIds[sfx] } ?: return
        val vol = (masterVolume * volumeScale).coerceIn(0f, 1f)
        runCatching { soundPool.play(id, vol, vol, 1, 0, 1f) }
    }

    fun release() {
        released = true
        scope.cancel()
        abandonFocus()
        runCatching { soundPool.release() }
    }

    private fun requestFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .build()
                focusRequest = req
                audioManager?.requestAudioFocus(req)
            }
        }
    }

    private fun abandonFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
            }
        }
    }

    private fun synthesize(sfx: PeykARSfx): ShortArray {
        val sr = 22_050
        return when (sfx) {
            PeykARSfx.COUNTDOWN_TICK -> sweep(sr, 660f, 660f, 110, 0.50f)
            PeykARSfx.MATCH_START -> chord(sr, listOf(440f, 660f, 880f), 260, 0.55f)
            PeykARSfx.WEAPON_SELECT -> sweep(sr, 520f, 880f, 70, 0.35f)
            PeykARSfx.FIRE_PULSE -> sweep(sr, 1180f, 260f, 95, 0.45f)
            PeykARSfx.FIRE_PLASMA -> sweep(sr, 640f, 120f, 155, 0.58f)
            PeykARSfx.FIRE_RAIL -> sweep(sr, 1520f, 85f, 260, 0.68f)
            PeykARSfx.HIT_BODY -> sweep(sr, 540f, 780f, 65, 0.42f)
            PeykARSfx.HIT_CRIT -> sweep(sr, 920f, 1740f, 120, 0.56f)
            PeykARSfx.DAMAGE_TAKEN -> sweep(sr, 185f, 52f, 210, 0.68f)
            PeykARSfx.SHIELD_ACTIVATE -> sweep(sr, 230f, 660f, 230, 0.48f)
            PeykARSfx.PLAYER_ELIMINATED -> sweep(sr, 400f, 65f, 340, 0.66f)
            PeykARSfx.VICTORY -> chord(sr, listOf(523f, 659f, 784f, 1046f), 420, 0.58f)
            PeykARSfx.DEFEAT -> sweep(sr, 380f, 140f, 400, 0.55f)
            PeykARSfx.WAVE_CLEAR -> chord(sr, listOf(440f, 554f, 659f), 280, 0.48f)
            PeykARSfx.CONNECTION_LOST -> sweep(sr, 420f, 210f, 220, 0.48f)
            PeykARSfx.CONNECTION_RESTORED -> sweep(sr, 420f, 840f, 180, 0.48f)
        }
    }

    private fun sweep(sr: Int, startHz: Float, endHz: Float, ms: Int, gain: Float): ShortArray {
        val count = ((sr * ms) / 1000).coerceAtLeast(128)
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count.toFloat()
            val freq = startHz + (endHz - startHz) * t
            val env = exp(-t * 3.8f) * (if (t > 0.85f) (1f - t) / 0.15f else 1f)
            phase += (2.0 * PI * freq) / sr
            out[i] = (sin(phase) * env * gain * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun chord(sr: Int, freqs: List<Float>, ms: Int, gain: Float): ShortArray {
        val count = ((sr * ms) / 1000).coerceAtLeast(256)
        val out = ShortArray(count)
        val norm = gain / freqs.size.coerceAtLeast(1)
        for (i in 0 until count) {
            val t = i.toFloat() / count.toFloat()
            val env = exp(-t * 2.5f) * (if (t > 0.85f) (1f - t) / 0.15f else 1f)
            var sum = 0.0
            for (f in freqs) {
                sum += sin(2.0 * PI * f * i / sr)
            }
            out[i] = (sum * env * norm * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun writeWavFile(file: File, pcm: ShortArray) {
        val dataBytes = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataBytes)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1.toShort()) // PCM
            putShort(1.toShort()) // mono
            putInt(22_050)
            putInt(22_050 * 2)
            putShort(2.toShort())
            putShort(16.toShort())
            put("data".toByteArray())
            putInt(dataBytes)
        }.array()
        FileOutputStream(file).use { fos ->
            fos.write(header)
            val body = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
            pcm.forEach { body.putShort(it) }
            fos.write(body.array())
        }
    }
}
