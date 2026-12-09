package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RuangKuliahApplication
import com.example.audio.WavFileUtils
import com.example.data.local.dao.CourseSummaryTuple
import com.example.data.local.entity.LectureProcessingStatus
import com.example.service.LectureRecordingService
import com.example.service.RecordingLiveState
import com.example.service.RecordingStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class RecordViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RuangKuliahApplication

    val courses: StateFlow<List<CourseSummaryTuple>> = app.repository.coursesWithCounts.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val liveState: StateFlow<RecordingLiveState> = RecordingStateHolder.state

    private val _selectedCourseId = MutableStateFlow<Long?>(null)
    val selectedCourseId: StateFlow<Long?> = _selectedCourseId.asStateFlow()

    private val _lectureTitleInput = MutableStateFlow("")
    val lectureTitleInput: StateFlow<String> = _lectureTitleInput.asStateFlow()

    private val _importMessage = MutableStateFlow<String?>(null)
    val importMessage: StateFlow<String?> = _importMessage.asStateFlow()

    fun selectCourse(courseId: Long) {
        _selectedCourseId.value = courseId
    }

    fun updateLectureTitle(title: String) {
        _lectureTitleInput.value = title
    }

    fun getAvailableStorageMb(): Long {
        val stat = StatFs(app.storageManager.recordingsDir.absolutePath)
        return stat.availableBytes / (1024L * 1024L)
    }

    fun startRecording() {
        val courseId = _selectedCourseId.value ?: courses.value.firstOrNull()?.id ?: return
        val title = _lectureTitleInput.value.trim().ifBlank {
            val count = System.currentTimeMillis() % 1000
            "Pertemuan Kuliah #$count"
        }
        val intent = Intent(app, LectureRecordingService::class.java).apply {
            action = LectureRecordingService.ACTION_START
            putExtra(LectureRecordingService.EXTRA_COURSE_ID, courseId)
            putExtra(LectureRecordingService.EXTRA_TITLE, title)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.startForegroundService(intent)
        } else {
            app.startService(intent)
        }
    }

    fun pauseRecording() {
        app.startService(Intent(app, LectureRecordingService::class.java).setAction(LectureRecordingService.ACTION_PAUSE))
    }

    fun resumeRecording() {
        app.startService(Intent(app, LectureRecordingService::class.java).setAction(LectureRecordingService.ACTION_RESUME))
    }

    fun addBookmark() {
        app.startService(Intent(app, LectureRecordingService::class.java).setAction(LectureRecordingService.ACTION_BOOKMARK))
    }

    fun stopRecording() {
        app.startService(Intent(app, LectureRecordingService::class.java).setAction(LectureRecordingService.ACTION_STOP))
        _lectureTitleInput.value = ""
    }

    fun importWavAudioAsSession(courseId: Long, uri: Uri, onSessionCreated: (Long) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val destFile = File(app.storageManager.recordingsDir, "impor_${System.currentTimeMillis()}.wav")
                withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output)
                        }
                    } ?: error("Tidak dapat membaca berkas audio.")
                }
                val duration = WavFileUtils.getWavDurationMs(destFile)
                val (sessionId, _) = app.repository.createLectureSessionWithAudio(
                    courseId = courseId,
                    folderId = null,
                    title = _lectureTitleInput.value.trim().ifBlank { "Rekaman Impor" },
                    filePath = destFile.absolutePath,
                    status = LectureProcessingStatus.RECORDED
                )
                app.repository.getSessionById(sessionId)?.let { sess ->
                    app.repository.updateSession(sess.copy(durationMs = duration))
                }
                app.repository.getRecordingForSession(sessionId)?.let { rec ->
                    app.repository.updateRecording(rec.copy(fileSizeBytes = destFile.length(), isFinalized = true))
                }
                _importMessage.value = "Audio kuliah berhasil diimpor."
                onSessionCreated(sessionId)
            }.onFailure {
                _importMessage.value = "Gagal mengimpor audio: ${it.localizedMessage}"
            }
        }
    }

    fun clearImportMessage() {
        _importMessage.value = null
    }
}
