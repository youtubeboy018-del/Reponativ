package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object LogoStorageHelper {

    private const val EXPORT_ICON_SIZE_PX = 512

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

            // Read URI bytes once so Photo Picker / cloud URIs never fail on a second openInputStream()
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            if (rawBytes.isEmpty()) return@withContext null

            val decoded = decodeBitmapSafely(rawBytes) ?: return@withContext null
            val square = centerCropToSquare(decoded, EXPORT_ICON_SIZE_PX)

            FileOutputStream(targetFile).use { out ->
                val ok = square.compress(Bitmap.CompressFormat.PNG, 95, out)
                out.flush()
                if (!ok) return@withContext null
            }
            if (square !== decoded) square.recycle()
            decoded.recycle()

            if (targetFile.exists() && targetFile.length() > 0L) {
                targetFile.absolutePath
            } else {
                null
            }
        }.getOrNull()
    }

    private fun decodeBitmapSafely(rawBytes: ByteArray): Bitmap? {
        // Prefer ImageDecoder on API 28+ so HEIC, WebP, AVIF, PNG, JPG all decode reliably
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val byDecoder = runCatching {
                val source = ImageDecoder.createSource(rawBytes)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val w = info.size.width
                    val h = info.size.height
                    val maxDim = maxOf(w, h)
                    if (maxDim > 1024) {
                        val scale = 1024f / maxDim.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
            if (byDecoder != null) return byDecoder
        }

        // Fallback to BitmapFactory using the single in-memory byte array
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, 512, 512)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
    }

    private fun centerCropToSquare(src: Bitmap, targetSize: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w == targetSize && h == targetSize && src.config == Bitmap.Config.ARGB_8888) {
            return src
        }
        val cropSide = minOf(w, h).coerceAtLeast(1)
        val left = ((w - cropSide) / 2).coerceAtLeast(0)
        val top = ((h - cropSide) / 2).coerceAtLeast(0)
        val srcRect = Rect(left, top, left + cropSide, top + cropSide)
        val dstRect = Rect(0, 0, targetSize, targetSize)

        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(src, srcRect, dstRect, paint)
        return out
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
        if (!file.exists() || file.length() == 0L) return null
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
