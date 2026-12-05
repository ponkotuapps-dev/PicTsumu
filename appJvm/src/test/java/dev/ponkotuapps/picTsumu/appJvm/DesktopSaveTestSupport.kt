package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.SaveJobRequest

/** ジョブ境界のテストでは GUI ピッカーを介さず明示した保存先を使用する。 */
internal fun DesktopController.saveTestOutput(directory: String) {
    desktopSaveController.save(
        SaveJobRequest(uiState.table.detached(), picTsumuController.preferences.layoutOptions(), directory),
    )
}

/** 実際に親が所有するプラットフォーム別 Controller を試験する。 */
internal val DesktopController.desktopSaveController: DesktopSaveController
    get() = picTsumuController.saveController as DesktopSaveController

internal val DesktopController.desktopTableController: DesktopTableController
    get() = picTsumuController.tableController as DesktopTableController
