package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Saves, loads, and removes the user's local profile avatar at filesDir/profile_avatar.jpg.
 * Handles EXIF orientation, OOM-safe downsampling, square center-cropping, and resizing to 512x512.
 */
object AvatarStorage {
    private const val TAG = "AvatarStorage"
    const val AVATAR_FILE_NAME = "profile_avatar.jpg"
    private const val TARGET_SIZE_PX = 512
    private const val MAX_DECODE_DIM = 1024

    fun avatarFile(context: Context): File {
        return File(context.applicationContext.filesDir, AVATAR_FILE_NAME)
    }

    suspend fun saveAvatarFromUri(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val appContext = context.applicationContext
                val resolver = appContext.contentResolver

                // 1. Read EXIF orientation safely
                val orientation = runCatching {
                    resolver.openInputStream(uri)?.use { stream ->
                        ExifInterface(stream).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL
                        )
                    } ?: ExifInterface.ORIENTATION_NORMAL
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

                // 2. Measure image bounds without allocating pixels
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                } ?: error("تعذر فتح الصورة المختارة.")
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    error("ملف الصورة غير صالح.")
                }

                // 3. Downsample safely using power-of-2 inSampleSize
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > MAX_DECODE_DIM * 2 ||
                    bounds.outHeight / sampleSize > MAX_DECODE_DIM * 2
                ) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: error("تعذر قراءة بيانات الصورة.")

                // 4. Apply EXIF rotation/flip
                val oriented = applyExifOrientation(decoded, orientation)
                if (oriented !== decoded) {
                    decoded.recycle()
                }

                // 5. Center-crop to a clean square
                val side = min(oriented.width, oriented.height).coerceAtLeast(1)
                val cropX = ((oriented.width - side) / 2).coerceAtLeast(0)
                val cropY = ((oriented.height - side) / 2).coerceAtLeast(0)
                val square = Bitmap.createBitmap(oriented, cropX, cropY, side, side)
                if (square !== oriented) {
                    oriented.recycle()
                }

                // 6. Resize to 512x512
                val finalBitmap = if (square.width != TARGET_SIZE_PX || square.height != TARGET_SIZE_PX) {
                    Bitmap.createScaledBitmap(square, TARGET_SIZE_PX, TARGET_SIZE_PX, true).also {
                        if (it !== square) square.recycle()
                    }
                } else {
                    square
                }

                // 7. Save locally to filesDir/profile_avatar.jpg
                val targetFile = avatarFile(appContext)
                try {
                    FileOutputStream(targetFile).use { out ->
                        if (!finalBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                            error("فشل حفظ الصورة محلياً.")
                        }
                        out.flush()
                    }
                } finally {
                    if (!finalBitmap.isRecycled) finalBitmap.recycle()
                }

                targetFile.absolutePath
            }.onFailure { err ->
                Log.e(TAG, "Failed to save avatar from URI", err)
            }
        }

    fun deleteAvatar(context: Context): Boolean {
        return runCatching {
            val file = avatarFile(context)
            !file.exists() || file.delete()
        }.getOrDefault(false)
    }

    fun loadAvatarBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        return runCatching {
            val file = File(path)
            if (!file.exists() || file.length() == 0L) return null
            BitmapFactory.decodeFile(file.absolutePath)
        }.getOrNull()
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
