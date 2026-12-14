package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cell_settings_failed
import dev.ponkotuapps.picTsumu.common.resources.dialog_operation_failed
import dev.ponkotuapps.picTsumu.common.resources.grid_edit_failed
import dev.ponkotuapps.picTsumu.common.resources.image_load_failed
import dev.ponkotuapps.picTsumu.common.resources.image_picker_failed
import dev.ponkotuapps.picTsumu.common.resources.image_remove_failed
import dev.ponkotuapps.picTsumu.common.resources.merge_failed
import dev.ponkotuapps.picTsumu.common.resources.move_failed
import dev.ponkotuapps.picTsumu.common.resources.reset_failed
import dev.ponkotuapps.picTsumu.common.resources.save_failed
import dev.ponkotuapps.picTsumu.common.resources.save_name_failed
import dev.ponkotuapps.picTsumu.common.resources.shared_image_busy
import dev.ponkotuapps.picTsumu.common.resources.shared_image_invalid
import dev.ponkotuapps.picTsumu.common.resources.swap_failed
import org.jetbrains.compose.resources.StringResource

/** 画面の再生成後も表示し続ける操作エラー。 */
enum class OperationError {
    SAVE_NAME,
    SAVE_SETTINGS,
    PICKER,
    LOAD,
    REMOVE,
    MOVE,
    SWAP,
    MERGE,
    RESET,
    CELL_SETTINGS,
    GRID_EDIT,
    SHARE_INVALID,
    SHARE_BUSY,
    DIALOG,
}

/** 操作エラーに対応する翻訳済みメッセージのリソースID。 */
val OperationError.textId: StringResource
    get() = when (this) {
        OperationError.SAVE_NAME -> Res.string.save_name_failed
        OperationError.SAVE_SETTINGS -> Res.string.save_failed
        OperationError.PICKER -> Res.string.image_picker_failed
        OperationError.LOAD -> Res.string.image_load_failed
        OperationError.REMOVE -> Res.string.image_remove_failed
        OperationError.MOVE -> Res.string.move_failed
        OperationError.SWAP -> Res.string.swap_failed
        OperationError.MERGE -> Res.string.merge_failed
        OperationError.RESET -> Res.string.reset_failed
        OperationError.CELL_SETTINGS -> Res.string.cell_settings_failed
        OperationError.GRID_EDIT -> Res.string.grid_edit_failed
        OperationError.SHARE_INVALID -> Res.string.shared_image_invalid
        OperationError.SHARE_BUSY -> Res.string.shared_image_busy
        OperationError.DIALOG -> Res.string.dialog_operation_failed
    }
