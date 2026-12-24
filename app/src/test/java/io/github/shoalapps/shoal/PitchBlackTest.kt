package io.github.shoalapps.shoal

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.shoalapps.shoal.ui.pitchBlack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PitchBlackTest {
    private val dark = darkColorScheme(
        primary = Color(0xFFFFB3AF),
        secondaryContainer = Color(0xFF5D3F3E),
        surface = Color(0xFF1A1111),
        surfaceContainer = Color(0xFF271D1D),
    )
    private val black = dark.pitchBlack()

    @Test fun backgroundsAreBlack() {
        listOf(black.background, black.surface, black.surfaceContainerLow, black.surfaceContainer)
            .forEach { assertEquals(Color.Black, it) }
    }

    @Test fun accentsKeepTheirColours() {
        assertEquals(dark.primary, black.primary)
        assertEquals(dark.onPrimary, black.onPrimary)
        assertEquals(dark.secondaryContainer, black.secondaryContainer)
        assertEquals(dark.onSurface, black.onSurface)
    }

    @Test fun cardsStandOutFromTheBackground() {
        assertTrue(black.surfaceContainerHigh.luminance() > black.surface.luminance())
        assertTrue(black.surfaceContainerHighest.luminance() > black.surfaceContainerHigh.luminance())
    }
}
