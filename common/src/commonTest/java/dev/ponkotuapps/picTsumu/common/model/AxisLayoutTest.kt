package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class AxisLayoutTest : FreeSpec() {
    // These checks isolate the base track calculation from the subsequent whitespace reduction.
    private fun withoutWhitespaceReduction(table: ProjectTable) = table.copy(
        columnSizes = (0 until table.columns).associateWith {
            (table.columnSizes[it] ?: ProjectTable.AxisSize.default).copy(reduceWhitespace = false)
        },
        rowSizes = (0 until table.rows).associateWith {
            (table.rowSizes[it] ?: ProjectTable.AxisSize.default).copy(reduceWhitespace = false)
        },
    )

    private fun logicalPlan(table: ProjectTable, options: LayoutOptions = LayoutOptions()) = TableLayout.plan(
        withoutWhitespaceReduction(table).copy(
            output = table.output.copy(
                sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, Long.MAX_VALUE)
            )
        ),
        "out",
        "work",
        options,
    )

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
                val plan = logicalPlan(table.copy(cells = listOf(cell.copy(settings = settings))))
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
                return logicalPlan(table).commands.filterIsInstance<DrawCommand.Image>().single()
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
                    2 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AUTO),
                ),
            )
            val plan = TableLayout.plan(withoutWhitespaceReduction(table), "out", "work")
            plan.outputSize() shouldBe (700 to 30)
            val image = plan.commands.filterIsInstance<DrawCommand.Image>().single()
            image.bounds shouldBe DrawBounds(50f, 3f, 650f, 23f)
            image.clipBounds shouldBe DrawBounds(10f, 3f, 690f, 23f)
            val archive = ArchiveManifest.fromTable(table, ArchiveManifest.Settings(0, 0)) { "000000" }
            val decoded = Json.decodeFromString<ArchiveManifest>(Json.encodeToString(archive))
            decoded.toTable(ProjectTable.OutputSettings()) { "/a" } shouldBe table
        }
        "equal weights distribute pooled padded merge shares equally even with different source sizes" {
            val table = ProjectTable(
                0,
                3,
                2,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(600, 160)),
                    ProjectTable.Cell(2, 1, "/b", sourceSize = ProjectTable.SourceSize(100, 200)),
                ),
                listOf(ProjectTable.Merge(0, 0, 1, 1, ProjectTable.Point(0, 0))),
                ProjectTable.OutputSettings(
                    imagePadding = ProjectTable.Padding(10, 4, 10, 6),
                    horizontalGap = 5,
                    verticalGap = 7,
                ),
            )
            // Natural bases: columns 310, 310, 120 and rows 85, 210.
            val plan = logicalPlan(table)
            plan.outputSize() shouldBe (750 to 302)
            val images = plan.commands.filterIsInstance<DrawCommand.Image>()
            val clips = images.map { requireNotNull(it.clipBounds) }
            (kotlin.math.abs(clips[0].width - (740f / 3 * 2 + 5 - 20)) < 0.001f) shouldBe true
            (kotlin.math.abs(clips[1].width - (740f / 3 - 20)) < 0.001f) shouldBe true
            clips[1].height shouldBe 137.5f
            // Changing every weight by a common multiplier does not affect the geometry.
            val scaled = ProjectTable.AxisSize(weight = 200.0)
            logicalPlan(
                table.copy(
                    rowSizes = (0 until table.rows).associateWith { scaled },
                    columnSizes = (0 until table.columns).associateWith { scaled },
                )
            ).commands shouldBe plan.commands
            // Natural-size proportions give the previous per-track natural sizes.
            val proportional = logicalPlan(
                table.copy(
                    columnSizes = listOf(310.0, 310.0, 120.0).mapIndexed { i, weight ->
                        i to ProjectTable.AxisSize(weight = weight)
                    }.toMap(),
                    rowSizes = mapOf(
                        0 to ProjectTable.AxisSize(weight = 85.0),
                        1 to ProjectTable.AxisSize(weight = 210.0),
                    ),
                )
            )
            proportional.outputSize() shouldBe (750 to 302)
            proportional.commands.filterIsInstance<DrawCommand.Image>()[0].clipBounds shouldBe
                DrawBounds(10f, 4f, 615f, 296f)
            table.rowSizes shouldBe emptyMap()
            table.columnSizes shouldBe emptyMap()
        }
        "empty logical cells contribute padding without changing the weight ratio" {
            val table = ProjectTable(
                0,
                3,
                2,
                listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(1, 1))),
                listOf(
                    ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0)),
                    ProjectTable.Merge(2, 0, 2, 1, null),
                ),
                ProjectTable.OutputSettings(imagePadding = ProjectTable.Padding(10, 1, 10, 1)),
                columnSizes = mapOf(1 to ProjectTable.AxisSize(weight = 50.0)),
            )
            // The merged image requires 10.5 per column; the empty cells require 20.
            // The weight mode is not clamped by the old automatic minimum settings.
            val plan = logicalPlan(table, LayoutOptions(emptyRowHeight = 100f, emptyColumnWidth = 100f))
            plan.outputSize() shouldBe (60 to 5)
            plan.commands.filterIsInstance<DrawCommand.Image>().single().clipBounds shouldBe
                DrawBounds(10f, 1f, 26f, 1.5f)
        }
        "weights distribute only the weighted pool alongside fixed automatic and minimum sizes" {
            val table = ProjectTable(
                0,
                4,
                2,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(100, 30)),
                    ProjectTable.Cell(1, 0, "/b", sourceSize = ProjectTable.SourceSize(300, 40)),
                    ProjectTable.Cell(2, 1, "/c", sourceSize = ProjectTable.SourceSize(50, 80)),
                    ProjectTable.Cell(3, 1, "/d", sourceSize = ProjectTable.SourceSize(200, 90)),
                ),
                emptyList(),
                rowSizes = mapOf(
                    0 to ProjectTable.AxisSize(weight = 50.0),
                    1 to ProjectTable.AxisSize(weight = 75.0),
                ),
                columnSizes = mapOf(
                    0 to ProjectTable.AxisSize(weight = 62.5),
                    1 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 40),
                    2 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AUTO),
                    3 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AT_LEAST, 250),
                ),
            )
            val plan = logicalPlan(table)
            plan.outputSize() shouldBe (440 to 130)
            // Column widths: 100, 40, 50, 250; row heights: 52, 78.
            val cells = plan.commands.filterIsInstance<DrawCommand.Fill>().drop(1)
            cells.map { it.bounds } shouldBe listOf(
                DrawBounds(0f, 0f, 100f, 52f),
                DrawBounds(100f, 0f, 140f, 52f),
                DrawBounds(140f, 52f, 190f, 130f),
                DrawBounds(190f, 52f, 440f, 130f),
            )
            val local = table.updateAxisSize(true, 0, ProjectTable.AxisSize(weight = 50.0))
                .updateAxisSize(false, 0, ProjectTable.AxisSize(weight = 125.0))
            logicalPlan(local).commands shouldBe plan.commands
            Json.decodeFromString<ProjectTable>(Json.encodeToString(local)) shouldBe local
            val archive = ArchiveManifest.fromTable(table, ArchiveManifest.Settings(0, 0)) {
                when (it) {
                    "/a" -> "000000"
                    "/b" -> "000001"
                    "/c" -> "000002"
                    else -> "000003"
                }
            }
            val restored = Json.decodeFromString<ArchiveManifest>(Json.encodeToString(archive)).toTable(table.output) {
                listOf("/a", "/b", "/c", "/d")[it.toInt()]
            }
            restored shouldBe table
            Json.decodeFromString<ProjectTable>(Json.encodeToString(table)) shouldBe table
            val reset = table.updateAxisSize(false, 0, ProjectTable.AxisSize())
            reset.columnSizes.keys shouldBe setOf(1, 2, 3)
            reset.updateAxisSize(false, 0, ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AUTO))
                .columnSizes[0]?.mode shouldBe ProjectTable.AxisSizeMode.AUTO
        }
        "an empty weighted track participates in distribution without increasing the total" {
            val table = ProjectTable(
                0,
                3,
                1,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(100, 10)),
                    ProjectTable.Cell(2, 0, "/b", sourceSize = ProjectTable.SourceSize(200, 10)),
                ),
                emptyList(),
            )
            TableLayout.plan(table, "out", "work").outputSize() shouldBe (300 to 10)
            val weighted = table.updateAxisSize(false, 1, ProjectTable.AxisSize(weight = 200.0))
            val plan = logicalPlan(weighted)
            plan.outputSize() shouldBe (300 to 10)
            val cells = plan.commands.filterIsInstance<DrawCommand.Fill>().drop(1)
            cells.map { it.bounds } shouldBe listOf(
                DrawBounds(0f, 0f, 75f, 10f),
                DrawBounds(225f, 0f, 300f, 10f),
            )
        }
        "weight validation rejects invalid values and accepts extreme weights in a single-track pool" {
            for (weight in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
                shouldThrow<IllegalArgumentException> { ProjectTable.AxisSize(weight = weight).validate() }
            }
            shouldThrow<IllegalArgumentException> { ProjectTable.AxisSize(pixels = 10).validate() }
            ProjectTable.AxisSize(weight = 0.25).validate()
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(100, 10))),
                emptyList(),
            )
            for (weight in listOf(Double.MAX_VALUE, Double.MIN_VALUE)) {
                logicalPlan(table.copy(columnSizes = mapOf(0 to ProjectTable.AxisSize(weight = weight))))
                    .outputSize() shouldBe (100 to 10)
            }
        }
        "input image output scaling follows weight distribution without altering fixed logical margins" {
            val table = ProjectTable(
                0,
                2,
                1,
                listOf(
                    ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(100, 100)),
                    ProjectTable.Cell(1, 0, "/b", sourceSize = ProjectTable.SourceSize(300, 100)),
                ),
                emptyList(),
                ProjectTable.OutputSettings(
                    outer = ProjectTable.Padding(10, 10, 10, 10),
                    horizontalGap = 20,
                    imagePadding = ProjectTable.Padding(10, 10, 10, 10),
                ),
                rowSizes = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 220)),
            )
            // Natural widths 120 + 320, distributed as 220 + 220; logical output 480 x 240.
            logicalPlan(table).outputSize() shouldBe (480 to 240)
            val center = TableLayout.plan(table, "out", "work")
            center.outputSize() shouldBe (240 to 120)
            val clips = center.commands.filterIsInstance<DrawCommand.Image>().map { it.clipBounds }
            clips shouldBe listOf(
                DrawBounds(10f, 10f, 110f, 110f),
                DrawBounds(130f, 10f, 230f, 110f),
            )
            val right = TableLayout.plan(
                table.copy(output = table.output.copy(sizeLimit = ProjectTable.SizeLimit(inputRatio = 20))),
                "out",
                "work",
            )
            right.outputSize() shouldBe (720 to 360)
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
