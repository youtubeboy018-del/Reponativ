package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object LogoStorageHelper {

    suspend fun saveLogoFromUri(context: Context, uri: Uri, projectId: Long): String? =
        saveScaledLogo(context, uri, "logos", "logo_${projectId}")

    suspend fun saveNotificationLogoFromUri(context: Context, uri: Uri, projectId: Long): String? =
        saveScaledLogo(context, uri, "notif_logos", "notif_${projectId}")

    private suspend fun saveScaledLogo(
        context: Context,
        uri: Uri,
        folderName: String,
        prefix: String
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val logosDir = File(context.filesDir, folderName).apply {
                if (!exists()) mkdirs()
            }
            val targetFile = File(logosDir, "${prefix}_${System.currentTimeMillis()}.png")

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return@withContext null

            val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, 512, 512)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext null

            val scaled = Bitmap.createScaledBitmap(decoded, 256, 256, true)
            FileOutputStream(targetFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            if (scaled != decoded) scaled.recycle()
            decoded.recycle()
            targetFile.absolutePath
        }.getOrNull()
    }

    private fun computeInSampleSize(rawW: Int, rawH: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (rawH > reqH || rawW > reqW) {
            val halfH = rawH / 2
            val halfW = rawW / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    fun deleteLogoFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    fun loadBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, 512, 512)
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }
}
