package com.example.engine

import com.example.model.AppProject
import com.example.model.CustomNotificationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class DecryptedAdminPacket(
    val id: String,
    val timestampMs: Long,
    val sender: String,
    val title: String,
    val body: String
)

object AdminNotificationApi {

    private const val PROTOCOL_PREFIX = "FSN1"
    private const val DEFAULT_RELAY_BASE = "https://ntfy.sh"
    private const val MAX_AGE_MS = 24L * 60L * 60L * 1000L
    private const val MAX_FUTURE_SKEW_MS = 5L * 60L * 1000L
    private val secureRandom = SecureRandom()

    fun generateChannelId(): String {
        val bytes = ByteArray(12)
        secureRandom.nextBytes(bytes)
        return "fsn_" + toHex(bytes)
    }

    fun generateApiSecret(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return "fsk_" + toHex(bytes)
    }

    fun ensureCredentials(config: CustomNotificationConfig): CustomNotificationConfig {
        val channel = config.adminChannelId.trim().ifBlank { generateChannelId() }
        val secret = config.adminApiSecret.trim().ifBlank { generateApiSecret() }
        return config.copy(
            adminChannelId = channel,
            adminApiSecret = secret,
            adminPollSeconds = config.adminPollSeconds.coerceIn(5, 300)
        )
    }

    fun isFirebaseDatabaseEndpoint(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val host = runCatching { URI(trimmed).host?.lowercase(Locale.US)?.trim('.') }.getOrNull().orEmpty()
        return host.endsWith(".firebaseio.com") || host.endsWith(".firebasedatabase.app")
    }

    fun resolveFirebaseJsonUrl(baseUrl: String, channelId: String): String {
        val clean = baseUrl.trim()
        if (clean.isEmpty()) return ""
        val withoutQuery = clean.substringBefore('?')
        val query = clean.substringAfter('?', "")
        val resolvedPath = if (withoutQuery.endsWith(".json", ignoreCase = true)) {
            withoutQuery
        } else {
            val trimmedSlash = withoutQuery.trimEnd('/')
            val safeChannel = channelId.trim().ifBlank { "default" }
            "$trimmedSlash/fsn_notifications/$safeChannel.json"
        }
        return if (query.isNotEmpty()) "$resolvedPath?$query" else resolvedPath
    }

    private fun extractFirebaseEndpointCandidate(rawInput: String): Triple<String?, String?, String?> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return Triple(null, null, null)

        var extractedUrl: String? = null
        var extractedChannel: String? = null
        var extractedSecret: String? = null

        val parsedJson = runCatching { Json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
        if (parsedJson != null) {
            val projectInfo = runCatching { parsedJson["project_info"]?.jsonObject }.getOrNull()
            val ep = parsedJson["endpoint"]?.jsonPrimitive?.contentOrNull
                ?: parsedJson["pollUrl"]?.jsonPrimitive?.contentOrNull
                ?: parsedJson["databaseURL"]?.jsonPrimitive?.contentOrNull
                ?: parsedJson["databaseUrl"]?.jsonPrimitive?.contentOrNull
                ?: parsedJson["firebase_url"]?.jsonPrimitive?.contentOrNull
                ?: projectInfo?.get("firebase_url")?.jsonPrimitive?.contentOrNull
            if (!ep.isNullOrBlank()) {
                extractedUrl = ep.trim()
                    .removeSuffix("/json?poll=1")
                    .removeSuffix("/sse")
            } else {
                val projId = parsedJson["projectId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: parsedJson["project_id"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: projectInfo?.get("project_id")?.jsonPrimitive?.contentOrNull?.trim()
                if (!projId.isNullOrBlank() && projId.matches(Regex("^[a-zA-Z0-9-]+$"))) {
                    extractedUrl = "https://$projId-default-rtdb.firebaseio.com"
                }
            }
            extractedChannel = parsedJson["channelId"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            extractedSecret = parsedJson["apiSecret"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            val dbUrlMatch = Regex("""(?:databaseURL|firebase_url)\s*[:=]\s*["'](https://[^"'\s]+)["']""", RegexOption.IGNORE_CASE)
                .find(trimmed)?.groupValues?.getOrNull(1)
            val httpsMatch = dbUrlMatch ?: Regex("""https://[^\s"'<>`]+""").find(trimmed)?.value
            if (!httpsMatch.isNullOrBlank()) {
                extractedUrl = httpsMatch.trim().trimEnd(',', ';')
            } else {
                val projectIdMatch = Regex("""(?:projectId|project_id)\s*[:=]\s*["']([a-zA-Z0-9-]+)["']""", RegexOption.IGNORE_CASE)
                    .find(trimmed)?.groupValues?.getOrNull(1)
                    ?: Regex("""authDomain\s*[:=]\s*["']([a-zA-Z0-9-]+)\.(?:firebaseapp\.com|web\.app)["']""", RegexOption.IGNORE_CASE)
                        .find(trimmed)?.groupValues?.getOrNull(1)
                if (!projectIdMatch.isNullOrBlank()) {
                    extractedUrl = "https://$projectIdMatch-default-rtdb.firebaseio.com"
                }
            }
            extractedChannel = Regex("""channelId\s*[:=]\s*["']([^"'\s]+)["']""").find(trimmed)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            extractedSecret = Regex("""apiSecret\s*[:=]\s*["']([^"'\s]+)["']""").find(trimmed)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        }

        return Triple(extractedUrl, extractedChannel, extractedSecret)
    }

    fun validateFirebaseCodeInput(rawInput: String, isBn: Boolean = true): Result<String> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(
                IllegalArgumentException(
                    if (isBn) "আগে আপনার ফায়ারবেস কোড বা URL দিন" else "Please enter your Firebase URL or config code"
                )
            )
        }
        val (candidateUrl, _, _) = extractFirebaseEndpointCandidate(trimmed)
        if (candidateUrl.isNullOrBlank()) {
            return Result.failure(
                IllegalArgumentException(
                    if (isBn) {
                        "সঠিক ফায়ারবেস URL (https://...firebaseio.com) বা firebaseConfig কোড দিন"
                    } else {
                        "Enter a valid Firebase Database URL (https://...firebaseio.com) or firebaseConfig snippet"
                    }
                )
            )
        }
        val check = validateCustomEndpoint(candidateUrl)
        if (check.isFailure) {
            return Result.failure(
                IllegalArgumentException(
                    check.exceptionOrNull()?.message
                        ?: if (isBn) "সঠিক HTTPS ফায়ারবেস URL দিন" else "Valid HTTPS Firebase URL required"
                )
            )
        }
        return Result.success(candidateUrl)
    }

    fun applyPastedApiCodeToConfig(
        config: CustomNotificationConfig,
        rawInput: String
    ): CustomNotificationConfig {
        val trimmed = rawInput.trim()
        val ensured = ensureCredentials(config)
        if (trimmed.isEmpty()) {
            return ensured.copy(adminDatabaseUrlOrCode = "")
        }

        var nextEndpoint = ensured.adminCustomEndpoint
        var nextChannel = ensured.adminChannelId
        var nextSecret = ensured.adminApiSecret

        val (extractedUrl, extractedChannel, extractedSecret) = extractFirebaseEndpointCandidate(trimmed)
        if (!extractedUrl.isNullOrBlank() && validateCustomEndpoint(extractedUrl).isSuccess) {
            nextEndpoint = extractedUrl
        }
        if (!extractedChannel.isNullOrBlank()) {
            nextChannel = extractedChannel
        }
        if (!extractedSecret.isNullOrBlank()) {
            nextSecret = extractedSecret
        }

        return ensured.copy(
            adminChannelId = nextChannel,
            adminApiSecret = nextSecret,
            adminCustomEndpoint = nextEndpoint,
            adminDatabaseUrlOrCode = trimmed
        )
    }

    fun resolveEndpoint(config: CustomNotificationConfig): String {
        val custom = config.adminCustomEndpoint.trim()
        if (custom.isNotEmpty() && validateCustomEndpoint(custom).isSuccess) {
            return if (isFirebaseDatabaseEndpoint(custom)) {
                val ch = config.adminChannelId.trim().ifBlank { "default" }
                resolveFirebaseJsonUrl(custom, ch)
            } else {
                custom
            }
        }
        val channel = config.adminChannelId.trim()
        return if (channel.isNotEmpty()) "$DEFAULT_RELAY_BASE/$channel" else ""
    }

    fun validateCustomEndpoint(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return Result.success("")
        val uri = runCatching { URI(trimmed) }.getOrElse {
            return Result.failure(IllegalArgumentException("Invalid endpoint URL syntax"))
        }
        val scheme = uri.scheme?.lowercase(Locale.US) ?: ""
        if (scheme != "https") {
            return Result.failure(IllegalArgumentException("Custom endpoint must start with https://"))
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Endpoint URL must not contain credentials"))
        }
        val host = uri.host?.lowercase(Locale.US)?.trim('.') ?: ""
        if (host.isEmpty()) {
            return Result.failure(IllegalArgumentException("Missing endpoint hostname"))
        }
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) {
            return Result.failure(IllegalArgumentException("Local/internal hostnames are blocked"))
        }
        if (isPrivateOrLoopbackIpLiteral(host)) {
            return Result.failure(IllegalArgumentException("Private or loopback IP addresses are blocked"))
        }
        return Result.success(trimmed)
    }

