package io.github.shoalapps.shoal

import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.Decoder
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.ui.qrDots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ShareTest {
    @Test
    fun `every app's code still reads with its icon in the middle`() {
        for (app in Catalog.apps) {
            val link = "https://github.com/${app.repo}/releases/latest/download/${app.newAsset}"
            val dots = qrDots(link)
            assertFalse(dots[dots.size / 2][dots.size / 2])
            val picture = BitMatrix(dots.size)
            dots.forEachIndexed { y, row -> row.forEachIndexed { x, dark -> if (dark) picture.set(x, y) } }
            assertEquals(link, Decoder().decode(picture).text)
        }
    }
}
