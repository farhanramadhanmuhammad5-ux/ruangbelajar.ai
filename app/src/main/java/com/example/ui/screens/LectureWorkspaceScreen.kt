package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.*
import com.example.ui.components.*
import com.example.ui.theme.LocalScholarColors
import com.example.ui.viewmodel.AiEnhancementUiState
import com.example.ui.viewmodel.LectureWorkspaceViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LectureWorkspaceScreen(
    sessionId: Long,
    cloudAiConsentGranted: Boolean,
    whisperTierId: String,
    viewModel: LectureWorkspaceViewModel,
    onGrantCloudAiConsent: () -> Unit,
    onOpenSpeakerSelection: (Long) -> Unit,
    onOpenAttachmentPreview: (AttachmentEntity) -> Unit,
    onBack: () -> Unit
) {
    LaunchedEffect(sessionId) {
        viewModel.bindSession(sessionId)
    }

    val session by viewModel.session.collectAsStateWithLifecycle()
    val course by viewModel.course.collectAsStateWithLifecycle()
    val segments by viewModel.segments.collectAsStateWithLifecycle()
    val structuredNote by viewModel.structuredNote.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val personalNotes by viewModel.personalNotes.collectAsStateWithLifecycle()
    val attachments by viewModel.attachments.collectAsStateWithLifecycle()
    val flashcards by viewModel.flashcards.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val job by viewModel.processingJob.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.inLectureSearch.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showOnlyLecturer by remember { mutableStateOf(true) }
    var exportMenuOpen by remember { mutableStateOf(false) }
    var showConsentDialog by remember { mutableStateOf(false) }
    var pendingGeminiAction by remember { mutableStateOf<String?>(null) }

    var editingSegment by remember { mutableStateOf<TranscriptSegmentEntity?>(null) }
    var showEditNoteSheet by remember { mutableStateOf(false) }
    var showAddBookmarkDialog by remember { mutableStateOf(false) }
    var showAddPersonalNoteDialog by remember { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current

    val attachmentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.importAttachmentForSession(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(session?.title ?: "Ruang Belajar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(course?.title ?: "", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(onClick = { onOpenSpeakerSelection(sessionId) }) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = "Identifikasi suara dosen")
                    }
                    Box {
                        IconButton(onClick = { exportMenuOpen = true }, modifier = Modifier.testTag("workspace_export_button")) {
                            Icon(Icons.Filled.IosShare, contentDescription = "Ekspor materi")
                        }
                        DropdownMenu(expanded = exportMenuOpen, onDismissRequest = { exportMenuOpen = false }) {
                            listOf("PDF", "DOCX", "MD", "TXT").forEach { fmt ->
                                DropdownMenuItem(
                                    text = { Text("Ekspor ke $fmt") },
                                    onClick = {
                                        exportMenuOpen = false
                                        viewModel.exportAndShare(fmt)
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Sticky Synced Audio Player Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { viewModel.togglePlayPause() },
                            modifier = Modifier.testTag("player_play_pause_button")
                        ) {
                            Icon(
                                if (playback.isPlaying) Icons.Filled.PauseCircle else Icons.Filled.PlayCircle,
                                contentDescription = "Putar atau jeda rekaman",
                                modifier = Modifier.size(34.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = if (playback.durationMs > 0) playback.currentPositionMs.toFloat() / playback.durationMs.toFloat() else 0f,
                            onValueChange = { frac ->
                                viewModel.seekTo((frac * playback.durationMs).toLong())
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${formatDurationMs(playback.currentPositionMs)} / ${formatDurationMs(playback.durationMs)}",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Spacer(Modifier.width(6.dp))
                        TextButton(onClick = {
                            val next = when (playback.speed) {
                                1.0f -> 1.25f
                                1.25f -> 1.5f
                                1.5f -> 0.75f
                                else -> 1.0f
                            }
                            viewModel.setPlaybackSpeed(next)
                        }) {
                            Text("${playback.speed}x")
                        }
                    }
                }
            }

            // Processing / AI status banner
            if (job != null && job!!.stage in setOf("VAD", "DIARIZATION", "TRANSCRIPTION", "STRUCTURING")) {
                LinearProgressIndicator(progress = { job!!.progressPercent / 100f }, modifier = Modifier.fillMaxWidth())
                Text(
                    "${job!!.statusMessage} (${job!!.progressPercent}%)",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            when (val st = aiState) {
                is AiEnhancementUiState.Loading -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(st.message, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
                is AiEnhancementUiState.Success -> {
                    AssistChip(
                        onClick = { viewModel.clearAiStatus() },
                        label = { Text(st.message) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
                is AiEnhancementUiState.Error -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                            Text(st.message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.clearAiStatus() }) { Text("Tutup") }
                        }
                    }
                }
                AiEnhancementUiState.Idle -> Unit
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Transkrip") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Catatan") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Penanda") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Lampiran") })
            }

            when (selectedTab) {
                0 -> TranscriptTab(
                    segments = segments,
                    currentPosMs = playback.currentPositionMs,
                    isPlaying = playback.isPlaying,
                    searchQuery = searchQuery,
                    showOnlyLecturer = showOnlyLecturer,
                    onSearchChange = { viewModel.updateInLectureSearch(it) },
                    onToggleOnlyLecturer = { showOnlyLecturer = it },
                    onTapSegment = { seg -> viewModel.seekAndPlay(seg.startMs) },
                    onEditSegment = { seg -> editingSegment = seg },
                    onToggleHighlight = { seg -> viewModel.toggleSegmentHighlight(seg) },
                    onCopySegment = { seg -> clipboard.setText(AnnotatedString(seg.text)) },
                    onOpenSpeakerSelect = { onOpenSpeakerSelection(sessionId) }
                )
                1 -> StructuredNoteTab(
                    note = structuredNote,
                    onEditNote = { showEditNoteSheet = true },
                    onRebuildLocal = { viewModel.rebuildStructuredNoteLocally() },
                    onEnhanceGemini = {
                        if (cloudAiConsentGranted) viewModel.enhanceStructuredNoteWithGemini(true)
                        else {
                            pendingGeminiAction = "NOTE"
                            showConsentDialog = true
                        }
                    },
                    onCopyAll = {
                        structuredNote?.let { n ->
                            clipboard.setText(AnnotatedString("${n.title}\n\n${n.overview}\n\n${n.definitions}\n\n${n.theories}"))
                        }
                    }
                )
                2 -> BookmarksAndPersonalTab(
                    bookmarks = bookmarks,
                    personalNotes = personalNotes,
                    onSeekTo = { ms -> viewModel.seekAndPlay(ms) },
                    onAddBookmark = { showAddBookmarkDialog = true },
                    onDeleteBookmark = { viewModel.deleteBookmark(it) },
                    onAddPersonalNote = { showAddPersonalNoteDialog = true }
                )
                3 -> AttachmentsAndFlashcardsTab(
                    attachments = attachments,
                    flashcards = flashcards,
                    onImportAttachment = { attachmentPicker.launch(arrayOf("*/*")) },
                    onOpenAttachment = onOpenAttachmentPreview,
                    onGenerateLocalFlashcards = { viewModel.generateFlashcards(useGemini = false, consentGranted = false) },
                    onGenerateGeminiFlashcards = {
                        if (cloudAiConsentGranted) viewModel.generateFlashcards(useGemini = true, consentGranted = true)
                        else {
                            pendingGeminiAction = "FLASHCARD"
                            showConsentDialog = true
                        }
                    },
                    onSeekTimestamp = { ms -> viewModel.seekAndPlay(ms) }
                )
            }
        }
    }

    if (showConsentDialog) {
        GeminiConsentDialog(
            onConfirm = {
                showConsentDialog = false
                onGrantCloudAiConsent()
                when (pendingGeminiAction) {
                    "NOTE" -> viewModel.enhanceStructuredNoteWithGemini(true)
                    "FLASHCARD" -> viewModel.generateFlashcards(useGemini = true, consentGranted = true)
                }
                pendingGeminiAction = null
            },
            onDismiss = { showConsentDialog = false; pendingGeminiAction = null }
        )
    }

    if (editingSegment != null) {
        val seg = editingSegment!!
        var text by remember { mutableStateOf(seg.text) }
        var annotation by remember { mutableStateOf(seg.userAnnotation) }
        var splitName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editingSegment = null },
            title = { Text("Sunting Segmen [${formatDurationMs(seg.startMs)}]") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Teks Transkrip") }, minLines = 3)
                    OutlinedTextField(value = annotation, onValueChange = { annotation = it }, label = { Text("Anotasi Pribadi") }, minLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            viewModel.toggleSegmentIsLecturer(seg)
                            editingSegment = null
                        }) {
                            Text(if (seg.isLecturerSegment) "Keluarkan dari Dosen" else "Tandai sbg Dosen")
                        }
                    }
                    OutlinedTextField(
                        value = splitName,
                        onValueChange = { splitName = it },
                        label = { Text("Pisah ke Pembicara Baru (Opsional)") },
                        singleLine = true
                    )
                    if (splitName.isNotBlank()) {
                        TextButton(onClick = {
                            viewModel.splitSegmentToNewSpeaker(seg, splitName)
                            editingSegment = null
                        }) { Text("Pisahkan Segmen ke \"$splitName\"") }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateSegmentText(seg, text)
                    viewModel.updateSegmentAnnotation(seg, annotation)
                    editingSegment = null
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { editingSegment = null }) { Text("Batal") } }
        )
    }

    if (showEditNoteSheet && structuredNote != null) {
        val n = structuredNote!!
        var overview by remember { mutableStateOf(n.overview) }
        var definitions by remember { mutableStateOf(n.definitions) }
        var theories by remember { mutableStateOf(n.theories) }
        var important by remember { mutableStateOf(n.importantPoints) }
        var conclusion by remember { mutableStateOf(n.conclusion) }

        AlertDialog(
            onDismissRequest = { showEditNoteSheet = false },
            title = { Text("Sunting Catatan Akademik") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = overview, onValueChange = { overview = it }, label = { Text("1. Gambaran Umum") }, minLines = 2)
                    OutlinedTextField(value = definitions, onValueChange = { definitions = it }, label = { Text("4. Definisi & Konsep") }, minLines = 2)
                    OutlinedTextField(value = theories, onValueChange = { theories = it }, label = { Text("5. Teori & Prinsip") }, minLines = 2)
                    OutlinedTextField(value = important, onValueChange = { important = it }, label = { Text("9. Poin Penting") }, minLines = 2)
                    OutlinedTextField(value = conclusion, onValueChange = { conclusion = it }, label = { Text("10. Kesimpulan") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveEditedStructuredNote(
                        n.copy(overview = overview, definitions = definitions, theories = theories, importantPoints = important, conclusion = conclusion)
                    )
                    showEditNoteSheet = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showEditNoteSheet = false }) { Text("Batal") } }
        )
    }

    if (showAddBookmarkDialog) {
        var label by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddBookmarkDialog = false },
            title = { Text("Tambah Penanda di ${formatDurationMs(playback.currentPositionMs)}") },
            text = {
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Judul Penanda") }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addBookmarkAtCurrentPosition(label)
                    showAddBookmarkDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAddBookmarkDialog = false }) { Text("Batal") } }
        )
    }

    if (showAddPersonalNoteDialog) {
        var title by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPersonalNoteDialog = false },
            title = { Text("Tambah Catatan Pribadi Sesi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Judul") }, singleLine = true)
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Isi Catatan") }, minLines = 3)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveSessionPersonalNote(title, content)
                    showAddPersonalNoteDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAddPersonalNoteDialog = false }) { Text("Batal") } }
        )
    }
}

