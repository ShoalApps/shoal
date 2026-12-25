package io.github.shoalapps.shoal.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import io.github.shoalapps.shoal.ui.NotesMarkdown
import java.io.File
import java.security.MessageDigest

/** Finding, downloading and checking Cuttle Apps releases on GitHub. */
object Releases {
    data class Release(val app: ShoalApp, val build: Int, val apkUrl: String, val pageUrl: String, val channel: Channel = Channel.NIGHTLY)

    /** How much of a download has arrived; [total] is null when the server doesn't say. */
    data class Progress(val done: Long, val total: Long?) {
        val fraction get() = if (total != null) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    }

    private val chosenChannel get() = Channel.of(io.github.shoalapps.shoal.Graph.store.settings.value.channel)

    /**
     * Where an app's releases are now. GitHub sends old addresses on after an organisation or
     * repository is renamed, but only until someone else takes the old name, so the address the
     * last check ended up at is used from then on. What's downloaded must still have our signature.
     */
    private fun repoOf(app: ShoalApp): String =
        runCatching { org.json.JSONObject(saved.getString(app.packageName, null) ?: "").getString("page") }.getOrNull()?.let(::repoIn) ?: app.repo

    /** "owner/name" from a release page's address, or null if it isn't one. */
    internal fun repoIn(page: String): String? =
        Regex("""https://github\.com/([\w.-]+/[\w.-]+)/releases/.*""").matchEntire(page)?.groupValues?.get(1)

    /** The website, which moves with the GitHub organisation. */
    fun website(): String = siteOf(repoOf(Catalog.manager))
    internal fun siteOf(repo: String) = "https://${repo.substringBefore('/').lowercase()}.github.io"

    private val saved get() = io.github.shoalapps.shoal.Graph.app.getSharedPreferences("offline-releases", Context.MODE_PRIVATE)
    /** The release found by the last check, if that was for the channel chosen now. */
    fun cached(app: ShoalApp, channel: Channel = chosenChannel): Release? = runCatching {
        val o = org.json.JSONObject(saved.getString(app.packageName, null) ?: return null)
        Release(app, o.getInt("build"), o.getString("apk"), o.getString("page"), Channel.of(o.optString("channel")))
    }.getOrNull()?.takeIf { it.channel == channel }
    private fun remember(release: Release) {
        saved.edit().putString(release.app.packageName, org.json.JSONObject().put("build", release.build)
            .put("apk", release.apkUrl).put("page", release.pageUrl).put("channel", release.channel.key).toString()).apply()
    }

    /** The build number in a release tag like "build-23", or null for anything else. */
    fun buildOf(tagOrUrl: String): Int? = Regex("""build-(\d+)""").find(tagOrUrl)?.groupValues?.get(1)?.toIntOrNull()

    /**
     * The latest release, from the redirect github.com/…/releases/latest sends, which isn't subject
     * to the API's rate limits.
     */
    suspend fun latest(
        http: OkHttpClient,
        app: ShoalApp,
        channel: Channel = chosenChannel,
    ): Release? = withContext(Dispatchers.IO) {
        if (!NetworkPolicy.allowed()) return@withContext cached(app, channel)
        if (channel != Channel.NIGHTLY) return@withContext forChannel(http, app, channel)?.also(::remember)
        val (tag, page) = (latestTag(http, repoOf(app)) ?: latestTag(http, app.repo)) ?: return@withContext null
        val build = buildOf(tag) ?: return@withContext null
        // Asks for the APK at the release's real address, so a renamed repository costs no redirect.
        val repo = page.substringAfter("github.com/").substringBefore("/releases/")
        Release(app, build, "https://github.com/$repo/releases/download/$tag/${app.asset}", page).also(::remember)
    }

    /**
     * The tag and page of a repository's latest release. A renamed repository answers with a
     * redirect to its new name first, so those are followed rather than taken for "no release".
     */
    internal fun latestTag(http: OkHttpClient, repo: String): Pair<String, String>? {
        val client = http.newBuilder().followRedirects(false).followSslRedirects(false).build()
        var url = "https://github.com/$repo/releases/latest"
        repeat(4) {
            val page = client.newCall(Request.Builder().url(url).head().build()).execute().use { it.header("Location") } ?: return null
            val tag = page.substringAfterLast("/tag/", "")
            if (tag.isNotEmpty()) return tag to page
            url = if (page.startsWith("http")) page else "https://github.com$page"
        }
        return null
    }

    private const val LISTED = 100

