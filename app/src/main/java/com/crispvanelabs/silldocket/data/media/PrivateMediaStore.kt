package com.crispvanelabs.silldocket.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

data class ImportedMediaFile(
    val relativePath: String,
    val mimeType: String,
    val displayName: String,
    val fileSizeBytes: Long
)

class PrivateMediaStore(private val context: Context) {

    private val mediaRoot: File
        get() = File(context.filesDir, "media").apply { if (!exists()) mkdirs() }

    /**
     * Imports a user-selected photo into private app-scoped storage, downsampling to <= 1600px
     * and re-encoding as a fresh JPEG so all EXIF GPS, camera, and author metadata is stripped.
     */
    suspend fun importExifStrippedPhoto(postId: String, sourceUri: Uri): ImportedMediaFile =
        withContext(Dispatchers.IO) {
            val displayName = resolveDisplayName(sourceUri) ?: "photo.jpg"
            val postDir = File(mediaRoot, sanitizeSegment(postId)).apply { mkdirs() }
            val outFile = File(postDir, "${UUID.randomUUID()}.jpg")

            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            } ?: throw IOException("Unable to read selected photo.")

            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                throw IOException("Selected file is not a supported image.")
            }

            val sampleSize = computeInSampleSize(
                width = boundsOptions.outWidth,
                height = boundsOptions.outHeight,
                maxDimension = MAX_PHOTO_DIMENSION_PX
            )
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: throw IOException("Failed to decode selected photo.")

            try {
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                }
            } finally {
                bitmap.recycle()
            }

            ImportedMediaFile(
                relativePath = "media/${sanitizeSegment(postId)}/${outFile.name}",
                mimeType = "image/jpeg",
                displayName = displayName,
                fileSizeBytes = outFile.length()
            )
        }

    /**
     * Copies a user-selected PDF into private app-scoped storage with a 25 MB safety cap.
     */
    suspend fun importPrivatePdf(postId: String, sourceUri: Uri): ImportedMediaFile =
        withContext(Dispatchers.IO) {
            val displayName = resolveDisplayName(sourceUri) ?: "document.pdf"
            val postDir = File(mediaRoot, sanitizeSegment(postId)).apply { mkdirs() }
            val outFile = File(postDir, "${UUID.randomUUID()}.pdf")

            var totalBytes = 0L
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_PDF_BYTES) {
                            outFile.delete()
                            throw IOException("PDF exceeds the 25 MB attachment limit.")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: throw IOException("Unable to read selected PDF.")

            ImportedMediaFile(
                relativePath = "media/${sanitizeSegment(postId)}/${outFile.name}",
                mimeType = "application/pdf",
                displayName = displayName,
                fileSizeBytes = totalBytes
            )
        }

    fun resolveFile(relativePath: String): File? {
        val candidate = File(context.filesDir, relativePath).canonicalFile
        val rootCanonical = mediaRoot.canonicalFile
        return if (candidate.path.startsWith(rootCanonical.path) && candidate.exists()) {
            candidate
        } else {
            null
        }
    }

    fun getShareableReadUri(relativePath: String): Uri? {
        val file = resolveFile(relativePath) ?: return null
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun deleteRelativeFile(relativePath: String?) {
        if (relativePath.isNullOrBlank()) return
        runCatching { resolveFile(relativePath)?.delete() }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()?.trim()?.ifEmpty { null }
    }

    private fun sanitizeSegment(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "post" }
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var inSampleSize = 1
        while (width / inSampleSize > maxDimension || height / inSampleSize > maxDimension) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    companion object {
        private const val MAX_PHOTO_DIMENSION_PX = 1600
        private const val MAX_PDF_BYTES = 25L * 1024L * 1024L
    }
}
