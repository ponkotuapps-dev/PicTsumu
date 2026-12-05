@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.net.Uri
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow

internal class AndroidImageImportControllerTest : FreeSpec({
    "選択の起動はその時点のコールバックを使い、結果を保留する" {
        val ui = PicTsumuUiState()
        val state = MutableStateFlow(MainActivityState())
        val controller = AndroidImageImportController(ui, mockk(), mockk<Application>(), state)
        var launches = 0
        controller.chooseImage(2, 3) {
            launches++
            ui.busyReason shouldBe BusyReason.PICKING_IMAGE
        }
        launches shouldBe 1
        controller.pendingPlacement shouldBe (2 to 3)
        controller.chooseImage(4, 5) { launches++ }
        launches shouldBe 1
        val uri = mockk<Uri>()
        controller.receivePickedImage(uri)
        controller.pendingPlacement shouldBe null
        controller.pendingPickedImage shouldBe Triple(uri, 2, 3)
        ui.busyReason shouldBe BusyReason.IDLE
    }

    "ピッカーの起動に失敗した場合に選択予約を解放する" {
        val ui = PicTsumuUiState()
        val controller = AndroidImageImportController(
            ui,
            mockk(),
            mockk<Application>(),
            MutableStateFlow(MainActivityState()),
        )
        controller.chooseImage(0, 0) { error("picker failed") }
        controller.pendingPlacement shouldBe null
        controller.pendingPickedImage shouldBe null
        ui.busyReason shouldBe BusyReason.IDLE
        ui.operationError shouldBe OperationError.PICKER
    }
})
