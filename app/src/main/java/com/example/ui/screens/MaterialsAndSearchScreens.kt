package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.entity.AttachmentEntity
import com.example.data.local.entity.FlashcardEntity
import com.example.ui.components.GeminiConsentDialog
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatIndonesianDate
import com.example.ui.viewmodel.AssistantChatUiState
import com.example.ui.viewmodel.CoursesViewModel
import com.example.ui.viewmodel.SearchAndStudyViewModel
import java.io.File

@Composable
fun MaterialsScreen(
    coursesViewModel: CoursesViewModel,
    attachments: List<AttachmentEntity>,
    onOpenAttachmentPreview: (AttachmentEntity) -> Unit
) {
    val courses by coursesViewModel.courses.collectAsStateWithLifecycle()
    var selectedCourseFilter by remember { mutableStateOf<Long?>(null) }
    var importTargetCourseId by remember { mutableStateOf<Long?>(null) }
    var feedbackMsg by remember { mutableStateOf<String?>(null) }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val cid = importTargetCourseId ?: selectedCourseFilter ?: courses.firstOrNull()?.id
        if (uri != null && cid != null) {
            coursesViewModel.importDocument(cid, null, null, uri) { feedbackMsg = it }
        }
    }

    val filtered = attachments.filter { selectedCourseFilter == null || it.courseId == selectedCourseFilter }

    Scaffold(
        floatingActionButton = {
            if (courses.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        importTargetCourseId = selectedCourseFilter ?: courses.first().id
                        safLauncher.launch(arrayOf("*/*"))
                    },
                    icon = { Icon(Icons.Filled.UploadFile, contentDescription = null) },
                    text = { Text("Impor Dokumen") },
                    modifier = Modifier.testTag("materials_import_fab")
                )
            }
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text("Materi & Dokumen Kuliah", style = MaterialTheme.typography.headlineMedium)
            }
            if (feedbackMsg != null) {
                item {
                    AssistChip(onClick = { feedbackMsg = null }, label = { Text(feedbackMsg!!) })
                }
            }
            if (courses.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCourseFilter == null,
                                onClick = { selectedCourseFilter = null },
                                label = { Text("Semua (${attachments.size})") }
                            )
                        }
                        items(courses, key = { it.id }) { c ->
                            FilterChip(
                                selected = selectedCourseFilter == c.id,
                                onClick = { selectedCourseFilter = c.id },
                                label = { Text(c.title) }
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Belum Ada Dokumen", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Impor PDF, DOCX, PPTX, XLSX, TXT, Markdown, gambar, atau audio melalui pemilih dokumen aman Android.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { att ->
                    val parentCourse = courses.firstOrNull { it.id == att.courseId }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenAttachmentPreview(att) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                            Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(att.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${parentCourse?.title ?: "Kuliah"} • ${att.formatLabel} • ${formatFileSize(att.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    formatIndonesianDate(att.importedAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { coursesViewModel.openAttachmentExternally(att) }) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = "Buka di aplikasi lain")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AttachmentPreviewDialog(
    attachment: AttachmentEntity,
    onOpenExternally: (AttachmentEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val file = remember(attachment.filePath) { File(attachment.filePath) }
    val isImage = attachment.mimeType.startsWith("image/") || attachment.formatLabel in setOf("PNG", "JPG", "JPEG", "WEBP")
    val isPdf = attachment.formatLabel == "PDF" || attachment.mimeType == "application/pdf"

    var pdfBitmap by remember(attachment.id) { mutableStateOf<Bitmap?>(null) }
    var pdfPageCount by remember(attachment.id) { mutableIntStateOf(0) }

    LaunchedEffect(attachment.id, isPdf) {
        if (isPdf && file.exists()) {
            runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        pdfPageCount = renderer.pageCount
                        if (renderer.pageCount > 0) {
                            renderer.openPage(0).use { page ->
                                val bmp = Bitmap.createBitmap(
                                    page.width.coerceAtLeast(1),
                                    page.height.coerceAtLeast(1),
                                    Bitmap.Config.ARGB_8888
                                )
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                pdfBitmap = bmp
                            }
                        }
                    }
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(attachment.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text("${attachment.formatLabel} • ${formatFileSize(attachment.sizeBytes)}", style = MaterialTheme.typography.labelMedium)
                if (isImage && file.exists()) {
                    AsyncImage(
                        model = file,
                        contentDescription = attachment.fileName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                    )
                } else if (isPdf && pdfBitmap != null) {
                    Text("Pratinjau Halaman 1 dari $pdfPageCount", style = MaterialTheme.typography.labelSmall)
                    Image(
                        bitmap = pdfBitmap!!.asImageBitmap(),
                        contentDescription = "Pratinjau halaman pertama PDF",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                    )
                } else if (attachment.extractedText.isNotBlank()) {
                    Text(
                        attachment.extractedText.take(3000),
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Text(
                        "Pratinjau langsung tidak tersedia untuk format ${attachment.formatLabel}. Gunakan tombol Buka Aplikasi Lain untuk membukanya.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (attachment.userNotes.isNotBlank()) {
                    HorizontalDivider()
                    Text("Catatan Anda: ${attachment.userNotes}", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onOpenExternally(attachment) }) {
                Text("Buka Aplikasi Lain")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchAndAssistantScreen(
    viewModel: SearchAndStudyViewModel,
    cloudAiConsentGranted: Boolean,
    onGrantCloudAiConsent: () -> Unit,
    onOpenCourse: (Long) -> Unit,
    onOpenSession: (Long) -> Unit,
    onBack: () -> Unit
) {
    val courses by viewModel.courses.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    val selectedCourseId by viewModel.selectedAssistantCourseId.collectAsStateWithLifecycle()
    val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
    val chatHistory by viewModel.chatHistory.collectAsStateWithLifecycle()

    var activeTab by remember { mutableIntStateOf(0) }
    var questionInput by remember { mutableStateOf("") }
    var showConsentDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pencarian & Asisten Belajar") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = activeTab) {
                Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Pencarian Lokal") })
                Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Asisten AI (Gemini)") })
            }

            if (activeTab == 0) {
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { viewModel.updateSearchQuery(it) },
                        label = { Text("Cari transkrip, catatan, mata kuliah, atau dokumen") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("global_search_input")
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(results, key = { it.rowid }) { item ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (item.sessionId > 0L) onOpenSession(item.sessionId)
                                        else if (item.courseId > 0L) onOpenCourse(item.courseId)
                                    }
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(item.docType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(item.title, style = MaterialTheme.typography.titleSmall)
                                    if (item.body.isNotBlank()) {
                                        Text(item.body.take(160), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (courses.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(courses, key = { it.id }) { c ->
                                val activeId = selectedCourseId ?: courses.first().id
                                FilterChip(
                                    selected = activeId == c.id,
                                    onClick = { viewModel.selectAssistantCourse(c.id) },
                                    label = { Text(c.title) }
                                )
                            }
                        }
                    }

                    if (!cloudAiConsentGranted) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Mode Privasi Offline Aktif", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Asisten Tanya Jawab Gemini bersifat opsional. Aktifkan untuk menanyakan definisi, perbandingan antar pertemuan, atau prediksi soal berdasarkan materi Anda.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Button(onClick = { showConsentDialog = true }) {
                                    Text("Aktifkan Asisten Gemini")
                                }
                            }
                        }
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(chatHistory) { msg ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (msg.isUser) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surface
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(
                                        if (msg.isUser) "Anda" else "Asisten Kuliah AI",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        when (val st = assistantState) {
                            is AssistantChatUiState.Loading -> item {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            is AssistantChatUiState.Streaming -> item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(st.partialAnswer, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                                }
                            }
                            is AssistantChatUiState.Error -> item {
                                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                                    Text(st.message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                                }
                            }
                            else -> Unit
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = questionInput,
                            onValueChange = { questionInput = it },
                            placeholder = { Text("Tanya tentang materi kuliah ini...") },
                            modifier = Modifier.weight(1f).testTag("assistant_question_input")
                        )
                        IconButton(
                            onClick = {
                                if (!cloudAiConsentGranted) {
                                    showConsentDialog = true
                                } else {
                                    val q = questionInput
                                    questionInput = ""
                                    viewModel.askAssistant(q, true)
                                }
                            },
                            modifier = Modifier.size(48.dp).testTag("assistant_send_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Kirim pertanyaan")
                        }
                    }
                }
            }
        }
    }

    if (showConsentDialog) {
        GeminiConsentDialog(
            onConfirm = { showConsentDialog = false; onGrantCloudAiConsent() },
            onDismiss = { showConsentDialog = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionaryScreen(
    viewModel: SearchAndStudyViewModel,
    onBack: () -> Unit
) {
    val entries by viewModel.dictionaryEntries.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kamus Akademik Pribadi") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Tambah Istilah") }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 88.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text(
                    "Istilah yang didaftarkan (nama dosen, istilah hukum, Arab, singkatan) diprioritaskan saat normalisasi transkrip dan pencarian.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(entries, key = { it.id }) { entry ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${entry.term} (${entry.category})", style = MaterialTheme.typography.titleSmall)
                            if (entry.explanation.isNotBlank()) {
                                Text(entry.explanation, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        IconButton(onClick = { viewModel.deleteDictionaryEntry(entry) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Hapus istilah")
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var term by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("TERM") }
        var explanation by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Tambah Istilah Akademik") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = term, onValueChange = { term = it }, label = { Text("Istilah / Nama / Singkatan") }, singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("TERM", "LECTURER", "LEGAL", "ARABIC", "ABBREVIATION")) { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                        }
                    }
                    OutlinedTextField(value = explanation, onValueChange = { explanation = it }, label = { Text("Penjelasan / Kepanjangan") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveDictionaryEntry(null, term, category, explanation)
                    showAddDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Batal") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyToolsScreen(
    viewModel: SearchAndStudyViewModel,
    cloudAiConsentGranted: Boolean,
    onGrantCloudAiConsent: () -> Unit,
    onBack: () -> Unit
) {
    val courses by viewModel.courses.collectAsStateWithLifecycle()
    val flashcards by viewModel.allFlashcards.collectAsStateWithLifecycle()
    var selectedCourseId by remember(courses) { mutableStateOf(courses.firstOrNull()?.id) }
    var examTab by remember { mutableIntStateOf(0) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var showConsent by remember { mutableStateOf(false) }

    val examPrepsFlow = remember(selectedCourseId) {
        val cid = selectedCourseId
        if (cid != null) viewModel.observeExamPreps(cid) else kotlinx.coroutines.flow.flowOf(emptyList())
    }
    val examPreps by examPrepsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Flashcard & Persiapan Ujian") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = examTab) {
                Tab(selected = examTab == 0, onClick = { examTab = 0 }, text = { Text("Flashcard (${flashcards.size})") })
                Tab(selected = examTab == 1, onClick = { examTab = 1 }, text = { Text("Persiapan UTS/UAS") })
            }

            if (statusMsg != null) {
                AssistChip(
                    onClick = { statusMsg = null },
                    label = { Text(statusMsg!!) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (examTab == 0) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (flashcards.isEmpty()) {
                        item {
                            Text(
                                "Belum ada flashcard. Buka sebuah Sesi Kuliah -> tab Lampiran -> buat kartu dari transkrip Anda.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    } else {
                        items(flashcards, key = { it.id }) { card ->
                            FlashcardItemCard(
                                card = card,
                                onMasteryDelta = { d -> viewModel.updateFlashcardMastery(card, d) },
                                onDelete = { viewModel.deleteFlashcard(card) }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (courses.isNotEmpty()) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(courses, key = { it.id }) { c ->
                                    FilterChip(
                                        selected = selectedCourseId == c.id,
                                        onClick = { selectedCourseId = c.id },
                                        label = { Text(c.title) }
                                    )
                                }
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        selectedCourseId?.let { cid ->
                                            viewModel.generateExamPrep(cid, "UTS", useGemini = false, consentGranted = false) { statusMsg = it }
                                        }
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) { Text("Rangkuman UTS Lokal") }
                                Button(
                                    onClick = {
                                        if (!cloudAiConsentGranted) showConsent = true
                                        else selectedCourseId?.let { cid ->
                                            viewModel.generateExamPrep(cid, "UAS", useGemini = true, consentGranted = true) { statusMsg = it }
                                        }
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) { Text("Latihan UAS (Gemini)") }
                            }
                        }
                    }

                    items(examPreps, key = { it.id }) { prep ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(prep.title, style = MaterialTheme.typography.titleMedium)
                                Text(prep.contentMarkdown, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConsent) {
        GeminiConsentDialog(
            onConfirm = { showConsent = false; onGrantCloudAiConsent() },
            onDismiss = { showConsent = false }
        )
    }
}

@Composable
private fun FlashcardItemCard(
    card: FlashcardEntity,
    onMasteryDelta: (Int) -> Unit,
    onDelete: () -> Unit
) {
    var showBack by remember { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (showBack) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.fillMaxWidth().clickable { showBack = !showBack }
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (showBack) "JAWABAN" else "PERTANYAAN",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
                Text("Penguasaan: ${card.masteryLevel}/3", style = MaterialTheme.typography.labelSmall)
            }
            Text(if (showBack) card.backAnswer else card.frontQuestion, style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onMasteryDelta(-1) }) { Text("Ulangi") }
                TextButton(onClick = { onMasteryDelta(1) }) { Text("Paham") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete) { Icon(Icons.Filled.DeleteOutline, contentDescription = "Hapus kartu") }
            }
        }
    }
}
