package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.Composable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.processing_postprocess
import dev.ponkotuapps.picTsumu.common.resources.processing_progress
import org.jetbrains.compose.resources.stringResource

/** 行処理後のエンコード・出力確定中を表す。処理成功は別の結果で通知される。 */
fun isPostProcessing(row: Long, total: Long): Boolean = total > 0 && row == total

@Composable
internal fun renderProgressText(progress: Pair<Long, Long>): String = when {
    isPostProcessing(progress.first, progress.second) ->
        stringResource(Res.string.processing_postprocess)

    else -> stringResource(
        Res.string.processing_progress,
        progress.first.toString(),
        progress.second.toString(),
    )
}
