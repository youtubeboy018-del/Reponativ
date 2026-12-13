package com.example.engine

import com.example.model.AppProject
import com.example.model.PermissionCatalog
import com.example.model.ScreenOrientationMode
import com.example.model.SourceLanguage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin Android Binary XML (AXML / ResXMLTree) compiler.
 * Produces binary AndroidManifest.xml understood directly by Android PackageParser and aapt2.
 */
object BinaryManifestCompiler {

    private const val RES_XML_TYPE: Short = 0x0003
    private const val RES_STRING_POOL_TYPE: Short = 0x0001
    private const val RES_XML_RESOURCE_MAP_TYPE: Short = 0x0180
    private const val RES_XML_START_NAMESPACE_TYPE: Short = 0x0100
    private const val RES_XML_END_NAMESPACE_TYPE: Short = 0x0101
    private const val RES_XML_START_ELEMENT_TYPE: Short = 0x0102
    private const val RES_XML_END_ELEMENT_TYPE: Short = 0x0103

    private const val TYPE_REFERENCE: Byte = 0x01
    private const val TYPE_STRING: Byte = 0x03
    private const val TYPE_INT_DEC: Byte = 0x10
    private const val TYPE_INT_HEX: Byte = 0x11
    private const val TYPE_INT_BOOLEAN: Byte = 0x12

    private const val ANDROID_NS_PREFIX = "android"
    private const val ANDROID_NS_URI = "http://schemas.android.com/apk/res/android"
    const val MIPMAP_IC_LAUNCHER_ID = 0x7f010000

    private val resourceAttrDefs = listOf(
        "theme" to 0x01010000,
        "label" to 0x01010001,
        "icon" to 0x01010002,
        "name" to 0x01010003,
        "exported" to 0x01010010,
        "screenOrientation" to 0x0101001e,
        "configChanges" to 0x0101001f,
        "minSdkVersion" to 0x0101020c,
        "versionCode" to 0x0101021b,
        "versionName" to 0x0101021c,
        "windowSoftInputMode" to 0x0101022b,
        "targetSdkVersion" to 0x01010270,
        "allowBackup" to 0x01010280,
        "usesCleartextTraffic" to 0x010104ec,
        "roundIcon" to 0x0101052c,
        "compileSdkVersion" to 0x01010572
    )

    private data class Attr(
        val nsUriIdx: Int,
        val nameIdx: Int,
        val rawValueIdx: Int,
        val dataType: Byte,
        val data: Int,
        val sortKey: Int
    )