    /** Beta and Stable need each build's age, which only the API gives. */
    private fun forChannel(http: OkHttpClient, app: ShoalApp, channel: Channel): Release? {
        val request = Request.Builder().url("https://api.github.com/repos/${repoOf(app)}/releases?per_page=$LISTED").build()
        val builds = http.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Couldn't reach GitHub" }
            val entries = org.json.JSONArray(response.body?.string() ?: error("Couldn't reach GitHub"))
            (0 until entries.length()).mapNotNull { i ->
                val e = entries.getJSONObject(i)
                val build = e.optString("tag_name").takeIf { it.matches(Regex("build-[0-9]+")) }?.let(::buildOf) ?: return@mapNotNull null
                if (e.optBoolean("draft")) return@mapNotNull null
                val published = runCatching { java.time.Instant.parse(e.optString("published_at")).toEpochMilli() }.getOrNull() ?: return@mapNotNull null
                val assets = e.optJSONArray("assets")
                val apk = assets?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("name") in listOf(app.asset, app.newAsset) }?.optString("browser_download_url") }
                PublishedBuild(build, published, e.optBoolean("prerelease"), apk, e.optString("html_url"))
            }
        }
        val pick = Channels.pick(builds, channel, System.currentTimeMillis(), listIsFull = builds.size >= LISTED) ?: return null
        val apk = pick.apkUrl ?: "https://github.com/${app.repo}/releases/download/build-${pick.build}/${app.asset}"
        return Release(app, pick.build, apk, pick.pageUrl, channel)
    }

    data class Note(val build: Int, val message: String?)

    /**
     * Fetch notes only when someone opens What's new, leaving update checks independent.
     * Pre-releases are only worth describing to those on Nightly, the one channel that offers them.
     */
    suspend fun notes(http: OkHttpClient, app: ShoalApp, includePrereleases: Boolean = false): List<Note> = withContext(Dispatchers.IO) {
        check(NetworkPolicy.allowed()) { "Release notes need an allowed network" }
        val request = Request.Builder()
            .url("https://api.github.com/repos/${repoOf(app)}/releases?per_page=30")
            .build()
        http.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Couldn't load release notes" }
            val entries = org.json.JSONArray(response.body?.string() ?: error("Missing release notes"))
            (0 until entries.length()).mapNotNull { index ->
                val entry = entries.getJSONObject(index)
                val build = notedBuild(entry.optString("tag_name"), entry.optBoolean("draft"), entry.optBoolean("prerelease"), includePrereleases)
                if (build == null) null
                else Note(build, releaseMessage(entry.optString("body", "")))
            }.distinctBy { it.build }.sortedByDescending { it.build }
        }
    }

    /**
     * What a release changed, in one line, or null if its notes don't say. Asked for once per build:
     * GitHub only answers so many of these an hour.
     */
    suspend fun headline(http: OkHttpClient, release: Release): String? = withContext(Dispatchers.IO) {
        val key = "headline-${release.app.packageName}"
        saved.getString(key, null)?.let { if (it.substringBefore('\n') == "${release.build}") return@withContext it.substringAfter('\n').ifEmpty { null } }
        val request = Request.Builder().url("https://api.github.com/repos/${repoOf(release.app)}/releases/tags/build-${release.build}").build()
        val line = http.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Couldn't load release notes" }
            releaseMessage(org.json.JSONObject(response.body?.string() ?: error("Missing release notes")).optString("body", ""))?.let(NotesMarkdown::headline)
        }
        saved.edit().putString(key, "${release.build}\n${line.orEmpty()}").apply()
        line
    }

    /** The build a release's notes describe, or null if the release shouldn't be listed. */
    internal fun notedBuild(tag: String, draft: Boolean, prerelease: Boolean, includePrereleases: Boolean): Int? =
        tag.takeIf { it.matches(Regex("build-[0-9]+")) && !draft && (includePrereleases || !prerelease) }?.let(::buildOf)

    /** Just the changes from a release's description, or null if it doesn't list any. */
    internal fun releaseMessage(body: String): String? = body.replace("\r\n", "\n").trim()
        .replace(notesHeading, "").trim()
        .replace(installParagraph, "")
        .trim().takeIf { it.isNotEmpty() && it != "null" }

    /** Our own heading above these already says this. */
    private val notesHeading = Regex("""^#{1,6}[ \t]+What['’]s new[ \t]*(\n|$)""", RegexOption.IGNORE_CASE)

    /** The closing "Install CuttleApps.apk below. …", which older releases have as their whole description. */
    private val installParagraph = Regex("""(^|\n[ \t]*\n)[ \t]*Install `?[\w\-]+\.apk`? below[.,][^\n]*$""")

    /** The installed build (version code), or null if the app isn't installed. */
    fun installedBuild(context: Context, app: ShoalApp): Int? = runCatching {
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(app.packageName, 0)).toInt()
    }.getOrNull()

    /**
     * Clears out downloads nothing needs any more: APKs no newer than what's installed, and part
     * files left behind when Android stopped Cuttle Apps. Recent part files may still be in use.
     */
    fun cleanUp(dir: File, installed: Map<String, Int>, now: Long) {
        for (file in dir.listFiles().orEmpty()) {
            val apk = Regex("""(.+)-(\d+)\.apk""").matchEntire(file.name)?.groupValues
            val unneeded = if (apk != null) (apk[2].toIntOrNull() ?: 0) <= (installed[apk[1]] ?: -1)
                else file.name.endsWith(".part") && now - file.lastModified() > 24 * 60 * 60 * 1000L
            if (unneeded) file.delete()
        }
    }

    /**
     * Where a release's APK may be, best first: the small one for this phone's processor, named like
     * CuttleTube-arm64-v8a.apk, then the one for every phone. Not every app or release has the small
     * ones, and releases from before the rename only have the old name.
     */
    internal fun downloadUrls(release: Release, abi: String?): List<String> {
        val folder = release.apkUrl.substringBeforeLast('/')
        val small = if (abi.isNullOrEmpty()) emptyList() else listOfNotNull(release.app.newAsset, release.app.asset).map { "$folder/${it.removeSuffix(".apk")}-$abi.apk" }
        return (small + release.apkUrl + listOfNotNull(release.app.newAsset?.let { "$folder/$it" })).distinct()
    }

    /** Downloads a release's APK into the cache, reporting progress from 0 to 1. */
    suspend fun download(http: OkHttpClient, release: Release, dir: File,
        allowDownload: () -> Boolean = NetworkPolicy::downloadsAllowed,
        abi: String? = Build.SUPPORTED_ABIS?.firstOrNull(),
        verified: (File) -> Boolean = { verify(io.github.shoalapps.shoal.Graph.app, it, release.app) == null },
        onCall: (okhttp3.Call) -> Unit = {},
        onProgress: (Progress) -> Unit): File = withContext(Dispatchers.IO) {
        val out = File(dir, "${release.app.packageName}-${release.build}.apk")
        if (out.isFile && verified(out)) return@withContext out
        check(allowDownload()) { "Download paused. Connect to an allowed network; Data Saver takes precedence." }
        val partial = File.createTempFile("${release.app.packageName}-${release.build}-", ".part", dir)
        try {
            fun get(url: String) = http.newCall(Request.Builder().url(url).build()).also(onCall).execute()
            val candidates = downloadUrls(release, abi)
            var answer = get(candidates.first())
            for (next in candidates.drop(1)) {
                if (answer.code != 404) break
                answer.close()
                answer = get(next)
            }
            answer.use { resp ->
                check(resp.isSuccessful) { "Download failed (${resp.code})" }
                val body = resp.body ?: error("Empty download")
                val total = body.contentLength().takeIf { it > 0 }
                partial.outputStream().use { sink ->
                    body.byteStream().use { src ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            check(allowDownload()) { "Download paused by network settings" }
                            val n = src.read(buf)
                            if (n < 0) break
                            sink.write(buf, 0, n)
                            done += n
                            onProgress(Progress(done, total))
                        }
                    }
                }
            }
            check(partial.renameTo(out)) { "Couldn't save the download" }
            out
        } catch (e: Exception) {
            // Failed downloads cannot leave a partial APK or damage an existing one.
            partial.delete()
            throw e
        }
    }

    /**
     * Checks a downloaded APK is the app it should be and is signed with the Cuttle Apps release key.
     * Returns why not, or null when it's fine.
     */
    fun verify(context: Context, apk: File, app: ShoalApp): String? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val info = pm.getPackageArchiveInfo(apk.path, flags) ?: return "The download isn't a valid app"
        if (info.packageName != app.packageName) return "The download is a different app (${info.packageName})"
        val certs = if (Build.VERSION.SDK_INT >= 28) {
            val s = info.signingInfo ?: return "The download isn't signed"
            if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION") info.signatures
        } ?: return "The download isn't signed"
        val ok = certs.any { sha256(it.toByteArray()) == Catalog.RELEASE_CERT_SHA256 }
        return if (ok) null else "The download isn't signed by Cuttle Apps, so it wasn't installed"
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }
}
