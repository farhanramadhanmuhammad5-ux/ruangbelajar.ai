package com.example.audio

import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

object WavFileUtils {
    const val SAMPLE_RATE = 16000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    const val HEADER_SIZE = 44

    fun writeWavHeader(raf: RandomAccessFile, totalAudioLen: Long, sampleRate: Int = SAMPLE_RATE) {
        val totalDataLen = totalAudioLen + 36
        val byteRate = sampleRate * CHANNELS * BITS_PER_SAMPLE / 8L
        val blockAlign = (CHANNELS * BITS_PER_SAMPLE / 8).toShort()

        val header = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(totalDataLen.toInt())
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM chunk size
        header.putShort(1.toShort()) // PCM format
        header.putShort(CHANNELS.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate.toInt())
        header.putShort(blockAlign)
        header.putShort(BITS_PER_SAMPLE.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(totalAudioLen.toInt())

        raf.seek(0)
        raf.write(header.array())
    }

    fun finalizeOrRecoverWavFile(file: File): Long {
        if (!file.exists() || file.length() <= HEADER_SIZE) return 0L
        val audioBytes = file.length() - HEADER_SIZE
        RandomAccessFile(file, "rw").use { raf ->
            writeWavHeader(raf, audioBytes)
        }
        val bytesPerSecond = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
        return (audioBytes * 1000L) / bytesPerSecond
    }

    fun getWavDurationMs(file: File): Long {
        if (!file.exists() || file.length() <= HEADER_SIZE) return 0L
        val audioBytes = file.length() - HEADER_SIZE
        val bytesPerSecond = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
        return (audioBytes * 1000L) / bytesPerSecond
    }

    /**
     * Reads a chunked window of 16kHz mono float samples [-1f, 1f] from [startMs] to [endMs]
     * without loading the entire lecture audio file into memory.
     */
    fun readFloatWindow(file: File, startMs: Long, endMs: Long): FloatArray {
        if (!file.exists() || file.length() <= HEADER_SIZE) return FloatArray(0)
        val bytesPerSample = BITS_PER_SAMPLE / 8
        val startSample = ((startMs * SAMPLE_RATE) / 1000L).coerceAtLeast(0L)
        val endSample = ((endMs * SAMPLE_RATE) / 1000L).coerceAtLeast(startSample)
        val startByte = HEADER_SIZE + startSample * bytesPerSample
        val maxAudioBytes = file.length() - HEADER_SIZE
        if (startSample * bytesPerSample >= maxAudioBytes) return FloatArray(0)

        val requestedBytes = ((endSample - startSample) * bytesPerSample)
            .coerceAtMost(file.length() - startByte)
            .coerceAtLeast(0L)
            .toInt()
        if (requestedBytes <= 1) return FloatArray(0)

        val buffer = ByteArray(requestedBytes)
        FileInputStream(file).use { fis ->
            var skipped = 0L
            while (skipped < startByte) {
                val s = fis.skip(startByte - skipped)
                if (s <= 0) break
                skipped += s
            }
            var totalRead = 0
            while (totalRead < requestedBytes) {
                val read = fis.read(buffer, totalRead, requestedBytes - totalRead)
                if (read <= 0) break
                totalRead += read
            }
            val sampleCount = totalRead / 2
            val floats = FloatArray(sampleCount)
            val bb = ByteBuffer.wrap(buffer, 0, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until sampleCount) {
                floats[i] = bb.short / 32768.0f
            }
            return floats
        }
    }

    fun computeRmsEnergy(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSq = 0.0
        for (s in samples) {
            sumSq += s * s
        }
        return kotlin.math.sqrt(sumSq / samples.size).toFloat()
    }
}
