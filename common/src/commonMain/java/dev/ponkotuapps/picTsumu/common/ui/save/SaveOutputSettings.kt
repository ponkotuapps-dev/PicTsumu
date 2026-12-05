package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.desktop_output_folder
import dev.ponkotuapps.picTsumu.common.resources.output_folder_not_selected
import dev.ponkotuapps.picTsumu.common.resources.pref_output_format
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

@Composable
internal fun SaveOutputSettings(
    state: PicTsumuUiState,
    editorSnapshot: EditorSnapshot,
    callbacks: SaveScreenCallbacks,
    nameResult: Result<String>,
    canEditOutputName: Boolean,
    desktopOutputDirectory: String?,
    showDesktopOutputFolder: Boolean,
    showAndroidOutputFolder: Boolean,
) {
    val output = editorSnapshot.table.output
    val canEditOutputMetadata = editorSnapshot.canEditOutputMetadata
    if (showAndroidOutputFolder) {
        OutputFolderField(
            folder = editorSnapshot.outputFolder,
            enabled = canEditOutputName && canEditOutputMetadata,
            onChange = callbacks.onOutputFolderChange,
        )
        Spacer(Modifier.height(12.dp))
    }
    if (showDesktopOutputFolder) {
        PreferencePanel {
            PreferenceAction(
                title = stringResource(Res.string.desktop_output_folder),
                subtitle = desktopOutputDirectory ?: stringResource(Res.string.output_folder_not_selected),
                enabled = canEditOutputMetadata,
                onClick = callbacks.onChooseDesktopOutputDirectory,
            )
        }
        Spacer(Modifier.height(12.dp))
    }
    FileNameField(
        name = editorSnapshot.outputName,
        result = nameResult,
        enabled = canEditOutputName && canEditOutputMetadata,
        validate = { draft ->
            runCatching {
                val suffix = when (output.format) {
                    ProjectTable.OutputFormat.PNG -> ".png"
                    ProjectTable.OutputFormat.JPEG -> ".jpg"
                    ProjectTable.OutputFormat.WEBP -> ".webp"
                }
                OutputName.candidate(
                    draft,
                    Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()),
                    suffix,
                ) { false }
            }
        },
        onChange = callbacks.onOutputNameChange,
    )
    Spacer(Modifier.height(12.dp))
    PreferencePanel {
        PreferenceSpinner(
            value = output.format,
            items = ProjectTable.OutputFormat.entries,
            onValueChange = { callbacks.onOutputSettingsChange(output.copy(format = it)) },
            title = stringResource(Res.string.pref_output_format),
            enabled = (canEditOutputMetadata),
            itemTextProvider = { it.name },
        )
    }
    OutputQualityField(
        output = output,
        enabled = canEditOutputMetadata,
        onConfirm = { format, value ->
            // 確定時点の設定を基に更新し、他の項目を上書きしない。
            val current = state.table.output
            if (current.format == format && state.snapshot.value.canEditOutputMetadata) {
                val updated = when (format) {
                    ProjectTable.OutputFormat.JPEG -> current.copy(jpegQuality = value)
                    ProjectTable.OutputFormat.WEBP -> current.copy(webpQuality = value)
                    ProjectTable.OutputFormat.PNG -> current.copy(pngCompressionLevel = value)
                }
                if (updated != current) callbacks.onOutputSettingsChange(updated)
            }
        },
    )
}
