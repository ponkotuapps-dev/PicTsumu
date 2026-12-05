package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.TestOperationController
import dev.ponkotuapps.picTsumu.common.ui.TestTableController
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow

internal class PicTsumuControllerTest : FreeSpec({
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
                onDialogFailure = {},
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
})
