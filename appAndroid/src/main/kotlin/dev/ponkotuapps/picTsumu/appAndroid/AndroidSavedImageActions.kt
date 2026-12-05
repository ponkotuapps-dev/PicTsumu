package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.runtime.Composable
import androidx.core.net.toUri
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image_failed
import dev.ponkotuapps.picTsumu.common.resources.share_saved_image
import dev.ponkotuapps.picTsumu.common.resources.share_saved_image_failed
import dev.ponkotuapps.picTsumu.common.ui.SavedOutput
import dev.ponkotuapps.picTsumu.common.ui.dialog.FullWidthTextButton
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AndroidSavedImageActions(
    output: SavedOutput,
    launch: (PublishedImage, Boolean, String) -> Unit,
) {
    val published = PublishedImage(output.location.toUri(), output.displayName, output.relativePath)
    val openFailed = stringResource(Res.string.open_saved_image_failed, "")
    val shareFailed = stringResource(Res.string.share_saved_image_failed, "")
    FullWidthTextButton(stringResource(Res.string.open_saved_image)) {
        launch(published, false, openFailed)
    }
    FullWidthTextButton(stringResource(Res.string.share_saved_image)) {
        launch(published, true, shareFailed)
    }
}
