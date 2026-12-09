package com.example.ai.speech

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

enum class ModelCategory {
    VAD,
    DIARIZATION_SEGMENTATION,
    SPEAKER_EMBEDDING,
    ASR_WHISPER
}

data class SpeechModelSpec(
    val id: String,
    val displayName: String,
    val category: ModelCategory,
    val description: String,
    val downloadUrl: String,
    val estimatedSizeMb: Int,
    val minRamGb: Double,
    val isArchiveTarBz2: Boolean,
    val folderName: String
)

data class ModelDownloadProgress(
    val modelId: String,
    val isDownloading: Boolean = false,
    val progressPercent: Int = 0,
    val statusText: String = "",
    val error: String? = null
)

data class DeviceResourceStatus(
    val totalRamGb: Double,
    val availableStorageMb: Long
)

class ModelDownloadManager(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val modelsRoot: File by lazy {
        File(context.filesDir, "models").apply { mkdirs() }
    }

    private val _downloadStates = MutableStateFlow<Map<String, ModelDownloadProgress>>(emptyMap())
    val downloadStates: StateFlow<Map<String, ModelDownloadProgress>> = _downloadStates.asStateFlow()

    val catalog: List<SpeechModelSpec> = listOf(
        SpeechModelSpec(
            id = "silero_vad",
            displayName = "Silero VAD (Deteksi Aktivitas Suara)",
            category = ModelCategory.VAD,
            description = "Mendeteksi segmen ucapan dan membuang jeda hening sebelum pemisahan pembicara.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
            estimatedSizeMb = 2,
            minRamGb = 1.0,
            isArchiveTarBz2 = false,
            folderName = "silero_vad"
        ),
        SpeechModelSpec(
            id = "pyannote_seg",
            displayName = "Pyannote Segmentation 3.0",
            category = ModelCategory.DIARIZATION_SEGMENTATION,
            description = "Menentukan batas pergantian pembicara dan ucapan tumpang-tindih di ruang kelas.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-segmentation-models/sherpa-onnx-pyannote-segmentation-3-0.tar.bz2",
            estimatedSizeMb = 6,
            minRamGb = 1.5,
            isArchiveTarBz2 = true,
            folderName = "pyannote_seg"
        ),
        SpeechModelSpec(
            id = "speaker_emb",
            displayName = "3D-Speaker Cam++ Embedding",
            category = ModelCategory.SPEAKER_EMBEDDING,
            description = "Mengekstrak ciri vektor suara unik dosen dan mahasiswa untuk klasterisasi pembicara.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx",
            estimatedSizeMb = 28,
            minRamGb = 1.5,
            isArchiveTarBz2 = false,
            folderName = "speaker_emb"
        ),
        SpeechModelSpec(
            id = "whisper-tiny",
            displayName = "Whisper Tiny Multibahasa (Indonesia)",
            category = ModelCategory.ASR_WHISPER,
            description = "Model transkripsi ringan & cepat (~115 MB). Cocok untuk perangkat RAM terbatas.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.tar.bz2",
            estimatedSizeMb = 115,
            minRamGb = 2.0,
            isArchiveTarBz2 = true,
            folderName = "whisper-tiny"
        ),
        SpeechModelSpec(
            id = "whisper-base",
            displayName = "Whisper Base Multibahasa (Rekomendasi)",
            category = ModelCategory.ASR_WHISPER,
            description = "Keseimbangan terbaik kecepatan dan akurasi Bahasa Indonesia & istilah akademik (~210 MB).",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.tar.bz2",
            estimatedSizeMb = 210,
            minRamGb = 3.0,
            isArchiveTarBz2 = true,
            folderName = "whisper-base"
        ),
        SpeechModelSpec(
            id = "whisper-small",
            displayName = "Whisper Small Multibahasa (Akurasi Tinggi)",
            category = ModelCategory.ASR_WHISPER,
            description = "Akurasi tinggi untuk istilah hukum, medis, & bilingual (~490 MB). Butuh RAM ≥ 4 GB.",
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.tar.bz2",
            estimatedSizeMb = 490,
            minRamGb = 4.0,
            isArchiveTarBz2 = true,
            folderName = "whisper-small"
        )
    )

    fun getDeviceResourceStatus(): DeviceResourceStatus {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val stat = StatFs(modelsRoot.absolutePath)
        val availMb = stat.availableBytes / (1024L * 1024L)
        return DeviceResourceStatus(totalRamGb = totalRamGb, availableStorageMb = availMb)
    }

    fun isModelInstalled(modelId: String): Boolean {
        val spec = catalog.firstOrNull { it.id == modelId } ?: return false
        val dir = File(modelsRoot, spec.folderName)
        if (!dir.exists()) return false
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        return when (spec.category) {
            ModelCategory.VAD,
            ModelCategory.DIARIZATION_SEGMENTATION,
            ModelCategory.SPEAKER_EMBEDDING -> files.any { it.name.endsWith(".onnx") && it.length() > 100_000 }
            ModelCategory.ASR_WHISPER -> {
                val hasEncoder = files.any { it.name.contains("encoder") && it.name.endsWith(".onnx") }
                val hasDecoder = files.any { it.name.contains("decoder") && it.name.endsWith(".onnx") }
                val hasTokens = files.any { it.name.contains("tokens") && it.name.endsWith(".txt") }
                hasEncoder && hasDecoder && hasTokens
            }
        }
    }

    fun getInstalledSizeMb(modelId: String): Long {
        val spec = catalog.firstOrNull { it.id == modelId } ?: return 0L
        val dir = File(modelsRoot, spec.folderName)
        if (!dir.exists()) return 0L
        val bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return bytes / (1024L * 1024L)
    }

    fun resolveVadModelPath(): String? = findSingleOnnx("silero_vad")
    fun resolveSegmentationModelPath(): String? = findSingleOnnx("pyannote_seg")
    fun resolveSpeakerEmbeddingModelPath(): String? = findSingleOnnx("speaker_emb")

    data class WhisperModelFiles(val encoder: String, val decoder: String, val tokens: String)

    fun resolveWhisperFiles(preferredTierId: String): WhisperModelFiles? {
        val candidates = listOf(preferredTierId, "whisper-base", "whisper-tiny", "whisper-small").distinct()
        for (id in candidates) {
            val dir = File(modelsRoot, id)
            if (!dir.exists()) continue
            val files = dir.walkTopDown().filter { it.isFile }.toList()
            val encoder = files.firstOrNull { it.name.contains("encoder") && it.name.endsWith(".int8.onnx") }
                ?: files.firstOrNull { it.name.contains("encoder") && it.name.endsWith(".onnx") }
            val decoder = files.firstOrNull { it.name.contains("decoder") && it.name.endsWith(".int8.onnx") }
                ?: files.firstOrNull { it.name.contains("decoder") && it.name.endsWith(".onnx") }
            val tokens = files.firstOrNull { it.name.contains("tokens") && it.name.endsWith(".txt") }
            if (encoder != null && decoder != null && tokens != null) {
                return WhisperModelFiles(encoder.absolutePath, decoder.absolutePath, tokens.absolutePath)
            }
        }
        return null
    }

    private fun findSingleOnnx(folderName: String): String? {
        val dir = File(modelsRoot, folderName)
        if (!dir.exists()) return null
        return dir.walkTopDown()
            .firstOrNull { it.isFile && it.name.endsWith(".onnx") && it.length() > 100_000 }
            ?.absolutePath
    }

    suspend fun downloadModel(modelId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val spec = catalog.firstOrNull { it.id == modelId }
            ?: return@withContext Result.failure(IllegalArgumentException("Model tidak dikenal: $modelId"))

        val resources = getDeviceResourceStatus()
        if (resources.availableStorageMb < spec.estimatedSizeMb * 2L) {
            val msg = "Ruang penyimpanan tidak mencukupi (butuh ±${spec.estimatedSizeMb * 2} MB kosong untuk ekstrak)."
            updateState(modelId, ModelDownloadProgress(modelId, false, 0, "", msg))
            return@withContext Result.failure(IllegalStateException(msg))
        }

        val targetDir = File(modelsRoot, spec.folderName).apply { mkdirs() }
        val tempFile = File(context.cacheDir, "${spec.id}.download")

        try {
            updateState(modelId, ModelDownloadProgress(modelId, true, 0, "Menghubungkan ke server rilis..."))
            val request = Request.Builder().url(spec.downloadUrl).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Gagal mengunduh model (HTTP ${response.code})")
                }
                val body = response.body ?: throw IllegalStateException("Respons unduhan kosong.")
                val totalBytes = body.contentLength()
                var downloaded = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            downloaded += read
                            val pct = if (totalBytes > 0) {
                                ((downloaded * 85L) / totalBytes).toInt().coerceIn(0, 85)
                            } else {
                                40
                            }
                            updateState(
                                modelId,
                                ModelDownloadProgress(
                                    modelId,
                                    true,
                                    pct,
                                    "Mengunduh ${downloaded / (1024 * 1024)} MB..."
                                )
                            )
                        }
                    }
                }
            }

            if (spec.isArchiveTarBz2) {
                updateState(modelId, ModelDownloadProgress(modelId, true, 90, "Mengekstrak arsip model..."))
                targetDir.deleteRecursively()
                targetDir.mkdirs()
                extractTarBz2(tempFile, targetDir)
            } else {
                val fileName = spec.downloadUrl.substringAfterLast('/')
                val dest = File(targetDir, fileName)
                tempFile.copyTo(dest, overwrite = true)
            }

            tempFile.delete()
            updateState(modelId, ModelDownloadProgress(modelId, false, 100, "Terpasang siap pakai"))
            Result.success(Unit)
        } catch (e: Exception) {
            tempFile.delete()
            val msg = e.localizedMessage ?: "Gagal mengunduh model."
            updateState(modelId, ModelDownloadProgress(modelId, false, 0, "", msg))
            Result.failure(e)
        }
    }

    fun deleteModel(modelId: String) {
        val spec = catalog.firstOrNull { it.id == modelId } ?: return
        File(modelsRoot, spec.folderName).deleteRecursively()
        updateState(modelId, ModelDownloadProgress(modelId, false, 0, "Dihapus"))
    }

    private fun extractTarBz2(archiveFile: File, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                BZip2CompressorInputStream(bis).use { bzIn ->
                    TarArchiveInputStream(bzIn).use { tarIn ->
                        var entry = tarIn.nextEntry
                        while (entry != null) {
                            val outFile = File(destDir, entry.name)
                            if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                                throw SecurityException("Entri arsip tidak valid: ${entry.name}")
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { out ->
                                    tarIn.copyTo(out, bufferSize = 16 * 1024)
                                }
                            }
                            entry = tarIn.nextEntry
                        }
                    }
                }
            }
        }
    }

    private fun updateState(modelId: String, progress: ModelDownloadProgress) {
        _downloadStates.value = _downloadStates.value.toMutableMap().apply {
            put(modelId, progress)
        }
    }
}
