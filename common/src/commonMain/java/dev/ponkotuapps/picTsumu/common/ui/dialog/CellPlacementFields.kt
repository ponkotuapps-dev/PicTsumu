package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
internal fun ResizePermissionField(
    title: StringResource,
    value: Boolean,
    onValueChange: (Boolean) -> Unit,
    enabled: Boolean,
) {
    val label = stringResource(title)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(value, onValueChange, Modifier.semantics { contentDescription = label }, enabled = enabled)
    }
}

@Composable
internal fun RatioField(
    title: StringResource,
    start: StringResource,
    end: StringResource,
    value: Int,
    onValueChange: (Int) -> Unit,
    enabled: Boolean,
) {
    val label = stringResource(title)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(start), Modifier.weight(1f))
            Text("${10 - value} : $value")
            Text(stringResource(end), Modifier.weight(1f), textAlign = TextAlign.End)
        }
        Slider(
            modifier = Modifier.semantics { contentDescription = label },
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            enabled = enabled,
            valueRange = 0f..10f,
            steps = 9,
        )
    }
}
