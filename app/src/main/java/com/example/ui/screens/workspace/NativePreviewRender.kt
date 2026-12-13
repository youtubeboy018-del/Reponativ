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
                settings.allowFileAccessFromFileURLs = true
                settings.allowUniversalAccessFromFileURLs = true
                settings.loadsImagesAutomatically = true
                settings.blockNetworkImage = false
                settings.blockNetworkLoads = false
                settings.javaScriptCanOpenWindowsAutomatically = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                settings.displayZoomControls = false
                settings.textZoom = 100
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        val connectedNow = latestDbConnected
                        view?.evaluateJavascript(
                            buildPreviewBootstrapJs(connectedNow),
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

private fun buildPreviewBootstrapJs(dbConnected: Boolean): String = """
    (function(){
      var head = document.head || document.documentElement;
      var vp = document.querySelector('meta[name=viewport]');
      if (!vp) {
        vp = document.createElement('meta');
        vp.name = 'viewport';
        vp.content = 'width=device-width,initial-scale=1.0,viewport-fit=cover';
        head.appendChild(vp);
      }
      var refMeta = document.querySelector('meta[name=referrer]');
      if (!refMeta) {
        refMeta = document.createElement('meta');
        refMeta.name = 'referrer';
        refMeta.content = 'no-referrer';
        head.appendChild(refMeta);
      }
      function normalizeImageUrl(raw) {
        if (!raw || typeof raw !== 'string') return raw;
        var u = raw.trim();
        if (!u || u.indexOf('data:') === 0 || u.indexOf('blob:') === 0) return u;
        if (u.indexOf('//') === 0) return 'https:' + u;
        if (u.indexOf('gs://') === 0) {
          var rest = u.slice(5);
          var slash = rest.indexOf('/');
          if (slash > 0) {
            var bucket = rest.slice(0, slash);
            var objPath = rest.slice(slash + 1);
            return 'https://firebasestorage.googleapis.com/v0/b/' + bucket + '/o/' + encodeURIComponent(objPath) + '?alt=media';
          }
        }
        var dm = u.match(/^https?:\/\/drive\.google\.com\/(?:file\/d\/|open\?id=|uc\?id=)([a-zA-Z0-9_-]+)/i);
        if (dm && dm[1]) return 'https://lh3.googleusercontent.com/d/' + dm[1];
        return u;
      }
      function fixImageEl(img) {
        if (!img || img.nodeName !== 'IMG') return;
        if (!img.referrerPolicy) img.referrerPolicy = 'no-referrer';
        if (img.hasAttribute('crossorigin')) img.removeAttribute('crossorigin');
        var srcAttr = img.getAttribute('src') || '';
        var dataSrc = img.getAttribute('data-src') || '';
        var raw = srcAttr || dataSrc;
        var fixed = normalizeImageUrl(raw);
        if (fixed && fixed !== srcAttr) img.setAttribute('src', fixed);
        if (!img.__fsnErrHooked) {
          img.__fsnErrHooked = true;
          img.addEventListener('error', function() {
            if (img.__fsnRetried) return;
            img.__fsnRetried = true;
            img.referrerPolicy = 'no-referrer';
            img.removeAttribute('crossorigin');
            var retryUrl = normalizeImageUrl(img.getAttribute('src') || img.getAttribute('data-src') || '');
            if (retryUrl) img.setAttribute('src', retryUrl);
          });
        }
      }
      function scanTree(root) {
        if (!root || !root.querySelectorAll) return;
        var imgs = root.querySelectorAll('img');
        for (var i = 0; i < imgs.length; i++) fixImageEl(imgs[i]);
        var els = root.querySelectorAll('[style*="gs://"],[style*="//"]');
        for (var j = 0; j < els.length; j++) {
          var bg = els[j].style && els[j].style.backgroundImage;
          if (bg && bg.indexOf('gs://') >= 0) {
            els[j].style.backgroundImage = bg.replace(/gs:\/\/[^"')]+/g, function(m){ return normalizeImageUrl(m); });
          }
        }
      }
      scanTree(document);
      if (!window.__fsnImgObserver && typeof MutationObserver !== 'undefined') {
        window.__fsnImgObserver = new MutationObserver(function(muts) {
          for (var i = 0; i < muts.length; i++) {
            var m = muts[i];
            if (m.type === 'attributes' && m.target && m.target.nodeName === 'IMG') {
              fixImageEl(m.target);
            }
            if (m.addedNodes) {
              for (var j = 0; j < m.addedNodes.length; j++) {
                var n = m.addedNodes[j];
                if (n && n.nodeType === 1) {
                  if (n.nodeName === 'IMG') fixImageEl(n);
                  else scanTree(n);
                }
              }
            }
          }
        });
        if (document.documentElement) {
          window.__fsnImgObserver.observe(document.documentElement, { childList: true, subtree: true, attributes: true, attributeFilter: ['src', 'data-src'] });
        }
      }
      window.__fsnDbConnected = $dbConnected;
      window.dispatchEvent(new CustomEvent('faysalDatabaseConnected', { detail: { connected: $dbConnected } }));
    })();
""".trimIndent()
