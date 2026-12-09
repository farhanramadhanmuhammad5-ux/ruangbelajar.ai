package com.example.ai.speech

import com.example.audio.WavFileUtils
import com.example.data.local.entity.AcademicDictionaryEntity
import com.example.data.local.entity.SpeakerProfileEntity
import com.example.data.local.entity.TranscriptSegmentEntity
import com.k2fsa.sherpa.onnx.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.sqrt

data class DiarizationResult(
    val speakers: List<SpeakerProfileEntity>,
    val segments: List<TranscriptSegmentEntity>,
    val recommendedLecturerSpeaker: SpeakerProfileEntity?
)

class SherpaOnnxSpeechEngine(
    private val modelManager: ModelDownloadManager
) {
    /**
     * Runs real Silero VAD + sherpa-onnx OfflineSpeakerDiarization + 3D-Speaker embedding extraction
     * in chunked windows so multi-hour lectures do not exhaust device RAM.
     */
    fun runSpeakerDiarization(
        audioFile: File,
        sessionId: Long,
        courseId: Long,
        savedCourseProfiles: List<SpeakerProfileEntity>,
        onProgress: (Int, String) -> Unit
    ): DiarizationResult {
        val segModelPath = modelManager.resolveSegmentationModelPath()
            ?: error("Model Pyannote Segmentation belum diunduh. Unduh melalui Manajer Model di Pengaturan.")
        val embModelPath = modelManager.resolveSpeakerEmbeddingModelPath()
            ?: error("Model 3D-Speaker Embedding belum diunduh. Unduh melalui Manajer Model di Pengaturan.")
        val vadModelPath = modelManager.resolveVadModelPath()

        val totalDurationMs = WavFileUtils.getWavDurationMs(audioFile)
        if (totalDurationMs < 500L) {
            error("Durasi rekaman terlalu singkat untuk dianalisis.")
        }

        onProgress(10, "Mendeteksi aktivitas suara (VAD)...")
        val speechWindowsMs = if (vadModelPath != null) {
            detectSpeechRegionsWithVad(audioFile, vadModelPath, totalDurationMs)
        } else {
            // If user skipped optional Silero VAD, segment into bounded 6-minute processing windows
            buildChunkWindows(totalDurationMs, windowMs = 360_000L)
        }

        if (speechWindowsMs.isEmpty()) {
            error("Tidak ditemukan aktivitas suara manusia pada rekaman ini.")
        }

        onProgress(25, "Menjalankan klasterisasi pembicara (sherpa-onnx)...")

        val diarConfig = OfflineSpeakerDiarizationConfig(
            segmentation = OfflineSpeakerSegmentationModelConfig(
                pyannote = OfflineSpeakerSegmentationPyannoteModelConfig(model = segModelPath),
                numThreads = 2,
                debug = false,
                provider = "cpu"
            ),
            embedding = SpeakerEmbeddingExtractorConfig(
                model = embModelPath,
                numThreads = 2,
                debug = false,
                provider = "cpu"
            ),
            clustering = FastClusteringConfig(
                numClusters = 0,
                threshold = 0.55f,
                computeConfidence = true
            ),
            minDurationOn = 0.4f,
            minDurationOff = 0.4f
        )

        val diarizer = OfflineSpeakerDiarization(null, diarConfig)
        val extractor = SpeakerEmbeddingExtractor(
            null,
            SpeakerEmbeddingExtractorConfig(model = embModelPath, numThreads = 2, debug = false, provider = "cpu")
        )

        data class RawClusteredSegment(
            val startMs: Long,
            val endMs: Long,
            val globalSpeakerKey: String,
            val confidence: Float,
            val rmsEnergy: Float
        )

        val globalSpeakerCentroids = mutableMapOf<String, FloatArray>()
        val globalSpeakerCounts = mutableMapOf<String, Int>()
        val rawSegments = mutableListOf<RawClusteredSegment>()

        try {
            // Merge nearby VAD speech windows into ~4-minute bounded chunks for low memory footprint
            val batchWindows = mergeIntoBoundedBatches(speechWindowsMs, maxBatchMs = 240_000L)
            batchWindows.forEachIndexed { batchIdx, (batchStartMs, batchEndMs) ->
                val pct = 25 + ((batchIdx + 1) * 45) / batchWindows.size.coerceAtLeast(1)
                onProgress(pct, "Menganalisis pembicara bagian ${batchIdx + 1}/${batchWindows.size}...")

                val samples = WavFileUtils.readFloatWindow(audioFile, batchStartMs, batchEndMs)
                if (samples.size < WavFileUtils.SAMPLE_RATE / 2) return@forEachIndexed

                val chunkSegs = diarizer.process(samples)
                // Compute per-local-speaker embedding in this batch so speaker IDs align across batches
                val localToGlobal = mutableMapOf<Int, String>()
                val groupedByLocal = chunkSegs.groupBy { it.speaker }

                groupedByLocal.forEach { (localSpk, segs) ->
                    val bestSeg = segs.maxByOrNull { it.end - it.start }
                    val emb = if (bestSeg != null) {
                        val sIdx = (bestSeg.start * WavFileUtils.SAMPLE_RATE).toInt().coerceIn(0, samples.size)
                        val eIdx = (bestSeg.end * WavFileUtils.SAMPLE_RATE).toInt().coerceIn(sIdx, samples.size)
                        if (eIdx - sIdx > WavFileUtils.SAMPLE_RATE / 2) {
                            extractEmbedding(extractor, samples.copyOfRange(sIdx, eIdx))
                        } else null
                    } else null

                    val matchedKey = if (emb != null) {
                        findBestMatchingSpeakerKey(emb, globalSpeakerCentroids, threshold = 0.65f)
                    } else null

                    val globalKey = matchedKey ?: "SPK_${globalSpeakerCentroids.size + 1}".also { newKey ->
                        if (emb != null) {
                            globalSpeakerCentroids[newKey] = emb
                            globalSpeakerCounts[newKey] = 1
                        }
                    }

                    if (matchedKey != null && emb != null) {
                        val prevCount = globalSpeakerCounts[matchedKey] ?: 1
                        val prevCentroid = globalSpeakerCentroids[matchedKey]!!
                        globalSpeakerCentroids[matchedKey] = runningAverageNormalized(prevCentroid, emb, prevCount)
                        globalSpeakerCounts[matchedKey] = prevCount + 1
                    }
                    localToGlobal[localSpk] = globalKey
                }

                chunkSegs.forEach { seg ->
                    val absStart = batchStartMs + (seg.start * 1000f).toLong()
                    val absEnd = batchStartMs + (seg.end * 1000f).toLong()
                    val sIdx = (seg.start * WavFileUtils.SAMPLE_RATE).toInt().coerceIn(0, samples.size)
                    val eIdx = (seg.end * WavFileUtils.SAMPLE_RATE).toInt().coerceIn(sIdx, samples.size)
                    val rms = if (eIdx > sIdx) {
                        WavFileUtils.computeRmsEnergy(samples.copyOfRange(sIdx, eIdx))
                    } else 0f

                    rawSegments += RawClusteredSegment(
                        startMs = absStart,
                        endMs = absEnd.coerceAtLeast(absStart + 200L),
                        globalSpeakerKey = localToGlobal[seg.speaker] ?: "SPK_1",
                        confidence = seg.confidence.coerceIn(0.1f, 1.0f),
                        rmsEnergy = rms
                    )
                }
            }
        } finally {
            diarizer.release()
            extractor.release()
        }

        onProgress(80, "Menghitung kandidat suara dosen dari multi-sinyal...")

        val sortedRaw = rawSegments.sortedBy { it.startMs }
        // Detect overlapping speech segments
        val overlapFlags = BooleanArray(sortedRaw.size)
        for (i in sortedRaw.indices) {
            for (j in i + 1 until sortedRaw.size) {
                if (sortedRaw[j].startMs >= sortedRaw[i].endMs) break
                if (sortedRaw[j].globalSpeakerKey != sortedRaw[i].globalSpeakerKey) {
                    overlapFlags[i] = true
                    overlapFlags[j] = true
                }
            }
        }

        val totalSpeechDuration = sortedRaw.sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) }.coerceAtLeast(1L)
        val maxAvgRms = sortedRaw.groupBy { it.globalSpeakerKey }
            .values
            .maxOfOrNull { list -> list.map { it.rmsEnergy }.average().toFloat() }
            ?.coerceAtLeast(0.001f) ?: 0.001f

        val speakerProfiles = sortedRaw.groupBy { it.globalSpeakerKey }
            .entries
            .mapIndexed { idx, (key, segs) ->
                val durMs = segs.sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) }
                val turns = segs.size
                val longestMonologue = segs.maxOfOrNull { it.endMs - it.startMs } ?: 0L
                val durationShare = (durMs.toFloat() / totalSpeechDuration.toFloat()).coerceIn(0f, 1f)
                val consistency = ((longestMonologue.toFloat() / 20_000f).coerceIn(0f, 1f) * 0.6f +
                    (turns.toFloat() / sortedRaw.size.coerceAtLeast(1)).coerceIn(0f, 1f) * 0.4f).coerceIn(0f, 1f)
                val avgRms = segs.map { it.rmsEnergy }.average().toFloat()
                val normalizedRms = (avgRms / maxAvgRms).coerceIn(0f, 1f)

                val centroid = globalSpeakerCentroids[key]
                var savedProfileBonus = 0f
                var matchedSavedName: String? = null
                if (centroid != null && savedCourseProfiles.isNotEmpty()) {
                    savedCourseProfiles.forEach { saved ->
                        val savedVec = parseEmbeddingJson(saved.embeddingJson)
                        if (savedVec != null) {
                            val sim = cosineSimilarity(centroid, savedVec)
                            if (sim > 0.72f && sim * 0.25f > savedProfileBonus) {
                                savedProfileBonus = sim * 0.25f
                                matchedSavedName = saved.displayName
                            }
                        }
                    }
                }

                // Multi-signal ranking: duration (45%) + consistency (35%) + low-overlap + saved profile + secondary loudness (10%)
                val rankScore = (durationShare * 0.45f) +
                    (consistency * 0.35f) +
                    (normalizedRms * 0.10f) +
                    savedProfileBonus

                val sampleSeg = segs.filter { (it.endMs - it.startMs) >= 1500L }.maxByOrNull { it.endMs - it.startMs }
                    ?: segs.maxByOrNull { it.endMs - it.startMs }

                val labelNumber = idx + 1
                SpeakerProfileEntity(
                    courseId = courseId,
                    sessionId = sessionId,
                    clusterLabel = key,
                    displayName = matchedSavedName ?: "Pembicara $labelNumber",
                    embeddingJson = centroid?.let { Json.encodeToString(it.toList()) } ?: "[]",
                    isLecturer = false,
                    speakingDurationMs = durMs,
                    turnCount = turns,
                    consistencyScore = consistency,
                    avgRmsEnergy = avgRms,
                    rankScore = rankScore,
                    sampleStartMs = sampleSeg?.startMs ?: 0L,
                    sampleEndMs = (sampleSeg?.endMs ?: 3000L).coerceAtMost((sampleSeg?.startMs ?: 0L) + 6000L)
                )
            }
            .sortedByDescending { it.rankScore }

        val topLecturer = speakerProfiles.firstOrNull()
        val transcriptSegments = sortedRaw.mapIndexed { idx, raw ->
            val spk = speakerProfiles.firstOrNull { it.clusterLabel == raw.globalSpeakerKey }
            val isOverlap = overlapFlags[idx]
            val isLikelyLecturer = (spk?.clusterLabel == topLecturer?.clusterLabel) && !isOverlap
            val conf = if (isOverlap) (raw.confidence * 0.55f).coerceAtMost(0.55f) else raw.confidence

            TranscriptSegmentEntity(
                sessionId = sessionId,
                speakerProfileId = null, // Bound after DB insert
                speakerClusterLabel = spk?.displayName ?: raw.globalSpeakerKey,
                startMs = raw.startMs,
                endMs = raw.endMs,
                text = "",
                rawText = "",
                confidence = conf,
                isOverlapping = isOverlap,
                isLecturerSegment = isLikelyLecturer,
                orderIndex = idx
            )
        }

        onProgress(100, "Pemisahan pembicara selesai.")
        return DiarizationResult(
            speakers = speakerProfiles,
            segments = transcriptSegments,
            recommendedLecturerSpeaker = topLecturer
        )
    }

    /**
     * Transcribes only the selected lecturer segments (plus optionally marks ambiguous ones)
     * in chunked <=28s windows using sherpa-onnx OfflineRecognizer with Whisper multilingual Indonesian.
     */
    fun transcribeLecturerSegments(
        audioFile: File,
        whisperTierId: String,
        segments: List<TranscriptSegmentEntity>,
        selectedSpeaker: SpeakerProfileEntity,
        dictionaryEntries: List<AcademicDictionaryEntity>,
        onSegmentTranscribed: (TranscriptSegmentEntity) -> Unit,
        onProgress: (Int, String) -> Unit
    ): List<TranscriptSegmentEntity> {
        val whisperFiles = modelManager.resolveWhisperFiles(whisperTierId)
            ?: error("Model Whisper Bahasa Indonesia belum diunduh. Unduh melalui Manajer Model di Pengaturan.")

        onProgress(5, "Memuat model Whisper (${whisperTierId})...")

        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = WavFileUtils.SAMPLE_RATE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = whisperFiles.encoder,
                    decoder = whisperFiles.decoder,
                    language = "id",
                    task = "transcribe"
                ),
                tokens = whisperFiles.tokens,
                numThreads = 2,
                debug = false,
                provider = "cpu",
                modelType = "whisper"
            ),
            decodingMethod = "greedy_search"
        )

        val recognizer = OfflineRecognizer(null, config)
        val resultSegments = mutableListOf<TranscriptSegmentEntity>()

        try {
            val lecturerTargets = segments.filter {
                !it.isOverlapping && (it.speakerProfileId == selectedSpeaker.id || it.speakerClusterLabel == selectedSpeaker.displayName)
            }
            val totalTargets = lecturerTargets.size.coerceAtLeast(1)
            var completed = 0

            segments.forEach { seg ->
                val isTargetLecturer = !seg.isOverlapping &&
                    (seg.speakerProfileId == selectedSpeaker.id || seg.speakerClusterLabel == selectedSpeaker.displayName)

                if (!isTargetLecturer) {
                    val skippedSeg = seg.copy(
                        isLecturerSegment = false,
                        text = if (seg.isOverlapping) "[Ucapan tumpang-tindih — perlu tinjauan]" else "[Pembicara lain: ${seg.speakerClusterLabel}]"
                    )
                    resultSegments += skippedSeg
                    onSegmentTranscribed(skippedSeg)
                    return@forEach
                }

                // Chunk segments longer than 28 seconds to respect Whisper's 30s frame window
                val subTextParts = mutableListOf<String>()
                var cursorStart = seg.startMs
                while (cursorStart < seg.endMs) {
                    val cursorEnd = minOf(cursorStart + 28_000L, seg.endMs)
                    if (cursorEnd - cursorStart >= 350L) {
                        val pcm = WavFileUtils.readFloatWindow(audioFile, cursorStart, cursorEnd)
                        if (pcm.isNotEmpty()) {
                            val stream = recognizer.createStream()
                            try {
                                stream.acceptWaveform(pcm, WavFileUtils.SAMPLE_RATE)
                                recognizer.decode(stream)
                                val decoded = recognizer.getResult(stream).text.trim()
                                if (decoded.isNotBlank()) {
                                    subTextParts += decoded
                                }
                            } finally {
                                stream.release()
                            }
                        }
                    }
                    cursorStart = cursorEnd
                }

                val rawText = subTextParts.joinToString(" ").trim()
                val normalized = applyDictionaryAndPunctuation(rawText, dictionaryEntries)
                val updatedSeg = seg.copy(
                    isLecturerSegment = true,
                    rawText = rawText,
                    text = normalized.ifBlank { "[Tidak terdengar jelas]" },
                    confidence = if (normalized.isBlank()) 0.35f else seg.confidence
                )
                resultSegments += updatedSeg
                onSegmentTranscribed(updatedSeg)

                completed++
                val pct = 10 + (completed * 88) / totalTargets
                onProgress(pct.coerceIn(10, 98), "Mentranskrip segmen dosen $completed/$totalTargets...")
            }
        } finally {
            recognizer.release()
        }

        onProgress(100, "Transkripsi dosen selesai.")
        return resultSegments
    }

    private fun detectSpeechRegionsWithVad(
        audioFile: File,
        vadModelPath: String,
        totalDurationMs: Long
    ): List<Pair<Long, Long>> {
        val vadConfig = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = vadModelPath,
                threshold = 0.45f,
                minSilenceDuration = 0.6f,
                minSpeechDuration = 0.3f,
                windowSize = 512,
                maxSpeechDuration = 30.0f
            ),
            sampleRate = WavFileUtils.SAMPLE_RATE,
            numThreads = 1,
            provider = "cpu",
            debug = false
        )
        val vad = Vad(null, vadConfig)
        val regions = mutableListOf<Pair<Long, Long>>()
        try {
            val stepMs = 30_000L
            var cursor = 0L
            var tail = FloatArray(0)
            val frameSize = 512
            while (cursor < totalDurationMs) {
                val end = minOf(cursor + stepMs, totalDurationMs)
                val chunk = WavFileUtils.readFloatWindow(audioFile, cursor, end)
                if (chunk.isNotEmpty()) {
                    val combined = if (tail.isEmpty()) chunk else FloatArray(tail.size + chunk.size).also {
                        System.arraycopy(tail, 0, it, 0, tail.size)
                        System.arraycopy(chunk, 0, it, tail.size, chunk.size)
                    }
                    var offset = 0
                    while (offset + frameSize <= combined.size) {
                        vad.acceptWaveform(combined.copyOfRange(offset, offset + frameSize))
                        offset += frameSize
                    }
                    tail = if (offset < combined.size) combined.copyOfRange(offset, combined.size) else FloatArray(0)

                    while (!vad.empty()) {
                        val speechSeg = vad.front()
                        vad.pop()
                        val startMs = (speechSeg.start.toLong() * 1000L) / WavFileUtils.SAMPLE_RATE
                        val segDurMs = (speechSeg.samples.size.toLong() * 1000L) / WavFileUtils.SAMPLE_RATE
                        regions += startMs to (startMs + segDurMs)
                    }
                }
                cursor = end
            }
            vad.flush()
            while (!vad.empty()) {
                val speechSeg = vad.front()
                vad.pop()
                val startMs = (speechSeg.start * 1000L) / WavFileUtils.SAMPLE_RATE
                val segDurMs = (speechSeg.samples.size * 1000L) / WavFileUtils.SAMPLE_RATE
                regions += startMs to (startMs + segDurMs)
            }
        } finally {
            vad.release()
        }
        return regions
    }

    private fun buildChunkWindows(totalDurationMs: Long, windowMs: Long): List<Pair<Long, Long>> {
        val list = mutableListOf<Pair<Long, Long>>()
        var cursor = 0L
        while (cursor < totalDurationMs) {
            val end = minOf(cursor + windowMs, totalDurationMs)
            list += cursor to end
            cursor = end
        }
        return list
    }

    private fun mergeIntoBoundedBatches(
        regions: List<Pair<Long, Long>>,
        maxBatchMs: Long
    ): List<Pair<Long, Long>> {
        if (regions.isEmpty()) return emptyList()
        val batches = mutableListOf<Pair<Long, Long>>()
        var curStart = regions.first().first
        var curEnd = regions.first().second
        for (i in 1 until regions.size) {
            val next = regions[i]
            if (next.second - curStart <= maxBatchMs) {
                curEnd = maxOf(curEnd, next.second)
            } else {
                batches += curStart to curEnd
                curStart = next.first
                curEnd = next.second
            }
        }
        batches += curStart to curEnd
        return batches
    }

    private fun extractEmbedding(extractor: SpeakerEmbeddingExtractor, samples: FloatArray): FloatArray? {
        val stream = extractor.createStream()
        return try {
            stream.acceptWaveform(samples, WavFileUtils.SAMPLE_RATE)
            stream.inputFinished()
            if (extractor.isReady(stream)) extractor.compute(stream) else null
        } finally {
            stream.release()
        }
    }

    private fun findBestMatchingSpeakerKey(
        embedding: FloatArray,
        centroids: Map<String, FloatArray>,
        threshold: Float
    ): String? {
        var bestKey: String? = null
        var bestSim = threshold
        centroids.forEach { (key, centroid) ->
            val sim = cosineSimilarity(embedding, centroid)
            if (sim >= bestSim) {
                bestSim = sim
                bestKey = key
            }
        }
        return bestKey
    }

    private fun runningAverageNormalized(prev: FloatArray, next: FloatArray, count: Int): FloatArray {
        val size = minOf(prev.size, next.size)
        val out = FloatArray(size)
        var norm = 0.0
        for (i in 0 until size) {
            out[i] = (prev[i] * count + next[i]) / (count + 1)
            norm += out[i] * out[i]
        }
        val denom = sqrt(norm).toFloat().coerceAtLeast(1e-6f)
        for (i in 0 until size) out[i] /= denom
        return out
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        val size = minOf(a.size, b.size)
        if (size == 0) return 0f
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in 0 until size) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom <= 1e-8) 0f else (dot / denom).toFloat()
    }

    private fun parseEmbeddingJson(json: String): FloatArray? {
        if (json.isBlank() || json == "[]") return null
        return runCatching {
            Json.decodeFromString<List<Float>>(json).toFloatArray()
        }.getOrNull()
    }

    private fun applyDictionaryAndPunctuation(
        text: String,
        dictionary: List<AcademicDictionaryEntity>
    ): String {
        if (text.isBlank()) return ""
        var result = text.trim()
        dictionary.forEach { entry ->
            if (entry.term.isNotBlank()) {
                val pattern = Regex("\\b${Regex.escape(entry.term)}\\b", RegexOption.IGNORE_CASE)
                result = pattern.replace(result, entry.term)
            }
        }
        if (result.isNotEmpty()) {
            result = result.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            if (result.last() !in setOf('.', '!', '?')) {
                result += "."
            }
        }
        return result
    }
}
