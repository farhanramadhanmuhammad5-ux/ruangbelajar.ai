package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.export.ExportAndBackupManager
import com.example.data.files.DocumentStorageManager
import com.example.data.local.RuangKuliahDatabase
import com.example.data.local.entity.*
import com.example.data.repository.RuangKuliahRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: RuangKuliahDatabase
    private lateinit var storage: DocumentStorageManager
    private lateinit var repo: RuangKuliahRepository
    private lateinit var exportManager: ExportAndBackupManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, RuangKuliahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        storage = DocumentStorageManager(context)
        repo = RuangKuliahRepository(db, storage)
        exportManager = ExportAndBackupManager(context, db, storage)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun appNameMatchesRuangKuliahAi() {
        assertEquals("RuangKuliah AI", context.getString(R.string.app_name))
    }

    @Test
    fun repositoryPersistenceLecturerSelectionAndFtsSearch() = runTest {
        val semId = repo.createSemester("Semester Ganjil", "2026/2027")
        val courseId = repo.createCourse(
            semesterId = semId,
            classGroupId = null,
            code = "IF301",
            title = "Kecerdasan Buatan",
            lecturerName = "Dr. Budi Santoso",
            colorHex = 0xFF1E2D5A,
            iconKey = "science"
        )
        val folderId = repo.createFolder(courseId, null, "Minggu 1-4")
        val audioFile = File(storage.recordingsDir, "sample.wav").apply { writeBytes(ByteArray(64)) }
        val (sessionId, _) = repo.createLectureSessionWithAudio(
            courseId = courseId,
            folderId = folderId,
            title = "Pertemuan 1: Pencarian Heuristik",
            filePath = audioFile.absolutePath,
            status = LectureProcessingStatus.NEEDS_SPEAKER_SELECTION
        )

        val insertedSpeakers = repo.replaceSpeakersForSession(
            sessionId,
            listOf(
                SpeakerProfileEntity(
                    sessionId = sessionId,
                    clusterLabel = "Speaker 1",
                    displayName = "Pembicara 1",
                    speakingDurationMs = 95_000L,
                    turnCount = 12,
                    rankScore = 0.88f
                ),
                SpeakerProfileEntity(
                    sessionId = sessionId,
                    clusterLabel = "Speaker 2",
                    displayName = "Pembicara 2",
                    speakingDurationMs = 15_000L,
                    turnCount = 3,
                    rankScore = 0.22f
                )
            )
        )
        val lecturerId = insertedSpeakers.first().id
        val studentId = insertedSpeakers.last().id

        repo.replaceSegmentsForSession(
            sessionId = sessionId,
            courseId = courseId,
            sessionTitle = "Pertemuan 1: Pencarian Heuristik",
            segments = listOf(
                TranscriptSegmentEntity(
                    sessionId = sessionId,
                    speakerProfileId = lecturerId,
                    speakerClusterLabel = "Dosen",
                    startMs = 0L,
                    endMs = 10_000L,
                    text = "Algoritma A-Star menggabungkan biaya aktual dan heuristik.",
                    isLecturerSegment = true,
                    orderIndex = 0
                ),
                TranscriptSegmentEntity(
                    sessionId = sessionId,
                    speakerProfileId = studentId,
                    speakerClusterLabel = "Mahasiswa",
                    startMs = 11_000L,
                    endMs = 15_000L,
                    text = "Bagaimana jika heuristik tidak konsisten?",
                    isLecturerSegment = false,
                    orderIndex = 1
                )
            )
        )

        repo.selectLecturerForSession(sessionId, lecturerId, saveAsCourseProfile = true)
        val updatedCourse = repo.getCourseById(courseId)
        assertEquals(lecturerId, updatedCourse?.savedLecturerProfileId)

        val searchHits = repo.searchGlobal("Heuristik")
        assertTrue(searchHits.isNotEmpty())
        assertTrue(searchHits.any { it.sessionId == sessionId })
    }

    @Test
    fun exportGeneratesMarkdownTxtDocxAndPdfFiles() = runTest {
        val semId = repo.createSemester("Semester Genap", "2026/2027")
        val courseId = repo.createCourse(semId, null, "HK101", "Hukum Tata Negara", "Prof. Siti", 0xFF2E6F5E, "gavel")
        val (sessionId, _) = repo.createLectureSessionWithAudio(courseId, null, "Kuliah Asas Legalitas", "/tmp/a.wav")
        val course = repo.getCourseById(courseId)!!
        val session = repo.getSessionById(sessionId)!!
        val note = StructuredNoteEntity(
            sessionId = sessionId,
            title = session.title,
            overview = "Membahas asas legalitas dalam hukum Indonesia.",
            mainTopics = "1. Sejarah asas legalitas",
            subtopics = "Pasal 1 ayat (1) KUHP",
            definitions = "Nullum delictum nulla poena sine praevia lege poenali.",
            theories = "Teori kepastian hukum.",
            examples = "Contoh kasus non-retroaktif.",
            arguments = "Kepastian hukum melindungi warga negara.",
            references = "KUHP Pasal 1",
            importantPoints = "Wajib dihafal untuk UTS.",
            conclusion = "Aturan pidana tidak berlaku surut.",
            followUpQuestions = "Apa pengecualian asas retroaktif?"
        )
        val segments = listOf(
            TranscriptSegmentEntity(
                sessionId = sessionId,
                speakerClusterLabel = "Dosen",
                startMs = 1_000L,
                endMs = 8_000L,
                text = "Asas legalitas menjamin kepastian hukum.",
                isLecturerSegment = true,
                orderIndex = 0
            )
        )
        val bookmarks = listOf(BookmarkEntity(sessionId = sessionId, timestampMs = 1_000L, label = "Definisi Inti"))

        val mdFile = exportManager.exportMarkdown(course, session, note, segments, bookmarks)
        assertTrue(mdFile.exists() && mdFile.readText().contains("Asas legalitas"))

        val txtFile = exportManager.exportTxt(course, session, note, segments, bookmarks)
        assertTrue(txtFile.exists() && txtFile.readText().contains("Hukum Tata Negara"))

        val docxFile = exportManager.exportDocx(course, session, note, segments, bookmarks)
        assertTrue(docxFile.exists() && docxFile.length() > 0L)
        ZipFile(docxFile).use { zip ->
            assertNotNull(zip.getEntry("[Content_Types].xml"))
            assertNotNull(zip.getEntry("_rels/.rels"))
            val docEntry = zip.getEntry("word/document.xml")
            assertNotNull(docEntry)
            val docXml = zip.getInputStream(docEntry).bufferedReader().readText()
            assertTrue(docXml.contains("Nullum delictum"))
        }

        val backupZip = exportManager.createFullBackupZip()
        assertTrue(backupZip.exists() && backupZip.length() > 0L)
        ZipFile(backupZip).use { zip ->
            val manifest = zip.getEntry("backup_manifest.json")
            assertNotNull(manifest)
            val jsonText = zip.getInputStream(manifest).bufferedReader().readText()
            assertTrue(jsonText.contains("Hukum Tata Negara"))
            assertTrue(jsonText.contains("Kuliah Asas Legalitas"))
        }
    }
}
