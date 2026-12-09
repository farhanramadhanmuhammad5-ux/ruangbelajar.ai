package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.*
import com.example.ui.components.*
import com.example.ui.theme.CourseColorPresets
import com.example.ui.viewmodel.CourseSortOption
import com.example.ui.viewmodel.CoursesViewModel

@Composable
fun CoursesScreen(
    viewModel: CoursesViewModel,
    onOpenCourseDetail: (Long) -> Unit
) {
    val semesters by viewModel.semesters.collectAsStateWithLifecycle()
    val selectedSemId by viewModel.selectedSemesterId.collectAsStateWithLifecycle()
    val courses by viewModel.courses.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val showArchived by viewModel.showArchived.collectAsStateWithLifecycle()

    var showSemesterDialog by remember { mutableStateOf(false) }
    var editingSemester by remember { mutableStateOf<SemesterEntity?>(null) }
    var showCourseDialog by remember { mutableStateOf(false) }
    var showClassDialog by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val activeSemId = selectedSemId ?: semesters.firstOrNull { !it.isArchived }?.id ?: semesters.firstOrNull()?.id
    val classesFlow = remember(activeSemId) {
        if (activeSemId != null) viewModel.observeClassesForSemester(activeSemId)
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }
    val classGroups by classesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (semesters.isEmpty()) showSemesterDialog = true else showCourseDialog = true
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(if (semesters.isEmpty()) "Buat Semester" else "Tambah Mata Kuliah") },
                modifier = Modifier.testTag("courses_fab")
            )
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Mata Kuliah Saya", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    Box {
                        IconButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.testTag("courses_sort_button")
                        ) {
                            Icon(Icons.Filled.Sort, contentDescription = "Urutkan mata kuliah")
                        }
                        DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                            CourseSortOption.entries.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text("Urutkan: ${opt.label}") },
                                    leadingIcon = {
                                        if (sortOption == opt) Icon(Icons.Filled.Check, contentDescription = null)
                                    },
                                    onClick = {
                                        viewModel.setSortOption(opt)
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(if (showArchived) "Sembunyikan Arsip Semester" else "Tampilkan Arsip Semester") },
                                onClick = {
                                    viewModel.toggleShowArchived(!showArchived)
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = { editingSemester = null; showSemesterDialog = true },
                        modifier = Modifier.testTag("add_semester_button")
                    ) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = "Kelola semester")
                    }
                }
            }

            // Semester Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedSemId == null,
                            onClick = { viewModel.selectSemester(null) },
                            label = { Text("Semua Semester") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                    items(semesters.filter { showArchived || !it.isArchived }, key = { it.id }) { sem ->
                        FilterChip(
                            selected = selectedSemId == sem.id,
                            onClick = { viewModel.selectSemester(sem.id) },
                            label = {
                                Text(
                                    if (sem.isArchived) "${sem.name} (Arsip)" else "${sem.name} ${sem.academicYear}",
                                    maxLines = 1
                                )
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { editingSemester = sem; showSemesterDialog = true },
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Ubah semester", modifier = Modifier.size(14.dp))
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            // Class quick row when a semester is active
            if (activeSemId != null) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Kelas (${classGroups.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { showClassDialog = true }) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tambah Kelas")
                        }
                    }
                    if (classGroups.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(classGroups, key = { it.id }) { cg ->
                                AssistChip(
                                    onClick = {},
                                    label = { Text("${cg.name}${if (cg.scheduleNote.isNotBlank()) " • ${cg.scheduleNote}" else ""}") }
                                )
                            }
                        }
                    }
                }
            }

            if (courses.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(Icons.Filled.School, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Belum ada mata kuliah", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Tambahkan semester dan mata kuliah Anda untuk mulai mengorganisir rekaman, transkrip, dan dokumen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(courses, key = { it.id }) { course ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenCourseDetail(course.id) }
                            .testTag("course_item_${course.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            CourseColorDot(course.colorHex, course.iconKey)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    if (course.code.isNotBlank()) "${course.code} — ${course.title}" else course.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (course.lecturerName.isNotBlank()) {
                                    Text(
                                        "Dosen: ${course.lecturerName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    "${course.recordingCount} rekaman • ${course.attachmentCount} lampiran",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Buka mata kuliah")
                        }
                    }
                }
            }
        }
    }

    if (showSemesterDialog) {
        SemesterEditorDialog(
            initial = editingSemester,
            onSave = { name, year ->
                val cur = editingSemester
                if (cur == null) viewModel.createSemester(name, year)
                else viewModel.updateSemester(cur.copy(name = name, academicYear = year))
                showSemesterDialog = false
            },
            onArchiveToggle = editingSemester?.let { sem ->
                { viewModel.toggleArchiveSemester(sem); showSemesterDialog = false }
            },
            onDelete = editingSemester?.let { sem ->
                { viewModel.deleteSemester(sem); showSemesterDialog = false }
            },
            onDismiss = { showSemesterDialog = false }
        )
    }

    if (showClassDialog && activeSemId != null) {
        var name by remember { mutableStateOf("") }
        var schedule by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showClassDialog = false },
            title = { Text("Tambah Kelas") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Kelas (mis. Kelas A)") }, singleLine = true)
                    OutlinedTextField(value = schedule, onValueChange = { schedule = it }, label = { Text("Jadwal / Ruang (opsional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) viewModel.createClassGroup(activeSemId, name, schedule)
                    showClassDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showClassDialog = false }) { Text("Batal") } }
        )
    }

    if (showCourseDialog && activeSemId != null) {
        CourseEditorDialog(
            semesters = semesters,
            initialSemesterId = activeSemId,
            classGroups = classGroups,
            initialCourse = null,
            onSave = { semId, clsId, code, title, lecturer, color, iconKey ->
                viewModel.createCourse(semId, clsId, code, title, lecturer, color, iconKey)
                showCourseDialog = false
            },
            onDismiss = { showCourseDialog = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailScreen(
    courseId: Long,
    viewModel: CoursesViewModel,
    onBack: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onRecordInCourse: (Long) -> Unit,
    onOpenAttachmentPreview: (AttachmentEntity) -> Unit
) {
    val course by viewModel.observeCourse(courseId).collectAsStateWithLifecycle(initialValue = null)
    val folders by viewModel.observeFolders(courseId).collectAsStateWithLifecycle(initialValue = emptyList())
    val sessions by viewModel.observeSessions(courseId).collectAsStateWithLifecycle(initialValue = emptyList())
    val attachments by viewModel.observeAttachments(courseId).collectAsStateWithLifecycle(initialValue = emptyList())
    val personalNotes by viewModel.observePersonalNotes(courseId).collectAsStateWithLifecycle(initialValue = emptyList())

    var currentFolderId by remember { mutableStateOf<Long?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showEditCourseDialog by remember { mutableStateOf(false) }
    var showPersonalNoteDialog by remember { mutableStateOf<PersonalNoteEntity?>(null) }
    var createPersonalNoteOpen by remember { mutableStateOf(false) }
    var editingAttachment by remember { mutableStateOf<AttachmentEntity?>(null) }
    var moveTarget by remember { mutableStateOf<Pair<String, Any>?>(null) } // "ATT" / "SESS" / "NOTE"
    var statusBanner by remember { mutableStateOf<String?>(null) }

    val safPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importDocument(courseId, null, currentFolderId, uri) { msg ->
                statusBanner = msg
            }
        }
    }

    val currentFolder = folders.firstOrNull { it.id == currentFolderId }
    val subFolders = folders.filter { it.parentFolderId == currentFolderId }
    val visibleSessions = sessions.filter { it.folderId == currentFolderId }
    val visibleAttachments = attachments.filter { it.folderId == currentFolderId }
    val visibleNotes = personalNotes.filter { it.folderId == currentFolderId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(course?.title ?: "Detail Mata Kuliah", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (currentFolder != null) {
                            Text("Folder: ${currentFolder.name}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (currentFolder != null) currentFolderId = currentFolder.parentFolderId else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(onClick = { showNewFolderDialog = true }) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = "Buat subfolder")
                    }
                    IconButton(onClick = {
                        safPicker.launch(arrayOf("*/*"))
                    }) {
                        Icon(Icons.Filled.AttachFile, contentDescription = "Impor dokumen")
                    }
                    IconButton(onClick = { showEditCourseDialog = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Ubah mata kuliah")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onRecordInCourse(courseId) },
                icon = { Icon(Icons.Filled.Mic, contentDescription = null) },
                text = { Text("Rekam Kuliah") },
                modifier = Modifier.testTag("course_detail_record_fab")
            )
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
            if (statusBanner != null) {
                item {
                    AssistChip(
                        onClick = { statusBanner = null },
                        label = { Text(statusBanner!!) },
                        leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) }
                    )
                }
            }

            // Quick Actions
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = { safPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Impor Dokumen")
                    }
                    OutlinedButton(
                        onClick = { createPersonalNoteOpen = true },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.NoteAdd, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Catatan Pribadi")
                    }
                }
            }

            // Subfolders
            if (subFolders.isNotEmpty()) {
                item { Text("Folder Materi", style = MaterialTheme.typography.titleMedium) }
                items(subFolders, key = { it.id }) { folder ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { currentFolderId = folder.id }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                            Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(12.dp))
                            Text(folder.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = { viewModel.deleteFolder(folder) }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Hapus folder")
                            }
                        }
                    }
                }
            }

            // Lecture Sessions
            item { Text("Sesi Kuliah & Rekaman (${visibleSessions.size})", style = MaterialTheme.typography.titleMedium) }
            if (visibleSessions.isEmpty()) {
                item {
                    Text(
                        "Belum ada rekaman pada folder ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(visibleSessions, key = { it.id }) { session ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSession(session.id) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                            Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(session.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${formatIndonesianDate(session.recordedAt)} • ${formatDurationMs(session.durationMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            ProcessingStatusBadge(session.processingStatus)
                            IconButton(onClick = { moveTarget = "SESS" to session }) {
                                Icon(Icons.Filled.DriveFileMove, contentDescription = "Pindah folder")
                            }
                        }
                    }
                }
            }

            // Attachments
            item { Text("Dokumen & Lampiran (${visibleAttachments.size})", style = MaterialTheme.typography.titleMedium) }
            items(visibleAttachments, key = { it.id }) { att ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenAttachmentPreview(att) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                        Icon(Icons.Filled.Description, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(att.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${att.formatLabel} • ${formatFileSize(att.sizeBytes)} • ${formatIndonesianDate(att.importedAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (att.userNotes.isNotBlank()) {
                                Text("Catatan: ${att.userNotes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = { editingAttachment = att }) {
                            Icon(Icons.Filled.EditNote, contentDescription = "Ubah nama dan catatan lampiran")
                        }
                        IconButton(onClick = { moveTarget = "ATT" to att }) {
                            Icon(Icons.Filled.DriveFileMove, contentDescription = "Pindah folder")
                        }
                    }
                }
            }

            // Personal Notes
            item { Text("Catatan Pribadi (${visibleNotes.size})", style = MaterialTheme.typography.titleMedium) }
            items(visibleNotes, key = { it.id }) { note ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPersonalNoteDialog = note }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                        Icon(Icons.Filled.StickyNote2, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(note.title, style = MaterialTheme.typography.titleSmall)
                            Text(note.content, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { moveTarget = "NOTE" to note }) {
                            Icon(Icons.Filled.DriveFileMove, contentDescription = "Pindah folder")
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Buat Folder Materi") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Folder") }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) viewModel.createFolder(courseId, currentFolderId, name)
                    showNewFolderDialog = false
                }) { Text("Buat") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Batal") } }
        )
    }

    if (showEditCourseDialog && course != null) {
        val c = course!!
        CourseEditorDialog(
            semesters = emptyList(),
            initialSemesterId = c.semesterId,
            classGroups = emptyList(),
            initialCourse = c,
            onSave = { _, _, code, title, lecturer, color, iconKey ->
                viewModel.updateCourse(c.copy(code = code, title = title, lecturerName = lecturer, colorHex = color, iconKey = iconKey))
                showEditCourseDialog = false
            },
            onDelete = {
                viewModel.deleteCourseById(c.id)
                showEditCourseDialog = false
                onBack()
            },
            onDismiss = { showEditCourseDialog = false }
        )
    }

    if (createPersonalNoteOpen || showPersonalNoteDialog != null) {
        val existing = showPersonalNoteDialog
        var title by remember { mutableStateOf(existing?.title ?: "") }
        var content by remember { mutableStateOf(existing?.content ?: "") }
        AlertDialog(
            onDismissRequest = { createPersonalNoteOpen = false; showPersonalNoteDialog = null },
            title = { Text(if (existing == null) "Catatan Pribadi Baru" else "Sunting Catatan Pribadi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Judul") }, singleLine = true)
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Isi Catatan") }, minLines = 4)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (title.isNotBlank() || content.isNotBlank()) {
                        viewModel.savePersonalNote(courseId, null, existing?.folderId ?: currentFolderId, existing?.id ?: 0L, title.ifBlank { "Catatan" }, content)
                    }
                    createPersonalNoteOpen = false; showPersonalNoteDialog = null
                }) { Text("Simpan") }
            },
            dismissButton = {
                Row {
                    if (existing != null) {
                        TextButton(onClick = {
                            viewModel.deletePersonalNote(existing)
                            createPersonalNoteOpen = false; showPersonalNoteDialog = null
                        }) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = { createPersonalNoteOpen = false; showPersonalNoteDialog = null }) { Text("Batal") }
                }
            }
        )
    }

    if (editingAttachment != null) {
        val att = editingAttachment!!
        var fileName by remember { mutableStateOf(att.fileName) }
        var notes by remember { mutableStateOf(att.userNotes) }
        AlertDialog(
            onDismissRequest = { editingAttachment = null },
            title = { Text("Kelola Lampiran") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = fileName, onValueChange = { fileName = it }, label = { Text("Nama Berkas") }, singleLine = true)
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan / Penjelasan Pribadi") }, minLines = 3)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameOrAnnotateAttachment(att, fileName.ifBlank { att.fileName }, notes)
                    editingAttachment = null
                }) { Text("Simpan") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { viewModel.deleteAttachment(att); editingAttachment = null }) {
                        Text("Hapus", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { editingAttachment = null }) { Text("Batal") }
                }
            }
        )
    }

    if (moveTarget != null) {
        val (kind, obj) = moveTarget!!
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text("Pindahkan ke Folder") },
            text = {
                Column {
                    ListItem(
                        headlineContent = { Text("Folder Utama Mata Kuliah") },
                        leadingContent = { Icon(Icons.Filled.Home, contentDescription = null) },
                        modifier = Modifier.clickable {
                            when (kind) {
                                "ATT" -> viewModel.moveAttachmentToFolder(obj as AttachmentEntity, null)
                                "SESS" -> viewModel.moveSessionToFolder(obj as LectureSessionEntity, null)
                                "NOTE" -> viewModel.movePersonalNoteToFolder(obj as PersonalNoteEntity, null)
                            }
                            moveTarget = null
                        }
                    )
                    folders.forEach { folder ->
                        ListItem(
                            headlineContent = { Text(folder.name) },
                            leadingContent = { Icon(Icons.Filled.Folder, contentDescription = null) },
                            modifier = Modifier.clickable {
                                when (kind) {
                                    "ATT" -> viewModel.moveAttachmentToFolder(obj as AttachmentEntity, folder.id)
                                    "SESS" -> viewModel.moveSessionToFolder(obj as LectureSessionEntity, folder.id)
                                    "NOTE" -> viewModel.movePersonalNoteToFolder(obj as PersonalNoteEntity, folder.id)
                                }
                                moveTarget = null
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moveTarget = null }) { Text("Tutup") } }
        )
    }
}

