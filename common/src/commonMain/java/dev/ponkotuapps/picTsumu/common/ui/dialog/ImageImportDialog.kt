package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.isPostProcessing
import org.jetbrains.compose.resources.stringResource

@Composable
fun ImageImportDialog(
    bytes: Long,
    onCancel: (() -> Unit)?,
    generatingThumbnail: Boolean = false,
    thumbnailProgress: Pair<Long, Long>? = null,
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(Res.string.importing_image)) },
        text = {
            Column {
                if (generatingThumbnail) {
                    Text(stringResource(Res.string.import_generating_thumbnail))
                    if (thumbnailProgress != null) {
                        Text(
                            if (isPostProcessing(
                                    thumbnailProgress.first,
                                    thumbnailProgress.second,
                                )
                            ) stringResource(Res.string.processing_postprocess) else stringResource(
                                Res.string.import_thumbnail_rows,
                                thumbnailProgress.first.toString(),
                                thumbnailProgress.second.toString(),
                            ),
                        )
                    }
                } else {
                    Text(stringResource(Res.string.import_copied_bytes, bytes.toString()))
                }
                Spacer(Modifier.height(8.dp))
                if (generatingThumbnail && thumbnailProgress != null && thumbnailProgress.second > 0 && !isPostProcessing(
                        thumbnailProgress.first,
                        thumbnailProgress.second,
                    )
                ) {
                    LinearProgressIndicator(
                        progress = { thumbnailProgress.first.toFloat() / thumbnailProgress.second.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (onCancel == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(Res.string.import_cancelling))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCancel?.invoke() },
                enabled = onCancel != null,
            ) { Text(stringResource(Res.string.cancel)) }
        },
    )
}
