package io.github.shoalapps.shoal

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** The shortcuts shown when you hold Cuttle Apps' icon in the launcher. */
object Shortcuts {
    /** Publishes them in the app's language. Reads the translations, so call it off the main thread. */
    fun publish(context: Context) {
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(context, listOf(
                shortcut(context, "check", "Check for updates", R.drawable.ic_shortcut_update, 0, Intent(CuttleActivity.ACTION_CHECK_UPDATES)),
                shortcut(context, "accounts", "Accounts", R.drawable.ic_shortcut_person, 1, Intent(Intent.ACTION_VIEW, Uri.parse("shoal://accounts"))),
                shortcut(context, "history", "Update history", R.drawable.ic_shortcut_history, 2, Intent(Intent.ACTION_VIEW, Uri.parse("shoal://history"))),
            ))
        }
    }

    private fun shortcut(context: Context, id: String, label: String, icon: Int, rank: Int, intent: Intent) =
        ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(AppLanguage.translate(label))
            .setIcon(IconCompat.createWithResource(context, icon))
            .setRank(rank)
            .setIntent(intent.setClass(context, CuttleActivity::class.java))
            .build()
}
