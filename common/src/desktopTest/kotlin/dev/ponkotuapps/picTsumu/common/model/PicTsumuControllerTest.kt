package dev.ponkotuapps.picTsumu.common.model

import androidx.compose.ui.text.intl.Locale
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.test.CoroutineTestDispatcherProvider
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.TestOperationController
import dev.ponkotuapps.picTsumu.common.ui.TestTableController
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
internal class PicTsumuControllerTest : FreeSpec() {

    init {
        "TableController は初回アクセスで生成され同じ親を参照する" {
            val scope = CoroutineScope(testDispatchers.main)
            try {
                var calls = 0
                val preferences = mockk<AppPref>()
                val interactionState = MutableStateFlow(AppInteractionState())
                val parent = PicTsumuController(
                    uiState = PicTsumuUiState(queueScope = scope),
                    preferences = preferences,
                    dispatchers = testDispatchers,
                    dialogContext = scope.coroutineContext,

                    createTableController = {
                        calls++
                        TestTableController(it)
                    },
                    createSaveController = { mockk<SaveController>() },
                    createSettingsController = { mockk<SettingsController>() },
                    createAdvancedController = { mockk<AdvancedController>() },
                    createDialogController = { mockk() },
                    createOperationController = { TestOperationController(it, interactionState = interactionState) },
                )
                (parent.interactionState === interactionState) shouldBe true
                calls shouldBe 0
                val table = parent.tableController
                calls shouldBe 1
                (table.picTsumuController === parent) shouldBe true
                (table.picTsumuController.preferences === preferences) shouldBe true
                (parent.tableController === table) shouldBe true
                calls shouldBe 1
            } finally {
                scope.cancel()
            }
        }
        "ブラウザー起動は受け取ったURIをプラットフォーム境界へ渡す" {
            runTest {
                val dispatchers = CoroutineTestDispatcherProvider(testScheduler)
                val opened = mutableListOf<String>()
                val preferences = AppPref(PrefStoreMock()).also { it.theme.set(AppTheme.Chic) }
                val parent = PicTsumuController(
                    uiState = PicTsumuUiState(queueScope = backgroundScope),
                    preferences = preferences,
                    dispatchers = dispatchers,
                    dialogContext = backgroundScope.coroutineContext + dispatchers.main,
                    createTableController = { mockk() },
                    createSaveController = { mockk() },
                    createSettingsController = { mockk() },
                    createAdvancedController = { mockk() },
                    createDialogController = { mockk() },
                    createOperationController = { mockk() },
                    launchBrowser = { opened.add(it) },
                    onDialogFailure = { error("Unexpected browser failure: $it") },
                )
                val language = if (Locale.current.language == "ja") "ja" else "en"
                parent.openBrowser("https://example.invalid/help?la={lang}&theme={theme}#section")
                parent.openBrowser("file:///path")
                runCurrent()
                opened shouldBe listOf("https://example.invalid/help?la=$language&theme=dark#section", "file:///path")
            }
        }
    }
}
