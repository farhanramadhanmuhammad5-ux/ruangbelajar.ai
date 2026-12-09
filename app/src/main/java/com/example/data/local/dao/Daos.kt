package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.*
import kotlinx.coroutines.flow.Flow

data class CourseSummaryTuple(
    val id: Long,
    val semesterId: Long,
    val classGroupId: Long?,
    val code: String,
    val title: String,
    val lecturerName: String,
    val colorHex: Long,
    val iconKey: String,
    val savedLecturerProfileId: Long?,
    val createdAt: Long,
    val recordingCount: Int,
    val attachmentCount: Int
)

data class SearchResultTuple(
    val rowid: Int,
    val entryKey: String,
    val docType: String,
    val courseId: Long,
    val sessionId: Long,
    val timestampMs: Long,
    val title: String,
    val body: String
)

@Dao
interface AcademicDao {
    // Semesters
    @Query("SELECT * FROM semesters ORDER BY isArchived ASC, createdAt DESC")
    fun observeSemesters(): Flow<List<SemesterEntity>>

    @Query("SELECT * FROM semesters ORDER BY isArchived ASC, createdAt DESC")
    suspend fun getAllSemesters(): List<SemesterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSemester(semester: SemesterEntity): Long

    @Update
    suspend fun updateSemester(semester: SemesterEntity)

    @Delete
    suspend fun deleteSemester(semester: SemesterEntity)

    // Class groups
    @Query("SELECT * FROM class_groups WHERE semesterId = :semesterId ORDER BY name ASC")
    fun observeClassesForSemester(semesterId: Long): Flow<List<ClassGroupEntity>>

    @Query("SELECT * FROM class_groups")
    suspend fun getAllClassGroups(): List<ClassGroupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClassGroup(classGroup: ClassGroupEntity): Long

    @Update
    suspend fun updateClassGroup(classGroup: ClassGroupEntity)

    @Delete
    suspend fun deleteClassGroup(classGroup: ClassGroupEntity)

    // Courses with counts
    @Query(
        """
        SELECT c.*, 
               (SELECT COUNT(*) FROM lecture_sessions ls WHERE ls.courseId = c.id) AS recordingCount,
               (SELECT COUNT(*) FROM attachments att WHERE att.courseId = c.id) AS attachmentCount
        FROM courses c
        ORDER BY c.createdAt DESC
        """
    )
    fun observeCoursesWithCounts(): Flow<List<CourseSummaryTuple>>

    @Query("SELECT * FROM courses WHERE id = :courseId")
    fun observeCourse(courseId: Long): Flow<CourseEntity?>

    @Query("SELECT * FROM courses WHERE id = :courseId")
    suspend fun getCourseById(courseId: Long): CourseEntity?

    @Query("SELECT * FROM courses")
    suspend fun getAllCourses(): List<CourseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCourse(course: CourseEntity): Long

    @Update
    suspend fun updateCourse(course: CourseEntity)

    @Delete
    suspend fun deleteCourse(course: CourseEntity)

    // Material Folders
    @Query("SELECT * FROM material_folders WHERE courseId = :courseId ORDER BY name ASC")
    fun observeFoldersForCourse(courseId: Long): Flow<List<MaterialFolderEntity>>

    @Query("SELECT * FROM material_folders")
    suspend fun getAllFolders(): List<MaterialFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: MaterialFolderEntity): Long

    @Update
    suspend fun updateFolder(folder: MaterialFolderEntity)

    @Delete
    suspend fun deleteFolder(folder: MaterialFolderEntity)
}

@Dao
interface LectureDao {
    @Query("SELECT * FROM lecture_sessions ORDER BY recordedAt DESC")
    fun observeAllSessions(): Flow<List<LectureSessionEntity>>

    @Query("SELECT * FROM lecture_sessions WHERE courseId = :courseId ORDER BY recordedAt DESC")
    fun observeSessionsForCourse(courseId: Long): Flow<List<LectureSessionEntity>>

    @Query("SELECT * FROM lecture_sessions WHERE id = :sessionId")
    fun observeSession(sessionId: Long): Flow<LectureSessionEntity?>

    @Query("SELECT * FROM lecture_sessions WHERE id = :sessionId")
    suspend fun getSessionById(sessionId: Long): LectureSessionEntity?

