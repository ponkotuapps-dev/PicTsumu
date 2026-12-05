@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

internal class PreviewPlanTest : FreeSpec() {
    init {
        "preview retains transparency regardless of output format" {
            val base = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(20, 10))),
                emptyList()
            )
            val png = TableLayout.previewPlan(base, "/preview.webp", "/work", 100, 100)
            val jpeg = TableLayout.previewPlan(
                base.copy(output = base.output.copy(format = ProjectTable.OutputFormat.JPEG)),
                "/preview.webp",
                "/work",
                100,
                100
            )
            jpeg.commands shouldBe png.commands
            jpeg.format shouldBe ProjectTable.OutputFormat.WEBP
        }
        "preview is independent of final output format size limits" {
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        "/a",
                        sourceSize = ProjectTable.SourceSize(70_000, 35_000)
                    )
                ),
                emptyList()
            )
            val png = TableLayout.previewPlan(table, "/preview.webp", "/work", 100, 100)
            for (format in listOf(ProjectTable.OutputFormat.JPEG, ProjectTable.OutputFormat.WEBP)) {
                val changed = table.copy(output = table.output.copy(format = format))
                shouldThrow<IllegalArgumentException> { TableLayout.plan(changed, "/output", "/work") }
                TableLayout.previewPlan(changed, "/preview.webp", "/work", 100, 100) shouldBe png
            }
            png.outputSize() shouldBe (100 to 50)
        }
        "preview preserves layout and fits the UI viewport" {
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(400, 200))),
                emptyList()
            )
            val request = TableLayout.previewPlan(table, "/preview.webp", "/work", 100, 100)
            request.outputSize() shouldBe (100 to 50)
            request.format shouldBe ProjectTable.OutputFormat.WEBP
            request.webpQuality shouldBe 90
            val image = request.commands.filterIsInstance<DrawCommand.Image>().single()
            image.bounds shouldBe DrawBounds(0f, 0f, 100f, 50f)
        }
        "preview chooses the smallest of output size, screen bounds and aspect-ratio pixel budget" {
            fun preview(
                w: Long,
                h: Long,
                screenW: Int,
                screenH: Int,
                pixels: Long = DEFAULT_PREVIEW_MAX_PIXELS
            ): Pair<Int, Int>? {
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            "/a",
                            sourceSize = ProjectTable.SourceSize(w, h)
                        )
                    ),
                    emptyList()
                )
                return TableLayout.previewPlan(
                    table,
                    "/preview.webp",
                    "/work",
                    screenW,
                    screenH,
                    maxPixels = pixels
                ).outputSize()
            }
            preview(100, 50, 1920, 1080) shouldBe (100 to 50)
            preview(8000, 4000, 1920, 1080) shouldBe (1732 to 866)
            preview(8000, 4000, 1920, 1080, 16_777_216) shouldBe (1920 to 960)
            preview(8000, 8000, 7680, 4320) shouldBe (1224 to 1224)
            preview(8192, 4096, 7680, 4320, MAX_PREVIEW_PIXELS) shouldBe (4096 to 2048)
            preview(8197, 4096, 7680, 4320, MAX_PREVIEW_PIXELS) shouldBe (4096 to 2046)
            preview(4096, 8192, 4320, 7680, MAX_PREVIEW_PIXELS) shouldBe (2048 to 4096)
            preview(8192, 8192, 20000, 20000, MAX_PREVIEW_PIXELS) shouldBe (4096 to 4096)
            preview(8192, 4096, 7680, 4320, 2_000_000) shouldBe (2000 to 1000)
            preview(4000, 2000, 4096, 4096, 1_000_000) shouldBe (1414 to 707)
            preview(2000, 4000, 4096, 4096, 1_000_000) shouldBe (707 to 1414)
            preview(1000, 1, 100, 100, 2) shouldBe (2 to 1)
            preview(1, 1000, 100, 100, 2) shouldBe (1 to 2)
        }
        "a one-pixel budget always produces exactly 1 by 1 regardless of display or aspect ratio" {
            for ((w, h) in listOf(
                1L to 1L,
                4000L to 4000L,
                8192L to 4096L,
                4096L to 8192L,
                100000L to 1L,
                1L to 100000L
            )) {
                val table = ProjectTable(
                    0,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            "/a",
                            sourceSize = ProjectTable.SourceSize(w, h)
                        )
                    ),
                    emptyList()
                )
                TableLayout.previewPlan(
                    table, "/preview.webp", "/work", 3840, 2160, maxPixels = 1
                ).outputSize() shouldBe
                    (1 to 1)
            }
        }
        "small images are not enlarged and a thin image remains visible" {
            fun preview(width: Long, height: Long) = TableLayout.previewPlan(
                ProjectTable(
                    0,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(width, height))),
                    emptyList()
                ),
                "/preview.webp",
                "/work",
                100,
                100
            )
            preview(20, 10).outputSize() shouldBe (20 to 10)
            preview(1000, 1).outputSize() shouldBe (100 to 1)
        }
    }
}
