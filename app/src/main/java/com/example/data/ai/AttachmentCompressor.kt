package com.example.data.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class CompressedAttachment(
    val bytes: ByteArray,
    val mimeType: String
)

/**
 * Compresses image attachments on [Dispatchers.IO] to JPEG (max 1280px longest edge, quality ~80%)
 * so multimodal vision requests stay fast and memory-safe. PDFs are forwarded as-is up to [MAX_PDF_BYTES].
 */
object AttachmentCompressor {
    private const val MAX_IMAGE_DIM = 1280
    private const val JPEG_QUALITY = 80
    const val MAX_PDF_BYTES = 10 * 1024 * 1024 // 10 MB safety limit

    suspend fun prepare(rawBytes: ByteArray, mimeType: String): CompressedAttachment =
        withContext(Dispatchers.IO) {
            val normalizedMime = mimeType.lowercase().trim()
            if (normalizedMime == "application/pdf") {
                require(rawBytes.size <= MAX_PDF_BYTES) {
                    "حجم ملف PDF يتجاوز الحد المسموح (10 ميجابايت)."
                }
                return@withContext CompressedAttachment(rawBytes, "application/pdf")
            }

            // Decode image bounds first to avoid allocating huge bitmaps.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) {
                return@withContext CompressedAttachment(rawBytes, normalizedMime.ifBlank { "image/jpeg" })
            }

            var sampleSize = 1
            val longest = max(srcW, srcH)
            while (longest / sampleSize > MAX_IMAGE_DIM * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@withContext CompressedAttachment(rawBytes, normalizedMime.ifBlank { "image/jpeg" })

            val scaled = scaleDownIfNeeded(decoded, MAX_IMAGE_DIM)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            if (scaled !== decoded) decoded.recycle()
            scaled.recycle()

            CompressedAttachment(
                bytes = out.toByteArray(),
                mimeType = "image/jpeg"
            )
        }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = max(w, h)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val newW = (w * ratio).roundToInt().coerceAtLeast(1)
        val newH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
