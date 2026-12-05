package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.loading
import dev.ponkotuapps.picTsumu.common.resources.project_load_failed
import org.jetbrains.compose.resources.stringResource

@Composable
fun ProjectLoadStatus(failed: Boolean) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Text(
            when {
                failed -> stringResource(Res.string.project_load_failed)
                else -> stringResource(Res.string.loading)
            },
        )
    }
}
