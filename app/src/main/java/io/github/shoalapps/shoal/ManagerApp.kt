package io.github.shoalapps.shoal

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.Changelog
import io.github.shoalapps.shoal.data.DownloadService
import io.github.shoalapps.shoal.data.InUse
import io.github.shoalapps.shoal.data.Installer
import io.github.shoalapps.shoal.data.Releases
import io.github.shoalapps.shoal.data.Store
import io.github.shoalapps.shoal.data.ShoalApp
import io.github.shoalapps.shoal.data.eligibleForUpdate
import io.github.shoalapps.shoal.data.UpdateWorker
import io.github.shoalapps.shoal.data.Attempt
import io.github.shoalapps.shoal.data.UpdateHistory
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import io.github.shoalapps.shoal.data.Channel
import io.github.shoalapps.shoal.data.NetworkPolicy
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class ManagerApp : Application() {
    override fun attachBaseContext(base: android.content.Context) { super.attachBaseContext(AppLanguage.wrap(base)) }
    override fun onCreate() {
        super.onCreate()
        AppLanguage.init(this)
        Telemetry.init(this)
        DataMover.run(this)
        Graph.app = this
        Graph.restoreLastCheck()
        io.github.shoalapps.shoal.data.Accounts.init(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(UpdateWorker.CHANNEL, io.github.shoalapps.shoal.AppLanguage.translate("Updates"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "New versions of Cuttle apps"
            },
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(DownloadService.CHANNEL, AppLanguage.translate("Downloads"), NotificationManager.IMPORTANCE_LOW),
        )
        UpdateWorker.schedule(this)
        Graph.scope.launch(Dispatchers.IO) { Changelog.restore(); Graph.settleAttempts(); Graph.cleanUp() }
        Graph.scope.launch { Graph.store.heldPackages.drop(1).collect { Graph.refreshUpdateCount() } }
        Graph.scope.launch { Installer.results.collect { (pkg, outcome) -> Graph.finished(pkg, outcome) } }
        // Shizuku starting, stopping or granting permission changes how installs happen.
        rikka.shizuku.Shizuku.addBinderReceivedListenerSticky { Graph.methodChanged() }
        rikka.shizuku.Shizuku.addBinderDeadListener { Graph.methodChanged() }
        rikka.shizuku.Shizuku.addRequestPermissionResultListener { _, _ -> Graph.methodChanged() }
    }
}

/** What the Manager knows about one app right now. */
data class AppState(
    val installed: Int? = null,
    val latest: Releases.Release? = null,
    /** Download progress 0..1 while downloading; -1 while installing. */
    val progress: Float? = null,
    /** How much has downloaded, while downloading. */
    val download: Releases.Progress? = null,
    val message: String? = null,
    val messageKind: MessageKind = MessageKind.CHECK,
) {

    /** What a message is about, which decides what "Try again" does. */
    enum class MessageKind { INFO, CHECK, INSTALL, PERMISSION }

    val updateAvailable get() = installed != null && latest != null && latest.build > installed
}

/** One instance of each piece for the whole app. */
object Graph {
    lateinit var app: Application
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", "ShoalManager (Android)").build()) }
            .build()
    }
    val store by lazy { Store(app) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val states = mutableStateMapOf<String, AppState>()
    var checking by mutableStateOf(false)
        private set

    /** Bumped whenever Shizuku or root availability may have changed. */
    var methodVersion by mutableStateOf(0)
        private set

    fun methodChanged() { scope.launch { methodVersion++ } }

    private fun state(app: ShoalApp) = states[app.packageName] ?: AppState()
    /** Downloads, checks and the screen all change these, from different threads. */
    private fun set(app: ShoalApp, change: (AppState) -> AppState) = synchronized(states) { states[app.packageName] = change(state(app)) }

    /** Re-reads what's installed (cheap; after installs and on resume). */
    fun refreshInstalled() {
        for (a in Catalog.apps) set(a) { it.copy(installed = Releases.installedBuild(this.app, a), latest = it.latest ?: Releases.cached(a)) }
        refreshUpdateCount()
    }

    fun eligible(app: ShoalApp): Boolean = eligibleForUpdate(app.packageName, state(app).updateAvailable, store.heldPackages.value)

    fun refreshUpdateCount() {
        scope.launch {
            val waiting = Catalog.apps.filter(::eligible)
            if (waiting.isEmpty()) UpdateWorker.clearReady(app)
            io.github.shoalapps.shoal.widget.recordUpdates(app, waiting)
        }
    }

    /** Asks GitHub for every app's latest release. */
    private val checkMutex = kotlinx.coroutines.sync.Mutex()

    /** When every app was last checked without a problem. */
    var lastCheck by mutableStateOf(0L)
        private set
    private var freshUntil = 0L
    fun restoreLastCheck() { lastCheck = store.lastCheck }

    /** For opening the home screen: skips asking again within a few minutes. */
    suspend fun checkIfStale() { if (android.os.SystemClock.elapsedRealtime() >= freshUntil) check() }

    /** After picking another channel: a build found for the old one mustn't be offered any more. */
    fun channelChanged() {
        for (a in Catalog.apps) set(a) { it.copy(latest = Releases.cached(a), message = null) }
        scope.launch { check() }
    }

    /** Returns whether GitHub answered for every app. */
    suspend fun check(): Boolean = checkMutex.withLock {
        checking = true
        try {
            refreshInstalled()
            if (!io.github.shoalapps.shoal.data.NetworkPolicy.allowed()) {
                Catalog.apps.forEach { a -> set(a) {
                    it.copy(message = if (it.latest == null) "Offline or Data Saver: no saved release information" else "Offline or Data Saver: showing the last checked release", messageKind = AppState.MessageKind.CHECK)
                } }
                return@withLock false
            }
            val channel = Channel.of(store.settings.value.channel)
            val results = coroutineScope {
                Catalog.apps.map { a ->
                    async(Dispatchers.IO) {
                        val latest = try { Result.success(Releases.latest(http, a, channel)) }
                            catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (e: Exception) { Result.failure(e) }
                        a to latest
                    }
                }.awaitAll()
            }
            // The channel changed meanwhile: these builds are for the old one, and another check follows.
            if (channel.key != store.settings.value.channel) return@withLock false
            results.forEach { (a, r) ->
                set(a) { state -> r.fold(
                    { release -> if (release == null && channel != Channel.NIGHTLY) state.copy(latest = null, message = "No ${channel.label} build yet. New builds arrive after ${channel.minAgeDays} days.", messageKind = AppState.MessageKind.INFO)
                        else if (release == null) state.copy(messageKind = AppState.MessageKind.CHECK, message = if (state.latest == null) "Couldn't find a release" else "Couldn't find a release; showing the last checked version") else state.copy(latest = release, message = null) },
                    { state.copy(messageKind = AppState.MessageKind.CHECK, message = if (state.latest == null) "Couldn't reach GitHub" else "Couldn't reach GitHub; showing the last checked version") },
                ) }
            }
            val answered = results.all { it.second.isSuccess }
            if (results.any { it.second.getOrNull() != null }) {
                store.lastCheck = now()
                lastCheck = store.lastCheck
            }
            // What each new build changed. The list of apps doesn't wait for it.
            for (a in Catalog.apps) scope.launch { Changelog.tryLoad(a, state(a).latest?.build ?: return@launch) }
            for (a in Catalog.apps) scope.launch { loadSize(a) }
            // Beta and Stable ask GitHub's API, which only answers so often, about builds that are days old anyway.
            val minutes = if (channel == Channel.NIGHTLY) 5 else 30
            if (answered) freshUntil = android.os.SystemClock.elapsedRealtime() + minutes * 60_000L
            refreshUpdateCount()
            answered
        } finally {
            checking = false
        }
    }

    /** Download sizes, by app and build. */
    private val sizes = mutableStateMapOf<Pair<String, Int>, Long>()

    /** How big an app's latest build is to download, once known. */
    fun downloadSize(app: ShoalApp): Long? = state(app).latest?.let { sizes[app.packageName to it.build] }

    /** Only for what could be downloaded, and once for each build. */
    private suspend fun loadSize(app: ShoalApp) {
        val latest = state(app).latest ?: return
        if (latest.build <= (state(app).installed ?: 0) || (app.packageName to latest.build) in sizes) return
        try { Releases.size(http, latest)?.let { sizes[app.packageName to latest.build] = it } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { }
    }

    private val installing = java.util.concurrent.ConcurrentHashMap<String, Download>()

    /** A download that can still be cancelled. */
    private class Download {
        @Volatile var job: Job? = null
        @Volatile var call: okhttp3.Call? = null
        @Volatile var done = false
        /** You stopped it, so what has arrived so far isn't wanted either. */
        @Volatile var cancelled = false
    }

    /** Installs from a tap. It belongs to the app, not the screen, so opening Settings doesn't stop it. */
    fun startInstall(app: ShoalApp, mobileData: Boolean = false) {
        scope.launch { install(app, mobileData = mobileData) }
        DownloadService.start(this.app)
    }

    var updatingAll by mutableStateOf(false)
        private set

    fun startUpdateAll(mobileData: Boolean = false) = startSeveral { updateAll(mobileData = mobileData) }

    /** Installs the apps picked during setup, one after another. */
    fun startInstallAll(apps: List<ShoalApp>, mobileData: Boolean = false) = startSeveral {
        // One may have been installed from its own button while it waited its turn.
        for (a in apps) if (state(a).installed == null) install(a, mobileData = mobileData)
    }

    private fun startSeveral(work: suspend () -> Unit) {
        if (updatingAll) return
        updatingAll = true
        updateAllJob = scope.launch { try { work() } finally { updatingAll = false } }
        DownloadService.start(app)
    }

    private var updateAllJob: Job? = null

    /** Whether anything is still being downloaded or handed to Android. */
    internal val working get() = updatingAll || installing.isNotEmpty()

    /** Whether Cuttle Apps is on screen. */
    internal val visible get() = visibleSince != -1

    internal fun isWaiting(app: ShoalApp) = waiting.containsKey(app.packageName)

    internal fun failed(app: ShoalApp) = state(app).let { it.message != null && it.messageKind == AppState.MessageKind.INSTALL }

    /** Stops every download, and "Update all" with it. */
    fun cancelAll() {
        Catalog.apps.forEach(::cancelDownload)
        updateAllJob?.cancel()
    }

    /** Stops a download. Once Android is installing it, it's too late. */
    fun cancelDownload(app: ShoalApp) {
        val download = installing[app.packageName]?.takeIf { !it.done } ?: return
        download.cancelled = true
        download.job?.cancel()
        // Closing the connection means not waiting for a stalled one.
        scope.launch(Dispatchers.IO) { download.call?.cancel() }
    }

    /**
     * Downloads, checks and installs an app's latest release. Does nothing if that's already
     * happening, for example when the daily check and a tap meet.
     */
    suspend fun install(app: ShoalApp, background: Boolean = false, mobileData: Boolean = false) {
        val pkg = app.packageName
        val download = Download()
        heldBack -= pkg
        if (waiting.containsKey(pkg) || installing.putIfAbsent(pkg, download) != null) return
        try {
            // A job of its own, so cancelling one app doesn't stop the rest of "Update all".
            coroutineScope {
                val job = launch(Dispatchers.IO, start = CoroutineStart.LAZY) { installNow(app, background, mobileData, download) }
                download.job = job
                job.join()
            }
        } finally {
            if (!download.done) {
                store.setAttempt(pkg, null)
                set(app) { it.copy(progress = null, download = null) }
                if (download.cancelled) withContext(NonCancellable + Dispatchers.IO) { Releases.forgetPart(this@Graph.app.cacheDir, app) }
            }
            installing.remove(pkg)
        }
    }

    /** Apps whose last update by itself found them in use. It's downloaded, and goes in later. */
    internal val heldBack: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private suspend fun installNow(app: ShoalApp, background: Boolean, mobileData: Boolean, download: Download) {
        val release = state(app).latest ?: runCatching { Releases.latest(http, app) }.getOrNull()
        currentCoroutineContext().ensureActive()
        if (release == null) {
            download.done = true
            set(app) { it.copy(message = "Couldn't find a release", messageKind = AppState.MessageKind.CHECK) }
            store.record(UpdateHistory.failure(app, Attempt(state(app).installed, null, now(), background), "Couldn't find a release", now()))
            return
        }
        store.setAttempt(app.packageName, Attempt(state(app).installed, release.build, now(), background))
        set(app) { it.copy(latest = release, progress = 0f, download = null, message = null) }
        val downloaded = try {
            val allowed = if (mobileData) NetworkPolicy::allowed else NetworkPolicy::downloadsAllowed
            Result.success(Releases.download(http, release, this.app.cacheDir, allowed, onCall = { download.call = it }) { p ->
                set(app) { it.copy(progress = p.fraction, download = p) }
            })
        } catch (e: Exception) {
            // A cancelled download fails with a network error, or simply stops.
            currentCoroutineContext().ensureActive()
            Result.failure(if (e is Releases.Paused) IllegalStateException(NetworkPolicy.whyNot()) else e)
        }
        currentCoroutineContext().ensureActive()
        if (background && downloaded.isSuccess && InUse.check(this.app, app)) {
            android.util.Log.i("CuttleApps", "${app.name} is in use, so its update waits")
            store.postpone(app.packageName, release.build, now())
            heldBack += app.packageName
            return
        }
        currentCoroutineContext().ensureActive()
        // From here Android may already be installing it, so the result is always seen through.
        download.done = true
        withContext(NonCancellable) { finished(app.packageName, hand(app, downloaded)) }
    }

    /** Checks a download and hands it to Android. */
    private suspend fun hand(app: ShoalApp, downloaded: Result<java.io.File>): Installer.Outcome =
        runCatching {
            val apk = downloaded.getOrThrow()
            set(app) { it.copy(progress = -1f, download = null) }
            Releases.verify(this.app, apk, app)?.let { why -> apk.delete(); return@runCatching Installer.Outcome.Failed(why) }
            val method = Installer.pick(this.app, store.settings.value.installMethod)
            if (method == Installer.Method.ROOT) store.rootGranted = true
            Installer.install(this.app, apk, app, method)
        }.getOrElse { Installer.Outcome.Failed(it.message ?: "Install failed") }

    internal fun finished(pkg: String, outcome: Installer.Outcome) {
        val app = Catalog.of(pkg) ?: return
        if (outcome !is Installer.Outcome.WaitingForYou) asked.remove(pkg)
        if (outcome !is Installer.Outcome.WaitingForYou && questions.remove(pkg) != null && questions.isEmpty()) UpdateWorker.clearQuestion(this.app)
        when (outcome) {
            // Already noted by willWait; Android may even have answered by now.
            is Installer.Outcome.WaitingForYou -> Unit
            Installer.Outcome.Installed -> {
                waiting.remove(pkg)
                val installed = Releases.installedBuild(this.app, app)
                store.record(UpdateHistory.success(app, store.attempts[pkg], installed, now()))
                store.setAttempt(pkg, null)
                store.forgetPostponed(pkg)
                set(app) { it.copy(progress = null, download = null, message = null, installed = installed) }
                refreshUpdateCount()
                this.app.cacheDir.listFiles { f -> f.name.startsWith("$pkg-") }?.forEach { it.delete() }
            }
            is Installer.Outcome.Failed -> {
                waiting.remove(pkg)
                recordFailure(app, outcome.message)
                // Android couldn't read the file, so trying again needs a new one.
                if ("INSTALL_PARSE_FAILED" in outcome.message || "INSTALL_FAILED_INVALID_APK" in outcome.message) {
                    this.app.cacheDir.listFiles { f -> f.name.startsWith("$pkg-") }?.forEach { it.delete() }
                }
                set(app) { it.copy(progress = null, download = null, message = outcome.message, messageKind = AppState.MessageKind.INSTALL) }
            }
        }
    }

    private var visits = 0
    private var visibleSince = -1

    fun paused() { visits++; visibleSince = -1 }

    /** Installs waiting for Android's confirmation, by package. */
    private val waiting = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Noted before Android gets the install, so its answer can't arrive first. */
    internal fun willWait(pkg: String, session: Int) { waiting[pkg] = session }

    /** Android's questions about installs that got that far while Cuttle Apps wasn't on screen, by package. */
    private val questions = java.util.concurrent.ConcurrentHashMap<String, android.content.Intent>()

    /** Android's questions opened over Cuttle Apps and not answered yet, by package. */
    private val asked = java.util.concurrent.ConcurrentHashMap<String, android.content.Intent>()

    /** Android won't open its question over another app, so a notification leads back to it. Returns whether that was needed. */
    internal fun askLater(pkg: String, question: android.content.Intent): Boolean {
        val app = Catalog.of(pkg) ?: return false
        if (visible) {
            asked[pkg] = question
            return false
        }
        questions[pkg] = question
        UpdateWorker.announceQuestion(this.app, questions.keys.mapNotNull(Catalog::of).ifEmpty { listOf(app) })
        return true
    }

    /**
     * Left with Android's question still open, or before it could show: a notification leads back to it.
     * The question itself only covers Cuttle Apps, so this isn't called when it opens.
     */
    fun left() {
        // Without this permission, it's Android's settings that are open, on the way to the question.
        if (asked.isEmpty() || !app.packageManager.canRequestPackageInstalls()) return
        if (!app.getSystemService(android.os.PowerManager::class.java).isInteractive) return
        scope.launch {
            // One just answered is soon installed.
            kotlinx.coroutines.delay(3_000)
            if (visible) return@launch
            for ((pkg, question) in asked.toMap()) if (asked.remove(pkg) != null && waiting.containsKey(pkg)) askLater(pkg, question)
        }
    }

    /** Installs Cuttle Apps gave up on itself. Android reports those as cancelled, which isn't news. */
    private val abandoned = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    internal fun gaveUpOn(session: Int) = session in abandoned

    private fun abandon(session: Int) {
        abandoned += session
        runCatching { app.packageManager.packageInstaller.abandonSession(session) }
    }

    /**
     * Back in the Manager after Android's install screens. Android never reports a confirmation
     * you cancelled (or the "allow installs from this source" screen you backed out of), so an
     * install still waiting shortly after you return is abandoned and can be tried again.
     */
    fun resumed() {
        visibleSince = ++visits
        methodChanged()
        refreshInstalled()
        if (app.packageManager.canRequestPackageInstalls()) {
            for (a in Catalog.apps) set(a) { if (it.messageKind == AppState.MessageKind.PERMISSION) it.copy(message = null, messageKind = AppState.MessageKind.CHECK) else it }
        }
        // Android's question about something that finished downloading while you were elsewhere.
        questions.keys.firstOrNull()?.let { pkg ->
            val question = questions.remove(pkg)
            if (questions.isEmpty()) UpdateWorker.clearQuestion(app)
            if (question != null && runCatching { app.startActivity(question) }.isSuccess) {
                asked[pkg] = question
                return
            }
        }
        if (waiting.isEmpty()) return
        val visit = visits
        // One handed to Android from now on hasn't been answered yet.
        val unanswered = waiting.toMap()
        scope.launch {
            kotlinx.coroutines.delay(2_000)
            // Another install screen (Play Protect, a second confirmation) came up meanwhile: keep waiting.
            if (visibleSince != visit || visits != visit) return@launch
            for ((pkg, session) in unanswered) {
                if (waiting[pkg] != session) continue
                val app = Catalog.of(pkg) ?: continue
                abandon(session)
                waiting.remove(pkg)
                asked.remove(pkg)
                if (state(app).progress != null) {
                    recordFailure(app, "The install didn't finish")
                    set(app) {
                        // Without this permission, Android's settings came up instead of its question.
                        if (this@Graph.app.packageManager.canRequestPackageInstalls()) it.copy(progress = null, message = "The install didn't finish", messageKind = AppState.MessageKind.INSTALL)
                        else it.copy(progress = null, message = "Android needs you to let Cuttle Apps install apps first", messageKind = AppState.MessageKind.PERMISSION)
                    }
                }
            }
        }
    }

    /** Updates every installed app that has a newer release, the Manager itself last. */
    suspend fun updateAll(background: Boolean = false, mobileData: Boolean = false) {
        for (a in Catalog.apps.sortedBy { it == Catalog.manager }) if (eligible(a)) install(a, background, mobileData)
    }

    /**
     * Android wants to ask about an install the daily check started while Cuttle Apps isn't on screen.
     * Drops it, so the check reports it as an update to tap instead. Returns whether it did.
     */
    internal fun leaveForLater(pkg: String): Boolean {
        val app = Catalog.of(pkg) ?: return false
        if (visibleSince != -1 || store.attempts[pkg]?.background != true) return false
        waiting.remove(pkg)?.let(::abandon)
        store.setAttempt(pkg, null)
        set(app) { it.copy(progress = null, download = null) }
        return true
    }

    /** Frees space taken by downloads that aren't needed any more. */
    fun cleanUp() {
        val installed = Catalog.apps.mapNotNull { a -> Releases.installedBuild(app, a)?.let { a.packageName to it } }.toMap()
        runCatching { Releases.cleanUp(app.cacheDir, installed, now()) }
    }

    private fun now() = System.currentTimeMillis()

    private fun recordFailure(app: ShoalApp, message: String) {
        store.record(UpdateHistory.failure(app, store.attempts[app.packageName], message, now()))
        store.setAttempt(app.packageName, null)
    }

    /**
     * Records installs that finished while Cuttle Apps wasn't running, such as Cuttle Apps updating itself,
     * which Android stops before it can report back.
     */
    fun settleAttempts() {
        for ((pkg, attempt) in store.attempts) {
            val app = Catalog.of(pkg)
            if (app == null) { store.setAttempt(pkg, null); continue }
            val entry = UpdateHistory.settle(app, attempt, Releases.installedBuild(this.app, app), now()) ?: continue
            store.record(entry)
            store.setAttempt(pkg, null)
        }
    }
}
