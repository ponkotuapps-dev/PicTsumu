package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.SaveController
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.output_layout
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.dialog.editOutputLayout
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SaveToolbar(
    editorState: State<EditorSnapshot>,
    preferences: AppPref,
    saveController: SaveController,
    emptyRow: Long,
    emptyColumn: Long,
    canSave: Boolean,
    onSave: () -> Unit,
) {
    val editorSnapshot by editorState
    val output = editorSnapshot.table.output
    val registry = dialogRegistry(!editorSnapshot.isBusy)
    val dialogScope = dialogScope()
    val appColors = appColors()
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(appColors.bgToolbarNormal)
            .heightIn(min = 48.dp)
            .testTag("save-toolbar")
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(
            space = 8.dp,
            alignment = Alignment.CenterHorizontally,
        ),
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = {
                dialogScope.launch {
                    registry.editOutputLayout(
                        output,
                        !editorSnapshot.isBusy,
                        preferences.emptyColumnWidth.value,
                        preferences.emptyRowHeight.value,
                    )?.let { (updated, width, height) ->
                        if (width != emptyColumn || height != emptyRow) {
                            preferences.setEmptyCellMinimums(
                                width,
                                height,
                            )
                        }
                        if (updated != output) saveController.onOutputSettingsChange(updated)
                    }
                }
            },
            enabled = !editorSnapshot.isBusy,
            colors = ButtonDefaults.textButtonColors(
                contentColor = appColors.fgMain,
                disabledContentColor = appColors.fgMain.copy(alpha = 0.38f),
            ),
        ) {
            Text(stringResource(Res.string.output_layout))
        }
        Button(
            onClick = onSave,
            modifier = Modifier.testTag("save-output"),
            enabled = canSave,
        ) { Text(stringResource(Res.string.save)) }
    }
}
