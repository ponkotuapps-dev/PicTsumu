package dev.ponkotuapps.picTsumu.common.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun stringResourceState(resource: StringResource): State<String> =
    rememberUpdatedState(stringResource(resource))
