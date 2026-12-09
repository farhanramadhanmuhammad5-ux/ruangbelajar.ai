package com.example.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class RecordingPhase {
    IDLE,
    RECORDING,
    PAUSED,
    ERROR
}

data class RecordingLiveState(
    val phase: RecordingPhase = RecordingPhase.IDLE,
    val sessionId: Long = -1L,
    val courseId: Long = -1L,
    val lectureTitle: String = "",
    val filePath: String = "",
    val elapsedMs: Long = 0L,
    val waveformSamples: List<Float> = emptyList(),
    val statusMessage: String = "Siap merekam",
    val errorMessage: String? = null,
    val bookmarkCount: Int = 0
)

object RecordingStateHolder {
    private val _state = MutableStateFlow(RecordingLiveState())
    val state: StateFlow<RecordingLiveState> = _state.asStateFlow()

    fun update(transform: (RecordingLiveState) -> RecordingLiveState) {
        _state.value = transform(_state.value)
    }

    fun reset() {
        _state.value = RecordingLiveState()
    }
}
