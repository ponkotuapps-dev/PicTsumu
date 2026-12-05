@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.preview
import dev.ponkotuapps.picTsumu.common.resources.preview_reset_zoom
import dev.ponkotuapps.picTsumu.common.resources.preview_zoom_in
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.ui.save.PreviewViewport
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class DragScrollUiTest : FreeSpec(
    {
        "設定・保存・特殊タブの実画面をマウスドラッグでスクロールできる" {
            val state = PicTsumuUiState(
                ProjectTable(
                    0,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, "/test/image.png")),
                    emptyList(),
                ),
                queueScope = CoroutineScope(testDispatchers.default),
            )
            try {
                runComposeUiTest {
                    setContent {
                        Box(Modifier.size(320.dp, 250.dp)) {
                            val bitmap = remember { ImageBitmap(240, 200) }
                            TestPicTsumuApp(
                                state = state,
                                previewEnabled = true,
                                onPreview = { width, height ->
                                    state.enqueuePreview(state.table, width, height) { state.previewImage = bitmap }
                                },
                                platformSettings = { repeat(20) { Text("Setting $it", Modifier.height(40.dp)) } },
                            )
                        }
                    }
                    for ((screen, tag) in listOf(
                        Screen.Settings to "settings-scroll",
                        Screen.Save to "save-scroll",
                        Screen.Developer to "advanced-scroll",
                    )) {
                        runOnIdle { state.select(screen) }
                        val scroll = onNodeWithTag(tag)
                        val target = if (screen == Screen.Save) {
                            onNodeWithContentDescription(getString(Res.string.preview))
                        } else {
                            scroll
                        }
                        target.performMouseInput {
                            moveTo(Offset(width * .1f, height * .8f))
                            press()
                            moveTo(Offset(width * .1f, height * .2f), delayMillis = 200)
                            release()
                        }
                        val range = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
                        (range.value() > 0f) shouldBe true
                    }
                }
            } finally {
                runBlocking { state.closeQueue() }
            }
        }

        "マウスドラッグで通常コンテンツをスクロールする" {
            val scroll = ScrollState(0)
            runComposeUiTest {
                setContent {
                    MaterialTheme {
                        Column(Modifier.size(240.dp, 200.dp).dragVerticalScroll(scroll).testTag("scroll")) {
                            repeat(20) { Text("Row $it", Modifier.height(40.dp)) }
                        }
                    }
                }
                onNodeWithTag("scroll").performMouseInput {
                    moveTo(Offset(center.x, height * .75f))
                    press()
                    moveTo(Offset(center.x, height * .25f), delayMillis = 200)
                    release()
                }
                runOnIdle { (scroll.value > 0) shouldBe true }
            }
        }
        "等倍のプレビューはドラッグ残量を親に渡し、拡大中は画像の移動を優先する" {
            val scroll = ScrollState(0)
            var slop = 0f
            runComposeUiTest {
                setContent {
                    MaterialTheme {
                        slop = LocalViewConfiguration.current.touchSlop
                        Column(Modifier.size(240.dp, 300.dp).dragVerticalScroll(scroll)) {
                            Box(Modifier.width(240.dp).height(200.dp).testTag("preview")) {
                                PreviewViewport(remember { ImageBitmap(240, 200) })
                            }
                            Spacer(Modifier.height(800.dp))
                        }
                    }
                }
                val preview = onNodeWithTag("preview")
                val height = preview.fetchSemanticsNode().boundsInRoot.height
                preview.performMouseInput {
                    moveTo(Offset(center.x, height * .5f))
                    press()
                    moveTo(Offset(center.x, height * .3f), delayMillis = 200)
                    release()
                }
                runOnIdle { abs(scroll.value - (height * .2f - slop)).toInt() shouldBe 0 }
                // 親を先頭に戻してから拡大する。
                preview.performMouseInput {
                    moveTo(Offset(center.x, height * .15f))
                    press()
                    moveTo(Offset(center.x, height * .65f), delayMillis = 200)
                    release()
                }
                runOnIdle { scroll.value shouldBe 0 }
                onNodeWithContentDescription(getString(Res.string.preview_zoom_in)).performClick()
                preview.performMouseInput {
                    moveTo(Offset(center.x, height * .5f))
                    press()
                    moveTo(Offset(center.x, height * .35f), delayMillis = 200)
                    release()
                }
                runOnIdle { scroll.value shouldBe 0 }
                preview.performMouseInput {
                    moveTo(Offset(center.x, height * .5f))
                    press()
                    moveTo(Offset(center.x, height * .15f), delayMillis = 200)
                    release()
                }
                // 1.5倍時の縦方向の移動限界は高さの25%。各ジェスチャーのslopを除く残りが親へ。
                runOnIdle { abs(scroll.value - (height * .25f - 2 * slop)).toInt() shouldBe 0 }
            }
        }
        "タッチの単指ドラッグは親に渡し、ピンチはプレビュー内で拡大する" {
            val scroll = ScrollState(0)
            runComposeUiTest {
                setContent {
                    MaterialTheme {
                        Column(Modifier.size(240.dp, 300.dp).dragVerticalScroll(scroll)) {
                            Box(Modifier.width(240.dp).height(200.dp).testTag("preview")) {
                                PreviewViewport(remember { ImageBitmap(240, 200) })
                            }
                            Spacer(Modifier.height(800.dp))
                        }
                    }
                }
                val preview = onNodeWithTag("preview")
                preview.performTouchInput {
                    pinch(
                        Offset(width * .4f, height * .4f),
                        Offset(width * .15f, height * .15f),
                        Offset(width * .6f, height * .6f),
                        Offset(width * .85f, height * .85f),
                        durationMillis = 400,
                    )
                }
                onNodeWithContentDescription(getString(Res.string.preview_reset_zoom)).assertIsEnabled()
                runOnIdle { scroll.value shouldBe 0 }
                onNodeWithContentDescription(getString(Res.string.preview_reset_zoom)).performClick()
                preview.performTouchInput {
                    swipe(Offset(width * .5f, height * .7f), Offset(width * .5f, height * .2f), durationMillis = 400)
                }
                runOnIdle { (scroll.value > 0) shouldBe true }
            }
        }
    },
)
