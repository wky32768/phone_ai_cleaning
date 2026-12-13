package com.cleanmind.ai.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaScannerConnection
import com.cleanmind.ai.model.FileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max

enum class CompressPreset(val label: String, val maxEdgePx: Int, val jpegQuality: Int, val desc: String) {
    HIGH_QUALITY("高清省空间", 2560, 84, "肉眼几乎无差别，通常可省 55%~75% 空间"),
    BALANCED("强力瘦身", 1920, 76, "手机屏幕清晰查看，通常可省 70%~85% 空间")
}

data class PhotoCompressResult(
    val processed: Int,
    val compressed: Int,
    val skipped: Int,
    val savedBytes: Long
)

/**
 * Shrinks multi-MB photos in place while preserving EXIF orientation and original file timestamp,
 * letting users reclaim gigabytes without deleting precious memories.
 */
class PhotoCompressor(private val context: Context) {

    suspend fun compressPhotos(
        photos: List<FileNode>,
        preset: CompressPreset,
        onProgress: (done: Int, total: Int, savedBytes: Long, currentName: String) -> Unit
    ): PhotoCompressResult = withContext(Dispatchers.IO) {
        var compressed = 0
        var skipped = 0
        var savedBytes = 0L
        val updatedPaths = mutableListOf<String>()

        photos.forEachIndexed { idx, node ->
            coroutineContext.ensureActive()
            val file = File(node.path)
            if (!file.exists() || !file.isFile || !file.canWrite()) {
                skipped++
                onProgress(idx + 1, photos.size, savedBytes, node.name)
                return@forEachIndexed
            }

            val ext = file.extension.lowercase()
            if (ext !in setOf("jpg", "jpeg")) {
                // Only re-encode JPEG in place so PNG transparency / RAW originals are untouched
                skipped++
                onProgress(idx + 1, photos.size, savedBytes, node.name)
                return@forEachIndexed
            }

            val originalSize = file.length()
            val originalMtime = file.lastModified()
            val saved = compressSingleJpeg(file, originalSize, originalMtime, preset)
            if (saved > 0L) {
                compressed++
                savedBytes += saved
                updatedPaths.add(file.absolutePath)
            } else {
                skipped++
            }
            onProgress(idx + 1, photos.size, savedBytes, node.name)
        }

        if (updatedPaths.isNotEmpty()) {
            runCatching {
                MediaScannerConnection.scanFile(context, updatedPaths.toTypedArray(), null, null)
            }
        }

        PhotoCompressResult(
            processed = photos.size,
            compressed = compressed,
            skipped = skipped,
            savedBytes = savedBytes
        )
    }

    private fun compressSingleJpeg(
        file: File,
        originalSize: Long,
        originalMtime: Long,
        preset: CompressPreset
    ): Long {
        val tempFile = File(file.parentFile, ".cleanmind_cmp_${System.nanoTime()}.jpg")
        return try {
            val orientation = runCatching {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return 0L

            var sampleSize = 1
            while (max(srcW / sampleSize, srcH / sampleSize) > preset.maxEdgePx * 2) {
                sampleSize *= 2
            }

            val decoded = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sampleSize }
            ) ?: return 0L

            val oriented = applyExifOrientation(decoded, orientation)
            val maxDim = max(oriented.width, oriented.height)
            val finalBmp = if (maxDim > preset.maxEdgePx) {
                val scale = preset.maxEdgePx.toFloat() / maxDim.toFloat()
                val nw = (oriented.width * scale).toInt().coerceAtLeast(1)
                val nh = (oriented.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(oriented, nw, nh, true).also {
                    if (it !== oriented) oriented.recycle()
                }
            } else {
                oriented
            }

            FileOutputStream(tempFile).use { fos ->
                finalBmp.compress(Bitmap.CompressFormat.JPEG, preset.jpegQuality, fos)
                fos.flush()
            }
            finalBmp.recycle()

            val newSize = tempFile.length()
            // Only replace original if we save at least 15% and output is valid
            if (newSize <= 1024L || newSize >= (originalSize * 0.85).toLong()) {
                tempFile.delete()
                return 0L
            }

            // Copy compressed content over original safely and restore timestamp so Gallery order is preserved
            tempFile.inputStream().use { input ->
                FileOutputStream(file, false).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            tempFile.delete()
            runCatching { file.setLastModified(originalMtime) }
            (originalSize - newSize).coerceAtLeast(0L)
        } catch (_: Throwable) {
            tempFile.delete()
            0L
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        return runCatching {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        }.getOrDefault(bitmap)
    }
}
