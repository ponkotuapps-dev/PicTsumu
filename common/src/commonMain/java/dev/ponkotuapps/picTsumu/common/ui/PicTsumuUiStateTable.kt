package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder

/** 読込み完了かつビジーでないことを検査する。 */
internal fun EditorSnapshot.checkEditable() {
    check(loadStatus == LoadStatus.READY && !isBusy) { "editing is unavailable while loading or busy" }
}

/** ビジーでない場合に表を検証・複製し、選択と保存先の下書きを更新する。 */
fun PicTsumuUiState.replaceTable(value: ProjectTable) {
    val validated = value.detached().also { it.validate() }
    updateEditorSnapshot {
        it.checkEditable()
        it.copy(
            table = validated,
            selecting = false,
            selectedCells = emptySet(),
            outputName = validated.output.nameTemplate,
            outputFolder = validated.output.androidRelativeFolder,
        )
    }
}

/** Apply a completed operation without opening an editing window before it finishes. */
fun PicTsumuUiState.replaceTableWhileBusy(value: ProjectTable, expected: BusyReason) {
    require(expected != BusyReason.IDLE)
    val validated = value.detached().also { it.validate() }
    updateEditorSnapshot { state ->
        check(state.loadStatus == LoadStatus.READY && state.busyReason == expected)
        val output = validated.output.copy(
            nameTemplate = state.outputName.ifEmpty { validated.output.nameTemplate },
            androidRelativeFolder = if (validAndroidOutputFolder(
                    state.outputFolder
                )
            ) {
                state.outputFolder
            } else {
                validated.output.androidRelativeFolder
            },
        ).also { it.validate() }
        state.copy(table = validated.copy(output = output), selecting = false, selectedCells = emptySet())
    }
}
