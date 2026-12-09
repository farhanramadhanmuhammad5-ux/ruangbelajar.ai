package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.dao.CourseSummaryTuple
import com.example.data.local.entity.AttachmentEntity
import com.example.data.local.entity.LectureSessionEntity
import com.example.data.local.entity.ProcessingJobEntity
import com.example.service.RecordingLiveState
import com.example.service.RecordingPhase
import com.example.ui.components.*
import com.example.ui.theme.CourseColorPresets
import com.example.ui.viewmodel.RecoveredSessionNotice

@Composable
fun InitialSetupWizardDialog(
    onComplete: (semester: String, year: String, courses: List<Triple<String, String, Long>>) -> Unit,
    onSkip: () -> Unit
) {
    var semesterName by remember { mutableStateOf("Semester Ganjil") }
    var academicYear by remember { mutableStateOf("2026/2027") }
    var course1Code by remember { mutableStateOf("MK101") }
    var course1Title by remember { mutableStateOf("") }
    var course2Code by remember { mutableStateOf("MK102") }
    var course2Title by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onSkip,
        title = {
            Text(
                "Selamat Datang di RuangKuliah AI",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Siapkan semester aktif dan mata kuliah awal Anda. Semua data tersimpan lokal dan aman di perangkat.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = semesterName,
                    onValueChange = { semesterName = it },
                    label = { Text("Nama Semester") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = academicYear,
                    onValueChange = { academicYear = it },
                    label = { Text("Tahun Akademik") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider()
                Text("Mata Kuliah Pertama (Opsional)", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = course1Code,
                        onValueChange = { course1Code = it },
                        label = { Text("Kode") },
                        singleLine = true,
                        modifier = Modifier.weight(0.35f)
                    )
                    OutlinedTextField(
                        value = course1Title,
                        onValueChange = { course1Title = it },
                        label = { Text("Nama Mata Kuliah") },
                        placeholder = { Text("mis. Hukum Perdata") },
                        singleLine = true,
                        modifier = Modifier.weight(0.65f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = course2Code,
                        onValueChange = { course2Code = it },
                        label = { Text("Kode") },
                        singleLine = true,
                        modifier = Modifier.weight(0.35f)
                    )
                    OutlinedTextField(
                        value = course2Title,
                        onValueChange = { course2Title = it },
                        label = { Text("Mata Kuliah ke-2") },
                        placeholder = { Text("mis. Algoritma") },
                        singleLine = true,
                        modifier = Modifier.weight(0.65f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val list = buildList {
                        if (course1Title.isNotBlank()) add(Triple(course1Code, course1Title, CourseColorPresets[0]))
                        if (course2Title.isNotBlank()) add(Triple(course2Code, course2Title, CourseColorPresets[1]))
                    }
                    onComplete(semesterName, academicYear, list)
                },
                modifier = Modifier.testTag("onboarding_save_button")
            ) {
                Text("Mulai Kuliah")
            }
        },
        dismissButton = {
            TextButton(onClick = onSkip, modifier = Modifier.testTag("onboarding_skip_button")) {
                Text("Lewati")
            }
        }
    )
}

@Composable
fun HomeScreen(
    courses: List<CourseSummaryTuple>,
    recentSessions: List<LectureSessionEntity>,
    recentAttachments: List<AttachmentEntity>,
    processingJobs: List<ProcessingJobEntity>,
    recordingLiveState: RecordingLiveState,
    recoveredNotice: RecoveredSessionNotice?,
    onDismissRecovered: () -> Unit,
    onQuickRecord: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDictionary: () -> Unit,
    onOpenStudyTools: () -> Unit,
    onOpenModelManager: () -> Unit,
    onOpenCourse: (Long) -> Unit,
    onOpenSession: (Long) -> Unit
) {
    val activeJobs = processingJobs.filter { it.stage in setOf("VAD", "DIARIZATION", "TRANSCRIPTION", "STRUCTURING") }
    val totalMinutes = recentSessions.sumOf { it.durationMs } / 60_000L

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Crash recovery notice banner if any
        if (recoveredNotice != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Icon(Icons.Filled.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Rekaman Dipulihkan", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "\"${recoveredNotice.title}\" (${formatDurationMs(recoveredNotice.durationMs)}) berhasil diselamatkan setelah penghentian mendadak.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        TextButton(onClick = {
                            onDismissRecovered()
                            onOpenSession(recoveredNotice.sessionId)
                        }) { Text("Buka") }
                    }
                }
            }
        }

        // Hero Banner + Quick Search & Quick Record
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(156.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_academic_hero),
                            contentDescription = "Ilustrasi ruang belajar RuangKuliah AI",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(16.dp)
                        ) {
                            Text(
                                text = "RuangKuliah AI",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                text = "Rekam suara dosen, pisahkan pembicara, dan susun catatan kuliah secara offline-first.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Button(
                            onClick = onQuickRecord,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("home_quick_record_button")
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (recordingLiveState.phase == RecordingPhase.RECORDING)
                                    "Merekam (${formatDurationMs(recordingLiveState.elapsedMs)})"
                                else "Rekam Cepat"
                            )
                        }
                        FilledTonalButton(
                            onClick = onOpenSearch,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("home_search_button")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Cari dan Asisten")
                            Spacer(Modifier.width(6.dp))
                            Text("Cari")
                        }
                    }
                }
            }
        }

        // Academic Activity Overview
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MetricTile(
                    label = "Mata Kuliah",
                    value = "${courses.size}",
                    icon = Icons.Filled.School,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Sesi Kuliah",
                    value = "${recentSessions.size}",
                    icon = Icons.Filled.GraphicEq,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Total Menit",
                    value = "$totalMinutes",
                    icon = Icons.Filled.Schedule,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Quick Academic Tools Strip
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    QuickActionChip("Asisten Belajar", Icons.Filled.AutoAwesome, onOpenSearch, "chip_assistant")
                }
                item {
                    QuickActionChip("Kamus Akademik", Icons.Filled.MenuBook, onOpenDictionary, "chip_dictionary")
                }
                item {
                    QuickActionChip("Flashcard & Ujian", Icons.Filled.Style, onOpenStudyTools, "chip_study_tools")
                }
                item {
                    QuickActionChip("Model Offline", Icons.Filled.DownloadForOffline, onOpenModelManager, "chip_models")
                }
            }
        }

        // Active Processing Status
        if (activeJobs.isNotEmpty()) {
            item {
                Text("Status Pemrosesan AI", style = MaterialTheme.typography.titleMedium)
            }
            items(activeJobs, key = { it.id }) { job ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(job.stage, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            Text("${job.progressPercent}%", style = MaterialTheme.typography.labelSmall)
                        }
                        LinearProgressIndicator(
                            progress = { job.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(job.statusMessage, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Recently Accessed Courses
        item {
            Text("Mata Kuliah Aktif", style = MaterialTheme.typography.titleMedium)
        }
        if (courses.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Belum ada mata kuliah. Buka tab Mata Kuliah untuk menambahkan semester dan kelas.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(courses.take(8), key = { it.id }) { course ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .width(208.dp)
                                .clickable { onOpenCourse(course.id) }
                                .testTag("home_course_card_${course.id}")
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CourseColorDot(course.colorHex, course.iconKey)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        course.code.ifBlank { "KULIAH" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    course.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${course.recordingCount} rekaman • ${course.attachmentCount} berkas",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Lecture Sessions
        item {
            Text("Sesi Kuliah Terbaru", style = MaterialTheme.typography.titleMedium)
        }
        if (recentSessions.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_empty_lectures),
                            contentDescription = "Belum ada rekaman kuliah",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Belum Ada Sesi Kuliah", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Tekan Rekam Cepat untuk mulai menangkap suara dosen dan menyusun catatan akademik.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(recentSessions.take(6), key = { it.id }) { session ->
                val parentCourse = courses.firstOrNull { it.id == session.courseId }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSession(session.id) }
                        .testTag("home_session_card_${session.id}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        CourseColorDot(
                            colorHex = parentCourse?.colorHex ?: 0xFF1E2D5A,
                            iconKey = parentCourse?.iconKey ?: "book"
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                session.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${parentCourse?.title ?: "Mata Kuliah"} • ${formatDurationMs(session.durationMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ProcessingStatusBadge(session.processingStatus)
                    }
                }
            }
        }

        // Recently Imported Documents
        if (recentAttachments.isNotEmpty()) {
            item {
                Text("Dokumen Baru Diimpor", style = MaterialTheme.typography.titleMedium)
            }
            items(recentAttachments.take(4), key = { it.id }) { att ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenCourse(att.courseId) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(att.fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${att.formatLabel} • ${formatFileSize(att.sizeBytes)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QuickActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    tag: String
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag)
    )
}
