@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.developer
import dev.ponkotuapps.picTsumu.common.resources.processing_progress
import dev.ponkotuapps.picTsumu.common.resources.settings
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString
import java.util.Locale

internal class ResourcesTest : FreeSpec({
    "English is the fallback and Japanese translations are available" {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRENCH)
            getString(Res.string.settings) shouldBe "Settings"
            getString(Res.string.developer) shouldBe "Advanced"
            getString(Res.string.processing_progress, "2", "10") shouldBe "Processing 2 / 10"
            Locale.setDefault(Locale.JAPANESE)
            getString(Res.string.settings) shouldBe "設定"
            getString(Res.string.developer) shouldBe "特殊"
            getString(Res.string.processing_progress, "2", "10") shouldBe "処理中 2 / 10"
        } finally {
            Locale.setDefault(previous)
        }
    }
})
