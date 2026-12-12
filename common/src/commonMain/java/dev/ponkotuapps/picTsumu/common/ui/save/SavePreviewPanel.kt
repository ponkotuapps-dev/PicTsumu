package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.SaveController
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.preview_failed
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.renderProgressText
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SavePreviewPanel(
    requested: Boolean,
    previewLoading: Boolean,
    previewError: String?,
    previewImage: ImageBitmap?,
    previewProgress: Pair<Long, Long>?,
    previewHeight: Dp,
    onImageTap: (Offset) -> Unit,
) {
    val appColors = appColors()
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 16.dp)
            .height(previewHeight)
            .border(1.dp, appColors.fgBorder),
        contentAlignment = Alignment.Center,
    ) {
        when {
            !requested || previewLoading -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator()
                previewProgress?.let { Text(renderProgressText(it)) }
            }

            previewError != null -> Text(
                stringResource(Res.string.preview_failed, previewError),
                modifier = Modifier.padding(16.dp),
                color = appColors.fgError,
            )

            previewImage != null -> PreviewViewport(previewImage, onImageTap)
        }
    }
    Spacer(Modifier.height(12.dp))
}

/** Request the preview for this layout only, waiting for the editor to become available. */
@Composable
internal fun RequestSavePreview(
    state: PicTsumuUiState,
    previewKey: PreviewRequestKey,
    options: LayoutOptions,
    maxPixels: Long,
    saveController: SaveController,
) {
    val currentPreview by rememberUpdatedState(saveController::onPreview)
    LaunchedEffect(previewKey) {
        if (previewKey.layout.cells.isNotEmpty() && previewKey.width > 0 && previewKey.height > 0) {
            val current = state.snapshot.first { !it.isBusy }
            if (PreviewRequestKey.create(
                    current.table,
                    previewKey.width,
                    previewKey.height,
                    options,
                    maxPixels,
                ) == previewKey &&
                !(
                    current.previewRequestKey == previewKey && current.previewImage != null && current.previewError ==
                        null
                    )
            ) {
                currentPreview(previewKey.width, previewKey.height)
            }
        }
    }
}
