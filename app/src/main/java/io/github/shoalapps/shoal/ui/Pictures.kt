@file:OptIn(ExperimentalFoundationApi::class)

package io.github.shoalapps.shoal.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.R
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.ShoalApp
import kotlinx.coroutines.launch

/** A picture of an app and what it shows. They're kept in Cuttle Apps so they show offline. */
private data class Picture(@DrawableRes val image: Int, val caption: String)

private fun pictures(app: ShoalApp): List<Picture> = when (app) {
    Catalog.reminders -> listOf(
        Picture(R.drawable.shot_cuttlenotes_1, "Your notes, side by side"),
        Picture(R.drawable.shot_cuttlenotes_2, "Plain Markdown files you keep"),
        Picture(R.drawable.shot_cuttlenotes_3, "See how your notes join up"),
    )
    Catalog.video -> listOf(
        Picture(R.drawable.shot_cuttletube_1, "Watch without the sponsors"),
        Picture(R.drawable.shot_cuttletube_3, "A feed just for learning"),
        Picture(R.drawable.shot_cuttletube_2, "Choose what gets skipped"),
        Picture(R.drawable.shot_cuttletube_4, "Save whole playlists to your phone"),
    )
    Catalog.social -> listOf(Picture(R.drawable.shot_cuttlefeed_1, "Bluesky, RSS and X in one place"))
    Catalog.manager -> listOf(
        Picture(R.drawable.shot_cuttleapps_1, "Every update in one tap"),
        Picture(R.drawable.shot_cuttleapps_2, "Updates on your home screen"),
        Picture(R.drawable.shot_cuttleapps_3, "See what changed in every app"),
        Picture(R.drawable.shot_cuttleapps_4, "Pick your apps and go"),
    )
    else -> emptyList()
}

/** The app's own colour, dark enough for white words. */
private fun colourOf(app: ShoalApp) = when (app) {
    Catalog.video -> Color(0xFFC23434)
    Catalog.social -> Color(0xFF0A62C4)
    Catalog.reminders -> Color(0xFF424B5A)
    else -> Color(0xFF006B5E)
}

private fun backdrop(app: ShoalApp) = colourOf(app).let { Brush.verticalGradient(listOf(it, lerp(it, Color.Black, .45f))) }

@Composable
private fun describe(app: ShoalApp, i: Int) = AppLanguage.text("Picture ${i + 1} of ${app.name}")

/** A row of cards in the app's colour, each a picture with what it shows above it. Tapping one fills the screen with it. */
@Composable
fun PictureRow(app: ShoalApp, modifier: Modifier = Modifier) {
    val shots = remember(app) { pictures(app) }
    if (shots.isEmpty()) return
    var viewing by rememberSaveable { mutableStateOf<Int?>(null) }
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(shots) { i, shot ->
            val words = "${describe(app, i)}. ${AppLanguage.text(shot.caption)}"
            Column(
                Modifier.width(232.dp).height(400.dp)
                    .clearAndSetSemantics {
                        contentDescription = words
                        onClick { viewing = i; true }
                    }
                    .clip(RoundedCornerShape(28.dp)).background(backdrop(app)).clickable { viewing = i }
                    .padding(start = 18.dp, end = 18.dp, top = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(shot.caption, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, minLines = 2, maxLines = 3)
                // The picture runs off the bottom of the card.
                Image(
                    painterResource(shot.image), null,
                    Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
                    alignment = Alignment.TopCenter, contentScale = ContentScale.Crop,
                )
            }
        }
    }
    viewing?.let { first -> PictureViewer(app, shots, first) { viewing = null } }
}

/** The pictures filling the screen, to swipe between and look at closely. A tap closes them. */
@Composable
private fun PictureViewer(app: ShoalApp, shots: List<Picture>, first: Int, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val pager = rememberPagerState(first) { shots.size }
        var zoomed by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(backdrop(app)).safeDrawingPadding().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                shots[pager.currentPage].caption, Modifier.fillMaxWidth().padding(horizontal = 24.dp), color = Color.White, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            )
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f).clipToBounds(), userScrollEnabled = !zoomed) { i ->
                ZoomablePicture(shots[i].image, describe(app, i), pager.currentPage == i, onZoomed = { zoomed = it }, onClose = onClose)
            }
            if (shots.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shots.indices.forEach { Box(Modifier.size(8.dp).background(Color.White.copy(alpha = if (it == pager.currentPage) 1f else .4f), CircleShape)) }
            }
        }
    }
}

/** One picture, made larger by pinching or tapping twice. */
@Composable
private fun ZoomablePicture(@DrawableRes image: Int, description: String, current: Boolean, onZoomed: (Boolean) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    var moved by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun within(offset: Offset, zoom: Float): Offset {
        val x = size.width * (zoom - 1) / 2
        val y = size.height * (zoom - 1) / 2
        return Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y))
    }
    val transform = rememberTransformableState { zoom, pan, _ ->
        val to = (scale.value * zoom).coerceIn(1f, 4f)
        moved = within(moved * (to / scale.value) + pan, to)
        scope.launch { scale.snapTo(to) }
    }
    val large = scale.targetValue > 1f
    LaunchedEffect(large, current) { if (current) onZoomed(large) else scale.snapTo(1f) }

    Box(
        Modifier.fillMaxSize().onSizeChanged { size = it }
            .transformable(transform, canPan = { scale.value > 1f })
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = AppLanguage.text("Close"),
                onDoubleClick = { scope.launch { scale.animateTo(if (scale.targetValue > 1f) 1f else 2.5f) } }, onClick = onClose,
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        val painter = painterResource(image)
        Image(
            painter, description,
            Modifier.graphicsLayer {
                val shift = within(moved, scale.value)
                scaleX = scale.value; scaleY = scale.value
                translationX = shift.x; translationY = shift.y
            }.aspectRatio(painter.intrinsicSize.width / painter.intrinsicSize.height).clip(RoundedCornerShape(24.dp)),
        )
    }
}
