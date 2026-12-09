package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "semesters")
data class SemesterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val academicYear: String,
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "class_groups",
    foreignKeys = [
        ForeignKey(
            entity = SemesterEntity::class,
            parentColumns = ["id"],
            childColumns = ["semesterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("semesterId")]
)
data class ClassGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val semesterId: Long,
    val name: String,
    val scheduleNote: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "courses",
    foreignKeys = [
        ForeignKey(
            entity = SemesterEntity::class,
            parentColumns = ["id"],
            childColumns = ["semesterId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ClassGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["classGroupId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("semesterId"), Index("classGroupId")]
)
data class CourseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val semesterId: Long,
    val classGroupId: Long? = null,
    val code: String = "",
    val title: String,
    val lecturerName: String = "",
    val colorHex: Long = 0xFF1E2D5A,
    val iconKey: String = "book",
    val savedLecturerProfileId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "material_folders",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("courseId"), Index("parentFolderId")]
)
data class MaterialFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val parentFolderId: Long? = null,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

enum class LectureProcessingStatus {
    RECORDING,
    RECORDED,
    PROCESSING,
    NEEDS_SPEAKER_SELECTION,
    COMPLETED,
    FAILED
}

@Entity(
    tableName = "lecture_sessions",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("courseId"), Index("folderId")]
)
data class LectureSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val folderId: Long? = null,
    val title: String,
    val recordedAt: Long = System.currentTimeMillis(),
    val durationMs: Long = 0L,
    val processingStatus: String = LectureProcessingStatus.RECORDED.name,
    val selectedSpeakerId: Long? = null,
    val notesSource: String = "OFFLINE_LOCAL",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "audio_recordings",
    foreignKeys = [
        ForeignKey(
            entity = LectureSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class AudioRecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val filePath: String,
    val sampleRate: Int = 16000,
    val channels: Int = 1,
    val fileSizeBytes: Long = 0L,
    val isRecovered: Boolean = false,
    val isFinalized: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "speaker_profiles",
    foreignKeys = [
        ForeignKey(
            entity = LectureSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("courseId")]
)
data class SpeakerProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long? = null,
    val sessionId: Long? = null,
    val clusterLabel: String,
    val displayName: String,
    val embeddingJson: String = "[]",
    val isLecturer: Boolean = false,
    val isReusableCourseProfile: Boolean = false,
    val speakingDurationMs: Long = 0L,
    val turnCount: Int = 0,
    val consistencyScore: Float = 0f,
    val avgRmsEnergy: Float = 0f,
    val rankScore: Float = 0f,
    val sampleStartMs: Long = 0L,
    val sampleEndMs: Long = 0L
)

@Entity(
    tableName = "transcript_segments",
    foreignKeys = [
        ForeignKey(
            entity = LectureSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("speakerProfileId")]
)
data class TranscriptSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val speakerProfileId: Long? = null,
    val speakerClusterLabel: String = "Pembicara 1",
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val rawText: String = text,
    val confidence: Float = 1.0f,
    val isOverlapping: Boolean = false,
    val isLecturerSegment: Boolean = true,
    val isHighlighted: Boolean = false,
    val userAnnotation: String = "",
    val orderIndex: Int = 0
)

@Entity(
    tableName = "structured_notes",
    foreignKeys = [
        ForeignKey(
            entity = LectureSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"], unique = true)]
)
data class StructuredNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val title: String,
    val overview: String,
    val mainTopics: String,
    val subtopics: String,
    val definitions: String,
    val theories: String,
    val examples: String,
    val arguments: String,
    val references: String,
    val importantPoints: String,
    val conclusion: String,
    val followUpQuestions: String,
    val sourceTag: String = "OFFLINE_LOCAL",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "personal_notes",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("courseId"), Index("sessionId"), Index("folderId")]
)
data class PersonalNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val sessionId: Long? = null,
    val folderId: Long? = null,
    val title: String,
    val content: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("courseId"), Index("sessionId"), Index("folderId")]
)
data class AttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val sessionId: Long? = null,
    val folderId: Long? = null,
    val fileName: String,
    val formatLabel: String,
    val mimeType: String,
    val filePath: String,
    val sizeBytes: Long,
    val extractedText: String = "",
    val userNotes: String = "",
    val importedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = LectureSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timestampMs: Long,
    val label: String,
    val isAutoDetected: Boolean = false,
    val triggerPhrase: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "academic_dictionary")
data class AcademicDictionaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long? = null,
    val term: String,
    val category: String = "TERM", // LECTURER, TERM, LEGAL, ARABIC, ABBREVIATION, REFERENCE
    val explanation: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "flashcards",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("courseId"), Index("sessionId")]
)
data class FlashcardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val sessionId: Long? = null,
    val frontQuestion: String,
    val backAnswer: String,
    val sourceTimestampMs: Long? = null,
    val masteryLevel: Int = 0,
    val lastReviewedAt: Long = 0L
)

@Entity(
    tableName = "exam_preps",
    foreignKeys = [
        ForeignKey(
            entity = CourseEntity::class,
            parentColumns = ["id"],
            childColumns = ["courseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("courseId")]
)
data class ExamPrepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val courseId: Long,
    val examType: String = "UTS", // UTS or UAS
    val title: String,
    val contentMarkdown: String,
    val sourceTag: String = "OFFLINE_LOCAL",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "processing_jobs",
    foreignKeys = [
        ForeignKey(
            entity = LectureSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"], unique = true)]
)
data class ProcessingJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val stage: String = "IDLE", // IDLE, VAD, DIARIZATION, TRANSCRIPTION, STRUCTURING, DONE, ERROR
    val progressPercent: Int = 0,
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val retryCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Fts4
@Entity(tableName = "search_index_fts")
data class SearchIndexFtsEntity(
    val entryKey: String,
    val docType: String, // COURSE, LECTURE, TRANSCRIPT, STRUCTURED_NOTE, PERSONAL_NOTE, ATTACHMENT
    val courseId: Long,
    val sessionId: Long,
    val timestampMs: Long,
    val title: String,
    val body: String
)
