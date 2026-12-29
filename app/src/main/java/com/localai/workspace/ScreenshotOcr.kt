package com.localai.workspace

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File

internal data class ScreenshotText(val text: String, val truncated: Boolean, val sampled: Boolean)

/** Bounded local bitmap decoding and bundled Latin OCR. No image upload is made by this code. */
internal object ScreenshotOcr {
    private const val MAX_DIMENSION = 2048
    private const val MAX_TEXT = 6000

    fun sampleSize(width: Int, height: Int): Int {
        require(width in 1..32768 && height in 1..32768 && width.toLong() * height <= 100_000_000L) {
            "Image dimensions exceed OCR limit"
        }
        var sample = 1
        while ((maxOf(width, height).toLong() + sample - 1) / sample > MAX_DIMENSION) sample *= 2
        return sample
    }

    suspend fun recognize(context: Context, attachment: ChatAttachment): ScreenshotText = withContext(Dispatchers.IO) {
        require(attachment.mimeType in setOf("image/png", "image/jpeg", "image/webp"))
        val directory = File(context.filesDir, "attachments").canonicalFile
        val file = File(attachment.privateFilePath).canonicalFile
        require(file.parentFile == directory && file.isFile && file.length() in 1..25L * 1024 * 1024)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val sample = sampleSize(bounds.outWidth, bounds.outHeight)
        val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path, options)) { "Cannot decode screenshot" }
        if (bitmap.width > MAX_DIMENSION || bitmap.height > MAX_DIMENSION) {
            bitmap.recycle()
            error("Decoded image exceeds OCR memory limit")
        }
        suspendCancellableCoroutine { continuation ->
            val recognizer = try { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
            catch (e: Exception) { bitmap.recycle(); continuation.resumeWith(Result.failure(e)); return@suspendCancellableCoroutine }
            if (!continuation.isActive) {
                recognizer.close()
                bitmap.recycle()
                return@suspendCancellableCoroutine
            }
            try {
                recognizer.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener { task ->
                    try {
                        if (task.isSuccessful) {
                            val raw = task.result.text
                            continuation.resumeWith(Result.success(ScreenshotText(raw.take(MAX_TEXT), raw.length > MAX_TEXT, sample > 1)))
                        } else continuation.resumeWith(Result.failure(task.exception ?: IllegalStateException("OCR failed")))
                    } finally {
                        recognizer.close()
                        bitmap.recycle()
                    }
                }
            } catch (e: Exception) {
                recognizer.close()
                bitmap.recycle()
                continuation.resumeWith(Result.failure(e))
            }
        }
    }
}
