package com.example.audio

import android.media.MediaPlayer
import android.media.PlaybackParams
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

data class AudioPlaybackState(
    val loadedFilePath: String = "",
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val errorMessage: String? = null
)

class AudioSyncPlayer {
    private var mediaPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null
    private var sampleStopJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _state = MutableStateFlow(AudioPlaybackState())
    val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

    fun loadFile(filePath: String) {
        if (_state.value.loadedFilePath == filePath && mediaPlayer != null) return
        releasePlayer()
        val file = File(filePath)
        if (!file.exists()) {
            _state.value = AudioPlaybackState(errorMessage = "Berkas audio tidak ditemukan.")
            return
        }
        try {
            val mp = MediaPlayer().apply {
                setDataSource(filePath)
                prepare()
                setOnCompletionListener {
                    stopTicker()
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        currentPositionMs = duration.toLong()
                    )
                }
            }
            mediaPlayer = mp
            _state.value = AudioPlaybackState(
                loadedFilePath = filePath,
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = mp.duration.toLong().coerceAtLeast(1L),
                speed = 1.0f
            )
        } catch (e: Exception) {
            _state.value = AudioPlaybackState(errorMessage = "Gagal memuat audio: ${e.localizedMessage}")
        }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        sampleStopJob?.cancel()
        if (mp.isPlaying) {
            mp.pause()
            stopTicker()
            _state.value = _state.value.copy(isPlaying = false, currentPositionMs = mp.currentPosition.toLong())
        } else {
            mp.start()
            startTicker()
            _state.value = _state.value.copy(isPlaying = true)
        }
    }

    fun seekTo(positionMs: Long) {
        val mp = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
        mp.seekTo(clamped.toInt())
        _state.value = _state.value.copy(currentPositionMs = clamped)
    }

    fun seekAndPlay(positionMs: Long) {
        val mp = mediaPlayer ?: return
        sampleStopJob?.cancel()
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
        mp.seekTo(clamped.toInt())
        if (!mp.isPlaying) {
            mp.start()
            startTicker()
        }
        _state.value = _state.value.copy(isPlaying = true, currentPositionMs = clamped)
    }

    fun setSpeed(speed: Float) {
        val mp = mediaPlayer ?: return
        runCatching {
            val wasPlaying = mp.isPlaying
            mp.playbackParams = PlaybackParams().setSpeed(speed)
            if (!wasPlaying && mp.isPlaying) {
                mp.pause()
            }
            _state.value = _state.value.copy(speed = speed)
        }
    }

    fun playSampleSnippet(filePath: String, startMs: Long, endMs: Long) {
        loadFile(filePath)
        val mp = mediaPlayer ?: return
        sampleStopJob?.cancel()
        mp.seekTo(startMs.toInt().coerceAtLeast(0))
        mp.start()
        startTicker()
        _state.value = _state.value.copy(isPlaying = true, currentPositionMs = startMs)
        val clipDuration = (endMs - startMs).coerceIn(1000L, 7000L)
        sampleStopJob = scope.launch {
            delay(clipDuration)
            if (mp.isPlaying) {
                mp.pause()
                stopTicker()
                _state.value = _state.value.copy(isPlaying = false)
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && mp.isPlaying) {
                    _state.value = _state.value.copy(currentPositionMs = mp.currentPosition.toLong())
                }
                delay(150L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun releasePlayer() {
        sampleStopJob?.cancel()
        stopTicker()
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        _state.value = AudioPlaybackState()
    }
}
