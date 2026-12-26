package io.github.shoalapps.shoal

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The colours the icon comes in. Each is an <activity-alias> in the manifest, and only the chosen one is on, so Android
 * remembers the choice. The first keeps the name the launcher has always known, so icons on home screens stay there.
 */
enum class IconChoice(val label: String, private val alias: String, @ColorRes val background: Int, @DrawableRes val foreground: Int) {
    REEF("Reef", "MainActivity", R.color.icon_bg, R.drawable.ic_launcher_foreground),
    OCEAN("Ocean", "IconOcean", R.color.icon_bg_ocean, R.drawable.ic_launcher_ocean),
    CORAL("Coral", "IconCoral", R.color.icon_bg_coral, R.drawable.ic_launcher_coral),
    URCHIN("Urchin", "IconUrchin", R.color.icon_bg_urchin, R.drawable.ic_launcher_urchin),
    ANEMONE("Anemone", "IconAnemone", R.color.icon_bg_anemone, R.drawable.ic_launcher_anemone),
    KELP("Kelp", "IconKelp", R.color.icon_bg_kelp, R.drawable.ic_launcher_kelp),
    DEEP("Deep sea", "IconDeep", R.color.icon_bg_deep, R.drawable.ic_launcher_deep);

    // Debug builds have another package name, but the same class names.
    private fun component(context: Context) = ComponentName(context.packageName, "io.github.shoalapps.shoal.$alias")

    private fun isOn(context: Context) = when (context.packageManager.getComponentEnabledSetting(component(context))) {
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> this == REEF
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        else -> false
    }

    private fun turn(context: Context, on: Boolean) {
        if (isOn(context) == on) return
        val state = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        context.packageManager.setComponentEnabledSetting(component(context), state, PackageManager.DONT_KILL_APP)
    }

    companion object {
        /** Picked, but not on the home screen yet. */
        var picked by mutableStateOf<IconChoice?>(null)

        fun current(context: Context) = entries.firstOrNull { it.isOn(context) } ?: REEF

        /** Changes the icon. Android closes an app that does this while it's open, so it waits until you've left. */
        fun apply(context: Context) {
            val choice = picked ?: return
            picked = null
            // The new one first, so there's always an icon.
            choice.turn(context, true)
            entries.forEach { if (it != choice) it.turn(context, false) }
            // Android drops the shortcuts along with the icon they were on.
            Shortcuts.publish(context)
        }
    }
}
