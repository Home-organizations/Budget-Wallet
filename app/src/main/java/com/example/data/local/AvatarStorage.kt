package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Bulletproof local profile avatar pipeline saved atomically to filesDir/profile_avatar.jpg:
 * 1. Copies picked Uri bytes ONCE into a cache temp file (never reuses/reopens MIUI content streams).
 * 2. Primary decoder on API 28+: ImageDecoder with ALLOCATOR_SOFTWARE + isMutableRequired = true
 *    (avoids HARDWARE bitmap crashes on createBitmap/compress; handles JPEG, PNG, WebP, HEIC & EXIF).
 * 3. Fallback decoder: two-pass BitmapFactory.decodeFile (inJustDecodeBounds + ARGB_8888) + EXIF rotation.
 * 4. Center-crops to square, scales to 512x512, writes to profile_avatar.tmp, atomically replaces profile_avatar.jpg.
 */
object AvatarStorage {
    const val AVATAR_FILE_NAME = "profile_avatar.jpg"
    private const val TEMP_INPUT_NAME = "avatar_picked_input.tmp"
    private const val TEMP_OUTPUT_NAME = "profile_avatar.tmp"
    private const val TARGET_SIZE_PX = 512
    private const val MAX_DECODE_DIM = 2048

    fun avatarFile(context: Context): File {
        return File(context.applicationContext.filesDir, AVATAR_FILE_NAME)
    }