    private fun isPrivateOrLoopbackIpLiteral(hostRaw: String): Boolean {
        val host = hostRaw.removePrefix("[").removeSuffix("]")
        if (host == "::1" || host == "::" || host.startsWith("fe80:") ||
            host.startsWith("fc") || host.startsWith("fd")
        ) {
            return true
        }
        val ipv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(host)
            ?: return false
        val octets = ipv4.groupValues.drop(1).map { it.toIntOrNull() ?: return true }
        if (octets.any { it !in 0..255 }) return true
        val (a, b, _, _) = octets
        return a == 0 ||
            a == 10 ||
            a == 127 ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            a >= 224
    }

    fun encryptAndSignPacket(
        apiSecret: String,
        sender: String,
        title: String,
        body: String,
        messageId: String? = null,
        timestampMs: Long = System.currentTimeMillis(),
        customSalt: ByteArray? = null
    ): String {
        require(apiSecret.isNotBlank()) { "API secret is required" }
        val cleanId = messageId?.trim()?.takeIf { it.isNotEmpty() } ?: run {
            val idBytes = ByteArray(8)
            secureRandom.nextBytes(idBytes)
            toHex(idBytes)
        }
        val payloadJson = buildJsonObject {
            put("id", cleanId)
            put("ts", timestampMs)
            put("sender", sender.trim().take(60))
            put("title", title.trim().take(160))
            put("body", body.trim().take(1200))
        }.toString()

        val salt = if (customSalt != null && customSalt.size == 16) {
            customSalt.copyOf()
        } else {
            ByteArray(16).also { secureRandom.nextBytes(it) }
        }
        val saltHex = toHex(salt)
        val encKey = sha256("$PROTOCOL_PREFIX-ENC|$apiSecret|$saltHex".toByteArray(Charsets.UTF_8))
        val macKey = sha256("$PROTOCOL_PREFIX-MAC|$apiSecret|$saltHex".toByteArray(Charsets.UTF_8))

        val plainBytes = payloadJson.toByteArray(Charsets.UTF_8)
        val cipherBytes = streamXor(plainBytes, encKey, salt)
        val saltB64 = encodeBase64(salt)
        val cipherB64 = encodeBase64(cipherBytes)

        val macInput = "$PROTOCOL_PREFIX|$saltHex|$cipherB64".toByteArray(Charsets.UTF_8)
        val mac16 = hmacSha256(macKey, macInput).copyOf(16)
        return "$PROTOCOL_PREFIX.$saltB64.$cipherB64.${toHex(mac16)}"
    }

