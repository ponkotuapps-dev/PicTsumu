package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.destination_available
import dev.ponkotuapps.picTsumu.common.resources.destination_checking
import dev.ponkotuapps.picTsumu.common.resources.destination_full
import dev.ponkotuapps.picTsumu.common.resources.destination_invalid
import dev.ponkotuapps.picTsumu.common.resources.destination_unknown
import dev.ponkotuapps.picTsumu.common.resources.output_dimensions
import dev.ponkotuapps.picTsumu.common.resources.output_dimensions_invalid
import dev.ponkotuapps.picTsumu.common.resources.output_dimensions_pending
import dev.ponkotuapps.picTsumu.common.resources.source_check_failed
import dev.ponkotuapps.picTsumu.common.resources.source_check_pending
import dev.ponkotuapps.picTsumu.common.resources.workspace_available
import dev.ponkotuapps.picTsumu.common.resources.workspace_checking
import dev.ponkotuapps.picTsumu.common.resources.workspace_full
import dev.ponkotuapps.picTsumu.common.resources.workspace_unknown
import dev.ponkotuapps.picTsumu.common.ui.formatStorageSpace
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SaveOutputInformation(
    hasImages: Boolean,
    inspection: SaveInspection,
    destinationDirectory: String?,
) {
    val appColors = appColors()
    val dimensions = inspection.dimensions
    if (hasImages) {
        if (inspection.sourceReadable == null) Text(stringResource(Res.string.source_check_pending))
        if (inspection.sourceReadable == false) {
            Text(
                stringResource(Res.string.source_check_failed),
                color = appColors.fgError,
            )
        }
        when {
            dimensions == null -> Text(stringResource(Res.string.output_dimensions_pending))
            dimensions.isFailure -> Text(
                stringResource(
                    Res.string.output_dimensions_invalid,
                    dimensions.exceptionOrNull()?.message.orEmpty(),
                ),
                color = appColors.fgError,
            )

            else -> dimensions.getOrNull()?.let { (width, height) ->
                Text(
                    stringResource(
                        Res.string.output_dimensions,
                        width.toString(),
                        height.toString(),
                        (width.toLong() * height).toString(),
                    ),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    val space = inspection.workSpace
    when {
        space == null -> Text(stringResource(Res.string.workspace_checking))
        space.isFailure -> Text(stringResource(Res.string.workspace_unknown))
        else -> space.getOrNull()?.let { bytes ->
            val amount = formatStorageSpace(bytes)
            Text(stringResource(Res.string.workspace_available, amount))
            if (bytes == 0L) {
                Text(
                    stringResource(Res.string.workspace_full),
                    color = appColors.fgError,
                )
            }
        }
    }
    if (destinationDirectory != null) {
        DestinationSpaceIndicator(inspection.destinationSpace)
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun DestinationSpaceIndicator(space: Result<Long>?) {
    val appColors = appColors()
    when {
        space == null -> Text(stringResource(Res.string.destination_checking))
        space.exceptionOrNull() is IllegalArgumentException -> Text(
            stringResource(Res.string.destination_invalid),
            color = appColors.fgError,
        )

        space.isFailure -> Text(stringResource(Res.string.destination_unknown))
        else -> space.getOrNull()?.let { bytes ->
            Text(
                stringResource(
                    Res.string.destination_available,
                    formatStorageSpace(bytes),
                ),
            )
            if (bytes == 0L) {
                Text(
                    stringResource(Res.string.destination_full),
                    color = appColors.fgError,
                )
            }
        }
    }
}
