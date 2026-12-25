@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.shoalapps.shoal.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import io.github.shoalapps.common.ui.LocalisedIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import io.github.shoalapps.common.ui.LocalisedText as Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.data.Accounts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Sign in to every service once; the Cuttle apps use these accounts. */
@Composable
fun AccountsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val saved by Accounts.saved.collectAsState()
    var signingIn by rememberSaveable { mutableStateOf<Accounts.Service?>(null) }
    var bluesky by rememberSaveable { mutableStateOf(false) }
    var pickingChannel by rememberSaveable { mutableStateOf(false) }
    // The service to confirm signing out of, and how.
    var signingOut by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    signingIn?.let { s ->
        WebSignIn(s, onDone = { ok ->
            signingIn = null
            if (ok && s == Accounts.Service.YOUTUBE) pickingChannel = true
        })
        return
    }
    if (pickingChannel) {
        ChannelPicker(saved.youtubePageId, onDone = { pickingChannel = false })
        return
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Accounts") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).wrapContentWidth().widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Sign in here once and every Cuttle app uses these accounts. They stay on this phone and are only shared with apps signed by Cuttle Apps.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                ServiceCard(
                    "YouTube",
                    if (saved.signedIn(Accounts.Service.YOUTUBE)) "Signed in" + (saved.youtubeChannelName?.let { " · as $it" } ?: "") else "CuttleTube: your feed, subscriptions and likes",
                    saved.signedIn(Accounts.Service.YOUTUBE),
                    onSignIn = { signingIn = Accounts.Service.YOUTUBE },
                    onSignOut = { signingOut = "YouTube" to { Accounts.signOut(Accounts.Service.YOUTUBE) } },
                    extra = if (saved.signedIn(Accounts.Service.YOUTUBE)) ({ TextButton(onClick = { pickingChannel = true }) { Text("Choose channel") } }) else null,
                )
            }
            item {
                ServiceCard(
                    "Bluesky",
                    saved.blueskyHandle?.let { "Signed in as @$it" } ?: "CuttleFeed: signs in on Bluesky's own page",
                    saved.blueskyHandle != null,
                    onSignIn = {
                        // Bluesky sessions can't be shared between apps, so sign in where it's used:
                        // CuttleFeed's sign-in on Bluesky's own page. Without CuttleFeed, an app password here.
                        val blob = listOf("io.github.shoalapps.blobfish", "io.github.shoalapps.blobfish.debug")
                            .firstOrNull { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess }
                        if (blob != null) runCatching {
                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("blobfish://signin")).setPackage(blob).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { bluesky = true } else bluesky = true
                    },
                    onSignOut = { signingOut = "Bluesky" to { Accounts.setBluesky(null, null) } },
                )
            }
            // TikTok and Instagram are only for Clownfish, which is archived: keep them for anyone already using them.
            items(listOf(Accounts.Service.TIKTOK, Accounts.Service.INSTAGRAM, Accounts.Service.X).filter { it == Accounts.Service.X || saved.signedIn(it) || clownfishInstalled(context) }) { s ->
                ServiceCard(
                    s.title,
                    if (saved.signedIn(s)) "Signed in" else when (s) { Accounts.Service.X -> "CuttleFeed: signs in on X's own page"; else -> "Clownfish: signs in on ${s.title}'s own page" },
                    saved.signedIn(s),
                    // Sign in where the account is used: CuttleFeed's X tab, Clownfish's TikTok and
                    // Instagram tabs. Without the app, the service's own page here.
                    onSignIn = { if (!openInApp(context, s)) signingIn = s },
                    onSignOut = { signingOut = s.title to { Accounts.signOut(s) } },
                )
            }
        }
    }

    if (bluesky) BlueskySignIn(onDone = { bluesky = false })
    signingOut?.let { (title, signOut) ->
        AlertDialog(
            onDismissRequest = { signingOut = null },
            title = { Text("Sign out of $title?") },
            text = { Text("Every Cuttle app using this account from here will be signed out too.") },
            confirmButton = { TextButton(onClick = { signOut(); signingOut = null }) { Text("Sign out") } },
            dismissButton = { TextButton(onClick = { signingOut = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun BlueskySignIn(onDone: () -> Unit) {
    // This dialog's own scope, so cancelling it also cancels a sign-in that's still being checked.
    val scope = rememberCoroutineScope()
    var handle by rememberSaveable { mutableStateOf("") }
    // Not saveable: that would write the password into the activity's saved state.
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val ready = !busy && Accounts.bareHandle(handle).isNotEmpty() && password.isNotBlank()
    fun signIn() {
        val checking = password.trim()
        busy = true; error = null
        scope.launch {
            try {
                val real = Accounts.checkBluesky(Graph.http, handle, checking)
                Accounts.setBluesky(real, checking)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Accounts.problem(e, "Couldn't sign in")
            }
            busy = false
        }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Sign in to Bluesky") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Use an app password (Bluesky → Settings → Privacy and security → App passwords), not your main password.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    handle, { handle = it }, label = { Text("Handle") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
                )
                OutlinedTextField(
                    password, { password = it }, label = { Text("App password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (ready) signIn() }),
                    modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(enabled = ready, onClick = { signIn() }) { Text(if (busy) "Checking…" else "Sign in") } },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

private fun clownfishInstalled(context: android.content.Context) =
    listOf("io.github.shoalapps.clownfish", "io.github.shoalapps.clownfish.debug")
        .any { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess }

/** Opens the Cuttle app that uses this account at its sign-in, if it's installed. */
private fun openInApp(context: android.content.Context, s: Accounts.Service): Boolean {
    val (app, activity, link) = when (s) {
        Accounts.Service.X -> Triple("io.github.shoalapps.blobfish", null, "blobfish://x")
        Accounts.Service.TIKTOK -> Triple("io.github.shoalapps.clownfish", "io.github.shoalapps.clownfish.ClipsActivity", "clownfish://tab/tiktok")
        Accounts.Service.INSTAGRAM -> Triple("io.github.shoalapps.clownfish", "io.github.shoalapps.clownfish.ClipsActivity", "clownfish://tab/reels")
        else -> return false
    }
    val pkg = listOf(app, "$app.debug").firstOrNull { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess } ?: return false
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    if (activity != null) intent.setClassName(pkg, activity) else intent.setPackage(pkg)
    return runCatching { context.startActivity(intent) }.isSuccess
}

@Composable
private fun ServiceCard(title: String, body: String, signedIn: Boolean, onSignIn: () -> Unit, onSignOut: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (signedIn) Icon(Icons.Rounded.CheckCircle, null, Modifier.padding(start = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                extra?.invoke()
            }
            if (signedIn) OutlinedButton(onClick = onSignOut) { Text("Sign out") } else Button(onClick = onSignIn) { Text("Sign in") }
        }
    }
}

/** The service's own sign-in page; done when its session cookie appears. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebSignIn(s: Accounts.Service, onDone: (Boolean) -> Unit) {
    var loading by remember { mutableStateOf(true) }
    var web by remember { mutableStateOf<WebView?>(null) }
    // Some sites sign in without loading a new page, so look once more on the way out.
    val leave = { onDone(Accounts.captureCookies(s)) }
    BackHandler { web?.takeIf { it.canGoBack() }?.goBack() ?: leave() }
    Scaffold(topBar = { TopAppBar(title = { Text("Sign in to ${s.title}") }, navigationIcon = { IconButton(onClick = leave) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        Box(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
            AndroidView(
                factory = { ctx ->
                    CookieManager.getInstance().setAcceptCookie(true)
                    // Debug builds can be inspected from a computer (chrome://inspect); release builds can't.
                    if (ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) WebView.setWebContentsDebuggingEnabled(true)
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        // Sign-in pages work best in their mobile Chrome form.
                        settings.userAgentString = settings.userAgentString.replace("; wv)", ")").replace(Regex(" Version/\\d+\\.\\d+"), "")
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.mediaPlaybackRequiresUserGesture = false
                        // Without a chrome client, pages that open pop-ups or ask for permissions
                        // (Google and Apple sign-in buttons, consent dialogs) can stall half drawn.
                        webChromeClient = android.webkit.WebChromeClient()
                        var finished = false
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) { loading = true }
                            override fun onPageFinished(view: WebView, url: String?) {
                                loading = false
                                CookieManager.getInstance().flush()
                                if (!finished && Accounts.captureCookies(s)) { finished = true; onDone(true) }
                            }
                        }
                        loadUrl(s.loginUrl)
                    }.also { web = it }
                },
                onRelease = { it.stopLoading(); it.destroy() },
                modifier = Modifier.fillMaxSize(),
            )
            if (loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun ChannelPicker(currentPageId: String?, onDone: () -> Unit) {
    var channels by remember { mutableStateOf<List<Accounts.Channel>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        error = null
        try {
            channels = Accounts.youtubeChannels(Graph.http)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = Accounts.problem(e, "Couldn't load your channels")
        }
    }
    BackHandler { onDone() }
    Scaffold(topBar = { TopAppBar(title = { Text("Choose a channel") }, navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).wrapContentWidth().widthIn(max = 720.dp), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val list = channels
            when {
                error != null -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                        Button(onClick = { attempt++ }) { Text("Try again") }
                    }
                }
                list == null -> item { LinearWavyProgressIndicator(Modifier.fillMaxWidth()) }
                list.isEmpty() -> item { Text("No channels found; the main one will be used.") }
                else -> items(list) { c ->
                    Surface(
                        shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { Accounts.setYouTubeChannel(c); onDone() },
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            coil3.compose.AsyncImage(c.avatar, null, Modifier.size(44.dp).clip(CircleShape))
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(c.name, localise = false, style = MaterialTheme.typography.titleMedium)
                                c.handle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            // The channel chosen here, not the one YouTube's website is on.
                            if (c.pageId == currentPageId) Icon(Icons.Rounded.CheckCircle, "Current", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
