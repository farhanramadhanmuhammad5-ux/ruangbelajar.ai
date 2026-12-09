package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.local.dao.AcademicDao
import com.example.data.local.dao.LectureDao
import com.example.data.local.dao.SearchDao
import com.example.data.local.dao.StudyMaterialsDao
import com.example.data.local.entity.*

@Database(
    entities = [
        SemesterEntity::class,
        ClassGroupEntity::class,
        CourseEntity::class,
        MaterialFolderEntity::class,
        LectureSessionEntity::class,
        AudioRecordingEntity::class,
        SpeakerProfileEntity::class,
        TranscriptSegmentEntity::class,
        StructuredNoteEntity::class,
        PersonalNoteEntity::class,
        AttachmentEntity::class,
        BookmarkEntity::class,
        AcademicDictionaryEntity::class,
        FlashcardEntity::class,
        ExamPrepEntity::class,
        ProcessingJobEntity::class,
        SearchIndexFtsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class RuangKuliahDatabase : RoomDatabase() {
    abstract fun academicDao(): AcademicDao
    abstract fun lectureDao(): LectureDao
    abstract fun studyMaterialsDao(): StudyMaterialsDao
    abstract fun searchDao(): SearchDao

    companion object {
        @Volatile
        private var INSTANCE: RuangKuliahDatabase? = null

        fun getInstance(context: Context): RuangKuliahDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RuangKuliahDatabase::class.java,
                    "ruangkuliah_ai.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
