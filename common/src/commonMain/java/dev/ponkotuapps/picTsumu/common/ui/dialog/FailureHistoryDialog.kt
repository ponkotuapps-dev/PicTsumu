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
import dev.ponkotuapps.picTsumu.common.resources.*
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

@Composable
internal fun FailureHistoryDialog(
    database: FailureDatabase?,
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    if (!visible || database == null) return
    val scope = rememberCoroutineScope()
    var entries by remember(database) { mutableStateOf<List<SaveFailure>?>(null) }
    var error by remember(database) { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<SaveFailure?>(null) }
    suspend fun refresh() {
        runCatching { database.failures().list() }.fold({ entries = it; error = null }, { error = it.message ?: it.toString() })
    }
    LaunchedEffect(database) { refresh() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.failure_history)) },
        text = {
            when {
                error != null -> Text(stringResource(Res.string.failure_history_error, error.orEmpty()))
                entries == null -> Text(stringResource(Res.string.loading))
                entries!!.isEmpty() -> Text(stringResource(Res.string.failure_history_empty))
                else -> LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                    items(entries!!, key = { it.id }) { failure ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            val timestamp = runCatching { Instant.fromEpochMilliseconds(failure.timestampMillis).toLocalDateTime(TimeZone.currentSystemDefault()).toString().replace('T', ' ') }.getOrElse { failure.timestampMillis.toString() }
                            TextButton(onClick = { detail = failure }, modifier = Modifier.weight(1f)) { Text(timestamp) }
                            TextButton(onClick = { scope.launch { runCatching { database.failures().delete(failure.id); refresh() }.onFailure { error = it.message ?: it.toString() } } }) { Text(stringResource(Res.string.remove)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
    detail?.let { failure ->
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(stringResource(Res.string.failure_detail)) },
            text = { Column(modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) { SelectionContainer { Text(failure.errorDetail) } } },
            confirmButton = { TextButton(onClick = { detail = null }) { Text(stringResource(Res.string.close)) } },
        )
    }
}
