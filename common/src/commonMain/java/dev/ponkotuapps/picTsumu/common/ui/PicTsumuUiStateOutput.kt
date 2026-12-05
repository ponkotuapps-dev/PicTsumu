package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.model.MAX_OUTPUT_FOLDER_LENGTH
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder

/** ファイル名の下書きを変更する。空文字は保持するが確定表には反映しない。 */
fun PicTsumuUiState.updateOutputName(value: String) {
    require(value.length <= ProjectTable.MAX_NAME_TEMPLATE_LENGTH && '\u0000' !in value)
    updateEditorSnapshot {
        check(it.canEditOutputMetadata) { "output name is unavailable" }
        val table = if (value.isNotEmpty()) {
            val output = it.table.output.copy(nameTemplate = value).also { output -> output.validate() }
            it.table.copy(output = output)
        } else {
            it.table
        }
        it.copy(outputName = value, table = table)
    }
}

/** 保存先の下書きを変更し、有効な場合だけ確定表にも反映する。 */
fun PicTsumuUiState.updateOutputFolder(value: String) {
    require(value.length <= MAX_OUTPUT_FOLDER_LENGTH && '\u0000' !in value)
    updateEditorSnapshot {
        check(it.canEditOutputMetadata) { "output folder is unavailable" }
        it.copy(
            outputFolder = value,
            table = if (validAndroidOutputFolder(value)) {
                it.table.copy(
                    output = it.table.output.copy(
                        androidRelativeFolder = value,
                    ),
                )
            } else {
                it.table
            },
        )
    }
}

/** 検証済みの出力設定を確定表に反映する。 */
fun PicTsumuUiState.updateOutputSettings(value: ProjectTable.OutputSettings) {
    value.validate()
    updateEditorSnapshot {
        check(it.canChangeOutputSettings(value)) { "output settings are unavailable" }
        it.copy(table = it.table.copy(output = value))
    }
}
