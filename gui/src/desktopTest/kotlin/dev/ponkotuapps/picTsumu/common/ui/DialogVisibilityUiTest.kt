@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_confirm
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.open_settings
import dev.ponkotuapps.picTsumu.common.resources.oss_empty
import dev.ponkotuapps.picTsumu.common.resources.save_permission_denied
import dev.ponkotuapps.picTsumu.common.ui.dialog.ErrorDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.OssInfoDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.SavePermissionDeniedDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalTestApi::class)
internal class DialogVisibilityUiTest : FreeSpec(
    {
        "ダイアログ自身が表示条件を判定して操作を通知する" {
            var error by mutableStateOf<String?>(null)
            var history by mutableStateOf(false)
            var permission by mutableStateOf(false)
            var archive by mutableStateOf(false)
            var progress by mutableStateOf(false)
            var openedSettings = 0
            var confirmed = 0
            val registry = ContentRegistry()
            runSkikoComposeUiTest(size = Size(800f, 600f)) {
                setContent {
                    WithTestDispatchers {
                        MaterialTheme {
                            ErrorDialog(
                                message = error,
                                showingFailureHistory = history,
                                onDismiss = { error = null },
                                isSaveError = true,
                                onOpenFailureHistory = { history = true },
                            )
                            SavePermissionDeniedDialog(
                                visible = permission,
                                onDismiss = { permission = false },
                                onOpenSettings = { openedSettings++ },
                            )
                            LaunchedEffect(archive) {
                                if (archive) {
                                    if (registry.dialogConfirm(Res.string.archive_confirm)) confirmed++
                                    archive = false
                                }
                            }
                            if (!progress) registry.Compose()
                        }
                    }
                }
                onAllNodes(isDialog()).assertCountEquals(0)
                runOnIdle { error = "Save error" }
                onNodeWithText("Save error").assertIsDisplayed()
                onNodeWithText(getString(Res.string.failure_history)).performClick()
                onNodeWithText("Save error").assertDoesNotExist()
                runOnIdle { history = false }
                onNodeWithText("Save error").assertIsDisplayed()
                onNodeWithText(getString(Res.string.close)).performClick()
                onAllNodes(isDialog()).assertCountEquals(0)
                runOnIdle { permission = true }
                onNodeWithText(getString(Res.string.save_permission_denied)).assertIsDisplayed()
                onNodeWithText(getString(Res.string.open_settings)).performClick()
                runOnIdle { openedSettings shouldBe 1 }
                onNodeWithText(getString(Res.string.cancel)).performClick()
                onAllNodes(isDialog()).assertCountEquals(0)
                runOnIdle {
                    archive = true
                    progress = true
                }
                onNodeWithText(getString(Res.string.archive_confirm)).assertDoesNotExist()
                runOnIdle { progress = false }
                onNodeWithText(getString(Res.string.archive_confirm)).assertIsDisplayed()
                onNodeWithText(getString(Res.string.ok)).performClick()
                runOnIdle { confirmed shouldBe 1 }
                onAllNodes(isDialog()).assertCountEquals(0)
            }
        }

        "OSSダイアログは非表示中に読み込まず再表示時にロードする" {
            var visible by mutableStateOf(false)
            val loads = AtomicInteger()
            val emptyLabel = getString(Res.string.oss_empty)
            runSkikoComposeUiTest(size = Size(800f, 600f)) {
                setContent {
                    WithTestDispatchers {
                        MaterialTheme {
                            if (visible) {
                                OssInfoDialog(
                                    load = {
                                        loads.incrementAndGet()
                                        emptyList()
                                    },
                                    onDismiss = { visible = false },
                                )
                            }
                        }
                    }
                }
                runOnIdle { loads.get() shouldBe 0 }
                repeat(2) { attempt ->
                    runOnIdle { visible = true }
                    waitUntil(timeoutMillis = 10_000) {
                        onAllNodes(hasText(emptyLabel)).fetchSemanticsNodes().isNotEmpty()
                    }
                    runOnIdle { loads.get() shouldBe attempt + 1 }
                    onNodeWithText(getString(Res.string.close)).performClick()
                    onAllNodes(isDialog()).assertCountEquals(0)
                }
            }
        }
    },
)
