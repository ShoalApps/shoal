package io.github.shoalapps.shoal.ui

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.data.CheckUp
import io.github.shoalapps.shoal.data.Installer

/** What keeps updates from arriving by themselves, looked at again on each return. Null while nothing does, or once it's been put aside. */
@Composable
internal fun rememberNotice(method: Installer.Method?): CheckUp.Finding? {
    val context = LocalContext.current
    val settings by Graph.store.settings.collectAsState()
    val aside by Graph.store.noticesAside.collectAsState()
    var found by remember { mutableStateOf<CheckUp.Finding?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, method, settings, aside) {
        // How it installs decides what matters, so that has to be known first.
        if (method == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val now = System.currentTimeMillis()
            found = CheckUp.notice(
                CheckUp.look(context, null, method, now), now, silent = method != Installer.Method.STANDARD,
                aside = aside.filterValues { it > now }.keys,
                ago = { DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS).toString() }, amount = { Formatter.formatShortFileSize(context, it) },
            )
        }
    }
    return found
}

/** Says what keeps updates away, and leads to where it can be put right. */
@Composable
internal fun NoticeCard(notice: CheckUp.Finding, modifier: Modifier, onCheckUp: () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(notice.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            notice.detail?.let { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium) }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onCheckUp) { Text("See what to do") }
                TextButton(
                    onClick = { notice.fix?.let { Graph.store.putAside(it.name) } },
                    colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
                ) { Text("Not now") }
            }
        }
    }
}
