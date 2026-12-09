package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.LectureProcessingStatus
import com.example.ui.theme.LocalScholarColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun courseIconForKey(key: String): ImageVector = when (key) {
    "gavel" -> Icons.Filled.Gavel
    "science" -> Icons.Filled.Science
    "code" -> Icons.Filled.Code
    "calculate" -> Icons.Filled.Calculate
    "biotech" -> Icons.Filled.Biotech
    "account_balance" -> Icons.Filled.AccountBalance
    "psychology" -> Icons.Filled.Psychology
    else -> Icons.AutoMirrored.Filled.MenuBook
}

val AvailableCourseIcons = listOf(
    "book" to "Umum",
    "gavel" to "Hukum",
    "science" to "Sains",
    "code" to "Komputer",
    "calculate" to "Matematika",
    "biotech" to "Medis",
    "account_balance" to "Ekonomi",
    "psychology" to "Sosial"
)

fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

fun formatFileSize(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    }
}

fun formatIndonesianDate(epochMs: Long): String {
    return SimpleDateFormat("dd MMM yyyy • HH:mm", Locale("id", "ID")).format(Date(epochMs))
}

@Composable
fun ProcessingStatusBadge(status: String, modifier: Modifier = Modifier) {
    val scholar = LocalScholarColors.current
    val (label, containerColor, textColor) = when (status) {
        LectureProcessingStatus.RECORDING.name -> Triple(
            "Merekam",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        LectureProcessingStatus.PROCESSING.name -> Triple(
            "Memproses AI",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        LectureProcessingStatus.NEEDS_SPEAKER_SELECTION.name -> Triple(
            "Pilih Dosen",
            MaterialTheme.colorScheme.secondaryContainer,
            scholar.warningAmber
        )
        LectureProcessingStatus.COMPLETED.name -> Triple(
            "Selesai",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        LectureProcessingStatus.FAILED.name -> Triple(
            "Gagal",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        else -> Triple(
            "Tersimpan",
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun LiveAudioWaveform(
    amplitudes: List<Float>,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val activeColor = if (isActive) LocalScholarColors.current.recordingActive else MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        val barCount = 64
        val step = size.width / barCount
        val barWidth = (step * 0.56f).coerceAtLeast(3f)
        val centerY = size.height / 2f

        // Subtle center baseline
        drawLine(
            color = trackColor,
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = 2f
        )

        val padded = if (amplitudes.size >= barCount) {
            amplitudes.takeLast(barCount)
        } else {
            List(barCount - amplitudes.size) { 0.05f } + amplitudes
        }

        padded.forEachIndexed { idx, amp ->
            val h = (amp.coerceIn(0.05f, 1.0f) * size.height * 0.88f).coerceAtLeast(6f)
            val x = idx * step + (step - barWidth) / 2f
            drawRoundRect(
                color = activeColor.copy(alpha = if (idx >= barCount - amplitudes.size) 0.92f else 0.25f),
                topLeft = Offset(x, centerY - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun CourseColorDot(colorHex: Long, iconKey: String, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(colorHex).copy(alpha = 0.14f))
    ) {
        Icon(
            imageVector = courseIconForKey(iconKey),
            contentDescription = null,
            tint = Color(colorHex),
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
fun GeminiConsentDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
        title = { Text("Aktifkan Asisten AI Cloud (Gemini)?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Rekaman suara Anda TIDAK pernah diunggah ke cloud. Hanya teks transkrip atau ringkasan pilihan Anda yang dikirim ke Gemini melalui Firebase AI Logic saat Anda menekan tombol bantuan AI.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Anda dapat menonaktifkan fitur ini kapan saja di Pengaturan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("Setuju & Aktifkan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tetap Offline")
            }
        }
    )
}
