package com.example.engine

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Multi-layer device quota & license ledger that persists Free/Premium usage
 * across project deletions and APK uninstall/reinstall without requiring broad
 * storage permissions:
 *  1) Internal backup-included sealed file (`filesDir/fn_device_quota.sec`)
 *  2) Scoped `MediaStore.Downloads` hidden record (API 29+, zero permissions)
 *  3) One-way SHA-256 `ANDROID_ID` + stable device hardware fingerprint HTTPS ledger sync
 */
object DeviceQuotaGuard {

    private const val INTERNAL_FILE_NAME = "fn_device_quota.sec"
    private const val SHARED_DISPLAY_NAME = ".faysal_native_sync.dat"
    private const val SHARED_REL_DIR = "Download/.FaysalNative"
    private const val PACKET_PREFIX = "FSQ1"
    private const val REMOTE_RELAY_BASE = "https://ntfy.sh"

    @Volatile
    private var cachedDeviceAnchor: String? = null

    fun getDeviceAnchor(context: Context): String {
        cachedDeviceAnchor?.let { return it }
        val appCtx = context.applicationContext
        val androidId = runCatching {
            @SuppressLint("HardwareIds")
            Settings.Secure.getString(appCtx.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()

        val hardwareProfile = listOf(
            Build.BOARD,
            Build.BRAND,
            Build.DEVICE,
            Build.HARDWARE,
            Build.MANUFACTURER,
            Build.MODEL,
            Build.PRODUCT
        ).joinToString("|")

        val seed = "${appCtx.packageName}|FSN_DEV_QUOTA_V2|$androidId|$hardwareProfile"
        val hash = sha256Hex(seed).take(32)
        cachedDeviceAnchor = hash
        return hash
    }

    fun sealState(
        state: SubscriptionState,
        packageName: String,
        deviceAnchor: String
    ): String {
        val payload = buildJsonObject {
            put("dev", deviceAnchor)
            put("pa", state.premiumActivatedAtMs)
            put("pe", state.premiumExpiresAtMs)
            put("fp", state.freeProjectsCreatedEver)
            put("fe", state.freeExportsUsed)
            put("ppu", state.premiumProjectsUsed)
            put("peu", state.premiumExportsUsed)
            put("hp", state.hasEverHadPremium)
            put("lk", state.lastKnownTimeMs)
        }.toString()
        val payloadB64 = AdminNotificationApi.encodeBase64(payload.toByteArray(Charsets.UTF_8))
        val macKey = sha256Bytes("FSQ1_SEAL|$packageName|$deviceAnchor")
        val mac16 = hmacSha256(macKey, "$PACKET_PREFIX|$deviceAnchor|$payloadB64".toByteArray(Charsets.UTF_8))
            .copyOf(16)
        val macHex = mac16.joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }
        return "$PACKET_PREFIX.$payloadB64.$macHex"
    }

    fun unsealState(
        rawEnvelope: String,
        packageName: String,
        deviceAnchor: String
    ): SubscriptionState? = runCatching {
        val trimmed = rawEnvelope.trim()
        val parts = trimmed.split('.')
        if (parts.size != 3 || parts[0] != PACKET_PREFIX) return null
        val payloadB64 = parts[1]
        val receivedMac = parts[2]
        if (receivedMac.length != 32) return null

        val macKey = sha256Bytes("FSQ1_SEAL|$packageName|$deviceAnchor")
        val expectedBytes = hmacSha256(
            macKey,
            "$PACKET_PREFIX|$deviceAnchor|$payloadB64".toByteArray(Charsets.UTF_8)
        ).copyOf(16)
        val expectedHex = expectedBytes.joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }
        if (!MessageDigest.isEqual(
                expectedHex.toByteArray(Charsets.UTF_8),
                receivedMac.lowercase(Locale.US).toByteArray(Charsets.UTF_8)
            )
        ) {
            return null
        }

        val plainBytes = AdminNotificationApi.decodeBase64(payloadB64) ?: return null
        val json = Json.parseToJsonElement(String(plainBytes, Charsets.UTF_8)).jsonObject
        if (json["dev"]?.jsonPrimitive?.contentOrNull != deviceAnchor) return null

        SubscriptionState(
            premiumActivatedAtMs = json["pa"]?.jsonPrimitive?.longOrNull ?: 0L,
            premiumExpiresAtMs = json["pe"]?.jsonPrimitive?.longOrNull ?: 0L,
            freeProjectsCreatedEver = (json["fp"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0),
            freeExportsUsed = (json["fe"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0),
            premiumProjectsUsed = (json["ppu"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0),
            premiumExportsUsed = (json["peu"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0),
            hasEverHadPremium = json["hp"]?.jsonPrimitive?.booleanOrNull ?: false,
            lastKnownTimeMs = json["lk"]?.jsonPrimitive?.longOrNull ?: 0L
        )
    }.getOrNull()

    suspend fun loadLocalAndSharedRecords(
        context: Context,
        current: SubscriptionState
    ): SubscriptionState = withContext(Dispatchers.IO) {
        val anchor = getDeviceAnchor(context)
        val pkg = context.packageName
        var merged = current

        // 1. Backup-included internal quota file
        runCatching {
            val internalFile = File(context.filesDir, INTERNAL_FILE_NAME)
            if (internalFile.exists()) {
                unsealState(internalFile.readText(Charsets.UTF_8), pkg, anchor)?.let {
                    merged = merged.mergeWith(it)
                }
            }
        }

        // 2. Scoped MediaStore.Downloads / public Downloads marker
        runCatching {
            readSharedDeviceFile(context)?.let { raw ->
                unsealState(raw, pkg, anchor)?.let {
                    merged = merged.mergeWith(it)
                }
            }
        }

        merged
    }

    suspend fun saveLocalAndSharedRecords(
        context: Context,
        state: SubscriptionState
    ) = withContext(Dispatchers.IO) {
        val anchor = getDeviceAnchor(context)
        val sealed = sealState(state, context.packageName, anchor)

        runCatching {
            File(context.filesDir, INTERNAL_FILE_NAME).writeText(sealed, Charsets.UTF_8)
        }
        runCatching {
            writeSharedDeviceFile(context, sealed)
        }
    }

    suspend fun pullRemoteDeviceRecord(
        context: Context,
        current: SubscriptionState
    ): SubscriptionState = withContext(Dispatchers.IO) {
        val anchor = getDeviceAnchor(context)
        val topic = "fsnq_${anchor.take(24)}"
        val pollUrl = "$REMOTE_RELAY_BASE/$topic/json?poll=1&since=all"
        var merged = current

        runCatching {
            val conn = (URL(pollUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_500
                readTimeout = 3_500
                useCaches = false
                setRequestProperty("User-Agent", "FaysalNativeQuota/1.0")
            }
            try {
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    body.lineSequence().forEach { line ->
                        val trimmed = line.trim()
                        if (trimmed.startsWith("{")) {
                            val msg = runCatching {
                                Json.parseToJsonElement(trimmed).jsonObject["message"]
                                    ?.jsonPrimitive?.contentOrNull
                            }.getOrNull()
                            if (!msg.isNullOrBlank()) {
                                unsealState(msg, context.packageName, anchor)?.let { remoteState ->
                                    merged = merged.mergeWith(remoteState)
                                }
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
        merged
    }

    suspend fun pushRemoteDeviceRecord(
        context: Context,
        state: SubscriptionState
    ) = withContext(Dispatchers.IO) {
        val anchor = getDeviceAnchor(context)
        val topic = "fsnq_${anchor.take(24)}"
        val postUrl = "$REMOTE_RELAY_BASE/$topic"
        val sealed = sealState(state, context.packageName, anchor)

        runCatching {
            val conn = (URL(postUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 3_500
                readTimeout = 3_500
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                setRequestProperty("User-Agent", "FaysalNativeQuota/1.0")
            }
            try {
                conn.outputStream.use { out ->
                    out.write(sealed.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                conn.responseCode
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun readSharedDeviceFile(context: Context): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val existingUri = findMediaStoreUri(context)
            if (existingUri != null) {
                return runCatching {
                    context.contentResolver.openInputStream(existingUri)?.bufferedReader()?.use {
                        it.readText()
                    }
                }.getOrNull()
            }
        }
        @Suppress("DEPRECATION")
        val legacyDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            ".FaysalNative"
        )
        val legacyFile = File(legacyDir, SHARED_DISPLAY_NAME)
        return if (legacyFile.exists() && legacyFile.canRead()) {
            runCatching { legacyFile.readText(Charsets.UTF_8) }.getOrNull()
        } else {
            null
        }
    }

    private fun writeSharedDeviceFile(context: Context, content: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val existingUri = findMediaStoreUri(context)
            val targetUri = existingUri ?: run {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, SHARED_DISPLAY_NAME)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, SHARED_REL_DIR)
                }
                resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            }
            if (targetUri != null) {
                resolver.openOutputStream(targetUri, "wt")?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
            }
            return
        }
        @Suppress("DEPRECATION")
        val legacyDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            ".FaysalNative"
        )
        if (!legacyDir.exists()) legacyDir.mkdirs()
        File(legacyDir, SHARED_DISPLAY_NAME).writeText(content, Charsets.UTF_8)
    }

    private fun findMediaStoreUri(context: Context): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
        val args = arrayOf(SHARED_DISPLAY_NAME)
        return runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString())
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun sha256Bytes(input: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))

    private fun sha256Hex(input: String): String =
        sha256Bytes(input).joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }
}
