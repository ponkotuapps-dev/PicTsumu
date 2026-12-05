package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.loading
import dev.ponkotuapps.picTsumu.common.resources.oss_empty
import dev.ponkotuapps.picTsumu.common.resources.oss_load_failed
import dev.ponkotuapps.picTsumu.common.resources.oss_no_license
import dev.ponkotuapps.picTsumu.common.resources.oss_title
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDispatcherProvider
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.stringResource

private val ossInfoLog = LogTag("OssInfoDialog")

private const val DIALOG_WIDTH_FRACTION = 0.94f
private const val DIALOG_HEIGHT_FRACTION = 0.88f

@Serializable
internal data class OssCatalog(val dependencies: List<OssDependency>)

@Serializable
internal data class OssDependency(
    val title: String,
    val version: String,
    val name: String? = null,
    val description: String? = null,
    val url: String? = null,
    val licenses: List<OssLicense> = emptyList(),
)

@Serializable
internal data class OssLicense(val name: String? = null, val url: String? = null)

private val ossJson = Json { ignoreUnknownKeys = true }

internal fun parseOssCatalog(json: String): List<OssDependency> =
    ossJson.decodeFromString<OssCatalog>(json).dependencies

@Composable
internal fun OssInfoDialog(
    load: suspend () -> List<String>,
    onDismiss: () -> Unit,
) {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val uriHandler = LocalUriHandler.current
    var dependencies by remember { mutableStateOf<List<OssDependency>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(ioDispatcher) {
        try {
            dependencies = withContext(ioDispatcher) {
                load().flatMap(::parseOssCatalog)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
            // The platform-supplied catalogue loader can fail; show the existing error state.
            ossInfoLog.e(ex, "Could not load OSS catalogue")
            failed = true
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val appColors = appColors()
        Surface(
            Modifier.fillMaxWidth(DIALOG_WIDTH_FRACTION).widthIn(max = 720.dp).fillMaxHeight(DIALOG_HEIGHT_FRACTION),
            shape = MaterialTheme.shapes.extraLarge,
            color = appColors.bgDialog,
            contentColor = appColors.fgMain,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(stringResource(Res.string.oss_title), style = MaterialTheme.typography.headlineSmall)
                val current = dependencies
                when {
                    failed -> Text(stringResource(Res.string.oss_load_failed), modifier = Modifier.weight(1f))
                    current == null -> Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator()
                        Text(stringResource(Res.string.loading))
                    }

                    else -> {
                        if (current.isEmpty()) {
                            Text(stringResource(Res.string.oss_empty), modifier = Modifier.weight(1f))
                        } else {
                            val listState = rememberLazyListState()
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.weight(1f).fillMaxWidth().mouseDragScroll(listState),
                            ) {
                                items(current) { item ->
                                    OssInfoEntry(item, uriHandler::openUri)
                                    HorizontalDivider()
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) }
                }
            }
        }
    }
}

/** マウス左ボタンのドラッグを一覧の縦スクロールへ変換する。通常クリックとタッチ操作は維持する。 */
private fun Modifier.mouseDragScroll(state: LazyListState): Modifier = pointerInput(state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
        val started = awaitVerticalTouchSlopOrCancellation(down.id) { change, beyond ->
            state.dispatchRawDelta(-beyond)
            change.consume()
        }
        if (started != null) {
            verticalDrag(started.id) { change ->
                state.dispatchRawDelta(-change.positionChange().y)
                change.consume()
            }
        }
    }
}

@Composable
private fun OssInfoEntry(item: OssDependency, onOpenUri: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(item.title, style = MaterialTheme.typography.titleMedium)
        Text(
            listOfNotNull(item.name?.takeIf { it.isNotBlank() }, item.version).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
        )
        item.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        item.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { url ->
            TextButton(onClick = { runCatching { onOpenUri(url) } }) { Text(url) }
        }
        if (item.licenses.isEmpty()) {
            Text(
                stringResource(Res.string.oss_no_license),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item.licenses.forEach { license ->
            val name = license.name?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.oss_no_license)
            val url = license.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            if (url == null) {
                Text(name, style = MaterialTheme.typography.bodyMedium)
            } else {
                TextButton(onClick = { runCatching { onOpenUri(url) } }) { Text(name) }
            }
        }
    }
}

internal suspend fun ContentRegistry.showOssInfo(load: suspend () -> List<String>): Unit =
    await { finish -> OssInfoDialog(load, onDismiss = { finish(Unit) }) }
