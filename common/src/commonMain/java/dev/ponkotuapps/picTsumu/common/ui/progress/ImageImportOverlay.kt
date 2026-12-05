package dev.ponkotuapps.picTsumu.common.ui.progress

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.import_cancelling
import dev.ponkotuapps.picTsumu.common.resources.import_copied_bytes
import dev.ponkotuapps.picTsumu.common.resources.import_generating_thumbnail
import dev.ponkotuapps.picTsumu.common.resources.import_thumbnail_rows
import dev.ponkotuapps.picTsumu.common.resources.importing_image
import dev.ponkotuapps.picTsumu.common.resources.processing_postprocess
import dev.ponkotuapps.picTsumu.common.ui.isPostProcessing
import org.jetbrains.compose.resources.stringResource

@Composable
fun ImageImportOverlay(
    bytes: Long?,
    onCancel: () -> Unit,
    generatingThumbnail: Boolean = false,
    thumbnailProgress: Pair<Long, Long>? = null,
    cancelEnabled: Boolean = true,
    visible: Boolean = true,
) {
    if (!visible) return
    WindowProgressOverlay(
        title = stringResource(Res.string.importing_image),
        onCancel = onCancel,
        showCancel = bytes != null,
        cancelEnabled = cancelEnabled,
    ) {
        if (generatingThumbnail) {
            Text(stringResource(Res.string.import_generating_thumbnail))
            if (thumbnailProgress != null) {
                Text(
                    if (isPostProcessing(thumbnailProgress.first, thumbnailProgress.second)) {
                        stringResource(Res.string.processing_postprocess)
                    } else {
                        stringResource(
                            Res.string.import_thumbnail_rows,
                            thumbnailProgress.first.toString(),
                            thumbnailProgress.second.toString()
                        )
                    },
                )
            }
        } else if (bytes != null) {
            Text(stringResource(Res.string.import_copied_bytes, bytes.toString()))
        }
        if (generatingThumbnail && thumbnailProgress != null && thumbnailProgress.second > 0 &&
            !isPostProcessing(thumbnailProgress.first, thumbnailProgress.second)
        ) {
            LinearProgressIndicator(
                progress = {
                    (thumbnailProgress.first.toFloat() / thumbnailProgress.second.toFloat()).coerceIn(
                        0f,
                        1f
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (bytes != null && !cancelEnabled) Text(stringResource(Res.string.import_cancelling))
    }
}
