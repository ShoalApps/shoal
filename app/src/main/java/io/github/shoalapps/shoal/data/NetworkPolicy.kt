package io.github.shoalapps.shoal.data

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.github.shoalapps.shoal.Graph

object NetworkPolicy {
    private val cm get() = Graph.app.getSystemService(ConnectivityManager::class.java)
    fun online() = cm?.getNetworkCapabilities(cm?.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    fun allowed() = online() && !(cm?.isActiveNetworkMetered != false &&
        cm?.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED)
    /** Whether a download is only held back by "Only on Wi-Fi", so it can go ahead if you say so. */
    fun needsMobileData() = allowed() && !downloadsAllowed()
    /** What to say when a download can't go on. */
    fun whyNot() = when {
        !online() -> "No internet connection"
        !allowed() -> "Data Saver is holding updates back"
        needsMobileData() -> "You're on mobile data. Try again to use it just this once."
        else -> "The connection changed during the download"
    }
    fun downloadsAllowed() = allowed() && (!Graph.store.settings.value.wifiOnly || cm?.isActiveNetworkMetered == false)
}