    fun verifyAndDecryptPacket(
        rawPacket: String,
        apiSecret: String,
        nowMs: Long = System.currentTimeMillis(),
        enforceReplayWindow: Boolean = true
    ): DecryptedAdminPacket? = runCatching {
        if (apiSecret.isBlank()) return null
        val trimmed = rawPacket.trim()
        val parts = trimmed.split('.')
        if (parts.size != 4 || parts[0] != PROTOCOL_PREFIX) return null

        val salt = decodeBase64(parts[1]) ?: return null
        if (salt.size != 16) return null
        val cipherBytes = decodeBase64(parts[2]) ?: return null
        val receivedMac = fromHex(parts[3]) ?: return null
        if (receivedMac.size != 16) return null

        val saltHex = toHex(salt)
        val macKey = sha256("$PROTOCOL_PREFIX-MAC|$apiSecret|$saltHex".toByteArray(Charsets.UTF_8))
        val macInput = "$PROTOCOL_PREFIX|$saltHex|${parts[2]}".toByteArray(Charsets.UTF_8)
        val expectedMac = hmacSha256(macKey, macInput).copyOf(16)

        if (!MessageDigest.isEqual(expectedMac, receivedMac)) {
            return null
        }

        val encKey = sha256("$PROTOCOL_PREFIX-ENC|$apiSecret|$saltHex".toByteArray(Charsets.UTF_8))
        val plainBytes = streamXor(cipherBytes, encKey, salt)
        val json = Json.parseToJsonElement(String(plainBytes, Charsets.UTF_8)).jsonObject

        val id = json["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val ts = json["ts"]?.jsonPrimitive?.longOrNull ?: 0L
        val sender = json["sender"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val title = json["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val body = json["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (id.isEmpty() || ts <= 0L || (title.isBlank() && body.isBlank())) return null

        if (enforceReplayWindow) {
            if (nowMs - ts > MAX_AGE_MS || ts - nowMs > MAX_FUTURE_SKEW_MS) {
                return null
            }
        }

        DecryptedAdminPacket(
            id = id,
            timestampMs = ts,
            sender = sender,
            title = title,
            body = body
        )
    }.getOrNull()

    suspend fun sendLiveNotification(
        config: CustomNotificationConfig,
        senderName: String,
        title: String,
        body: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanCustom = config.adminCustomEndpoint.trim()
            if (cleanCustom.isNotEmpty()) {
                validateCustomEndpoint(cleanCustom).getOrThrow()
            }
            val endpoint = resolveEndpoint(config)
            require(endpoint.startsWith("https://", ignoreCase = true)) {
                "Secure HTTPS API endpoint is required"
            }
            require(config.adminApiSecret.isNotBlank()) {
                "API secret key is missing"
            }
            require(title.isNotBlank() || body.isNotBlank()) {
                "Notification title or body is required"
            }

            val packet = encryptAndSignPacket(
                apiSecret = config.adminApiSecret,
                sender = senderName,
                title = title,
                body = body
            )
            val isFirebase = isFirebaseDatabaseEndpoint(endpoint)
            val outPayload = if (isFirebase) {
                buildJsonObject {
                    put("packet", packet)
                    put("ts", System.currentTimeMillis())
                }.toString()
            } else {
                packet
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 10_000
                doOutput = true
                useCaches = false
                setRequestProperty(
                    "Content-Type",
                    if (isFirebase) "application/json; charset=utf-8" else "text/plain; charset=utf-8"
                )
                setRequestProperty("User-Agent", "FaysalNativeAdmin/2.0")
            }
            try {
                conn.outputStream.use { out ->
                    out.write(outPayload.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errText = runCatching {
                        conn.errorStream?.bufferedReader()?.use { it.readText() }
                    }.getOrNull().orEmpty().take(120)
                    throw IllegalStateException("Server HTTP $code ${errText}".trim())
                }
                "HTTP $code"
            } finally {
                conn.disconnect()
            }
        }
    }

    private val prettyJson = Json { prettyPrint = true }

    fun generateRawApiConfigJson(config: CustomNotificationConfig): String {
        val ensured = ensureCredentials(config)
        val endpoint = resolveEndpoint(ensured)
        val isFirebase = isFirebaseDatabaseEndpoint(endpoint)
        val obj = buildJsonObject {
            put("protocol", if (isFirebase) "FIREBASE-RTDB-FSN1" else "FSN1-SHA256-CTR-HMAC")
            put("channelId", ensured.adminChannelId)
            put("endpoint", endpoint)
            put("sseStreamUrl", if (endpoint.startsWith(DEFAULT_RELAY_BASE)) "$endpoint/sse" else endpoint)
            put("pollUrl", if (endpoint.startsWith(DEFAULT_RELAY_BASE)) "$endpoint/json?poll=1" else endpoint)
            put("apiSecret", ensured.adminApiSecret)
            put("pollSeconds", ensured.adminPollSeconds)
            put("askConnectOnLaunch", ensured.adminAskConnectOnLaunch)
        }
        return prettyJson.encodeToString(JsonObject.serializer(), obj)
    }

    fun generateAdminPanelHtml(
        project: AppProject,
        config: CustomNotificationConfig,
        isBn: Boolean
    ): String {
        val ensured = ensureCredentials(config)
        val endpoint = resolveEndpoint(ensured)
        val isFirebase = isFirebaseDatabaseEndpoint(endpoint)
        val sender = ensured.senderName.ifBlank { project.appName }
        val appTitleEsc = escapeHtml(project.appName)
        val endpointJs = quoteJsonString(endpoint)
        val secretJs = quoteJsonString(ensured.adminApiSecret)
        val senderJs = quoteJsonString(sender)

        val heading = if (isBn) "অ্যাডমিন লাইভ নোটিফিকেশন প্যানেল" else "Admin Live Notification Panel"
        val sub = if (isBn) {
            "এখান থেকে মেসেজ পাঠালে $appTitleEsc অ্যাপ ব্যবহারকারী সকল অনলাইন ইউজার সাথে সাথে নোটিফিকেশন পাবে।"
        } else {
            "Broadcast end-to-end encrypted real-time push alerts to all online users of $appTitleEsc."
        }
        val titlePlaceholder = if (isBn) "নোটিফিকেশনের শিরোনাম (যেমন: ফাইনাল ম্যাচ শুরু!)" else "Notification Title (e.g. Match Live Now!)"
        val bodyPlaceholder = if (isBn) "বিস্তারিত মেসেজ লিখুন..." else "Write notification message body..."
        val sendLabel = if (isBn) "সব অনলাইন ইউজারকে পাঠান" else "Broadcast to Online Users"

        return """
<!DOCTYPE html>
<html lang="${if (isBn) "bn" else "en"}">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>$appTitleEsc — Admin Push Panel</title>
  <style>
    :root { --bg:#0b1017; --card:#141c27; --border:#253244; --accent:#00dfaa; --text:#eef4fb; --muted:#95a4b8; }
    * { box-sizing:border-box; font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif; }
    body { margin:0; min-height:100vh; background:var(--bg); color:var(--text); display:flex; align-items:center; justify-content:center; padding:18px; }
    .card { width:100%; max-width:460px; background:var(--card); border:1px solid var(--border); border-radius:18px; padding:22px; box-shadow:0 16px 40px rgba(0,0,0,.4); }
    .badge { display:inline-block; background:rgba(0,223,170,.14); color:var(--accent); font-size:12px; font-weight:700; padding:5px 10px; border-radius:999px; margin-bottom:10px; }
    h1 { margin:0 0 6px; font-size:20px; }
    p { margin:0 0 18px; font-size:13px; color:var(--muted); line-height:1.45; }
    label { display:block; font-size:12px; font-weight:600; color:var(--muted); margin-bottom:6px; }
    input, textarea { width:100%; background:#0d141d; color:var(--text); border:1px solid var(--border); border-radius:12px; padding:11px 12px; font-size:14px; margin-bottom:14px; outline:none; }
    input:focus, textarea:focus { border-color:var(--accent); }
    button { width:100%; background:var(--accent); color:#02261c; border:0; border-radius:12px; padding:13px; font-size:15px; font-weight:800; cursor:pointer; }
    button:disabled { opacity:.6; cursor:not-allowed; }
    .status { margin-top:12px; font-size:13px; color:var(--muted); min-height:20px; }
  </style>
</head>
<body>
  <div class="card">
    <div class="badge">${if (isFirebase) "FIREBASE DB + FSN1 ENCRYPTED API" else "FSN1 HMAC-SHA256 ENCRYPTED API"}</div>
    <h1>$heading</h1>
    <p>$sub</p>
    <label for="senderInput">Sender / App Name</label>
    <input id="senderInput" type="text" maxlength="60" />
    <label for="titleInput">Title</label>
    <input id="titleInput" type="text" maxlength="160" placeholder="${escapeHtml(titlePlaceholder)}" />
    <label for="bodyInput">Message</label>
    <textarea id="bodyInput" rows="4" maxlength="1200" placeholder="${escapeHtml(bodyPlaceholder)}"></textarea>
    <button id="sendBtn" type="button">${escapeHtml(sendLabel)}</button>
    <div id="statusBox" class="status"></div>
  </div>
  <script>
  (function () {
    const FSN_CONFIG = {
      endpoint: $endpointJs,
      apiSecret: $secretJs,
      defaultSender: $senderJs,
      isFirebase: $isFirebase
    };
    const senderEl = document.getElementById("senderInput");
    const titleEl = document.getElementById("titleInput");
    const bodyEl = document.getElementById("bodyInput");
    const btnEl = document.getElementById("sendBtn");
    const statusEl = document.getElementById("statusBox");
    senderEl.value = FSN_CONFIG.defaultSender;

    ${embeddedPureJsCryptoEngine()}

    async function sendEncryptedPush() {
      const title = titleEl.value.trim();
      const body = bodyEl.value.trim();
      const sender = senderEl.value.trim() || FSN_CONFIG.defaultSender;
      if (!title && !body) {
        statusEl.textContent = "Please write a title or message.";
        statusEl.style.color = "#ff7675";
        return;
      }
      btnEl.disabled = true;
      statusEl.textContent = "Encrypting & sending...";
      statusEl.style.color = "#95a4b8";
      try {
        const packet = fsnEncryptAndSign(FSN_CONFIG.apiSecret, sender, title, body);
        const res = await fetch(FSN_CONFIG.endpoint, {
          method: "POST",
          headers: {
            "Content-Type": FSN_CONFIG.isFirebase ? "application/json; charset=utf-8" : "text/plain; charset=utf-8"
          },
          body: FSN_CONFIG.isFirebase ? JSON.stringify({ packet: packet, ts: Date.now() }) : packet
        });
        if (!res.ok) throw new Error("HTTP " + res.status);
        titleEl.value = "";
        bodyEl.value = "";
        statusEl.textContent = "Delivered securely (HMAC-SHA256 verified)!";
        statusEl.style.color = "#00dfaa";
      } catch (err) {
        statusEl.textContent = "Send failed: " + (err && err.message ? err.message : "Network error");
        statusEl.style.color = "#ff7675";
      } finally {
        btnEl.disabled = false;
      }
    }
    btnEl.addEventListener("click", sendEncryptedPush);
  })();
  </script>
</body>
</html>
        """.trimIndent()
    }

    /**
     * Generates the standalone HTML5 app packaged inside the companion "এসএমএস সেন্ডার" APK.
     * Pre-baked with the exact same Firebase endpoint & HMAC-SHA256 secret as the user app
     * so typing an SMS and tapping Send delivers to all connected user app installs immediately.
     */
    fun generateSmsSenderAppHtml(
        targetProject: AppProject,
        config: CustomNotificationConfig,
        endpoint: String = resolveEndpoint(ensureCredentials(config)),
        isBn: Boolean = true
    ): String {
        val ensured = ensureCredentials(config)
        val finalEndpoint = endpoint.ifBlank { resolveEndpoint(ensured) }
        val isFirebase = isFirebaseDatabaseEndpoint(finalEndpoint)
        val defaultSender = ensured.senderName.ifBlank { targetProject.appName }
        val targetAppEsc = escapeHtml(targetProject.appName)
        val hostLabel = runCatching { URI(finalEndpoint).host ?: finalEndpoint }.getOrDefault(finalEndpoint)
        val hostEsc = escapeHtml(hostLabel)
        val endpointJs = quoteJsonString(finalEndpoint)
        val secretJs = quoteJsonString(ensured.adminApiSecret)
        val senderJs = quoteJsonString(defaultSender)
        val historyKeyJs = quoteJsonString("fsn_sms_sent_${ensured.adminChannelId}")

        return """
<!DOCTYPE html>
<html lang="${if (isBn) "bn" else "en"}">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
  <title>এসএমএস সেন্ডার</title>
  <style>
    :root {
      --bg:#090e15;
      --surface:#121b26;
      --surface2:#0c131d;
      --border:#233246;
      --accent:#00dfaa;
      --accentText:#02261c;
      --text:#f0f6fc;
      --muted:#91a4ba;
      --danger:#ff6b72;
    }
    * { box-sizing:border-box; -webkit-tap-highlight-color:transparent; font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif; }
    html, body { margin:0; padding:0; min-height:100%; background:var(--bg); color:var(--text); }
    .wrap { max-width:520px; margin:0 auto; padding:16px 16px 28px; display:flex; flex-direction:column; gap:14px; }
    .hero {
      background:linear-gradient(135deg,#0f2229 0%,#121b26 60%,#162436 100%);
      border:1px solid rgba(0,223,170,.38);
      border-radius:18px;
      padding:16px;
    }
    .pill {
      display:inline-flex; align-items:center; gap:6px;
      background:rgba(0,223,170,.14); color:var(--accent);
      border:1px solid rgba(0,223,170,.32);
      border-radius:999px; padding:4px 10px; font-size:11px; font-weight:700;
      margin-bottom:8px;
    }
    .dot { width:7px; height:7px; border-radius:50%; background:var(--accent); display:inline-block; }
    h1 { margin:0 0 4px; font-size:21px; font-weight:800; letter-spacing:-.2px; }
    .sub { margin:0; font-size:13px; color:var(--muted); line-height:1.45; }
    .target { margin-top:8px; font-size:12px; color:#c8d8ea; background:rgba(255,255,255,.04); border-radius:10px; padding:8px 10px; border:1px solid var(--border); word-break:break-all; }
    .card {
      background:var(--surface);
      border:1px solid var(--border);
      border-radius:18px;
      padding:16px;
      display:flex;
      flex-direction:column;
      gap:12px;
    }
    label { display:block; font-size:12px; font-weight:700; color:var(--muted); margin-bottom:5px; }
    input, textarea {
      width:100%; background:var(--surface2); color:var(--text);
      border:1px solid var(--border); border-radius:13px;
      padding:12px 13px; font-size:15px; outline:none;
      transition:border-color .15s;
    }
    textarea { min-height:128px; resize:vertical; line-height:1.45; }
    input:focus, textarea:focus { border-color:var(--accent); }
    .sendBtn {
      width:100%; min-height:50px; background:var(--accent); color:var(--accentText);
      border:0; border-radius:14px; padding:13px 16px;
      font-size:16px; font-weight:800; cursor:pointer;
      display:flex; align-items:center; justify-content:center; gap:8px;
    }
    .sendBtn:disabled { opacity:.6; cursor:not-allowed; }
    .status {
      display:none; font-size:13px; font-weight:600; line-height:1.45;
      padding:10px 12px; border-radius:12px;
    }
    .status.ok { display:block; background:rgba(0,223,170,.12); color:var(--accent); border:1px solid rgba(0,223,170,.35); }
    .status.err { display:block; background:rgba(255,107,114,.12); color:var(--danger); border:1px solid rgba(255,107,114,.35); }
    .status.info { display:block; background:rgba(145,164,186,.10); color:#d2e0ef; border:1px solid var(--border); }
    .historyHead { display:flex; align-items:center; justify-content:space-between; }
    .historyHead h2 { margin:0; font-size:15px; font-weight:700; }
    .clearBtn { background:transparent; color:var(--muted); border:1px solid var(--border); border-radius:9px; padding:5px 10px; font-size:11px; cursor:pointer; }
    .histItem {
      background:var(--surface2); border:1px solid var(--border);
      border-radius:12px; padding:10px 12px;
    }
    .histTitle { font-size:13px; font-weight:700; color:var(--accent); margin-bottom:2px; }
    .histBody { font-size:13px; color:var(--text); white-space:pre-wrap; word-break:break-word; }
    .histTime { font-size:11px; color:var(--muted); margin-top:4px; }
    .empty { font-size:12px; color:var(--muted); margin:0; }
  </style>
</head>
<body>
  <div class="wrap">
    <div class="hero">
      <div class="pill"><span class="dot"></span>${if (isFirebase) "Firebase Connected" else "Live Relay Connected"}</div>
      <h1>এসএমএস সেন্ডার</h1>
      <p class="sub">${if (isBn) "এখানে মেসেজ লিখে সেন্ড চাপলেই $targetAppEsc অ্যাপ ব্যবহারকারী সবার ফোনে চলে যাবে।" else "Write a message below and tap Send to deliver instantly to all $targetAppEsc users."}</p>
      <div class="target">App: <strong>$targetAppEsc</strong> • Server: $hostEsc</div>
    </div>

    <div class="card">
      <div>
        <label for="titleInput">${if (isBn) "শিরোনাম / টাইটেল (ঐচ্ছিক)" else "Title (Optional)"}</label>
        <input id="titleInput" type="text" maxlength="160" placeholder="${if (isBn) "যেমন: জরুরি নোটিশ বা অফার" else "e.g. Important Update"}" />
      </div>
      <div>
        <label for="bodyInput">${if (isBn) "এসএমএস লিখুন" else "Write SMS Message"}</label>
        <textarea id="bodyInput" maxlength="1200" placeholder="${if (isBn) "সবার কাছে পাঠানোর জন্য আপনার এসএমএস এখানে লিখুন..." else "Type your SMS message for all users..."}"></textarea>
      </div>
      <button id="sendBtn" class="sendBtn" type="button">${if (isBn) "সবার কাছে সেন্ড করুন" else "Send SMS to All"}</button>
      <div id="statusBox" class="status"></div>
    </div>

    <div class="card">
      <div class="historyHead">
        <h2>${if (isBn) "পাঠানো এসএমএস তালিকা" else "Sent SMS History"}</h2>
        <button id="clearHistBtn" class="clearBtn" type="button">${if (isBn) "মুছুন" else "Clear"}</button>
      </div>
      <div id="historyList" style="display:flex;flex-direction:column;gap:8px;"></div>
    </div>
  </div>

  <script>
  (function () {
    const FSN_SENDER_CFG = {
      endpoint: $endpointJs,
      apiSecret: $secretJs,
      defaultSender: $senderJs,
      isFirebase: $isFirebase,
      historyKey: $historyKeyJs
    };

    const titleEl = document.getElementById("titleInput");
    const bodyEl = document.getElementById("bodyInput");
    const sendBtn = document.getElementById("sendBtn");
    const statusBox = document.getElementById("statusBox");
    const historyList = document.getElementById("historyList");
    const clearHistBtn = document.getElementById("clearHistBtn");

    ${embeddedPureJsCryptoEngine()}

    function setStatus(kind, msg) {
      statusBox.className = "status " + kind;
      statusBox.textContent = msg;
    }

    function loadHistory() {
      try {
        const arr = JSON.parse(localStorage.getItem(FSN_SENDER_CFG.historyKey) || "[]");
        return Array.isArray(arr) ? arr : [];
      } catch (_) { return []; }
    }

    function renderHistory() {
      const items = loadHistory();
      historyList.innerHTML = "";
      if (!items.length) {
        const p = document.createElement("p");
        p.className = "empty";
        p.textContent = ${quoteJsonString(if (isBn) "এখনো কোনো এসএমএস পাঠানো হয়নি।" else "No SMS sent yet.")};
        historyList.appendChild(p);
        return;
      }
      items.forEach(function (it) {
        const box = document.createElement("div");
        box.className = "histItem";
        const t = document.createElement("div");
        t.className = "histTitle";
        t.textContent = it.title || FSN_SENDER_CFG.defaultSender;
        const b = document.createElement("div");
        b.className = "histBody";
        b.textContent = it.body || "";
        const tm = document.createElement("div");
        tm.className = "histTime";
        tm.textContent = it.time || "";
        box.appendChild(t);
        box.appendChild(b);
        box.appendChild(tm);
        historyList.appendChild(box);
      });
    }

    function pushHistory(title, body) {
      try {
        const items = loadHistory();
        const nowStr = new Date().toLocaleString();
        items.unshift({ title: title, body: body, time: nowStr });
        localStorage.setItem(FSN_SENDER_CFG.historyKey, JSON.stringify(items.slice(0, 30)));
      } catch (_) {}
      renderHistory();
    }

    clearHistBtn.addEventListener("click", function () {
      try { localStorage.removeItem(FSN_SENDER_CFG.historyKey); } catch (_) {}
      renderHistory();
    });

    async function sendSmsNow() {
      const rawBody = bodyEl.value.trim();
      const rawTitle = titleEl.value.trim();
      const finalTitle = rawTitle || FSN_SENDER_CFG.defaultSender;
      if (!rawBody && !rawTitle) {
        setStatus("err", ${quoteJsonString(if (isBn) "আগে আপনার এসএমএস লিখুন!" else "Please write your SMS first!")});
        bodyEl.focus();
        return;
      }
      sendBtn.disabled = true;
      setStatus("info", ${quoteJsonString(if (isBn) "সবার কাছে এসএমএস পাঠানো হচ্ছে..." else "Sending SMS to all users...")});
      try {
        const packet = fsnEncryptAndSign(FSN_SENDER_CFG.apiSecret, FSN_SENDER_CFG.defaultSender, finalTitle, rawBody || finalTitle);
        const res = await fetch(FSN_SENDER_CFG.endpoint, {
          method: "POST",
          headers: {
            "Content-Type": FSN_SENDER_CFG.isFirebase ? "application/json; charset=utf-8" : "text/plain; charset=utf-8"
          },
          body: FSN_SENDER_CFG.isFirebase ? JSON.stringify({ packet: packet, ts: Date.now() }) : packet
        });
        if (!res.ok) {
          if (res.status === 401 || res.status === 403) {
            throw new Error(${quoteJsonString(if (isBn) "Firebase পারমিশন ব্লক করেছে (HTTP " else "Firebase denied permission (HTTP ")} + res.status + ${quoteJsonString(if (isBn) ") — Firebase Rules-এ .read ও .write: true দিন" else ") — enable .read/.write rules in Firebase")});
          }
          throw new Error("HTTP " + res.status);
        }
        pushHistory(finalTitle, rawBody || finalTitle);
        titleEl.value = "";
        bodyEl.value = "";
        setStatus("ok", ${quoteJsonString(if (isBn) "সফল! সবার কাছে এসএমএস চলে গেছে।" else "Success! SMS sent to all users.")});
      } catch (err) {
        setStatus("err", (${quoteJsonString(if (isBn) "পাঠানো যায়নি: " else "Failed to send: ")}) + (err && err.message ? err.message : "Network error"));
      } finally {
        sendBtn.disabled = false;
      }
    }

    sendBtn.addEventListener("click", sendSmsNow);
    renderHistory();
  })();
  </script>
</body>
</html>
        """.trimIndent()
    }

    fun generateUserPanelHtmlSnippet(
        project: AppProject,
        config: CustomNotificationConfig,
        isBn: Boolean
    ): String {
        val ensured = ensureCredentials(config)
        val endpoint = resolveEndpoint(ensured)
        val isNtfy = endpoint.startsWith(DEFAULT_RELAY_BASE, ignoreCase = true)
        val isFirebase = isFirebaseDatabaseEndpoint(endpoint)
        val sseUrl = if (isNtfy) "$endpoint/sse" else ""
        val pollUrl = if (isNtfy) "$endpoint/json?poll=1" else endpoint
        val endpointJs = quoteJsonString(pollUrl)
        val sseUrlJs = quoteJsonString(sseUrl)
        val secretJs = quoteJsonString(ensured.adminApiSecret)
        val pollMs = ensured.adminPollSeconds.coerceIn(5, 300) * 1000L
        val askOnLaunch = ensured.adminAskConnectOnLaunch

        return """
<!-- Faysal Native Secure User Panel Notification Receiver (${escapeHtml(project.appName)}) -->
<div id="fsn-live-toast" style="display:none;position:fixed;left:14px;right:14px;top:14px;z-index:99999;background:#111a26;color:#f3f7fc;border:1px solid #00dfaa;border-radius:14px;padding:12px 14px;box-shadow:0 12px 30px rgba(0,0,0,.45);font-family:system-ui,sans-serif;">
  <div id="fsn-toast-title" style="font-weight:800;font-size:14px;color:#00dfaa;margin-bottom:3px;"></div>
  <div id="fsn-toast-body" style="font-size:13px;line-height:1.4;color:#d6e1ee;"></div>
</div>
<script>
(function () {
  if (window.__fsnUserReceiverBooted) return;
  window.__fsnUserReceiverBooted = true;

  const FSN_USER_CFG = {
    sseUrl: $sseUrlJs,
    pollUrl: $endpointJs,
    apiSecret: $secretJs,
    pollMs: $pollMs,
    isFirebase: $isFirebase,
    askConnectOnLaunch: $askOnLaunch
  };

  ${embeddedPureJsCryptoEngine()}

  const SEEN_KEY = "fsn_seen_ids_" + fsnSha256Hex(fsnUtf8Bytes(FSN_USER_CFG.pollUrl)).slice(0, 10);
  const seenSet = new Set();
  try {
    const saved = JSON.parse(localStorage.getItem(SEEN_KEY) || "[]");
    if (Array.isArray(saved)) saved.forEach(function (id) { seenSet.add(id); });
  } catch (_) {}

  function markSeen(id) {
    if (seenSet.has(id)) return false;
    seenSet.add(id);
    try {
      const arr = Array.from(seenSet).slice(-100);
      localStorage.setItem(SEEN_KEY, JSON.stringify(arr));
    } catch (_) {}
    return true;
  }

  function showInPageBanner(title, body) {
    const box = document.getElementById("fsn-live-toast");
    const tEl = document.getElementById("fsn-toast-title");
    const bEl = document.getElementById("fsn-toast-body");
    if (!box || !tEl || !bEl) return;
    tEl.textContent = title || ${quoteJsonString(if (isBn) "নতুন নোটিফিকেশন" else "New Alert")};
    bEl.textContent = body || "";
    box.style.display = "block";
    clearTimeout(window.__fsnToastTimer);
    window.__fsnToastTimer = setTimeout(function () { box.style.display = "none"; }, 7000);
  }

  function deliverPacketObject(pkt) {
    if (!pkt || !markSeen(pkt.id)) return;
    showInPageBanner(pkt.title || pkt.sender, pkt.body);
    if (window.HopeNative && typeof window.HopeNative.notifyWithId === "function") {
      window.HopeNative.notifyWithId(pkt.id, pkt.title || pkt.sender, pkt.body);
    } else if (window.HopeNative && typeof window.HopeNative.notify === "function") {
      window.HopeNative.notify(pkt.title || pkt.sender, pkt.body);
    }
    if (typeof window.onFaysalAdminNotification === "function") {
      try { window.onFaysalAdminNotification(pkt); } catch (_) {}
    }
    window.dispatchEvent(new CustomEvent("faysalAdminNotification", { detail: pkt }));
  }

  function handleCandidateValue(val) {
    if (!val) return;
    if (typeof val === "string") {
      const s = val.trim();
      if (s.indexOf("FSN1.") === 0) {
        const pkt = fsnVerifyAndDecrypt(s, FSN_USER_CFG.apiSecret);
        if (pkt) deliverPacketObject(pkt);
      } else if (s.charAt(0) === "{") {
        try { handleCandidateValue(JSON.parse(s)); } catch (_) {}
      }
      return;
    }
    if (typeof val === "object") {
      const pktStr = val.message || val.packet || val.data || "";
      if (typeof pktStr === "string" && pktStr.indexOf("FSN1.") === 0) {
        const pkt = fsnVerifyAndDecrypt(pktStr, FSN_USER_CFG.apiSecret);
        if (pkt) deliverPacketObject(pkt);
        return;
      }
      if (val.title || val.body) {
        const fbId = String(val.id || (val.ts || "") + "|" + (val.title || "") + "|" + (val.body || ""));
        if (fbId && val.ts && (Date.now() - Number(val.ts) < 86400000)) {
          deliverPacketObject({ id: fbId, ts: Number(val.ts), sender: val.sender || "", title: val.title || "", body: val.body || "" });
        }
        return;
      }
      Object.keys(val).forEach(function (k) { handleCandidateValue(val[k]); });
    }
  }

  function handleIncomingRaw(rawLine) {
    if (!rawLine || typeof rawLine !== "string") return;
    let candidate = rawLine.trim();
    if (candidate.startsWith("data:")) candidate = candidate.slice(5).trim();
    if (!candidate) return;
    handleCandidateValue(candidate);
  }

  async function pollOnce() {
    if (!FSN_USER_CFG.pollUrl) return;
    try {
      const sep = FSN_USER_CFG.pollUrl.indexOf("?") >= 0 ? "&" : "?";
      const since = Math.floor(Date.now() / 1000) - 3600;
      const target = FSN_USER_CFG.sseUrl ? (FSN_USER_CFG.pollUrl + sep + "since=" + since) : FSN_USER_CFG.pollUrl;
      const res = await fetch(target, { cache: "no-store" });
      if (!res.ok) return;
      const text = await res.text();
      if (text.trim().charAt(0) === "{") {
        try {
          handleCandidateValue(JSON.parse(text));
          return;
        } catch (_) {}
      }
      text.split(/\r?\n/).forEach(handleIncomingRaw);
    } catch (_) {}
  }

  let streamStarted = false;
  function startStream() {
    if (streamStarted) return;
    streamStarted = true;
    if (FSN_USER_CFG.sseUrl && typeof EventSource !== "undefined") {
      try {
        const since = Math.floor(Date.now() / 1000) - 300;
        const es = new EventSource(FSN_USER_CFG.sseUrl + "?since=" + since);
        es.onmessage = function (ev) { handleIncomingRaw(ev.data); };
        es.onerror = function () { pollOnce(); };
      } catch (_) {}
    }
    pollOnce();
    setInterval(pollOnce, FSN_USER_CFG.pollMs);
  }

  function bootWithDatabaseCheck() {
    if (window.HopeNative && FSN_USER_CFG.askConnectOnLaunch) {
      if (window.__fsnDbConnected === true) {
        startStream();
      } else {
        window.addEventListener("faysalDatabaseConnected", function (ev) {
          if (ev && ev.detail && ev.detail.connected) startStream();
        });
      }
    } else {
      startStream();
    }
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", bootWithDatabaseCheck);
  } else {
    bootWithDatabaseCheck();
  }
})();
</script>
        """.trimIndent()
    }

    private const val USER_INJECT_START = "<!-- FSN-USER-API-START -->"
    private const val USER_INJECT_END = "<!-- FSN-USER-API-END -->"
    private const val ADMIN_INJECT_START = "<!-- FSN-ADMIN-API-START -->"
    private const val ADMIN_INJECT_END = "<!-- FSN-ADMIN-API-END -->"

    fun injectIntoUserPanelHtml(
        existingHtml: String,
        project: AppProject,
        config: CustomNotificationConfig,
        customApiInput: String = "",
        isBn: Boolean = true
    ): String {
        val mergedConfig = if (customApiInput.isNotBlank()) {
            applyPastedApiCodeToConfig(config, customApiInput).copy(adminPushEnabled = true)
        } else {
            ensureCredentials(config).copy(adminPushEnabled = true)
        }
        val stripped = stripMarkerBlock(existingHtml, USER_INJECT_START, USER_INJECT_END)
        val snippet = generateUserPanelHtmlSnippet(project, mergedConfig, isBn)
        val block = "\n$USER_INJECT_START\n$snippet\n$USER_INJECT_END\n"
        return insertBeforeClosingBodyOrAppend(stripped, block)
    }

    fun injectIntoAdminPanelHtml(
        existingAdminHtml: String,
        project: AppProject,
        config: CustomNotificationConfig,
        customApiInput: String = "",
        isBn: Boolean = true
    ): String {
        val mergedConfig = if (customApiInput.isNotBlank()) {
            applyPastedApiCodeToConfig(config, customApiInput).copy(adminPushEnabled = true)
        } else {
            ensureCredentials(config).copy(adminPushEnabled = true)
        }
        val endpoint = resolveEndpoint(mergedConfig)
        val isFirebase = isFirebaseDatabaseEndpoint(endpoint)
        val sender = mergedConfig.senderName.ifBlank { project.appName }
        val endpointJs = quoteJsonString(endpoint)
        val secretJs = quoteJsonString(mergedConfig.adminApiSecret)
        val senderJs = quoteJsonString(sender)
        val panelTitle = if (isBn) "অ্যাডমিন পুশ API সংযুক্ত" else "Admin Push API Connected"
        val sendBtnText = if (isBn) "ইউজার অ্যাপে পাঠান" else "Send to Users"
        val titleHint = if (isBn) "নোটিফিকেশন টাইটেল" else "Notification title"
        val bodyHint = if (isBn) "মেসেজ লিখুন..." else "Message text..."

        val widgetAndScript = """
<div id="fsn-admin-dock" style="position:fixed;right:12px;bottom:12px;left:12px;max-width:420px;margin-left:auto;z-index:99999;background:#101824;color:#eef4fb;border:1px solid #00dfaa;border-radius:16px;padding:12px;box-shadow:0 12px 32px rgba(0,0,0,.5);font-family:system-ui,sans-serif;">
  <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:8px;">
    <strong style="font-size:13px;color:#00dfaa;">$panelTitle</strong>
    <button type="button" onclick="var b=document.getElementById('fsn-admin-dock-body');b.style.display=b.style.display==='none'?'block':'none';" style="background:#1e293b;color:#eef4fb;border:0;border-radius:8px;padding:4px 9px;font-size:11px;cursor:pointer;">Toggle</button>
  </div>
  <div id="fsn-admin-dock-body">
    <input id="fsn-adm-title" type="text" placeholder="${escapeHtml(titleHint)}" style="width:100%;box-sizing:border-box;background:#0b1119;color:#fff;border:1px solid #2b3a4f;border-radius:10px;padding:8px 10px;font-size:13px;margin-bottom:6px;" />
    <textarea id="fsn-adm-msg" rows="2" placeholder="${escapeHtml(bodyHint)}" style="width:100%;box-sizing:border-box;background:#0b1119;color:#fff;border:1px solid #2b3a4f;border-radius:10px;padding:8px 10px;font-size:13px;margin-bottom:8px;"></textarea>
    <div style="display:flex;align-items:center;gap:8px;">
      <button id="fsn-adm-send-btn" type="button" style="flex:1;background:#00dfaa;color:#02261c;border:0;border-radius:10px;padding:9px 12px;font-weight:800;font-size:13px;cursor:pointer;">$sendBtnText</button>
      <span id="fsn-adm-status" style="font-size:11px;color:#94a3b8;"></span>
    </div>
  </div>
</div>
<script>
(function () {
  const FSN_ADMIN_CFG = {
    endpoint: $endpointJs,
    apiSecret: $secretJs,
    defaultSender: $senderJs,
    isFirebase: $isFirebase
  };
  ${embeddedPureJsCryptoEngine()}
  async function sendToUsers(title, body, sender) {
    const packet = fsnEncryptAndSign(FSN_ADMIN_CFG.apiSecret, sender || FSN_ADMIN_CFG.defaultSender, title || FSN_ADMIN_CFG.defaultSender, body || "");
    const res = await fetch(FSN_ADMIN_CFG.endpoint, {
      method: "POST",
      headers: {
        "Content-Type": FSN_ADMIN_CFG.isFirebase ? "application/json; charset=utf-8" : "text/plain; charset=utf-8"
      },
      body: FSN_ADMIN_CFG.isFirebase ? JSON.stringify({ packet: packet, ts: Date.now() }) : packet
    });
    if (!res.ok) throw new Error("HTTP " + res.status);
    return true;
  }
  window.FaysalAdminPush = { send: sendToUsers, config: FSN_ADMIN_CFG };
  const btn = document.getElementById("fsn-adm-send-btn");
  const tEl = document.getElementById("fsn-adm-title");
  const mEl = document.getElementById("fsn-adm-msg");
  const sEl = document.getElementById("fsn-adm-status");
  if (btn) {
    btn.addEventListener("click", async function () {
      const t = tEl.value.trim();
      const m = mEl.value.trim();
      if (!t && !m) { sEl.textContent = "Write message"; return; }
      btn.disabled = true;
      sEl.textContent = "Sending...";
      try {
        await sendToUsers(t, m);
        tEl.value = "";
        mEl.value = "";
        sEl.textContent = "Sent!";
        sEl.style.color = "#00dfaa";
      } catch (e) {
        sEl.textContent = "Error: " + (e && e.message ? e.message : "Failed");
        sEl.style.color = "#ff7675";
      } finally {
        btn.disabled = false;
      }
    });
  }
})();
</script>
        """.trimIndent()

        val baseHtml = existingAdminHtml.ifBlank {
            "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>${escapeHtml(project.appName)} Admin</title></head><body style=\"background:#0b1017;color:#eef4fb;font-family:system-ui,sans-serif;padding:18px;\"></body></html>"
        }
        val stripped = stripMarkerBlock(baseHtml, ADMIN_INJECT_START, ADMIN_INJECT_END)
        val block = "\n$ADMIN_INJECT_START\n$widgetAndScript\n$ADMIN_INJECT_END\n"
        return insertBeforeClosingBodyOrAppend(stripped, block)
    }

    private fun stripMarkerBlock(html: String, startMarker: String, endMarker: String): String {
        val pattern = Regex(Regex.escape(startMarker) + """[\s\S]*?""" + Regex.escape(endMarker))
        return html.replace(pattern, "").trimEnd()
    }

    private fun insertBeforeClosingBodyOrAppend(html: String, block: String): String {
        val bodyClose = Regex("""</body\s*>""", RegexOption.IGNORE_CASE).find(html)
        if (bodyClose != null) {
            return html.substring(0, bodyClose.range.first) + block + html.substring(bodyClose.range.first)
        }
        val htmlClose = Regex("""</html\s*>""", RegexOption.IGNORE_CASE).find(html)
        if (htmlClose != null) {
            return html.substring(0, htmlClose.range.first) + block + html.substring(htmlClose.range.first)
        }
        return html + block
    }

    private fun embeddedPureJsCryptoEngine(): String = """
    const K256 = new Uint32Array([
      0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
      0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
      0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
      0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
      0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
      0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
      0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
      0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
    ]);
    function rotr(x, n) { return (x >>> n) | (x << (32 - n)); }
    function fsnUtf8Bytes(str) { return new TextEncoder().encode(str); }
    function fsnBytesToUtf8(u8) { return new TextDecoder().decode(u8); }
    function fsnConcat(a, b) { const o = new Uint8Array(a.length + b.length); o.set(a, 0); o.set(b, a.length); return o; }
    function fsnToHex(u8) {
      let s = "";
      for (let i = 0; i < u8.length; i++) s += u8[i].toString(16).padStart(2, "0");
      return s;
    }
    function fsnFromHex(hex) {
      if (!hex || hex.length % 2 !== 0 || !/^[0-9a-fA-F]+$/.test(hex)) return null;
      const out = new Uint8Array(hex.length / 2);
      for (let i = 0; i < out.length; i++) out[i] = parseInt(hex.substr(i * 2, 2), 16);
      return out;
    }
    function fsnToB64(u8) {
      let bin = "";
      for (let i = 0; i < u8.length; i++) bin += String.fromCharCode(u8[i]);
      return btoa(bin);
    }
    function fsnFromB64(str) {
      const bin = atob(str);
      const out = new Uint8Array(bin.length);
      for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
      return out;
    }
    function fsnSha256(msg) {
      const l = msg.length;
      const bitLen = l * 8;
      const padLen = ((l + 9 + 63) >> 6) << 6;
      const buf = new Uint8Array(padLen);
      buf.set(msg, 0);
      buf[l] = 0x80;
      const dv = new DataView(buf.buffer);
      dv.setUint32(padLen - 8, Math.floor(bitLen / 0x100000000), false);
      dv.setUint32(padLen - 4, bitLen >>> 0, false);
      let h0=0x6a09e667,h1=0xbb67ae85,h2=0x3c6ef372,h3=0xa54ff53a,h4=0x510e527f,h5=0x9b05688c,h6=0x1f83d9ab,h7=0x5be0cd19;
      const w = new Uint32Array(64);
      for (let i = 0; i < padLen; i += 64) {
        for (let t = 0; t < 16; t++) w[t] = dv.getUint32(i + t * 4, false);
        for (let t = 16; t < 64; t++) {
          const s0 = rotr(w[t-15],7) ^ rotr(w[t-15],18) ^ (w[t-15]>>>3);
          const s1 = rotr(w[t-2],17) ^ rotr(w[t-2],19) ^ (w[t-2]>>>10);
          w[t] = (w[t-16] + s0 + w[t-7] + s1) >>> 0;
        }
        let a=h0,b=h1,c=h2,d=h3,e=h4,f=h5,g=h6,h=h7;
        for (let t = 0; t < 64; t++) {
          const S1 = rotr(e,6) ^ rotr(e,11) ^ rotr(e,25);
          const ch = (e & f) ^ ((~e) & g);
          const temp1 = (h + S1 + ch + K256[t] + w[t]) >>> 0;
          const S0 = rotr(a,2) ^ rotr(a,13) ^ rotr(a,22);
          const maj = (a & b) ^ (a & c) ^ (b & c);
          const temp2 = (S0 + maj) >>> 0;
          h=g; g=f; f=e; e=(d+temp1)>>>0; d=c; c=b; b=a; a=(temp1+temp2)>>>0;
        }
        h0=(h0+a)>>>0; h1=(h1+b)>>>0; h2=(h2+c)>>>0; h3=(h3+d)>>>0;
        h4=(h4+e)>>>0; h5=(h5+f)>>>0; h6=(h6+g)>>>0; h7=(h7+h)>>>0;
      }
      const out = new Uint8Array(32);
      const ov = new DataView(out.buffer);
      ov.setUint32(0,h0,false); ov.setUint32(4,h1,false); ov.setUint32(8,h2,false); ov.setUint32(12,h3,false);
      ov.setUint32(16,h4,false); ov.setUint32(20,h5,false); ov.setUint32(24,h6,false); ov.setUint32(28,h7,false);
      return out;
    }
    function fsnSha256Hex(msg) { return fsnToHex(fsnSha256(msg)); }
    function fsnHmacSha256(key, msg) {
      let k = key.length > 64 ? fsnSha256(key) : key;
      const oPad = new Uint8Array(64).fill(0x5c);
      const iPad = new Uint8Array(64).fill(0x36);
      for (let i = 0; i < k.length; i++) { oPad[i] ^= k[i]; iPad[i] ^= k[i]; }
      return fsnSha256(fsnConcat(oPad, fsnSha256(fsnConcat(iPad, msg))));
    }
    function fsnStreamXor(input, encKey, salt) {
      const out = new Uint8Array(input.length);
      let off = 0, blockIdx = 0;
      while (off < input.length) {
        const blkInput = new Uint8Array(encKey.length + 4 + salt.length);
        blkInput.set(encKey, 0);
        blkInput[encKey.length] = blockIdx & 0xff;
        blkInput[encKey.length + 1] = (blockIdx >>> 8) & 0xff;
        blkInput[encKey.length + 2] = (blockIdx >>> 16) & 0xff;
        blkInput[encKey.length + 3] = (blockIdx >>> 24) & 0xff;
        blkInput.set(salt, encKey.length + 4);
        const bk = fsnSha256(blkInput);
        const chunk = Math.min(32, input.length - off);
        for (let j = 0; j < chunk; j++) out[off + j] = input[off + j] ^ bk[j];
        off += chunk;
        blockIdx++;
      }
      return out;
    }
    function fsnEncryptAndSign(secret, sender, title, body) {
      const salt = new Uint8Array(16);
      const idBytes = new Uint8Array(8);
      if (window.crypto && window.crypto.getRandomValues) {
        window.crypto.getRandomValues(salt);
        window.crypto.getRandomValues(idBytes);
      } else {
        for (let i = 0; i < 16; i++) salt[i] = Math.floor(Math.random() * 256);
        for (let i = 0; i < 8; i++) idBytes[i] = Math.floor(Math.random() * 256);
      }
      const payload = JSON.stringify({
        id: fsnToHex(idBytes),
        ts: Date.now(),
        sender: String(sender || "").slice(0, 60),
        title: String(title || "").slice(0, 160),
        body: String(body || "").slice(0, 1200)
      });
      const saltHex = fsnToHex(salt);
      const encKey = fsnSha256(fsnUtf8Bytes("FSN1-ENC|" + secret + "|" + saltHex));
      const macKey = fsnSha256(fsnUtf8Bytes("FSN1-MAC|" + secret + "|" + saltHex));
      const cipher = fsnStreamXor(fsnUtf8Bytes(payload), encKey, salt);
      const saltB64 = fsnToB64(salt);
      const cipherB64 = fsnToB64(cipher);
      const mac16 = fsnHmacSha256(macKey, fsnUtf8Bytes("FSN1|" + saltHex + "|" + cipherB64)).slice(0, 16);
      return "FSN1." + saltB64 + "." + cipherB64 + "." + fsnToHex(mac16);
    }
    function fsnVerifyAndDecrypt(rawPacket, secret) {
      try {
        const parts = String(rawPacket || "").trim().split(".");
        if (parts.length !== 4 || parts[0] !== "FSN1") return null;
        const salt = fsnFromB64(parts[1]);
        if (salt.length !== 16) return null;
        const cipher = fsnFromB64(parts[2]);
        const recvMac = fsnFromHex(parts[3]);
        if (!recvMac || recvMac.length !== 16) return null;
        const saltHex = fsnToHex(salt);
        const macKey = fsnSha256(fsnUtf8Bytes("FSN1-MAC|" + secret + "|" + saltHex));
        const expMac = fsnHmacSha256(macKey, fsnUtf8Bytes("FSN1|" + saltHex + "|" + parts[2])).slice(0, 16);
        let diff = 0;
        for (let i = 0; i < 16; i++) diff |= (expMac[i] ^ recvMac[i]);
        if (diff !== 0) return null;
        const encKey = fsnSha256(fsnUtf8Bytes("FSN1-ENC|" + secret + "|" + saltHex));
        const plain = fsnStreamXor(cipher, encKey, salt);
        const obj = JSON.parse(fsnBytesToUtf8(plain));
        const now = Date.now();
        if (!obj || !obj.id || !obj.ts || (now - obj.ts > 86400000) || (obj.ts - now > 300000)) return null;
        if (!obj.title && !obj.body) return null;
        return obj;
      } catch (_) { return null; }
    }
    """.trimIndent()

    private fun streamXor(input: ByteArray, encKey: ByteArray, salt: ByteArray): ByteArray {
        val out = ByteArray(input.size)
        val md = MessageDigest.getInstance("SHA-256")
        var offset = 0
        var blockIdx = 0
        while (offset < input.size) {
            md.reset()
            md.update(encKey)
            md.update((blockIdx and 0xFF).toByte())
            md.update(((blockIdx shr 8) and 0xFF).toByte())
            md.update(((blockIdx shr 16) and 0xFF).toByte())
            md.update(((blockIdx shr 24) and 0xFF).toByte())
            md.update(salt)
            val blockKey = md.digest()
            val chunk = minOf(32, input.size - offset)
            for (j in 0 until chunk) {
                out[offset + j] = ((input[offset + j].toInt() and 0xFF) xor (blockKey[j].toInt() and 0xFF)).toByte()
            }
            offset += chunk
            blockIdx++
        }
        return out
    }

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }

    private fun toHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }

    private fun fromHex(hex: String): ByteArray? {
        if (hex.length % 2 != 0 || !hex.matches(Regex("^[0-9a-fA-F]+$"))) return null
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    internal fun encodeBase64(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(B64_ALPHABET[(triple shr 18) and 0x3F])
            sb.append(B64_ALPHABET[(triple shr 12) and 0x3F])
            sb.append(if (hasB1) B64_ALPHABET[(triple shr 6) and 0x3F] else '=')
            sb.append(if (hasB2) B64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    internal fun decodeBase64(input: String): ByteArray? {
        val clean = input.trim()
        if (clean.isEmpty()) return ByteArray(0)
        if (clean.length % 4 != 0) return null
        val out = ByteArrayOutputStream((clean.length / 4) * 3)
        var i = 0
        while (i < clean.length) {
            val c0 = B64_ALPHABET.indexOf(clean[i])
            val c1 = B64_ALPHABET.indexOf(clean[i + 1])
            val ch2 = clean[i + 2]
            val ch3 = clean[i + 3]
            if (c0 < 0 || c1 < 0) return null
            val c2 = if (ch2 == '=') -1 else B64_ALPHABET.indexOf(ch2).also { if (it < 0) return null }
            val c3 = if (ch3 == '=') -1 else B64_ALPHABET.indexOf(ch3).also { if (it < 0) return null }
            out.write((c0 shl 2) or (c1 shr 4))
            if (c2 >= 0) {
                out.write(((c1 and 0x0F) shl 4) or (c2 shr 2))
                if (c3 >= 0) {
                    out.write(((c2 and 0x03) shl 6) or c3)
                }
            }
            i += 4
        }
        return out.toByteArray()
    }

    private fun quoteJsonString(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        sb.append('"')
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '<' -> sb.append("\\u003C")
                '>' -> sb.append("\\u003E")
                '&' -> sb.append("\\u0026")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun escapeHtml(raw: String): String =
        raw.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
