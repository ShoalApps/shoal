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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Telemetry.askOnce(this)
        DataMover.offerUninstall(this)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            highlight.value = callerOf(intent)
            screenFrom(intent)
            if (intent?.action == ACTION_CHECK_UPDATES) Graph.scope.launch { Graph.check() }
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
                when (screen) {
                    "setup" -> io.github.shoalapps.shoal.ui.SetupScreen(onDone = { Graph.store.setupDone = true; screen = "home" })
                    "settings" -> SettingsScreen(onBack = { screen = "home" }, onSetup = { screen = "setup" }, onHistory = { screen = "history" })
                    "history" -> io.github.shoalapps.shoal.ui.UpdateHistoryScreen(onBack = { screen = "settings" })
                    "changes" -> io.github.shoalapps.shoal.ui.ChangesScreen(onBack = { screen = "home" })
                    "accounts" -> io.github.shoalapps.shoal.ui.AccountsScreen(onBack = { screen = "home" })
                    else -> kept.SaveableStateProvider("home") { HomeScreen(highlight.value, onSettings = { screen = "settings" }, onAccounts = { screen = "accounts" }, onChanges = { screen = "changes" }) }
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
        if (intent.action == ACTION_CHECK_UPDATES) {
            screen.value = "home"
            Graph.scope.launch { Graph.check() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SCREEN, screen.value)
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
        const val EXTRA_PACKAGE = "package"
        private const val STATE_SCREEN = "screen"
    }
}
