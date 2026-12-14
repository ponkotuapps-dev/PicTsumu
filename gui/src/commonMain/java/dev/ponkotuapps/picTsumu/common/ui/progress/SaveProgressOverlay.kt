package dev.ponkotuapps.picTsumu.common.ui.progress

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.process_log
import dev.ponkotuapps.picTsumu.common.resources.saving_image
import dev.ponkotuapps.picTsumu.common.ui.isPostProcessing
import dev.ponkotuapps.picTsumu.common.ui.renderProgressText
import org.jetbrains.compose.resources.stringResource

/** 画像保存中の進捗、後処理、ログ、中止操作を表示する。 */
@Composable
internal fun SaveProgressOverlay(
    visible: Boolean,
    progress: Pair<Long, Long>?,
    processLog: String?,
    onCancel: () -> Unit,
    showCancel: Boolean,
    cancelEnabled: Boolean,
) {
    if (!visible) return
    val logScroll = rememberScrollState()
    LaunchedEffect(processLog) { logScroll.scrollTo(logScroll.maxValue) }
    WindowProgressOverlay(
        title = stringResource(Res.string.saving_image),
        onCancel = onCancel,
        showCancel = showCancel,
        cancelEnabled = cancelEnabled,
    ) {
        if (progress != null && progress.second > 0) {
            Text(renderProgressText(progress))
            if (isPostProcessing(progress.first, progress.second)) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(
                    progress = { (progress.first.toFloat() / progress.second.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            CircularProgressIndicator()
        }
        if (!processLog.isNullOrBlank()) {
            Text(stringResource(Res.string.process_log), style = MaterialTheme.typography.titleSmall)
            Text(
                processLog,
                Modifier.fillMaxWidth().heightIn(max = 160.dp).verticalScroll(logScroll),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
