package io.github.shoalapps.shoal.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Android closes Cuttle Apps to update it and doesn't open it again, so this says that it went in
 * and what changed.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        Graph.scope.launch(Dispatchers.IO) {
            try {
                val app = Catalog.manager
                val build = Releases.installedBuild(context, app) ?: return@launch
                val before = Graph.store.ownBuild
                Graph.store.ownBuild = build
                // Android only gives this a few seconds, and the news can do without the details.
                withTimeoutOrNull(6_000) { Changelog.tryLoad(app, build) }
                val changes = Changelog.changes(app, before.takeIf { it in 1 until build }, build).take(6)
                UpdateWorker.notify(
                    context, UpdateWorker.UPDATED_ITSELF, "Updated ${app.name}",
                    changes.ifEmpty { listOf(AppLanguage.translate("Tap to open it again")) }, if (changes.isEmpty()) null else "shoal://changes",
                )
            } finally {
                pending.finish()
            }
        }
    }
}
