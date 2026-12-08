package com.example.berbagibarang.services

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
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
import java.io.File
import java.util.Locale
import kotlin.math.max

data class RecordedVoiceNote(
    val bytes: ByteArray,
    val durationSec: Int
)

fun formatAudioDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

/**
 * Merekam pesan suara (Voice Note) format AAC / MPEG-4 (.m4a) yang kompatibel penuh antara Android & iOS.
 */
class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    val isRecording: Boolean
        get() = recorder != null

    fun start() {
        cancel()
        val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        try {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(44_100)
            rec.setAudioEncodingBitRate(64_000)
            rec.setAudioChannels(1)
            rec.setMaxDuration(60_000)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()

            recorder = rec
            outputFile = file
            startedAtMs = SystemClock.elapsedRealtime()
        } catch (e: Exception) {
            runCatching { rec.release() }
            runCatching { file.delete() }
            recorder = null
            outputFile = null
            throw e
        }
    }

    /** Membaca amplitudo mikrofon saat ini (0f..1f) untuk animasi equalizer rekaman. */
    fun normalizedAmplitude(): Float {
        val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        return (amp / 22_000f).coerceIn(0.08f, 1f)
    }

    fun elapsedSeconds(): Int {
        if (startedAtMs <= 0L) return 0
        return ((SystemClock.elapsedRealtime() - startedAtMs) / 1000L).toInt().coerceAtLeast(0)
    }

    /** Menghentikan rekaman dan mengembalikan byte `.m4a` beserta durasi detik. */
    fun stopAndRead(): RecordedVoiceNote? {
        val rec = recorder ?: return null
        val file = outputFile
        val elapsedSec = max(1, ((SystemClock.elapsedRealtime() - startedAtMs) / 1000L).toInt())

        recorder = null
        outputFile = null
        startedAtMs = 0L

        val stoppedCleanly = runCatching {
            rec.stop()
            true
        }.getOrDefault(false)
        runCatching { rec.release() }

        if (!stoppedCleanly || file == null || !file.exists() || file.length() < 512L) {
            runCatching { file?.delete() }
            return null
        }

        val bytes = runCatching { file.readBytes() }.getOrNull()
        runCatching { file.delete() }
        if (bytes == null || bytes.isEmpty()) return null
        return RecordedVoiceNote(bytes = bytes, durationSec = elapsedSec)
    }

    fun cancel() {
        val rec = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        startedAtMs = 0L

        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
        runCatching { file?.delete() }
    }
}

data class VoicePlaybackState(
    val activeMessageId: String? = null,
    val isBuffering: Boolean = false,
    val isPlaying: Boolean = false,
    val progress: Float = 0f,
    val currentSec: Int = 0
)

/**
 * Pemutar pesan suara (MediaPlayer) untuk bubble obrolan dengan pelacakan progres real-time.
 */
class VoiceNotePlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    private val _state = MutableStateFlow(VoicePlaybackState())
    val state: StateFlow<VoicePlaybackState> = _state.asStateFlow()

    fun togglePlay(messageId: String, audioUrl: String, onError: (String) -> Unit = {}) {
        val current = _state.value
        if (current.activeMessageId == messageId) {
            val mp = mediaPlayer
            if (mp != null) {
                if (current.isPlaying) {
                    runCatching { mp.pause() }
                    progressJob?.cancel()
                    _state.value = current.copy(isPlaying = false)
                } else if (!current.isBuffering) {
                    runCatching { mp.start() }
                    startProgressTicker()
                    _state.value = current.copy(isPlaying = true)
                }
                return
            }
        }

        stop()
        _state.value = VoicePlaybackState(
            activeMessageId = messageId,
            isBuffering = true,
            isPlaying = false,
            progress = 0f,
            currentSec = 0
        )

        val mp = MediaPlayer()
        mediaPlayer = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            mp.setDataSource(audioUrl)
            mp.setOnPreparedListener { player ->
                if (mediaPlayer !== player) return@setOnPreparedListener
                player.start()
                _state.value = VoicePlaybackState(
                    activeMessageId = messageId,
                    isBuffering = false,
                    isPlaying = true,
                    progress = 0f,
                    currentSec = 0
                )
                startProgressTicker()
            }
            mp.setOnCompletionListener { player ->
                if (mediaPlayer !== player) return@setOnCompletionListener
                stop()
            }
            mp.setOnErrorListener { player, _, _ ->
                if (mediaPlayer === player) {
                    stop()
                    onError("Gagal memutar pesan suara.")
                }
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            stop()
            onError(e.message ?: "Gagal memutar pesan suara.")
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (playing) {
                    val dur = runCatching { mp.duration }.getOrDefault(0).coerceAtLeast(1)
                    val pos = runCatching { mp.currentPosition }.getOrDefault(0).coerceIn(0, dur)
                    _state.value = _state.value.copy(
                        isPlaying = true,
                        progress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                        currentSec = pos / 1000
                    )
                }
                delay(120)
            }
        }
    }

    fun stop() {
        progressJob?.cancel()
        progressJob = null
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        _state.value = VoicePlaybackState()
    }
}
