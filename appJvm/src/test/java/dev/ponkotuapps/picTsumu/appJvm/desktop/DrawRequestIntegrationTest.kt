@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm.desktop

import dev.ponkotuapps.picTsumu.appJvm.testDesktopRender
import dev.ponkotuapps.picTsumu.common.model.DrawBounds
import dev.ponkotuapps.picTsumu.common.model.DrawCommand
import dev.ponkotuapps.picTsumu.common.model.DrawRequest
import dev.ponkotuapps.picTsumu.common.model.LayoutSource
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import java.nio.file.Files
import java.nio.file.Paths
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

internal class DrawRequestIntegrationTest {
    @Test fun wholeImageResizeScalesBothFramesAndCellContent() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-scaled-frames-")
        try {
            val source = dir.resolve("input.png")
            val bitmap = java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until 4) for (x in 0 until 4) bitmap.setRGB(x, y, 0xffffff00u.toInt())
            ImageIO.write(bitmap, "png", source.toFile())
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        "/a",
                        ProjectTable.ImageSettings(
                            backgroundArgb = 0xff0000ff
                        )
                    )
                ),
                emptyList(),
                ProjectTable.OutputSettings(
                    imagePadding = ProjectTable.Padding(2, 2, 2, 2),
                    outer = ProjectTable.Padding(2, 2, 2, 2),
                    outerFrameArgb = 0xffff0000,
                    innerFrame = ProjectTable.Padding(2, 2, 2, 2),
                    innerFrameArgb = 0xff00ff00,
                    backgroundArgb = 0xffffffff,
                    sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_FIXED, 8)
                )
            )
            val output = dir.resolve("output.png")
            val request = TableLayout.plan(
                table,
                mapOf("/a" to LayoutSource(source.toString(), 4, 4)),
                output.toString(),
                dir.toString()
            )
            assertEquals(8 to 8, request.outputSize())
            val spec = dir.resolve("request.json")
            Files.writeString(spec, request.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
            val result = ImageIO.read(output.toFile())
            val expected = listOf(
                0xffff0000u,
                0xff00ff00u,
                0xff0000ffu,
                0xffffff00u,
                0xffffff00u,
                0xff0000ffu,
                0xff00ff00u,
                0xffff0000u
            )
            assertEquals(expected.map { it.toInt() }, (0 until 8).map { result.getRGB(it, 4) })
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun tableOutputSettingsSelectJpegAndWebp() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-formats-")
        try {
            val input = dir.resolve("source.png")
            val image = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            image.setRGB(0, 0, 0xffff0000u.toInt())
            ImageIO.write(image, "png", input.toFile())
            for (format in listOf(ProjectTable.OutputFormat.JPEG, ProjectTable.OutputFormat.WEBP)) {
                val output = dir.resolve("result.${format.name.lowercase()}")
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/a")),
                    emptyList(),
                    ProjectTable.OutputSettings(format = format, jpegQuality = 73, webpQuality = 100)
                )
                val request = TableLayout.plan(
                    table,
                    mapOf("/a" to LayoutSource(input.toString(), 1, 1)),
                    output.toString(),
                    dir.toString()
                )
                val spec = dir.resolve("request.json")
                Files.writeString(spec, request.toJson())
                testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
                val header = Files.newInputStream(output).use { it.readNBytes(12) }
                when (format) {
                    ProjectTable.OutputFormat.JPEG -> assertEquals(
                        listOf(0xff, 0xd8),
                        header.take(2).map { it.toInt() and 0xff }
                    )
                    ProjectTable.OutputFormat.WEBP -> {
                        assertEquals("RIFF", header.copyOfRange(0, 4).toString(Charsets.US_ASCII))
                        assertEquals("WEBP", header.copyOfRange(8, 12).toString(Charsets.US_ASCII))
                    }
                    else -> error("unexpected format")
                }
            }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun translucentFrameCompositesOverBackground() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-alpha-frame-")
        try {
            val source = dir.resolve("input.png")
            val pixel = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            pixel.setRGB(0, 0, 0xffffffffu.toInt())
            ImageIO.write(pixel, "png", source.toFile())
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a")),
                emptyList(),
                ProjectTable.OutputSettings(
                    outer = ProjectTable.Padding(1, 1, 1, 1),
                    outerFrameArgb = 0x80ff0000,
                    backgroundArgb = 0xff0000ff
                )
            )
            val output = dir.resolve("out.png")
            val request = TableLayout.plan(
                table,
                mapOf("/a" to LayoutSource(source.toString(), 1, 1)),
                output.toString(),
                dir.toString()
            )
            val spec = dir.resolve("request.json")
            Files.writeString(spec, request.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
            val rendered = ImageIO.read(output.toFile())
            assertEquals(0xff80007fu.toInt(), rendered.getRGB(0, 0))
            assertEquals(0xffffffffu.toInt(), rendered.getRGB(1, 1))
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun tableFramesAndCellPaddingRenderInOrder() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-frames-")
        try {
            val source = dir.resolve("input.png")
            val pixel = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            pixel.setRGB(0, 0, 0xffffffffu.toInt())
            ImageIO.write(pixel, "png", source.toFile())
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        "/a",
                        ProjectTable.ImageSettings(
                            backgroundArgb = 0xff0000ff
                        )
                    )
                ),
                emptyList(),
                ProjectTable.OutputSettings(
                    imagePadding = ProjectTable.Padding(1, 1, 1, 1),
                    outer = ProjectTable.Padding(1, 1, 1, 1),
                    outerFrameArgb = 0xffff0000,
                    innerFrame = ProjectTable.Padding(1, 1, 1, 1),
                    innerFrameArgb = 0xff00ff00,
                    backgroundArgb = 0xff000000
                )
            )
            val output = dir.resolve("output.png")
            val request = TableLayout.plan(
                table,
                mapOf("/a" to LayoutSource(source.toString(), 1, 1)),
                output.toString(),
                dir.toString()
            )
            assertEquals(7 to 7, request.outputSize())
            val spec = dir.resolve("request.json")
            Files.writeString(spec, request.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
            val rendered = ImageIO.read(output.toFile())
            assertEquals(0xffff0000u.toInt(), rendered.getRGB(0, 3))
            assertEquals(0xff00ff00u.toInt(), rendered.getRGB(1, 3))
            assertEquals(0xff0000ffu.toInt(), rendered.getRGB(2, 3))
            assertEquals(0xffffffffu.toInt(), rendered.getRGB(3, 3))
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun tableIsLaidOutAndRenderedByCli() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-table-draw-")
        try {
            val source = dir.resolve("input.png")
            val image = java.awt.image.BufferedImage(2, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            image.setRGB(0, 0, 0xffff0000u.toInt())
            image.setRGB(1, 0, 0xff00ff00u.toInt())
            ImageIO.write(image, "png", source.toFile())
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        "/a",
                        ProjectTable.ImageSettings(
                            backgroundArgb = 0xff0000ffL
                        )
                    )
                ),
                emptyList(),
                ProjectTable.OutputSettings(imagePadding = ProjectTable.Padding(1, 1, 1, 1))
            )
            val output = dir.resolve("output.png")
            val request = TableLayout.plan(
                table,
                mapOf("/a" to LayoutSource(source.toString(), 2, 1)),
                output.toString(),
                dir.toString()
            )
            assertEquals(4 to 3, request.outputSize())
            val file = dir.resolve("request.json")
            Files.writeString(file, request.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(file).await().exitCode) }
            val rendered = ImageIO.read(output.toFile())
            assertEquals(0xff0000ffu.toInt(), rendered.getRGB(0, 0))
            assertEquals(0xffff0000u.toInt(), rendered.getRGB(1, 1))
            assertEquals(0xff00ff00u.toInt(), rendered.getRGB(2, 1))
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun imageClipKeepsSourceMappingAndPadding() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-clip-output-")
        try {
            val source = dir.resolve("input.png")
            val image = java.awt.image.BufferedImage(3, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            image.setRGB(0, 0, 0xffff0000u.toInt())
            image.setRGB(1, 0, 0xff00ff00u.toInt())
            image.setRGB(2, 0, 0xff0000ffu.toInt())
            ImageIO.write(image, "png", source.toFile())
            val cell = ProjectTable.Cell(
                0,
                0,
                source.toString(),
                ProjectTable.ImageSettings(allowUpscale = false, allowDownscale = false, backgroundArgb = 0xffffffff),
                ProjectTable.SourceSize(3, 1),
            )
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(cell),
                emptyList(),
                output = ProjectTable.OutputSettings(imagePadding = ProjectTable.Padding(left = 1, right = 1)),
                columnSizes = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 3)),
            )
            val output = dir.resolve("output.png")
            val request = TableLayout.plan(table, output.toString(), dir.toString())
            assertEquals(3 to 1, request.outputSize())
            val spec = dir.resolve("request.json")
            Files.writeString(spec, request.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
            val rendered = ImageIO.read(output.toFile())
            assertEquals(
                listOf(0xffffffffu.toInt(), 0xff00ff00u.toInt(), 0xffffffffu.toInt()),
                (0..2).map { rendered.getRGB(it, 0) },
            )
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun weightedAxisLayoutRendersThroughCli() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-weighted-layout-")
        try {
            fun source(name: String, width: Int, height: Int, color: Int): ProjectTable.Cell {
                val path = dir.resolve("$name.png")
                val image = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, color)
                ImageIO.write(image, "png", path.toFile())
                return ProjectTable.Cell(
                    0,
                    0,
                    path.toString(),
                    sourceSize = ProjectTable.SourceSize(width.toLong(), height.toLong()),
                )
            }
            val table = ProjectTable(
                0,
                2,
                1,
                listOf(
                    source("red", 2, 2, 0xffff0000u.toInt()),
                    source("green", 4, 2, 0xff00ff00u.toInt()).copy(x = 1),
                ),
                emptyList(),
            )
            for (weight in listOf(50.0, 200.0)) {
                val weighted = table.copy(
                    columnSizes = mapOf(
                        0 to ProjectTable.AxisSize(weight = weight),
                        1 to ProjectTable.AxisSize(weight = weight * 2),
                    ),
                    output = table.output.copy(sizeLimit = ProjectTable.SizeLimit(inputRatio = 20)),
                )
                val output = dir.resolve("output-$weight.png")
                val request = TableLayout.plan(weighted, output.toString(), dir.toString())
                assertEquals(6 to 2, request.outputSize())
                val spec = dir.resolve("request.json")
                Files.writeString(spec, request.toJson())
                testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
                val rendered = ImageIO.read(output.toFile())
                for (y in 0 until 2) for (x in 0 until 6) {
                    assertEquals(if (x < 2) 0xffff0000u.toInt() else 0xff00ff00u.toInt(), rendered.getRGB(x, y))
                }
            }
            val reduced = table.copy(
                cells = listOf(
                    source("tall", 1, 2, 0xffff0000u.toInt()),
                    source("square", 3, 3, 0xff00ff00u.toInt()).copy(x = 1),
                ),
                rowSizes = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 2)),
                columnSizes = mapOf(0 to ProjectTable.AxisSize(reduceWhitespace = true)),
            )
            val output = dir.resolve("reduced.png")
            val request = TableLayout.plan(reduced, output.toString(), dir.toString())
            assertEquals(3 to 2, request.outputSize())
            val spec = dir.resolve("request.json")
            Files.writeString(spec, request.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
            val rendered = ImageIO.read(output.toFile())
            for (y in 0 until 2) for (x in 0 until 3) {
                assertEquals(if (x == 0) 0xffff0000u.toInt() else 0xff00ff00u.toInt(), rendered.getRGB(x, y))
            }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun tableDividersRenderInTheCenterOfTheMaximumSpacing() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-dividers-")
        try {
            val input = dir.resolve("input.png")
            val bitmap = java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            for (y in 0..1) for (x in 0..1) bitmap.setRGB(x, y, 0xffffffffu.toInt())
            ImageIO.write(bitmap, "png", input.toFile())
            val table = ProjectTable(
                0,
                2,
                2,
                (0..1).flatMap { y ->
                    (0..1).map { x ->
                        ProjectTable.Cell(x, y, input.toString(), sourceSize = ProjectTable.SourceSize(2, 2))
                    }
                },
                emptyList(),
                ProjectTable.OutputSettings(
                    backgroundArgb = 0xff000000,
                    horizontalGap = 4,
                    verticalGap = 1,
                    verticalDivider = ProjectTable.Divider(2, 0xffff0000),
                    horizontalDivider = ProjectTable.Divider(3, 0xff00ff00),
                ),
            )
            val output = dir.resolve("output.png")
            val request = TableLayout.plan(table, output.toString(), dir.toString())
            assertEquals(12 to 13, request.outputSize())
            val spec = dir.resolve("request.json")
            Files.writeString(spec, request.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
            val rendered = ImageIO.read(output.toFile())
            for (y in 0 until 13) for (x in 0 until 12) {
                val expected = when {
                    y in 0..2 || y in 5..7 || y in 10..12 -> 0xff00ff00u
                    x in 0..1 || x in 5..6 || x in 10..11 -> 0xffff0000u
                    x == 4 || x == 7 -> 0xff000000u
                    else -> 0xffffffffu
                }
                assertEquals(expected.toInt(), rendered.getRGB(x, y), "pixel ($x,$y)")
            }

            val transparentOutput = dir.resolve("transparent-divider.png")
            val transparent = table.copy(
                output = table.output.copy(verticalDivider = ProjectTable.Divider(10, 0x00ff0000)),
            )
            val transparentRequest = TableLayout.plan(transparent, transparentOutput.toString(), dir.toString())
            assertEquals(8 to 13, transparentRequest.outputSize())
            Files.writeString(spec, transparentRequest.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
            val transparentBitmap = ImageIO.read(transparentOutput.toFile())
            for (y in 0 until 13) for (x in 0 until 8) {
                val expected = when {
                    y in 0..2 || y in 5..7 || y in 10..12 -> 0xff00ff00u
                    x in 2..5 -> 0xff000000u
                    else -> 0xffffffffu
                }
                assertEquals(expected.toInt(), transparentBitmap.getRGB(x, y), "transparent divider pixel ($x,$y)")
            }

            // The top row is merged, the vertical spacing is larger than the horizontal stroke.
            val merged = table.copy(
                cells = table.cells.filterNot { it.x == 1 && it.y == 0 },
                merges = listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0))),
                output = table.output.copy(verticalGap = 7),
            )
            val mergedOutput = dir.resolve("merged.png")
            val mergedRequest = TableLayout.plan(merged, mergedOutput.toString(), dir.toString())
            assertEquals(12 to 17, mergedRequest.outputSize())
            Files.writeString(spec, mergedRequest.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
            val mergedBitmap = ImageIO.read(mergedOutput.toFile())
            // At the T junction, both the gap next to the merge and the joining stroke are checked.
            for (x in 5..6) {
                for (y in 5..6) assertEquals(0xff000000u.toInt(), mergedBitmap.getRGB(x, y))
                for (y in 7..9) assertEquals(0xff00ff00u.toInt(), mergedBitmap.getRGB(x, y))
                for (y in 10..13) assertEquals(0xffff0000u.toInt(), mergedBitmap.getRGB(x, y))
            }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun areaLimitIsEnforcedByOutputDimensions() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-area-output-")
        try {
            val source = dir.resolve("source.png")
            ImageIO.write(
                java.awt.image.BufferedImage(4, 3, java.awt.image.BufferedImage.TYPE_INT_ARGB),
                "png",
                source.toFile()
            )
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a")),
                emptyList(),
                ProjectTable.OutputSettings(sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.AREA_WITHIN, 10))
            )
            val output = dir.resolve("out.png")
            val request = TableLayout.plan(
                table,
                mapOf("/a" to LayoutSource(source.toString(), 4, 3)),
                output.toString(),
                dir.toString()
            )
            val file = dir.resolve("request.json")
            Files.writeString(file, request.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(file).await().exitCode) }
            val result = ImageIO.read(output.toFile())
            assertEquals(3, result.width)
            assertEquals(2, result.height)
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun commonRequestRendersThroughSingleShotCli() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-common-request-")
        try {
            val output = dir.resolve("output.png")
            val request = DrawRequest(
                output.toString(),
                dir.toString(),
                listOf(
                    DrawCommand.Fill(DrawBounds(0f, 0f, 3.5f, 2f), 0xff0000ffu),
                    DrawCommand.Stroke(DrawBounds(0f, 0f, 3f, 2f), 0xffff0000u, 1f, 0f, 1f, 1f),
                )
            )
            assertEquals(4 to 2, request.outputSize())
            val spec = dir.resolve("request.json")
            Files.writeString(spec, request.toJson())
            testDesktopRender(cli).use { client -> assertEquals(0, client.start(spec).await().exitCode) }
            val image = ImageIO.read(output.toFile())
            assertEquals(4, image.width)
            assertEquals(2, image.height)
            assertEquals(0xffff0000u.toInt(), image.getRGB(0, 0))
            assertEquals(0xff0000ffu.toInt(), image.getRGB(1, 1))
            assertEquals(0x00000000, image.getRGB(3, 0))
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun commonTextRequestRendersThroughCli() {
        val root = Paths.get(System.getProperty("pictsumu.test.root"))
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: root.resolve("renderer/target/debug/pictsumu-renderer-cli")
        val dir = Files.createTempDirectory("pictsumu-text-")
        try {
            val output = dir.resolve("text.png")
            val request = DrawRequest(
                output.toString(),
                dir.toString(),
                listOf(
                    DrawCommand.Text(
                        "Hé",
                        DrawBounds(8f, 8f, 100f, 60f),
                        DrawCommand.TextAlignment.START,
                        0xffff0000u,
                        20f,
                        root.resolve("tests/fixtures/NotoMono-Regular.ttf").toString()
                    )
                )
            )
            assertEquals(null, request.outputSize())
            val spec = dir.resolve("request.json")
            Files.writeString(spec, request.toJson())
            testDesktopRender(cli).use { assertEquals(0, it.start(spec).await().exitCode) }
            val image = ImageIO.read(output.toFile())
            check(image.width > 8 && image.height > 0)
            check(
                (0 until image.height).any { y -> (0 until image.width).any { x -> image.getRGB(x, y) ushr 24 != 0 } }
            )
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test fun rejectsInvalidCommandsAndPaths() {
        assertFailsWith<IllegalArgumentException> { DrawBounds(0f, 0f, Float.NaN, 1f) }
        assertFailsWith<IllegalArgumentException> {
            DrawCommand.Stroke(
                DrawBounds(0f, 0f, 1f, 1f),
                0u,
                -1f,
                0f,
                0f,
                0f
            )
        }
        assertFailsWith<IllegalArgumentException> {
            DrawRequest(
                "",
                "/tmp",
                listOf(DrawCommand.Fill(DrawBounds(0f, 0f, 1f, 1f), 0u))
            )
        }
    }
}
