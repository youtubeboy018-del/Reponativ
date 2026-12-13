package com.example.engine

import com.example.model.AppProject
import com.example.model.PermissionCatalog
import com.example.model.ProtectionLevel
import com.example.model.SourceLanguage

object NativeCodeGenerator {

    fun generateManifestXml(project: AppProject): String {
        val hardenBackup = "NO_CLEARTEXT_BACKUP" in project.securityOptions
        val htmlUsesNetwork = project.htmlContent.contains("https://", ignoreCase = true) ||
            project.htmlContent.contains("http://", ignoreCase = true) ||
            project.htmlContent.contains("gs://", ignoreCase = true) ||
            project.htmlContent.contains("firebase", ignoreCase = true) ||
            project.htmlContent.contains("fetch(", ignoreCase = true)
        val needsLiveNetwork = project.sourceLanguage == SourceLanguage.WEBVIEW_URL ||
            project.phpEndpointUrl.trim().isNotEmpty() ||
            htmlUsesNetwork
        val explicitHttpUrl = project.phpEndpointUrl.trim().startsWith("http://", ignoreCase = true) ||
            project.htmlContent.contains("http://", ignoreCase = true)
        val allowCleartext = !hardenBackup || explicitHttpUrl

        val hasCustomNotifs = project.notificationConfig.enabled &&
            project.notificationConfig.messages.isNotEmpty()
        val hasAdminPush = project.notificationConfig.adminPushEnabled
        val effectivePerms = buildList {
            addAll(project.enabledPermissions.mapNotNull { PermissionCatalog.findById(it)?.manifestName })
            if (needsLiveNetwork || hasAdminPush) {
                add("android.permission.INTERNET")
                add("android.permission.ACCESS_NETWORK_STATE")
            }
            if (hasCustomNotifs || hasAdminPush) {
                add("android.permission.POST_NOTIFICATIONS")
            }
            if (hasCustomNotifs) {
                add("android.permission.RECEIVE_BOOT_COMPLETED")
            }
        }.distinct()
        val permissionsXml = effectivePerms.joinToString("\n") { manifestName ->
            """    <uses-permission android:name="$manifestName" />"""
        }

        val hardwareFeatures = buildString {
            if ("CAMERA" in project.enabledPermissions) {
                appendLine("""    <uses-feature android:name="android.hardware.camera" android:required="false" />""")
            }
            if ("ACCESS_FINE_LOCATION" in project.enabledPermissions || "ACCESS_COARSE_LOCATION" in project.enabledPermissions) {
                appendLine("""    <uses-feature android:name="android.hardware.location.gps" android:required="false" />""")
            }
        }.trimEnd()

        return buildString {
            appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
            appendLine("""<manifest xmlns:android="http://schemas.android.com/apk/res/android">""")
            if (permissionsXml.isNotBlank()) {
                appendLine()
                appendLine(permissionsXml)
            }
            if (hardwareFeatures.isNotBlank()) {
                appendLine()
                appendLine(hardwareFeatures)
            }
            appendLine()
            appendLine("""    <application""")
            appendLine("""        android:allowBackup="${!hardenBackup}"""")
            if (!allowCleartext) {
                appendLine("""        android:usesCleartextTraffic="false"""")
                appendLine("""        android:networkSecurityConfig="@xml/network_security_config"""")
            } else {
                appendLine("""        android:usesCleartextTraffic="true"""")
            }
            appendLine("""        android:icon="@mipmap/ic_launcher"""")
            appendLine("""        android:label="@string/app_name"""")
            appendLine("""        android:roundIcon="@mipmap/ic_launcher_round"""")
            appendLine("""        android:supportsRtl="true"""")
            appendLine("""        android:theme="@android:style/Theme.Material.Light.NoActionBar">""")
            appendLine("""        <activity""")
            appendLine("""            android:name=".MainActivity"""")
            appendLine("""            android:exported="true"""")
            appendLine("""            android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|keyboard"""")
            appendLine("""            android:windowSoftInputMode="adjustResize"""")
            appendLine("""            android:screenOrientation="${project.orientationMode.manifestValue}"""")
            appendLine("""            android:label="@string/app_name">""")
            appendLine("""            <intent-filter>""")
            appendLine("""                <action android:name="android.intent.action.MAIN" />""")
            appendLine("""                <category android:name="android.intent.category.LAUNCHER" />""")
            appendLine("""            </intent-filter>""")
            appendLine("""        </activity>""")
            if (hasCustomNotifs) {
                appendLine("""        <receiver""")
                appendLine("""            android:name=".NativeNotificationReceiver"""")
                appendLine("""            android:exported="true">""")
                appendLine("""            <intent-filter>""")
                appendLine("""                <action android:name="android.intent.action.BOOT_COMPLETED" />""")
                appendLine("""                <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />""")
                appendLine("""            </intent-filter>""")
                appendLine("""        </receiver>""")
            }
            appendLine("""    </application>""")
            appendLine("""</manifest>""")
        }
    }

    fun generateNetworkSecurityConfigXml(): String = """
        <?xml version="1.0" encoding="utf-8"?>
        <network-security-config>
            <base-config cleartextTrafficPermitted="false" />
        </network-security-config>
    """.trimIndent()

    fun generateProguardRules(project: AppProject): String {
        val obfuscate = "OBFUSCATE_R8" in project.securityOptions
        return if (obfuscate) {
            """
            # Faysal Native R8 Security & Obfuscation Rules
            -repackageclasses 'o'
            -allowaccessmodification
            -optimizationpasses 5
            -overloadaggressively
            -keepattributes SourceFile,LineNumberTable
            -renamesourcefileattribute SourceFile
            -assumenosideeffects class android.util.Log {
                public static boolean isLoggable(java.lang.String, int);
                public static int v(...);
                public static int d(...);
                public static int i(...);
            }
            """.trimIndent()
        } else {
            "# Standard release ProGuard configuration"
        }
    }

    fun generateSecurityShieldKt(project: AppProject, appSecret: String = ""): String {
        val antiTamper = "ANTI_TAMPER_SIGNATURE" in project.securityOptions
        val flagSecure = "FLAG_SECURE_SCREEN" in project.securityOptions
        val xorKey = (project.packageName.hashCode() and 0x7F).coerceAtLeast(19)

        return """
package ${project.packageName}.security

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.view.WindowManager
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

object SecurityShield {

    private const val PAYLOAD_KEY = $xorKey
    private const val APP_SECRET = "$appSecret"

    fun applyWindowProtection(activity: Activity) {
        if ($flagSecure) {
            activity.window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }
    }

    fun verifyEnvironment(context: Context): Boolean {
        if (!$antiTamper) return true
        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return false
        if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) return false
        val tracerPid = runCatching {
            File("/proc/self/status").useLines { lines ->
                lines.firstOrNull { it.startsWith("TracerPid:") }
                    ?.substringAfter("TracerPid:")?.trim()?.toIntOrNull() ?: 0
            }
        }.getOrDefault(0)
        if (tracerPid != 0) return false

        val hooked = runCatching {
            File("/proc/self/maps").useLines { lines ->
                lines.any { line ->
                    val l = line.lowercase()
                    l.contains("frida") || l.contains("xposed") || l.contains("lsposed") || l.contains("substrate")
                }
            }
        }.getOrDefault(false)
        if (hooked) return false

        return runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val info = pm.getPackageInfo(context.packageName, flags)
            val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            sigBytes != null && MessageDigest.getInstance("SHA-256").digest(sigBytes).isNotEmpty()
        }.getOrDefault(false)
    }

    fun decodeBytes(context: Context, encryptedBytes: ByteArray): ByteArray {
        if (encryptedBytes.size >= 28 &&
            encryptedBytes[0] == 'F'.code.toByte() &&
            encryptedBytes[1] == 'S'.code.toByte() &&
            encryptedBytes[2] == '2'.code.toByte() &&
            encryptedBytes[3] == 1.toByte()
        ) {
            val keyMaterial = "${'$'}{context.packageName}|FaysalAssetV2|${'$'}APP_SECRET|${'$'}PAYLOAD_KEY"
            decryptFs2(encryptedBytes, keyMaterial)?.let { return it }
        }
        return ByteArray(encryptedBytes.size) { i ->
            (encryptedBytes[i].toInt() xor ((PAYLOAD_KEY + i) and 0xFF)).toByte()
        }
    }

    private fun decryptFs2(data: ByteArray, keyMaterial: String): ByteArray? = runCatching {
        val salt = data.copyOfRange(4, 20)
        val expectedMac = data.copyOfRange(20, 28)
        val encLen = data.size - 28
        val gz = ByteArray(encLen)
        val keyBytes = keyMaterial.toByteArray(Charsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-256")
        md.update(keyBytes)
        md.update(salt)
        val baseKey = md.digest()
        var offset = 0
        var blockIdx = 0
        while (offset < encLen) {
            md.reset()
            md.update(baseKey)
            md.update((blockIdx and 0xFF).toByte())
            md.update(((blockIdx shr 8) and 0xFF).toByte())
            md.update(((blockIdx shr 16) and 0xFF).toByte())
            md.update(((blockIdx shr 24) and 0xFF).toByte())
            md.update(salt)
            val blockKey = md.digest()
            val chunk = minOf(32, encLen - offset)
            for (j in 0 until chunk) {
                val idx = offset + j
                val prev = if (idx == 0) (salt[0].toInt() and 0xFF) else (data[28 + idx - 1].toInt() and 0xFF)
                val cipherByte = data[28 + idx].toInt() and 0xFF
                val stream = (blockKey[j].toInt() and 0xFF) xor ((prev * 131 + idx) and 0xFF)
                gz[idx] = (cipherByte xor stream).toByte()
            }
            offset += chunk
            blockIdx++
        }
        md.reset()
        md.update(keyBytes)
        md.update(salt)
        md.update(gz)
        val actualMac = md.digest()
        var diff = 0
        for (i in 0 until 8) diff = diff or (actualMac[i].toInt() xor expectedMac[i].toInt())
        if (diff != 0) return@runCatching null
        GZIPInputStream(ByteArrayInputStream(gz)).use { it.readBytes() }
    }.getOrNull()

    fun decodePayload(context: Context, encryptedBytes: ByteArray): String {
        return decodeBytes(context, encryptedBytes).toString(Charsets.UTF_8)
    }
}
        """.trimIndent()
    }

    fun xorEncryptBytes(raw: ByteArray, packageName: String): ByteArray {
        val xorKey = (packageName.hashCode() and 0x7F).coerceAtLeast(19)
        return ByteArray(raw.size) { i ->
            (raw[i].toInt() xor ((xorKey + i) and 0xFF)).toByte()
        }
    }

    fun xorEncryptPayload(plainText: String, packageName: String): ByteArray =
        xorEncryptBytes(plainText.toByteArray(Charsets.UTF_8), packageName)

    fun generateStringsXml(project: AppProject): String {
        val escapedName = project.appName
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string name="app_name">$escapedName</string>
            </resources>
        """.trimIndent()
    }

    fun generateAppBuildGradleKts(project: AppProject): String {
        val enableMinify = "OBFUSCATE_R8" in project.securityOptions
        return """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
                id("org.jetbrains.kotlin.plugin.compose")
            }

            android {
                namespace = "${project.packageName}"
                compileSdk = 35

                defaultConfig {
                    applicationId = "${project.packageName}"
                    minSdk = 24
                    targetSdk = 35
                    versionCode = ${project.versionCode}
                    versionName = "${project.versionName}"
                }

                buildTypes {
                    release {
                        isMinifyEnabled = $enableMinify
                        isShrinkResources = $enableMinify
                        proguardFiles(
                            getDefaultProguardFile("proguard-android-optimize.txt"),
                            "proguard-rules.pro"
                        )
                    }
                }
                buildFeatures {
                    compose = true
                }
            }

            dependencies {
                implementation(platform("androidx.compose:compose-bom:2024.09.00"))
                implementation("androidx.activity:activity-compose:1.10.1")
                implementation("androidx.compose.material3:material3")
                implementation("androidx.compose.ui:ui")
                implementation("androidx.core:core-ktx:1.15.0")
            }
        """.trimIndent()
    }

    fun generateMainActivityKt(project: AppProject, parsed: ParsedNativeApp): String {
        val hasCustomNotifs = project.notificationConfig.enabled &&
            project.notificationConfig.messages.isNotEmpty()
        val hasAdminPush = project.notificationConfig.adminPushEnabled &&
            project.notificationConfig.adminApiSecret.isNotBlank()
        val askDbOnLaunch = hasAdminPush && project.notificationConfig.adminAskConnectOnLaunch
        val effectivePermIds = buildSet {
            addAll(project.enabledPermissions)
            if (hasCustomNotifs || hasAdminPush) {
                add("POST_NOTIFICATIONS")
            }
        }
        val runtimePerms = effectivePermIds
            .mapNotNull { PermissionCatalog.findById(it) }
            .filter { it.protectionLevel != ProtectionLevel.NORMAL }
            .map { """"${it.manifestName}"""" }

        val permArrayLiteral = if (runtimePerms.isEmpty()) {
            "emptyArray()"
        } else {
            "arrayOf(\n        ${runtimePerms.joinToString(",\n        ")}\n    )"
        }

        val accentHex = "0xFF%06X".format(project.accentColorHex and 0xFFFFFF)
        val encryptedAssets = "ASSET_ENCRYPTION" in project.securityOptions
        val endpointUrl = project.phpEndpointUrl.trim()
        val isLiveWebsite = project.sourceLanguage == SourceLanguage.WEBVIEW_URL ||
            endpointUrl.startsWith("https://", ignoreCase = true) ||
            endpointUrl.startsWith("http://", ignoreCase = true)
        val normalizedLiveUrl = when {
            endpointUrl.startsWith("https://", true) || endpointUrl.startsWith("http://", true) -> endpointUrl
            endpointUrl.isNotBlank() -> "https://$endpointUrl"
            else -> "https://example.com"
        }
        val fullscreen = project.fullscreenMode

        val initialTargetUrl = if (isLiveWebsite) {
            """"${normalizedLiveUrl.escapeKt()}""""
        } else {
            """"https://faysalnative.local/index.html""""
        }

        val startAdminLine = when {
            hasAdminPush && askDbOnLaunch ->
                "if (dbConnected) NativeAdminPushManager.start(ctx, wv)"
            hasAdminPush ->
                "NativeAdminPushManager.start(ctx, wv)"
            else -> ""
        }

        val composeBody = """
            AndroidView(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                factory = { ctx ->
                    WebView(ctx).apply {
                        val wv = this
                        activeWebView = wv
                        android.webkit.CookieManager.getInstance().apply {
                            setAcceptCookie(true)
                            setAcceptThirdPartyCookies(wv, true)
                        }
                        setInitialScale(0)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = false
                        settings.allowFileAccess = true
                        settings.allowContentAccess = true
                        settings.allowFileAccessFromFileURLs = true
                        settings.allowUniversalAccessFromFileURLs = true
                        settings.loadsImagesAutomatically = true
                        settings.blockNetworkImage = false
                        settings.blockNetworkLoads = false
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.setSupportZoom(false)
                        addJavascriptInterface(AppBridge(wv), "HopeNative")
                        webChromeClient = android.webkit.WebChromeClient()
                        webViewClient = object : android.webkit.WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                view?.evaluateJavascript(buildImageAndDbInitJs(dbConnected), null)
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: android.webkit.WebResourceRequest?
                            ): android.webkit.WebResourceResponse? {
                                val uri = request?.url ?: return null
                                val relRaw = when {
                                    uri.host == "faysalnative.local" -> uri.path?.removePrefix("/")?.removePrefix("assets/")
                                    uri.scheme == "file" && uri.path?.startsWith("/android_asset/") == true ->
                                        uri.path?.removePrefix("/android_asset/")
                                    else -> return null
                                }
                                val rel = (relRaw ?: "").trimStart('/')
                                if (rel.contains("..")) return null
                                val isEntry = rel.isEmpty() || rel.equals("index.html", true) || rel.equals("index.php", true)
                                val bytes = if (isEntry) {
                                    runCatching {
                                        if ($encryptedAssets) {
                                            SecurityShield.decodeBytes(ctx, ctx.assets.open("app_payload.enc").readBytes())
                                        } else {
                                            ctx.assets.open("index.html").readBytes()
                                        }
                                    }.getOrNull()
                                } else {
                                    runCatching {
                                        if ($encryptedAssets) {
                                            SecurityShield.decodeBytes(ctx, ctx.assets.open("enc/${'$'}rel").readBytes())
                                        } else {
                                            ctx.assets.open(rel).readBytes()
                                        }
                                    }.getOrNull()
                                } ?: return null
                                val mime = when {
                                    isEntry || rel.endsWith(".html", true) || rel.endsWith(".htm", true) -> "text/html"
                                    rel.endsWith(".css", true) -> "text/css"
                                    rel.endsWith(".js", true) -> "application/javascript"
                                    rel.endsWith(".png", true) -> "image/png"
                                    rel.endsWith(".jpg", true) || rel.endsWith(".jpeg", true) -> "image/jpeg"
                                    rel.endsWith(".webp", true) -> "image/webp"
                                    rel.endsWith(".svg", true) -> "image/svg+xml"
                                    rel.endsWith(".json", true) -> "application/json"
                                    else -> "application/octet-stream"
                                }
                                return android.webkit.WebResourceResponse(mime, "UTF-8", bytes.inputStream())
                            }
                        }
                        $startAdminLine
                        loadUrl($initialTargetUrl)
                    }
                }
            )
        """.trimIndent()

        return """
package ${project.packageName}

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject
import ${project.packageName}.security.SecurityShield

class MainActivity : ComponentActivity() {

    private val declaredRuntimePermissions = $permArrayLiteral
    private var activeWebView: WebView? = null
    private var dbConnected: Boolean = ${!askDbOnLaunch}
    private var smsReceiver: BroadcastReceiver? = null

    private fun buildImageAndDbInitJs(connected: Boolean): String = ${"\"\"\""}
        (function(){
          var head=document.head||document.documentElement;
          if(!document.querySelector('meta[name=referrer]')){var m=document.createElement('meta');m.name='referrer';m.content='no-referrer';head.appendChild(m);}
          function norm(u){
            if(!u||typeof u!=='string')return u;u=u.trim();
            if(!u||u.indexOf('data:')===0||u.indexOf('blob:')===0)return u;
            if(u.indexOf('//')===0)return 'https:'+u;
            if(u.indexOf('gs://')===0){var r=u.slice(5),i=r.indexOf('/');if(i>0)return 'https://firebasestorage.googleapis.com/v0/b/'+r.slice(0,i)+'/o/'+encodeURIComponent(r.slice(i+1))+'?alt=media';}
            var dm=u.match(/^https?:\/\/drive\.google\.com\/(?:file\/d\/|open\?id=|uc\?id=)([a-zA-Z0-9_-]+)/i);
            if(dm&&dm[1])return 'https://lh3.googleusercontent.com/d/'+dm[1];
            return u;
          }
          function fixImg(img){
            if(!img||img.nodeName!=='IMG')return;
            if(!img.referrerPolicy)img.referrerPolicy='no-referrer';
            if(img.hasAttribute('crossorigin'))img.removeAttribute('crossorigin');
            var s=img.getAttribute('src')||img.getAttribute('data-src')||'';
            var f=norm(s);if(f&&f!==img.getAttribute('src'))img.setAttribute('src',f);
            if(!img.__fsnErr){img.__fsnErr=true;img.addEventListener('error',function(){if(img.__fsnRet)return;img.__fsnRet=true;img.referrerPolicy='no-referrer';img.removeAttribute('crossorigin');var ru=norm(img.getAttribute('src')||img.getAttribute('data-src')||'');if(ru)img.setAttribute('src',ru);});}
          }
          document.querySelectorAll('img').forEach(fixImg);
          if(!window.__fsnImgObs&&typeof MutationObserver!=='undefined'){
            window.__fsnImgObs=new MutationObserver(function(ms){ms.forEach(function(m){if(m.type==='attributes'&&m.target&&m.target.nodeName==='IMG')fixImg(m.target);if(m.addedNodes)m.addedNodes.forEach(function(n){if(n&&n.nodeType===1){if(n.nodeName==='IMG')fixImg(n);else if(n.querySelectorAll)n.querySelectorAll('img').forEach(fixImg);}});});});
            if(document.documentElement)window.__fsnImgObs.observe(document.documentElement,{childList:true,subtree:true,attributes:true,attributeFilter:['src','data-src']});
          }
          window.__fsnDbConnected=${'$'}connected;
          window.dispatchEvent(new CustomEvent('faysalDatabaseConnected',{detail:{connected:${'$'}connected}}));
        })();
    ${"\"\"\""}.trimIndent()

    private fun registerIncomingSmsListenerIfGranted() {
        if (smsReceiver != null) return
        if (checkSelfPermission("android.permission.RECEIVE_SMS") != PackageManager.PERMISSION_GRANTED) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent == null || Telephony.Sms.Intents.SMS_RECEIVED_ACTION != intent.action) return
                val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
                for (msg in msgs) {
                    val obj = JSONObject().apply {
                        put("address", msg.displayOriginatingAddress ?: "")
                        put("body", msg.displayMessageBody ?: "")
                        put("date", msg.timestampMillis)
                    }
                    val json = obj.toString()
                    activeWebView?.post {
                        activeWebView?.evaluateJavascript(
                            "(function(){var m=${'$'}json;window.__fsnLastSms=m;if(typeof window.onFaysalSmsReceived==='function'){try{window.onFaysalSmsReceived(m);}catch(_){}}window.dispatchEvent(new CustomEvent('faysalSmsReceived',{detail:m}));})();",
                            null
                        )
                    }
                }
            }
        }
        val filter = IntentFilter(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        smsReceiver = receiver
    }

    inner class AppBridge(private val wv: WebView) {
        @JavascriptInterface
        fun isDatabaseConnected(): Boolean = dbConnected

        @JavascriptInterface
        fun connectDatabase(): Boolean {
            dbConnected = true
            ${if (hasAdminPush) "runOnUiThread { NativeAdminPushManager.start(this@MainActivity, wv) }" else ""}
            runOnUiThread {
                wv.evaluateJavascript(
                    "(function(){window.__fsnDbConnected=true;window.dispatchEvent(new CustomEvent('faysalDatabaseConnected',{detail:{connected:true}}));})();",
                    null
                )
            }
            return true
        }

        @JavascriptInterface
        fun readRecentSms(limit: Int): String {
            if (checkSelfPermission("android.permission.READ_SMS") != PackageManager.PERMISSION_GRANTED) {
                return "[]"
            }
            val cap = limit.coerceIn(1, 50)
            val arr = JSONArray()
            runCatching {
                contentResolver.query(
                    Uri.parse("content://sms/inbox"),
                    arrayOf("address", "body", "date"),
                    null,
                    null,
                    "date DESC"
                )?.use { cur ->
                    var count = 0
                    while (cur.moveToNext() && count < cap) {
                        val obj = JSONObject()
                        obj.put("address", cur.getString(0) ?: "")
                        obj.put("body", cur.getString(1) ?: "")
                        obj.put("date", cur.getLong(2))
                        arr.put(obj)
                        count++
                    }
                }
            }
            return arr.toString()
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SecurityShield.applyWindowProtection(this)
        if (!SecurityShield.verifyEnvironment(this)) {
            finishAffinity()
            return
        }
        enableEdgeToEdge()
        if ($fullscreen) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        ${if (hasCustomNotifs) "NativeNotificationReceiver.scheduleNext(this)" else ""}
        setContent {
            val scheme = darkColorScheme(primary = Color($accentHex))
            MaterialTheme(colorScheme = scheme) {
                var statusMsg by remember { mutableStateOf("") }
                var showDbPrompt by remember { mutableStateOf($askDbOnLaunch) }
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    val granted = results.count { it.value }
                    statusMsg = "Granted ${'$'}granted/${'$'}{results.size} permissions"
                    registerIncomingSmsListenerIfGranted()
                    ${if (hasCustomNotifs) "NativeNotificationReceiver.scheduleNext(this@MainActivity)" else ""}
                }

                LaunchedEffect(Unit) {
                    registerIncomingSmsListenerIfGranted()
                    val applicable = declaredRuntimePermissions.filter { perm ->
                        when {
                            perm.endsWith(".POST_NOTIFICATIONS") ||
                                perm.endsWith(".READ_MEDIA_IMAGES") ||
                                perm.endsWith(".READ_MEDIA_VIDEO") ||
                                perm.endsWith(".READ_MEDIA_AUDIO") -> android.os.Build.VERSION.SDK_INT >= 33
                            perm.endsWith(".BLUETOOTH_CONNECT") ||
                                perm.endsWith(".BLUETOOTH_SCAN") -> android.os.Build.VERSION.SDK_INT >= 31
                            perm.endsWith(".ACCESS_MEDIA_LOCATION") ||
                                perm.endsWith(".ACTIVITY_RECOGNITION") -> android.os.Build.VERSION.SDK_INT >= 29
                            else -> true
                        }
                    }.toTypedArray()
                    if (applicable.isNotEmpty()) {
                        permissionLauncher.launch(applicable)
                    }
                }

                Scaffold(
                    contentWindowInsets = if ($fullscreen) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
                    topBar = {
                        if (!$fullscreen) {
                            TopAppBar(title = { Text("${parsed.title.escapeKt()}") })
                        }
                    },
                    snackbarHost = {
                        if (statusMsg.isNotEmpty()) {
                            Snackbar(modifier = Modifier.padding(16.dp)) { Text(statusMsg) }
                        }
                    }
                ) { innerPadding ->
$composeBody
                }

                if (showDbPrompt) {
                    AlertDialog(
                        onDismissRequest = { showDbPrompt = false },
                        title = { Text("Firebase / Database Connection") },
                        text = { Text("Connect to live Firebase / Database and enable push notifications now?") },
                        confirmButton = {
                            Button(onClick = {
                                dbConnected = true
                                showDbPrompt = false
                                ${if (hasAdminPush) "activeWebView?.let { wv -> NativeAdminPushManager.start(this@MainActivity, wv) }" else ""}
                                activeWebView?.evaluateJavascript(
                                    "(function(){window.__fsnDbConnected=true;window.dispatchEvent(new CustomEvent('faysalDatabaseConnected',{detail:{connected:true}}));})();",
                                    null
                                )
                            }) {
                                Text("Yes")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                dbConnected = false
                                showDbPrompt = false
                                activeWebView?.evaluateJavascript(
                                    "(function(){window.__fsnDbConnected=false;window.dispatchEvent(new CustomEvent('faysalDatabaseConnected',{detail:{connected:false}}));})();",
                                    null
                                )
                            }) {
                                Text("No")
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        smsReceiver?.let { runCatching { unregisterReceiver(it) } }
        smsReceiver = null
        ${if (hasAdminPush) "NativeAdminPushManager.stop()" else ""}
        super.onDestroy()
    }
}
        """.trimIndent()
    }

    fun generateNotificationReceiverKt(project: AppProject): String = """
package ${project.packageName}

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Random

class NativeNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val cfg = readConfig(context) ?: return
        if (!cfg.optBoolean("notifEnabled", false)) return
        if (action == ACTION_NOTIFY) {
            showNextNotification(context, cfg)
        }
        scheduleNext(context, cfg)
    }

    companion object {
        const val ACTION_NOTIFY = "${project.packageName}.ACTION_CUSTOM_NOTIFICATION"
        private const val CHANNEL_ID = "faysal_custom_alerts"
        private const val PREFS_NAME = "faysal_notif_prefs"

        fun scheduleNext(context: Context, cfg: JSONObject? = readConfig(context)) {
            if (cfg == null || !cfg.optBoolean("notifEnabled", false)) return
            val messages = cfg.optJSONArray("notifMessages") ?: return
            if (messages.length() == 0) return

            val triggerAt = computeNextTriggerMs(cfg)
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = PendingIntent.getBroadcast(
                context,
                9104,
                Intent(context, NativeNotificationReceiver::class.java).setAction(ACTION_NOTIFY),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pi)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }

        private fun showNextNotification(context: Context, cfg: JSONObject) {
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val messages = cfg.optJSONArray("notifMessages") ?: return
            if (messages.length() == 0) return

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val mode = cfg.optString("notifScheduleMode", "INTERVAL")
            val index = if (mode == "RANDOM" && messages.length() > 1) {
                val last = prefs.getInt("last_idx", -1)
                var pick = Random().nextInt(messages.length())
                if (pick == last) pick = (pick + 1) % messages.length()
                pick
            } else {
                (prefs.getInt("last_idx", -1) + 1) % messages.length()
            }
            prefs.edit().putInt("last_idx", index).apply()

            val msg = messages.optJSONObject(index) ?: return
            val sender = cfg.optString("notifSenderName", cfg.optString("appName", "${project.appName.escapeKt()}"))
            val title = msg.optString("title", sender).ifBlank { sender }
            val body = msg.optString("body", "")

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(CHANNEL_ID, sender, NotificationManager.IMPORTANCE_HIGH)
                nm.createNotificationChannel(ch)
            }

            val largeIcon = runCatching {
                context.assets.open("notif_logo.png").use { BitmapFactory.decodeStream(it) }
            }.getOrNull()

            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val contentPi = if (launchIntent != null) {
                PendingIntent.getActivity(context, 9105, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            } else null

            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            builder.setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
            if (largeIcon != null) builder.setLargeIcon(largeIcon)
            if (contentPi != null) builder.setContentIntent(contentPi)
            nm.notify((System.currentTimeMillis() and 0x7FFF).toInt(), builder.build())
        }

        private fun computeNextTriggerMs(cfg: JSONObject): Long {
            val now = System.currentTimeMillis()
            val mode = cfg.optString("notifScheduleMode", "INTERVAL")
            return when (mode) {
                "RANDOM" -> {
                    val minM = cfg.optInt("notifRandomMinMinutes", 30).coerceAtLeast(5)
                    val maxM = cfg.optInt("notifRandomMaxMinutes", 180).coerceAtLeast(minM + 5)
                    val delayM = minM + Random().nextInt((maxM - minM) + 1)
                    now + delayM * 60_000L
                }
                "SPECIFIC_TIMES" -> {
                    val arr: JSONArray? = cfg.optJSONArray("notifDailyTimes")
                    var best = Long.MAX_VALUE
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val parts = arr.optString(i).split(":")
                            if (parts.size == 2) {
                                val h = parts[0].toIntOrNull() ?: continue
                                val m = parts[1].toIntOrNull() ?: continue
                                val cal = Calendar.getInstance().apply {
                                    set(Calendar.HOUR_OF_DAY, h.coerceIn(0, 23))
                                    set(Calendar.MINUTE, m.coerceIn(0, 59))
                                    set(Calendar.SECOND, 0)
                                    if (timeInMillis <= now + 5_000L) add(Calendar.DAY_OF_YEAR, 1)
                                }
                                if (cal.timeInMillis < best) best = cal.timeInMillis
                            }
                        }
                    }
                    if (best == Long.MAX_VALUE) now + 60 * 60_000L else best
                }
                else -> now + cfg.optInt("notifIntervalMinutes", 60).coerceAtLeast(5) * 60_000L
            }
        }

        private fun readConfig(context: Context): JSONObject? = runCatching {
            val text = context.assets.open("app_config.json").bufferedReader().use { it.readText() }
            JSONObject(text)
        }.getOrNull()
    }
}
    """.trimIndent()

    fun generateAdminPushManagerKt(
        project: AppProject,
        endpoint: String,
        apiSecret: String,
        senderName: String,
        pollSeconds: Int
    ): String = """
package ${project.packageName}

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import android.webkit.WebView
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object NativeAdminPushManager {
    private const val ENDPOINT = "${endpoint.escapeKt()}"
    private const val API_SECRET = "${apiSecret.escapeKt()}"
    private const val DEFAULT_SENDER = "${senderName.escapeKt()}"
    private const val POLL_MS = ${pollSeconds.coerceIn(5, 300)}L * 1000L
    private const val CHANNEL_ID = "faysal_admin_alerts"
    private const val PREFS_NAME = "faysal_notif_prefs"

    @Volatile private var running = false
    private var worker: Thread? = null

    fun start(context: Context, webView: WebView?) {
        if (running || !ENDPOINT.startsWith("https://") || API_SECRET.isBlank()) return
        running = true
        val appCtx = context.applicationContext
        worker = Thread {
            val isNtfy = ENDPOINT.startsWith("https://ntfy.sh/")
            pollOnce(appCtx, webView, isNtfy)
            while (running) {
                if (isNtfy) {
                    streamSse(appCtx, webView)
                    if (!running) break
                    runCatching { Thread.sleep(minOf(POLL_MS, 10_000L)) }
                    if (running) pollOnce(appCtx, webView, true)
                } else {
                    runCatching { Thread.sleep(POLL_MS) }
                    if (running) pollOnce(appCtx, webView, false)
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
    }

    private fun streamSse(ctx: Context, webView: WebView?) {
        runCatching {
            val since = (System.currentTimeMillis() / 1000L) - 300L
            val conn = (URL("${'$'}ENDPOINT/sse?since=${'$'}since").openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 90_000
                setRequestProperty("Accept", "text/event-stream")
            }
            try {
                if (conn.responseCode == 200) {
                    BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { br ->
                        var line: String?
                        while (running && br.readLine().also { line = it } != null) {
                            val l = line ?: continue
                            if (l.startsWith("data:")) handleLine(ctx, webView, l.substring(5).trim())
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun pollOnce(ctx: Context, webView: WebView?, isNtfy: Boolean) {
        runCatching {
            val since = (System.currentTimeMillis() / 1000L) - 3600L
            val target = if (isNtfy) "${'$'}ENDPOINT/json?poll=1&since=${'$'}since" else ENDPOINT
            val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 12_000
            }
            try {
                if (conn.responseCode in 200..299) {
                    val bodyText = conn.inputStream.bufferedReader().readText()
                    val trimmed = bodyText.trim()
                    if (trimmed.startsWith("{") && (ENDPOINT.contains(".firebaseio.com") || ENDPOINT.contains(".firebasedatabase.app"))) {
                        val obj = runCatching { JSONObject(trimmed) }.getOrNull()
                        if (obj != null) {
                            val keys = obj.keys()
                            while (keys.hasNext()) {
                                val v = obj.opt(keys.next())
                                if (v != null) handleLine(ctx, webView, v.toString())
                            }
                            return@runCatching
                        }
                    }
                    bodyText.lines().forEach { handleLine(ctx, webView, it) }
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun handleLine(ctx: Context, webView: WebView?, raw: String) {
        var c = raw.trim()
        if (c.isEmpty() || c == "null") return
        if (c.startsWith("data:")) c = c.substring(5).trim()
        if (c.startsWith("{")) {
            val env = runCatching { JSONObject(c) }.getOrNull() ?: return
            val directPkt = env.optString("message", env.optString("packet", env.optString("data", "")))
            if (directPkt.startsWith("FSN1.")) {
                c = directPkt
            } else {
                val fbTitle = env.optString("title", "")
                val fbBody = env.optString("body", env.optString("text", ""))
                val fbTs = env.optLong("ts", System.currentTimeMillis())
                if ((fbTitle.isNotBlank() || fbBody.isNotBlank()) && kotlin.math.abs(System.currentTimeMillis() - fbTs) < 86_400_000L) {
                    val fbId = env.optString("id", "${'$'}fbTs|${'$'}fbTitle|${'$'}fbBody")
                    if (fbId.isNotBlank() && markNewId(ctx, fbId)) {
                        val sender = env.optString("sender", DEFAULT_SENDER).ifBlank { DEFAULT_SENDER }
                        val finalTitle = fbTitle.ifBlank { sender }
                        showSystemNotification(ctx, sender, finalTitle, fbBody)
                        webView?.post {
                            val payload = JSONObject().apply {
                                put("id", fbId)
                                put("sender", sender)
                                put("title", finalTitle)
                                put("body", fbBody)
                                put("ts", fbTs)
                            }.toString()
                            webView.evaluateJavascript(
                                "(function(){var p=${'$'}payload;window.dispatchEvent(new CustomEvent('faysalAdminNotification',{detail:p}));})();",
                                null
                            )
                        }
                    }
                    return
                }
                val keys = env.keys()
                while (keys.hasNext()) {
                    val v = env.opt(keys.next())
                    if (v != null && (v is JSONObject || (v is String && (v.startsWith("FSN1.") || v.startsWith("{"))))) {
                        handleLine(ctx, webView, v.toString())
                    }
                }
                return
            }
        }
        if (!c.startsWith("FSN1.")) return
        val pkt = verifyAndDecrypt(c) ?: return
        val id = pkt.optString("id", "")
        if (id.isBlank() || !markNewId(ctx, id)) return
        val sender = pkt.optString("sender", DEFAULT_SENDER).ifBlank { DEFAULT_SENDER }
        val title = pkt.optString("title", sender).ifBlank { sender }
        val body = pkt.optString("body", "")
        showSystemNotification(ctx, sender, title, body)
        webView?.post {
            val payload = pkt.toString()
            webView.evaluateJavascript(
                "(function(){var p=${'$'}payload;window.dispatchEvent(new CustomEvent('faysalAdminNotification',{detail:p}));})();",
                null
            )
        }
    }

    private fun markNewId(ctx: Context, id: String): Boolean {
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cur = prefs.getString("admin_seen_ids", "").orEmpty().split(",").filter { it.isNotBlank() }.toMutableList()
        if (id in cur) return false
        cur.add(id)
        while (cur.size > 100) cur.removeAt(0)
        prefs.edit().putString("admin_seen_ids", cur.joinToString(",")).apply()
        return true
    }

    private fun verifyAndDecrypt(rawPacket: String): JSONObject? = runCatching {
        val parts = rawPacket.split(".")
        if (parts.size != 4 || parts[0] != "FSN1") return null
        val salt = Base64.decode(parts[1], Base64.DEFAULT)
        if (salt.size != 16) return null
        val cipher = Base64.decode(parts[2], Base64.DEFAULT)
        val recvMac = parts[3].chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        if (recvMac.size != 16) return null
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val md = MessageDigest.getInstance("SHA-256")
        val macKey = md.digest("FSN1-MAC|${'$'}API_SECRET|${'$'}saltHex".toByteArray(Charsets.UTF_8))
        val hmac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(macKey, "HmacSHA256")) }
        val expMac = hmac.doFinal("FSN1|${'$'}saltHex|${'$'}{parts[2]}".toByteArray(Charsets.UTF_8)).copyOf(16)
        if (!MessageDigest.isEqual(expMac, recvMac)) return null
        md.reset()
        val encKey = md.digest("FSN1-ENC|${'$'}API_SECRET|${'$'}saltHex".toByteArray(Charsets.UTF_8))
        val plain = ByteArray(cipher.size)
        var off = 0
        var blk = 0
        while (off < cipher.size) {
            md.reset()
            md.update(encKey)
            md.update((blk and 0xFF).toByte())
            md.update(((blk shr 8) and 0xFF).toByte())
            md.update(((blk shr 16) and 0xFF).toByte())
            md.update(((blk shr 24) and 0xFF).toByte())
            md.update(salt)
            val bk = md.digest()
            val n = minOf(32, cipher.size - off)
            for (j in 0 until n) plain[off + j] = ((cipher[off + j].toInt() and 0xFF) xor (bk[j].toInt() and 0xFF)).toByte()
            off += n
            blk++
        }
        JSONObject(String(plain, Charsets.UTF_8))
    }.getOrNull()

    private fun showSystemNotification(ctx: Context, sender: String, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, sender, NotificationManager.IMPORTANCE_HIGH))
        }
        val pi = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
            PendingIntent.getActivity(ctx, 9108, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val icon = runCatching { ctx.assets.open("notif_logo.png").use { BitmapFactory.decodeStream(it) } }.getOrNull()
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(ctx, CHANNEL_ID) else @Suppress("DEPRECATION") Notification.Builder(ctx)
        b.setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
        if (icon != null) b.setLargeIcon(icon)
        if (pi != null) b.setContentIntent(pi)
        nm.notify((System.currentTimeMillis() and 0x7FFF).toInt(), b.build())
    }
}
    """.trimIndent()

    fun generateBundleConfigJson(project: AppProject): String {
        return """
            {
              "bundletool": {
                "version": "1.17.2"
              },
              "optimizations": {
                "splitsConfig": {
                  "splitDimension": [
                    { "value": "ABI" },
                    { "value": "SCREEN_DENSITY" },
                    { "value": "LANGUAGE" }
                  ]
                }
              },
              "compression": {
                "uncompressedGlob": ["assets/**"]
              },
              "applicationId": "${project.packageName}",
              "versionCode": ${project.versionCode},
              "versionName": "${project.versionName}"
            }
        """.trimIndent()
    }

    private fun String.escapeKt(): String =
        replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
            .replace("\$", "\\\$")
}
