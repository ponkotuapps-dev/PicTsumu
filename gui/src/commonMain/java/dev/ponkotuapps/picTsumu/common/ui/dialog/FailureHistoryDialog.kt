package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.SaveFailure
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.failure_detail
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.failure_history_empty
import dev.ponkotuapps.picTsumu.common.resources.failure_history_error
import dev.ponkotuapps.picTsumu.common.resources.loading
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@Composable
internal fun FailureHistoryDialog(
    database: FailureDatabase,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var entries by remember(database) { mutableStateOf<List<SaveFailure>?>(null) }
    var error by remember(database) { mutableStateOf<String?>(null) }
    val registry = dialogRegistry()
    val dialogScope = dialogScope()
    suspend fun refresh() {
        runCatching { database.failures().list() }.fold({
            entries = it
            error = null
        }, { error = it.message ?: it.toString() })
    }
    LaunchedEffect(database) { refresh() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.failure_history)) },
        text = {
            val displayedEntries = entries
            when {
                error != null -> Text(stringResource(Res.string.failure_history_error, error.orEmpty()))
                displayedEntries == null -> Text(stringResource(Res.string.loading))
                displayedEntries.isEmpty() -> Text(stringResource(Res.string.failure_history_empty))
                else -> LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                    items(displayedEntries, key = { it.id }) { failure ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            val timestamp = runCatching {
                                Instant.fromEpochMilliseconds(
                                    failure.timestampMillis
                                ).toLocalDateTime(TimeZone.currentSystemDefault()).toString().replace('T', ' ')
                            }.getOrElse { failure.timestampMillis.toString() }
                            TextButton(onClick = {
                                dialogScope.launch {
                                    registry.dialogOk(
                                        title = { Text(stringResource(Res.string.failure_detail)) },
                                        text = {
                                            Column(
                                                modifier = Modifier.heightIn(
                                                    max = 400.dp
                                                ).verticalScroll(rememberScrollState())
                                            ) {
                                                SelectionContainer { Text(failure.errorDetail) }
                                            }
                                        },
                                        confirm = { onClick ->
                                            TextButton(
                                                onClick = onClick
                                            ) { Text(stringResource(Res.string.close)) }
                                        },
                                    )
                                }
                            }, modifier = Modifier.weight(1f)) { Text(timestamp) }
                            TextButton(onClick = {
                                scope.launch {
                                    runCatching {
                                        database.failures().delete(failure.id)
                                        refresh()
                                    }.onFailure { error = it.message ?: it.toString() }
                                }
                            }) { Text(stringResource(Res.string.remove)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
}

internal suspend fun ContentRegistry.showFailureHistory(database: FailureDatabase): Unit =
    await { finish -> FailureHistoryDialog(database, onDismiss = { finish(Unit) }) }
