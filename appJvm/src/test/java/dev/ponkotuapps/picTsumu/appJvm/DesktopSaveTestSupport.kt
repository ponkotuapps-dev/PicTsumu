package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.SaveJobRequest

/** ジョブ境界のテストでは GUI ピッカーを介さず明示した保存先を使用する。 */
internal fun DesktopController.saveTestOutput(directory: String) {
    saveControllerJvm.save(
        SaveJobRequest(uiState.table.detached(), picTsumuController.preferences.layoutOptions(), directory),
    )
}

/** 実際に親が所有するプラットフォーム別 Controller を試験する。 */
internal val DesktopController.saveControllerJvm: SaveControllerJvm
    get() = picTsumuController.saveController as SaveControllerJvm

internal val DesktopController.tableControllerJvm: TableControllerJvm
    get() = picTsumuController.tableController as TableControllerJvm
