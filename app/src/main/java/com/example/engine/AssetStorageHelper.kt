package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.CustomAssetItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

object AssetStorageHelper {

    suspend fun saveAssetFromUri(
        context: Context,
        uri: Uri,
        projectId: Long
    ): CustomAssetItem? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val resolvedName = resolveFileName(context, uri) ?: "asset_${System.currentTimeMillis()}"
            val cleanName = sanitizeAssetName(resolvedName)
            val mime = resolver.getType(uri) ?: guessMimeType(cleanName)

            val assetDir = File(context.filesDir, "project_assets/$projectId")
            if (!assetDir.exists()) assetDir.mkdirs()

            val uniqueId = UUID.randomUUID().toString().take(8)
            val diskName = "${uniqueId}_${cleanName.replace('/', '_')}"
            val outFile = File(assetDir, diskName)

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            CustomAssetItem(
                id = uniqueId,
                fileName = cleanName,
                storedPath = outFile.absolutePath,
                mimeType = mime,
                sizeBytes = outFile.length()
            )
        }.getOrNull()
    }

    fun sanitizeAssetName(raw: String): String {
        val cleaned = raw
            .replace("\\", "/")
            .split("/")
            .map { seg -> seg.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_") }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .joinToString("/")
        return cleaned.ifBlank { "asset_${System.currentTimeMillis()}.bin" }
    }

    fun guessMimeType(fileName: String): String {
        val lower = fileName.lowercase(Locale.US)
        return when {
            lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html"
            lower.endsWith(".css") -> "text/css"
            lower.endsWith(".js") || lower.endsWith(".mjs") -> "application/javascript"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".gif") -> "image/gif"
            lower.endsWith(".svg") -> "image/svg+xml"
            lower.endsWith(".ico") -> "image/x-icon"
            lower.endsWith(".mp3") -> "audio/mpeg"
            lower.endsWith(".wav") -> "audio/wav"
            lower.endsWith(".ogg") -> "audio/ogg"
            lower.endsWith(".mp4") -> "video/mp4"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".ttf") -> "font/ttf"
            lower.endsWith(".otf") -> "font/otf"
            lower.endsWith(".woff") -> "font/woff"
            lower.endsWith(".woff2") -> "font/woff2"
            lower.endsWith(".txt") -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    fun isImageAsset(item: CustomAssetItem): Boolean {
        val m = item.mimeType.lowercase(Locale.US)
        val n = item.fileName.lowercase(Locale.US)
        return m.startsWith("image/") || n.endsWith(".png") || n.endsWith(".jpg") ||
            n.endsWith(".jpeg") || n.endsWith(".webp") || n.endsWith(".gif")
    }

    fun deleteAssetFile(storedPath: String) {
        runCatching {
            val file = File(storedPath)
            if (file.exists()) file.delete()
        }
    }

    fun deleteProjectAssetsDir(context: Context, projectId: Long) {
        runCatching {
            val dir = File(context.filesDir, "project_assets/$projectId")
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    data class ImportedWebsiteBundle(
        val entryFileName: String,
        val entryContent: String,
        val isPhp: Boolean,
        val assets: List<CustomAssetItem>
    )

    suspend fun importWebsiteZipFromBytes(
        context: Context,
        zipBytes: ByteArray,
        projectId: Long
    ): ImportedWebsiteBundle? = withContext(Dispatchers.IO) {
        runCatching {
            val rawEntries = linkedMapOf<String, ByteArray>()
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val normalized = entry.name.replace("\\", "/").trimStart('/')
                        if (normalized.isNotEmpty() &&
                            !normalized.startsWith("__MACOSX/") &&
                            !normalized.endsWith(".DS_Store") &&
                            !normalized.contains("..")
                        ) {
                            rawEntries[normalized] = zis.readBytes()
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            if (rawEntries.isEmpty()) return@withContext null

            // Strip common top-level wrapper folder if every entry sits inside one directory (e.g., site/index.html)
            val topDirs = rawEntries.keys.mapNotNull { path ->
                val idx = path.indexOf('/')
                if (idx > 0) path.substring(0, idx) else null
            }.distinct()
            val allHaveSlash = rawEntries.keys.all { it.contains('/') }
            val prefixToStrip = if (allHaveSlash && topDirs.size == 1) "${topDirs.first()}/" else ""

            val cleanEntries = linkedMapOf<String, ByteArray>()
            rawEntries.forEach { (rawPath, data) ->
                val stripped = if (prefixToStrip.isNotEmpty() && rawPath.startsWith(prefixToStrip)) {
                    rawPath.removePrefix(prefixToStrip)
                } else {
                    rawPath
                }
                val clean = sanitizeAssetName(stripped)
                if (clean.isNotEmpty()) {
                    cleanEntries[clean] = data
                }
            }
            if (cleanEntries.isEmpty()) return@withContext null

            val entryKey = cleanEntries.keys.firstOrNull { it.equals("index.html", ignoreCase = true) }
                ?: cleanEntries.keys.firstOrNull { it.equals("index.htm", ignoreCase = true) }
                ?: cleanEntries.keys.firstOrNull { it.equals("index.php", ignoreCase = true) }
                ?: cleanEntries.keys.firstOrNull { it.endsWith("/index.html", ignoreCase = true) }
                ?: cleanEntries.keys
                    .filter { k ->
                        val l = k.lowercase(Locale.US)
                        l.endsWith(".html") || l.endsWith(".htm") || l.endsWith(".php")
                    }
                    .maxByOrNull { cleanEntries[it]?.size ?: 0 }
                ?: return@withContext null

            val entryBytes = cleanEntries[entryKey] ?: return@withContext null
            val entryText = entryBytes.toString(Charsets.UTF_8)
            val isPhp = entryKey.endsWith(".php", ignoreCase = true) ||
                PhpRuntimePreprocessor.containsPhp(entryText)

            val assetDir = File(context.filesDir, "project_assets/$projectId")
            if (!assetDir.exists()) assetDir.mkdirs()

            val savedAssets = mutableListOf<CustomAssetItem>()
            cleanEntries.forEach { (relPath, data) ->
                if (relPath == entryKey) return@forEach
                val uniqueId = UUID.randomUUID().toString().take(8)
                val diskName = "${uniqueId}_${relPath.replace('/', '_')}"
                val outFile = File(assetDir, diskName)
                FileOutputStream(outFile).use { it.write(data) }
                savedAssets.add(
                    CustomAssetItem(
                        id = uniqueId,
                        fileName = relPath,
                        storedPath = outFile.absolutePath,
                        mimeType = guessMimeType(relPath),
                        sizeBytes = data.size.toLong()
                    )
                )
            }

            ImportedWebsiteBundle(
                entryFileName = entryKey,
                entryContent = entryText,
                isPhp = isPhp,
                assets = savedAssets
            )
        }.getOrNull()
    }

    private fun resolveFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }
}
