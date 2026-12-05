package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.TableController
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.processing
import dev.ponkotuapps.picTsumu.common.resources.stop
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import dev.ponkotuapps.picTsumu.common.ui.renderProgressText
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TableBusyOverlay(
    progress: Pair<Long, Long>?,
    onCancel: () -> Unit,
    showCancel: Boolean,
) {
    Box(
        Modifier.fillMaxSize().background(appColors().bgMain.copy(alpha = 0.72f))
            .testTag("table-busy-overlay").pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator()
            Text(if (progress != null) renderProgressText(progress) else stringResource(Res.string.processing))
            if (showCancel) TextButton(onClick = onCancel) { Text(stringResource(Res.string.stop)) }
        }
    }
}

@Composable
internal fun TableScreen(
    tableController: TableController,
    windowProgressKind: WindowProgressKind?,
) {
    val state = tableController.picTsumuController.uiState
    val interactionState by tableController.picTsumuController.interactionState.collectAsState()
    val canChooseImage = interactionState.canChooseImage && windowProgressKind == null
    val sharedImagePending = interactionState.sharedImagePending
    val editorState = state.snapshot.collectAsState()
    val dragControl by state.dragControl.collectAsState()
    val actions = rememberTableActions(editorState, tableController, sharedImagePending)
    Column(modifier = Modifier.fillMaxSize()) {
        TableToolbar(
            state = state,
            editorState = editorState,
            actions = actions,
            tableController = tableController,
            canChooseImage = canChooseImage,
        )
        TableViewport(
            state = state,
            editorState = editorState,
            actions = actions,
            tableController = tableController,
            canChooseImage = canChooseImage,
            sharedImagePending = sharedImagePending,
            dragControl = dragControl,
            modifier = Modifier.weight(1f),
        )
    }
}
