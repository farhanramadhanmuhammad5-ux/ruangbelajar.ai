package com.example

import com.example.ai.cloud.AcademicAiManager
import com.example.audio.WavFileUtils
import com.example.data.local.entity.CourseEntity
import com.example.data.local.entity.LectureSessionEntity
import com.example.data.local.entity.TranscriptSegmentEntity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ExampleUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun wavHeaderWriteRecoveryAndChunkedFloatReadWork() {
        val wavFile = tempFolder.newFile("test_lecture.wav")
        val sampleCount = 16000 // 1.0 second at 16 kHz mono 16-bit
        RandomAccessFile(wavFile, "rw").use { raf ->
            // Write placeholder zeroed header first (simulating crash before finalize)
            raf.write(ByteArray(WavFileUtils.HEADER_SIZE))
            val bb = ByteBuffer.allocate(sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until sampleCount) {
                val sample = if (i < 8000) 16384.toShort() else 0.toShort()
                bb.putShort(sample)
            }
            raf.write(bb.array())
        }

        val recoveredDuration = WavFileUtils.finalizeOrRecoverWavFile(wavFile)
        assertEquals(1000L, recoveredDuration)
        assertEquals(1000L, WavFileUtils.getWavDurationMs(wavFile))

        val firstHalf = WavFileUtils.readFloatWindow(wavFile, 0L, 500L)
        assertEquals(8000, firstHalf.size)
        val firstRms = WavFileUtils.computeRmsEnergy(firstHalf)
        assertTrue("Expected RMS ~0.5, got $firstRms", firstRms > 0.45f)

        val secondHalf = WavFileUtils.readFloatWindow(wavFile, 500L, 1000L)
        assertEquals(8000, secondHalf.size)
        assertEquals(0f, WavFileUtils.computeRmsEnergy(secondHalf), 0.0001f)
    }

    @Test
    fun localStructuredOrganizerExtractsLecturerInsightsWithoutCloud() {
        val ai = AcademicAiManager()
        val course = CourseEntity(
            id = 1L,
            semesterId = 1L,
            code = "HKM201",
            title = "Hukum Perdata",
            lecturerName = "Prof. Ahmad"
        )
        val session = LectureSessionEntity(
            id = 10L,
            courseId = 1L,
            title = "Pertemuan 2: Asas Perikatan",
            durationMs = 120_000L
        )
        val segments = listOf(
            TranscriptSegmentEntity(
                sessionId = 10L,
                speakerClusterLabel = "Dosen",
                startMs = 5_000L,
                endMs = 15_000L,
                text = "Perikatan adalah hubungan hukum antara dua pihak menurut Pasal 1233 KUHPerdata.",
                isLecturerSegment = true,
                orderIndex = 0
            ),
            TranscriptSegmentEntity(
                sessionId = 10L,
                speakerClusterLabel = "Mahasiswa",
                startMs = 16_000L,
                endMs = 20_000L,
                text = "Izin bertanya pak tentang perjanjian lisan.",
                isLecturerSegment = false,
                orderIndex = 1
            ),
            TranscriptSegmentEntity(
                sessionId = 10L,
                speakerClusterLabel = "Dosen",
                startMs = 21_000L,
                endMs = 35_000L,
                text = "Penting untuk UTS: contoh penerapan prinsip konsensualisme ada pada jual beli.",
                isLecturerSegment = true,
                orderIndex = 2
            )
        )

        val note = ai.buildLocalStructuredNote(session, course, segments)
        assertEquals("OFFLINE_LOCAL", note.sourceTag)
        assertTrue(note.definitions.contains("Perikatan adalah"))
        assertTrue(note.references.contains("Pasal 1233"))
        assertTrue(note.examples.contains("contoh penerapan"))
        assertTrue(note.importantPoints.contains("Penting untuk UTS"))
        assertFalse(note.subtopics.contains("Izin bertanya pak"))

        val cards = ai.buildLocalFlashcards(1L, 10L, note, segments)
        assertTrue(cards.isNotEmpty())
        assertTrue(cards.any { it.frontQuestion.contains("Perikatan") })

        val prep = ai.buildLocalExamPrep(course, "UTS", listOf(note))
        assertTrue(prep.contains("Persiapan UTS"))
        assertTrue(prep.contains("Hukum Perdata"))
    }
}
