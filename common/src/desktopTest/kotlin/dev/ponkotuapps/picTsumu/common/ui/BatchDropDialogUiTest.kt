@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableDropPlacement
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.drop_overwrite_confirm
import dev.ponkotuapps.picTsumu.common.resources.drop_unmerge_confirm
import dev.ponkotuapps.picTsumu.common.resources.drop_wrap_result
import dev.ponkotuapps.picTsumu.common.resources.drop_wrap_title
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.dialog.confirmImagePlacement
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class BatchDropDialogUiTest : FreeSpec({
    "単一画像では列数を指定せず、2〜5枚では指定して折り返せる" {
        val source = ProjectTable(0, 1, 1, emptyList(), emptyList())
        for (count in 1..5) {
            val registry = ContentRegistry()
            var plan: TableDropPlacement? = null
            runSkikoComposeUiTest(size = Size(500f, 480f)) {
                setContent {
                    MaterialTheme {
                        val dialogScope = rememberCoroutineScope()
                        Column {
                            Button(onClick = {
                                dialogScope.launch {
                                    plan = registry.confirmImagePlacement(source, 0, 0, count)
                                }
                            }) { Text("start drop") }
                            registry.Compose()
                        }
                    }
                }
                onNodeWithText("start drop").performClick()
                val title = onNodeWithText(getString(Res.string.drop_wrap_title))
                if (count == 1) {
                    title.assertDoesNotExist()
                    runOnIdle { plan?.targets?.map { it.x to it.y } shouldBe listOf(0 to 0) }
                } else {
                    title.assertIsDisplayed()
                    onNodeWithText(
                        getString(Res.string.drop_wrap_result, count.toString(), count.toString(), "1")
                    ).assertIsDisplayed()
                    runOnIdle { plan shouldBe null }
                    onNodeWithText(getString(Res.string.cancel)).performClick()
                    runOnIdle { plan shouldBe null }
                    onNodeWithText("start drop").performClick()
                    onNode(hasSetTextAction()).performTextReplacement("1")
                    onNodeWithText(getString(Res.string.ok)).performClick()
                    runOnIdle {
                        plan?.targets?.map { it.x to it.y } shouldBe List(count) { 0 to it }
                    }
                }
            }
        }
    }

    "折返し列数の入力に応じて矩形寸法を更新し、置換確認を経る" {
        val registry = ContentRegistry()
        var plan: TableDropPlacement? = null
        val source = ProjectTable(
            0,
            3,
            1,
            listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")),
            listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(2, 0))),
        )
        runSkikoComposeUiTest(size = Size(500f, 480f)) {
            setContent {
                MaterialTheme {
                    val dialogScope = rememberCoroutineScope()
                    Column {
                        Button(onClick = {
                            dialogScope.launch {
                                plan = registry.confirmImagePlacement(source, 0, 0, 10)
                            }
                        }) { Text("start drop") }
                        registry.Compose()
                    }
                }
            }
            onNodeWithText("start drop").performClick()
            val field = onNode(hasSetTextAction())
            field.performTextReplacement("3")
            onNodeWithText(getString(Res.string.drop_wrap_result, "10", "3", "4")).assertIsDisplayed()
            field.performTextReplacement("0")
            val ok = onNodeWithText(getString(Res.string.ok))
            ok.assertIsNotEnabled()
            field.performTextReplacement("3")
            ok.performClick()
            onNodeWithText(getString(Res.string.drop_unmerge_confirm)).assertIsDisplayed()
            onNodeWithText(getString(Res.string.drop_overwrite_confirm, "2")).assertDoesNotExist()
            runOnIdle { plan shouldBe null }
            ok.performClick()
            onNodeWithText(getString(Res.string.drop_overwrite_confirm, "2")).assertIsDisplayed()
            runOnIdle { plan shouldBe null }
            ok.performClick()
            runOnIdle {
                plan?.targets?.map { it.x to it.y } shouldBe List(10) { it % 3 to it / 3 }
                plan?.overwrittenCount shouldBe 2
            }
            // 取り消すと計画は返らない（元表にも変更を加えない）。
            runOnIdle { plan = null }
            onNodeWithText("start drop").performClick()
            onNodeWithText(getString(Res.string.ok)).performClick()
            onNodeWithText(getString(Res.string.drop_unmerge_confirm)).assertIsDisplayed()
            onNodeWithText(getString(Res.string.cancel)).performClick()
            runOnIdle { plan shouldBe null }
        }
    }
})
