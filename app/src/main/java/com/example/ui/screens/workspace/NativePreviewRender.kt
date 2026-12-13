package com.example.ui.screens.workspace

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.engine.HopeNativeJsBridge
import com.example.engine.PhpRuntimePreprocessor
import com.example.model.AppProject
import com.example.model.RenderEngineMode
import com.example.model.SourceLanguage
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLDecoder

@Composable
fun NativePreviewSurface(
    project: AppProject,
    @Suppress("UNUSED_PARAMETER") engineOverride: RenderEngineMode? = null,
    dbConnected: Boolean = true,
    onDbConnectRequested: () -> Unit = {},
    onActionFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val evaluatedHtml = remember(project.htmlContent, project.appName, project.versionName) {
        PhpRuntimePreprocessor.evaluate(project.htmlContent, project.appName, project.versionName)
    }
    val liveUrl = remember(project.sourceLanguage, project.phpEndpointUrl) {
        val trimmed = project.phpEndpointUrl.trim()
        if (project.sourceLanguage == SourceLanguage.WEBVIEW_URL ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            when {
                trimmed.isBlank() -> "https://example.com"
                trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                else -> "https://$trimmed"
            }
        } else {
            null
        }
    }

    HybridBridgeWebView(
        htmlContent = evaluatedHtml,
        liveWebsiteUrl = liveUrl,
        customAssets = project.customAssets,
        enabledPermissions = project.enabledPermissions,
        dbConnected = dbConnected,
        onDbConnectRequested = onDbConnectRequested,
        onFeedback = onActionFeedback,
        modifier = modifier
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HybridBridgeWebView(
    htmlContent: String,
    liveWebsiteUrl: String?,
    customAssets: List<com.example.model.CustomAssetItem>,
    enabledPermissions: Set<String>,
    dbConnected: Boolean,
    onDbConnectRequested: () -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val assetsByName = remember(customAssets) {
        buildMap {
            customAssets.forEach { item ->
                val norm = item.fileName.trimStart('/')
                put(norm.lowercase(), item)
                put(norm.substringAfterLast('/').lowercase(), item)
            }
        }
    }
    val latestAssets by rememberUpdatedState(assetsByName)
    val latestHtml by rememberUpdatedState(htmlContent)
    val latestDbConnected by rememberUpdatedState(dbConnected)
    val renderKey = remember(htmlContent, liveWebsiteUrl, customAssets) {
        "${liveWebsiteUrl ?: "local"}_${htmlContent.hashCode()}_${customAssets.joinToString(",") { "${it.id}:${it.fileName}" }}"
    }
    val targetUrl = liveWebsiteUrl ?: "https://faysalnative.local/index.html"

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
                setInitialScale(0)
                val wv = this
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(wv, true)
                }
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = false
                settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
                settings.allowFileAccess = true
                settings.allowContentAccess = true
                settings.loadsImagesAutomatically = true
                settings.javaScriptCanOpenWindowsAutomatically = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.textZoom = 100
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        val connectedNow = latestDbConnected
                        view?.evaluateJavascript(
                            "(function(){var vp=document.querySelector('meta[name=viewport]');if(!vp){vp=document.createElement('meta');vp.name='viewport';vp.content='width=device-width,initial-scale=1.0,viewport-fit=cover';(document.head||document.documentElement).appendChild(vp);}window.__fsnDbConnected=$connectedNow;window.dispatchEvent(new CustomEvent('faysalDatabaseConnected',{detail:{connected:$connectedNow}}));})();",
                            null
                        )
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val uri = request?.url ?: return null
                        val relRaw = when {
                            uri.host.equals("faysalnative.local", ignoreCase = true) ->
                                uri.path?.removePrefix("/")?.removePrefix("assets/")
                            uri.scheme.equals("file", ignoreCase = true) && uri.path?.startsWith("/android_asset/") == true ->
                                uri.path?.removePrefix("/android_asset/")
                            else -> return null
                        }
                        var rel = (relRaw ?: "").trimStart('/')
                        runCatching { rel = URLDecoder.decode(rel, "UTF-8") }
                        if (rel.contains("..")) return null
                        val headers = mapOf(
                            "Access-Control-Allow-Origin" to "*",
                            "Cache-Control" to "no-store"
                        )
                        if (rel.isEmpty() || rel.equals("index.html", ignoreCase = true) || rel.equals("index.php", ignoreCase = true)) {
                            return WebResourceResponse(
                                "text/html",
                                "UTF-8",
                                200,
                                "OK",
                                headers,
                                ByteArrayInputStream(latestHtml.toByteArray(Charsets.UTF_8))
                            )
                        }
                        val assetMap = latestAssets
                        val asset = assetMap[rel.lowercase()]
                            ?: (if (!rel.contains(".")) assetMap["${rel.lowercase()}.html"] else null)
                            ?: assetMap[rel.substringAfterLast('/').lowercase()]
                        if (asset != null) {
                            val file = File(asset.storedPath)
                            if (file.exists()) {
                                return WebResourceResponse(
                                    asset.mimeType,
                                    "UTF-8",
                                    200,
                                    "OK",
                                    headers,
                                    file.inputStream()
                                )
                            }
                        }
                        if (!rel.contains(".")) {
                            return WebResourceResponse(
                                "text/html",
                                "UTF-8",
                                200,
                                "OK",
                                headers,
                                ByteArrayInputStream(latestHtml.toByteArray(Charsets.UTF_8))
                            )
                        }
                        return null
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                        if (!message.isNullOrBlank()) onFeedback(message)
                        result?.confirm()
                        return true
                    }

                    override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                        if (!message.isNullOrBlank()) onFeedback(message)
                        result?.confirm()
                        return true
                    }

                    override fun onJsPrompt(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        defaultValue: String?,
                        result: JsPromptResult?
                    ): Boolean {
                        result?.confirm(defaultValue ?: "")
                        return true
                    }
                }
                addJavascriptInterface(
                    HopeNativeJsBridge(
                        context = context,
                        enabledPermissions = enabledPermissions,
                        onFeedback = onFeedback,
                        dbConnectedProvider = { latestDbConnected },
                        onRequestDbConnect = onDbConnectRequested
                    ),
                    "HopeNative"
                )
                tag = renderKey
                loadUrl(targetUrl)
            }
        },
        update = { webView ->
            if (webView.tag != renderKey) {
                webView.tag = renderKey
                webView.loadUrl(targetUrl)
            } else {
                webView.evaluateJavascript(
                    "(function(){if(window.__fsnDbConnected!==$latestDbConnected){window.__fsnDbConnected=$latestDbConnected;window.dispatchEvent(new CustomEvent('faysalDatabaseConnected',{detail:{connected:$latestDbConnected}}));}})();",
                    null
                )
            }
        }
    )
}
