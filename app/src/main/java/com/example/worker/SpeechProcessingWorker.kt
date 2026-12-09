package com.example.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.example.R
import com.example.RuangKuliahApplication
import com.example.data.local.entity.BookmarkEntity
import com.example.data.local.entity.LectureProcessingStatus
import com.example.data.local.entity.ProcessingJobEntity
import kotlinx.coroutines.flow.first
import java.io.File

class SpeechProcessingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_SESSION_ID = "session_id"
        const val KEY_MODE = "mode"
        const val MODE_DIARIZE = "DIARIZE"
        const val MODE_TRANSCRIBE = "TRANSCRIBE"

        private const val CHANNEL_ID = "ruangkuliah_processing_channel"
        private const val NOTIF_ID = 4202

        fun enqueueDiarization(context: Context, sessionId: Long) {
            val request = OneTimeWorkRequestBuilder<SpeechProcessingWorker>()
                .setInputData(
                    workDataOf(
                        KEY_SESSION_ID to sessionId,
                        KEY_MODE to MODE_DIARIZE
                    )
                )
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "speech_session_$sessionId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun enqueueTranscription(context: Context, sessionId: Long) {
            val request = OneTimeWorkRequestBuilder<SpeechProcessingWorker>()
                .setInputData(
                    workDataOf(
                        KEY_SESSION_ID to sessionId,
                        KEY_MODE to MODE_TRANSCRIBE
                    )
                )
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "speech_session_$sessionId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    override suspend fun doWork(): Result {
        val sessionId = inputData.getLong(KEY_SESSION_ID, -1L)
        val mode = inputData.getString(KEY_MODE) ?: MODE_DIARIZE
        if (sessionId <= 0L) return Result.failure()

        val app = applicationContext as RuangKuliahApplication
        val repo = app.repository
        val session = repo.getSessionById(sessionId) ?: return Result.failure()
        val recording = repo.getRecordingForSession(sessionId) ?: return Result.failure()
        val audioFile = File(recording.filePath)
        if (!audioFile.exists()) {
            repo.upsertProcessingJob(
                ProcessingJobEntity(
                    sessionId = sessionId,
                    stage = "ERROR",
                    progressPercent = 0,
                    statusMessage = "Berkas audio tidak ditemukan",
                    errorMessage = "File audio rekaman hilang dari penyimpanan lokal."
                )
            )
            return Result.failure()
        }

        createChannel()
        runCatching {
            setForeground(createForegroundInfo("Memproses kuliah: ${session.title}", 5))
        }

        return try {
            repo.updateSession(session.copy(processingStatus = LectureProcessingStatus.PROCESSING.name))

            if (mode == MODE_DIARIZE) {
                val savedCourseProfiles = repo.getReusableCourseProfiles(session.courseId)
                val diarResult = app.speechEngine.runSpeakerDiarization(
                    audioFile = audioFile,
                    sessionId = sessionId,
                    courseId = session.courseId,
                    savedCourseProfiles = savedCourseProfiles
                ) { pct, msg ->
                    runCatching { setForegroundAsync(createForegroundInfo(msg, pct)) }
                    repo.upsertProcessingJobBlocking(sessionId, "DIARIZATION", pct, msg)
                }

                val insertedSpeakers = repo.replaceSpeakersForSession(sessionId, diarResult.speakers)
                val boundSegments = diarResult.segments.map { seg ->
                    val matched = insertedSpeakers.firstOrNull { it.displayName == seg.speakerClusterLabel }
                    seg.copy(speakerProfileId = matched?.id)
                }
                repo.replaceSegmentsForSession(sessionId, session.courseId, session.title, boundSegments)

                repo.updateSession(
                    session.copy(processingStatus = LectureProcessingStatus.NEEDS_SPEAKER_SELECTION.name)
                )
                repo.upsertProcessingJob(
                    ProcessingJobEntity(
                        sessionId = sessionId,
                        stage = "DIARIZATION",
                        progressPercent = 100,
                        statusMessage = "Pilih suara dosen untuk mulai transkripsi."
                    )
                )
            } else {
                val speakers = repo.getSpeakersForSession(sessionId)
                val selectedSpeaker = speakers.firstOrNull { it.id == session.selectedSpeakerId }
                    ?: speakers.firstOrNull { it.isLecturer }
                    ?: speakers.firstOrNull()
                    ?: error("Belum ada kandidat pembicara yang dipilih.")

                val segments = repo.getSegmentsForSession(sessionId)
                val settings = app.preferences.settingsFlow.first()
                val dictionary = repo.getDictionaryForCourse(session.courseId)

                val transcribed = app.speechEngine.transcribeLecturerSegments(
                    audioFile = audioFile,
                    whisperTierId = settings.selectedWhisperTier,
                    segments = segments,
                    selectedSpeaker = selectedSpeaker,
                    dictionaryEntries = dictionary,
                    onSegmentTranscribed = { _ -> },
                    onProgress = { pct, msg ->
                        runCatching { setForegroundAsync(createForegroundInfo(msg, pct)) }
                        repo.upsertProcessingJobBlocking(sessionId, "TRANSCRIPTION", pct, msg)
                    }
                )

                repo.replaceSegmentsForSession(sessionId, session.courseId, session.title, transcribed)

                // Auto-Bookmark scanning against configurable phrases
                val autoTriggers = settings.autoBookmarkPhrases
                val autoBookmarks = mutableListOf<BookmarkEntity>()
                transcribed.filter { it.isLecturerSegment }.forEach { seg ->
                    val hit = autoTriggers.firstOrNull { phrase ->
                        phrase.isNotBlank() && seg.text.contains(phrase, ignoreCase = true)
                    }
                    if (hit != null) {
                        autoBookmarks += BookmarkEntity(
                            sessionId = sessionId,
                            timestampMs = seg.startMs,
                            label = "Otomatis: \"$hit\"",
                            isAutoDetected = true,
                            triggerPhrase = hit
                        )
                    }
                }
                if (autoBookmarks.isNotEmpty()) {
                    repo.replaceAutoBookmarks(sessionId, autoBookmarks)
                }

                // Generate honest local structured academic note immediately
                repo.upsertProcessingJob(
                    ProcessingJobEntity(
                        sessionId = sessionId,
                        stage = "STRUCTURING",
                        progressPercent = 95,
                        statusMessage = "Menyusun catatan akademik terstruktur..."
                    )
                )
                val course = repo.getCourseById(session.courseId)
                val structuredNote = app.academicAiManager.buildLocalStructuredNote(
                    session = session,
                    course = course,
                    segments = transcribed
                )
                repo.saveStructuredNote(session.courseId, structuredNote)

                repo.updateSession(
                    session.copy(
                        processingStatus = LectureProcessingStatus.COMPLETED.name,
                        notesSource = "OFFLINE_LOCAL"
                    )
                )
                repo.upsertProcessingJob(
                    ProcessingJobEntity(
                        sessionId = sessionId,
                        stage = "DONE",
                        progressPercent = 100,
                        statusMessage = "Transkripsi & catatan selesai."
                    )
                )
            }
            Result.success()
        } catch (e: Exception) {
            val prevJob = repo.getProcessingJob(sessionId)
            repo.updateSession(session.copy(processingStatus = LectureProcessingStatus.FAILED.name))
            repo.upsertProcessingJob(
                ProcessingJobEntity(
                    sessionId = sessionId,
                    stage = "ERROR",
                    progressPercent = 0,
                    statusMessage = "Pemrosesan terhenti",
                    errorMessage = e.localizedMessage ?: "Kesalahan tidak diketahui saat memproses audio.",
                    retryCount = (prevJob?.retryCount ?: 0) + 1
                )
            )
            Result.failure()
        }
    }

    private fun com.example.data.repository.RuangKuliahRepository.upsertProcessingJobBlocking(
        sessionId: Long,
        stage: String,
        pct: Int,
        msg: String
    ) {
        kotlinx.coroutines.runBlocking {
            upsertProcessingJob(
                ProcessingJobEntity(
                    sessionId = sessionId,
                    stage = stage,
                    progressPercent = pct,
                    statusMessage = msg
                )
            )
        }
    }

    private fun createChannel() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            applicationContext.getString(R.string.processing_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = applicationContext.getString(R.string.processing_channel_desc)
        }
        nm.createNotificationChannel(channel)
    }

    private fun createForegroundInfo(text: String, progress: Int): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("RuangKuliah AI")
            .setContentText(text)
            .setProgress(100, progress, false)
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIF_ID, notification)
        }
    }
}
