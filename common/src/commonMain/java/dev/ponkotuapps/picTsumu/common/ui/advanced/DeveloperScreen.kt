package dev.ponkotuapps.picTsumu.common.ui.advanced

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_description
import dev.ponkotuapps.picTsumu.common.resources.archive_export
import dev.ponkotuapps.picTsumu.common.resources.archive_import
import dev.ponkotuapps.picTsumu.common.resources.developer
import dev.ponkotuapps.picTsumu.common.ui.dragVerticalScroll
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DeveloperScreen(enabled: Boolean, onExport: (() -> Unit)?, onImport: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().dragVerticalScroll().testTag("advanced-scroll").padding(16.dp)) {
        Text(stringResource(Res.string.developer), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(Res.string.archive_description), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onExport?.invoke() }, enabled = enabled && onExport != null) {
            Text(stringResource(Res.string.archive_export))
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { onImport?.invoke() }, enabled = enabled && onImport != null) {
            Text(stringResource(Res.string.archive_import))
        }
    }
}