    fun compileManifest(project: AppProject): ByteArray {
        val strings = mutableListOf<String>()
        val stringMap = linkedMapOf<String, Int>()

        fun intern(s: String): Int {
            return stringMap.getOrPut(s) {
                val idx = strings.size
                strings.add(s)
                idx
            }
        }

        // Indices 0..13 MUST match resourceAttrDefs exactly for RES_XML_RESOURCE_MAP_TYPE
        resourceAttrDefs.forEach { (attrName, _) -> intern(attrName) }
        val attrResIdByName = resourceAttrDefs.toMap()

        val nsPrefixIdx = intern(ANDROID_NS_PREFIX)
        val nsUriIdx = intern(ANDROID_NS_URI)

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

        val orientationInt = when (project.orientationMode) {
            ScreenOrientationMode.PORTRAIT -> 1
            ScreenOrientationMode.LANDSCAPE -> 0
            ScreenOrientationMode.SENSOR -> -1
        }

        val hasCustomNotifs = project.notificationConfig.enabled &&
            project.notificationConfig.messages.isNotEmpty()
        val hasAdminPush = project.notificationConfig.adminPushEnabled
        val permissionNames = buildList {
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

        val nodesBytes = ByteArrayOutputStream()
        var line = 1

        fun writeStartNamespace() {
            val buf = leBuffer(24)
            buf.putShort(RES_XML_START_NAMESPACE_TYPE)
            buf.putShort(16)
            buf.putInt(24)
            buf.putInt(line++)
            buf.putInt(-1)
            buf.putInt(nsPrefixIdx)
            buf.putInt(nsUriIdx)
            nodesBytes.write(buf.array())
        }

        fun writeEndNamespace() {
            val buf = leBuffer(24)
            buf.putShort(RES_XML_END_NAMESPACE_TYPE)
            buf.putShort(16)
            buf.putInt(24)
            buf.putInt(line++)
            buf.putInt(-1)
            buf.putInt(nsPrefixIdx)
            buf.putInt(nsUriIdx)
            nodesBytes.write(buf.array())
        }

        fun writeStartElement(tagName: String, attrs: List<Attr>) {
            val tagIdx = intern(tagName)
            val sorted = attrs.sortedBy { it.sortKey }
            val chunkSize = 36 + sorted.size * 20
            val buf = leBuffer(chunkSize)
            buf.putShort(RES_XML_START_ELEMENT_TYPE)
            buf.putShort(16)
            buf.putInt(chunkSize)
            buf.putInt(line++)
            buf.putInt(-1)
            buf.putInt(-1) // ns
            buf.putInt(tagIdx)
            buf.putShort(20) // attributeStart
            buf.putShort(20) // attributeSize
            buf.putShort(sorted.size.toShort())
            buf.putShort(0) // idIndex
            buf.putShort(0) // classIndex
            buf.putShort(0) // styleIndex
            sorted.forEach { a ->
                buf.putInt(a.nsUriIdx)
                buf.putInt(a.nameIdx)
                buf.putInt(a.rawValueIdx)
                buf.putShort(8) // value size
                buf.put(0) // res0
                buf.put(a.dataType)
                buf.putInt(a.data)
            }
            nodesBytes.write(buf.array())
        }

        fun writeEndElement(tagName: String) {
            val tagIdx = intern(tagName)
            val buf = leBuffer(24)
            buf.putShort(RES_XML_END_ELEMENT_TYPE)
            buf.putShort(16)
            buf.putInt(24)
            buf.putInt(line++)
            buf.putInt(-1)
            buf.putInt(-1)
            buf.putInt(tagIdx)
            nodesBytes.write(buf.array())
        }

        fun androidStrAttr(name: String, value: String): Attr {
            val nameIdx = intern(name)
            val valIdx = intern(value)
            return Attr(
                nsUriIdx = nsUriIdx,
                nameIdx = nameIdx,
                rawValueIdx = valIdx,
                dataType = TYPE_STRING,
                data = valIdx,
                sortKey = attrResIdByName[name] ?: Int.MAX_VALUE
            )
        }

        fun androidIntAttr(name: String, value: Int): Attr {
            val nameIdx = intern(name)
            return Attr(
                nsUriIdx = nsUriIdx,
                nameIdx = nameIdx,
                rawValueIdx = -1,
                dataType = TYPE_INT_DEC,
                data = value,
                sortKey = attrResIdByName[name] ?: Int.MAX_VALUE
            )
        }

        fun androidHexAttr(name: String, value: Int): Attr {
            val nameIdx = intern(name)
            return Attr(
                nsUriIdx = nsUriIdx,
                nameIdx = nameIdx,
                rawValueIdx = -1,
                dataType = TYPE_INT_HEX,
                data = value,
                sortKey = attrResIdByName[name] ?: Int.MAX_VALUE
            )
        }

        fun androidBoolAttr(name: String, value: Boolean): Attr {
            val nameIdx = intern(name)
            return Attr(
                nsUriIdx = nsUriIdx,
                nameIdx = nameIdx,
                rawValueIdx = -1,
                dataType = TYPE_INT_BOOLEAN,
                data = if (value) -1 else 0,
                sortKey = attrResIdByName[name] ?: Int.MAX_VALUE
            )
        }

        fun androidRefAttr(name: String, refId: Int): Attr {
            val nameIdx = intern(name)
            return Attr(
                nsUriIdx = nsUriIdx,
                nameIdx = nameIdx,
                rawValueIdx = -1,
                dataType = TYPE_REFERENCE,
                data = refId,
                sortKey = attrResIdByName[name] ?: Int.MAX_VALUE
            )
        }

        fun plainStrAttr(name: String, value: String): Attr {
            val nameIdx = intern(name)
            val valIdx = intern(value)
            return Attr(
                nsUriIdx = -1,
                nameIdx = nameIdx,
                rawValueIdx = valIdx,
                dataType = TYPE_STRING,
                data = valIdx,
                sortKey = Int.MAX_VALUE
            )
        }

        val safePackageName = sanitizePackageName(project.packageName, project.appName)
        val safeAppName = project.appName.trim().ifBlank { "Faysal Native App" }
        val safeVersionName = project.versionName.trim().ifBlank { "1.0.0" }
        val safeVersionCode = project.versionCode.coerceAtLeast(1)

        // Build XML tree
        writeStartNamespace()
        writeStartElement(
            "manifest",
            listOf(
                androidIntAttr("versionCode", safeVersionCode),
                androidStrAttr("versionName", safeVersionName),
                androidIntAttr("compileSdkVersion", 35),
                plainStrAttr("package", safePackageName)
            )
        )

        writeStartElement(
            "uses-sdk",
            listOf(
                androidIntAttr("minSdkVersion", 24),
                androidIntAttr("targetSdkVersion", 35)
            )
        )
        writeEndElement("uses-sdk")

        permissionNames.forEach { perm ->
            writeStartElement("uses-permission", listOf(androidStrAttr("name", perm)))
            writeEndElement("uses-permission")
        }

        // android.R.style.Theme_Material_NoActionBar (0x0103022E) or _Fullscreen (0x0103022F)
        val themeResId = if (project.fullscreenMode) 0x0103022F else 0x0103022E
        writeStartElement(
            "application",
            listOf(
                androidRefAttr("theme", themeResId),
                androidStrAttr("label", safeAppName),
                androidRefAttr("icon", MIPMAP_IC_LAUNCHER_ID),
                androidRefAttr("roundIcon", MIPMAP_IC_LAUNCHER_ID),
                androidBoolAttr("allowBackup", !hardenBackup),
                androidBoolAttr("usesCleartextTraffic", allowCleartext)
            )
        )

        writeStartElement(
            "activity",
            listOf(
                androidStrAttr("label", safeAppName),
                androidStrAttr("name", "com.faysalnative.runtime.NativeRuntimeActivity"),
                androidBoolAttr("exported", true),
                androidIntAttr("screenOrientation", orientationInt),
                // keyboard|keyboardHidden|orientation|screenLayout|screenSize|smallestScreenSize = 0x0DB0
                androidHexAttr("configChanges", 0x0DB0),
                // adjustResize (0x10)
                androidHexAttr("windowSoftInputMode", 0x10)
            )
        )

        writeStartElement("intent-filter", emptyList())
        writeStartElement("action", listOf(androidStrAttr("name", "android.intent.action.MAIN")))
        writeEndElement("action")
        writeStartElement("category", listOf(androidStrAttr("name", "android.intent.category.LAUNCHER")))
        writeEndElement("category")
        writeEndElement("intent-filter")

        writeEndElement("activity")

        if (hasCustomNotifs) {
            writeStartElement(
                "receiver",
                listOf(
                    androidStrAttr("name", "com.faysalnative.runtime.NativeNotificationReceiver"),
                    androidBoolAttr("exported", true)
                )
            )
            writeStartElement("intent-filter", emptyList())
            writeStartElement(
                "action",
                listOf(androidStrAttr("name", "android.intent.action.BOOT_COMPLETED"))
            )
            writeEndElement("action")
            writeStartElement(
                "action",
                listOf(androidStrAttr("name", "android.intent.action.MY_PACKAGE_REPLACED"))
            )
            writeEndElement("action")
            writeEndElement("intent-filter")
            writeEndElement("receiver")
        }

        writeEndElement("application")
        writeEndElement("manifest")
        writeEndNamespace()

        // Assemble chunks
        val stringPoolChunk = buildStringPoolChunk(strings)
        val resourceMapChunk = buildResourceMapChunk()
        val bodyBytes = nodesBytes.toByteArray()

        val totalSize = 8 + stringPoolChunk.size + resourceMapChunk.size + bodyBytes.size
        val out = leBuffer(totalSize)
        out.putShort(RES_XML_TYPE)
        out.putShort(8)
        out.putInt(totalSize)
        out.put(stringPoolChunk)
        out.put(resourceMapChunk)
        out.put(bodyBytes)
        return out.array()
    }

    private fun buildStringPoolChunk(strings: List<String>): ByteArray {
        val stringData = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)

        strings.forEachIndexed { index, s ->
            offsets[index] = stringData.size()
            val chars = s.toCharArray()
            val len = chars.size
            if (len > 0x7FFF) {
                stringData.write((0x80 or ((len shr 24) and 0x7F)))
                stringData.write((len shr 16) and 0xFF)
                stringData.write((len shr 8) and 0xFF)
                stringData.write(len and 0xFF)
            } else {
                stringData.write(len and 0xFF)
                stringData.write((len shr 8) and 0xFF)
            }
            chars.forEach { ch ->
                val code = ch.code
                stringData.write(code and 0xFF)
                stringData.write((code shr 8) and 0xFF)
            }
            stringData.write(0)
            stringData.write(0)
        }

        // Pad string data to 4-byte boundary
        while (stringData.size() % 4 != 0) {
            stringData.write(0)
        }

        val rawStrings = stringData.toByteArray()
        val headerSize = 28
        val stringsStart = headerSize + offsets.size * 4
        val chunkSize = stringsStart + rawStrings.size

        val buf = leBuffer(chunkSize)
        buf.putShort(RES_STRING_POOL_TYPE)
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(strings.size)
        buf.putInt(0) // styleCount
        buf.putInt(0) // flags (UTF-16LE)
        buf.putInt(stringsStart)
        buf.putInt(0) // stylesStart
        offsets.forEach { buf.putInt(it) }
        buf.put(rawStrings)
        return buf.array()
    }

