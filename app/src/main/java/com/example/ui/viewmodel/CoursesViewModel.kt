package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RuangKuliahApplication
import com.example.data.local.dao.CourseSummaryTuple
import com.example.data.local.entity.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class CourseSortOption(val label: String) {
    DATE("Terbaru"),
    NAME("Nama (A-Z)"),
    CODE("Kode Mata Kuliah")
}

class CoursesViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RuangKuliahApplication
    private val repo = app.repository

    val semesters: StateFlow<List<SemesterEntity>> = repo.semesters.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    private val _selectedSemesterId = MutableStateFlow<Long?>(null)
    val selectedSemesterId: StateFlow<Long?> = _selectedSemesterId.asStateFlow()

    private val _sortOption = MutableStateFlow(CourseSortOption.DATE)
    val sortOption: StateFlow<CourseSortOption> = _sortOption.asStateFlow()

    private val _showArchived = MutableStateFlow(false)
    val showArchived: StateFlow<Boolean> = _showArchived.asStateFlow()

    val courses: StateFlow<List<CourseSummaryTuple>> = combine(
        repo.coursesWithCounts,
        semesters,
        _selectedSemesterId,
        _sortOption,
        _showArchived
    ) { allCourses, sems, selSemId, sort, showArch ->
        val visibleSemIds = sems.filter { showArch || !it.isArchived }.map { it.id }.toSet()
        val filtered = allCourses.filter { c ->
            c.semesterId in visibleSemIds && (selSemId == null || c.semesterId == selSemId)
        }
        when (sort) {
            CourseSortOption.DATE -> filtered.sortedByDescending { it.createdAt }
            CourseSortOption.NAME -> filtered.sortedBy { it.title.lowercase() }
            CourseSortOption.CODE -> filtered.sortedBy { it.code.lowercase() }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectSemester(semesterId: Long?) {
        _selectedSemesterId.value = semesterId
    }

    fun setSortOption(option: CourseSortOption) {
        _sortOption.value = option
    }

    fun toggleShowArchived(show: Boolean) {
        _showArchived.value = show
    }

    fun createSemester(name: String, academicYear: String) {
        viewModelScope.launch {
            val id = repo.createSemester(name, academicYear)
            _selectedSemesterId.value = id
        }
    }

    fun updateSemester(semester: SemesterEntity) {
        viewModelScope.launch { repo.updateSemester(semester) }
    }

    fun toggleArchiveSemester(semester: SemesterEntity) {
        viewModelScope.launch {
            repo.updateSemester(semester.copy(isArchived = !semester.isArchived))
        }
    }

    fun deleteSemester(semester: SemesterEntity) {
        viewModelScope.launch {
            if (_selectedSemesterId.value == semester.id) _selectedSemesterId.value = null
            repo.deleteSemester(semester)
        }
    }

    fun observeClassesForSemester(semesterId: Long) = repo.observeClassesForSemester(semesterId)

    fun createClassGroup(semesterId: Long, name: String, scheduleNote: String) {
        viewModelScope.launch { repo.createClassGroup(semesterId, name, scheduleNote) }
    }

    fun createCourse(
        semesterId: Long,
        classGroupId: Long?,
        code: String,
        title: String,
        lecturerName: String,
        colorHex: Long,
        iconKey: String
    ) {
        viewModelScope.launch {
            repo.createCourse(semesterId, classGroupId, code, title, lecturerName, colorHex, iconKey)
        }
    }

    fun updateCourse(course: CourseEntity) {
        viewModelScope.launch { repo.updateCourse(course) }
    }

    fun deleteCourseById(courseId: Long) {
        viewModelScope.launch {
            repo.getCourseById(courseId)?.let { repo.deleteCourse(it) }
        }
    }

    // Course Detail Streams
    fun observeCourse(courseId: Long) = repo.observeCourse(courseId)
    fun observeFolders(courseId: Long) = repo.observeFoldersForCourse(courseId)
    fun observeSessions(courseId: Long) = repo.observeSessionsForCourse(courseId)
    fun observeAttachments(courseId: Long) = repo.observeAttachmentsForCourse(courseId)
    fun observePersonalNotes(courseId: Long) = repo.observePersonalNotesForCourse(courseId)

    fun createFolder(courseId: Long, parentFolderId: Long?, name: String) {
        viewModelScope.launch { repo.createFolder(courseId, parentFolderId, name) }
    }

    fun renameFolder(folder: MaterialFolderEntity, newName: String) {
        viewModelScope.launch { repo.renameFolder(folder, newName) }
    }

    fun deleteFolder(folder: MaterialFolderEntity) {
        viewModelScope.launch { repo.deleteFolder(folder) }
    }

    fun moveAttachmentToFolder(attachment: AttachmentEntity, targetFolderId: Long?) {
        viewModelScope.launch {
            repo.updateAttachment(attachment.copy(folderId = targetFolderId))
        }
    }

    fun moveSessionToFolder(session: LectureSessionEntity, targetFolderId: Long?) {
        viewModelScope.launch {
            repo.updateSession(session.copy(folderId = targetFolderId))
        }
    }

    fun movePersonalNoteToFolder(note: PersonalNoteEntity, targetFolderId: Long?) {
        viewModelScope.launch {
            repo.savePersonalNote(note.copy(folderId = targetFolderId))
        }
    }

    fun importDocument(courseId: Long, sessionId: Long?, folderId: Long?, uri: Uri, onResult: (String) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val saved = repo.importAttachment(courseId, sessionId, folderId, uri)
                onResult("Berhasil mengimpor: ${saved.fileName}")
            }.onFailure {
                onResult("Gagal mengimpor dokumen: ${it.localizedMessage}")
            }
        }
    }

    fun renameOrAnnotateAttachment(attachment: AttachmentEntity, newName: String, userNotes: String) {
        viewModelScope.launch {
            repo.updateAttachment(attachment.copy(fileName = newName.trim(), userNotes = userNotes.trim()))
        }
    }

    fun deleteAttachment(attachment: AttachmentEntity) {
        viewModelScope.launch { repo.deleteAttachment(attachment) }
    }

    fun openAttachmentExternally(attachment: AttachmentEntity): Boolean {
        return app.storageManager.openInExternalApp(attachment.filePath, attachment.mimeType)
    }

    fun savePersonalNote(courseId: Long, sessionId: Long?, folderId: Long?, noteId: Long, title: String, content: String) {
        viewModelScope.launch {
            repo.savePersonalNote(
                PersonalNoteEntity(
                    id = noteId,
                    courseId = courseId,
                    sessionId = sessionId,
                    folderId = folderId,
                    title = title.trim(),
                    content = content.trim()
                )
            )
        }
    }

    fun deletePersonalNote(note: PersonalNoteEntity) {
        viewModelScope.launch { repo.deletePersonalNote(note) }
    }

    fun deleteSession(session: LectureSessionEntity) {
        viewModelScope.launch { repo.deleteLectureSession(session) }
    }
}
