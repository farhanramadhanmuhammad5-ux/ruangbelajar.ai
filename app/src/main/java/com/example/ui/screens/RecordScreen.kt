package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.RecordingPhase
import com.example.ui.components.LiveAudioWaveform
import com.example.ui.components.formatDurationMs
import com.example.ui.viewmodel.RecordViewModel

@Composable
fun RecordScreen(
    viewModel: RecordViewModel,
    onRecordingFinished: (Long) -> Unit,
    onGoToCourses: () -> Unit
) {
    val context = LocalContext.current
    val courses by viewModel.courses.collectAsStateWithLifecycle()
    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val selectedCourseId by viewModel.selectedCourseId.collectAsStateWithLifecycle()
    val lectureTitle by viewModel.lectureTitleInput.collectAsStateWithLifecycle()
    val importMessage by viewModel.importMessage.collectAsStateWithLifecycle()

    var permissionDeniedRationale by remember { mutableStateOf(false) }
    var lastStartedSessionId by remember { mutableStateOf(-1L) }
    var pendingNavigateSessionId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(liveState.sessionId) {
        if (liveState.sessionId > 0L) {
            lastStartedSessionId = liveState.sessionId
        }
    }

    LaunchedEffect(liveState.phase, pendingNavigateSessionId) {
        val targetId = pendingNavigateSessionId
        if (targetId != null && targetId > 0L && liveState.phase == RecordingPhase.IDLE) {
            pendingNavigateSessionId = null
            onRecordingFinished(targetId)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true
        if (micGranted) {
            permissionDeniedRationale = false
            viewModel.startRecording()
        } else {
            permissionDeniedRationale = true
        }
    }

    val wavImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val cid = selectedCourseId ?: courses.firstOrNull()?.id
        if (uri != null && cid != null) {
            viewModel.importWavAudioAsSession(cid, uri) { newSessionId ->
                onRecordingFinished(newSessionId)
            }
        }
    }

    val effectiveCourseId = selectedCourseId ?: courses.firstOrNull()?.id
    val freeMb = remember(liveState.phase) { viewModel.getAvailableStorageMb() }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text("Perekam Kuliah Cerdas", style = MaterialTheme.typography.headlineMedium)

        if (courses.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Belum Ada Mata Kuliah", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Buat minimal satu mata kuliah terlebih dahulu agar rekaman tersimpan rapi di folder kuliahnya.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = onGoToCourses) { Text("Buka Mata Kuliah") }
                }
            }
        } else {
            // Course selection before recording starts
            Text("Pilih Mata Kuliah", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(courses, key = { it.id }) { c ->
                    FilterChip(
                        selected = effectiveCourseId == c.id,
                        enabled = liveState.phase == RecordingPhase.IDLE || liveState.phase == RecordingPhase.ERROR,
                        onClick = { viewModel.selectCourse(c.id) },
                        label = { Text(c.title) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            OutlinedTextField(
                value = if (liveState.phase == RecordingPhase.IDLE || liveState.phase == RecordingPhase.ERROR) lectureTitle else liveState.lectureTitle,
                onValueChange = { viewModel.updateLectureTitle(it) },
                enabled = liveState.phase == RecordingPhase.IDLE || liveState.phase == RecordingPhase.ERROR,
                label = { Text("Judul Sesi / Topik Pertemuan") },
                placeholder = { Text("mis. Pertemuan 4 — Hukum Perikatan") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("record_title_input")
            )
        }

        // Recording Console Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Surface(
                    color = when (liveState.phase) {
                        RecordingPhase.RECORDING -> MaterialTheme.colorScheme.secondaryContainer
                        RecordingPhase.PAUSED -> MaterialTheme.colorScheme.primaryContainer
                        RecordingPhase.ERROR -> MaterialTheme.colorScheme.errorContainer
                        RecordingPhase.IDLE -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = liveState.errorMessage ?: liveState.statusMessage,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Text(
                    text = formatDurationMs(liveState.elapsedMs),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold)
                )

                LiveAudioWaveform(
                    amplitudes = liveState.waveformSamples,
                    isActive = liveState.phase == RecordingPhase.RECORDING
                )

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "16 kHz Mono WAV (Siap Diarisasi)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Sisa ruang: ${freeMb} MB",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (freeMb < 150) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (liveState.phase == RecordingPhase.IDLE || liveState.phase == RecordingPhase.ERROR) {
                    Button(
                        onClick = {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            val needsNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED

                            if (hasMic && !needsNotif) {
                                viewModel.startRecording()
                            } else {
                                val perms = buildList {
                                    add(Manifest.permission.RECORD_AUDIO)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        add(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }.toTypedArray()
                                permissionLauncher.launch(perms)
                            }
                        },
                        enabled = effectiveCourseId != null,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(width = 210.dp, height = 56.dp)
                            .testTag("record_start_button")
                    ) {
                        Icon(Icons.Filled.Mic, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (liveState.phase == RecordingPhase.ERROR) "Coba Rekam Lagi" else "Mulai Merekam")
                    }

                    OutlinedButton(
                        onClick = { wavImportLauncher.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) },
                        enabled = effectiveCourseId != null,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.AudioFile, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Impor File Audio WAV Kuliah")
                    }

                    if (lastStartedSessionId > 0L) {
                        FilledTonalButton(
                            onClick = { onRecordingFinished(lastStartedSessionId) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.RecordVoiceOver, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Buka & Proses Rekaman Terakhir")
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (liveState.phase == RecordingPhase.RECORDING) viewModel.pauseRecording()
                                else viewModel.resumeRecording()
                            },
                            modifier = Modifier.heightIn(min = 52.dp).testTag("record_pause_resume_button")
                        ) {
                            Icon(
                                if (liveState.phase == RecordingPhase.RECORDING) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (liveState.phase == RecordingPhase.RECORDING) "Jeda" else "Lanjut")
                        }

                        OutlinedButton(
                            onClick = { viewModel.addBookmark() },
                            modifier = Modifier.heightIn(min = 52.dp).testTag("record_bookmark_button")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Tandai (${liveState.bookmarkCount})")
                        }

                        Button(
                            onClick = {
                                val finishedId = liveState.sessionId
                                if (finishedId > 0L) {
                                    pendingNavigateSessionId = finishedId
                                }
                                viewModel.stopRecording()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.heightIn(min = 52.dp).testTag("record_stop_button")
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Selesai")
                        }
                    }
                }
            }
        }

        if (permissionDeniedRationale) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Izin mikrofon ditolak. Aktifkan izin Mikrofon di pengaturan aplikasi untuk merekam perkuliahan secara langsung.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        if (importMessage != null) {
            AssistChip(
                onClick = { viewModel.clearImportMessage() },
                label = { Text(importMessage!!) }
            )
        }
    }
}
