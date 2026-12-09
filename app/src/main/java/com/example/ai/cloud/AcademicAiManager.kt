package com.example.ai.cloud

import android.util.Log
import com.example.data.local.entity.*
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

class AcademicAiManager {

    companion object {
        private const val TAG = "AcademicAiManager"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
        )
    }

    private val structuredNoteSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Judul kuliah yang jelas"),
            "overview" to Schema.string(description = "1. Gambaran Umum subjek utama kuliah"),
            "mainTopics" to Schema.string(description = "2. Topik Utama yang dibahas"),
            "subtopics" to Schema.string(description = "3. Penjelasan rinci setiap subtopik"),
            "definitions" to Schema.string(description = "4. Definisi dan Konsep Kunci beserta stempel waktu"),
            "theories" to Schema.string(description = "5. Teori dan Prinsip yang disampaikan dosen"),
            "examples" to Schema.string(description = "6. Contoh dan Penerapan praktis"),
            "arguments" to Schema.string(description = "7. Argumen Penting dari dosen"),
            "references" to Schema.string(description = "8. Referensi Hukum / Akademik (pasal, UU, buku, penulis)"),
            "importantPoints" to Schema.string(description = "9. Poin Penting yang ditekankan dosen"),
            "conclusion" to Schema.string(description = "10. Kesimpulan kuliah"),
            "followUpQuestions" to Schema.string(description = "11. Pertanyaan dan Topik Lanjutan untuk dipelajari")
        )
    )

    private val flashcardsSchema = Schema.obj(
        properties = mapOf(
            "cards" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "question" to Schema.string(description = "Pertanyaan uji pemahaman Bahasa Indonesia"),
                        "answer" to Schema.string(description = "Jawaban ringkas dan akurat berdasar materi kuliah"),
                        "timestampMs" to Schema.integer(description = "Perkiraan stempel waktu sumber dalam milidetik")
                    ),
                    optionalProperties = listOf("timestampMs")
                ),
                description = "Daftar kartu flashcard"
            )
        )
    )

    private val academicSystemInstruction = content {
        text(
            "Anda adalah asisten akademik universitas berbahasa Indonesia untuk RuangKuliah AI. " +
                "Aturan ketat: (1) JANGAN pernah mengarang informasi yang tidak ada di transkrip atau materi kuliah. " +
                "(2) Bedakan dengan jelas antara pernyataan langsung dosen ('[Dosen HH:MM]') dan penjelasan tambahan AI ('[Penjelasan AI]'). " +
                "(3) Pertahankan istilah hukum, akademik, pasal, undang-undang, dan stempel waktu sumber. " +
                "(4) Jika informasi tidak tersedia di materi, nyatakan secara jujur."
        )
    }

    private fun structuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = structuredNoteSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun flashcardConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = flashcardsSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun textConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryNoteModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = structuredConfig(ThinkingLevel.LOW),
            systemInstruction = academicSystemInstruction
        )
    }

    private val fallbackNoteModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = structuredConfig(ThinkingLevel.MINIMAL),
            systemInstruction = academicSystemInstruction
        )
    }

    private val primaryFlashcardModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = flashcardConfig(ThinkingLevel.LOW),
            systemInstruction = academicSystemInstruction
        )
    }

    private val fallbackFlashcardModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = flashcardConfig(ThinkingLevel.MINIMAL),
            systemInstruction = academicSystemInstruction
        )
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = textConfig(ThinkingLevel.LOW),
            systemInstruction = academicSystemInstruction
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = textConfig(ThinkingLevel.MINIMAL),
            systemInstruction = academicSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    // -------------------------------------------------------------------------
    // 1. HONEST LOCAL FALLBACK STRUCTURED ORGANIZER (100% OFFLINE)
    // -------------------------------------------------------------------------
    fun buildLocalStructuredNote(
        session: LectureSessionEntity,
        course: CourseEntity?,
        segments: List<TranscriptSegmentEntity>
    ): StructuredNoteEntity {
        val lecturerSegs = segments.filter { it.isLecturerSegment && it.text.isNotBlank() }
        if (lecturerSegs.isEmpty()) {
            return StructuredNoteEntity(
                sessionId = session.id,
                title = session.title,
                overview = "Belum ada segmen transkrip dosen yang tersedia untuk disusun secara lokal.",
                mainTopics = "—",
                subtopics = "—",
                definitions = "—",
                theories = "—",
                examples = "—",
                arguments = "—",
                references = "—",
                importantPoints = "—",
                conclusion = "—",
                followUpQuestions = "Silakan pilih pembicara dosen dan jalankan transkripsi terlebih dahulu.",
                sourceTag = "OFFLINE_LOCAL"
            )
        }

        val defLines = mutableListOf<String>()
        val theoryLines = mutableListOf<String>()
        val exampleLines = mutableListOf<String>()
        val argLines = mutableListOf<String>()
        val refLines = mutableListOf<String>()
        val importantLines = mutableListOf<String>()
        val conclusionLines = mutableListOf<String>()
        val questionLines = mutableListOf<String>()
        val topicBullets = mutableListOf<String>()

        lecturerSegs.forEach { seg ->
            val stamp = "[${formatMs(seg.startMs)}]"
            val lower = seg.text.lowercase()
            val entry = "• $stamp ${seg.text}"

            if (listOf("adalah", "merupakan", "didefinisikan", "pengertian", "artinya").any { it in lower }) {
                defLines += entry
            }
            if (listOf("teori", "prinsip", "asas", "konsep", "doktrin", "hukum").any { it in lower }) {
                theoryLines += entry
            }
            if (listOf("contoh", "misalnya", "ilustrasi", "kasus", "penerapan").any { it in lower }) {
                exampleLines += entry
            }
            if (listOf("karena", "sebab", "menurut", "argumen", "alasan", "oleh karena itu").any { it in lower }) {
                argLines += entry
            }
            if (listOf("pasal", "undang-undang", "uu ", "ayat", "peraturan", "buku", "jurnal", "menurut ").any { it in lower }) {
                refLines += entry
            }
            if (listOf("penting", "perhatikan", "ingat", "ujian", "uts", "uas", "wajib").any { it in lower }) {
                importantLines += entry
            }
            if (listOf("kesimpulan", "simpulkan", "ringkasnya", "jadi", "akhirnya").any { it in lower }) {
                conclusionLines += entry
            }
            if ("?" in seg.text || listOf("mengapa", "bagaimana", "apakah").any { it in lower }) {
                questionLines += entry
            }
        }

        // Group into chronological discussion blocks every ~4 segments for main topics & subtopics
        val chunked = lecturerSegs.chunked(4)
        chunked.forEachIndexed { idx, group ->
            val start = formatMs(group.first().startMs)
            val end = formatMs(group.last().endMs)
            val preview = group.first().text.take(90)
            topicBullets += "${idx + 1}. ($start–$end) $preview"
        }

        val subtopicText = chunked.mapIndexed { idx, group ->
            val start = formatMs(group.first().startMs)
            "Bagian ${idx + 1} [$start]: " + group.joinToString(" ") { it.text }
        }.joinToString("\n\n")

        val overviewText = buildString {
            append("[Penyusunan Lokal Offline — tanpa model AI cloud]\n")
            if (course != null) append("Mata Kuliah: ${course.title}. ")
            append("Terdapat ${lecturerSegs.size} segmen ucapan dosen berdurasi total ${formatMs(session.durationMs)}. ")
            append("Kutipan pembuka: \"${lecturerSegs.first().text.take(180)}\"")
        }

        return StructuredNoteEntity(
            sessionId = session.id,
            title = session.title,
            overview = overviewText,
            mainTopics = topicBullets.joinToString("\n").ifBlank { "Tidak terdeteksi pembagian topik eksplisit." },
            subtopics = subtopicText.ifBlank { "—" },
            definitions = defLines.joinToString("\n").ifBlank { "Belum ditemukan kalimat definisi eksplisit pada transkrip." },
            theories = theoryLines.joinToString("\n").ifBlank { "Belum ditemukan penyebutan teori/prinsip eksplisit." },
            examples = exampleLines.joinToString("\n").ifBlank { "Belum ditemukan penyebutan contoh kasus eksplisit." },
            arguments = argLines.joinToString("\n").ifBlank { "Belum ditemukan penanda argumen eksplisit." },
            references = refLines.joinToString("\n").ifBlank { "Tidak ada pasal, peraturan, atau referensi literatur yang terdeteksi." },
            importantPoints = importantLines.joinToString("\n").ifBlank { "Belum ada penekanan eksplisit yang terdeteksi." },
            conclusion = conclusionLines.joinToString("\n").ifBlank { "• [${formatMs(lecturerSegs.last().startMs)}] ${lecturerSegs.last().text}" },
            followUpQuestions = questionLines.joinToString("\n").ifBlank { "Tinjau ulang istilah teknis dan lengkapi catatan pribadi Anda." },
            sourceTag = "OFFLINE_LOCAL"
        )
    }

    fun buildLocalFlashcards(
        courseId: Long,
        sessionId: Long,
        note: StructuredNoteEntity?,
        segments: List<TranscriptSegmentEntity>
    ): List<FlashcardEntity> {
        val cards = mutableListOf<FlashcardEntity>()
        segments.filter { it.isLecturerSegment && it.text.length > 35 }.forEach { seg ->
            val lower = seg.text.lowercase()
            if (listOf("adalah", "merupakan", "disebut", "penting", "pasal", "prinsip").any { it in lower }) {
                val snippet = seg.text.take(140)
                val subject = seg.text.substringBefore(" adalah").substringBefore(" merupakan").take(60)
                val question = if (subject.length in 5..55) {
                    "Jelaskan apa yang dimaksud dengan \"$subject\" menurut penjelasan dosen?"
                } else {
                    "Apa inti penjelasan dosen pada menit ${formatMs(seg.startMs)}?"
                }
                cards += FlashcardEntity(
                    courseId = courseId,
                    sessionId = sessionId,
                    frontQuestion = question,
                    backAnswer = "[Dosen ${formatMs(seg.startMs)}] $snippet",
                    sourceTimestampMs = seg.startMs
                )
            }
        }
        if (cards.isEmpty() && note != null && note.importantPoints.isNotBlank() && note.importantPoints != "—") {
            note.importantPoints.lines().take(6).forEachIndexed { idx, line ->
                cards += FlashcardEntity(
                    courseId = courseId,
                    sessionId = sessionId,
                    frontQuestion = "Sebutkan poin penting #${idx + 1} dari kuliah ${note.title}.",
                    backAnswer = line
                )
            }
        }
        return cards.take(12)
    }

    fun buildLocalExamPrep(
        course: CourseEntity?,
        examType: String,
        notes: List<StructuredNoteEntity>
    ): String = buildString {
        appendLine("# Ringkasan Persiapan $examType — ${course?.title ?: "Mata Kuliah"}")
        appendLine("_Disusun secara lokal (Offline) dari ${notes.size} sesi kuliah tersimpan._\n")
        if (notes.isEmpty()) {
            appendLine("Belum ada catatan kuliah terstruktur untuk dirangkum.")
            return@buildString
        }
        notes.forEachIndexed { idx, n ->
            appendLine("## Pertemuan ${idx + 1}: ${n.title}")
            appendLine("**Definisi & Konsep:**\n${n.definitions}\n")
            appendLine("**Teori & Prinsip:**\n${n.theories}\n")
            appendLine("**Poin Penting:**\n${n.importantPoints}\n")
            appendLine("**Referensi:**\n${n.references}\n")
        }
        appendLine("## Latihan Soal Mandiri ($examType)")
        notes.take(5).forEachIndexed { i, n ->
            appendLine("${i + 1}. Jelaskan teori utama dan contoh penerapan dari topik \"${n.title}\".")
        }
    }

    // -------------------------------------------------------------------------
    // 2. OPT-IN GEMINI AI LOGIC (STRICTLY USER-CONSENTED)
    // -------------------------------------------------------------------------
    suspend fun enhanceStructuredNoteWithGemini(
        session: LectureSessionEntity,
        course: CourseEntity?,
        segments: List<TranscriptSegmentEntity>,
        attachmentsContext: String
    ): StructuredNoteEntity {
        val transcriptText = segments
            .filter { it.isLecturerSegment && it.text.isNotBlank() }
            .joinToString("\n") { "[${formatMs(it.startMs)}] ${it.text}" }
            .take(26_000)

        if (transcriptText.isBlank()) {
            error("Transkrip dosen kosong; tidak ada teks untuk dianalisis Gemini.")
        }

        val prompt = buildString {
            appendLine("Susun materi kuliah berikut menjadi catatan akademik terstruktur 11 bagian dalam Bahasa Indonesia.")
            appendLine("Mata Kuliah: ${course?.title ?: "-"} | Judul Sesi: ${session.title}")
            appendLine("Pertahankan stempel waktu [MM:SS] pada poin penting dan tandai [Penjelasan AI] jika memberi elaborasi singkat.")
            appendLine("JANGAN mengarang fakta di luar transkrip atau lampiran.")
            appendLine("\n--- TRANSKRIP DOSEN ---\n$transcriptText")
            if (attachmentsContext.isNotBlank()) {
                appendLine("\n--- RINGKASAN LAMPIRAN ---\n${attachmentsContext.take(4000)}")
            }
        }

        val jsonStr = runWithFallback(primaryNoteModel, fallbackNoteModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }

        if (jsonStr.isBlank()) error("Gemini mengembalikan respons JSON kosong.")
        val json = JSONObject(jsonStr)
        return StructuredNoteEntity(
            sessionId = session.id,
            title = json.optString("title", session.title).ifBlank { session.title },
            overview = json.optString("overview", "—"),
            mainTopics = json.optString("mainTopics", "—"),
            subtopics = json.optString("subtopics", "—"),
            definitions = json.optString("definitions", "—"),
            theories = json.optString("theories", "—"),
            examples = json.optString("examples", "—"),
            arguments = json.optString("arguments", "—"),
            references = json.optString("references", "—"),
            importantPoints = json.optString("importantPoints", "—"),
            conclusion = json.optString("conclusion", "—"),
            followUpQuestions = json.optString("followUpQuestions", "—"),
            sourceTag = "GEMINI_ASSISTED"
        )
    }

    suspend fun generateFlashcardsWithGemini(
        courseId: Long,
        sessionId: Long,
        sessionTitle: String,
        segments: List<TranscriptSegmentEntity>
    ): List<FlashcardEntity> {
        val transcriptText = segments
            .filter { it.isLecturerSegment && it.text.isNotBlank() }
            .joinToString("\n") { "[${it.startMs}ms] ${it.text}" }
            .take(20_000)
        if (transcriptText.isBlank()) error("Transkrip dosen masih kosong.")

        val prompt = "Buat 8-10 flashcard tanya-jawab Bahasa Indonesia dari materi kuliah '$sessionTitle' berikut. " +
            "Hanya gunakan informasi yang ada di transkrip dan sertakan timestampMs sumber.\n\n$transcriptText"

        val jsonStr = runWithFallback(primaryFlashcardModel, fallbackFlashcardModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
        val root = JSONObject(jsonStr)
        val arr = root.optJSONArray("cards") ?: JSONArray()
        val list = mutableListOf<FlashcardEntity>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val q = obj.optString("question").trim()
            val a = obj.optString("answer").trim()
            val ts = if (obj.has("timestampMs") && !obj.isNull("timestampMs")) obj.optLong("timestampMs") else null
            if (q.isNotBlank() && a.isNotBlank()) {
                list += FlashcardEntity(
                    courseId = courseId,
                    sessionId = sessionId,
                    frontQuestion = q,
                    backAnswer = a,
                    sourceTimestampMs = ts
                )
            }
        }
        return list
    }

    suspend fun generateExamPrepWithGemini(
        course: CourseEntity?,
        examType: String,
        contextMaterial: String
    ): String {
        val prompt = buildString {
            appendLine("Buat panduan persiapan $examType lengkap dalam Bahasa Indonesia untuk mata kuliah '${course?.title ?: "Kuliah"}'.")
            appendLine("Format Markdown meliputi: (1) Peta Konsep Utama, (2) Rangkuman Definisi & Teori Kunci, (3) 6 Soal Prediksi Esai/Kasus $examType beserta Kunci Pembahasan yang merujuk ke sesi kuliah.")
            appendLine("Jangan mengarang materi yang tidak ada pada sumber berikut:")
            appendLine(contextMaterial.take(26_000))
        }
        return streamTextWithFallback(prompt)
    }

    suspend fun askStudyAssistant(
        question: String,
        courseContext: String,
        onStreamChunk: (String) -> Unit
    ): String {
        val prompt = buildString {
            appendLine("Pertanyaan mahasiswa: $question")
            appendLine("Jawab dalam Bahasa Indonesia berdasarkan HANYA materi kuliah tersimpan di bawah ini.")
            appendLine("Sertakan rujukan judul sesi kuliah dan stempel waktu [MM:SS] atau nama lampiran.")
            appendLine("Jika materi di bawah tidak memuat jawabannya, katakan secara eksplisit: 'Materi kuliah tersimpan Anda belum memuat pembahasan untuk pertanyaan ini.'")
            appendLine("\n--- MATERI MAHASISWA ---\n${courseContext.take(26_000)}")
        }
        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onStreamChunk(sb.toString())
                }
            }
            sb.toString().ifBlank { "Model mengembalikan respons kosong." }
        }
    }

    private suspend fun streamTextWithFallback(prompt: String): String {
        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString().ifBlank { error("Model mengembalikan respons kosong.") }
        }
    }

    private fun formatMs(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return "%02d:%02d".format(total / 60, total % 60)
    }
}
