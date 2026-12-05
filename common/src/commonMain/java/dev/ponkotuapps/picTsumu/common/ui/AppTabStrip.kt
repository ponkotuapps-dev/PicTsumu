package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.developer
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.settings
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.ui.icon.DownloadIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.GridOnIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.QuestionMarkIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.SettingsIcon
import org.jetbrains.compose.resources.stringResource

private const val MIN_TAB_WIDTH_DP = 48

/** Show the four application tabs, scrolling only when there is insufficient horizontal space. */
@Composable
internal fun AppTabStrip(
    selectedScreen: Screen,
    appWidth: Dp,
    enabled: Boolean,
    onSelect: (Screen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val screens = listOf(
        Triple(Screen.Table, Res.string.table, GridOnIcon),
        Triple(Screen.Save, Res.string.save, DownloadIcon),
        Triple(Screen.Settings, Res.string.settings, SettingsIcon),
        Triple(Screen.Developer, Res.string.developer, QuestionMarkIcon),
    )

    Box(
        modifier
            .widthIn(max = 500.dp)
            .fillMaxWidth()
            .testTag("navigation-tabs"),
    ) {
        val selected = screens.indexOfFirst { it.first == selectedScreen }
        val minWidth = (MIN_TAB_WIDTH_DP * screens.size).dp

        @Composable
        fun ScreenTabs() {
            screens.forEach { (screen, label, icon) ->
                Tab(
                    selected = selectedScreen == screen,
                    enabled = enabled,
                    onClick = { if (enabled) onSelect(screen) },
                    icon = { Icon(icon, contentDescription = stringResource(label)) },
                )
            }
        }

        when {
            appWidth < minWidth -> {
                SecondaryScrollableTabRow(
                    selectedTabIndex = selected,
                    edgePadding = 0.dp,
                    containerColor = TabRowDefaults.primaryContainerColor,
                    contentColor = TabRowDefaults.primaryContentColor,
                ) { ScreenTabs() }
            }

            else -> {
                SecondaryTabRow(
                    selectedTabIndex = selected,
                    containerColor = TabRowDefaults.primaryContainerColor,
                    contentColor = TabRowDefaults.primaryContentColor,
                ) { ScreenTabs() }
            }
        }
    }
}
