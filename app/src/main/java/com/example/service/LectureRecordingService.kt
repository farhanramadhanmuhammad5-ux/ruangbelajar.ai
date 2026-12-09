package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.StatFs
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.RuangKuliahApplication
import com.example.audio.WavFileUtils
import com.example.data.local.entity.LectureProcessingStatus
import kotlinx.coroutines.*
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.sqrt

class LectureRecordingService : Service() {

    companion object {
        const val CHANNEL_ID = "ruangkuliah_recording_channel"
        const val NOTIFICATION_ID = 4101

        const val ACTION_START = "com.example.action.RECORD_START"
        const val ACTION_PAUSE = "com.example.action.RECORD_PAUSE"
        const val ACTION_RESUME = "com.example.action.RECORD_RESUME"
        const val ACTION_BOOKMARK = "com.example.action.RECORD_BOOKMARK"
        const val ACTION_STOP = "com.example.action.RECORD_STOP"

        const val EXTRA_COURSE_ID = "extra_course_id"
        const val EXTRA_TITLE = "extra_title"

        private const val MIN_FREE_STORAGE_BYTES = 80L * 1024L * 1024L
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordingJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    @Volatile
    private var isPaused = false

    @Volatile
    private var isRunning = false

    private var currentSessionId: Long = -1L
    private var currentCourseId: Long = -1L
    private var currentFile: File? = null
    private var totalAudioBytes: Long = 0L

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isRunning && !isPaused) {
                    pauseRecordingInternal("Dijeda otomatis (panggilan/audio lain aktif)")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val courseId = intent.getLongExtra(EXTRA_COURSE_ID, -1L)
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Sesi Kuliah"
                if (courseId > 0L && (!isRunning || RecordingStateHolder.state.value.phase == RecordingPhase.ERROR)) {
                    startRecordingInternal(courseId, title)
                }
            }
            ACTION_PAUSE -> pauseRecordingInternal("Perekaman dijeda")
            ACTION_RESUME -> resumeRecordingInternal()
            ACTION_BOOKMARK -> addQuickBookmark()
            ACTION_STOP -> stopRecordingInternal()
        }
        return START_NOT_STICKY
    }

    private fun startRecordingInternal(courseId: Long, title: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            RecordingStateHolder.update {
                it.copy(phase = RecordingPhase.ERROR, errorMessage = "Izin mikrofon belum diberikan.")
            }
            stopSelf()
            return
        }

        val app = application as RuangKuliahApplication
        val recordingsDir = app.storageManager.recordingsDir
        val stat = StatFs(recordingsDir.absolutePath)
        if (stat.availableBytes < MIN_FREE_STORAGE_BYTES) {
            RecordingStateHolder.update {
                it.copy(
                    phase = RecordingPhase.ERROR,
                    errorMessage = "Penyimpanan hampir penuh (<80 MB). Kosongkan ruang sebelum merekam."
                )
            }
            stopSelf()
            return
        }

        val outFile = File(recordingsDir, "kuliah_${System.currentTimeMillis()}.wav")
        currentFile = outFile
        currentCourseId = courseId
        totalAudioBytes = 0L
        isPaused = false
        isRunning = true

        // Promote to microphone foreground service immediately
        val initialNotif = buildNotification(title, "Menyiapkan mikrofon...", isPaused = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotif)
        }

        acquireWakeLock()
        requestAudioFocus()

        recordingJob = serviceScope.launch {
            try {
                val (sessionId, _) = app.repository.createLectureSessionWithAudio(
                    courseId = courseId,
                    folderId = null,
                    title = title,
                    filePath = outFile.absolutePath,
                    sampleRate = WavFileUtils.SAMPLE_RATE,
                    status = LectureProcessingStatus.RECORDING
                )
                currentSessionId = sessionId
                app.preferences.saveRecordingCheckpoint(sessionId, courseId, outFile.absolutePath)

                RecordingStateHolder.update {
                    RecordingLiveState(
                        phase = RecordingPhase.RECORDING,
                        sessionId = sessionId,
                        courseId = courseId,
                        lectureTitle = title,
                        filePath = outFile.absolutePath,
                        elapsedMs = 0L,
                        waveformSamples = emptyList(),
                        statusMessage = "Merekam aktif"
                    )
                }

                RandomAccessFile(outFile, "rw").use { raf ->
                    WavFileUtils.writeWavHeader(raf, 0L)
                }

                val minBuffer = AudioRecord.getMinBufferSize(
                    WavFileUtils.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    WavFileUtils.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuffer * 2
                )

                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder.release()
                    throw IllegalStateException("Mikrofon sedang digunakan aplikasi lain atau tidak tersedia.")
                }

                audioRecord = recorder
                recorder.startRecording()

                val pcmBuffer = ByteArray(3200) // ~100ms at 16kHz 16-bit mono
                var lastHeaderFlushMs = System.currentTimeMillis()
                var lastNotifUpdateMs = System.currentTimeMillis()

                BufferedOutputStream(FileOutputStream(outFile, true), 16 * 1024).use { bos ->
                    while (isRunning && currentCoroutineContext().isActive) {
                        if (isPaused) {
                            delay(120)
                            continue
                        }
                        val bytesRead = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                        if (bytesRead > 0) {
                            bos.write(pcmBuffer, 0, bytesRead)
                            totalAudioBytes += bytesRead

                            val amp = computeNormalizedAmplitude(pcmBuffer, bytesRead)
                            val elapsedMs = (totalAudioBytes * 1000L) / (WavFileUtils.SAMPLE_RATE * 2L)

                            RecordingStateHolder.update { prev ->
                                val updatedWave = (prev.waveformSamples + amp).takeLast(72)
                                prev.copy(
                                    phase = RecordingPhase.RECORDING,
                                    elapsedMs = elapsedMs,
                                    waveformSamples = updatedWave,
                                    statusMessage = "Merekam aktif"
                                )
                            }

                            val now = System.currentTimeMillis()
                            if (now - lastHeaderFlushMs >= 3000L) {
                                bos.flush()
                                RandomAccessFile(outFile, "rw").use { raf ->
                                    WavFileUtils.writeWavHeader(raf, totalAudioBytes)
                                }
                                // Check storage headroom periodically
                                val free = StatFs(recordingsDir.absolutePath).availableBytes
                                if (free < MIN_FREE_STORAGE_BYTES) {
                                    pauseRecordingInternal("Dijeda: ruang penyimpanan tersisa < 80 MB")
                                }
                                lastHeaderFlushMs = now
                            }

                            if (now - lastNotifUpdateMs >= 1000L) {
                                updateNotification(title, "Merekam • ${formatDuration(elapsedMs)}", isPaused = false)
                                lastNotifUpdateMs = now
                            }
                        } else if (bytesRead < 0) {
                            pauseRecordingInternal("Mikrofon terputus sementara (kode $bytesRead)")
                            delay(300)
                        }
                    }
                    bos.flush()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                isRunning = false
                RecordingStateHolder.update {
                    it.copy(
                        phase = RecordingPhase.ERROR,
                        errorMessage = e.localizedMessage ?: "Gagal merekam audio."
                    )
                }
                withContext(Dispatchers.Main) {
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    stopSelf()
                }
            } finally {
                cleanupRecorderResources()
            }
        }
    }

    private fun pauseRecordingInternal(reason: String) {
        if (!isRunning || isPaused) return
        isPaused = true
        runCatching { audioRecord?.stop() }
        val elapsed = RecordingStateHolder.state.value.elapsedMs
        val title = RecordingStateHolder.state.value.lectureTitle
        RecordingStateHolder.update {
            it.copy(phase = RecordingPhase.PAUSED, statusMessage = reason)
        }
        updateNotification(title, "$reason • ${formatDuration(elapsed)}", isPaused = true)
    }

    private fun resumeRecordingInternal() {
        if (!isRunning || !isPaused) return
        isPaused = false
        runCatching { audioRecord?.startRecording() }
        val elapsed = RecordingStateHolder.state.value.elapsedMs
        val title = RecordingStateHolder.state.value.lectureTitle
        RecordingStateHolder.update {
            it.copy(phase = RecordingPhase.RECORDING, statusMessage = "Merekam aktif")
        }
        updateNotification(title, "Merekam • ${formatDuration(elapsed)}", isPaused = false)
    }

    private fun addQuickBookmark() {
        val sessionId = currentSessionId
        if (sessionId <= 0L) return
        val timestamp = RecordingStateHolder.state.value.elapsedMs
        val app = application as RuangKuliahApplication
        serviceScope.launch {
            val count = RecordingStateHolder.state.value.bookmarkCount + 1
            app.repository.addBookmark(
                sessionId = sessionId,
                timestampMs = timestamp,
                label = "Penanda #$count (${formatDuration(timestamp)})",
                isAutoDetected = false
            )
            RecordingStateHolder.update {
                it.copy(
                    bookmarkCount = count,
                    statusMessage = "Penanda ditambahkan di ${formatDuration(timestamp)}"
                )
            }
        }
    }

    private fun stopRecordingInternal() {
        if (!isRunning) {
            stopSelf()
            return
        }
        isRunning = false
        val sessionId = currentSessionId
        val outFile = currentFile
        val app = application as RuangKuliahApplication

        serviceScope.launch {
            recordingJob?.join()
            if (outFile != null && outFile.exists() && sessionId > 0L) {
                val durationMs = WavFileUtils.finalizeOrRecoverWavFile(outFile)
                app.repository.getSessionById(sessionId)?.let { session ->
                    app.repository.updateSession(
                        session.copy(
                            durationMs = durationMs,
                            processingStatus = LectureProcessingStatus.RECORDED.name
                        )
                    )
                }
                app.repository.getRecordingForSession(sessionId)?.let { rec ->
                    app.repository.updateRecording(
                        rec.copy(
                            fileSizeBytes = outFile.length(),
                            isFinalized = true
                        )
                    )
                }
            }
            app.preferences.clearRecordingCheckpoint()
            RecordingStateHolder.update {
                it.copy(
                    phase = RecordingPhase.IDLE,
                    statusMessage = "Rekaman tersimpan"
                )
            }
            withContext(Dispatchers.Main) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun cleanupRecorderResources() {
        runCatching {
            audioRecord?.stop()
        }
        runCatching {
            audioRecord?.release()
        }
        audioRecord = null
        abandonAudioFocus()
        releaseWakeLock()
    }

    private fun computeNormalizedAmplitude(pcm: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < length) {
            val low = pcm[i].toInt() and 0xFF
            val high = pcm[i + 1].toInt()
            val sample = (high shl 8) or low
            val norm = abs(sample) / 32768.0
            sumSq += norm * norm
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sumSq / count).toFloat()
        return (rms * 3.5f).coerceIn(0.03f, 1.0f)
    }

    private fun requestAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()
        audioFocusRequest = req
        am.requestAudioFocus(req)
    }

    private fun abandonAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RuangKuliahAI:RecordingWakeLock").apply {
            acquire(4 * 60 * 60 * 1000L) // max 4 hours safety timeout
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.recording_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.recording_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun updateNotification(title: String, contentText: String, isPaused: Boolean) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(title, contentText, isPaused))
    }

    private fun buildNotification(title: String, contentText: String, isPaused: Boolean): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleAction = if (isPaused) {
            NotificationCompat.Action(
                android.R.drawable.ic_media_play,
                "Lanjut",
                PendingIntent.getService(
                    this,
                    1,
                    Intent(this, LectureRecordingService::class.java).setAction(ACTION_RESUME),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        } else {
            NotificationCompat.Action(
                android.R.drawable.ic_media_pause,
                "Jeda",
                PendingIntent.getService(
                    this,
                    1,
                    Intent(this, LectureRecordingService::class.java).setAction(ACTION_PAUSE),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }

        val bookmarkAction = NotificationCompat.Action(
            android.R.drawable.btn_star_big_on,
            "Tandai",
            PendingIntent.getService(
                this,
                2,
                Intent(this, LectureRecordingService::class.java).setAction(ACTION_BOOKMARK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val stopAction = NotificationCompat.Action(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop",
            PendingIntent.getService(
                this,
                3,
                Intent(this, LectureRecordingService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(toggleAction)
            .addAction(bookmarkAction)
            .addAction(stopAction)
            .build()
    }

    override fun onDestroy() {
        isRunning = false
        serviceScope.cancel()
        cleanupRecorderResources()
        super.onDestroy()
    }

    private fun formatDuration(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) "%02d:%02d:%02d".format(hours, minutes, seconds)
        else "%02d:%02d".format(minutes, seconds)
    }
}
