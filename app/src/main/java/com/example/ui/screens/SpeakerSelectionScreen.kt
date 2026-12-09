package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.RuangKuliahApplication
import com.example.data.local.entity.SpeakerProfileEntity
import com.example.ui.components.formatDurationMs
import com.example.ui.viewmodel.AiEnhancementUiState
import com.example.ui.viewmodel.LectureWorkspaceViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeakerSelectionScreen(
    sessionId: Long,
    whisperTierId: String,
    viewModel: LectureWorkspaceViewModel,
    onBack: () -> Unit,
    onOpenWorkspace: (Long) -> Unit,
    onOpenModelManager: () -> Unit
) {
    LaunchedEffect(sessionId) {
        viewModel.bindSession(sessionId)
    }

    val session by viewModel.session.collectAsStateWithLifecycle()
    val speakers by viewModel.speakers.collectAsStateWithLifecycle()
    val segments by viewModel.segments.collectAsStateWithLifecycle()
    val job by viewModel.processingJob.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()

    var selectedSpeakerId by remember(speakers) {
        mutableStateOf(
            speakers.firstOrNull { it.isLecturer }?.id
                ?: speakers.firstOrNull()?.id
                ?: -1L
        )
    }
    var customLecturerName by remember { mutableStateOf("") }
    var saveAsCourseProfile by remember { mutableStateOf(true) }
    var mergeSourceSpeaker by remember { mutableStateOf<SpeakerProfileEntity?>(null) }

    val context = LocalContext.current
    val modelManager = (context.applicationContext as RuangKuliahApplication).modelManager
    val diarModelsReady = remember(speakers, job) {
        modelManager.resolveSegmentationModelPath() != null && modelManager.resolveSpeakerEmbeddingModelPath() != null
    }
    val whisperReady = remember(whisperTierId, job) {
        modelManager.resolveWhisperFiles(whisperTierId) != null
    }

    val overlappingSegments = segments.filter { it.isOverlapping }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Identifikasi Suara Dosen") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    TextButton(onClick = { onOpenWorkspace(sessionId) }) {
                        Text("Workspace")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (!diarModelsReady || !whisperReady) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Model Ucapan Offline Belum Lengkap", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                buildString {
                                    if (!diarModelsReady) append("• Diarisasi butuh Pyannote Segmentation + 3D-Speaker Embedding.\n")
                                    if (!whisperReady) append("• Transkripsi Bahasa Indonesia butuh model Whisper ($whisperTierId).\n")
                                    append("Unduh sekali lewat Manajer Model Offline agar pemrosesan suara berjalan penuh tanpa internet.")
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(onClick = onOpenModelManager, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Icon(Icons.Filled.DownloadForOffline, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Buka Manajer Model Offline")
                            }
                        }
                    }
                }
            }

            if (job?.stage == "DONE") {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Transkripsi & Catatan Siap!", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "Suara dosen sudah ditranskrip dan catatan terstruktur telah dibuat.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = { onOpenWorkspace(sessionId) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text("Buka Ruang Belajar (Transkrip & Catatan)")
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(session?.title ?: "Sesi Kuliah", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Peringkat kandidat dosen dihitung dari durasi bicara, konsistensi monolog, frekuensi giliran, profil suara tersimpan, dan energi audio (sekunder). Silakan putar sampel suara sebelum mengonfirmasi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Processing Progress Banner
            if (job != null && job!!.stage in setOf("VAD", "DIARIZATION", "TRANSCRIPTION", "STRUCTURING")) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row {
                                Text(job!!.statusMessage, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                Text("${job!!.progressPercent}%", style = MaterialTheme.typography.labelSmall)
                            }
                            LinearProgressIndicator(progress = { job!!.progressPercent / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            if (job?.stage == "ERROR" && !job?.errorMessage.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Pemrosesan Gagal", style = MaterialTheme.typography.titleSmall)
                            Text(job!!.errorMessage!!, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onOpenModelManager) { Text("Cek Model Offline") }
                                Button(onClick = { viewModel.startSpeakerDiarization() }) { Text("Coba Ulang") }
                            }
                        }
                    }
                }
            }

            if (aiState is AiEnhancementUiState.Error) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text((aiState as AiEnhancementUiState.Error).message, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onOpenModelManager) { Text("Buka Manajer Model") }
                                TextButton(onClick = { viewModel.clearAiStatus() }) { Text("Tutup") }
                            }
                        }
                    }
                }
            }

            // Trigger Diarization CTA
            item {
                OutlinedButton(
                    onClick = { viewModel.startSpeakerDiarization() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("run_diarization_button")
                ) {
                    Icon(Icons.Filled.SpatialAudioOff, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (speakers.isEmpty()) "Mulai Analisis Pembicara (Diarisasi)" else "Analisis Ulang Pembicara")
                }
            }

            if (speakers.isNotEmpty()) {
                item {
                    Text("Kandidat Pembicara Terdeteksi (${speakers.size})", style = MaterialTheme.typography.titleMedium)
                }
                items(speakers, key = { it.id }) { speaker ->
                    val isSelected = selectedSpeakerId == speaker.id
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedSpeakerId = speaker.id }
                            .testTag("speaker_candidate_${speaker.id}")
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { selectedSpeakerId = speaker.id }
                                )
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(speaker.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        if (speaker == speakers.firstOrNull()) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                                shape = MaterialTheme.shapes.extraSmall
                                            ) {
                                                Text(
                                                    "Kandidat Utama",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        "Durasi: ${formatDurationMs(speaker.speakingDurationMs)} • ${speaker.turnCount} giliran • Skor: ${"%.0f".format(speaker.rankScore * 100)}%",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { viewModel.playSpeakerSample(speaker) },
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Icon(
                                        if (playback.isPlaying) Icons.Filled.VolumeUp else Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Putar Sampel")
                                }
                                if (speakers.size > 1) {
                                    OutlinedButton(
                                        onClick = { mergeSourceSpeaker = speaker },
                                        modifier = Modifier.heightIn(min = 44.dp)
                                    ) {
                                        Icon(Icons.Filled.CallMerge, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Gabungkan")
                                    }
                                }
                            }
                        }
                    }
                }

                // Lecturer confirmation card
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = customLecturerName,
                                onValueChange = { customLecturerName = it },
                                label = { Text("Label Nama Dosen (Opsional)") },
                                placeholder = { Text("mis. Prof. Ahmad") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { saveAsCourseProfile = !saveAsCourseProfile }
                            ) {
                                Checkbox(checked = saveAsCourseProfile, onCheckedChange = { saveAsCourseProfile = it })
                                Text("Simpan sebagai Profil Suara Dosen untuk mata kuliah ini", style = MaterialTheme.typography.bodySmall)
                            }
                            Button(
                                onClick = {
                                    if (selectedSpeakerId > 0L) {
                                        viewModel.selectLecturerAndTranscribe(
                                            speakerId = selectedSpeakerId,
                                            customLecturerName = customLecturerName,
                                            saveAsCourseProfile = saveAsCourseProfile,
                                            whisperTierId = whisperTierId
                                        )
                                    }
                                },
                                enabled = selectedSpeakerId > 0L,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("confirm_lecturer_transcribe_button")
                            ) {
                                Icon(Icons.Filled.Transcribe, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Konfirmasi Dosen & Transkrip Bahasa Indonesia")
                            }
                        }
                    }
                }
            }

            // Ambiguous / Overlapping Segments review
            if (overlappingSegments.isNotEmpty()) {
                item {
                    Text(
                        "Segmen Tumpang-Tindih / Ragu (${overlappingSegments.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "Segmen berikut mengandung lebih dari satu suara bersamaan sehingga tidak otomatis dimasukkan ke transkrip utama dosen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(overlappingSegments.take(10), key = { it.id }) { seg ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${formatDurationMs(seg.startMs)} – ${formatDurationMs(seg.endMs)} • ${seg.speakerClusterLabel}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text("Kepercayaan rendah / tumpang-tindih", style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { viewModel.toggleSegmentIsLecturer(seg) }) {
                                Text("Masukkan")
                            }
                        }
                    }
                }
            }
        }
    }

    if (mergeSourceSpeaker != null) {
        val src = mergeSourceSpeaker!!
        AlertDialog(
            onDismissRequest = { mergeSourceSpeaker = null },
            title = { Text("Gabungkan ${src.displayName} ke...") },
            text = {
                Column {
                    speakers.filter { it.id != src.id }.forEach { target ->
                        ListItem(
                            headlineContent = { Text(target.displayName) },
                            supportingContent = { Text("${target.turnCount} giliran bicara") },
                            modifier = Modifier.clickable {
                                viewModel.mergeSpeakers(src.id, target.id)
                                mergeSourceSpeaker = null
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { mergeSourceSpeaker = null }) { Text("Batal") } }
        )
    }
}
