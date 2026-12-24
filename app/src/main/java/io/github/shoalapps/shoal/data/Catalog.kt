package io.github.shoalapps.shoal.data

/** A Cuttle app this one looks after. Every push to its repo publishes a `build-<n>` release. */
data class ShoalApp(
    val name: String,
    val packageName: String,
    val repo: String,
    /** The APK's file name. Copies of this app from before the rename ask for the old names, so releases keep them. */
    val asset: String,
    val description: String,
    /** The same APK under its new name, for a release that only has that. */
    val newAsset: String? = null,
    /** What the app was called before, so people recognise it. */
    val formerly: String? = null,
)

object Catalog {
    val video = ShoalApp("CuttleTube", "io.github.shoalapps.swordfish", "ShoalApps/angelfish", "Angelfish.apk", "Watch YouTube videos with SponsorBlock, DeArrow and a TV mode", "CuttleTube.apk", "Angelfish")
    val social = ShoalApp("CuttleFeed", "io.github.shoalapps.blobfish", "ShoalApps/butterflyfish", "Butterflyfish.apk", "Bluesky (and X) laid out like Bluesky, with rich formatting", "CuttleFeed.apk", "Butterflyfish")
    val clips = ShoalApp("Clownfish", "io.github.shoalapps.clownfish", "ShoalApps/clownfish", "Clownfish.apk", "Shorts, TikTok and Reels in one place")
    val music = ShoalApp("Pufferfish", "io.github.shoalapps.pufferfish", "ShoalApps/pufferfish", "Pufferfish.apk", "YouTube Music laid out like Spotify, with offline downloads and lyrics")
    val reddit = ShoalApp("Anglerfish", "io.github.shoalapps.anglerfish", "ShoalApps/anglerfish", "Anglerfish.apk", "Reddit as an app: Material tabs, without the get-the-app nags")
    val reminders = ShoalApp("CuttleNotes", "io.github.shoalapps.squill", "ShoalApps/squill", "Squill.apk", "Notes, drawing, painting, documents, slides and reminders", "CuttleNotes.apk", "Squill")
    val manager = ShoalApp("Cuttle Apps", "io.github.shoalapps.shoal", "ShoalApps/shoal", "Shoal.apk", "Installs and updates the Cuttle apps", "CuttleApps.apk", "Shoal")

    // Clownfish, Pufferfish and Anglerfish are archived for now, so they aren't listed.
    val apps = listOf(reminders, video, social, manager)

    fun of(packageName: String) = apps.firstOrNull { it.packageName == packageName }

    /**
     * SHA-256 of the certificate every release is signed with. Cuttle Apps installs
     * nothing else, so a tampered download can't be installed even with root.
     */
    const val RELEASE_CERT_SHA256 = "2BA3700D9C8733489CF865E962E0DAD438C00C62DA9B4A89B44ACB4E6325ACF4"
}
