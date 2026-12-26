package io.github.shoalapps.shoal.data

import android.content.Context
import android.content.pm.PackageInstaller
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import io.github.shoalapps.shoal.Graph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume

/** Android closes an app while it's being updated, so an update nobody asked for waits until the app isn't in use. */
object InUse {
    suspend fun check(context: Context, app: ShoalApp): Boolean {
        if (app == Catalog.manager) return Graph.visible
        if (Build.VERSION.SDK_INT >= 34) try {
            return withTimeout(10_000) { askAndroid(context, app.packageName) }
        } catch (e: Exception) {
            if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            // It only answers the app that did the installing.
            android.util.Log.w("CuttleApps", "Android doesn't say whether ${app.name} is in use", e)
        }
        return maybe(
            screenOn = context.getSystemService(PowerManager::class.java).isInteractive,
            playing = context.getSystemService(AudioManager::class.java).isMusicActive,
        )
    }

    /** Older Android doesn't say which app is in use, so any might be while the phone is. */
    internal fun maybe(screenOn: Boolean, playing: Boolean) = screenOn || playing

    /** In use is on screen, playing or recording, or busy with the network. */
    @RequiresApi(34)
    private suspend fun askAndroid(context: Context, packageName: String): Boolean = suspendCancellableCoroutine { answer ->
        context.packageManager.packageInstaller.checkInstallConstraints(
            listOf(packageName), PackageInstaller.InstallConstraints.GENTLE_UPDATE, { it.run() },
        ) { if (answer.isActive) answer.resume(!it.areAllConstraintsSatisfied()) }
    }

    /** After this long, an update that keeps finding its app in use is worth a notification, to install with a tap. */
    internal const val PATIENCE = 24 * 60 * 60 * 1000L

    internal fun waitedLongEnough(since: Long?, now: Long) = since != null && now - since >= PATIENCE
}
