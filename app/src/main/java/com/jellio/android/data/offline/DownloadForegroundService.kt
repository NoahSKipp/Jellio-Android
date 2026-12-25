package com.jellio.android.data.offline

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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jellio.android.R
import com.jellio.android.data.i18n.Strings
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DownloadServiceEntryPoint {
    fun offlineDownloadManager(): OfflineDownloadManager
}

/**
 * Keeps the process alive and the network usable while the download queue has work.
 * The manager works without it, so every failure to start or run here is swallowed.
 */
class DownloadForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observeJob: Job? = null
    private var manager: OfflineDownloadManager? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val mgr = try {
            EntryPointAccessors.fromApplication(applicationContext, DownloadServiceEntryPoint::class.java)
                .offlineDownloadManager()
        } catch (t: Throwable) {
            Log.w(TAG, "Manager unavailable", t)
            null
        }
        manager = mgr
        val initial = try {
            buildNotification(this, mgr?.downloads?.value.orEmpty())
        } catch (t: Throwable) {
            fallbackNotification()
        }
        if (mgr == null || !enterForeground(initial)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (observeJob == null) {
            observeJob = scope.launch {
                mgr.downloads
                    .combine(mgr.processing) { list, busy -> list to busy }
                    .conflate()
                    .collect { (list, busy) ->
                        if (!busy) {
                            shutDown()
                            return@collect
                        }
                        runCatching {
                            getSystemService(NotificationManager::class.java)
                                ?.notify(NOTIFICATION_ID, buildNotification(this@DownloadForegroundService, list))
                        }
                        delay(UPDATE_INTERVAL_MS)
                    }
            }
        }
        return START_NOT_STICKY
    }

    // Android 15 limits dataSync services; stop cleanly and let the queue resume when the app opens.
    override fun onTimeout(startId: Int, fgsType: Int) {
        manager?.onServiceTimeout()
        shutDown()
    }

    override fun onDestroy() {
        observeJob = null
        scope.cancel()
        super.onDestroy()
    }

    private fun shutDown() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun enterForeground(notification: Notification): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        true
    } catch (t: Throwable) {
        Log.w(TAG, "Could not enter foreground", t)
        false
    }

    private fun fallbackNotification(): Notification {
        ensureChannel(this)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jellio)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "DownloadService"
        private const val CHANNEL_ID = "offline_downloads"
        private const val NOTIFICATION_ID = 7421
        private const val UPDATE_INTERVAL_MS = 1_000L

        /** Never throws; the manager keeps downloading in-process when this fails. */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, DownloadForegroundService::class.java))
            } catch (t: Throwable) {
                Log.w(TAG, "Foreground service not started", t)
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    Strings.get("downloads_notif_channel"),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { setShowBadge(false) },
            )
        }

        private fun buildNotification(context: Context, items: List<OfflineDownloadItem>): Notification {
            ensureChannel(context)
            val active = items.filter { it.status == OfflineDownloadItem.STATUS_DOWNLOADING }
            val waiting = items.filter { it.status == OfflineDownloadItem.STATUS_QUEUED }
            val shown = active.ifEmpty { waiting }

            val title: String
            var text: String? = null
            when {
                shown.size > 1 -> title = Strings.format("downloads_notif_multi", shown.size)
                shown.size == 1 -> {
                    title = shown[0].title
                    if (active.isEmpty()) text = shown[0].errorMessage?.takeIf { it.isNotBlank() }
                }
                else -> title = Strings.get("downloads_notif_channel")
            }

            val percent = if (active.isNotEmpty()) {
                combinedProgressPercent(active.map { ProgressSample(it.bytesDownloaded, it.totalBytes, it.progress) })
            } else {
                null
            }
            if (percent != null) text = "$percent%"

            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val pending = launch?.let {
                PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_jellio)
                .setContentTitle(title)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setProgress(100, percent ?: 0, percent == null)
            if (text != null) builder.setContentText(text)
            if (pending != null) builder.setContentIntent(pending)
            return builder.build()
        }
    }
}
