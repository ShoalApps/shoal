package io.github.shoalapps.shoal.widget

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.CuttleActivity
import io.github.shoalapps.shoal.R

/** Quick Settings: lit up while updates are waiting. Tapping it starts them, or looks for some. */
class UpdateTile : TileService() {
    private fun waiting() = getSharedPreferences("widget", MODE_PRIVATE).getInt("updates", 0)

    override fun onStartListening() {
        val tile = qsTile ?: return
        val updates = waiting()
        val words = AppLanguage.translate(when { updates > 1 -> "$updates updates ready"; updates == 1 -> "1 update ready"; else -> "Check for updates" })
        tile.state = if (updates > 0) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) {
            tile.label = "Cuttle Apps"
            tile.subtitle = words
        } else tile.label = words
        tile.updateTile()
    }

    override fun onClick() = unlockAndRun {
        val action = if (waiting() > 0) CuttleActivity.ACTION_UPDATE_ALL else CuttleActivity.ACTION_CHECK_UPDATES
        val intent = Intent(action).setClass(this, CuttleActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") startActivityAndCollapse(intent)
    }

    companion object {
        /** Android 13 and later can be asked to add it; before that it's added by editing the tiles. */
        val canAdd get() = Build.VERSION.SDK_INT >= 33

        fun add(context: Context) {
            if (Build.VERSION.SDK_INT < 33) return
            runCatching {
                context.getSystemService(StatusBarManager::class.java).requestAddTileService(
                    ComponentName(context, UpdateTile::class.java), "Cuttle Apps", Icon.createWithResource(context, R.drawable.ic_stat_cuttle), context.mainExecutor,
                ) { }
            }
        }
    }
}