@Composable
private fun TranscriptTab(
    segments: List<TranscriptSegmentEntity>,
    currentPosMs: Long,
    isPlaying: Boolean,
    searchQuery: String,
    showOnlyLecturer: Boolean,
    onSearchChange: (String) -> Unit,
    onToggleOnlyLecturer: (Boolean) -> Unit,
    onTapSegment: (TranscriptSegmentEntity) -> Unit,
    onEditSegment: (TranscriptSegmentEntity) -> Unit,
    onToggleHighlight: (TranscriptSegmentEntity) -> Unit,
    onCopySegment: (TranscriptSegmentEntity) -> Unit,
    onOpenSpeakerSelect: () -> Unit
) {
    val scholar = LocalScholarColors.current
    val filtered = segments.filter { seg ->
        (!showOnlyLecturer || seg.isLecturerSegment) &&
            (searchQuery.isBlank() || seg.text.contains(searchQuery, ignoreCase = true))
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Cari kata di dalam transkrip kuliah ini...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = showOnlyLecturer,
                    onClick = { onToggleOnlyLecturer(true) },
                    label = { Text("Suara Dosen") }
                )
                FilterChip(
                    selected = !showOnlyLecturer,
                    onClick = { onToggleOnlyLecturer(false) },
                    label = { Text("Semua Pembicara") }
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onOpenSpeakerSelect) { Text("Ubah Dosen") }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Transkrip Belum Tersedia", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Jalankan pemisahan pembicara (diarisasi) dan pilih suara dosen terlebih dahulu.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Button(onClick = onOpenSpeakerSelect) { Text("Identifikasi Suara Dosen") }
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { seg ->
                val isCurrentlyPlaying = isPlaying && currentPosMs in seg.startMs..seg.endMs
                val bgColor = when {
                    isCurrentlyPlaying -> MaterialTheme.colorScheme.primaryContainer
                    seg.isHighlighted -> scholar.highlightWash
                    else -> MaterialTheme.colorScheme.surface
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = bgColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTapSegment(seg) }
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${formatDurationMs(seg.startMs)} • ${seg.speakerClusterLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            if (seg.confidence < 0.65f || seg.isOverlapping) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = MaterialTheme.shapes.extraSmall
                                ) {
                                    Text(
                                        if (seg.isOverlapping) "Tumpang-tindih" else "Kepercayaan rendah",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            seg.text.ifBlank { "[Belum ditranskrip]" },
                            style = MaterialTheme.typography.bodyLarge
                        )
                        if (seg.userAnnotation.isNotBlank()) {
                            Text(
                                "Catatan: ${seg.userAnnotation}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            IconButton(onClick = { onToggleHighlight(seg) }) {
                                Icon(
                                    if (seg.isHighlighted) Icons.Filled.Bookmark else Icons.Filled.BorderColor,
                                    contentDescription = "Sorot bagian penting"
                                )
                            }
                            IconButton(onClick = { onEditSegment(seg) }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Sunting transkrip atau anotasi")
                            }
                            IconButton(onClick = { onCopySegment(seg) }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Salin paragraf")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StructuredNoteTab(
    note: StructuredNoteEntity?,
    onEditNote: () -> Unit,
    onRebuildLocal: () -> Unit,
    onEnhanceGemini: () -> Unit,
    onCopyAll: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onEnhanceGemini,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("enhance_gemini_note_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Susun Gemini AI")
                }
                OutlinedButton(
                    onClick = onRebuildLocal,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.OfflineBolt, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Susun Lokal")
                }
            }
        }

        if (note == null) {
            item {
                Text(
                    "Belum ada catatan terstruktur. Jalankan transkripsi atau tekan Susun Lokal / Gemini AI.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = if (note.sourceTag == "GEMINI_ASSISTED") MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            if (note.sourceTag == "GEMINI_ASSISTED") "Disusun oleh Gemini AI (Opt-In)"
                            else "Ringkasan Terstruktur Lokal (Offline)",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onEditNote) { Icon(Icons.Filled.Edit, contentDescription = "Sunting catatan") }
                    IconButton(onClick = onCopyAll) { Icon(Icons.Filled.ContentCopy, contentDescription = "Salin catatan") }
                }
            }

            val sections = listOf(
                "1. Gambaran Umum" to note.overview,
                "2. Topik Utama" to note.mainTopics,
                "3. Subtopik" to note.subtopics,
                "4. Definisi dan Konsep Kunci" to note.definitions,
                "5. Teori dan Prinsip" to note.theories,
                "6. Contoh dan Penerapan" to note.examples,
                "7. Argumen Penting" to note.arguments,
                "8. Referensi Hukum / Akademik" to note.references,
                "9. Poin Penting" to note.importantPoints,
                "10. Kesimpulan" to note.conclusion,
                "11. Pertanyaan dan Topik Lanjutan" to note.followUpQuestions
            )

            items(sections) { (heading, body) ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(heading, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        Text(body.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarksAndPersonalTab(
    bookmarks: List<BookmarkEntity>,
    personalNotes: List<PersonalNoteEntity>,
    onSeekTo: (Long) -> Unit,
    onAddBookmark: () -> Unit,
    onDeleteBookmark: (BookmarkEntity) -> Unit,
    onAddPersonalNote: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(onClick = onAddBookmark, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.BookmarkAdd, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Tambah Penanda")
                }
                OutlinedButton(onClick = onAddPersonalNote, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.NoteAdd, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Catatan Pribadi")
                }
            }
        }
        item { Text("Penanda Waktu (${bookmarks.size})", style = MaterialTheme.typography.titleMedium) }
        items(bookmarks, key = { it.id }) { bm ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().clickable { onSeekTo(bm.timestampMs) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                    Icon(
                        if (bm.isAutoDetected) Icons.Filled.AutoAwesome else Icons.Filled.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(bm.label, style = MaterialTheme.typography.titleSmall)
                        Text(formatDurationMs(bm.timestampMs), style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { onDeleteBookmark(bm) }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Hapus penanda")
                    }
                }
            }
        }
        item { Text("Catatan Pribadi (${personalNotes.size})", style = MaterialTheme.typography.titleMedium) }
        items(personalNotes, key = { it.id }) { pn ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(pn.title, style = MaterialTheme.typography.titleSmall)
                    Text(pn.content, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun AttachmentsAndFlashcardsTab(
    attachments: List<AttachmentEntity>,
    flashcards: List<FlashcardEntity>,
    onImportAttachment: () -> Unit,
    onOpenAttachment: (AttachmentEntity) -> Unit,
    onGenerateLocalFlashcards: () -> Unit,
    onGenerateGeminiFlashcards: () -> Unit,
    onSeekTimestamp: (Long) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(onClick = onImportAttachment, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.AttachFile, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Lampirkan Berkas")
                }
                Button(onClick = onGenerateLocalFlashcards, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Style, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Kartu Lokal")
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = onGenerateGeminiFlashcards, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Buat Flashcard dengan Gemini AI")
            }
        }

        item { Text("Lampiran Sesi (${attachments.size})", style = MaterialTheme.typography.titleMedium) }
        items(attachments, key = { it.id }) { att ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().clickable { onOpenAttachment(att) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                    Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(att.fileName, style = MaterialTheme.typography.titleSmall)
                        Text("${att.formatLabel} • ${formatFileSize(att.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item { Text("Flashcard Sesi (${flashcards.size})", style = MaterialTheme.typography.titleMedium) }
        items(flashcards, key = { it.id }) { card ->
            var flipped by remember { mutableStateOf(false) }
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (flipped) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.fillMaxWidth().clickable { flipped = !flipped }
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (flipped) "JAWABAN" else "PERTANYAAN (Ketuk untuk balik)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(if (flipped) card.backAnswer else card.frontQuestion, style = MaterialTheme.typography.bodyLarge)
                    if (card.sourceTimestampMs != null) {
                        TextButton(onClick = { onSeekTimestamp(card.sourceTimestampMs) }) {
                            Text("Putar sumber [${formatDurationMs(card.sourceTimestampMs)}]")
                        }
                    }
                }
            }
        }
    }
}
