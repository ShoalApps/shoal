package io.github.shoalapps.shoal.data

import java.net.URLEncoder

/** Addresses of GitHub's forms for telling us something, with what Cuttle Apps knows filled in. Nothing is sent until you send it there. */
object Feedback {
    /** The names are those of the fields in ShoalApps/.github's bug.yml. */
    fun problem(app: ShoalApp, installed: Int?, android: String, phone: String, failure: String?): String = form(
        app, "bug.yml",
        "build" to (installed?.toString() ?: "Not installed"),
        "android" to "Android $android",
        "phone" to phone,
        "extra" to failure?.let { "The last install or update failed: ${it.take(MOST)}" },
    )

    fun idea(app: ShoalApp): String = form(app, "idea.yml")

    /** Why the app's last install or update failed, unless one has gone in since. */
    fun lastFailure(app: ShoalApp, history: List<HistoryEntry>): String? =
        history.firstOrNull { it.packageName == app.packageName }?.takeIf { it.kind == HistoryEntry.Kind.FAILED }?.message

    /** The model with its maker in front, unless it already starts with that. */
    fun phone(maker: String, model: String): String =
        if (model.startsWith(maker, ignoreCase = true)) model else "${maker.replaceFirstChar { it.uppercase() }} $model"

    private fun form(app: ShoalApp, template: String, vararg fields: Pair<String, String?>): String =
        "https://github.com/${app.repo}/issues/new?" + (listOf("template" to template, "app" to app.name) + fields)
            .mapNotNull { (name, value) -> value?.let { "$name=${URLEncoder.encode(it, "UTF-8")}" } }.joinToString("&")

    /** Addresses can only be so long. */
    private const val MOST = 1000
}
