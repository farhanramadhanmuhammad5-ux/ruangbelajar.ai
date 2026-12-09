package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RuangKuliahApplication
import com.example.audio.AudioPlaybackState
import com.example.audio.AudioSyncPlayer
import com.example.data.local.entity.*
import com.example.worker.SpeechProcessingWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface AiEnhancementUiState {
    data object Idle : AiEnhancementUiState
    data class Loading(val message: String) : AiEnhancementUiState
    data class Success(val message: String) : AiEnhancementUiState
    data class Error(val message: String) : AiEnhancementUiState
}

class LectureWorkspaceViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RuangKuliahApplication
    private val repo = app.repository
    private val player = AudioSyncPlayer()

    val playbackState: StateFlow<AudioPlaybackState> = player.state

    private val _sessionId = MutableStateFlow(-1L)

    val session: StateFlow<LectureSessionEntity?> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observeSession(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val course: StateFlow<CourseEntity?> = session
        .filterNotNull()
        .flatMapLatest { repo.observeCourse(it.courseId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val recording: StateFlow<AudioRecordingEntity?> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observeRecordingForSession(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val speakers: StateFlow<List<SpeakerProfileEntity>> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observeSpeakersForSession(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val segments: StateFlow<List<TranscriptSegmentEntity>> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observeSegmentsForSession(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val structuredNote: StateFlow<StructuredNoteEntity?> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observeStructuredNoteForSession(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val bookmarks: StateFlow<List<BookmarkEntity>> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observeBookmarksForSession(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalNotes: StateFlow<List<PersonalNoteEntity>> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observePersonalNotesForSession(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val attachments: StateFlow<List<AttachmentEntity>> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observeAttachmentsForSession(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val flashcards: StateFlow<List<FlashcardEntity>> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observeFlashcardsForSession(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val processingJob: StateFlow<ProcessingJobEntity?> = _sessionId
        .filter { it > 0L }
        .flatMapLatest { repo.observeProcessingJob(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _aiState = MutableStateFlow<AiEnhancementUiState>(AiEnhancementUiState.Idle)
    val aiState: StateFlow<AiEnhancementUiState> = _aiState.asStateFlow()

    private val _inLectureSearch = MutableStateFlow("")
    val inLectureSearch: StateFlow<String> = _inLectureSearch.asStateFlow()

    fun bindSession(sessionId: Long) {
        if (_sessionId.value == sessionId) return
        _sessionId.value = sessionId
        viewModelScope.launch {
            repo.observeRecordingForSession(sessionId).filterNotNull().firstOrNull()?.let { rec ->
                player.loadFile(rec.filePath)
            }
        }
    }

    fun updateInLectureSearch(query: String) {
        _inLectureSearch.value = query
    }

    fun ensureAudioLoaded() {
        recording.value?.filePath?.let { player.loadFile(it) }
    }

    fun togglePlayPause() {
        ensureAudioLoaded()
        player.togglePlayPause()
    }

    fun seekTo(ms: Long) {
        ensureAudioLoaded()
        player.seekTo(ms)
    }

    fun seekAndPlay(ms: Long) {
        ensureAudioLoaded()
        player.seekAndPlay(ms)
    }

    fun setPlaybackSpeed(speed: Float) {
        player.setSpeed(speed)
    }

    fun playSpeakerSample(speaker: SpeakerProfileEntity) {
        val path = recording.value?.filePath ?: return
        player.playSampleSnippet(path, speaker.sampleStartMs, speaker.sampleEndMs)
    }

    fun checkModelsForDiarization(): String? {
        val hasSeg = app.modelManager.resolveSegmentationModelPath() != null
        val hasEmb = app.modelManager.resolveSpeakerEmbeddingModelPath() != null
        return if (!hasSeg || !hasEmb) {
            "Model Pyannote Segmentation & 3D-Speaker Embedding belum diunduh. Buka Pengaturan -> Manajer Model Offline."
        } else null
    }

    fun checkModelsForTranscription(tierId: String): String? {
        return if (app.modelManager.resolveWhisperFiles(tierId) == null) {
            "Model Whisper Bahasa Indonesia ($tierId) belum diunduh. Buka Pengaturan -> Manajer Model Offline."
        } else null
    }

    fun startSpeakerDiarization() {
        val sid = _sessionId.value
        if (sid <= 0L) return
        val err = checkModelsForDiarization()
        if (err != null) {
            _aiState.value = AiEnhancementUiState.Error(err)
            return
        }
        SpeechProcessingWorker.enqueueDiarization(app, sid)
    }

    fun selectLecturerAndTranscribe(
        speakerId: Long,
        customLecturerName: String,
        saveAsCourseProfile: Boolean,
        whisperTierId: String
    ) {
        val sid = _sessionId.value
        if (sid <= 0L) return
        val err = checkModelsForTranscription(whisperTierId)
        if (err != null) {
            _aiState.value = AiEnhancementUiState.Error(err)
            return
        }
        viewModelScope.launch {
            if (customLecturerName.isNotBlank()) {
                speakers.value.firstOrNull { it.id == speakerId }?.let { sp ->
                    repo.updateSpeaker(sp.copy(displayName = customLecturerName.trim()))
                }
            }
            repo.selectLecturerForSession(sid, speakerId, saveAsCourseProfile)
            SpeechProcessingWorker.enqueueTranscription(app, sid)
        }
    }

    fun reprocessWithDifferentLecturer(speakerId: Long, whisperTierId: String) {
        selectLecturerAndTranscribe(speakerId, "", saveAsCourseProfile = false, whisperTierId = whisperTierId)
    }

    fun mergeSpeakers(sourceSpeakerId: Long, targetSpeakerId: Long) {
        val sid = _sessionId.value
        if (sid <= 0L) return
        viewModelScope.launch {
            repo.mergeSpeakers(sid, sourceSpeakerId, targetSpeakerId)
        }
    }

    fun splitSegmentToNewSpeaker(segment: TranscriptSegmentEntity, newLabel: String) {
        val sid = _sessionId.value
        if (sid <= 0L) return
        viewModelScope.launch {
            repo.splitSegmentToNewSpeaker(sid, segment, newLabel.ifBlank { "Pembicara Baru" })
        }
    }

    fun updateSegmentText(segment: TranscriptSegmentEntity, newText: String) {
        viewModelScope.launch {
            repo.updateSegment(segment.copy(text = newText.trim()))
        }
    }

    fun toggleSegmentHighlight(segment: TranscriptSegmentEntity) {
        viewModelScope.launch {
            repo.updateSegment(segment.copy(isHighlighted = !segment.isHighlighted))
        }
    }

    fun updateSegmentAnnotation(segment: TranscriptSegmentEntity, annotation: String) {
        viewModelScope.launch {
            repo.updateSegment(segment.copy(userAnnotation = annotation.trim()))
        }
    }

    fun toggleSegmentIsLecturer(segment: TranscriptSegmentEntity) {
        viewModelScope.launch {
            repo.updateSegment(segment.copy(isLecturerSegment = !segment.isLecturerSegment, isOverlapping = false))
        }
    }

    fun addBookmarkAtCurrentPosition(label: String) {
        val sid = _sessionId.value
        if (sid <= 0L) return
        val pos = player.state.value.currentPositionMs
        viewModelScope.launch {
            repo.addBookmark(sid, pos, label.ifBlank { "Penanda Kuliah" })
        }
    }

    fun deleteBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch { repo.deleteBookmark(bookmark) }
    }

    fun saveEditedStructuredNote(updated: StructuredNoteEntity) {
        val cid = session.value?.courseId ?: return
        viewModelScope.launch {
            repo.saveStructuredNote(cid, updated.copy(updatedAt = System.currentTimeMillis()))
            _aiState.value = AiEnhancementUiState.Success("Catatan terstruktur berhasil disimpan.")
        }
    }

    fun rebuildStructuredNoteLocally() {
        val sess = session.value ?: return
        viewModelScope.launch {
            val note = app.academicAiManager.buildLocalStructuredNote(sess, course.value, segments.value)
            repo.saveStructuredNote(sess.courseId, note)
            _aiState.value = AiEnhancementUiState.Success("Catatan disusun ulang secara lokal (offline).")
        }
    }

    fun enhanceStructuredNoteWithGemini(consentGranted: Boolean) {
        if (!consentGranted) {
            _aiState.value = AiEnhancementUiState.Error("Aktifkan persetujuan Asisten AI Cloud (Gemini) terlebih dahulu di Pengaturan atau dialog konfirmasi.")
            return
        }
        val sess = session.value ?: return
        viewModelScope.launch {
            _aiState.value = AiEnhancementUiState.Loading("Menyusun catatan akademik 11-bagian dengan Gemini...")
            try {
                val attContext = attachments.value.joinToString("\n") { "${it.fileName}: ${it.extractedText.take(1200)}" }
                val note = app.academicAiManager.enhanceStructuredNoteWithGemini(
                    session = sess,
                    course = course.value,
                    segments = segments.value,
                    attachmentsContext = attContext
                )
                repo.saveStructuredNote(sess.courseId, note)
                repo.updateSession(sess.copy(notesSource = "GEMINI_ASSISTED"))
                _aiState.value = AiEnhancementUiState.Success("Catatan akademik Gemini berhasil diperbarui.")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val raw = e.localizedMessage ?: "Gagal memproses dengan Gemini."
                val display = when {
                    raw.contains("FirebaseApp is not initialized", ignoreCase = true) ->
                        "Firebase belum terinisialisasi pada APK ini (file google-services.json tidak ikut terpasang saat build). Unduh APK dari AI Studio atau tambahkan secret GOOGLE_SERVICES_JSON di GitHub.\n\nDetail: $raw"
                    raw.contains("App Check", ignoreCase = true) ->
                        "Verifikasi Firebase App Check ditolak pada build Debug di HP fisik. Gunakan RuangKuliah-AI-release-apk dari GitHub Actions.\n\nDetail: $raw"
                    else -> raw
                }
                _aiState.value = AiEnhancementUiState.Error(display)
            }
        }
    }

    fun generateFlashcards(useGemini: Boolean, consentGranted: Boolean) {
        val sess = session.value ?: return
        viewModelScope.launch {
            if (useGemini && consentGranted) {
                _aiState.value = AiEnhancementUiState.Loading("Membuat flashcard dengan Gemini...")
                try {
                    val cards = app.academicAiManager.generateFlashcardsWithGemini(
                        courseId = sess.courseId,
                        sessionId = sess.id,
                        sessionTitle = sess.title,
                        segments = segments.value
                    )
                    if (cards.isEmpty()) {
                        _aiState.value = AiEnhancementUiState.Error("Tidak ada kartu yang dapat dibuat dari transkrip.")
                    } else {
                        repo.insertFlashcards(cards)
                        _aiState.value = AiEnhancementUiState.Success("${cards.size} flashcard berhasil dibuat.")
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val raw = e.localizedMessage ?: "Gagal membuat flashcard Gemini."
                    val display = when {
                        raw.contains("FirebaseApp is not initialized", ignoreCase = true) ->
                            "Firebase belum terinisialisasi pada APK ini (file google-services.json tidak ikut terpasang saat build).\n\nDetail: $raw"
                        raw.contains("App Check", ignoreCase = true) ->
                            "Verifikasi Firebase App Check ditolak pada build Debug. Gunakan RuangKuliah-AI-release-apk dari GitHub Actions.\n\nDetail: $raw"
                        else -> raw
                    }
                    _aiState.value = AiEnhancementUiState.Error(display)
                }
            } else {
                val cards = app.academicAiManager.buildLocalFlashcards(
                    courseId = sess.courseId,
                    sessionId = sess.id,
                    note = structuredNote.value,
                    segments = segments.value
                )
                if (cards.isEmpty()) {
                    _aiState.value = AiEnhancementUiState.Error("Transkrip belum cukup panjang untuk membuat flashcard lokal.")
                } else {
                    repo.insertFlashcards(cards)
                    _aiState.value = AiEnhancementUiState.Success("${cards.size} flashcard lokal berhasil dibuat.")
                }
            }
        }
    }

    fun importAttachmentForSession(uri: Uri) {
        val sess = session.value ?: return
        viewModelScope.launch {
            runCatching {
                val att = repo.importAttachment(sess.courseId, sess.id, sess.folderId, uri)
                _aiState.value = AiEnhancementUiState.Success("Lampiran ditambahkan: ${att.fileName}")
            }.onFailure {
                _aiState.value = AiEnhancementUiState.Error("Gagal mengimpor lampiran: ${it.localizedMessage}")
            }
        }
    }

    fun saveSessionPersonalNote(title: String, content: String) {
        val sess = session.value ?: return
        viewModelScope.launch {
            repo.savePersonalNote(
                PersonalNoteEntity(
                    courseId = sess.courseId,
                    sessionId = sess.id,
                    folderId = sess.folderId,
                    title = title.ifBlank { "Catatan Pribadi" },
                    content = content
                )
            )
            _aiState.value = AiEnhancementUiState.Success("Catatan pribadi disimpan.")
        }
    }

    fun exportAndShare(format: String) {
        val sess = session.value ?: return
        viewModelScope.launch {
            _aiState.value = AiEnhancementUiState.Loading("Mengekspor ke $format...")
            runCatching {
                val cr = course.value
                val nt = structuredNote.value
                val segs = segments.value
                val bms = bookmarks.value
                val (file, mime) = when (format) {
                    "PDF" -> app.exportManager.exportPdf(cr, sess, nt, segs, bms) to "application/pdf"
                    "DOCX" -> app.exportManager.exportDocx(cr, sess, nt, segs, bms) to "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    "MD" -> app.exportManager.exportMarkdown(cr, sess, nt, segs, bms) to "text/markdown"
                    else -> app.exportManager.exportTxt(cr, sess, nt, segs, bms) to "text/plain"
                }
                app.storageManager.shareFile(file, mime, "Bagikan Materi ($format)")
                _aiState.value = AiEnhancementUiState.Success("Ekspor $format siap: ${file.name}")
            }.onFailure {
                _aiState.value = AiEnhancementUiState.Error("Gagal mengekspor $format: ${it.localizedMessage}")
            }
        }
    }

    fun clearAiStatus() {
        _aiState.value = AiEnhancementUiState.Idle
    }

    override fun onCleared() {
        player.releasePlayer()
        super.onCleared()
    }
}
