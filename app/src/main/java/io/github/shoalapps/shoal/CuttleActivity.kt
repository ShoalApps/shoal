package io.github.shoalapps.shoal

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.ui.AccountsScreen
import io.github.shoalapps.shoal.ui.AppPage
import io.github.shoalapps.shoal.ui.ChangesScreen
import io.github.shoalapps.shoal.ui.CheckUpScreen
import io.github.shoalapps.shoal.ui.HomeScreen
import io.github.shoalapps.shoal.ui.ManagerTheme
import io.github.shoalapps.shoal.ui.Screens
import io.github.shoalapps.shoal.ui.SettingsScreen
import io.github.shoalapps.shoal.ui.SetupScreen
import io.github.shoalapps.shoal.ui.TwoPanes
import io.github.shoalapps.shoal.ui.UpdateHistoryScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CuttleActivity : ComponentActivity() {
    override fun attachBaseContext(base: android.content.Context) { super.attachBaseContext(io.github.shoalapps.shoal.AppLanguage.wrap(base)) }
    /** The app whose "Check for updates" opened the Manager, if any. */
    private val highlight = mutableStateOf<String?>(null)
    /** The screens open, the one showing last; the widget and launcher shortcuts can ask for one (shoal://accounts, shoal://history, shoal://changes, shoal://checkup, shoal://app/<package>). */
    private val stack = mutableStateOf(HOME)

    /** "Update" on a notification or "Update all" on the widget was tapped, and the home screen hasn't started yet. */
    private val updateAsked = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Telemetry.askOnce(this)
        DataMover.offerUninstall(this)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            highlight.value = callerOf(intent)
            screenFrom(intent)
            if (intent?.action == ACTION_CHECK_UPDATES) Graph.scope.launch { Graph.check() }
            // Reopened from the recent apps, this is an old tap.
            if (intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) updateFrom(intent)
        } else {
            // Recreated (a theme or language change, say): stay on the open screen, not the launch intent's.
            stack.value = savedInstanceState.getStringArrayList(STATE_SCREENS)?.takeIf { it.isNotEmpty() }?.toList() ?: HOME
        }
        // New installs and new builds are walked through setup once, which asks for this itself.
        if (!Graph.store.setupDone) show("setup")
        else if (savedInstanceState == null && Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        // Again each time, so the labels follow the app language.
        Graph.scope.launch(Dispatchers.IO) { Shortcuts.publish(applicationContext) }
        setContent {
            val settings by Graph.store.settings.collectAsState()
            ManagerTheme(settings) {
                val wide = LocalConfiguration.current.screenWidthDp >= WIDE && stack.value.last() != "setup"
                if (wide) TwoPanes(
                    list = { Screen("home", wide = true) },
                    // Only what's over the list is on the right; with nothing there, it has what changed lately.
                    beside = { Screens(listOf(BESIDE) + stack.value.drop(1), ::depth, onBack = ::back) { Screen(it, wide = true) } },
                ) else Screens(stack.value, ::depth, onBack = ::back) { Screen(it, wide = false) }
            }
        }
    }

    @Composable
    private fun Screen(name: String, wide: Boolean) {
        // A screen on its way out no longer answers taps. The list in the left pane always does.
        fun showing() = stack.value.last() == name || (wide && name == "home") || (name == BESIDE && stack.value.last() == "home")
        fun open(next: String) { if (showing()) stack.value = (if (name == "home") HOME else stack.value) + next }
        val back = { if (showing()) back() }
        val app = name.removePrefix(APP).takeIf { it != name }?.let(Catalog::of)
        if (app != null) AppPage(app, onBack = back)
        else when (name) {
            "setup" -> SetupScreen(onDone = back)
            "settings" -> SettingsScreen(onBack = back, onSetup = { show("setup") }, onHistory = { open("history") }, onCheckUp = { open("checkup") })
            "checkup" -> CheckUpScreen(onBack = back)
            "history" -> UpdateHistoryScreen(onBack = back)
            "changes" -> ChangesScreen(onBack = back, onApp = { open(APP + it.packageName) })
            BESIDE -> ChangesScreen(onBack = null, onApp = { open(APP + it.packageName) })
            "accounts" -> AccountsScreen(onBack = back)
            else -> HomeScreen(
                highlight.value, onSettings = { open("settings") }, onAccounts = { open("accounts") }, onChanges = { if (wide) show("home") else open("changes") },
                onApp = { open(APP + it.packageName) }, onCheckUp = { open("checkup") },
                beside = if (wide) stack.value.last().takeIf { it.startsWith(APP) }?.removePrefix(APP) else null, updateAsked = updateAsked.value, onUpdateStarted = { updateAsked.value = false },
            )
        }
    }

    private fun back() {
        if (stack.value.last() == "setup") Graph.store.setupDone = true
        stack.value = stack.value.dropLast(1).ifEmpty { HOME }
    }

    /** Opens a screen from outside, over the ones it's normally reached through. */
    private fun show(name: String) {
        stack.value = when (name) {
            "home" -> HOME
            "history", "checkup" -> HOME + "settings" + name
            else -> HOME + name
        }
    }

    /** How far in a screen is, which decides the way it moves. */
    private fun depth(name: String) = when {
        name == "home" || name == BESIDE -> 0
        name == "history" || name == "checkup" || name.startsWith(APP) -> 2
        else -> 1
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        highlight.value = callerOf(intent)
        // First-run setup comes before anything else.
        if (!Graph.store.setupDone) return
        screenFrom(intent)
        updateFrom(intent)
        if (intent.action == ACTION_CHECK_UPDATES) {
            show("home")
            Graph.scope.launch { Graph.check() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(STATE_SCREENS, ArrayList(stack.value))
    }

    private fun updateFrom(intent: Intent) {
        if (intent.action != ACTION_UPDATE_ALL || !Graph.store.setupDone) return
        show("home")
        updateAsked.value = true
        io.github.shoalapps.shoal.data.UpdateWorker.clearReady(this)
    }

    private fun screenFrom(intent: Intent?) {
        val link = intent?.data?.takeIf { it.scheme == "shoal" } ?: return
        when (val host = link.host) {
            "accounts", "history", "changes", "checkup" -> show(host)
            "app" -> Catalog.of(link.lastPathSegment.orEmpty())?.let { show(APP + it.packageName) }
        }
    }

    override fun onPause() {
        Graph.paused()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) Graph.left()
        if (IconChoice.picked != null && !isChangingConfigurations) Graph.scope.launch(Dispatchers.IO) { IconChoice.apply(applicationContext) }
    }

    override fun onResume() {
        super.onResume()
        Graph.resumed()
    }

    private fun callerOf(intent: Intent?): String? =
        if (intent?.action == ACTION_CHECK_UPDATES) intent.getStringExtra(EXTRA_PACKAGE)?.removeSuffix(".debug") else null

    companion object {
        const val ACTION_CHECK_UPDATES = "io.github.shoalapps.shoal.CHECK_UPDATES"
        /** Opens Cuttle Apps and starts every update that's ready. */
        const val ACTION_UPDATE_ALL = "io.github.shoalapps.shoal.UPDATE_ALL"
        const val EXTRA_PACKAGE = "package"
        /** An app's page, followed by its package name. */
        private const val APP = "app:"
        /** What's new, when it's there because nothing else is open. */
        private const val BESIDE = "beside"
        /** From this many dp across there's room for the list and another screen. */
        private const val WIDE = 840
        private const val STATE_SCREENS = "screens"
        private val HOME = listOf("home")
    }
}
