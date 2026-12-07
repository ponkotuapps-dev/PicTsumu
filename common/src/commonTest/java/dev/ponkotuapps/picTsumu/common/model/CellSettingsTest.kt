@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class CellSettingsTest : FreeSpec() {
    init {
        "bulk patch changes checked fields only for selected images" {
            val first = ProjectTable.ImageSettings(
                horizontalAlign = 1,
                verticalAlign = 2,
                scaleRatio = 3,
                backgroundArgb = 7
            )
            val second = ProjectTable.ImageSettings(
                horizontalAlign = 5,
                verticalAlign = 6,
                scaleRatio = 7,
                backgroundArgb = 9
            )
            val third = ProjectTable.ImageSettings(horizontalAlign = 9, verticalAlign = 8, scaleRatio = 2)
            val table = ProjectTable(
                1,
                3,
                1,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", first),
                    ProjectTable.Cell(1, 0, "/b", second),
                    ProjectTable.Cell(2, 0, "/c", third)
                ),
                emptyList()
            )
            val points = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0))
            val result = table.patchImageSettings(
                points,
                ImageSettingsPatch(verticalAlign = 9, allowDownscale = false)
            )
            result.cells[0].settings shouldBe first.copy(verticalAlign = 9, allowDownscale = false)
            result.cells[1].settings shouldBe second.copy(verticalAlign = 9, allowDownscale = false)
            result.cells[2].settings shouldBe third
            result.revision shouldBe 2L
            table.cells[0].settings shouldBe first
            shouldThrow<IllegalArgumentException> {
                table.patchImageSettings(
                    points,
                    ImageSettingsPatch(horizontalAlign = -1)
                )
            }
            shouldThrow<IllegalArgumentException> {
                table.patchImageSettings(
                    points,
                    ImageSettingsPatch(scaleRatio = 11)
                )
            }
        }
        "changed defaults and bulk edits preserve the other resize permission" {
            val old = ProjectTable.ImageSettings()
            val override = old.copy(allowDownscale = false)
            val restricted = old.copy(allowUpscale = false)
            val patch = changedImageDefaults(old, restricted)
            patch.allowUpscale shouldBe false
            patch.allowDownscale shouldBe null
            patch.apply(override) shouldBe override.copy(allowUpscale = false)
            ImageSettingsPatch(allowDownscale = false).apply(restricted) shouldBe
                restricted.copy(allowDownscale = false)
        }
        "reset changes selected images only and leaves unrelated properties intact" {
            val old = ProjectTable.ImageSettings(
                quarterTurns = 1,
                horizontalAlign = 4,
                verticalAlign = 3,
                scaleRatio = 2,
                backgroundArgb = 7
            )
            val defaults = ProjectTable.ImageSettings(
                horizontalAlign = 1,
                verticalAlign = 2,
                scaleRatio = 3,
                backgroundArgb = 0xffaabbcc,
                allowUpscale = false,
                allowDownscale = false
            )
            val table = ProjectTable(
                5,
                3,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a", old), ProjectTable.Cell(2, 0, "/b", old)),
                emptyList()
            )
            val updated = table.resetImageSettings(setOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)), defaults)
            updated.cells.first().settings shouldBe old.copy(
                horizontalAlign = defaults.horizontalAlign,
                verticalAlign = defaults.verticalAlign,
                scaleRatio = defaults.scaleRatio,
                backgroundArgb =
                defaults.backgroundArgb,
                allowUpscale = defaults.allowUpscale,
                allowDownscale = defaults.allowDownscale
            )
            updated.cells.last().settings shouldBe old
            updated.revision shouldBe 6
            table.cells.first().settings shouldBe old
            updated.resetImageSettings(setOf(ProjectTable.Point(0, 0)), defaults).revision shouldBe 6
            shouldThrow<IllegalArgumentException> {
                table.resetImageSettings(
                    setOf(ProjectTable.Point(3, 0)),
                    defaults
                )
            }
        }
    }
}
