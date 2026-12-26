package com.auriscut.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.auriscut.app.MainActivity
import com.auriscut.app.R
import com.auriscut.app.data.model.ExportSettings
import com.auriscut.app.data.model.Project
import com.auriscut.app.engine.MediaExportEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

data class BackgroundExportStatus(
    val isExporting: Boolean = false,
    val projectId: String? = null,
    val projectName: String = "",
    val progress: Float = 0f,
    val outputFile: File? = null,
    val error: String? = null,
    val wasCanceled: Boolean = false
)

/**
 * Shared process-level state bus bridging [BackgroundExportService] and Editor/Export ViewModels.
 */
object ExportServiceBus {
    private val _status = MutableStateFlow(BackgroundExportStatus())
    val status: StateFlow<BackgroundExportStatus> = _status.asStateFlow()

    @Volatile
    internal var pendingProject: Project? = null

    @Volatile
    internal var pendingSettings: ExportSettings? = null

    internal fun update(transform: (BackgroundExportStatus) -> BackgroundExportStatus) {
        _status.value = transform(_status.value)
    }

    fun startExport(context: Context, project: Project, settings: ExportSettings) {
        pendingProject = project
        pendingSettings = settings
        _status.value = BackgroundExportStatus(
            isExporting = true,
            projectId = project.id,
            projectName = project.name,
            progress = 0.02f,
            outputFile = null,
            error = null,
            wasCanceled = false
        )
        val intent = Intent(context, BackgroundExportService::class.java).apply {
            action = BackgroundExportService.ACTION_START_EXPORT
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun requestCancel(context: Context) {
        val intent = Intent(context, BackgroundExportService::class.java).apply {
            action = BackgroundExportService.ACTION_CANCEL_EXPORT
        }
        runCatching { context.startService(intent) }
    }
}

/**
 * Foreground Service hosting background video rendering with a live progress bar
 * and a system-shade Cancel action button.
 */
class BackgroundExportService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var exportJob: Job? = null
    private var lastNotifiedPercent = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_EXPORT -> {
                handleCancelExport()
                return START_NOT_STICKY
            }

            ACTION_START_EXPORT -> {
                val project = ExportServiceBus.pendingProject
                val settings = ExportServiceBus.pendingSettings
                if (project == null || settings == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundExport(project, settings)
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundExport(project: Project, settings: ExportSettings) {
        exportJob?.cancel()
        lastNotifiedPercent = -1

        val initialNotification = buildProgressNotification(
            title = "Exporting ${project.name.ifBlank { "video" }}",
            subtitle = "${settings.resolution.label} · ${settings.frameRate.fps} fps · Preparing…",
            percent = 0
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID_PROGRESS,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID_PROGRESS, initialNotification)
        }

        val notifManager = getSystemService(NotificationManager::class.java)

        exportJob = serviceScope.launch {
            try {
                val outcome = MediaExportEngine.exportProject(
                    context = applicationContext,
                    project = project,
                    settings = settings,
                    onProgress = { progress ->
                        val clamped = progress.coerceIn(0f, 1f)
                        val pct = (clamped * 100f).roundToInt().coerceIn(0, 100)
                        ExportServiceBus.update {
                            it.copy(isExporting = true, progress = clamped)
                        }
                        if (pct != lastNotifiedPercent && (pct % 2 == 0 || pct == 100)) {
                            lastNotifiedPercent = pct
                            notifManager.notify(
                                NOTIFICATION_ID_PROGRESS,
                                buildProgressNotification(
                                    title = "Exporting ${project.name.ifBlank { "video" }}",
                                    subtitle = "${settings.resolution.label} · ${settings.frameRate.fps} fps · $pct%",
                                    percent = pct
                                )
                            )
                        }
                    }
                )

                ExportServiceBus.update {
                    it.copy(
                        isExporting = false,
                        progress = 1f,
                        outputFile = outcome.outputFile,
                        error = null,
                        wasCanceled = false
                    )
                }

                val completionBody = if (outcome.usedSafeFallback) {
                    "Saved ${outcome.outputFile.name} (H.264 compatibility mode)"
                } else {
                    "Saved ${outcome.outputFile.name}"
                }
                postCompletionNotification(
                    title = "Export complete",
                    body = completionBody
                )
            } catch (_: CancellationException) {
                ExportServiceBus.update {
                    it.copy(
                        isExporting = false,
                        progress = 0f,
                        wasCanceled = true
                    )
                }
            } catch (e: Throwable) {
                ExportServiceBus.update {
                    it.copy(
                        isExporting = false,
                        progress = 0f,
                        error = e.message ?: "Export failed",
                        wasCanceled = false
                    )
                }
                postCompletionNotification(
                    title = "Export failed",
                    body = e.message ?: "Could not render video"
                )
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun handleCancelExport() {
        exportJob?.cancel()
        exportJob = null
        ExportServiceBus.update {
            it.copy(
                isExporting = false,
                progress = 0f,
                wasCanceled = true
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildProgressNotification(
        title: String,
        subtitle: String,
        percent: Int
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, BackgroundExportService::class.java).apply {
            action = ACTION_CANCEL_EXPORT
        }
        val cancelPending = PendingIntent.getService(
            this,
            101,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID_PROGRESS)
            .setSmallIcon(R.drawable.auriscut_logo)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, percent, percent <= 0)
            .setContentIntent(openPending)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                cancelPending
            )
            .build()
    }

    private fun postCompletionNotification(title: String, body: String) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            102,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID_COMPLETE)
            .setSmallIcon(R.drawable.auriscut_logo)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openPending)
            .build()

        runCatching {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID_COMPLETE, notification)
        }
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val progressChannel = NotificationChannel(
            CHANNEL_ID_PROGRESS,
            "Video Export Progress",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows live rendering progress and lets you cancel background exports."
            setShowBadge(false)
        }
        val completeChannel = NotificationChannel(
            CHANNEL_ID_COMPLETE,
            "Export Finished",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifies when your exported video is ready."
        }
        nm.createNotificationChannel(progressChannel)
        nm.createNotificationChannel(completeChannel)
    }

    override fun onDestroy() {
        exportJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_EXPORT = "com.auriscut.app.action.START_EXPORT"
        const val ACTION_CANCEL_EXPORT = "com.auriscut.app.action.CANCEL_EXPORT"

        private const val CHANNEL_ID_PROGRESS = "auriscut_export_progress"
        private const val CHANNEL_ID_COMPLETE = "auriscut_export_complete"
        private const val NOTIFICATION_ID_PROGRESS = 4001
        private const val NOTIFICATION_ID_COMPLETE = 4002
    }
}
