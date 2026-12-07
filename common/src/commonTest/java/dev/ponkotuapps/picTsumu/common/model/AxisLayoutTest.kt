package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class AxisLayoutTest : FreeSpec() {
    init {
        "fixed dimensions clip cover and preserve contain and unscaled alignment" {
            val cell = ProjectTable.Cell(0, 0, "/image", sourceSize = ProjectTable.SourceSize(100, 100))
            val fixed = ProjectTable.AxisSizeMode.FIXED
            val table = ProjectTable(0, 1, 1, listOf(cell), emptyList()).copy(
                columnSizes = mapOf(0 to ProjectTable.AxisSize(fixed, 210)),
                rowSizes = mapOf(0 to ProjectTable.AxisSize(fixed, 110)),
                output = ProjectTable.OutputSettings(imagePadding = ProjectTable.Padding(5, 5, 5, 5)),
            )
            fun image(settings: ProjectTable.ImageSettings): DrawCommand.Image {
                val plan = TableLayout.plan(table.copy(cells = listOf(cell.copy(settings = settings))), "out", "work")
                plan.outputSize() shouldBe (210 to 110)
                return plan.commands.filterIsInstance<DrawCommand.Image>().single()
            }
            val contain = image(ProjectTable.ImageSettings())
            contain.bounds shouldBe DrawBounds(55f, 5f, 155f, 105f)
            val cover = image(ProjectTable.ImageSettings(allowUpscale = true, scaleRatio = 0, verticalAlign = 10))
            cover.bounds shouldBe DrawBounds(5f, -95f, 205f, 105f)
            cover.visibleBounds shouldBe DrawBounds(5f, 5f, 205f, 105f)
            val mixed = image(ProjectTable.ImageSettings(allowUpscale = true, scaleRatio = 7))
            (kotlin.math.abs(mixed.bounds.width - 130f) < 0.001f) shouldBe true
            (kotlin.math.abs(mixed.bounds.left - 40f) < 0.001f) shouldBe true
            (kotlin.math.abs(mixed.bounds.top + 10f) < 0.001f) shouldBe true
            val unscaled = image(
                ProjectTable.ImageSettings(allowUpscale = false, allowDownscale = false, horizontalAlign = 10)
            )
            unscaled.bounds shouldBe DrawBounds(105f, 5f, 205f, 105f)
        }
        "upscale and downscale permissions constrain the requested factor independently" {
            val fixed = ProjectTable.AxisSizeMode.FIXED
            val cell = ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(100, 100))
            fun image(size: Long, settings: ProjectTable.ImageSettings): DrawCommand.Image {
                val axis = mapOf(0 to ProjectTable.AxisSize(fixed, size))
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(cell.copy(settings = settings)),
                    emptyList(),
                    rowSizes = axis,
                    columnSizes = axis,
                )
                return TableLayout.plan(table, "out", "work").commands.filterIsInstance<DrawCommand.Image>().single()
            }
            val defaults = ProjectTable.ImageSettings()
            defaults.allowUpscale shouldBe true
            defaults.allowDownscale shouldBe true
            image(200, defaults).bounds shouldBe DrawBounds(0f, 0f, 200f, 200f)
            image(50, defaults).bounds shouldBe DrawBounds(0f, 0f, 50f, 50f)
            for (allowUpscale in listOf(false, true)) {
                for (allowDownscale in listOf(false, true)) {
                    val settings = defaults.copy(allowUpscale = allowUpscale, allowDownscale = allowDownscale)
                    val larger = image(200, settings)
                    larger.bounds shouldBe if (allowUpscale) {
                        DrawBounds(0f, 0f, 200f, 200f)
                    } else {
                        DrawBounds(50f, 50f, 150f, 150f)
                    }
                    val smaller = image(50, settings)
                    smaller.bounds shouldBe if (allowDownscale) {
                        DrawBounds(0f, 0f, 50f, 50f)
                    } else {
                        DrawBounds(-25f, -25f, 75f, 75f)
                    }
                    smaller.visibleBounds shouldBe DrawBounds(0f, 0f, 50f, 50f)
                }
            }
        }
        "auto and minimum axes include merged source shares and common padding" {
            val cell = ProjectTable.Cell(
                0,
                0,
                "/a",
                settings = ProjectTable.ImageSettings(allowUpscale = false, allowDownscale = false),
                sourceSize = ProjectTable.SourceSize(600, 20),
            )
            val table = ProjectTable(
                0,
                3,
                1,
                listOf(cell),
                listOf(ProjectTable.Merge(0, 0, 2, 0, ProjectTable.Point(0, 0))),
                ProjectTable.OutputSettings(imagePadding = ProjectTable.Padding(10, 3, 10, 7), horizontalGap = 5),
                columnSizes = mapOf(
                    0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AT_LEAST, 100),
                    1 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AT_LEAST, 250),
                ),
            )
            val plan = TableLayout.plan(table, "out", "work")
            plan.outputSize() shouldBe (700 to 30)
            val image = plan.commands.filterIsInstance<DrawCommand.Image>().single()
            image.bounds shouldBe DrawBounds(50f, 3f, 650f, 23f)
            image.clipBounds shouldBe DrawBounds(10f, 3f, 690f, 23f)
            val archive = ArchiveManifest.fromTable(table, ArchiveManifest.Settings(0, 0)) { "000000" }
            val decoded = Json.decodeFromString<ArchiveManifest>(Json.encodeToString(archive))
            decoded.toTable(ProjectTable.OutputSettings()) { "/a" } shouldBe table
        }
        "fixed dimensions below padding produce background only" {
            val cell = ProjectTable.Cell(
                0,
                0,
                "/a",
                ProjectTable.ImageSettings(backgroundArgb = 0xff123456),
                ProjectTable.SourceSize(10, 10),
            )
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(cell),
                emptyList(),
                ProjectTable.OutputSettings(imagePadding = ProjectTable.Padding(3, 0, 3, 0)),
                columnSizes = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 5)),
            )
            val plan = TableLayout.plan(table, "out", "work")
            plan.outputSize() shouldBe (5 to 10)
            plan.commands.filterIsInstance<DrawCommand.Image>().size shouldBe 0
            plan.commands.last() shouldBe DrawCommand.Fill(DrawBounds(0f, 0f, 5f, 10f), 0xff123456u)
        }
        "preview scales the original destination and clip together" {
            val cell = ProjectTable.Cell(
                0,
                0,
                "/a",
                ProjectTable.ImageSettings(allowUpscale = false, allowDownscale = false),
                ProjectTable.SourceSize(100, 100),
            )
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(cell),
                emptyList(),
                columnSizes = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 50)),
                rowSizes = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 50)),
            )
            val preview = TableLayout.previewPlan(table, "out", "work", 25, 25)
            preview.outputSize() shouldBe (25 to 25)
            val image = preview.commands.filterIsInstance<DrawCommand.Image>().single()
            image.bounds shouldBe DrawBounds(-12.5f, -12.5f, 37.5f, 37.5f)
            image.clipBounds shouldBe DrawBounds(0f, 0f, 25f, 25f)
        }
        "axis settings follow insertion and normalization, not image movement" {
            val table = ProjectTable(
                0,
                2,
                2,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 1, "/b")),
                emptyList(),
            )
            val fixed = ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 120)
            val sized = table.updateAxisSize(true, 1, fixed).updateAxisSize(false, 1, fixed)
            val inserted = sized.editGrid(GridEdit.INSERT_ROW, 1)
            inserted.rowSizes shouldBe mapOf(2 to fixed)
            inserted.editGrid(GridEdit.REMOVE_ROW, 1).rowSizes shouldBe mapOf(1 to fixed)
            val normalized = inserted.removeImage(0, 0)
            normalized.rowSizes shouldBe mapOf(0 to fixed)
            normalized.columnSizes shouldBe mapOf(0 to fixed)
        }
    }
}
