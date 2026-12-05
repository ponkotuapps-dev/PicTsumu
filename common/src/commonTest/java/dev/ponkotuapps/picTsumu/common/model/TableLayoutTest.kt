@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.collections.get
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class TableLayoutTest : FreeSpec() {
    init {
        "cell size display uses the same logical size as layout" {
            val limit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 100)
            TableLayout.imageSize(400, 200, limit) shouldBe (100f to 50f)
            TableLayout.imageSize(400, 200, ProjectTable.SizeLimit(ProjectTable.LimitMode.NONE, null)) shouldBe
                (400f to 200f)
        }
        "invalid draw request reports the failed field" {
            shouldThrow<IllegalArgumentException> { DrawBounds(Float.NaN, 0f, 1f, 1f) }.message shouldBe
                "left must be finite: NaN"
            shouldThrow<IllegalArgumentException> {
                DrawCommand.Stroke(DrawBounds(0f, 0f, 1f, 1f), 0u, 0f, -1f, 0f, 0f)
            }.message shouldBe "stroke bottom must be finite and nonnegative: -1.0"
            shouldThrow<IllegalArgumentException> {
                DrawCommand.Image(DrawBounds(0f, 0f, 1f, 1f), "")
            }.message shouldBe "filePath must not be empty"
            shouldThrow<IllegalArgumentException> {
                DrawRequest("", "work", emptyList())
            }.message shouldBe "outputPath must not be empty"
            shouldThrow<IllegalArgumentException> {
                DrawRequest("out", "work", emptyList())
            }.message shouldBe "draw commands must not be empty"
        }
        "text command includes alignment and defers output size" {
            val command = DrawCommand.Text(
                "Hello",
                DrawBounds(10f, 20f, 100f, 80f),
                DrawCommand.TextAlignment.CENTER,
                0xff123456u,
                12.5f,
                "/font.ttf"
            )
            val request = DrawRequest("output", "work", listOf(command))
            request.outputSize() shouldBe null
            val json = request.toJson()
            json.contains("\"alignment\":\"center\"") shouldBe true
            json.contains("\"fontPath\":\"/font.ttf\"") shouldBe true
            json.contains("\"fontSize\":12.5") shouldBe true
            json.contains("\"left\":10.0") shouldBe true
            json.contains("\"bottom\":80.0") shouldBe true
            json.contains("\"x\":") shouldBe false
            json.contains("\"y\":") shouldBe false
            shouldThrow<IllegalArgumentException> { command.copy(fontSize = 0f) }
        }
        "output dimensions honor JPEG and WebP codec limits" {
            fun request(width: Float, height: Float, format: ProjectTable.OutputFormat) = DrawRequest(
                "out",
                "work",
                listOf(DrawCommand.Fill(DrawBounds(0f, 0f, width, height), 0u)),
                format,
            )
            request(65_000f, 1f, ProjectTable.OutputFormat.JPEG).outputSize() shouldBe (65_000 to 1)
            request(1f, 16_383f, ProjectTable.OutputFormat.WEBP).outputSize() shouldBe (1 to 16_383)
            shouldThrow<IllegalArgumentException> { request(65_001f, 1f, ProjectTable.OutputFormat.JPEG) }
                .message shouldBe "JPEG dimensions exceed 65000: 65001x1"
            shouldThrow<IllegalArgumentException> { request(1f, 16_384f, ProjectTable.OutputFormat.WEBP) }
                .message shouldBe "WEBP dimensions exceed 16383: 1x16384"
            request(1f, 65_001f, ProjectTable.OutputFormat.PNG).outputSize() shouldBe (1 to 65_001)
            request(1_048_576f, 1f, ProjectTable.OutputFormat.PNG).outputSize() shouldBe (1_048_576 to 1)
            shouldThrow<IllegalArgumentException> { request(1_048_577f, 1f, ProjectTable.OutputFormat.PNG) }
        }
        "draw bounds serialize exclusive right and bottom" {
            val bounds = DrawBounds(-1.5f, 2f, 4.5f, 5f)
            bounds.width shouldBe 6f
            bounds.height shouldBe 3f
            val request = DrawRequest("output", "work", listOf(DrawCommand.Fill(bounds, 0xff000000u)))
            request.outputSize() shouldBe (5 to 5)
            val json = request.toJson()
            json.contains("\"right\":4.5") shouldBe true
            json.contains("\"bottom\":5.0") shouldBe true
            json.contains("\"width\"") shouldBe false
            json.contains("\"height\"") shouldBe false
            shouldThrow<IllegalArgumentException> { DrawBounds(3f, 0f, 2f, 1f) }
        }
        "output format and quality reach the render request" {
            for ((format, quality) in listOf(
                ProjectTable.OutputFormat.JPEG to 73,
                ProjectTable.OutputFormat.WEBP to 44
            )) {
                val settings = ProjectTable.OutputSettings(
                    format = format,
                    jpegQuality = quality,
                    webpQuality = quality
                )
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/image", sourceSize = ProjectTable.SourceSize(1, 1))),
                    emptyList(),
                    settings
                )
                val request = TableLayout.plan(table, "output", "work").toJson()
                request.contains("\"format\":\"${format.name.lowercase()}\"") shouldBe true
                request.contains("\"quality\":$quality") shouldBe true
                if (format == ProjectTable.OutputFormat.WEBP) request.contains("\"lossless\"") shouldBe false
            }
        }
        "usesPersistedImagePathAndDimensions" {
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/images/input", sourceSize = ProjectTable.SourceSize(3, 2))),
                emptyList()
            )
            val plan = TableLayout.plan(table, "/output.png", "/work")
            (plan.outputSize()) shouldBe (3 to 2)
            (plan.commands.filterIsInstance<DrawCommand.Image>().single().filePath) shouldBe ("/images/input")
        }

        "sizesCellsAndPreservesFractionalOverallScale" {
            val t = ProjectTable(
                0,
                2,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")),
                emptyList(),
                ProjectTable.OutputSettings(
                    outer = ProjectTable.Padding(1, 1, 1, 1),
                    horizontalGap = 2,
                    sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 5)
                )
            )
            val plan = TableLayout.plan(
                t,
                mapOf("/a" to LayoutSource("a.png", 2, 2), "/b" to LayoutSource("b.png", 3, 3)),
                "out",
                "work"
            )
            (plan.outputSize()) shouldBe (5 to 3)
            val json = plan.toJson()
            (json.contains("maxSourceBytes")) shouldBe false
            (json.contains("maxRowBytes")) shouldBe false
            val images = plan.commands.filterIsInstance<DrawCommand.Image>()
            (images.size) shouldBe (2)
            (kotlin.math.abs((images[0].bounds.left) - (5f / 9f)) <= (0.0001f)) shouldBe true
            (kotlin.math.abs((images[1].bounds.left) - (5f / 9f * 5f)) <= (0.0001f)) shouldBe true
            (kotlin.math.abs((images[1].bounds.width) - (5f / 9f * 3f)) <= (0.0001f)) shouldBe true
        }
        "mergedCellExpandsTracksAndAddsPadding" {
            val t = ProjectTable(
                0,
                2,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        "/a",
                        ProjectTable.ImageSettings(padding = ProjectTable.Padding(2, 3, 4, 5))
                    )
                ),
                listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0)))
            )
            val plan = TableLayout.plan(t, mapOf("/a" to LayoutSource("a.png", 600, 20)), "out", "work")
            (plan.outputSize()) shouldBe (606 to 28)
            val image = plan.commands.filterIsInstance<DrawCommand.Image>().single().bounds
            (image.left) shouldBe (2f)
            (image.top) shouldBe (3f)
            (image.width) shouldBe (600f)
        }
        "emptyAndUnsupportedTransformsAreExplicit" {
            val empty = ProjectTable(0, 1, 1, emptyList(), emptyList())
            shouldThrow<IllegalArgumentException> {
                TableLayout.plan(empty, emptyMap(), "out", "work")
            }.message shouldBe "cannot plan output without images"
            val rotated = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a", ProjectTable.ImageSettings(quarterTurns = 1))),
                emptyList()
            )
            shouldThrow<IllegalArgumentException> {
                TableLayout.plan(
                    rotated,
                    mapOf("/a" to LayoutSource("/a", 1, 1)),
                    "out",
                    "work"
                )
            }
        }
        "areaLimitFloorsAndHandlesExtremeAspectRatios" {
            fun plan(w: Long, h: Long, n: Long): Pair<Int, Int> {
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/a")),
                    emptyList(),
                    ProjectTable.OutputSettings(
                        sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.AREA_WITHIN, n)
                    )
                )
                return requireNotNull(
                    TableLayout.plan(table, mapOf("/a" to LayoutSource("/a", w, h)), "out", "work").outputSize()
                )
            }
            (plan(4, 3, 10)) shouldBe (3 to 2)
            (plan(4, 3, 12)) shouldBe (4 to 3)
            (plan(10000, 1, 10)) shouldBe (10 to 1)
            (plan(1, 10000, 10)) shouldBe (1 to 10)
        }
        "overall limits preserve one pixel on extreme short edges" {
            fun size(w: Long, h: Long, mode: ProjectTable.LimitMode, limit: Long): Pair<Int, Int> {
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/a")),
                    emptyList(),
                    ProjectTable.OutputSettings(sizeLimit = ProjectTable.SizeLimit(mode, limit))
                )
                return requireNotNull(
                    TableLayout.plan(table, mapOf("/a" to LayoutSource("/a", w, h)), "out", "work").outputSize()
                )
            }
            size(10000, 1, ProjectTable.LimitMode.LONG_WITHIN, 10) shouldBe (10 to 1)
            size(1, 10000, ProjectTable.LimitMode.LONG_FIXED, 10) shouldBe (1 to 10)
            size(10000, 1, ProjectTable.LimitMode.AREA_FIXED, 1) shouldBe (100 to 1)
            size(1, 10000, ProjectTable.LimitMode.AREA_WITHIN, 10) shouldBe (1 to 10)
            size(10000, 1, ProjectTable.LimitMode.SHORT_FIXED, 1) shouldBe (10000 to 1)
            size(10000, 1, ProjectTable.LimitMode.SHORT_WITHIN, 1) shouldBe (10000 to 1)
        }
        "overall fixed and within dimensions obey the rounded limits" {
            fun size(w: Long, h: Long, mode: ProjectTable.LimitMode, limit: Long): Pair<Int, Int> {
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/a")),
                    emptyList(),
                    ProjectTable.OutputSettings(sizeLimit = ProjectTable.SizeLimit(mode, limit))
                )
                return requireNotNull(
                    TableLayout.plan(table, mapOf("/a" to LayoutSource("/a", w, h)), "out", "work").outputSize()
                )
            }
            size(4, 3, ProjectTable.LimitMode.LONG_FIXED, 3) shouldBe (3 to 2)
            size(3, 4, ProjectTable.LimitMode.SHORT_FIXED, 5) shouldBe (5 to 7)
            size(4, 3, ProjectTable.LimitMode.AREA_FIXED, 8) shouldBe (3 to 2)
            size(4, 3, ProjectTable.LimitMode.LONG_WITHIN, 8) shouldBe (4 to 3)
            size(4, 3, ProjectTable.LimitMode.SHORT_WITHIN, 2) shouldBe (3 to 2)
            shouldThrow<IllegalArgumentException> { size(1, 16_777_217, ProjectTable.LimitMode.LONG_FIXED, 16_777_217) }
        }
        "perImageLimitsAreAppliedBeforeOverallScale" {
            fun imageSize(w: Long, h: Long, mode: ProjectTable.LimitMode, n: Long): Pair<Float, Float> {
                val settings = ProjectTable.ImageSettings(sizeLimit = ProjectTable.SizeLimit(mode, n))
                val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/a", settings)), emptyList())
                val plan = TableLayout.plan(table, mapOf("/a" to LayoutSource("/a", w, h)), "out", "work")
                val b = plan.commands.filterIsInstance<DrawCommand.Image>().single().bounds
                return b.width to b.height
            }
            (imageSize(4, 2, ProjectTable.LimitMode.LONG_WITHIN, 10)) shouldBe (4f to 2f)
            (imageSize(4, 2, ProjectTable.LimitMode.LONG_FIXED, 3)) shouldBe (3f to 1.5f)
            (imageSize(4, 2, ProjectTable.LimitMode.SHORT_FIXED, 3)) shouldBe (6f to 3f)
            (imageSize(4, 2, ProjectTable.LimitMode.SHORT_WITHIN, 1)) shouldBe (2f to 1f)
            (
                kotlin.math.abs(
                    imageSize(4, 3, ProjectTable.LimitMode.AREA_WITHIN, 10).first - 3.6514838f
                ) < 0.0001f
                ) shouldBe
                true
            (
                kotlin.math.abs(
                    imageSize(10000, 1, ProjectTable.LimitMode.AREA_WITHIN, 10).first - 316.22775f
                ) < 0.001f
                ) shouldBe
                true
            (
                kotlin.math.abs(
                    imageSize(4, 3, ProjectTable.LimitMode.AREA_FIXED, 8).first - 3.2659864f
                ) < 0.0001f
                ) shouldBe
                true
            (imageSize(3, 4, ProjectTable.LimitMode.LONG_FIXED, 3)) shouldBe (2.25f to 3f)
            val settings = ProjectTable.ImageSettings(
                sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.AREA_WITHIN, 10)
            )
            val output = ProjectTable.OutputSettings(
                sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 6)
            )
            val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/a", settings)), emptyList(), output)
            val plan = TableLayout.plan(table, mapOf("/a" to LayoutSource("/a", 4, 3)), "out", "work")
            (plan.outputSize()) shouldBe (6 to 5)
        }
    }
}
