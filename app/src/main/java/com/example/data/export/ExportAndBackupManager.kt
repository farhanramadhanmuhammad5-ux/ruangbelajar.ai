package com.example.data.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.room.withTransaction
import com.example.data.files.DocumentStorageManager
import com.example.data.local.RuangKuliahDatabase
import com.example.data.local.entity.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAt: Long,
    val semesters: List<SemesterBackup>,
    val classGroups: List<ClassGroupBackup>,
    val courses: List<CourseBackup>,
    val folders: List<FolderBackup>,
    val sessions: List<SessionBackup>,
    val recordings: List<RecordingBackup>,
    val segments: List<SegmentBackup>,
    val structuredNotes: List<StructuredNoteBackup>,
    val personalNotes: List<PersonalNoteBackup>,
    val attachments: List<AttachmentBackup>,
    val dictionary: List<DictionaryBackup>,
    val flashcards: List<FlashcardBackup>
)

@Serializable data class SemesterBackup(val id: Long, val name: String, val academicYear: String, val isArchived: Boolean, val createdAt: Long)
@Serializable data class ClassGroupBackup(val id: Long, val semesterId: Long, val name: String, val scheduleNote: String, val createdAt: Long)
@Serializable data class CourseBackup(val id: Long, val semesterId: Long, val classGroupId: Long?, val code: String, val title: String, val lecturerName: String, val colorHex: Long, val iconKey: String, val createdAt: Long)
@Serializable data class FolderBackup(val id: Long, val courseId: Long, val parentFolderId: Long?, val name: String, val createdAt: Long)
@Serializable data class SessionBackup(val id: Long, val courseId: Long, val folderId: Long?, val title: String, val recordedAt: Long, val durationMs: Long, val processingStatus: String, val notesSource: String, val createdAt: Long)
@Serializable data class RecordingBackup(val id: Long, val sessionId: Long, val fileName: String, val sampleRate: Int, val fileSizeBytes: Long, val createdAt: Long)
@Serializable data class SegmentBackup(val sessionId: Long, val speakerClusterLabel: String, val startMs: Long, val endMs: Long, val text: String, val confidence: Float, val isOverlapping: Boolean, val isLecturerSegment: Boolean, val isHighlighted: Boolean, val userAnnotation: String, val orderIndex: Int)
@Serializable data class StructuredNoteBackup(val sessionId: Long, val title: String, val overview: String, val mainTopics: String, val subtopics: String, val definitions: String, val theories: String, val examples: String, val arguments: String, val references: String, val importantPoints: String, val conclusion: String, val followUpQuestions: String, val sourceTag: String, val updatedAt: Long)
@Serializable data class PersonalNoteBackup(val courseId: Long, val sessionId: Long?, val folderId: Long?, val title: String, val content: String, val updatedAt: Long)
@Serializable data class AttachmentBackup(val courseId: Long, val sessionId: Long?, val folderId: Long?, val fileName: String, val formatLabel: String, val mimeType: String, val relativeFileName: String, val sizeBytes: Long, val extractedText: String, val userNotes: String, val importedAt: Long)
@Serializable data class DictionaryBackup(val courseId: Long?, val term: String, val category: String, val explanation: String, val createdAt: Long)
@Serializable data class FlashcardBackup(val courseId: Long, val sessionId: Long?, val frontQuestion: String, val backAnswer: String, val sourceTimestampMs: Long?, val masteryLevel: Int)

