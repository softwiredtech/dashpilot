package com.softwiredtech.dashpilot.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.webkit.WebViewAssetLoader
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datamodel.dash.DASH_PREFS_NAME
import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datamodel.dash.PREF_DASH_APP_DATA_PREFIX
import com.softwiredtech.dashpilot.js.CarStateBridge
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.OnAccentColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

private const val ASSET_LOADER_DOMAIN = "appassets.androidplatform.net"
const val LOCAL_ASSET_BASE_URL = "https://$ASSET_LOADER_DOMAIN/assets/"

private fun localDashAppId(url: String): String? =
    url.removePrefix(LOCAL_ASSET_BASE_URL).takeIf { it != url }?.substringBefore('/')?.takeIf { it.isNotEmpty() }

@Composable
fun WebDashView(
    modifier: Modifier = Modifier,
    url: String,
    scope: CoroutineScope,
    dashStateFlow: Flow<DashState>,
    onEditingChange: (Boolean) -> Unit = {}
) {
    // Bumped for a fresh WebView: a WebView whose renderer died can't be used
    // again, and Try Again starts over the same way.
    var generation by remember { mutableIntStateOf(0) }
    Box(modifier = modifier) {
        key(generation) {
            WebDashContent(Modifier.fillMaxSize(), url, dashStateFlow, onEditingChange, onRecreate = { generation++ })
        }
    }
}

// Shown when a dashboard can't load: what happened and how to retry.
@Composable
internal fun DashLoadFailed(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.dashboard_load_failed),
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = AccentColor, contentColor = OnAccentColor),
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.dashboard_try_again), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BoxScope.WebDashContent(
    modifier: Modifier,
    url: String,
    dashStateFlow: Flow<DashState>,
    onEditingChange: (Boolean) -> Unit,
    onRecreate: () -> Unit
) {
    val context = LocalContext.current
    val currentOnRecreate by rememberUpdatedState(onRecreate)
    val currentOnEditingChange by rememberUpdatedState(onEditingChange)
    // Bridge calls arrive on the WebView's JavaBridge thread; state goes to the main one.
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val carStateBridge = remember {
        val prefs = context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        val dataKey = localDashAppId(url)?.let { PREF_DASH_APP_DATA_PREFIX + it }
        CarStateBridge(
            loadAppData = { dataKey?.let { prefs.getString(it, "") } ?: "" },
            storeAppData = { json -> dataKey?.let { prefs.edit { putString(it, json) } } },
            onEditingChange = { editing -> mainHandler.post { currentOnEditingChange(editing) } },
        )
    }
    val webView = remember { WebView(context) }
    var pageLoaded by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    // Set when the renderer died; the WebView then only takes destroy().
    val rendererGone = remember { booleanArrayOf(false) }

    val assetLoader = remember {
        WebViewAssetLoader.Builder()
            .setDomain(ASSET_LOADER_DOMAIN)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    AndroidView(
        factory = { _ ->
            webView.apply {
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val response = request?.let { assetLoader.shouldInterceptRequest(it.url) }
                            ?: return super.shouldInterceptRequest(view, request)
                        // Fix MIME type for .wasm files (AssetsPathHandler doesn't know application/wasm)
                        val path = request.url.path ?: ""
                        if (path.endsWith(".wasm")) {
                            response.mimeType = "application/wasm"
                        } else if (path.endsWith(".glb")) {
                            response.mimeType = "model/gltf-binary"
                        } else if (path.endsWith(".wgsl")) {
                            response.mimeType = "text/plain"
                        }
                        return response
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        currentOnEditingChange(false)
                        pageLoaded = true
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame != true) return
                        Log.w("WebDashView", "Dashboard load failed: ${error?.description}")
                        loadFailed = true
                    }

                    // The renderer crashed or was killed for memory. Returning
                    // true keeps the app alive; a new WebView reloads the page.
                    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                        Log.w("WebDashView", "Renderer gone (crash: ${detail?.didCrash()}); recreating")
                        rendererGone[0] = true
                        currentOnRecreate()
                        return true
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                        Log.d(
                            "WebViewConsole",
                            "${consoleMessage.message()} -- " +
                                    "From line ${consoleMessage.lineNumber()} of ${consoleMessage.sourceId()}"
                        )
                        return true
                    }
                }
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = true
                settings.allowContentAccess = true
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                addJavascriptInterface(carStateBridge, "NativeCarState")
                loadUrl(url)
            }
        },
        modifier = modifier
    )
    when {
        loadFailed -> DashLoadFailed(onRetry = { currentOnRecreate() })
        !pageLoaded -> CircularProgressIndicator(
            color = Color.White,
            modifier = Modifier.align(Alignment.Center)
        )
    }

    DisposableEffect(webView) {
        onDispose {
            // Drop a pending "editing" post so it can't land after the reset.
            mainHandler.removeCallbacksAndMessages(null)
            currentOnEditingChange(false)
            if (!rendererGone[0]) {
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.removeJavascriptInterface("NativeCarState")
            }
            webView.destroy()
        }
    }

    // Pause the page's animations while the app is off screen; JavaScript keeps running.
    LifecycleStartEffect(webView) {
        webView.onResume()
        onStopOrDispose { webView.onPause() }
    }

    LaunchedEffect(pageLoaded) {
        if (pageLoaded) {
            dashStateFlow.collect { dashState ->
                carStateBridge.update(dashState.carState)
                carStateBridge.updatePhoneBattery(dashState.phoneBattery)
                carStateBridge.updateCurrentTime(dashState.currentTime)
                carStateBridge.updateDisplaySettings(dashState.displaySettings)
                carStateBridge.updateSpeedCameraDistance(dashState.speedCameraDistance)
                carStateBridge.updateDataSourceType(dashState.dataSourceType)
                webView.post {
                    webView.evaluateJavascript("window.onCarStateUpdate && window.onCarStateUpdate()", null)
                }
            }
        }
    }
}
