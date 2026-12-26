package io.github.shoalapps.shoal.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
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
import androidx.glance.layout.ContentScale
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
import io.github.shoalapps.shoal.CuttleActivity
import io.github.shoalapps.shoal.R
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.ShoalApp
import io.github.shoalapps.shoal.ui.cuttleIcon

/** Bumped on every refresh: a widget that is still being drawn recomposes instead of starting again. */
private val refreshes = mutableIntStateOf(0)

/**
 * How things stand, over the cuttlefish at sea like the app's own home screen, with a button to
 * update and the other apps one tap away.
 */
class ShoalWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val shown = remember(refreshes.intValue) { Shown.now(context) }
            GlanceTheme { AtSea(context, shown) }
        }
    }
}

/** What the widget says, read again at every refresh. */
private class Shown(val updates: Int, val waiting: Set<String>, val checked: Long, val installed: Set<String>) {
    companion object {
        fun now(context: Context): Shown {
            val kept = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
            return Shown(
                kept.getInt("updates", 0), kept.getStringSet("waiting", null).orEmpty().toSet(), Graph.store.lastCheck,
                Catalog.apps.map { it.packageName }.filterTo(mutableSetOf()) { context.packageManager.getLaunchIntentForPackage(it) != null },
            )
        }
    }
}

@Composable
private fun AtSea(context: Context, shown: Shown) {
    val height = LocalSize.current.height
    val short = height < 130.dp
    // Room for the cuttlefish below the apps, and for their names.
    val tall = height >= 190.dp
    val sea = if (tall) 64.dp else 40.dp
    val water = ColorFilter.tint(GlanceTheme.colors.primary)
    Box(GlanceModifier.fillMaxSize().background(GlanceTheme.colors.primaryContainer).cornerRadius(28.dp).clickable(manager(context))) {
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Image(ImageProvider(R.drawable.widget_sea_far), null, GlanceModifier.fillMaxWidth().height(sea), ContentScale.FillBounds, water)
        }
        if (tall) Box(GlanceModifier.fillMaxSize().padding(end = 24.dp, bottom = 18.dp), contentAlignment = Alignment.BottomEnd) {
            Image(ImageProvider(R.drawable.ic_swimming_cuttle), null, GlanceModifier.size(48.dp), colorFilter = water)
        }
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Image(ImageProvider(R.drawable.widget_sea_near), null, GlanceModifier.fillMaxWidth().height(sea), ContentScale.FillBounds, water)
        }
        Column(GlanceModifier.fillMaxSize().padding(if (short) 12.dp else 16.dp)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight().padding(end = 8.dp)) {
                    val (updates, checked) = shown.updates to shown.checked
                    Text(
                        AppLanguage.translate(when { updates > 1 -> "$updates updates ready"; updates == 1 -> "1 update ready"; checked == 0L -> "Open Cuttle Apps to check for updates"; else -> "All your apps are up to date" }),
                        style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = if (short) 14.sp else 16.sp, fontWeight = FontWeight.Bold),
                        maxLines = 2,
                    )
                    if (checked != 0L && !short) Text(
                        lastChecked(checked), style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 12.sp), maxLines = 1,
                    )
                }
                UpdateButton(context, shown.updates > 0, if (short) 40.dp else 48.dp)
            }
            Spacer(GlanceModifier.defaultWeight())
            Row(GlanceModifier.fillMaxWidth()) {
                (Catalog.apps - Catalog.manager).forEach { app ->
                    WidgetApp(context, app, app.packageName in shown.installed, app.packageName in shown.waiting, if (short) 40.dp else 48.dp, tall, GlanceModifier.defaultWeight())
                }
            }
            if (tall) {
                Spacer(GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.height(sea - 24.dp))
            }
        }
    }
}

/** Starts the updates, or looks for some. It only stands out while there are any. */
@Composable
private fun UpdateButton(context: Context, updates: Boolean, side: Dp) {
    val colours = GlanceTheme.colors
    Box(
        GlanceModifier.size(side).cornerRadius(side / 2).background(if (updates) colours.primary else colours.primaryContainer)
            .clickable(manager(context, if (updates) CuttleActivity.ACTION_UPDATE_ALL else CuttleActivity.ACTION_CHECK_UPDATES)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            ImageProvider(if (updates) R.drawable.ic_w_update else R.drawable.ic_w_check), AppLanguage.translate(if (updates) "Update all" else "Check now"),
            GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(if (updates) colours.onPrimary else colours.onPrimaryContainer),
        )
    }
}

/** An app to open, with a dot while an update to it waits. One that isn't installed is faded, and opens its page. */
@Composable
private fun WidgetApp(context: Context, app: ShoalApp, installed: Boolean, waiting: Boolean, side: Dp, named: Boolean, modifier: GlanceModifier) {
    val open = context.packageManager.getLaunchIntentForPackage(app.packageName)?.takeIf { installed }
        ?: Intent(Intent.ACTION_VIEW, Uri.parse("shoal://app/${app.packageName}")).setClass(context, CuttleActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    Column(modifier.clickable(actionStartActivity(open)), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.TopEnd) {
            Image(ImageProvider(remember(app, installed, side) { picture(context, app, side, installed) }), if (named) null else app.name, GlanceModifier.size(side))
            if (waiting) Box(contentAlignment = Alignment.Center) {
                Image(ImageProvider(R.drawable.widget_dot), null, GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primaryContainer))
                Image(ImageProvider(R.drawable.widget_dot), null, GlanceModifier.size(11.dp), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
            }
        }
        if (named) Text(app.name, style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 12.sp), maxLines = 1, modifier = GlanceModifier.padding(top = 4.dp))
    }
}

/** The app's icon as a picture: a widget can only round things itself from Android 12. */
private fun picture(context: Context, app: ShoalApp, side: Dp, installed: Boolean): Bitmap {
    val px = (side.value * context.resources.displayMetrics.density).toInt()
    val whole = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    // As far in as the app draws them.
    val around = (px * 12f / 52f).toInt()
    cuttleIcon(app).toList().forEach { id ->
        context.getDrawable(id)?.run { setBounds(-around, -around, px + around, px + around); draw(Canvas(whole)) }
    }
    val rounded = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = BitmapShader(whole, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        alpha = if (installed) 255 else 110
    }
    Canvas(rounded).drawRoundRect(0f, 0f, px.toFloat(), px.toFloat(), px * 16f / 52f, px * 16f / 52f, paint)
    return rounded
}

/** Opens Cuttle Apps, to do [action] if there is one. */
private fun manager(context: Context, action: String? = null): Action =
    actionStartActivity(Intent(action).setClass(context, CuttleActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

private fun lastChecked(time: Long): String {
    val now = System.currentTimeMillis()
    if (now - time < DateUtils.MINUTE_IN_MILLIS) return AppLanguage.translate("Last checked just now")
    val ago = DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
    return AppLanguage.translate("Last checked $ago")
}

class ShoalWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShoalWidget()
}

/** Remembers which apps have updates waiting, and refreshes the widget and the tile. */
suspend fun recordUpdates(context: Context, waiting: List<ShoalApp>) {
    context.getSharedPreferences("widget", Context.MODE_PRIVATE).edit()
        .putInt("updates", waiting.size).putStringSet("waiting", waiting.mapTo(mutableSetOf()) { it.packageName }).apply()
    refreshes.intValue++
    runCatching { ShoalWidget().updateAll(context) }
    runCatching { android.service.quicksettings.TileService.requestListeningState(context, android.content.ComponentName(context, UpdateTile::class.java)) }
}
