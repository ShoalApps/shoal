package io.github.shoalapps.shoal.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.data.NetworkPolicy
import io.github.shoalapps.shoal.data.ShoalApp

/** A download that needs a yes to mobile data first. */
private data class MobileData(val apps: List<ShoalApp>, val start: () -> Unit)

/**
 * Starts downloads, asking first if Cuttle Apps is set to Wi-Fi only and there's just mobile data.
 * What's passed to it is told whether you agreed to that.
 */
@Composable
internal fun rememberDownloader(): (List<ShoalApp>, (Boolean) -> Unit) -> Unit {
    val context = LocalContext.current
    var ask by remember { mutableStateOf<MobileData?>(null) }
    ask?.let { (apps, start) ->
        // Only a total when every part of it is known.
        val sizes = apps.map { Graph.downloadSize(it) }
        val size = if (sizes.any { it == null }) null else Formatter.formatShortFileSize(context, sizes.sumOf { it ?: 0L })
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Use mobile data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Cuttle Apps is set to download only on Wi-Fi. You can use mobile data just this once.")
                    size?.let { Text("Download size: $it") }
                }
            },
            confirmButton = { TextButton(onClick = { ask = null; start() }) { Text("Download") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancel") } },
        )
    }
    return remember {
        { apps, start -> if (NetworkPolicy.needsMobileData()) ask = MobileData(apps) { start(true) } else start(false) }
    }
}
