package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

class PreviewViewportTest : FreeSpec() {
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
        "letterboxed image does not pan outside its fitted bounds" {
            val transform = PreviewTransform().adjust(IntSize(200, 100), IntSize(100, 100), Offset(100f, 50f), 1.5f, Offset(100f, 100f))
            transform.pan shouldBe Offset(0f, 25f)
            transform.zoom shouldBe 1.5f
        }
    }
}
