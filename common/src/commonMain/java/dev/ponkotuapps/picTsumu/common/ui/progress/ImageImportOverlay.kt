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
import dev.ponkotuapps.picTsumu.common.resources.import_images_completed
import dev.ponkotuapps.picTsumu.common.resources.import_thumbnail_rows
import dev.ponkotuapps.picTsumu.common.resources.importing_image
import dev.ponkotuapps.picTsumu.common.resources.processing_postprocess
import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import dev.ponkotuapps.picTsumu.common.ui.isPostProcessing
import org.jetbrains.compose.resources.stringResource

@Composable
fun ImageImportOverlay(
    progress: ImageImportProgress,
    onCancel: () -> Unit,
    visible: Boolean = true,
) {
    if (!visible) return
    val bytes = progress.copiedBytes
    val generatingThumbnail = progress.generatingThumbnail
    val thumbnailProgress = progress.thumbnailProgress
    WindowProgressOverlay(
        title = stringResource(Res.string.importing_image),
        onCancel = onCancel,
        showCancel = bytes != null,
        cancelEnabled = progress.cancelEnabled,
    ) {
        if (progress.totalImages > 1) {
            BatchImageImportProgress(progress)
        } else {
            SingleImageImportProgress(bytes, generatingThumbnail, thumbnailProgress)
        }
        if (bytes != null && !progress.cancelEnabled) Text(stringResource(Res.string.import_cancelling))
    }
}

@Composable
private fun BatchImageImportProgress(progress: ImageImportProgress) {
    Text(
        stringResource(
            Res.string.import_images_completed,
            progress.completedImages.toString(),
            progress.totalImages.toString(),
        ),
    )
    progress.copiedBytes?.let { Text(stringResource(Res.string.import_copied_bytes, it.toString())) }
    if (progress.completedImages == progress.totalImages) {
        Text(stringResource(Res.string.processing_postprocess))
    }
    LinearProgressIndicator(
        progress = { (progress.completedImages.toFloat() / progress.totalImages).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SingleImageImportProgress(
    bytes: Long?,
    generatingThumbnail: Boolean,
    thumbnailProgress: Pair<Long, Long>?,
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
}
