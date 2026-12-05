package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.test.CoroutineTestDispatcherProvider
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.TestOperationController
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
internal class OperationControllerTest : FreeSpec({
    "進捗種別とAndroidの戻る操作抑止は同じ状態を参照する" {
        runTest {
            val dispatchers = CoroutineTestDispatcherProvider(testScheduler)
            val ui = PicTsumuUiState(queueScope = backgroundScope)
            val imports = MutableStateFlow(ImageImportProgress())
            val parent = PicTsumuController(
                uiState = ui,
                preferences = AppPref(PrefStoreMock()),
                dispatchers = dispatchers,
                dialogContext = backgroundScope.coroutineContext + dispatchers.main,
                createTableController = { mockk() },
                createSaveController = { mockk() },
                createSettingsController = { mockk() },
                createAdvancedController = { mockk() },
                createDialogController = { mockk() },
                createOperationController = { TestOperationController(it, imageImport = imports) },
                onDialogFailure = {},
            )
            val operation = parent.operationController
            val kind = operation.progressKind
            val active = operation.windowProgressActive
            kind.value shouldBe null
            active.value shouldBe false
            ui.updateBusyReason(BusyReason.IMPORTING_IMAGE)
            runCurrent()
            kind.value shouldBe WindowProgressKind.IMAGE_IMPORT
            active.value shouldBe true
            imports.value = ImageImportProgress(copiedBytes = 123, cancelEnabled = true)
            ui.setSaveState(SaveState.Running)
            runCurrent()
            kind.value shouldBe WindowProgressKind.SAVE
            active.value shouldBe true
            ui.setSaveState(SaveState.Idle)
            ui.clearBusyReason(BusyReason.IMPORTING_IMAGE)
            imports.value = ImageImportProgress()
            runCurrent()
            kind.value shouldBe null
            active.value shouldBe false
            ui.updateBusyReason(BusyReason.EXPORTING_ARCHIVE)
            runCurrent()
            kind.value shouldBe WindowProgressKind.ARCHIVE_EXPORT
            active.value shouldBe true
        }
    }
})
