package io.github.shoalapps.shoal.data

import androidx.compose.runtime.mutableStateMapOf
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.ui.NotesMarkdown
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * What every build of every app changed. Kept on the phone, so it can be read offline and GitHub is
 * only asked again once there's a build it doesn't cover.
 */
object Changelog {
    private val notes = mutableStateMapOf<String, List<Releases.Note>>()
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Releases.Note.serializer())
    private val mutex = Mutex()
    private val asked = mutableMapOf<String, Pair<Int?, Long>>()
    private const val KEPT = 30
    private fun file(app: ShoalApp) = File(Graph.app.filesDir, "changelog/${app.packageName}.json")

    /** Reads what was kept last time. */
    fun restore() {
        for (app in Catalog.apps) {
            val kept = runCatching { json.decodeFromString(serializer, file(app).readText()) }.getOrNull() ?: continue
            if (app.packageName !in notes) notes[app.packageName] = withoutRepeats(kept)
        }
    }

    /** An app's builds, newest first, or null if they haven't been read yet. Pre-releases are only for those on Nightly. */
    fun of(app: ShoalApp, channel: Channel = Channel.of(Graph.store.settings.value.channel)): List<Releases.Note>? =
        notes[app.packageName]?.filter { channel == Channel.NIGHTLY || !it.prerelease }

    /** What an update from [installed] to [latest] brings, one line for each change. */
    fun changes(app: ShoalApp, installed: Int?, latest: Int): List<String> = changesBetween(of(app).orEmpty(), installed, latest)

    internal fun changesBetween(notes: List<Releases.Note>, installed: Int?, latest: Int): List<String> =
        notes.filter { it.build <= latest && if (installed == null) it.build == latest else it.build > installed }
            .flatMap { note -> note.message?.let(NotesMarkdown::titles).orEmpty() }.distinct()

    /**
     * Each change under the build that first had it. A release made only to put another one right
     * often lists the same changes again. [notes] are newest first.
     */
    internal fun withoutRepeats(notes: List<Releases.Note>): List<Releases.Note> = notes.mapIndexed { i, note ->
        // Beta and Stable don't show pre-releases, so what those said first still has to be said.
        val said = notes.drop(i + 1).filter { note.prerelease || !it.prerelease }.flatMap { it.message?.let(NotesMarkdown::bullets).orEmpty() }.toSet()
        note.copy(message = note.message?.let { NotesMarkdown.without(it, said) })
    }

    /** Every app's builds that changed something worth reading, newest first. */
    fun timeline(): List<Pair<ShoalApp, Releases.Note>> = Catalog.apps
        .flatMap { app -> of(app).orEmpty().filter { note -> note.message?.let(NotesMarkdown::titles).orEmpty().isNotEmpty() }.map { app to it } }
        .sortedByDescending { it.second.published }

    /** Makes sure [build] is covered, asking GitHub if it isn't. Fails if GitHub can't be reached. */
    suspend fun load(app: ShoalApp, build: Int?, again: Boolean = false) = mutex.withLock {
        if (app.packageName !in notes) withContext(Dispatchers.IO) { restore() }
        val known = notes[app.packageName]
        if (known != null && (build == null || known.any { it.build >= build })) return@withLock
        // A build GitHub's list leaves out isn't asked for at every check.
        val (lastBuild, lastTime) = asked[app.packageName] ?: (null to 0L)
        val now = System.currentTimeMillis()
        if (!again && known != null && lastBuild == build && now - lastTime < 60 * 60 * 1000L) return@withLock
        val fresh = try { Releases.notes(Graph.http, app) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { android.util.Log.w("CuttleApps", "No release notes for ${app.name}", e); throw e }
        // What was known before says which builds are pre-releases, and goes further back, than GitHub's feed does.
        val found = (fresh.map { note -> note.copy(prerelease = note.prerelease && known?.find { it.build == note.build }?.prerelease != false) } + known.orEmpty())
            .distinctBy { it.build }.sortedByDescending { it.build }.take(KEPT)
        asked[app.packageName] = build to now
        notes[app.packageName] = withoutRepeats(found)
        withContext(Dispatchers.IO) {
            runCatching {
                val file = file(app)
                file.parentFile?.mkdirs()
                file.writeText(json.encodeToString(serializer, found))
            }
        }
        Unit
    }

    /** The same, for when the words are nice to have but nothing waits for them. */
    suspend fun tryLoad(app: ShoalApp, build: Int?) {
        try { load(app, build) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }
}
