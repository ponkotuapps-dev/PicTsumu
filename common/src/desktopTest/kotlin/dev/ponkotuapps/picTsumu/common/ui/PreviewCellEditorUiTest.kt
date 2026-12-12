@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.IntSize
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_settings
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.preview
import dev.ponkotuapps.picTsumu.common.resources.preview_reset_zoom
import dev.ponkotuapps.picTsumu.common.resources.preview_zoom_in
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.ui.save.PreviewRequestKey
import dev.ponkotuapps.picTsumu.common.ui.save.PreviewTransform
import dev.ponkotuapps.picTsumu.common.ui.save.cellAt
import dev.ponkotuapps.picTsumu.common.ui.save.cellRegions
import dev.ponkotuapps.picTsumu.common.ui.save.imagePoint
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class PreviewCellEditorUiTest : FreeSpec({
    "hit testing uses fitted image position, zoom and pan" {
        val viewport = IntSize(400, 300)
        val image = IntSize(200, 100)
        PreviewTransform().imagePoint(viewport, image, Offset(200f, 30f)) shouldBe null
        PreviewTransform().imagePoint(viewport, image, Offset(100f, 150f)) shouldBe Offset(.25f, .5f)
        PreviewTransform(2f, Offset(100f, 0f))
            .imagePoint(viewport, image, Offset(100f, 150f)) shouldBe Offset(.25f, .5f)
    }
    "same-file images and clipped merged cells are identified by their cell coordinates" {
        val table = ProjectTable(
            0,
            3,
            1,
            listOf(
                ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(100, 100)),
                ProjectTable.Cell(
                    2,
                    0,
                    "/a",
                    sourceSize = ProjectTable.SourceSize(100, 100),
                    settings = ProjectTable.ImageSettings(scaleRatio = 0),
                ),
            ),
            listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0))),
            columnSizes = (0..2).associateWith { ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 100) },
            rowSizes = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 50)),
            output = ProjectTable.OutputSettings(horizontalGap = 20),
        )
        val regions = PreviewRequestKey.create(table, 340, 50, LayoutOptions()).cellRegions()
        regions.cellAt(Offset(.32f, .5f)) shouldBe ProjectTable.Point(0, 0)
        regions.cellAt(Offset(.1f, .5f)) shouldBe null
        regions.cellAt(Offset(.68f, .5f)) shouldBe null
        regions.cellAt(Offset(.9f, .5f)) shouldBe ProjectTable.Point(2, 0)
    }
    "mouse and touch open the selected cell dialog; gap, drag and zoom controls do not" {
        val table = ProjectTable(
            0,
            2,
            1,
            listOf(
                ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(100, 100)),
                ProjectTable.Cell(1, 0, "/b", sourceSize = ProjectTable.SourceSize(100, 100)),
            ),
            emptyList(),
            output = ProjectTable.OutputSettings(horizontalGap = 20),
        )
        val state = PicTsumuUiState(table)
        val preferences = AppPref(PrefStoreMock())
        val commits = mutableListOf<ProjectTable.Point>()
        try {
            runSkikoComposeUiTest(size = Size(640f, 640f)) {
                setContent {
                    TestPicTsumuScreen(
                        state = state,
                        preferences = preferences,
                        onCellSettings = { x, y, _, expected ->
                            expected shouldBe table
                            commits += ProjectTable.Point(x, y)
                        },
                        onPreview = { w, h ->
                            state.enqueuePreview(
                                table,
                                w,
                                h,
                                preferences.layoutOptions(),
                                preferences.previewMaxPixels.value,
                            ) {
                                state.previewImage = ImageBitmap(220, 100)
                            }
                        },
                    )
                }
                onNodeWithContentDescription(getString(Res.string.save)).performClick()
                waitUntil(timeoutMillis = 10_000) { state.previewImage != null && !state.isBusy }
                val preview = onNodeWithContentDescription(getString(Res.string.preview))
                val dialog = onNodeWithText(getString(Res.string.cell_settings))
                preview.performTouchInput {
                    pinch(
                        Offset(width * .4f, height * .4f),
                        Offset(width * .2f, height * .2f),
                        Offset(width * .6f, height * .6f),
                        Offset(width * .8f, height * .8f),
                        durationMillis = 400,
                    )
                }
                dialog.assertDoesNotExist()
                onNodeWithContentDescription(getString(Res.string.preview_reset_zoom)).performClick()
                preview.performMouseInput { click(center) }
                dialog.assertDoesNotExist()
                preview.performMouseInput { click(Offset(width * .25f, height * .5f)) }
                dialog.assertExists()
                onNodeWithText(getString(Res.string.ok)).performClick()
                runOnIdle { commits shouldBe listOf(ProjectTable.Point(0, 0)) }
                preview.performTouchInput { click(Offset(width * .75f, height * .5f)) }
                dialog.assertExists()
                onNodeWithText(getString(Res.string.cancel)).performClick()
                runOnIdle { commits.size shouldBe 1 }
                preview.performMouseInput {
                    moveTo(Offset(width * .25f, height * .5f))
                    press()
                    moveTo(Offset(width * .35f, height * .5f), delayMillis = 200)
                    release()
                }
                dialog.assertDoesNotExist()
                onNodeWithContentDescription(getString(Res.string.preview_zoom_in)).performClick()
                dialog.assertDoesNotExist()
                preview.performMouseInput { click(Offset(width * .75f, height * .5f)) }
                dialog.assertExists()
                onNodeWithText(getString(Res.string.ok)).performClick()
                runOnIdle { commits shouldBe listOf(ProjectTable.Point(0, 0), ProjectTable.Point(1, 0)) }
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
})
