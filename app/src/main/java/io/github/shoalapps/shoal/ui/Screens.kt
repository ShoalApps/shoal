@file:OptIn(ExperimentalSharedTransitionApi::class)

package io.github.shoalapps.shoal.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.shoalapps.shoal.data.ShoalApp
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

private class Flight(val shared: SharedTransitionScope, val screen: AnimatedVisibilityScope)

private val LocalFlight = compositionLocalOf<Flight?> { null }

/** Carries an app's icon from its row to its page, and back again. */
@Composable
internal fun Modifier.flyingIcon(app: ShoalApp): Modifier {
    val flight = LocalFlight.current ?: return this
    return with(flight.shared) { this@flyingIcon.sharedBounds(rememberSharedContentState("icon-${app.packageName}"), flight.screen) }
}

/**
 * The last screen of [stack]. Opening one moves it in, and going back moves it out again, following
 * the finger while it's swiped. Going back finds each screen where it was left.
 */
@Composable
internal fun Screens(stack: List<String>, depth: (String) -> Int, onBack: () -> Unit, content: @Composable (String) -> Unit) {
    val screen = stack.last()
    val moving = remember { SeekableTransitionState(screen) }
    val kept = rememberSaveableStateHolder()
    /** How far a swipe back has got, while there is one. */
    var swiped by remember { mutableStateOf<Float?>(null) }

    PredictiveBackHandler(enabled = stack.size > 1) { progress ->
        try {
            progress.collect { swiped = it.progress }
            onBack()
        } finally {
            swiped = null
        }
    }
    // A screen that was closed starts afresh when it's next opened.
    var opened by remember { mutableStateOf(stack) }
    LaunchedEffect(stack) {
        (opened - stack.toSet()).forEach(kept::removeState)
        opened = stack
    }
    LaunchedEffect(swiped != null, screen) {
        val under = stack.getOrNull(stack.size - 2)
        when {
            swiped != null && under != null -> snapshotFlow { swiped }.filterNotNull().collect { moving.seekTo(it, under) }
            moving.currentState != screen -> moving.animateTo(screen)
            // The swipe was let go of early, so the screen settles where it was.
            moving.targetState != screen -> animate(moving.fraction, 0f, animationSpec = tween(MOVE / 2)) { value, _ ->
                this@LaunchedEffect.launch { if (value > 0f) moving.seekTo(value) else moving.snapTo(screen) }
            }
        }
    }

    SharedTransitionLayout(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        rememberTransition(moving, label = "screens").AnimatedContent(
            transitionSpec = {
                val towards = if (depth(targetState) >= depth(initialState)) SlideDirection.Start else SlideDirection.End
                (slideIntoContainer(towards, tween(MOVE)) { it / 6 } + fadeIn(tween(MOVE))) togetherWith
                    (slideOutOfContainer(towards, tween(MOVE)) { it / 6 } + fadeOut(tween(MOVE / 2)))
            },
        ) { shown ->
            CompositionLocalProvider(LocalFlight provides Flight(this@SharedTransitionLayout, this)) {
                kept.SaveableStateProvider(shown) { content(shown) }
            }
        }
    }
}

/** The list of apps on the left, and whatever is open [beside] it. */
@Composable
internal fun TwoPanes(list: @Composable () -> Unit, beside: @Composable () -> Unit) {
    Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
        // The system's bars on one side don't take room from the pane on the other.
        Box(Modifier.width(400.dp).consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.End))) { list() }
        Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.Start))) { beside() }
    }
}

private const val MOVE = 350
