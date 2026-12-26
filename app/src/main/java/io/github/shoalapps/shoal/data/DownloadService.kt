package io.github.shoalapps.shoal.data

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.CuttleActivity
import io.github.shoalapps.shoal.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps Cuttle Apps going while something you asked for downloads, so you can leave it or turn the
 * screen off, and shows how far it has got. The downloading itself is Graph's; this only watches.
 */
class DownloadService : Service() {
    private var watching: Job? = null
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android wants this straight away, however short the download turns out to be.
        val shown = runCatching {
            ServiceCompat.startForeground(this, ID, notification(busy()), if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        }
        if (intent?.action == CANCEL) Graph.cancelAll()
        if (shown.isFailure) stopSelf()
        else if (watching == null) {
            awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cuttleapps:download").apply { acquire(LONGEST) }
            watching = Graph.scope.launch { watch() }
        }
        return START_NOT_STICKY
    }

    private suspend fun watch() {
        val seen = mutableSetOf<ShoalApp>()
        var last: List<Any?>? = null
        do {
            val busy = busy()
            seen += busy
            // Android ignores a notification that changes too often.
            val now = busy.map { it to text(listOf(it)) }
            if (busy.isNotEmpty() && now != last) runCatching { NotificationManagerCompat.from(this).notify(ID, notification(busy)) }
            last = now
            delay(EVERY)
        } while (Graph.working)
        if (!Graph.visible) seen.filter { Graph.failed(it) }.takeIf { it.isNotEmpty() }?.let { failed ->
            UpdateWorker.notify(this, UpdateWorker.FAILED, "Couldn't install ${failed.joinToString { it.name }}", listOf(AppLanguage.translate("Tap to try again")), null)
        }
        stopSelf()
    }

    private fun busy() = Catalog.apps.filter { Graph.states[it.packageName]?.progress != null && !Graph.isWaiting(it) }

    private fun text(apps: List<ShoalApp>): String {
        val downloads = apps.mapNotNull { Graph.states[it.packageName] }.filter { (it.progress ?: -1f) >= 0f }
        if (downloads.isEmpty()) return AppLanguage.translate("Installing…")
        fun size(bytes: Long) = Formatter.formatShortFileSize(this, bytes)
        val done = downloads.sumOf { it.download?.done ?: 0L }
        val total = total(apps)
        return AppLanguage.translate("Downloading ${percent(apps)}%") + if (total != null) " · ${size(done)} / ${size(total)}" else ""
    }

    private fun total(apps: List<ShoalApp>): Long? =
        apps.map { Graph.states[it.packageName]?.download?.total }.takeIf { all -> all.isNotEmpty() && all.none { it == null } }?.sumOf { it ?: 0L }

    private fun percent(apps: List<ShoalApp>): Int {
        val total = total(apps) ?: return ((apps.mapNotNull { Graph.states[it.packageName]?.progress }.filter { it >= 0f }.minOrNull() ?: 0f) * 100).toInt()
        return if (total > 0) (apps.sumOf { Graph.states[it.packageName]?.download?.done ?: 0L } * 100 / total).toInt().coerceIn(0, 100) else 0
    }

    private fun notification(apps: List<ShoalApp>): Notification {
        val downloading = apps.any { (Graph.states[it.packageName]?.progress ?: -1f) >= 0f }
        val open = PendingIntent.getActivity(this, ID, Intent(this, CuttleActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val cancel = PendingIntent.getService(this, ID, Intent(this, DownloadService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_cuttle)
            .setContentTitle(apps.joinToString { it.name }.ifEmpty { "Cuttle Apps" })
            .setContentText(if (apps.isEmpty()) null else text(apps))
            .apply { if (Build.VERSION.SDK_INT >= 36) live(apps, downloading) else setProgress(100, if (downloading) percent(apps) else 0, !downloading) }
            .apply { if (downloading) addAction(0, AppLanguage.translate("Cancel"), cancel) }
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
    }

    /** Android 16 keeps this one in view, percentage in the status bar included, with the cuttlefish swimming along it. */
    private fun NotificationCompat.Builder.live(apps: List<ShoalApp>, downloading: Boolean) {
        val percent = if (downloading) percent(apps) else 0
        setStyle(
            NotificationCompat.ProgressStyle()
                .setProgress(percent)
                .setProgressIndeterminate(!downloading)
                .setProgressTrackerIcon(IconCompat.createWithResource(this@DownloadService, R.drawable.ic_swimming_cuttle)),
        )
        setRequestPromotedOngoing(true)
        if (downloading) setShortCriticalText("$percent%")
    }

    /** Android 15 only lets this go on for so long. The download may still finish without it. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        watching?.cancel()
        awake?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "downloads"
        private const val ID = 6
        private const val CANCEL = "io.github.shoalapps.shoal.CANCEL_DOWNLOADS"
        private const val EVERY = 700L
        private const val LONGEST = 30 * 60 * 1000L

        /** For a download just started from the screen. Without it, the download still runs while Cuttle Apps is open. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
        }
    }
}
