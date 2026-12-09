package com.example.data.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.util.UUID
import java.util.zip.ZipInputStream

data class ImportedDocumentResult(
    val fileName: String,
    val formatLabel: String,
    val mimeType: String,
    val filePath: String,
    val sizeBytes: Long,
    val extractedText: String
)

class DocumentStorageManager(private val context: Context) {

    val recordingsDir: File by lazy {
        File(context.filesDir, "recordings").apply { mkdirs() }
    }

    val attachmentsDir: File by lazy {
        File(context.filesDir, "attachments").apply { mkdirs() }
    }

    val exportsDir: File by lazy {
        File(context.filesDir, "exports").apply { mkdirs() }
    }

    val modelsDir: File by lazy {
        File(context.filesDir, "models").apply { mkdirs() }
    }

    suspend fun importFromSafUri(uri: Uri): ImportedDocumentResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = "dokumen_${System.currentTimeMillis()}"
        var reportedSize = -1L

        resolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    reportedSize = cursor.getLong(sizeIdx)
                }
            }
        }

        val mimeType = resolver.getType(uri) ?: inferMimeType(displayName)
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val formatLabel = when {
            ext.isNotBlank() -> ext.uppercase()
            mimeType.contains("pdf") -> "PDF"
            mimeType.startsWith("image/") -> "GAMBAR"
            mimeType.startsWith("audio/") -> "AUDIO"
            else -> "BERKAS"
        }

        val safeBase = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destFile = File(attachmentsDir, "${UUID.randomUUID().toString().take(8)}_$safeBase")

        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, bufferSize = 16 * 1024)
            }
        } ?: error("Tidak dapat membuka berkas yang dipilih.")

        val actualSize = if (destFile.exists()) destFile.length() else maxOf(0L, reportedSize)
        val extracted = extractTextSafely(destFile, ext, mimeType)

        ImportedDocumentResult(
            fileName = displayName,
            formatLabel = formatLabel,
            mimeType = mimeType,
            filePath = destFile.absolutePath,
            sizeBytes = actualSize,
            extractedText = extracted
        )
    }

    fun deleteStoredFile(path: String) {
        runCatching {
            val file = File(path)
            if (file.exists()) file.delete()
        }
    }

    fun openInExternalApp(filePath: String, mimeType: String): Boolean {
        val file = File(filePath)
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, "Buka dengan aplikasi").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        }.getOrDefault(false)
    }

    fun shareFile(file: File, mimeType: String, chooserTitle: String): Boolean {
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        }.getOrDefault(false)
    }

    private fun inferMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun extractTextSafely(file: File, ext: String, mimeType: String): String {
        return runCatching {
            when {
                ext in setOf("txt", "md", "csv", "json") || mimeType.startsWith("text/") -> {
                    file.readText(Charsets.UTF_8).take(120_000)
                }
                ext == "docx" -> extractXmlTextFromZip(file) { entryName ->
                    entryName == "word/document.xml" || entryName.startsWith("word/header") || entryName.startsWith("word/footer")
                }
                ext == "pptx" -> extractXmlTextFromZip(file) { entryName ->
                    entryName.startsWith("ppt/slides/slide") && entryName.endsWith(".xml")
                }
                ext == "xlsx" -> extractXmlTextFromZip(file) { entryName ->
                    entryName == "xl/sharedStrings.xml"
                }
                ext == "pdf" -> extractBasicPdfStrings(file)
                else -> ""
            }
        }.getOrDefault("")
    }

    private fun extractXmlTextFromZip(file: File, entryPredicate: (String) -> Boolean): String {
        val sb = StringBuilder()
        val factory = XmlPullParserFactory.newInstance()
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entryPredicate(entry.name)) {
                    val xmlText = zip.readBytes().toString(Charsets.UTF_8)
                    val parser = factory.newPullParser()
                    parser.setInput(StringReader(xmlText))
                    var event = parser.eventType
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.TEXT) {
                            val chunk = parser.text?.trim()
                            if (!chunk.isNullOrEmpty()) {
                                sb.append(chunk).append(' ')
                            }
                        } else if (event == XmlPullParser.END_TAG && (parser.name == "p" || parser.name == "si")) {
                            sb.append('\n')
                        }
                        event = parser.next()
                    }
                    if (sb.length > 100_000) break
                }
                entry = zip.nextEntry
            }
        }
        return sb.toString().trim().take(120_000)
    }

    private fun extractBasicPdfStrings(file: File): String {
        // Lightweight pure-Kotlin extraction of uncompressed parenthesized PDF literal text strings
        // without pulling a 20MB PDFBox dependency.
        val bytes = file.readBytes()
        if (bytes.size > 8 * 1024 * 1024) return ""
        val raw = String(bytes, Charsets.ISO_8859_1)
        val regex = Regex("\\(([\\x20-\\x7E\\u00A0-\\u00FF]{4,})\\)")
        val matches = regex.findAll(raw)
            .map { it.groupValues[1].trim() }
            .filter { it.any(Char::isLetter) && !it.startsWith("PDF") }
            .take(1500)
            .toList()
        return matches.joinToString(" ").take(80_000)
    }
}
