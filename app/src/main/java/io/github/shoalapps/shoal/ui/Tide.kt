package io.github.shoalapps.shoal.ui

import android.animation.ValueAnimator
import android.text.format.DateUtils
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.Graph
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What the card at the top of the home screen has to say. */
internal fun tideTitle(problem: String?, ready: Int, checking: Boolean, checkedBefore: Boolean, everythingCurrent: Boolean): String = when {
    problem != null -> problem
    ready == 1 -> "1 update ready"
    ready > 1 -> "$ready updates ready"
    !checkedBefore && checking -> "Checking…"
    everythingCurrent -> "All your apps are up to date"
    else -> "No updates waiting"
}

/** How things stand, in words and with the cuttlefish at sea. */
@Composable
internal fun TideCard(problem: String?, ready: Int, everythingCurrent: Boolean, wifiOnly: Boolean, autoUpdate: Boolean, silent: Boolean, onUpdateAll: () -> Unit) {
    val scope = rememberCoroutineScope()
    val card by animateColorAsState(if (problem != null) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer, label = "card")
    val words = if (problem != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer
    Surface(shape = RoundedCornerShape(28.dp), color = card, contentColor = words, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tideTitle(problem, ready, Graph.checking, Graph.lastCheck > 0, everythingCurrent), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val line = when {
                        problem != null -> null
                        ready > 1 -> if (wifiOnly) "Downloads on Wi-Fi, one tap for all of them" else "One tap for all of them"
                        ready == 1 || !autoUpdate -> null
                        silent -> "Updates install by themselves."
                        else -> "Looks for updates every hour."
                    }
                    line?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp)) }
                    LastChecked(Graph.lastCheck)
                }
                if (ready < 2) TextButton(onClick = { scope.launch { Graph.check() } }, enabled = !Graph.checking, colors = ButtonDefaults.textButtonColors(contentColor = words, disabledContentColor = words.copy(alpha = .6f))) {
                    Text(if (Graph.checking) "Checking…" else if (problem != null) "Try again" else "Check now")
                }
            }
            if (ready > 1) Button(onClick = onUpdateAll, enabled = !Graph.updatingAll, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp).fillMaxWidth().heightIn(min = 52.dp)) { Text("Update all") }
            Sea(card)
        }
    }
}

/**
 * The cuttlefish on the waves. The sea calms down after a while, so it doesn't use the battery for
 * as long as the screen is on. Touching it, or looking for updates, sends the cuttlefish on a lap.
 */
@Composable
private fun Sea(behind: Color) {
    val fish = remember { SwimmingCuttlefish() }
    val water = remember { Path() }
    val moves = remember { ValueAnimator.areAnimatorsEnabled() }
    val tide = remember { Animatable(0f) }
    val lap = remember { Animatable(0f) }
    var stirred by remember { mutableIntStateOf(0) }
    LaunchedEffect(Graph.checking) { if (Graph.checking) stirred++ }
    LaunchedEffect(stirred) {
        if (!moves) return@LaunchedEffect
        // Whole waves of both kinds, so it can start again from nothing without a jump.
        tide.snapTo(tide.value % 2f)
        launch { tide.animateTo(6f, tween(15_000, easing = CALMING)) }
        if (stirred > 0) {
            // Touched again part-way round: carry on from there.
            lap.animateTo(1f, tween((LAP * (1 - lap.value)).toInt().coerceAtLeast(1), easing = if (lap.value > 0f) LinearEasing else FastOutSlowInEasing))
            lap.snapTo(0f)
        }
    }
    val colour = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(76.dp).clipToBounds().pointerInput(Unit) { detectTapGestures { stirred++ } }) {
        val length = 46.dp.toPx()
        val start = size.width * .78f
        // Off the right edge, then in again from the left.
        val round = size.width + 2 * length
        val x = (start + length + round * lap.value) % round - length
        val swimming = lap.value > 0f
        val turn = 2 * PI.toFloat()
        val beat = if (swimming) lap.value * 5 else tide.value
        fun surface(at: Float) = size.height * .52f + 5.dp.toPx() * sin((at / 150.dp.toPx() - tide.value) * turn)

        fill(water, colour.copy(alpha = .16f)) { at -> size.height * .42f + 4.dp.toPx() * sin((at / 210.dp.toPx() + tide.value * .5f + .3f) * turn) }
        val slope = 7f * cos((x / 150.dp.toPx() - tide.value) * turn)
        drawCuttlefish(fish, Offset(x, surface(x) + 2.dp.toPx()), length, slope, sin(beat * turn), colour, behind)
        if (swimming) for (i in 0 until 5) {
            val life = (beat + i / 5f) % 1f
            drawCircle(
                colour.copy(alpha = .7f * (1 - life)), (1.5f + i % 3).dp.toPx(),
                Offset(x - length * (.6f + life), surface(x) - (4 + 14 * life + i % 2 * 5).dp.toPx()), style = Stroke(1.dp.toPx()),
            )
        }
        fill(water, colour.copy(alpha = .24f)) { at -> surface(at) + 9.dp.toPx() }
    }
}

/** Water from [top] down to the bottom. */
private fun DrawScope.fill(path: Path, colour: Color, top: (Float) -> Float) {
    path.rewind()
    path.moveTo(0f, size.height)
    var at = 0f
    val step = 4.dp.toPx()
    while (at < size.width + step) {
        path.lineTo(at, top(at))
        at += step
    }
    path.lineTo(size.width + step, size.height)
    path.close()
    drawPath(path, colour)
}

private const val LAP = 2200
private val CALMING = CubicBezierEasing(.25f, .5f, .5f, 1f)

/** When Cuttle Apps last heard from GitHub, kept up to date while it's on screen. */
@Composable
private fun LastChecked(time: Long) {
    if (time <= 0) return
    val now by produceState(System.currentTimeMillis(), time) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000)
        }
    }
    Text(
        if (now - time < DateUtils.MINUTE_IN_MILLIS) "Last checked just now" else "Last checked ${DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS)}",
        style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 2.dp),
    )
}
