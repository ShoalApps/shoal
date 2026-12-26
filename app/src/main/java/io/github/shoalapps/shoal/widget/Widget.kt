package io.github.shoalapps.shoal.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.appwidget.updateAll
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.R

/** Bumped on every refresh: a widget that is still being drawn recomposes instead of starting again. */
private val refreshes = mutableIntStateOf(0)

/** Whether every app is up to date, with a button to update. */
class ShoalWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
        val main = io.github.shoalapps.shoal.MainActivity::class.java
        val check = actionStartActivity(Intent("io.github.shoalapps.shoal.CHECK_UPDATES").setClass(context, main).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val update = actionStartActivity(Intent(io.github.shoalapps.shoal.MainActivity.ACTION_UPDATE_ALL).setClass(context, main).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        provideContent {
            val (updates, checked) = remember(refreshes.intValue) { prefs.getInt("updates", 0) to Graph.store.lastCheck }
            GlanceTheme {
                WidgetSurface {
                    WidgetHeader("Cuttle Apps", actionStartActivity(Intent(context, io.github.shoalapps.shoal.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)))
                    Spacer(GlanceModifier.defaultWeight())
                    Text(
                        AppLanguage.translate(when { updates > 1 -> "$updates updates ready"; updates == 1 -> "1 update ready"; checked == 0L -> "Open Cuttle Apps to check for updates"; else -> "All your apps are up to date" }),
                        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        maxLines = 2,
                    )
                    if (checked != 0L && LocalSize.current.height >= 180.dp) Text(
                        lastChecked(checked),
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
                        maxLines = 1,
                    )
                    ButtonRow(
                        Triple(R.drawable.ic_w_update, if (updates > 0) "Update all" else "Check now", if (updates > 0) update else check),
                        Triple(R.drawable.ic_w_person, "Accounts", open(context, "shoal://accounts", main)),
                    )
                }
            }
        }
    }
}

private fun lastChecked(time: Long): String {
    val now = System.currentTimeMillis()
    if (now - time < DateUtils.MINUTE_IN_MILLIS) return AppLanguage.translate("Last checked just now")
    val ago = DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
    return AppLanguage.translate("Last checked $ago")
}

class ShoalWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShoalWidget()
}

/** Remembers how many updates are waiting, and refreshes the widget and the tile. */
suspend fun recordUpdates(context: Context, count: Int) {
    context.getSharedPreferences("widget", Context.MODE_PRIVATE).edit().putInt("updates", count).apply()
    refreshes.intValue++
    runCatching { ShoalWidget().updateAll(context) }
    runCatching { android.service.quicksettings.TileService.requestListeningState(context, android.content.ComponentName(context, UpdateTile::class.java)) }
}


/** A rounded tonal button with an icon and a label, like the apps' own. */
@Composable
internal fun WidgetButton(icon: Int, label: String, action: Action, modifier: GlanceModifier = GlanceModifier) {
    val text = AppLanguage.translate(label)
    Column(modifier.clickable(action), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            GlanceModifier.size(48.dp).cornerRadius(16.dp).background(GlanceTheme.colors.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Image(ImageProvider(icon), text, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer))
        }
        Text(text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp), maxLines = 1, modifier = GlanceModifier.padding(top = 4.dp))
    }
}

/** The app's fish and name along the top. */
@Composable
internal fun WidgetHeader(name: String, open: Action) {
    Row(GlanceModifier.fillMaxWidth().clickable(open), verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(R.drawable.ic_widget_badge), null, GlanceModifier.size(26.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
        Text(name, style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp), modifier = GlanceModifier.padding(start = 6.dp))
    }
}

/** The widget's rounded surface. */
@Composable
internal fun WidgetSurface(content: @Composable ColumnScope.() -> Unit) {
    Column(
        GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(28.dp).padding(14.dp),
    ) { content() }
}

/** A row of buttons spread across the widget. */
@Composable
internal fun ButtonRow(vararg buttons: Triple<Int, String, Action>) {
    Row(GlanceModifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        buttons.forEach { (icon, label, action) -> WidgetButton(icon, label, action, GlanceModifier.defaultWeight()) }
    }
}

internal fun open(context: Context, uri: String, cls: Class<*>): Action =
    actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setClass(context, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
