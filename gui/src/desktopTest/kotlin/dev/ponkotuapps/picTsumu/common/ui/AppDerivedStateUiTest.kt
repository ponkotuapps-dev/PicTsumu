@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.resources.save_failed
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class AppDerivedStateUiTest : FreeSpec({
    "派生状態を直接渡すと親の再コンポーズなしで翻訳済みエラーを表示できる" {
        val state = PicTsumuUiState()
        val detail = mutableStateOf<String?>(null)
        val dialogState = derivedStateOf(structuralEqualityPolicy()) {
            AppDialogState(
                errorMessage = detail.value?.let {
                    UiText.Resource(
                        Res.string.message_with_detail,
                        listOf(UiText.Resource(Res.string.save_failed), it),
                    )
                },
            )
        }
        val failureDetail = "test detail"
        val expected = getString(Res.string.message_with_detail, getString(Res.string.save_failed), failureDetail)
        var compositions = 0
        try {
            runComposeUiTest {
                setContent {
                    SideEffect { compositions++ }
                    TestPicTsumuScreen(state = state, dialogState = dialogState)
                }
                val before = runOnIdle { compositions }
                runOnIdle { detail.value = failureDetail }
                onNodeWithText(expected).assertIsDisplayed()
                runOnIdle { compositions shouldBe before }
                runOnIdle { detail.value = null }
                onNodeWithText(expected).assertDoesNotExist()
                runOnIdle { compositions shouldBe before }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
