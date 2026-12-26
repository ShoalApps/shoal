package io.github.shoalapps.shoal.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
data class Settings(
    /** 0 = follow the phone, 1 = light, 2 = dark */
    val theme: Int = 0,
    val dynamicColor: Boolean = true,
    /** Pure black backgrounds in the dark theme, for OLED screens. */
    val pitchBlack: Boolean = false,
    /** "auto", "standard", "shizuku" or "root" */
    val installMethod: String = "auto",
    /** Check daily and install updates in the background. */
    val autoUpdate: Boolean = true,
    val wifiOnly: Boolean = true,
    /** "stable", "beta" or "nightly": see [Channel]. */
    val channel: String = "nightly",
)

/** Settings, kept privately on the phone. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("manager", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _settings = MutableStateFlow(prefs.getString("settings", null)?.let { runCatching { json.decodeFromString<Settings>(it) }.getOrNull() } ?: Settings())
    val settings: StateFlow<Settings> = _settings

    fun updateSettings(change: (Settings) -> Settings) {
        _settings.update(change)
        prefs.edit().putString("settings", json.encodeToString(Settings.serializer(), _settings.value)).apply()
    }

    private val _heldPackages = MutableStateFlow(prefs.getStringSet("heldPackages", emptySet()).orEmpty().toSet())
    val heldPackages: StateFlow<Set<String>> = _heldPackages

    /** Holds follow package names, even if an app is removed or no longer in the catalog. */
    fun setHeld(packageName: String, held: Boolean) {
        _heldPackages.update { if (held) it + packageName else it - packageName }
        prefs.edit().putStringSet("heldPackages", _heldPackages.value).apply()
    }

    /** Set once root worked, so automatic mode doesn't ask the root manager on every check. */
    var rootGranted: Boolean
        get() = prefs.getBoolean("rootGranted", false)
        set(value) = prefs.edit().putBoolean("rootGranted", value).apply()

    /** Whether the setup screen has been seen. */
    var setupDone: Boolean
        get() = prefs.getBoolean("setupDone", false)
        set(value) = prefs.edit().putBoolean("setupDone", value).apply()

    /** The updates the background check has already told you about, as "package:build". */
    var announced: Set<String>
        get() = prefs.getStringSet("announced", emptySet()).orEmpty().toSet()
        set(value) = prefs.edit().putStringSet("announced", value).apply()

    /** The update the background check last tried to install for an app, as its build and when. */
    fun backgroundTry(packageName: String): Pair<Int, Long>? =
        prefs.getInt("tried-build-$packageName", -1).takeIf { it >= 0 }?.let { it to prefs.getLong("tried-time-$packageName", 0) }
    fun setBackgroundTry(packageName: String, build: Int, time: Long) =
        prefs.edit().putInt("tried-build-$packageName", build).putLong("tried-time-$packageName", time).apply()

    /** Updates waiting for their app to not be in use, by package, as the build and since when. */
    private val _postponed = MutableStateFlow(
        prefs.all.filterKeys { it.startsWith(POSTPONED) }.mapNotNull { (key, value) ->
            val (build, since) = (value as? String)?.split(':')?.takeIf { it.size == 2 } ?: return@mapNotNull null
            key.removePrefix(POSTPONED) to ((build.toIntOrNull() ?: return@mapNotNull null) to (since.toLongOrNull() ?: return@mapNotNull null))
        }.toMap(),
    )
    val postponed: StateFlow<Map<String, Pair<Int, Long>>> = _postponed

    /** Counts from the first time this build had to wait. */
    @Synchronized
    fun postpone(packageName: String, build: Int, now: Long) {
        if (_postponed.value[packageName]?.first == build) return
        _postponed.update { it + (packageName to (build to now)) }
        prefs.edit().putString(POSTPONED + packageName, "$build:$now").apply()
    }

    @Synchronized
    fun forgetPostponed(packageName: String) {
        if (packageName !in _postponed.value) return
        _postponed.update { it - packageName }
        prefs.edit().remove(POSTPONED + packageName).apply()
    }

    /** The Cuttle Apps build whose arrival was last dealt with; 0 before the first. */
    var ownBuild: Int
        get() = prefs.getInt("ownBuild", 0)
        set(value) = prefs.edit().putInt("ownBuild", value).apply()

    /** When the newest change you've seen on What's new was published. */
    private val _changesSeen = MutableStateFlow(prefs.getLong("changesSeen", 0))
    val changesSeen: StateFlow<Long> = _changesSeen
    fun sawChanges(published: Long) {
        if (published <= _changesSeen.value) return
        _changesSeen.value = published
        prefs.edit().putLong("changesSeen", published).apply()
    }

    var lastCheck: Long
        get() = prefs.getLong("lastCheck", 0)
        set(value) = prefs.edit().putLong("lastCheck", value).apply()

    /** Problems put aside on the home screen, and until when. */
    private val _noticesAside = MutableStateFlow(prefs.all.filterKeys { it.startsWith(ASIDE) }.mapNotNull { (key, until) -> (until as? Long)?.let { key.removePrefix(ASIDE) to it } }.toMap())
    val noticesAside: StateFlow<Map<String, Long>> = _noticesAside
    fun putAside(notice: String) {
        val until = System.currentTimeMillis() + 30 * 24 * 60 * 60 * 1000L
        _noticesAside.value += notice to until
        prefs.edit().putLong(ASIDE + notice, until).apply()
    }

    /** When the hourly check last ran by itself. */
    var lastHourly: Long
        get() = prefs.getLong("lastHourly", 0)
        set(value) = prefs.edit().putLong("lastHourly", value).apply()

    private val historySerializer = ListSerializer(HistoryEntry.serializer())
    private val _history = MutableStateFlow(prefs.getString("history", null)?.let { runCatching { json.decodeFromString(historySerializer, it) }.getOrNull() } ?: emptyList())
    /** Installs, updates and failures, newest first. */
    val history: StateFlow<List<HistoryEntry>> = _history

    @Synchronized
    fun record(entry: HistoryEntry) {
        _history.update { UpdateHistory.add(it, entry) }
        prefs.edit().putString("history", json.encodeToString(historySerializer, _history.value)).apply()
    }

    @Synchronized
    fun clearHistory() {
        _history.value = emptyList()
        prefs.edit().remove("history").apply()
    }

    private val attemptsSerializer = MapSerializer(String.serializer(), Attempt.serializer())
    private var attemptsCache: Map<String, Attempt> = prefs.getString("attempts", null)?.let { runCatching { json.decodeFromString(attemptsSerializer, it) }.getOrNull() } ?: emptyMap()

    /** Installs that have started but not finished, by package. */
    val attempts: Map<String, Attempt> @Synchronized get() = attemptsCache

    @Synchronized
    fun setAttempt(packageName: String, attempt: Attempt?) {
        attemptsCache = if (attempt == null) attemptsCache - packageName else attemptsCache + (packageName to attempt)
        // Written straight away: Cuttle Apps updating itself is stopped by Android part-way through.
        prefs.edit().putString("attempts", json.encodeToString(attemptsSerializer, attemptsCache)).commit()
    }
}

/** What the names of problems put aside, and of updates that wait, start with among the preferences. */
private const val ASIDE = "aside-"
private const val POSTPONED = "postponed-"
