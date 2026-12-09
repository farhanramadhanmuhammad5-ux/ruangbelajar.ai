package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RuangKuliahApplication
import com.example.audio.WavFileUtils
import com.example.data.local.dao.CourseSummaryTuple
import com.example.data.local.entity.*
import com.example.data.preferences.AppSettings
import com.example.service.RecordingLiveState
import com.example.service.RecordingPhase
import com.example.service.RecordingStateHolder
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

data class RecoveredSessionNotice(
    val sessionId: Long,
    val title: String,
    val durationMs: Long
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RuangKuliahApplication
    private val repo = app.repository
    private val prefs = app.preferences

    val settings: StateFlow<AppSettings> = prefs.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AppSettings()
    )

    val semesters: StateFlow<List<SemesterEntity>> = repo.semesters.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val courses: StateFlow<List<CourseSummaryTuple>> = repo.coursesWithCounts.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val recentSessions: StateFlow<List<LectureSessionEntity>> = repo.allSessions.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val recentAttachments: StateFlow<List<AttachmentEntity>> = repo.allAttachments.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val processingJobs: StateFlow<List<ProcessingJobEntity>> = repo.allProcessingJobs.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val recordingLiveState: StateFlow<RecordingLiveState> = RecordingStateHolder.state

    val modelDownloadStates = app.modelManager.downloadStates

    private val _recoveredNotice = MutableStateFlow<RecoveredSessionNotice?>(null)
    val recoveredNotice: StateFlow<RecoveredSessionNotice?> = _recoveredNotice.asStateFlow()

    private val _backupStatus = MutableStateFlow<String?>(null)
    val backupStatus: StateFlow<String?> = _backupStatus.asStateFlow()

    init {
        checkCrashRecovery()
    }

    private fun checkCrashRecovery() {
        viewModelScope.launch {
            if (RecordingStateHolder.state.value.phase != RecordingPhase.IDLE) return@launch
            val unfinalized = repo.getUnfinalizedRecording() ?: return@launch
            val file = File(unfinalized.filePath)
            if (file.exists() && file.length() > WavFileUtils.HEADER_SIZE) {
                val durationMs = WavFileUtils.finalizeOrRecoverWavFile(file)
                repo.updateRecording(
                    unfinalized.copy(
                        fileSizeBytes = file.length(),
                        isRecovered = true,
                        isFinalized = true
                    )
                )
                val session = repo.getSessionById(unfinalized.sessionId)
                if (session != null) {
                    repo.updateSession(
                        session.copy(
                            durationMs = durationMs,
                            processingStatus = LectureProcessingStatus.RECORDED.name
                        )
                    )
                    _recoveredNotice.value = RecoveredSessionNotice(
                        sessionId = session.id,
                        title = session.title,
                        durationMs = durationMs
                    )
                }
            }
            prefs.clearRecordingCheckpoint()
        }
    }

    fun dismissRecoveredNotice() {
        _recoveredNotice.value = null
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setWhisperTier(tierId: String) {
        viewModelScope.launch { prefs.setSelectedWhisperTier(tierId) }
    }

    fun setCloudAiConsent(granted: Boolean) {
        viewModelScope.launch { prefs.setCloudAiConsentGranted(granted) }
    }

    fun setAutoBookmarkPhrases(phrases: List<String>) {
        viewModelScope.launch { prefs.setAutoBookmarkPhrases(phrases) }
    }

    fun completeInitialSetup(
        semesterName: String,
        academicYear: String,
        initialCourses: List<Triple<String, String, Long>>
    ) {
        viewModelScope.launch {
            if (semesterName.isNotBlank()) {
                val semId = repo.createSemester(semesterName, academicYear.ifBlank { "2026/2027" })
                initialCourses.forEach { (code, title, color) ->
                    if (title.isNotBlank()) {
                        repo.createCourse(
                            semesterId = semId,
                            classGroupId = null,
                            code = code,
                            title = title,
                            lecturerName = "",
                            colorHex = color,
                            iconKey = "book"
                        )
                    }
                }
            }
            prefs.setOnboardingCompleted(true)
        }
    }

    fun skipOnboarding() {
        viewModelScope.launch { prefs.setOnboardingCompleted(true) }
    }

    fun downloadModel(modelId: String) {
        viewModelScope.launch {
            app.modelManager.downloadModel(modelId)
        }
    }

    fun deleteModel(modelId: String) {
        app.modelManager.deleteModel(modelId)
    }

    fun createAndShareBackup() {
        viewModelScope.launch {
            _backupStatus.value = "Menyiapkan berkas cadangan ZIP..."
            runCatching {
                val zip = app.exportManager.createFullBackupZip()
                app.storageManager.shareFile(zip, "application/zip", "Simpan atau Bagikan Cadangan RuangKuliah AI")
                _backupStatus.value = "Cadangan siap: ${zip.name}"
            }.onFailure {
                _backupStatus.value = "Gagal membuat cadangan: ${it.localizedMessage}"
            }
        }
    }

    fun restoreBackup(uri: Uri) {
        viewModelScope.launch {
            _backupStatus.value = "Memulihkan data dari cadangan..."
            val result = app.exportManager.restoreFromBackupZip(uri)
            _backupStatus.value = result.getOrElse { "Gagal memulihkan: ${it.localizedMessage}" }
        }
    }

    fun clearBackupStatus() {
        _backupStatus.value = null
    }
}
