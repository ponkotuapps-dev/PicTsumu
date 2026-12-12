package dev.ponkotuapps.picTsumu.appAndroid.inAppBrowser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import dev.ponkotuapps.picTsumu.appAndroid.util.getParcelableExtraCompat
import dev.ponkotuapps.picTsumu.appAndroid.util.openExternalBrowser
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.launch

/**
 * WebViewを使ったアプリ内HTMLブラウザ
 */
@SuppressLint("SetJavaScriptEnabled")
class InAppBrowserActivity : ComponentActivity() {
    companion object {
        private const val KEY_URI = "uri"

        /**
         * InAppBrowserActivityを開く。
         * - Note: launcherをラムダにするスタイルはActivityAnimation制御に備えたものだ
         */
        internal fun Uri.openInAppBrowserActivity(
            context: Context,
            launcher: Context.(Intent) -> Unit = { startActivity(it) },
        ) {
            val intent = Intent(
                context,
                InAppBrowserActivity::class.java,
            ).apply {
                // Parcelable
                putExtra(KEY_URI, this@openInAppBrowserActivity)
            }
            launcher.invoke(context, intent)
        }
    }

    private var pageTitle by mutableStateOf("")

    private val webView by lazy {
        WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, title: String) {
                    pageTitle = title
                }
            }
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    val uri = request.url
                    if (uri.scheme != "file" && request.isForMainFrame) {
                        lifecycleScope.launch(dispatcherProvider.mainImmediate) {
                            uri.openExternalBrowser(this@InAppBrowserActivity)
                        }
                        return true
                    }
                    return false
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val colors = selectedAppColors(appPref)
            LaunchedEffect(colors) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !colors.isDark
                    isAppearanceLightNavigationBars = !colors.isDark
                }
            }
            AppTheme(colors = colors) {
                InAppBrowserContent(
                    webView = webView,
                    title = pageTitle,
                    onBack = {
                        if (webView.canGoBack()) webView.goBack() else finish()
                    },
                )
            }
        }
        val webBackForwardList = savedInstanceState?.let {
            webView.restoreState(it)
        }
        when {
            // webView.restoreState が BackForwardList を復元し、現在のページを読み直した
            webBackForwardList != null -> Unit

            // 初期ページをロード
            else -> intent?.getParcelableExtraCompat<Uri>(KEY_URI)
                ?.toString()
                ?.let { webView.loadUrl(it) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onPause() {
        super.onPause()
        webView.onPause()
    }

    override fun onDestroy() {
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }
}
