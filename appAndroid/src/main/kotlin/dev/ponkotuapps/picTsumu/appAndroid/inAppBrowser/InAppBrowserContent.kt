package dev.ponkotuapps.picTsumu.appAndroid.inAppBrowser

import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.browser_back
import dev.ponkotuapps.picTsumu.common.resources.browser_reload
import dev.ponkotuapps.picTsumu.common.resources.help_section
import dev.ponkotuapps.picTsumu.common.ui.icon.ArrowBackIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.RefreshIcon
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InAppBrowserContent(
    webView: WebView,
    title: String,
    onBack: () -> Unit,
) {
    val colors = appColors()
    BackHandler(onBack = onBack)
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.bgMain,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.bgToolbarNormal,
                    navigationIconContentColor = colors.fgMain,
                    titleContentColor = colors.fgMain,
                ),
                title = {
                    Text(
                        text = title.ifBlank { stringResource(Res.string.help_section) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = ArrowBackIcon,
                            contentDescription = stringResource(Res.string.browser_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = webView::reload) {
                        Icon(
                            imageVector = RefreshIcon,
                            contentDescription = stringResource(Res.string.browser_reload),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { webView },
            )
        }
    }
}