class ExportAndBackupManager(
    private val context: Context,
    private val db: RuangKuliahDatabase,
    private val storage: DocumentStorageManager
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun buildLectureMarkdown(
        course: CourseEntity?,
        session: LectureSessionEntity,
        note: StructuredNoteEntity?,
        segments: List<TranscriptSegmentEntity>,
        bookmarks: List<BookmarkEntity>
    ): String = buildString {
        val dateStr = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id", "ID")).format(Date(session.recordedAt))
        appendLine("# ${note?.title ?: session.title}")
        appendLine("**Mata Kuliah:** ${course?.title ?: "-"} (${course?.code ?: "-"})")
        appendLine("**Dosen:** ${course?.lecturerName ?: "-"} | **Tanggal:** $dateStr | **Durasi:** ${formatMs(session.durationMs)}")
        appendLine()

        if (note != null) {
            appendLine("## 1. Gambaran Umum\n${note.overview}\n")
            appendLine("## 2. Topik Utama\n${note.mainTopics}\n")
            appendLine("## 3. Subtopik\n${note.subtopics}\n")
            appendLine("## 4. Definisi dan Konsep Kunci\n${note.definitions}\n")
            appendLine("## 5. Teori dan Prinsip\n${note.theories}\n")
            appendLine("## 6. Contoh dan Penerapan\n${note.examples}\n")
            appendLine("## 7. Argumen Penting\n${note.arguments}\n")
            appendLine("## 8. Referensi Hukum / Akademik\n${note.references}\n")
            appendLine("## 9. Poin Penting\n${note.importantPoints}\n")
            appendLine("## 10. Kesimpulan\n${note.conclusion}\n")
            appendLine("## 11. Pertanyaan dan Topik Lanjutan\n${note.followUpQuestions}\n")
        }

        if (bookmarks.isNotEmpty()) {
            appendLine("## Penanda Penting (Bookmarks)")
            bookmarks.forEach { b ->
                appendLine("- [${formatMs(b.timestampMs)}] ${b.label}")
            }
            appendLine()
        }

        appendLine("## Transkrip Kuliah (Suara Dosen)")
        segments.filter { it.isLecturerSegment }.forEach { seg ->
            appendLine("- **[${formatMs(seg.startMs)}]** ${seg.text}")
            if (seg.userAnnotation.isNotBlank()) {
                appendLine("  > Catatan pribadi: ${seg.userAnnotation}")
            }
        }
    }

    fun buildLecturePlainText(
        course: CourseEntity?,
        session: LectureSessionEntity,
        note: StructuredNoteEntity?,
        segments: List<TranscriptSegmentEntity>,
        bookmarks: List<BookmarkEntity>
    ): String {
        return buildLectureMarkdown(course, session, note, segments, bookmarks)
            .replace(Regex("^#{1,3}\\s*", RegexOption.MULTILINE), "")
            .replace("**", "")
    }

    suspend fun exportMarkdown(
        course: CourseEntity?,
        session: LectureSessionEntity,
        note: StructuredNoteEntity?,
        segments: List<TranscriptSegmentEntity>,
        bookmarks: List<BookmarkEntity>
    ): File = withContext(Dispatchers.IO) {
        val file = File(storage.exportsDir, "${safeSlug(session.title)}.md")
        file.writeText(buildLectureMarkdown(course, session, note, segments, bookmarks), Charsets.UTF_8)
        file
    }

    suspend fun exportTxt(
        course: CourseEntity?,
        session: LectureSessionEntity,
        note: StructuredNoteEntity?,
        segments: List<TranscriptSegmentEntity>,
        bookmarks: List<BookmarkEntity>
    ): File = withContext(Dispatchers.IO) {
        val file = File(storage.exportsDir, "${safeSlug(session.title)}.txt")
        file.writeText(buildLecturePlainText(course, session, note, segments, bookmarks), Charsets.UTF_8)
        file
    }

    suspend fun exportPdf(
        course: CourseEntity?,
        session: LectureSessionEntity,
        note: StructuredNoteEntity?,
        segments: List<TranscriptSegmentEntity>,
        bookmarks: List<BookmarkEntity>
    ): File = withContext(Dispatchers.IO) {
        val file = File(storage.exportsDir, "${safeSlug(session.title)}.pdf")
        val contentText = buildLecturePlainText(course, session, note, segments, bookmarks)
        val doc = PdfDocument()
        try {
            val pageWidth = 595 // A4 pt
            val pageHeight = 842
            val margin = 44
            val contentWidth = pageWidth - margin * 2

            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E2D5A")
                textSize = 18f
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#191C24")
                textSize = 10.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }

            val lines = contentText.lines()
            var lineIndex = 0
            var pageNum = 1

            while (lineIndex < lines.size) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum++).create()
                val page = doc.startPage(pageInfo)
                val canvas = page.canvas
                var y = margin.toFloat()
                var drewOnPage = false

                if (pageNum == 2) {
                    canvas.drawText("RuangKuliah AI — Materi Kuliah", margin.toFloat(), y, titlePaint)
                    y += 28f
                }

                while (lineIndex < lines.size) {
                    val lineText = lines[lineIndex].ifEmpty { " " }
                    val layout = StaticLayout.Builder.obtain(lineText, 0, lineText.length, bodyPaint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(2f, 1.15f)
                        .build()

                    if (drewOnPage && y + layout.height > pageHeight - margin) {
                        break
                    }
                    canvas.save()
                    canvas.translate(margin.toFloat(), y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += layout.height + 4f
                    lineIndex++
                    drewOnPage = true
                }
                doc.finishPage(page)
            }

            FileOutputStream(file).use { doc.writeTo(it) }
        } finally {
            runCatching { doc.close() }
        }
        file
    }

    suspend fun exportDocx(
        course: CourseEntity?,
        session: LectureSessionEntity,
        note: StructuredNoteEntity?,
        segments: List<TranscriptSegmentEntity>,
        bookmarks: List<BookmarkEntity>
    ): File = withContext(Dispatchers.IO) {
        val file = File(storage.exportsDir, "${safeSlug(session.title)}.docx")
        val lines = buildLecturePlainText(course, session, note, segments, bookmarks).lines()

        val paragraphsXml = lines.joinToString("\n") { line ->
            val escaped = escapeXml(line)
            "<w:p><w:r><w:t xml:space=\"preserve\">$escaped</w:t></w:r></w:p>"
        }

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    $paragraphsXml
    <w:sectPr/>
  </w:body>
</w:document>"""

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val relsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry("[Content_Types].xml"))
            zip.write(contentTypesXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("_rels/.rels"))
            zip.write(relsXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        file
    }

    suspend fun createFullBackupZip(): File = withContext(Dispatchers.IO) {
        val ac = db.academicDao()
        val lec = db.lectureDao()
        val mat = db.studyMaterialsDao()

        val recordings = lec.getAllRecordings()
        val attachments = mat.getAllAttachments()

        val payload = BackupPayload(
            exportedAt = System.currentTimeMillis(),
            semesters = ac.getAllSemesters().map { SemesterBackup(it.id, it.name, it.academicYear, it.isArchived, it.createdAt) },
            classGroups = ac.getAllClassGroups().map { ClassGroupBackup(it.id, it.semesterId, it.name, it.scheduleNote, it.createdAt) },
            courses = ac.getAllCourses().map { CourseBackup(it.id, it.semesterId, it.classGroupId, it.code, it.title, it.lecturerName, it.colorHex, it.iconKey, it.createdAt) },
            folders = ac.getAllFolders().map { FolderBackup(it.id, it.courseId, it.parentFolderId, it.name, it.createdAt) },
            sessions = lec.getAllSessions().map { SessionBackup(it.id, it.courseId, it.folderId, it.title, it.recordedAt, it.durationMs, it.processingStatus, it.notesSource, it.createdAt) },
            recordings = recordings.map { RecordingBackup(it.id, it.sessionId, File(it.filePath).name, it.sampleRate, it.fileSizeBytes, it.createdAt) },
            segments = lec.getAllSegments().map { SegmentBackup(it.sessionId, it.speakerClusterLabel, it.startMs, it.endMs, it.text, it.confidence, it.isOverlapping, it.isLecturerSegment, it.isHighlighted, it.userAnnotation, it.orderIndex) },
            structuredNotes = lec.getAllStructuredNotes().map { StructuredNoteBackup(it.sessionId, it.title, it.overview, it.mainTopics, it.subtopics, it.definitions, it.theories, it.examples, it.arguments, it.references, it.importantPoints, it.conclusion, it.followUpQuestions, it.sourceTag, it.updatedAt) },
            personalNotes = mat.getAllPersonalNotes().map { PersonalNoteBackup(it.courseId, it.sessionId, it.folderId, it.title, it.content, it.updatedAt) },
            attachments = attachments.map { AttachmentBackup(it.courseId, it.sessionId, it.folderId, it.fileName, it.formatLabel, it.mimeType, File(it.filePath).name, it.sizeBytes, it.extractedText, it.userNotes, it.importedAt) },
            dictionary = mat.getAllDictionaryEntries().map { DictionaryBackup(it.courseId, it.term, it.category, it.explanation, it.createdAt) },
            flashcards = mat.getAllFlashcards().map { FlashcardBackup(it.courseId, it.sessionId, it.frontQuestion, it.backAnswer, it.sourceTimestampMs, it.masteryLevel) }
        )

        val zipFile = File(storage.exportsDir, "RuangKuliah_Backup_${System.currentTimeMillis()}.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zip ->
            zip.putNextEntry(ZipEntry("backup_manifest.json"))
            zip.write(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            recordings.forEach { rec ->
                val f = File(rec.filePath)
                if (f.exists()) {
                    zip.putNextEntry(ZipEntry("recordings/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }

            attachments.forEach { att ->
                val f = File(att.filePath)
                if (f.exists()) {
                    zip.putNextEntry(ZipEntry("attachments/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        zipFile
    }

    suspend fun restoreFromBackupZip(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            var manifestJson: String? = null
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input.buffered()).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            when {
                                entry.name == "backup_manifest.json" -> {
                                    manifestJson = zip.readBytes().toString(Charsets.UTF_8)
                                }
                                entry.name.startsWith("recordings/") -> {
                                    val name = File(entry.name).name
                                    val out = File(storage.recordingsDir, name)
                                    FileOutputStream(out).use { zip.copyTo(it) }
                                }
                                entry.name.startsWith("attachments/") -> {
                                    val name = File(entry.name).name
                                    val out = File(storage.attachmentsDir, name)
                                    FileOutputStream(out).use { zip.copyTo(it) }
                                }
                            }
                        }
                        entry = zip.nextEntry
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Gagal membaca berkas cadangan."))

            val rawManifest = manifestJson ?: return@withContext Result.failure(
                IllegalStateException("Berkas ZIP tidak mengandung backup_manifest.json yang valid.")
            )
            val payload = json.decodeFromString<BackupPayload>(rawManifest)

            db.withTransaction {
                val ac = db.academicDao()
                val lec = db.lectureDao()
                val mat = db.studyMaterialsDao()

                val semMap = mutableMapOf<Long, Long>()
                payload.semesters.forEach { s ->
                    semMap[s.id] = ac.insertSemester(SemesterEntity(name = s.name, academicYear = s.academicYear, isArchived = s.isArchived, createdAt = s.createdAt))
                }
                val clsMap = mutableMapOf<Long, Long>()
                payload.classGroups.forEach { c ->
                    val newSemId = semMap[c.semesterId] ?: return@forEach
                    clsMap[c.id] = ac.insertClassGroup(ClassGroupEntity(semesterId = newSemId, name = c.name, scheduleNote = c.scheduleNote, createdAt = c.createdAt))
                }
                val courseMap = mutableMapOf<Long, Long>()
                payload.courses.forEach { cr ->
                    val newSemId = semMap[cr.semesterId] ?: return@forEach
                    courseMap[cr.id] = ac.insertCourse(
                        CourseEntity(
                            semesterId = newSemId,
                            classGroupId = cr.classGroupId?.let { clsMap[it] },
                            code = cr.code,
                            title = cr.title,
                            lecturerName = cr.lecturerName,
                            colorHex = cr.colorHex,
                            iconKey = cr.iconKey,
                            createdAt = cr.createdAt
                        )
                    )
                }
                val folderMap = mutableMapOf<Long, Long>()
                payload.folders.forEach { f ->
                    val newCourseId = courseMap[f.courseId] ?: return@forEach
                    folderMap[f.id] = ac.insertFolder(MaterialFolderEntity(courseId = newCourseId, parentFolderId = null, name = f.name, createdAt = f.createdAt))
                }
                val sessionMap = mutableMapOf<Long, Long>()
                payload.sessions.forEach { s ->
                    val newCourseId = courseMap[s.courseId] ?: return@forEach
                    sessionMap[s.id] = lec.insertSession(
                        LectureSessionEntity(
                            courseId = newCourseId,
                            folderId = s.folderId?.let { folderMap[it] },
                            title = s.title,
                            recordedAt = s.recordedAt,
                            durationMs = s.durationMs,
                            processingStatus = s.processingStatus,
                            notesSource = s.notesSource,
                            createdAt = s.createdAt
                        )
                    )
                }
                payload.recordings.forEach { r ->
                    val newSessionId = sessionMap[r.sessionId] ?: return@forEach
                    lec.insertRecording(
                        AudioRecordingEntity(
                            sessionId = newSessionId,
                            filePath = File(storage.recordingsDir, r.fileName).absolutePath,
                            sampleRate = r.sampleRate,
                            fileSizeBytes = r.fileSizeBytes,
                            isFinalized = true,
                            createdAt = r.createdAt
                        )
                    )
                }
                payload.segments.groupBy { it.sessionId }.forEach { (oldSessId, segs) ->
                    val newSessId = sessionMap[oldSessId] ?: return@forEach
                    lec.insertSegments(
                        segs.map { seg ->
                            TranscriptSegmentEntity(
                                sessionId = newSessId,
                                speakerClusterLabel = seg.speakerClusterLabel,
                                startMs = seg.startMs,
                                endMs = seg.endMs,
                                text = seg.text,
                                rawText = seg.text,
                                confidence = seg.confidence,
                                isOverlapping = seg.isOverlapping,
                                isLecturerSegment = seg.isLecturerSegment,
                                isHighlighted = seg.isHighlighted,
                                userAnnotation = seg.userAnnotation,
                                orderIndex = seg.orderIndex
                            )
                        }
                    )
                }
                payload.structuredNotes.forEach { n ->
                    val newSessId = sessionMap[n.sessionId] ?: return@forEach
                    lec.insertStructuredNote(
                        StructuredNoteEntity(
                            sessionId = newSessId,
                            title = n.title,
                            overview = n.overview,
                            mainTopics = n.mainTopics,
                            subtopics = n.subtopics,
                            definitions = n.definitions,
                            theories = n.theories,
                            examples = n.examples,
                            arguments = n.arguments,
                            references = n.references,
                            importantPoints = n.importantPoints,
                            conclusion = n.conclusion,
                            followUpQuestions = n.followUpQuestions,
                            sourceTag = n.sourceTag,
                            updatedAt = n.updatedAt
                        )
                    )
                }
                payload.personalNotes.forEach { p ->
                    val newCourseId = courseMap[p.courseId] ?: return@forEach
                    mat.insertPersonalNote(PersonalNoteEntity(courseId = newCourseId, sessionId = p.sessionId?.let { sessionMap[it] }, folderId = p.folderId?.let { folderMap[it] }, title = p.title, content = p.content, updatedAt = p.updatedAt))
                }
                payload.attachments.forEach { a ->
                    val newCourseId = courseMap[a.courseId] ?: return@forEach
                    mat.insertAttachment(
                        AttachmentEntity(
                            courseId = newCourseId,
                            sessionId = a.sessionId?.let { sessionMap[it] },
                            folderId = a.folderId?.let { folderMap[it] },
                            fileName = a.fileName,
                            formatLabel = a.formatLabel,
                            mimeType = a.mimeType,
                            filePath = File(storage.attachmentsDir, a.relativeFileName).absolutePath,
                            sizeBytes = a.sizeBytes,
                            extractedText = a.extractedText,
                            userNotes = a.userNotes,
                            importedAt = a.importedAt
                        )
                    )
                }
                payload.dictionary.forEach { d ->
                    mat.insertDictionaryEntry(AcademicDictionaryEntity(courseId = d.courseId?.let { courseMap[it] }, term = d.term, category = d.category, explanation = d.explanation, createdAt = d.createdAt))
                }
                val restoredCards = payload.flashcards.mapNotNull { fc ->
                    val newCourseId = courseMap[fc.courseId] ?: return@mapNotNull null
                    FlashcardEntity(courseId = newCourseId, sessionId = fc.sessionId?.let { sessionMap[it] }, frontQuestion = fc.frontQuestion, backAnswer = fc.backAnswer, sourceTimestampMs = fc.sourceTimestampMs, masteryLevel = fc.masteryLevel)
                }
                if (restoredCards.isNotEmpty()) mat.insertFlashcards(restoredCards)
            }
            Result.success("Berhasil memulihkan ${payload.courses.size} mata kuliah & ${payload.sessions.size} sesi kuliah.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun safeSlug(text: String): String =
        text.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(40).ifBlank { "kuliah" }

    private fun formatMs(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return "%02d:%02d".format(total / 60, total % 60)
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
