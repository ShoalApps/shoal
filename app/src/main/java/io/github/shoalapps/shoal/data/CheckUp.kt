package io.github.shoalapps.shoal.data

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import io.github.shoalapps.shoal.Graph

/** Finds out why updates might not arrive. */
object CheckUp {
    /** What a finding offers to do about it. */
    enum class Fix { INTERNET, DATA_SAVER, MOBILE_DATA, TRY_AGAIN, INSTALLING, BATTERY, APP_PAGE, NOTIFICATIONS, AUTOMATIC, SPACE }

    data class Finding(val title: String, val detail: String? = null, val fix: Fix? = null) {
        val fine get() = fix == null
    }

    /** How things are on this phone. */
    data class Facts(
        val online: Boolean = true,
        val dataSaver: Boolean = false,
        val waitsForWifi: Boolean = false,
        /** Null until GitHub has been asked. */
        val githubAnswers: Boolean? = true,
        val canInstall: Boolean = true,
        val backgroundBlocked: Boolean = false,
        val batteryUnlimited: Boolean = true,
        val notifications: Boolean = true,
        val automatic: Boolean = true,
        /** When the hourly check last ran, or 0, and how long this version has been installed: updating it starts the count again. */
        val lastHourly: Long = 0,
        val installedFor: Long = 0,
        val space: Long = Long.MAX_VALUE,
        val held: List<String> = emptyList(),
    )

    private const val HOUR = 60 * 60 * 1000L
    /** Android bunches checks together to save the battery, so a few hours is still normal. */
    private const val LATE = 6 * HOUR
    private const val DAY = 24 * HOUR
    private const val LITTLE_SPACE = 300_000_000L

    fun look(context: Context, githubAnswers: Boolean?, method: Installer.Method?, now: Long = System.currentTimeMillis()): Facts {
        val settings = Graph.store.settings.value
        val network = context.getSystemService(ConnectivityManager::class.java)
        val metered = network.isActiveNetworkMetered
        return Facts(
            online = NetworkPolicy.online(),
            dataSaver = metered && network.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED,
            waitsForWifi = metered && settings.wifiOnly,
            githubAnswers = githubAnswers,
            canInstall = method == Installer.Method.SHIZUKU || method == Installer.Method.ROOT || context.packageManager.canRequestPackageInstalls(),
            backgroundBlocked = Build.VERSION.SDK_INT >= 28 && context.getSystemService(ActivityManager::class.java).isBackgroundRestricted,
            batteryUnlimited = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
            notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            automatic = settings.autoUpdate,
            lastHourly = Graph.store.lastHourly,
            installedFor = runCatching { now - context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0),
            space = context.cacheDir.usableSpace,
            held = Catalog.apps.filter { it.packageName in Graph.store.heldPackages.value }.map { it.name },
        )
    }

    /** What the facts mean, in the order updates depend on them. [ago] and [amount] put a time and an amount in words. */
    fun findings(facts: Facts, now: Long, ago: (Long) -> String, amount: (Long) -> String): List<Finding> = buildList {
        with(facts) {
            when {
                !online -> add(Finding("No internet connection", "Updates arrive once you're connected.", Fix.INTERNET))
                dataSaver -> add(Finding("Data Saver is holding updates back", "Let Cuttle Apps use data in the background, or connect to Wi-Fi.", Fix.DATA_SAVER))
                waitsForWifi -> add(Finding("Updates wait for Wi-Fi", "You're on mobile data, and Cuttle Apps is set to wait.", Fix.MOBILE_DATA))
                else -> add(Finding("Connected to the internet"))
            }
            // Without a connection, or with Data Saver in the way, it wasn't asked.
            if (online && !dataSaver) when (githubAnswers) {
                true -> add(Finding("GitHub answers", "That's where the apps and their updates come from."))
                false -> add(Finding("GitHub isn't answering", "It may be busy. Cuttle Apps keeps trying every hour.", Fix.TRY_AGAIN))
                null -> Unit
            }
            add(if (canInstall) Finding("Allowed to install updates") else Finding("Not allowed to install updates", "Without this, it can't update anything.", Fix.INSTALLING))
            if (!automatic) add(Finding("Automatic updates are off", "Cuttle Apps only looks for updates while it's open.", Fix.AUTOMATIC))
            else {
                val late = now - lastHourly > LATE && installedFor > LATE
                when {
                    backgroundBlocked -> add(Finding("Android blocks Cuttle Apps in the background", "The hourly check can't run. In Android's settings for Cuttle Apps, find Battery and choose Unrestricted.", Fix.APP_PAGE))
                    !batteryUnlimited -> add(Finding("Battery optimisation is on", "Android can put off the hourly check, sometimes for days.", Fix.BATTERY))
                    else -> add(Finding("No battery limits"))
                }
                when {
                    late && lastHourly > 0 -> add(Finding("The hourly check is late", "It last ran ${ago(lastHourly)}. Opening Cuttle Apps starts it again, but some phones have their own battery settings that stop it.", Fix.APP_PAGE))
                    late -> add(Finding("The hourly check hasn't run", "Some phones have their own battery settings that stop it.", Fix.APP_PAGE))
                    lastHourly > 0 -> add(Finding("The hourly check is running", "It last ran ${ago(lastHourly)}."))
                    else -> add(Finding("The hourly check is planned", "It starts by itself."))
                }
            }
            add(if (notifications) Finding("Notifications are on") else Finding("Notifications are off", "You won't hear about updates that need a tap.", Fix.NOTIFICATIONS))
            add(if (space >= LITTLE_SPACE) Finding("Enough space for downloads") else Finding("Space is running low", "Only ${amount(space)} left on this phone.", Fix.SPACE))
            if (held.isNotEmpty()) add(Finding("Keeping a version: ${held.joinToString()}", "It won't update until you turn that off on its page."))
        }
    }

    /**
     * The one thing worth saying without being asked, or null. Only what stops updates from arriving
     * by themselves counts, and only once that's lasted: a night without a check is nothing unusual,
     * and a new install still has its questions to ask. What's in [aside] isn't brought up.
     */
    fun notice(facts: Facts, now: Long, silent: Boolean, aside: Set<String>, ago: (Long) -> String, amount: (Long) -> String): Finding? {
        if (!facts.automatic) return null
        val settled = facts.installedFor > DAY
        val worth = buildList {
            if (facts.backgroundBlocked || (settled && now - facts.lastHourly > DAY)) add(Fix.APP_PAGE)
            if (settled) add(Fix.INSTALLING)
            add(Fix.DATA_SAVER)
            // Silent installs have nothing to ask.
            if (settled && !silent) add(Fix.NOTIFICATIONS)
            add(Fix.SPACE)
        }.filter { it.name !in aside }
        val found = findings(facts, now, ago, amount)
        return worth.firstNotNullOfOrNull { fix -> found.find { it.fix == fix } }
    }

    /** For a bug report, always in English. */
    fun report(version: String, method: String, channel: String, findings: List<Finding>): String = buildString {
        appendLine("Cuttle Apps $version, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Installs with $method, channel $channel")
        findings.forEach { appendLine("${if (it.fine) "✓" else "✗"} ${it.title}${it.detail?.let { d -> ": $d" }.orEmpty()}") }
    }.trim()
}
