package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RuangKuliahApplication
import com.example.data.local.dao.CourseSummaryTuple
import com.example.data.local.dao.SearchResultTuple
import com.example.data.local.entity.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface AssistantChatUiState {
    data object Idle : AssistantChatUiState
    data object Loading : AssistantChatUiState
    data class Streaming(val partialAnswer: String) : AssistantChatUiState
    data class Success(val answer: String) : AssistantChatUiState
    data class Error(val message: String) : AssistantChatUiState
}

data class AssistantMessage(
    val isUser: Boolean,
    val text: String
)

class SearchAndStudyViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RuangKuliahApplication
    private val repo = app.repository

    val courses: StateFlow<List<CourseSummaryTuple>> = repo.coursesWithCounts.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val dictionaryEntries: StateFlow<List<AcademicDictionaryEntity>> = repo.allDictionaryEntries.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )
    val allFlashcards: StateFlow<List<FlashcardEntity>> = repo.allFlashcards.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<SearchResultTuple>>(emptyList())
    val searchResults: StateFlow<List<SearchResultTuple>> = _searchResults.asStateFlow()

    private val _selectedAssistantCourseId = MutableStateFlow<Long?>(null)
    val selectedAssistantCourseId: StateFlow<Long?> = _selectedAssistantCourseId.asStateFlow()

    private val _assistantState = MutableStateFlow<AssistantChatUiState>(AssistantChatUiState.Idle)
    val assistantState: StateFlow<AssistantChatUiState> = _assistantState.asStateFlow()

    private val _chatHistory = MutableStateFlow<List<AssistantMessage>>(emptyList())
    val chatHistory: StateFlow<List<AssistantMessage>> = _chatHistory.asStateFlow()

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        viewModelScope.launch {
            _searchResults.value = repo.searchGlobal(query)
        }
    }

    fun selectAssistantCourse(courseId: Long?) {
        _selectedAssistantCourseId.value = courseId
    }

    fun askAssistant(question: String, consentGranted: Boolean) {
        val q = question.trim()
        if (q.isBlank()) return
        if (!consentGranted) {
            _assistantState.value = AssistantChatUiState.Error(
                "Asisten AI Cloud (Gemini) belum diaktifkan. Berikan persetujuan terlebih dahulu untuk mengirim konteks catatan Anda."
            )
            return
        }
        val targetCourseId = _selectedAssistantCourseId.value ?: courses.value.firstOrNull()?.id
        if (targetCourseId == null) {
            _assistantState.value = AssistantChatUiState.Error("Belum ada mata kuliah tersimpan.")
            return
        }

        _chatHistory.value = _chatHistory.value + AssistantMessage(isUser = true, text = q)
        viewModelScope.launch {
            _assistantState.value = AssistantChatUiState.Loading
            try {
                val contextText = repo.gatherCourseContextForAssistant(targetCourseId)
                if (contextText.isBlank()) {
                    val emptyMsg = "Materi kuliah tersimpan Anda belum memuat pembahasan untuk pertanyaan ini."
                    _chatHistory.value = _chatHistory.value + AssistantMessage(isUser = false, text = emptyMsg)
                    _assistantState.value = AssistantChatUiState.Success(emptyMsg)
                    return@launch
                }
                val finalAnswer = app.academicAiManager.askStudyAssistant(q, contextText) { partial ->
                    _assistantState.value = AssistantChatUiState.Streaming(partial)
                }
                _chatHistory.value = _chatHistory.value + AssistantMessage(isUser = false, text = finalAnswer)
                _assistantState.value = AssistantChatUiState.Success(finalAnswer)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val raw = e.localizedMessage ?: "Gagal menghubungi Gemini."
                val display = when {
                    raw.contains("FirebaseApp is not initialized", ignoreCase = true) ->
                        "Firebase belum terinisialisasi pada APK ini (file google-services.json tidak ikut terpasang saat build di GitHub). Unduh APK langsung dari AI Studio atau tambahkan secret GOOGLE_SERVICES_JSON di GitHub Secrets.\n\nDetail: $raw"
                    raw.contains("App Check", ignoreCase = true) ->
                        "Verifikasi Firebase App Check ditolak karena APK ini adalah versi Debug di HP fisik. Pasang versi Release APK (RuangKuliah-AI-release-apk) dari GitHub Actions agar reCAPTCHA App Check aktif otomatis (hapus dulu aplikasi versi Debug sebelum menginstal).\n\nDetail: $raw"
                    else -> raw
                }
                _assistantState.value = AssistantChatUiState.Error(display)
            }
        }
    }

    // Dictionary CRUD
    fun saveDictionaryEntry(courseId: Long?, term: String, category: String, explanation: String) {
        if (term.isBlank()) return
        viewModelScope.launch {
            repo.saveDictionaryEntry(
                AcademicDictionaryEntity(
                    courseId = courseId,
                    term = term.trim(),
                    category = category,
                    explanation = explanation.trim()
                )
            )
        }
    }

    fun deleteDictionaryEntry(entry: AcademicDictionaryEntity) {
        viewModelScope.launch { repo.deleteDictionaryEntry(entry) }
    }

    // Flashcards review
    fun updateFlashcardMastery(card: FlashcardEntity, delta: Int) {
        viewModelScope.launch {
            repo.updateFlashcard(
                card.copy(
                    masteryLevel = (card.masteryLevel + delta).coerceIn(0, 3),
                    lastReviewedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteFlashcard(card: FlashcardEntity) {
        viewModelScope.launch { repo.deleteFlashcard(card) }
    }

    // Exam Prep
    fun observeExamPreps(courseId: Long) = repo.observeExamPrepsForCourse(courseId)

    fun generateExamPrep(courseId: Long, examType: String, useGemini: Boolean, consentGranted: Boolean, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val course = repo.getCourseById(courseId)
            if (useGemini && consentGranted) {
                try {
                    val contextText = repo.gatherCourseContextForAssistant(courseId)
                    val md = app.academicAiManager.generateExamPrepWithGemini(course, examType, contextText)
                    repo.insertExamPrep(
                        ExamPrepEntity(
                            courseId = courseId,
                            examType = examType,
                            title = "Persiapan $examType — ${course?.title ?: "Kuliah"}",
                            contentMarkdown = md,
                            sourceTag = "GEMINI_ASSISTED"
                        )
                    )
                    onDone("Materi persiapan $examType (Gemini) siap.")
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    val raw = e.localizedMessage ?: "Error"
                    val msg = if (raw.contains("FirebaseApp is not initialized", ignoreCase = true)) {
                        "Firebase belum terinisialisasi pada APK ini (google-services.json belum ikut terpasang)."
                    } else raw
                    onDone("Gagal membuat persiapan $examType: $msg")
                }
            } else {
                val notes = app.database.lectureDao().getAllSessions()
                    .filter { it.courseId == courseId }
                    .mapNotNull { app.repository.getStructuredNoteForSession(it.id) }
                val md = app.academicAiManager.buildLocalExamPrep(course, examType, notes)
                repo.insertExamPrep(
                    ExamPrepEntity(
                        courseId = courseId,
                        examType = examType,
                        title = "Persiapan $examType (Lokal) — ${course?.title ?: "Kuliah"}",
                        contentMarkdown = md,
                        sourceTag = "OFFLINE_LOCAL"
                    )
                )
                onDone("Materi persiapan $examType lokal tersimpan.")
            }
        }
    }
}
