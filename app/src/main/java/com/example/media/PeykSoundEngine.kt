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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Unified, low-latency synthesized sound & haptic engine for Peyk.
 * Every category (connection request, peer handshake, game invite, voice call, video call)
 * has its own distinct melodic signature and plays reliably via `AudioTrack.MODE_STREAM`
 * with hardware-safe buffer sizing and live Settings synchronization.
 */
class PeykSoundEngine(
    context: Context,
    prefsRepository: UserPreferencesRepository
) {
    enum class SoundCue {
        NONE,
        CONNECTION_REQUEST,
        PEER_CONNECTED,
        GAME_INVITE_SENT,
        GAME_INVITE_INCOMING,
        GAME_CONNECTED,
        GAME_MOVE,
        GAME_WIN,
        VOICE_CALL_INCOMING,
        VIDEO_CALL_INCOMING,
        VOICE_CALL_OUTGOING,
        VIDEO_CALL_OUTGOING,
        CALL_CONNECTED,
        CALL_ENDED
    }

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
    private var callLoopJob: Job? = null
    private var callLoopTrack: AudioTrack? = null
    private var activeCallToneMode: CallToneMode = CallToneMode.NONE

    private var gameInviteLoopJob: Job? = null
    private var gameInviteTrack: AudioTrack? = null

    private val _lastPlayedCue = MutableStateFlow(SoundCue.NONE)
    val lastPlayedCue: StateFlow<SoundCue> = _lastPlayedCue.asStateFlow()

    private val _activeLoopCue = MutableStateFlow<SoundCue?>(null)
    val activeLoopCue: StateFlow<SoundCue?> = _activeLoopCue.asStateFlow()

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
                if (!prefs.soundEffectsEnabled) {
                    stopGameInviteTone()
                }
            }
        }
    }

    fun isCallSoundEnabled(): Boolean = callSoundsEnabled

    fun isSoundEffectsEnabled(): Boolean = gameAndConnectionSoundsEnabled

    // -------------------------------------------------------------------------
    // 1. Voice & Video Calls (Incoming + Outgoing distinctly separated)
    // -------------------------------------------------------------------------

    fun startIncomingRingtone(isVideo: Boolean) {
        if (!callSoundsEnabled) {
            stopCallTone()
            return
        }
        val cue = if (isVideo) SoundCue.VIDEO_CALL_INCOMING else SoundCue.VOICE_CALL_INCOMING
        synchronized(toneLock) {
            if (activeCallToneMode == CallToneMode.INCOMING_RING &&
                callLoopJob?.isActive == true &&
                _activeLoopCue.value == cue
            ) {
                return
            }
            stopCallToneLocked(restoreAudioMode = false)
            activeCallToneMode = CallToneMode.INCOMING_RING
            _lastPlayedCue.value = cue
            _activeLoopCue.value = cue

            val ringPcm = if (isVideo) {
                // Video call incoming: shimmering crystal cascade + bright octave lift
                buildChimePcm(
                    sampleRate = SAMPLE_RATE,
                    notes = listOf(
                        ToneNote(659.3f, 659.3f, 0.00f, 0.14f, 0.36f),
                        ToneNote(880.0f, 880.0f, 0.11f, 0.15f, 0.38f),
                        ToneNote(1174.7f, 1174.7f, 0.23f, 0.18f, 0.40f),
                        ToneNote(1318.5f, 1318.5f, 0.37f, 0.24f, 0.38f),
                        ToneNote(987.8f, 1318.5f, 0.65f, 0.34f, 0.36f)
                    ),
                    totalSec = 1.10f
                )
            } else {
                // Voice call incoming: warm classic telephone double-chord ring
                buildChimePcm(
                    sampleRate = SAMPLE_RATE,
                    notes = listOf(
                        ToneNote(440.0f, 440.0f, 0.00f, 0.22f, 0.34f),
                        ToneNote(554.4f, 554.4f, 0.00f, 0.22f, 0.28f),
                        ToneNote(523.3f, 523.3f, 0.24f, 0.26f, 0.36f),
                        ToneNote(659.3f, 659.3f, 0.24f, 0.26f, 0.28f),
                        ToneNote(440.0f, 440.0f, 0.58f, 0.22f, 0.32f),
                        ToneNote(523.3f, 659.3f, 0.80f, 0.30f, 0.34f)
                    ),
                    totalSec = 1.18f
                )
            }

            callLoopJob = scope.launch {
                while (isActive && callSoundsEnabled && activeCallToneMode == CallToneMode.INCOMING_RING) {
                    val ringerMode = runCatching { audioManager?.ringerMode }.getOrNull()
                        ?: AudioManager.RINGER_MODE_NORMAL
                    if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
                        vibrateBurst(longArrayOf(0, 260, 140, 260))
                    }
                    if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                        // Use STREAM_RING if audible; fallback to USAGE_MEDIA when notification/ring is muted on emulators/devices
                        val ringVol = runCatching {
                            audioManager?.getStreamVolume(AudioManager.STREAM_RING) ?: 1
                        }.getOrDefault(1)
                        val usage = if (ringVol > 0) {
                            AudioAttributes.USAGE_NOTIFICATION_RINGTONE
                        } else {
                            AudioAttributes.USAGE_MEDIA
                        }
                        playPcmStreamSync(
                            pcm = ringPcm,
                            usage = usage,
                            contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                            trackRegistration = TrackSlot.CALL_LOOP
                        )
                    } else {
                        delay(1150L)
                    }
                    delay(1200L)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun startOutgoingRingback(speakerOn: Boolean, isVideo: Boolean = false) {
        if (!callSoundsEnabled) {
            stopCallTone()
            return
        }
        val cue = if (isVideo) SoundCue.VIDEO_CALL_OUTGOING else SoundCue.VOICE_CALL_OUTGOING
        synchronized(toneLock) {
            if (activeCallToneMode == CallToneMode.OUTGOING_RINGBACK &&
                callLoopJob?.isActive == true &&
                _activeLoopCue.value == cue
            ) {
                runCatching { audioManager?.isSpeakerphoneOn = speakerOn }
                return
            }
            stopCallToneLocked(restoreAudioMode = false)
            activeCallToneMode = CallToneMode.OUTGOING_RINGBACK
            _lastPlayedCue.value = cue
            _activeLoopCue.value = cue

            val ringbackPcm = if (isVideo) {
                // Modern twin harmonic pulse for outgoing video calls
                buildChimePcm(
                    sampleRate = SAMPLE_RATE,
                    notes = listOf(
                        ToneNote(523.3f, 523.3f, 0.00f, 0.24f, 0.28f),
                        ToneNote(659.3f, 659.3f, 0.00f, 0.24f, 0.22f),
                        ToneNote(587.3f, 659.3f, 0.30f, 0.32f, 0.28f)
                    ),
                    totalSec = 0.72f
                )
            } else {
                // Classic dual-sine cadence for outgoing voice calls
                buildDualSinePcm(
                    sampleRate = SAMPLE_RATE,
                    freqA = 425f,
                    freqB = 450f,
                    durationSec = 0.85f,
                    gain = 0.34f
                )
            }

            callLoopJob = scope.launch {
                runCatching {
                    audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
                    audioManager?.isSpeakerphoneOn = speakerOn
                }
                while (isActive && callSoundsEnabled && activeCallToneMode == CallToneMode.OUTGOING_RINGBACK) {
                    val voiceVol = runCatching {
                        audioManager?.getStreamVolume(AudioManager.STREAM_VOICE_CALL) ?: 1
                    }.getOrDefault(1)
                    val usage = if (voiceVol > 0) {
                        AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING
                    } else {
                        AudioAttributes.USAGE_MEDIA
                    }
                    playPcmStreamSync(
                        pcm = ringbackPcm,
                        usage = usage,
                        contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                        trackRegistration = TrackSlot.CALL_LOOP
                    )
                    delay(1800L)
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

    /**
     * Stops only incoming call ringtone without accidentally killing an outgoing ringback tone.
     */
    fun stopIncomingRingtone() {
        synchronized(toneLock) {
            if (activeCallToneMode == CallToneMode.INCOMING_RING) {
                stopCallToneLocked(restoreAudioMode = true)
            }
        }
    }

    fun stopCallTone() {
        synchronized(toneLock) {
            stopCallToneLocked(restoreAudioMode = true)
        }
    }

    private fun stopCallToneLocked(restoreAudioMode: Boolean) {
        val prevMode = activeCallToneMode
        activeCallToneMode = CallToneMode.NONE
        if (_activeLoopCue.value == SoundCue.VOICE_CALL_INCOMING ||
            _activeLoopCue.value == SoundCue.VIDEO_CALL_INCOMING ||
            _activeLoopCue.value == SoundCue.VOICE_CALL_OUTGOING ||
            _activeLoopCue.value == SoundCue.VIDEO_CALL_OUTGOING
        ) {
            _activeLoopCue.value = null
        }
        callLoopJob?.cancel()
        callLoopJob = null
        val track = callLoopTrack
        callLoopTrack = null
        if (track != null) {
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
        }
        if (prevMode == CallToneMode.INCOMING_RING) {
            runCatching { vibrator?.cancel() }
        }
        if (restoreAudioMode && prevMode == CallToneMode.INCOMING_RING) {
            runCatching {
                if (audioManager?.mode == AudioManager.MODE_RINGTONE) {
                    audioManager.mode = AudioManager.MODE_NORMAL
                }
            }
        }
    }

    fun playCallConnected() {
        if (!callSoundsEnabled) return
        _lastPlayedCue.value = SoundCue.CALL_CONNECTED
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(523.3f, 523.3f, 0.00f, 0.11f, 0.34f),
                ToneNote(659.3f, 784.0f, 0.09f, 0.20f, 0.36f)
            ),
            totalSec = 0.32f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
    }

    fun playCallEnded() {
        if (!callSoundsEnabled) return
        _lastPlayedCue.value = SoundCue.CALL_ENDED
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(493.9f, 440.0f, 0.00f, 0.12f, 0.32f),
                ToneNote(392.0f, 293.7f, 0.11f, 0.20f, 0.32f)
            ),
            totalSec = 0.34f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_MEDIA)
    }

    // -------------------------------------------------------------------------
    // 2. Wi-Fi Direct / LAN Peer Connection Sounds
    // -------------------------------------------------------------------------

    /**
     * Plays when sending or receiving a peer connection request / auth challenge.
     * Distinct crisp sonar radar ping so users clearly hear a connection attempt.
     */
    fun playConnectionRequest() {
        if (!gameAndConnectionSoundsEnabled) return
        _lastPlayedCue.value = SoundCue.CONNECTION_REQUEST
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(784.0f, 1046.5f, 0.00f, 0.10f, 0.32f),
                ToneNote(1318.5f, 1318.5f, 0.10f, 0.14f, 0.28f)
            ),
            totalSec = 0.28f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_MEDIA)
        vibrateOneShot(18L, 125)
    }

    /**
     * Plays when Wi-Fi Direct / P2P socket connection succeeds cleanly.
     */
    fun playPeerConnected() {
        if (!gameAndConnectionSoundsEnabled) return
        _lastPlayedCue.value = SoundCue.PEER_CONNECTED
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(523.3f, 523.3f, 0.00f, 0.10f, 0.30f),
                ToneNote(659.3f, 659.3f, 0.08f, 0.10f, 0.32f),
                ToneNote(987.8f, 987.8f, 0.16f, 0.22f, 0.34f)
            ),
            totalSec = 0.40f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_MEDIA)
        vibrateOneShot(24L, 150)
    }

    // -------------------------------------------------------------------------
    // 3. Game Invite & In-Game Sounds
    // -------------------------------------------------------------------------

    /**
     * Plays when the local player dispatches a multiplayer game invitation.
     */
    fun playGameInviteSent() {
        if (!gameAndConnectionSoundsEnabled) return
        _lastPlayedCue.value = SoundCue.GAME_INVITE_SENT
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(587.3f, 784.0f, 0.00f, 0.11f, 0.32f),
                ToneNote(880.0f, 1174.7f, 0.10f, 0.16f, 0.34f)
            ),
            totalSec = 0.29f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_MEDIA)
        vibrateOneShot(16L, 120)
    }

    /**
     * Plays a repeating playful arcade chime while an incoming game invite modal is active.
     */
    fun startIncomingGameRingtone() {
        if (!gameAndConnectionSoundsEnabled) {
            stopGameInviteTone()
            return
        }
        synchronized(toneLock) {
            if (gameInviteLoopJob?.isActive == true) return
            _lastPlayedCue.value = SoundCue.GAME_INVITE_INCOMING
            _activeLoopCue.value = SoundCue.GAME_INVITE_INCOMING
            val invitePcm = buildGameInvitePcm()

            gameInviteLoopJob = scope.launch {
                repeat(4) { pulse ->
                    if (!isActive || !gameAndConnectionSoundsEnabled) return@launch
                    vibrateBurst(longArrayOf(0, 45, 70, 65))
                    playPcmStreamSync(
                        pcm = invitePcm,
                        usage = AudioAttributes.USAGE_MEDIA,
                        contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION,
                        trackRegistration = TrackSlot.GAME_LOOP
                    )
                    if (pulse < 3) {
                        delay(2000L)
                    }
                }
                synchronized(toneLock) {
                    if (_activeLoopCue.value == SoundCue.GAME_INVITE_INCOMING) {
                        _activeLoopCue.value = null
                    }
                    gameInviteLoopJob = null
                }
            }
        }
    }

    fun stopGameInviteTone() {
        synchronized(toneLock) {
            if (_activeLoopCue.value == SoundCue.GAME_INVITE_INCOMING) {
                _activeLoopCue.value = null
            }
            gameInviteLoopJob?.cancel()
            gameInviteLoopJob = null
            val track = gameInviteTrack
            gameInviteTrack = null
            if (track != null) {
                runCatching {
                    track.pause()
                    track.flush()
                    track.release()
                }
            }
        }
    }

    fun playGameInvite() {
        if (!gameAndConnectionSoundsEnabled) return
        _lastPlayedCue.value = SoundCue.GAME_INVITE_INCOMING
        playOneShot(pcm = buildGameInvitePcm(), usage = AudioAttributes.USAGE_MEDIA)
        vibrateBurst(longArrayOf(0, 40, 60, 55))
    }

    fun playGameConnected() {
        if (!gameAndConnectionSoundsEnabled) return
        _lastPlayedCue.value = SoundCue.GAME_CONNECTED
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(659.3f, 659.3f, 0.00f, 0.10f, 0.30f),
                ToneNote(784.0f, 784.0f, 0.08f, 0.11f, 0.32f),
                ToneNote(1174.7f, 1174.7f, 0.17f, 0.22f, 0.34f)
            ),
            totalSec = 0.41f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_MEDIA)
        vibrateOneShot(18L, 140)
    }

    fun playGameMove() {
        if (!gameAndConnectionSoundsEnabled) return
        _lastPlayedCue.value = SoundCue.GAME_MOVE
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(480f, 640f, 0.00f, 0.075f, 0.28f)
            ),
            totalSec = 0.10f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_MEDIA)
    }

    fun playGameWin() {
        if (!gameAndConnectionSoundsEnabled) return
        _lastPlayedCue.value = SoundCue.GAME_WIN
        val pcm = buildChimePcm(
            sampleRate = SAMPLE_RATE,
            notes = listOf(
                ToneNote(523.3f, 523.3f, 0.00f, 0.11f, 0.30f),
                ToneNote(659.3f, 659.3f, 0.09f, 0.12f, 0.32f),
                ToneNote(784.0f, 1046.5f, 0.19f, 0.28f, 0.34f)
            ),
            totalSec = 0.50f
        )
        playOneShot(pcm = pcm, usage = AudioAttributes.USAGE_MEDIA)
        vibrateBurst(longArrayOf(0, 24, 36, 38))
    }

    private fun buildGameInvitePcm(): ShortArray = buildChimePcm(
        sampleRate = SAMPLE_RATE,
        notes = listOf(
            ToneNote(523.3f, 523.3f, 0.00f, 0.10f, 0.32f),
            ToneNote(659.3f, 659.3f, 0.09f, 0.10f, 0.34f),
            ToneNote(784.0f, 784.0f, 0.18f, 0.11f, 0.36f),
            ToneNote(1046.5f, 1046.5f, 0.27f, 0.24f, 0.38f)
        ),
        totalSec = 0.55f
    )

    // -------------------------------------------------------------------------
    // Core Streaming AudioTrack Playback Engine
    // -------------------------------------------------------------------------

    private enum class TrackSlot {
        NONE,
        CALL_LOOP,
        GAME_LOOP
    }

    private fun playOneShot(
        pcm: ShortArray,
        usage: Int,
        contentType: Int = AudioAttributes.CONTENT_TYPE_SONIFICATION
    ) {
        if (pcm.isEmpty()) return
        scope.launch {
            playPcmStreamSync(
                pcm = pcm,
                usage = usage,
                contentType = contentType,
                trackRegistration = TrackSlot.NONE
            )
        }
    }

    private suspend fun playPcmStreamSync(
        pcm: ShortArray,
        usage: Int,
        contentType: Int,
        trackRegistration: TrackSlot
    ) {
        if (pcm.isEmpty()) return

        val minBufBytes = runCatching {
            AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
        }.getOrDefault(4096).coerceAtLeast(4096)

        val bufBytes = maxOf(minBufBytes, 4096)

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
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            return
        }

        synchronized(toneLock) {
            when (trackRegistration) {
                TrackSlot.CALL_LOOP -> {
                    if (activeCallToneMode == CallToneMode.NONE) {
                        runCatching { track.release() }
                        return
                    }
                    callLoopTrack = track
                }
                TrackSlot.GAME_LOOP -> {
                    if (gameInviteLoopJob == null) {
                        runCatching { track.release() }
                        return
                    }
                    gameInviteTrack = track
                }
                TrackSlot.NONE -> Unit
            }
        }

        try {
            runCatching { track.play() }
            var offset = 0
            while (offset < pcm.size && kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive != false) {
                val count = minOf(1024, pcm.size - offset)
                val written = runCatching {
                    track.write(pcm, offset, count, AudioTrack.WRITE_BLOCKING)
                }.getOrDefault(-1)
                if (written <= 0) break
                offset += written
            }
            // Write brief 55ms zero tail so hardware mixer finishes fading cleanly before stop()
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive != false) {
                val tail = ShortArray((SAMPLE_RATE * 0.055f).toInt().coerceAtLeast(512))
                runCatching { track.write(tail, 0, tail.size, AudioTrack.WRITE_BLOCKING) }
                delay(45L)
            }
        } finally {
            synchronized(toneLock) {
                if (callLoopTrack === track) callLoopTrack = null
                if (gameInviteTrack === track) gameInviteTrack = null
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
        stopGameInviteTone()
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
                    val env = attack * exp(-5.0 * norm).toFloat() * (1f - norm * 0.60f)
                    val freq = note.freqStart + (note.freqEnd - note.freqStart) * norm
                    phases[nIdx] += (2.0 * PI * freq) / sampleRate
                    val fundamental = sin(phases[nIdx]).toFloat()
                    val harmonic = sin(phases[nIdx] * 2.0).toFloat() * 0.18f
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
