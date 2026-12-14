@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalTestApi::class)
internal class ContentRegistryUiTest : FreeSpec({
    "登録したコンテンツの結果は一度だけ確定し、待機取消でも解除される" {
        val registry = ContentRegistry()
        val results = mutableListOf<Int>()
        lateinit var waiting: Job
        runSkikoComposeUiTest {
            setContent {
                val dialogScope = rememberCoroutineScope()
                Column {
                    Button(onClick = {
                        waiting = dialogScope.launch {
                            results += registry.await<Int> { finish ->
                                Button(onClick = {
                                    finish(7)
                                    finish(8)
                                }) { Text("finish") }
                            }
                        }
                    }) { Text("open") }
                    Button(onClick = { waiting.cancel() }) { Text("cancel") }
                    registry.Compose()
                }
            }
            onNodeWithText("open").performClick()
            onNodeWithText("finish").assertExists()
            onNodeWithText("finish").performClick()
            onNodeWithText("finish").assertDoesNotExist()
            runOnIdle { results shouldBe listOf(7) }
            onNodeWithText("open").performClick()
            onNodeWithText("finish").assertExists()
            onNodeWithText("cancel").performClick()
            onNodeWithText("finish").assertDoesNotExist()
            runOnIdle { results shouldBe listOf(7) }
        }
    }
    "親の待機が終了すると子の待機も解除される" {
        val registry = ContentRegistry()
        var childCompleted = false
        lateinit var parent: Job
        runSkikoComposeUiTest {
            setContent {
                val dialogScope = rememberCoroutineScope()
                Column {
                    Button(onClick = {
                        parent = dialogScope.launch {
                            registry.await<Unit> {
                                val childScope = LocalDialogScope.current!!
                                Button(onClick = {
                                    childScope.launch {
                                        registry.await<Unit> { finish ->
                                            Button(onClick = { finish(Unit) }) { Text("child") }
                                        }
                                        childCompleted = true
                                    }
                                }) { Text("open child") }
                            }
                        }
                    }) { Text("open parent") }
                    Button(onClick = { parent.cancel() }) { Text("cancel parent") }
                    registry.Compose()
                }
            }
            onNodeWithText("open parent").performClick()
            onNodeWithText("open child").performClick()
            onNodeWithText("child").assertExists()
            onNodeWithText("cancel parent").performClick()
            onNodeWithText("open child").assertDoesNotExist()
            onNodeWithText("child").assertDoesNotExist()
            runOnIdle { childCompleted shouldBe false }
        }
    }
    "ホストを停止しても待機と編集中の値は維持し、新規要求も表示しない" {
        val registry = ContentRegistry()
        var blocked by mutableStateOf(false)
        var result: String? = null
        runSkikoComposeUiTest {
            setContent {
                val dialogScope = rememberCoroutineScope()
                Column {
                    Button(onClick = {
                        dialogScope.launch {
                            result = registry.await<String> { finish ->
                                var draft by rememberDialogState("draft") { mutableStateOf("initial") }
                                OutlinedTextField(draft, { draft = it })
                                Button(onClick = { finish(draft) }) { Text("confirm draft") }
                            }
                        }
                    }) { Text("open draft") }
                    if (!blocked) registry.Compose()
                }
            }
            val field = onNode(hasSetTextAction())
            onNodeWithText("open draft").performClick()
            field.performTextReplacement("edited")
            runOnIdle { blocked = true }
            field.assertDoesNotExist()
            runOnIdle {
                result shouldBe null
                blocked = false
            }
            field.assertTextContains("edited")
            onNodeWithText("confirm draft").performClick()
            runOnIdle {
                result shouldBe "edited"
                blocked = true
            }
            onNodeWithText("open draft").performClick()
            field.assertDoesNotExist()
            runOnIdle {
                result shouldBe "edited"
                blocked = false
            }
            field.assertTextContains("initial")
            onNodeWithText("confirm draft").performClick()
            runOnIdle { result shouldBe "initial" }
        }
    }
    "子ダイアログの結果処理で例外が起きても親を維持して一度だけ通知する" {
        val registry = ContentRegistry()
        val failure = IllegalStateException("test child dialog failure")
        val failures = mutableListOf<Throwable>()
        var completed = false
        runSkikoComposeUiTest {
            setContent {
                val owner = rememberCoroutineScope()
                val dialogScope = remember(owner) { createDialogScope(owner.coroutineContext) { failures += it } }
                Column {
                    Button(onClick = {
                        dialogScope.launch {
                            registry.await<Unit> { finish ->
                                val childScope = LocalDialogScope.current!!
                                Button(onClick = {
                                    childScope.launch {
                                        registry.await<Unit> { childFinish ->
                                            Button(onClick = { childFinish(Unit) }) { Text("finish child") }
                                        }
                                        throw failure
                                    }
                                }) { Text("open failing child") }
                                Button(onClick = { finish(Unit) }) { Text("finish parent") }
                            }
                            completed = true
                        }
                    }) { Text("open parent") }
                    registry.Compose()
                }
            }
            onNodeWithText("open parent").performClick()
            onNodeWithText("open failing child").performClick()
            onNodeWithText("finish child").performClick()
            onNodeWithText("finish child").assertDoesNotExist()
            onNodeWithText("finish parent").assertExists()
            runOnIdle {
                failures shouldBe listOf(failure)
                completed shouldBe false
            }
            onNodeWithText("finish parent").performClick()
            runOnIdle {
                completed shouldBe true
                failures shouldBe listOf(failure)
            }
        }
    }
})
