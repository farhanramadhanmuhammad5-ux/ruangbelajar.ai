package com.example.data.repository

import android.net.Uri
import androidx.room.withTransaction
import com.example.data.files.DocumentStorageManager
import com.example.data.local.RuangKuliahDatabase
import com.example.data.local.dao.CourseSummaryTuple
import com.example.data.local.dao.SearchResultTuple
import com.example.data.local.entity.*
import kotlinx.coroutines.flow.Flow

class RuangKuliahRepository(
    private val db: RuangKuliahDatabase,
    private val storage: DocumentStorageManager
) {
    private val academicDao = db.academicDao()
    private val lectureDao = db.lectureDao()
    private val materialsDao = db.studyMaterialsDao()
    private val searchDao = db.searchDao()

    // Streams
    val semesters: Flow<List<SemesterEntity>> = academicDao.observeSemesters()
    val coursesWithCounts: Flow<List<CourseSummaryTuple>> = academicDao.observeCoursesWithCounts()
    val allSessions: Flow<List<LectureSessionEntity>> = lectureDao.observeAllSessions()
    val allAttachments: Flow<List<AttachmentEntity>> = materialsDao.observeAllAttachments()
    val allProcessingJobs: Flow<List<ProcessingJobEntity>> = lectureDao.observeAllProcessingJobs()
    val allDictionaryEntries: Flow<List<AcademicDictionaryEntity>> = materialsDao.observeAllDictionaryEntries()
    val allFlashcards: Flow<List<FlashcardEntity>> = materialsDao.observeAllFlashcards()

    fun observeClassesForSemester(semesterId: Long) = academicDao.observeClassesForSemester(semesterId)
    fun observeCourse(courseId: Long) = academicDao.observeCourse(courseId)
    fun observeFoldersForCourse(courseId: Long) = academicDao.observeFoldersForCourse(courseId)
    fun observeSessionsForCourse(courseId: Long) = lectureDao.observeSessionsForCourse(courseId)
    fun observeSession(sessionId: Long) = lectureDao.observeSession(sessionId)
    fun observeRecordingForSession(sessionId: Long) = lectureDao.observeRecordingForSession(sessionId)
    fun observeSpeakersForSession(sessionId: Long) = lectureDao.observeSpeakersForSession(sessionId)
    fun observeSegmentsForSession(sessionId: Long) = lectureDao.observeSegmentsForSession(sessionId)
    fun observeStructuredNoteForSession(sessionId: Long) = lectureDao.observeStructuredNoteForSession(sessionId)
    fun observeBookmarksForSession(sessionId: Long) = lectureDao.observeBookmarksForSession(sessionId)
    fun observeProcessingJob(sessionId: Long) = lectureDao.observeProcessingJob(sessionId)
    fun observeAttachmentsForCourse(courseId: Long) = materialsDao.observeAttachmentsForCourse(courseId)
    fun observeAttachmentsForSession(sessionId: Long) = materialsDao.observeAttachmentsForSession(sessionId)
    fun observePersonalNotesForCourse(courseId: Long) = materialsDao.observePersonalNotesForCourse(courseId)
    fun observePersonalNotesForSession(sessionId: Long) = materialsDao.observePersonalNotesForSession(sessionId)
    fun observeFlashcardsForCourse(courseId: Long) = materialsDao.observeFlashcardsForCourse(courseId)
    fun observeFlashcardsForSession(sessionId: Long) = materialsDao.observeFlashcardsForSession(sessionId)
    fun observeExamPrepsForCourse(courseId: Long) = materialsDao.observeExamPrepsForCourse(courseId)

    // Semesters & Classes
    suspend fun createSemester(name: String, academicYear: String): Long =
        academicDao.insertSemester(SemesterEntity(name = name.trim(), academicYear = academicYear.trim()))

    suspend fun updateSemester(semester: SemesterEntity) = academicDao.updateSemester(semester)
    suspend fun deleteSemester(semester: SemesterEntity) = academicDao.deleteSemester(semester)

    suspend fun createClassGroup(semesterId: Long, name: String, scheduleNote: String = ""): Long =
        academicDao.insertClassGroup(ClassGroupEntity(semesterId = semesterId, name = name.trim(), scheduleNote = scheduleNote.trim()))

    suspend fun deleteClassGroup(classGroup: ClassGroupEntity) = academicDao.deleteClassGroup(classGroup)

    // Courses
    suspend fun createCourse(
        semesterId: Long,
        classGroupId: Long?,
        code: String,
        title: String,
        lecturerName: String,
        colorHex: Long,
        iconKey: String
    ): Long {
        val id = academicDao.insertCourse(
            CourseEntity(
                semesterId = semesterId,
                classGroupId = classGroupId,
                code = code.trim(),
                title = title.trim(),
                lecturerName = lecturerName.trim(),
                colorHex = colorHex,
                iconKey = iconKey
            )
        )
        indexEntry(
            docId = "course_$id",
            docType = "COURSE",
            courseId = id,
            sessionId = 0L,
            timestampMs = 0L,
            title = "${code.trim()} ${title.trim()}".trim(),
            body = "Dosen: $lecturerName"
        )
        return id
    }

    suspend fun updateCourse(course: CourseEntity) {
        academicDao.updateCourse(course)
        indexEntry(
            docId = "course_${course.id}",
            docType = "COURSE",
            courseId = course.id,
            sessionId = 0L,
            timestampMs = 0L,
            title = "${course.code} ${course.title}".trim(),
            body = "Dosen: ${course.lecturerName}"
        )
    }

    suspend fun deleteCourse(course: CourseEntity) {
        val sessions = lectureDao.getAllSessions().filter { it.courseId == course.id }
        sessions.forEach { session ->
            lectureDao.getRecordingForSession(session.id)?.let { storage.deleteStoredFile(it.filePath) }
            searchDao.deleteBySessionId(session.id)
        }
        materialsDao.getAllAttachments().filter { it.courseId == course.id }.forEach {
            storage.deleteStoredFile(it.filePath)
            searchDao.deleteByDocId("att_${it.id}")
        }
        searchDao.deleteByDocId("course_${course.id}")
        academicDao.deleteCourse(course)
    }

    suspend fun getCourseById(courseId: Long) = academicDao.getCourseById(courseId)

    // Folders
    suspend fun createFolder(courseId: Long, parentFolderId: Long?, name: String): Long =
        academicDao.insertFolder(MaterialFolderEntity(courseId = courseId, parentFolderId = parentFolderId, name = name.trim()))

    suspend fun renameFolder(folder: MaterialFolderEntity, newName: String) =
        academicDao.updateFolder(folder.copy(name = newName.trim()))

    suspend fun deleteFolder(folder: MaterialFolderEntity) = academicDao.deleteFolder(folder)

    // Lectures & Recordings
    suspend fun createLectureSessionWithAudio(
        courseId: Long,
        folderId: Long?,
        title: String,
        filePath: String,
        sampleRate: Int = 16000,
        status: LectureProcessingStatus = LectureProcessingStatus.RECORDING
    ): Pair<Long, Long> = db.withTransaction {
        val sessionId = lectureDao.insertSession(
            LectureSessionEntity(
                courseId = courseId,
                folderId = folderId,
                title = title.trim(),
                processingStatus = status.name
            )
        )
        val audioId = lectureDao.insertRecording(
            AudioRecordingEntity(
                sessionId = sessionId,
                filePath = filePath,
                sampleRate = sampleRate,
                isFinalized = status != LectureProcessingStatus.RECORDING
            )
        )
        indexEntry(
            docId = "lecture_$sessionId",
            docType = "LECTURE",
            courseId = courseId,
            sessionId = sessionId,
            timestampMs = 0L,
            title = title.trim(),
            body = ""
        )
        sessionId to audioId
    }

    suspend fun getSessionById(sessionId: Long) = lectureDao.getSessionById(sessionId)
    suspend fun getRecordingForSession(sessionId: Long) = lectureDao.getRecordingForSession(sessionId)
    suspend fun getUnfinalizedRecording() = lectureDao.getUnfinalizedRecording()

    suspend fun updateSession(session: LectureSessionEntity) {
        lectureDao.updateSession(session)
        indexEntry(
            docId = "lecture_${session.id}",
            docType = "LECTURE",
            courseId = session.courseId,
            sessionId = session.id,
            timestampMs = 0L,
            title = session.title,
            body = ""
        )
    }

    suspend fun updateRecording(recording: AudioRecordingEntity) = lectureDao.updateRecording(recording)

    suspend fun deleteLectureSession(session: LectureSessionEntity) {
        lectureDao.getRecordingForSession(session.id)?.let { storage.deleteStoredFile(it.filePath) }
        searchDao.deleteBySessionId(session.id)
        searchDao.deleteByDocId("lecture_${session.id}")
        lectureDao.deleteSession(session)
    }

    // Speakers & Transcripts
    suspend fun getSpeakersForSession(sessionId: Long) = lectureDao.getSpeakersForSession(sessionId)
    suspend fun getReusableCourseProfiles(courseId: Long) = lectureDao.getReusableCourseProfiles(courseId)

    suspend fun replaceSpeakersForSession(sessionId: Long, speakers: List<SpeakerProfileEntity>): List<SpeakerProfileEntity> {
        return db.withTransaction {
            lectureDao.deleteSpeakersForSession(sessionId)
            speakers.map { sp ->
                val newId = lectureDao.insertSpeaker(sp.copy(sessionId = sessionId))
                sp.copy(id = newId, sessionId = sessionId)
            }
        }
    }

    suspend fun updateSpeaker(speaker: SpeakerProfileEntity) = lectureDao.updateSpeaker(speaker)

    suspend fun selectLecturerForSession(
        sessionId: Long,
        selectedSpeakerId: Long,
        saveAsCourseProfile: Boolean
    ) {
        db.withTransaction {
            val session = lectureDao.getSessionById(sessionId) ?: return@withTransaction
            val speakers = lectureDao.getSpeakersForSession(sessionId)
            var chosen: SpeakerProfileEntity? = null
            speakers.forEach { sp ->
                val isLect = sp.id == selectedSpeakerId
                val updated = sp.copy(
                    isLecturer = isLect,
                    isReusableCourseProfile = if (isLect && saveAsCourseProfile) true else sp.isReusableCourseProfile
                )
                lectureDao.updateSpeaker(updated)
                if (isLect) chosen = updated
            }
            lectureDao.updateSession(session.copy(selectedSpeakerId = selectedSpeakerId))
            if (saveAsCourseProfile && chosen != null) {
                academicDao.getCourseById(session.courseId)?.let { course ->
                    academicDao.updateCourse(course.copy(savedLecturerProfileId = chosen!!.id))
                }
            }
            // Mark segments belonging to selected speaker
            val segments = lectureDao.getSegmentsForSession(sessionId)
            segments.forEach { seg ->
                val belongsToLecturer = seg.speakerProfileId == selectedSpeakerId
                if (seg.isLecturerSegment != belongsToLecturer) {
                    lectureDao.updateSegment(seg.copy(isLecturerSegment = belongsToLecturer))
                }
            }
        }
    }

    suspend fun mergeSpeakers(sessionId: Long, sourceSpeakerId: Long, targetSpeakerId: Long) {
        if (sourceSpeakerId == targetSpeakerId) return
        db.withTransaction {
            val source = lectureDao.getSpeakerById(sourceSpeakerId) ?: return@withTransaction
            val target = lectureDao.getSpeakerById(targetSpeakerId) ?: return@withTransaction
            val segments = lectureDao.getSegmentsForSession(sessionId)
            segments.filter { it.speakerProfileId == sourceSpeakerId }.forEach { seg ->
                lectureDao.updateSegment(
                    seg.copy(
                        speakerProfileId = target.id,
                        speakerClusterLabel = target.displayName,
                        isLecturerSegment = target.isLecturer
                    )
                )
            }
            lectureDao.updateSpeaker(
                target.copy(
                    speakingDurationMs = target.speakingDurationMs + source.speakingDurationMs,
                    turnCount = target.turnCount + source.turnCount
                )
            )
            lectureDao.deleteSpeaker(source)
        }
    }

    suspend fun splitSegmentToNewSpeaker(sessionId: Long, segment: TranscriptSegmentEntity, newLabel: String) {
        db.withTransaction {
            val newSpeakerId = lectureDao.insertSpeaker(
                SpeakerProfileEntity(
                    sessionId = sessionId,
                    clusterLabel = newLabel,
                    displayName = newLabel,
                    isLecturer = false,
                    speakingDurationMs = (segment.endMs - segment.startMs).coerceAtLeast(500L),
                    turnCount = 1,
                    sampleStartMs = segment.startMs,
                    sampleEndMs = segment.endMs
                )
            )
            lectureDao.updateSegment(
                segment.copy(
                    speakerProfileId = newSpeakerId,
                    speakerClusterLabel = newLabel,
                    isLecturerSegment = false
                )
            )
        }
    }

    suspend fun getSegmentsForSession(sessionId: Long) = lectureDao.getSegmentsForSession(sessionId)

    suspend fun replaceSegmentsForSession(
        sessionId: Long,
        courseId: Long,
        sessionTitle: String,
        segments: List<TranscriptSegmentEntity>
    ) {
        db.withTransaction {
            lectureDao.deleteSegmentsForSession(sessionId)
            lectureDao.insertSegments(segments)
            val fullTranscriptBody = segments.filter { it.isLecturerSegment }.joinToString("\n") { it.text }
            indexEntry(
                docId = "transcript_$sessionId",
                docType = "TRANSCRIPT",
                courseId = courseId,
                sessionId = sessionId,
                timestampMs = segments.firstOrNull()?.startMs ?: 0L,
                title = "Transkrip: $sessionTitle",
                body = fullTranscriptBody
            )
        }
    }

    suspend fun updateSegment(segment: TranscriptSegmentEntity) {
        lectureDao.updateSegment(segment)
        val session = lectureDao.getSessionById(segment.sessionId) ?: return
        val allText = lectureDao.getSegmentsForSession(session.id)
            .filter { it.isLecturerSegment }
            .joinToString("\n") { it.text }
        indexEntry(
            docId = "transcript_${session.id}",
            docType = "TRANSCRIPT",
            courseId = session.courseId,
            sessionId = session.id,
            timestampMs = segment.startMs,
            title = "Transkrip: ${session.title}",
            body = allText
        )
    }

    // Structured Notes
    suspend fun getStructuredNoteForSession(sessionId: Long) = lectureDao.getStructuredNoteForSession(sessionId)

    suspend fun saveStructuredNote(courseId: Long, note: StructuredNoteEntity) {
        lectureDao.insertStructuredNote(note)
        val combinedBody = buildString {
            appendLine(note.overview)
            appendLine(note.mainTopics)
            appendLine(note.subtopics)
            appendLine(note.definitions)
            appendLine(note.theories)
            appendLine(note.examples)
            appendLine(note.arguments)
            appendLine(note.references)
            appendLine(note.importantPoints)
            appendLine(note.conclusion)
            appendLine(note.followUpQuestions)
        }
        indexEntry(
            docId = "note_${note.sessionId}",
            docType = "STRUCTURED_NOTE",
            courseId = courseId,
            sessionId = note.sessionId,
            timestampMs = 0L,
            title = note.title,
            body = combinedBody
        )
    }

    // Bookmarks
    suspend fun addBookmark(
        sessionId: Long,
        timestampMs: Long,
        label: String,
        isAutoDetected: Boolean = false,
        triggerPhrase: String = ""
    ): Long = lectureDao.insertBookmark(
        BookmarkEntity(
            sessionId = sessionId,
            timestampMs = timestampMs,
            label = label.trim(),
            isAutoDetected = isAutoDetected,
            triggerPhrase = triggerPhrase
        )
    )

    suspend fun replaceAutoBookmarks(sessionId: Long, bookmarks: List<BookmarkEntity>) {
        db.withTransaction {
            lectureDao.deleteAutoBookmarksForSession(sessionId)
            bookmarks.forEach { lectureDao.insertBookmark(it) }
        }
    }

    suspend fun deleteBookmark(bookmark: BookmarkEntity) = lectureDao.deleteBookmark(bookmark)

    // Processing Jobs
    suspend fun upsertProcessingJob(job: ProcessingJobEntity) = lectureDao.upsertProcessingJob(job)
    suspend fun getProcessingJob(sessionId: Long) = lectureDao.getProcessingJob(sessionId)

    // Attachments
    suspend fun importAttachment(courseId: Long, sessionId: Long?, folderId: Long?, uri: Uri): AttachmentEntity {
        val imported = storage.importFromSafUri(uri)
        val id = materialsDao.insertAttachment(
            AttachmentEntity(
                courseId = courseId,
                sessionId = sessionId,
                folderId = folderId,
                fileName = imported.fileName,
                formatLabel = imported.formatLabel,
                mimeType = imported.mimeType,
                filePath = imported.filePath,
                sizeBytes = imported.sizeBytes,
                extractedText = imported.extractedText
            )
        )
        val saved = materialsDao.getAttachmentById(id)!!
        indexEntry(
            docId = "att_$id",
            docType = "ATTACHMENT",
            courseId = courseId,
            sessionId = sessionId ?: 0L,
            timestampMs = 0L,
            title = imported.fileName,
            body = imported.extractedText
        )
        return saved
    }

    suspend fun updateAttachment(attachment: AttachmentEntity) {
        materialsDao.updateAttachment(attachment)
        indexEntry(
            docId = "att_${attachment.id}",
            docType = "ATTACHMENT",
            courseId = attachment.courseId,
            sessionId = attachment.sessionId ?: 0L,
            timestampMs = 0L,
            title = attachment.fileName,
            body = "${attachment.userNotes}\n${attachment.extractedText}".trim()
        )
    }

    suspend fun deleteAttachment(attachment: AttachmentEntity) {
        storage.deleteStoredFile(attachment.filePath)
        searchDao.deleteByDocId("att_${attachment.id}")
        materialsDao.deleteAttachment(attachment)
    }

    // Personal Notes
    suspend fun savePersonalNote(note: PersonalNoteEntity): Long {
        val id = materialsDao.insertPersonalNote(note.copy(updatedAt = System.currentTimeMillis()))
        indexEntry(
            docId = "pnote_$id",
            docType = "PERSONAL_NOTE",
            courseId = note.courseId,
            sessionId = note.sessionId ?: 0L,
            timestampMs = 0L,
            title = note.title,
            body = note.content
        )
        return id
    }

    suspend fun deletePersonalNote(note: PersonalNoteEntity) {
        searchDao.deleteByDocId("pnote_${note.id}")
        materialsDao.deletePersonalNote(note)
    }

    // Dictionary
    suspend fun getDictionaryForCourse(courseId: Long) = materialsDao.getDictionaryForCourse(courseId)
    suspend fun saveDictionaryEntry(entry: AcademicDictionaryEntity) = materialsDao.insertDictionaryEntry(entry)
    suspend fun deleteDictionaryEntry(entry: AcademicDictionaryEntity) = materialsDao.deleteDictionaryEntry(entry)

    // Flashcards & Exam Prep
    suspend fun insertFlashcards(cards: List<FlashcardEntity>) = materialsDao.insertFlashcards(cards)
    suspend fun updateFlashcard(card: FlashcardEntity) = materialsDao.updateFlashcard(card)
    suspend fun deleteFlashcard(card: FlashcardEntity) = materialsDao.deleteFlashcard(card)
    suspend fun insertExamPrep(prep: ExamPrepEntity) = materialsDao.insertExamPrep(prep)
    suspend fun deleteExamPrep(prep: ExamPrepEntity) = materialsDao.deleteExamPrep(prep)

    // Search
    suspend fun searchGlobal(rawQuery: String): List<SearchResultTuple> {
        val cleaned = rawQuery.trim()
        if (cleaned.isBlank()) return emptyList()
        val ftsTokens = cleaned
            .split(Regex("\\s+"))
            .map { it.replace(Regex("[^\\p{L}\\p{N}]"), "") }
            .filter { it.isNotBlank() }
        if (ftsTokens.isEmpty()) return emptyList()
        val ftsQuery = ftsTokens.joinToString(" ") { "$it*" }
        return runCatching { searchDao.searchFts(ftsQuery) }
            .getOrElse { searchDao.searchFallbackLike(cleaned) }
    }

    suspend fun gatherCourseContextForAssistant(courseId: Long): String {
        val course = academicDao.getCourseById(courseId)
        val sessions = lectureDao.getAllSessions().filter { it.courseId == courseId }
        val sb = StringBuilder()
        if (course != null) {
            sb.appendLine("Mata Kuliah: ${course.code} ${course.title} (Dosen: ${course.lecturerName})")
        }
        sessions.forEach { session ->
            sb.appendLine("\n=== Sesi Kuliah [id=${session.id}]: ${session.title} ===")
            val note = lectureDao.getStructuredNoteForSession(session.id)
            if (note != null) {
                sb.appendLine("Ringkasan: ${note.overview}")
                sb.appendLine("Definisi: ${note.definitions}")
                sb.appendLine("Teori: ${note.theories}")
                sb.appendLine("Referensi: ${note.references}")
            }
            val segments = lectureDao.getSegmentsForSession(session.id).filter { it.isLecturerSegment }
            segments.take(60).forEach { seg ->
                sb.appendLine("[${formatMs(seg.startMs)}] ${seg.text}")
            }
        }
        val attachments = materialsDao.getAllAttachments().filter { it.courseId == courseId && it.extractedText.isNotBlank() }
        attachments.forEach { att ->
            sb.appendLine("\n=== Dokumen Lampiran: ${att.fileName} ===")
            sb.appendLine(att.extractedText.take(2500))
        }
        return sb.toString().take(28_000)
    }

    private suspend fun indexEntry(
        docId: String,
        docType: String,
        courseId: Long,
        sessionId: Long,
        timestampMs: Long,
        title: String,
        body: String
    ) {
        searchDao.deleteByDocId(docId)
        searchDao.insertIndexEntry(
            SearchIndexFtsEntity(
                entryKey = docId,
                docType = docType,
                courseId = courseId,
                sessionId = sessionId,
                timestampMs = timestampMs,
                title = title,
                body = body
            )
        )
    }

    private fun formatMs(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val m = totalSec / 60
        val s = totalSec % 60
        return "%02d:%02d".format(m, s)
    }
}
