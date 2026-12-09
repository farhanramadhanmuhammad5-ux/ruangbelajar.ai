package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.RuangKuliahApplication
import com.example.data.preferences.AppSettings
import com.example.ui.components.GeminiConsentDialog
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.MainViewModel

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onOpenModelManager: () -> Unit,
    onOpenDictionary: () -> Unit,
    onOpenStudyTools: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val backupStatus by viewModel.backupStatus.collectAsStateWithLifecycle()
    var showConsentDialog by remember { mutableStateOf(false) }
    var showPhrasesDialog by remember { mutableStateOf(false) }

    val restoreZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) viewModel.restoreBackup(uri)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text("Pengaturan & Privasi", style = MaterialTheme.typography.headlineMedium)
        }

        if (backupStatus != null) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                        Text(backupStatus!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.clearBackupStatus() }) { Text("Tutup") }
                    }
                }
            }
        }

        // Offline Speech Models & ASR Engine
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Mesin Suara & Transkripsi Offline", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tier Whisper aktif: ${settings.selectedWhisperTier}. Unduh model secara eksplisit dengan pratinjau ukuran penyimpanan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("whisper-tiny", "whisper-base", "whisper-small").forEach { tier ->
                            FilterChip(
                                selected = settings.selectedWhisperTier == tier,
                                onClick = { viewModel.setWhisperTier(tier) },
                                label = { Text(tier.removePrefix("whisper-").replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    Button(
                        onClick = onOpenModelManager,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("open_model_manager_button")
                    ) {
                        Icon(Icons.Filled.DownloadForOffline, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Buka Manajer Model Offline")
                    }
                }
            }
        }

        // Opt-in Gemini AI Privacy Gate
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Asisten AI Cloud (Gemini Opt-In)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Audio mentah tetap 100% lokal. Hanya aktif jika Anda menyetujui pengiriman teks catatan ke Gemini.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.cloudAiConsentGranted,
                        onCheckedChange = { checked ->
                            if (checked) showConsentDialog = true else viewModel.setCloudAiConsent(false)
                        },
                        modifier = Modifier.testTag("cloud_ai_consent_switch")
                    )
                }
            }
        }

        // Theme Selector
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tampilan Tema", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeMode.SYSTEM to "Sistem",
                            ThemeMode.LIGHT to "Kertas Terang",
                            ThemeMode.DARK to "Gelap"
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        // Auto-Bookmark Trigger Phrases & Academic Tools
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Penanda Otomatis & Kamus", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Frasa aktif: ${settings.autoBookmarkPhrases.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { showPhrasesDialog = true }, modifier = Modifier.weight(1f)) {
                            Text("Ubah Frasa")
                        }
                        OutlinedButton(onClick = onOpenDictionary, modifier = Modifier.weight(1f)) {
                            Text("Kamus Akademik")
                        }
                    }
                    OutlinedButton(onClick = onOpenStudyTools, modifier = Modifier.fillMaxWidth()) {
                        Text("Flashcard & Persiapan UTS/UAS")
                    }
                }
            }
        }

        // Backup & Restore
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Cadangan & Pemulihan Data (ZIP)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Simpan seluruh database semester, transkrip, catatan, rekaman WAV, dan lampiran ke satu arsip ZIP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { viewModel.createAndShareBackup() }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text("Ekspor Cadangan")
                        }
                        OutlinedButton(
                            onClick = { restoreZipLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text("Pulihkan ZIP")
                        }
                    }
                }
            }
        }
    }

    if (showConsentDialog) {
        GeminiConsentDialog(
            onConfirm = { showConsentDialog = false; viewModel.setCloudAiConsent(true) },
            onDismiss = { showConsentDialog = false }
        )
    }

    if (showPhrasesDialog) {
        var raw by remember { mutableStateOf(settings.autoBookmarkPhrases.joinToString("\n")) }
        AlertDialog(
            onDismissRequest = { showPhrasesDialog = false },
            title = { Text("Frasa Penanda Otomatis (1 per baris)") },
            text = {
                OutlinedTextField(
                    value = raw,
                    onValueChange = { raw = it },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val list = raw.lines().map { it.trim() }.filter { it.isNotBlank() }
                    viewModel.setAutoBookmarkPhrases(list.ifEmpty { AppSettings.DEFAULT_AUTO_BOOKMARK_PHRASES })
                    showPhrasesDialog = false
                }) { Text("Simpan") }
            },
            dismissButton = { TextButton(onClick = { showPhrasesDialog = false }) { Text("Batal") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelManagerScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as RuangKuliahApplication
    val modelManager = app.modelManager
    val downloadStates by viewModel.modelDownloadStates.collectAsStateWithLifecycle()
    val resources = remember(downloadStates) { modelManager.getDeviceResourceStatus() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Manajer Model Offline") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Kapasitas Perangkat Anda", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "RAM Total: ${"%.1f".format(resources.totalRamGb)} GB • Penyimpanan Tersedia: ${resources.availableStorageMb} MB",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Model tidak pernah diunduh diam-diam. Unduh Silero VAD, Pyannote Segmentation, 3D-Speaker, dan salah satu tier Whisper Indonesia sesuai kapasitas perangkat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(modelManager.catalog, key = { it.id }) { spec ->
                val progress = downloadStates[spec.id]
                val installed = remember(progress, downloadStates) { modelManager.isModelInstalled(spec.id) }
                val installedMb = remember(installed, progress) { modelManager.getInstalledSizeMb(spec.id) }
                val lowRamWarning = resources.totalRamGb < spec.minRamGb

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(spec.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Ukuran ±${spec.estimatedSizeMb} MB • Min RAM ${spec.minRamGb} GB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (installed) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = MaterialTheme.shapes.extraSmall
                                ) {
                                    Text(
                                        "Terpasang (${installedMb} MB)",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Text(spec.description, style = MaterialTheme.typography.bodySmall)

                        if (lowRamWarning) {
                            Text(
                                "Peringatan: RAM perangkat (${"%.1f".format(resources.totalRamGb)} GB) di bawah rekomendasi ${spec.minRamGb} GB.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        if (progress?.isDownloading == true) {
                            LinearProgressIndicator(
                                progress = { progress.progressPercent / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("${progress.statusText} (${progress.progressPercent}%)", style = MaterialTheme.typography.labelSmall)
                        } else if (!progress?.error.isNullOrBlank()) {
                            Text(progress!!.error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.downloadModel(spec.id) },
                                enabled = progress?.isDownloading != true,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("download_model_${spec.id}")
                            ) {
                                Text(if (installed) "Unduh Ulang" else "Unduh (${spec.estimatedSizeMb} MB)")
                            }
                            if (installed) {
                                OutlinedButton(
                                    onClick = { viewModel.deleteModel(spec.id) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Hapus")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
