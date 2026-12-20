package com.example.data.local

import android.content.Context
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Offloads large HTML/PHP payloads and large asset manifests (> 40–60 KB)
 * out of SQLite into app-private files so Room never crashes with
 * `SQLiteBlobTooBigException: Row too big to fit into CursorWindow`.
 */
object ProjectHtmlStore {

    const val HTML_FILE_PREFIX = "__FSN_HTML_FILE__:"
    const val ASSETS_FILE_PREFIX = "__FSN_ASSETS_FILE__:"
    const val INLINE_HTML_LIMIT_CHARS = 40_000
    const val INLINE_ASSETS_LIMIT_CHARS = 60_000

    private val contentCache = ConcurrentHashMap<String, Pair<Long, String>>()
    @Volatile
    private var baseDir: File? = null

    fun init(context: Context) {
        if (baseDir == null) {
            baseDir = File(context.filesDir, "project_blobs").apply {
                if (!exists()) mkdirs()
            }
        }
    }

    private fun ensureDir(): File {
        val dir = baseDir ?: File(System.getProperty("java.io.tmpdir"), "fsn_project_blobs")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun encodeHtmlForDb(projectId: Long, rawHtml: String, existingDbRef: String? = null): String {
        if (rawHtml.length <= INLINE_HTML_LIMIT_CHARS) {
            // If previously offloaded to disk, clean up old blob file only when overwritten cleanly
            return rawHtml
        }
        val targetFile = resolveExistingFile(existingDbRef, HTML_FILE_PREFIX)
            ?: File(ensureDir(), "html_${if (projectId > 0L) projectId else UUID.randomUUID()}.html")
        writeAtomically(targetFile, rawHtml)
        contentCache[targetFile.absolutePath] = targetFile.lastModified() to rawHtml
        return "$HTML_FILE_PREFIX${targetFile.absolutePath}"
    }

    fun decodeHtmlFromDb(stored: String): String {
        if (!stored.startsWith(HTML_FILE_PREFIX)) return stored
        val path = stored.removePrefix(HTML_FILE_PREFIX)
        val file = File(path)
        if (!file.exists()) return ""
        val lm = file.lastModified()
        contentCache[path]?.let { (cachedLm, cachedVal) ->
            if (cachedLm == lm) return cachedVal
        }
        return runCatching {
            val text = file.readText(Charsets.UTF_8)
            contentCache[path] = lm to text
            text
        }.getOrDefault("")
    }

    fun encodeAssetsJsonForDb(projectId: Long, rawJson: String, existingDbRef: String? = null): String {
        if (rawJson.length <= INLINE_ASSETS_LIMIT_CHARS) {
            return rawJson
        }
        val targetFile = resolveExistingFile(existingDbRef, ASSETS_FILE_PREFIX)
            ?: File(ensureDir(), "assets_${if (projectId > 0L) projectId else UUID.randomUUID()}.json")
        writeAtomically(targetFile, rawJson)
        contentCache[targetFile.absolutePath] = targetFile.lastModified() to rawJson
        return "$ASSETS_FILE_PREFIX${targetFile.absolutePath}"
    }

    fun decodeAssetsJsonFromDb(stored: String): String {
        if (!stored.startsWith(ASSETS_FILE_PREFIX)) return stored
        val path = stored.removePrefix(ASSETS_FILE_PREFIX)
        val file = File(path)
        if (!file.exists()) return "[]"
        val lm = file.lastModified()
        contentCache[path]?.let { (cachedLm, cachedVal) ->
            if (cachedLm == lm) return cachedVal
        }
        return runCatching {
            val text = file.readText(Charsets.UTF_8)
            contentCache[path] = lm to text
            text
        }.getOrDefault("[]")
    }

    fun deleteBlobsFor(htmlRef: String?, assetsRef: String?) {
        listOf(
            htmlRef?.takeIf { it.startsWith(HTML_FILE_PREFIX) }?.removePrefix(HTML_FILE_PREFIX),
            assetsRef?.takeIf { it.startsWith(ASSETS_FILE_PREFIX) }?.removePrefix(ASSETS_FILE_PREFIX)
        ).forEach { path ->
            if (!path.isNullOrBlank()) {
                contentCache.remove(path)
                runCatching { File(path).delete() }
            }
        }
    }

    private fun resolveExistingFile(ref: String?, prefix: String): File? {
        if (ref.isNullOrBlank() || !ref.startsWith(prefix)) return null
        val path = ref.removePrefix(prefix)
        return File(path).takeIf { it.parentFile?.exists() == true }
    }

    private fun writeAtomically(target: File, content: String) {
        target.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            runCatching { tmp.delete() }
        }
    }
}
