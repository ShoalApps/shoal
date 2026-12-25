package io.github.shoalapps.shoal

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import io.github.shoalapps.shoal.ui.HomeScreen
import io.github.shoalapps.shoal.ui.ManagerTheme
import io.github.shoalapps.shoal.ui.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: android.content.Context) { super.attachBaseContext(io.github.shoalapps.shoal.AppLanguage.wrap(base)) }
    /** The app whose "Check for updates" opened the Manager, if any. */
    private val highlight = mutableStateOf<String?>(null)
    /** The screen showing; the widget and launcher shortcuts can ask for one (shoal://accounts, shoal://history, shoal://changes). */
    private val screen = mutableStateOf("home")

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
            screen.value = savedInstanceState.getString(STATE_SCREEN) ?: "home"
        }
        // New installs and new builds are walked through setup once, which asks for this itself.
        if (!Graph.store.setupDone) screen.value = "setup"
        else if (savedInstanceState == null && Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        // Again each time, so the labels follow the app language.
        Graph.scope.launch(Dispatchers.IO) { Shortcuts.publish(applicationContext) }
        setContent {
            val settings by Graph.store.settings.collectAsState()
            ManagerTheme(settings) {
                var screen by screen
                BackHandler(enabled = screen != "home") {
                    if (screen == "setup") Graph.store.setupDone = true
                    screen = if (screen == "history") "settings" else "home"
                }
                // Coming back to the list finds it where it was left.
                val kept = rememberSaveableStateHolder()
                val app = screen.removePrefix(APP).takeIf { it != screen }?.let(io.github.shoalapps.shoal.data.Catalog::of)
                if (app != null) io.github.shoalapps.shoal.ui.AppPage(app, onBack = { screen = "home" })
                else when (screen) {
                    "setup" -> io.github.shoalapps.shoal.ui.SetupScreen(onDone = { Graph.store.setupDone = true; screen = "home" })
                    "settings" -> SettingsScreen(onBack = { screen = "home" }, onSetup = { screen = "setup" }, onHistory = { screen = "history" })
                    "history" -> io.github.shoalapps.shoal.ui.UpdateHistoryScreen(onBack = { screen = "settings" })
                    "changes" -> io.github.shoalapps.shoal.ui.ChangesScreen(onBack = { screen = "home" })
                    "accounts" -> io.github.shoalapps.shoal.ui.AccountsScreen(onBack = { screen = "home" })
                    else -> kept.SaveableStateProvider("home") { HomeScreen(highlight.value, onSettings = { screen = "settings" }, onAccounts = { screen = "accounts" }, onChanges = { screen = "changes" }, onApp = { screen = APP + it.packageName }, updateAsked = updateAsked.value, onUpdateStarted = { updateAsked.value = false }) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        highlight.value = callerOf(intent)
        // First-run setup comes before anything else.
        if (!Graph.store.setupDone) return
        screenFrom(intent)
        updateFrom(intent)
        if (intent.action == ACTION_CHECK_UPDATES) {
            screen.value = "home"
            Graph.scope.launch { Graph.check() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SCREEN, screen.value)
    }

    private fun updateFrom(intent: Intent) {
        if (intent.action != ACTION_UPDATE_ALL || !Graph.store.setupDone) return
        screen.value = "home"
        updateAsked.value = true
        io.github.shoalapps.shoal.data.UpdateWorker.clearReady(this)
    }

    private fun screenFrom(intent: Intent?) {
        val host = intent?.data?.takeIf { it.scheme == "shoal" }?.host ?: return
        if (host == "accounts" || host == "history" || host == "changes") screen.value = host
    }

    override fun onPause() {
        Graph.paused()
        super.onPause()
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
        private const val STATE_SCREEN = "screen"
    }
}