    private fun buildResourceMapChunk(): ByteArray {
        val chunkSize = 8 + resourceAttrDefs.size * 4
        val buf = leBuffer(chunkSize)
        buf.putShort(RES_XML_RESOURCE_MAP_TYPE)
        buf.putShort(8)
        buf.putInt(chunkSize)
        resourceAttrDefs.forEach { (_, resId) -> buf.putInt(resId) }
        return buf.array()
    }

    private fun leBuffer(capacity: Int): ByteBuffer =
        ByteBuffer.allocate(capacity).order(ByteOrder.LITTLE_ENDIAN)

    fun sanitizePackageName(rawPkg: String, appName: String): String {
        val candidate = rawPkg.trim().lowercase()
        val parts = candidate.split('.').filter { it.isNotBlank() }
        if (parts.size >= 2) {
            val cleanedParts = parts.map { seg ->
                val clean = seg.replace(Regex("[^a-z0-9_]"), "")
                when {
                    clean.isEmpty() -> "app"
                    clean.first().isDigit() || clean.first() == '_' -> "a$clean"
                    else -> clean
                }
            }
            if (cleanedParts.size >= 2) {
                return cleanedParts.joinToString(".")
            }
        }
        val slugRaw = appName.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "myapp" }
        val safeSlug = if (slugRaw.first().isDigit()) "app$slugRaw" else slugRaw
        return "com.faysalnative.$safeSlug"
    }
}