    suspend fun saveAvatarFromUri(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            val appContext = context.applicationContext
            val resolver = appContext.contentResolver
            val tempInput = File(appContext.cacheDir, TEMP_INPUT_NAME)
            val tempOutput = File(appContext.filesDir, TEMP_OUTPUT_NAME)
            var stage = "inspect_uri"

            try {
                // 1. Inspect URI metadata (scheme, MIME type, reported size)
                val scheme = uri.scheme ?: "unknown"
                val mimeType = runCatching { resolver.getType(uri) }.getOrNull() ?: "unknown"
                val reportedSize = runCatching {
                    resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getLong(0) else -1L
                    } ?: -1L
                }.getOrDefault(-1L)

                DiagnosticLogger.log(
                    DiagnosticCategory.AVATAR,
                    "URI received: scheme=$scheme mime=$mimeType reportedBytes=$reportedSize"
                )

                // 2. Copy bytes ONCE into local temp file (immune to MIUI stream/grant expiry)
                stage = "copy_uri_to_cache"
                if (tempInput.exists()) tempInput.delete()
                val copiedBytes = resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempInput).use { output ->
                        val count = input.copyTo(output, bufferSize = 16 * 1024)
                        output.flush()
                        count
                    }
                } ?: throw IllegalStateException("تعذر فتح ملف الصورة المختارة (openInputStream returned null).")

                if (copiedBytes <= 0L || !tempInput.exists() || tempInput.length() <= 0L) {
                    throw IllegalStateException("ملف الصورة المختارة فارغ ($copiedBytes bytes).")
                }
                DiagnosticLogger.log(
                    DiagnosticCategory.AVATAR,
                    "Copied input to cache temp ($copiedBytes bytes)"
                )

                // 3. Decode software bitmap (ImageDecoder primary on API 28+, BitmapFactory fallback)
                stage = "decode_bitmap"
                var decodePath = "BitmapFactory"
                var decoded: Bitmap? = null

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    try {
                        val source = ImageDecoder.createSource(tempInput)
                        decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            decoder.isMutableRequired = true
                            val maxDim = max(info.size.width, info.size.height)
                            if (maxDim > MAX_DECODE_DIM) {
                                val sample = computeSampleSize(maxDim, MAX_DECODE_DIM)
                                decoder.setTargetSampleSize(sample)
                            }
                        }
                        decodePath = "ImageDecoder(SOFTWARE)"
                    } catch (e: Throwable) {
                        DiagnosticLogger.log(
                            DiagnosticCategory.AVATAR,
                            "ImageDecoder failed (${e.javaClass.simpleName}: ${e.message}); trying BitmapFactory fallback"
                        )
                    }
                }

                if (decoded == null) {
                    decodePath = "BitmapFactory(ARGB_8888)"
                    decoded = decodeWithBitmapFactoryFallback(tempInput)
                }

                val softwareBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    decoded.config == Bitmap.Config.HARDWARE
                ) {
                    // Extra safety guard: never pass a HARDWARE bitmap into createBitmap/compress
                    decoded.copy(Bitmap.Config.ARGB_8888, true).also {
                        decoded.recycle()
                    } ?: throw IllegalStateException("تعذر تحويل الصورة إلى نسخة برمجية (ARGB_8888).")
                } else {
                    decoded
                }

                DiagnosticLogger.log(
                    DiagnosticCategory.AVATAR,
                    "Decoded via $decodePath: ${softwareBitmap.width}x${softwareBitmap.height} cfg=${softwareBitmap.config}"
                )

                // 4. Center-crop to square
                stage = "crop_square"
                val side = min(softwareBitmap.width, softwareBitmap.height).coerceAtLeast(1)
                val cropX = ((softwareBitmap.width - side) / 2).coerceAtLeast(0)
                val cropY = ((softwareBitmap.height - side) / 2).coerceAtLeast(0)
                val square = Bitmap.createBitmap(softwareBitmap, cropX, cropY, side, side)
                if (square !== softwareBitmap) {
                    softwareBitmap.recycle()
                }

                // 5. Resize cleanly to 512x512
                stage = "scale_512"
                val finalBitmap = if (square.width != TARGET_SIZE_PX || square.height != TARGET_SIZE_PX) {
                    Bitmap.createScaledBitmap(square, TARGET_SIZE_PX, TARGET_SIZE_PX, true).also {
                        if (it !== square) square.recycle()
                    }
                } else {
                    square
                }

                // 6. Write atomically to profile_avatar.tmp then replace profile_avatar.jpg
                stage = "atomic_save_jpeg"
                val targetFile = avatarFile(appContext)
                if (tempOutput.exists()) tempOutput.delete()
                try {
                    FileOutputStream(tempOutput).use { out ->
                        if (!finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                            throw IllegalStateException("فشل ضغط الصورة كـ JPEG.")
                        }
                        out.flush()
                    }
                } finally {
                    if (!finalBitmap.isRecycled) finalBitmap.recycle()
                }

                if (!tempOutput.exists() || tempOutput.length() <= 0L) {
                    throw IllegalStateException("فشل كتابة ملف الصورة المؤقت.")
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tempOutput.renameTo(targetFile)) {
                    tempOutput.copyTo(targetFile, overwrite = true)
                    tempOutput.delete()
                }

                val savedBytes = targetFile.length()
                val elapsed = System.currentTimeMillis() - startMs
                DiagnosticLogger.log(
                    DiagnosticCategory.AVATAR,
                    "Saved avatar OK: ${targetFile.name} ($savedBytes bytes, 512x512, $decodePath)",
                    elapsed
                )
                Result.success(targetFile.absolutePath)
            } catch (e: Throwable) {
                val elapsed = System.currentTimeMillis() - startMs
                DiagnosticLogger.log(
                    DiagnosticCategory.ERROR,
                    "[AVATAR] Failed at stage=$stage: ${e.javaClass.simpleName}: ${e.message ?: "unknown"}",
                    elapsed
                )
                Result.failure(
                    IllegalStateException("فشل حفظ الصورة ($stage): ${e.javaClass.simpleName}: ${e.localizedMessage ?: "خطأ غير معروف"}", e)
                )
            } finally {
                runCatching { if (tempInput.exists()) tempInput.delete() }
                runCatching { if (tempOutput.exists()) tempOutput.delete() }
            }
        }

    fun deleteAvatar(context: Context): Boolean {
        return runCatching {
            val file = avatarFile(context)
            val existed = file.exists()
            val deleted = !existed || file.delete()
            DiagnosticLogger.log(
                DiagnosticCategory.AVATAR,
                "Avatar removed: existed=$existed deleted=$deleted"
            )
            deleted
        }.getOrElse { e ->
            DiagnosticLogger.log(
                DiagnosticCategory.ERROR,
                "[AVATAR] Failed deleting avatar: ${e.javaClass.simpleName}: ${e.message}"
            )
            false
        }
    }

    fun loadAvatarBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        return runCatching {
            val file = File(path)
            if (!file.exists() || file.length() == 0L) return null
            BitmapFactory.decodeFile(file.absolutePath)
        }.getOrNull()
    }

    private fun decodeWithBitmapFactoryFallback(file: File): Bitmap {
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("تعذر قراءة أبعاد الصورة (width=${bounds.outWidth}, height=${bounds.outHeight}).")
        }

        val sample = computeSampleSize(max(bounds.outWidth, bounds.outHeight), MAX_DECODE_DIM)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, opts)
            ?: throw IllegalStateException("تعذر فك ترميز الصورة بـ BitmapFactory.")

        val oriented = applyExifOrientation(raw, orientation)
        if (oriented !== raw) raw.recycle()
        return oriented
    }

    private fun computeSampleSize(maxDim: Int, targetMaxDim: Int): Int {
        var sample = 1
        while (maxDim / sample > targetMaxDim * 2) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }
}
