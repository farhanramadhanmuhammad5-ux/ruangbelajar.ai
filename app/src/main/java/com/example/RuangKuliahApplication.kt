package com.example

import android.app.Application
import com.example.ai.cloud.AcademicAiManager
import com.example.ai.speech.ModelDownloadManager
import com.example.ai.speech.SherpaOnnxSpeechEngine
import com.example.data.export.ExportAndBackupManager
import com.example.data.files.DocumentStorageManager
import com.example.data.local.RuangKuliahDatabase
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.RuangKuliahRepository

class RuangKuliahApplication : Application() {
    val database: RuangKuliahDatabase by lazy { RuangKuliahDatabase.getInstance(this) }
    val storageManager: DocumentStorageManager by lazy { DocumentStorageManager(this) }
    val preferences: AppPreferencesRepository by lazy { AppPreferencesRepository(this) }
    val repository: RuangKuliahRepository by lazy { RuangKuliahRepository(database, storageManager) }
    val modelManager: ModelDownloadManager by lazy { ModelDownloadManager(this) }
    val speechEngine: SherpaOnnxSpeechEngine by lazy { SherpaOnnxSpeechEngine(modelManager) }
    val academicAiManager: AcademicAiManager by lazy { AcademicAiManager() }
    val exportManager: ExportAndBackupManager by lazy {
        ExportAndBackupManager(this, database, storageManager)
    }
}