@Composable
private fun SemesterEditorDialog(
    initial: SemesterEntity?,
    onSave: (String, String) -> Unit,
    onArchiveToggle: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "Semester Ganjil") }
    var year by remember { mutableStateOf(initial?.academicYear ?: "2026/2027") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Semester Baru" else "Kelola Semester") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Semester") }, singleLine = true)
                OutlinedTextField(value = year, onValueChange = { year = it }, label = { Text("Tahun Akademik") }, singleLine = true)
                if (onArchiveToggle != null && initial != null) {
                    OutlinedButton(onClick = onArchiveToggle, modifier = Modifier.fillMaxWidth()) {
                        Text(if (initial.isArchived) "Aktifkan Kembali dari Arsip" else "Arsipkan Semester Selesai")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { if (name.isNotBlank()) onSave(name, year) }) { Text("Simpan") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("Batal") }
            }
        }
    )
}

@Composable
private fun CourseEditorDialog(
    semesters: List<SemesterEntity>,
    initialSemesterId: Long,
    classGroups: List<ClassGroupEntity>,
    initialCourse: CourseEntity?,
    onSave: (Long, Long?, String, String, String, Long, String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var selectedSemId by remember { mutableStateOf(initialSemesterId) }
    var selectedClassId by remember { mutableStateOf(initialCourse?.classGroupId) }
    var code by remember { mutableStateOf(initialCourse?.code ?: "") }
    var title by remember { mutableStateOf(initialCourse?.title ?: "") }
    var lecturer by remember { mutableStateOf(initialCourse?.lecturerName ?: "") }
    var colorHex by remember { mutableStateOf(initialCourse?.colorHex ?: CourseColorPresets[0]) }
    var iconKey by remember { mutableStateOf(initialCourse?.iconKey ?: "book") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialCourse == null) "Tambah Mata Kuliah" else "Sunting Mata Kuliah") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Kode (mis. HKM201)") }, singleLine = true)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nama Mata Kuliah") }, singleLine = true)
                OutlinedTextField(value = lecturer, onValueChange = { lecturer = it }, label = { Text("Nama Dosen Pengampu") }, singleLine = true)
                if (classGroups.isNotEmpty()) {
                    Text("Kelas", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(classGroups) { cg ->
                            FilterChip(
                                selected = selectedClassId == cg.id,
                                onClick = { selectedClassId = if (selectedClassId == cg.id) null else cg.id },
                                label = { Text(cg.name) }
                            )
                        }
                    }
                }
                Text("Warna & Ikon", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CourseColorPresets) { preset ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(preset))
                                .border(
                                    width = if (colorHex == preset) 3.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                )
                                .clickable { colorHex = preset }
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AvailableCourseIcons) { (key, label) ->
                        FilterChip(
                            selected = iconKey == key,
                            onClick = { iconKey = key },
                            label = { Text(label) },
                            leadingIcon = { Icon(courseIconForKey(key), contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (title.isNotBlank()) onSave(selectedSemId, selectedClassId, code, title, lecturer, colorHex, iconKey) },
                modifier = Modifier.testTag("save_course_button")
            ) { Text("Simpan") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("Batal") }
            }
        }
    )
}
