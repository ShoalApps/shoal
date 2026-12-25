package io.github.shoalapps.shoal.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.data.Installer
import kotlinx.coroutines.launch

/** What installing silently needs, when it's been set up but isn't working. */
internal fun methodNeedsFixing(preferred: String, shizuku: Installer.ShizukuState, method: Installer.Method?): Boolean = when {
    method != Installer.Method.STANDARD || preferred == "standard" -> false
    preferred == "auto" -> shizuku == Installer.ShizukuState.NOT_RUNNING || shizuku == Installer.ShizukuState.NEEDS_PERMISSION
    else -> true
}

/** How installs happen on this phone, and what would make them silent. */
@Composable
internal fun MethodCard(preferred: String, shizuku: Installer.ShizukuState, key: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    var method by remember { mutableStateOf<Installer.Method?>(null) }
    LaunchedEffect(preferred, shizuku, key) { method = Installer.pick(context, preferred) }
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(
                when (method) {
                    Installer.Method.SHIZUKU -> if (Installer.helperPackage(context) == Installer.SHEVERY_PACKAGE) "Silent updates with Shevery" else "Silent updates with Shizuku"
                    Installer.Method.ROOT -> "Silent updates with root"
                    else -> "Updates ask before installing"
                },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            Text(
                when (method) {
                    Installer.Method.SHIZUKU, Installer.Method.ROOT -> "New versions install in the background, checked against Cuttle Apps' signature first."
                    else -> "Android confirms each install. On Android 12 and later, apps installed from here can update without asking. For fully silent updates, use Shevery (a Material 3 take on Shizuku) or root."
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (method == Installer.Method.STANDARD || method == null) {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (shizuku) {
                        Installer.ShizukuState.NEEDS_PERMISSION -> Button(onClick = { Installer.requestShizuku(); onChanged() }) {
                            Text(if (Installer.helperPackage(context) == Installer.SHEVERY_PACKAGE) "Allow Shevery" else "Allow Shizuku")
                        }
                        Installer.ShizukuState.NOT_RUNNING -> Button(onClick = {
                            Installer.helperPackage(context)?.let { pkg -> runCatching { context.startActivity(context.packageManager.getLaunchIntentForPackage(pkg)) } }
                        }) { Text(if (Installer.helperPackage(context) == Installer.SHEVERY_PACKAGE) "Start Shevery" else "Start Shizuku") }
                        Installer.ShizukuState.NOT_INSTALLED -> Button(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Installer.SHEVERY_DOWNLOAD))) }
                        }) { Text("Get Shevery") }
                        Installer.ShizukuState.READY -> Unit
                    }
                    val scope = rememberCoroutineScope()
                    // The card's own colour, which stands out on it in every palette.
                    TextButton(colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current), onClick = {
                        scope.launch {
                            if (Installer.hasRoot()) {
                                Graph.store.rootGranted = true
                                Graph.store.updateSettings { it.copy(installMethod = "auto") }
                            } else {
                                android.widget.Toast.makeText(context, "Root isn't available on this phone", android.widget.Toast.LENGTH_SHORT).show()
                            }
                            onChanged()
                        }
                    }) { Text("Use root") }
                }
            }
        }
    }
}
