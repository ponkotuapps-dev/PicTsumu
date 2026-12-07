@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import dev.ponkotuapps.picTsumu.common.ui.save.PreviewTransform
import dev.ponkotuapps.picTsumu.common.ui.save.adjust
import dev.ponkotuapps.picTsumu.common.ui.save.resize
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class PreviewViewportTest : FreeSpec() {
    init {
        "zoom uses the pinch center and pan remains inside the image" {
            val viewport = IntSize(200, 100)
            val image = IntSize(200, 100)
            val zoomed = PreviewTransform().adjust(viewport, image, Offset(150f, 50f), 2f, Offset.Zero)
            zoomed.zoom shouldBe 2f
            zoomed.pan shouldBe Offset(-50f, 0f)
            val panned = zoomed.adjust(viewport, image, Offset(100f, 50f), 1f, Offset(500f, -500f))
            panned.pan shouldBe Offset(100f, -50f)
            val reset = panned.adjust(viewport, image, Offset(100f, 50f), .01f, Offset.Zero)
            reset shouldBe PreviewTransform()
        }
        "resize retains zoom and scales and clamps pan" {
            val image = IntSize(200, 100)
            val transform = PreviewTransform(2f, Offset(80f, 40f))
            transform.resize(IntSize(200, 100), IntSize(400, 200), image) shouldBe PreviewTransform(
                2f,
                Offset(
                    160f,
                    80f
                )
            )
            transform.resize(IntSize(200, 100), IntSize(500, 100), image) shouldBe PreviewTransform(2f, Offset(0f, 40f))
        }
        "zoom can exceed five times the fitted size and stops at 32 times" {
            val viewport = IntSize(200, 100)
            val center = Offset(100f, 50f)
            val zoomed = PreviewTransform().adjust(viewport, viewport, center, 10f, Offset.Zero)
            zoomed.zoom shouldBe 10f
            zoomed.adjust(viewport, viewport, center, 10f, Offset.Zero).zoom shouldBe 32f
        }
        "letterboxed image does not pan outside its fitted bounds" {
            val transform = PreviewTransform().adjust(
                IntSize(200, 100),
                IntSize(100, 100),
                Offset(100f, 50f),
                1.5f,
                Offset(100f, 100f)
            )
            transform.pan shouldBe Offset(0f, 25f)
            transform.zoom shouldBe 1.5f
        }
    }
}