    @Query("SELECT * FROM lecture_sessions")
    suspend fun getAllSessions(): List<LectureSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: LectureSessionEntity): Long

    @Update
    suspend fun updateSession(session: LectureSessionEntity)

    @Delete
    suspend fun deleteSession(session: LectureSessionEntity)

    // Audio Recordings
    @Query("SELECT * FROM audio_recordings WHERE sessionId = :sessionId LIMIT 1")
    fun observeRecordingForSession(sessionId: Long): Flow<AudioRecordingEntity?>

    @Query("SELECT * FROM audio_recordings WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getRecordingForSession(sessionId: Long): AudioRecordingEntity?

    @Query("SELECT * FROM audio_recordings WHERE isFinalized = 0 ORDER BY createdAt DESC LIMIT 1")
    suspend fun getUnfinalizedRecording(): AudioRecordingEntity?

    @Query("SELECT * FROM audio_recordings")
    suspend fun getAllRecordings(): List<AudioRecordingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecording(recording: AudioRecordingEntity): Long

    @Update
    suspend fun updateRecording(recording: AudioRecordingEntity)

    // Speaker Profiles
    @Query("SELECT * FROM speaker_profiles WHERE sessionId = :sessionId ORDER BY rankScore DESC")
    fun observeSpeakersForSession(sessionId: Long): Flow<List<SpeakerProfileEntity>>

    @Query("SELECT * FROM speaker_profiles WHERE sessionId = :sessionId ORDER BY rankScore DESC")
    suspend fun getSpeakersForSession(sessionId: Long): List<SpeakerProfileEntity>

    @Query("SELECT * FROM speaker_profiles WHERE courseId = :courseId AND isReusableCourseProfile = 1")
    suspend fun getReusableCourseProfiles(courseId: Long): List<SpeakerProfileEntity>

    @Query("SELECT * FROM speaker_profiles WHERE id = :id")
    suspend fun getSpeakerById(id: Long): SpeakerProfileEntity?

    @Query("DELETE FROM speaker_profiles WHERE sessionId = :sessionId")
    suspend fun deleteSpeakersForSession(sessionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSpeaker(speaker: SpeakerProfileEntity): Long

    @Update
    suspend fun updateSpeaker(speaker: SpeakerProfileEntity)

    @Delete
    suspend fun deleteSpeaker(speaker: SpeakerProfileEntity)

    // Transcript Segments
    @Query("SELECT * FROM transcript_segments WHERE sessionId = :sessionId ORDER BY startMs ASC, orderIndex ASC")
    fun observeSegmentsForSession(sessionId: Long): Flow<List<TranscriptSegmentEntity>>

    @Query("SELECT * FROM transcript_segments WHERE sessionId = :sessionId ORDER BY startMs ASC, orderIndex ASC")
    suspend fun getSegmentsForSession(sessionId: Long): List<TranscriptSegmentEntity>

    @Query("SELECT * FROM transcript_segments")
    suspend fun getAllSegments(): List<TranscriptSegmentEntity>

    @Query("DELETE FROM transcript_segments WHERE sessionId = :sessionId")
    suspend fun deleteSegmentsForSession(sessionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegments(segments: List<TranscriptSegmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegment(segment: TranscriptSegmentEntity): Long

    @Update
    suspend fun updateSegment(segment: TranscriptSegmentEntity)

    // Structured Notes
    @Query("SELECT * FROM structured_notes WHERE sessionId = :sessionId LIMIT 1")
    fun observeStructuredNoteForSession(sessionId: Long): Flow<StructuredNoteEntity?>

    @Query("SELECT * FROM structured_notes WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getStructuredNoteForSession(sessionId: Long): StructuredNoteEntity?

    @Query("SELECT * FROM structured_notes")
    suspend fun getAllStructuredNotes(): List<StructuredNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStructuredNote(note: StructuredNoteEntity): Long

    // Bookmarks
    @Query("SELECT * FROM bookmarks WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun observeBookmarksForSession(sessionId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getBookmarksForSession(sessionId: Long): List<BookmarkEntity>

    @Query("DELETE FROM bookmarks WHERE sessionId = :sessionId AND isAutoDetected = 1")
    suspend fun deleteAutoBookmarksForSession(sessionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Delete
    suspend fun deleteBookmark(bookmark: BookmarkEntity)

    // Processing Jobs
    @Query("SELECT * FROM processing_jobs ORDER BY updatedAt DESC")
    fun observeAllProcessingJobs(): Flow<List<ProcessingJobEntity>>

    @Query("SELECT * FROM processing_jobs WHERE sessionId = :sessionId LIMIT 1")
    fun observeProcessingJob(sessionId: Long): Flow<ProcessingJobEntity?>

    @Query("SELECT * FROM processing_jobs WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getProcessingJob(sessionId: Long): ProcessingJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProcessingJob(job: ProcessingJobEntity): Long
}

@Dao
interface StudyMaterialsDao {
    // Attachments
    @Query("SELECT * FROM attachments ORDER BY importedAt DESC")
    fun observeAllAttachments(): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE courseId = :courseId ORDER BY importedAt DESC")
    fun observeAttachmentsForCourse(courseId: Long): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE sessionId = :sessionId ORDER BY importedAt DESC")
    fun observeAttachmentsForSession(sessionId: Long): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE id = :id")
    suspend fun getAttachmentById(id: Long): AttachmentEntity?

    @Query("SELECT * FROM attachments")
    suspend fun getAllAttachments(): List<AttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttachment(attachment: AttachmentEntity): Long

    @Update
    suspend fun updateAttachment(attachment: AttachmentEntity)

    @Delete
    suspend fun deleteAttachment(attachment: AttachmentEntity)

    // Personal Notes
    @Query("SELECT * FROM personal_notes WHERE courseId = :courseId ORDER BY updatedAt DESC")
    fun observePersonalNotesForCourse(courseId: Long): Flow<List<PersonalNoteEntity>>

    @Query("SELECT * FROM personal_notes WHERE sessionId = :sessionId ORDER BY updatedAt DESC")
    fun observePersonalNotesForSession(sessionId: Long): Flow<List<PersonalNoteEntity>>

    @Query("SELECT * FROM personal_notes")
    suspend fun getAllPersonalNotes(): List<PersonalNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPersonalNote(note: PersonalNoteEntity): Long

    @Update
    suspend fun updatePersonalNote(note: PersonalNoteEntity)

    @Delete
    suspend fun deletePersonalNote(note: PersonalNoteEntity)

    // Academic Dictionary
    @Query("SELECT * FROM academic_dictionary ORDER BY term ASC")
    fun observeAllDictionaryEntries(): Flow<List<AcademicDictionaryEntity>>

    @Query("SELECT * FROM academic_dictionary WHERE courseId IS NULL OR courseId = :courseId ORDER BY term ASC")
    suspend fun getDictionaryForCourse(courseId: Long): List<AcademicDictionaryEntity>

    @Query("SELECT * FROM academic_dictionary")
    suspend fun getAllDictionaryEntries(): List<AcademicDictionaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDictionaryEntry(entry: AcademicDictionaryEntity): Long

    @Update
    suspend fun updateDictionaryEntry(entry: AcademicDictionaryEntity)

    @Delete
    suspend fun deleteDictionaryEntry(entry: AcademicDictionaryEntity)

    // Flashcards
    @Query("SELECT * FROM flashcards WHERE courseId = :courseId ORDER BY masteryLevel ASC, id DESC")
    fun observeFlashcardsForCourse(courseId: Long): Flow<List<FlashcardEntity>>

    @Query("SELECT * FROM flashcards WHERE sessionId = :sessionId ORDER BY id ASC")
    fun observeFlashcardsForSession(sessionId: Long): Flow<List<FlashcardEntity>>

    @Query("SELECT * FROM flashcards")
    fun observeAllFlashcards(): Flow<List<FlashcardEntity>>

    @Query("SELECT * FROM flashcards")
    suspend fun getAllFlashcards(): List<FlashcardEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlashcards(cards: List<FlashcardEntity>)

    @Update
    suspend fun updateFlashcard(card: FlashcardEntity)

    @Delete
    suspend fun deleteFlashcard(card: FlashcardEntity)

    // Exam Preps
    @Query("SELECT * FROM exam_preps WHERE courseId = :courseId ORDER BY createdAt DESC")
    fun observeExamPrepsForCourse(courseId: Long): Flow<List<ExamPrepEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExamPrep(prep: ExamPrepEntity): Long

    @Delete
    suspend fun deleteExamPrep(prep: ExamPrepEntity)
}

@Dao
interface SearchDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIndexEntry(entry: SearchIndexFtsEntity)

    @Query("DELETE FROM search_index_fts WHERE entryKey = :entryKey")
    suspend fun deleteByDocId(entryKey: String)

    @Query("DELETE FROM search_index_fts WHERE sessionId = :sessionId")
    suspend fun deleteBySessionId(sessionId: Long)

    @Query("DELETE FROM search_index_fts")
    suspend fun clearAll()

    @Query(
        """
        SELECT rowid, entryKey, docType, courseId, sessionId, timestampMs, title, body
        FROM search_index_fts
        WHERE search_index_fts MATCH :ftsQuery
        LIMIT 80
        """
    )
    suspend fun searchFts(ftsQuery: String): List<SearchResultTuple>

    @Query(
        """
        SELECT rowid, entryKey, docType, courseId, sessionId, timestampMs, title, body
        FROM search_index_fts
        WHERE title LIKE '%' || :query || '%' OR body LIKE '%' || :query || '%'
        LIMIT 80
        """
    )
    suspend fun searchFallbackLike(query: String): List<SearchResultTuple>
}
