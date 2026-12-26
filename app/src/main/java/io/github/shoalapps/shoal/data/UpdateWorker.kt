package io.github.shoalapps.shoal.data

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.CuttleActivity
import io.github.shoalapps.shoal.R
import java.util.concurrent.TimeUnit

/**
 * Once an hour: looks for newer releases of the installed Cuttle apps. Whatever can go in silently
 * does (Shizuku, root, or Android 12+ for apps installed from here); the rest gets one notification
 * for each new build, to install with a tap. Both say what changed. An app that's in use is left
 * alone until it isn't, as updating it would close it.
 */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val s = Graph.store.settings.value
        if (!s.autoUpdate) return Result.success()
        if (!isLater) Graph.store.lastHourly = System.currentTimeMillis()
        // Android counts a connection before it has made sure it reaches the internet, just after the phone wakes for example.
        if (!NetworkPolicy.online() && runAttemptCount < 3) return Result.retry().also { log("the connection isn't ready yet") }
        if (!NetworkPolicy.allowed()) return Result.success().also { log("nothing may be downloaded now") }
        if (!Graph.check() && runAttemptCount < 3) return Result.retry().also { log("GitHub didn't answer for every app") }
        val pending = Catalog.apps.filter { Graph.eligible(it) }
        log("updates for ${pending.map { it.name }}")
        if (pending.isEmpty()) return Result.success()
        pending.forEach { Changelog.tryLoad(it, build(it)) }
        val method = Installer.pick(applicationContext, s.installMethod)
        val silent = pending.filter { method != Installer.Method.STANDARD || it != Catalog.manager && Installer.canUpdateQuietly(applicationContext, it) }
        if (!NetworkPolicy.downloadsAllowed()) {
            log("${silent.map { it.name }} can go in by themselves, but not on this connection")
            // The silent ones go in once there's Wi-Fi, so there's nothing to say about them yet.
            announce(pending - silent.toSet())
            return Result.success()
        }
        log("${silent.map { it.name }} can go in by themselves")
        val changes = pending.associateWith { Changelog.changes(it, Graph.states[it.packageName]?.installed, build(it)) }
        val (self, others) = silent.filter { worthTrying(Graph.store.backgroundTry(it.packageName), build(it), System.currentTimeMillis()) }.partition { it == Catalog.manager }
        others.forEach { install(it) }
        // Android reports its own installs a little later, once each one has gone in.
        val inUse = others.filter { it.packageName in Graph.heldBack }
        if (others.size > inUse.size && method == Installer.Method.STANDARD) kotlinx.coroutines.delay(45_000)
        Graph.refreshInstalled()
        val updated = others.filter { Graph.states[it.packageName]?.updateAvailable != true }
        if (updated.isNotEmpty()) notify(UPDATED, "Updated ${updated.joinToString { it.name }}", lines(updated, changes), "shoal://changes")
        val failed = if (method == Installer.Method.STANDARD) emptyList() else others - updated.toSet() - inUse.toSet()
        if (failed.isNotEmpty()) notify(FAILED, "Couldn't update ${failed.joinToString { it.name }}", listOf(AppLanguage.translate("Tap to try again")), null)
        val (tooLong, patient) = inUse.partition { InUse.waitedLongEnough(Graph.store.postponed.value[it.packageName]?.second, System.currentTimeMillis()) }
        announce(pending - silent.toSet() + if (method == Installer.Method.STANDARD) silent.filter { Graph.eligible(it) && it !in patient } else tooLong)
        // Last, because Android stops Cuttle Apps while it's being replaced.
        self.forEach { install(it) }
        if (silent.none { it.packageName in Graph.heldBack }) return Result.success()
        if (isLater) return Result.retry()
        tryLater(applicationContext)
        return Result.success()
    }

    /** Whether this is another go for apps that were in use, rather than the hourly check. */
    private val isLater get() = LATER in tags

    private fun log(what: String) { android.util.Log.i("CuttleApps", "Hourly check, $what") }

    private fun build(app: ShoalApp) = Graph.states[app.packageName]?.latest?.build ?: 0

    private suspend fun install(app: ShoalApp) {
        if (!Graph.eligible(app)) return
        Graph.store.setBackgroundTry(app.packageName, build(app), System.currentTimeMillis())
        Graph.install(app, background = true)
        // Finding it in use isn't a failed try, so it doesn't have to wait a day.
        if (app.packageName in Graph.heldBack) Graph.store.setBackgroundTry(app.packageName, -1, 0)
    }

    /** Tells you about updates that need a tap, once for each build. */
    private fun announce(apps: List<ShoalApp>) {
        val keys = apps.map { "${it.packageName}:${build(it)}" }.toSet()
        val isNew = !Graph.store.announced.containsAll(keys)
        Graph.store.announced = keys
        if (apps.isEmpty() || !isNew) return
        val changes = apps.associateWith { Changelog.changes(it, Graph.states[it.packageName]?.installed, build(it)) }
        notify(
            READY, if (apps.size == 1) "${apps[0].name} has an update" else "${apps.size} app updates",
            lines(apps, changes).ifEmpty { listOf(AppLanguage.translate("Tap to install")) }, null,
            button = if (apps.size == 1) "Update" else "Update all",
        )
    }

    /** What changed: each change for one app, or the main one for each of several. */
    private fun lines(apps: List<ShoalApp>, changes: Map<ShoalApp, List<String>>): List<String> =
        if (apps.size == 1) changes[apps[0]].orEmpty().take(6)
        else apps.mapNotNull { app -> changes[app]?.firstOrNull()?.let { "${app.name}: $it" } }

    private fun notify(id: Int, title: String, lines: List<String>, opens: String?, button: String? = null) = notify(applicationContext, id, title, lines, opens, button)

    companion object {
        const val CHANNEL = "updates"
        private const val READY = 1
        private const val UPDATED = 2
        internal const val FAILED = 3
        internal const val UPDATED_ITSELF = 4
        private const val QUESTION = 5
        private const val DAY = 24 * 60 * 60 * 1000L

        /** An update that didn't go in is left alone for a day, rather than tried again every hour. */
        internal fun worthTrying(last: Pair<Int, Long>?, build: Int, now: Long): Boolean =
            last == null || last.first != build || now - last.second >= DAY

        /** Takes away the "has an update" notification once nothing is waiting. */
        fun clearReady(context: Context) = NotificationManagerCompat.from(context).cancel(READY)

        /** Something you started has downloaded, and Android wants to ask about it. */
        internal fun announceQuestion(context: Context, apps: List<ShoalApp>) =
            notify(context, QUESTION, "Ready to install: ${apps.joinToString { it.name }}", listOf(AppLanguage.translate("Tap to install")), null)

        fun clearQuestion(context: Context) = NotificationManagerCompat.from(context).cancel(QUESTION)

        internal fun notify(ctx: Context, id: Int, title: String, lines: List<String>, opens: String?, button: String? = null) {
            if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val intent = Intent(ctx, CuttleActivity::class.java)
            if (opens != null) intent.setAction(Intent.ACTION_VIEW).setData(android.net.Uri.parse(opens))
            val open = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val update = button?.let {
                val start = Intent(ctx, CuttleActivity::class.java).setAction(CuttleActivity.ACTION_UPDATE_ALL)
                NotificationCompat.Action(R.drawable.ic_w_update, AppLanguage.translate(it), PendingIntent.getActivity(ctx, id, start, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_cuttle)
                .setContentTitle(AppLanguage.translate(title))
                .apply {
                    update?.let(::addAction)
                    lines.firstOrNull()?.let { setContentText(it) }
                    if (lines.size > 1) setStyle(NotificationCompat.InboxStyle().also { style -> lines.forEach(style::addLine) })
                }
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(id, n)
        }

        private const val LATER = "later"

        /** Looks again in a quarter of an hour, then less and less often, for a moment the app isn't in use. */
        private fun tryLater(context: Context) {
            val request = OneTimeWorkRequestBuilder<UpdateWorker>()
                .addTag(LATER)
                .setInitialDelay(15, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(LATER, ExistingWorkPolicy.KEEP, request)
        }

        fun schedule(context: Context) {
            // Any connection will do to look; "Only on Wi-Fi" holds back the downloads themselves.
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("updates", ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
