package com.crispvanelabs.silldocket.data.ingest

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Extracts product metadata from a user-shared or user-picked screenshot strictly in RAM.
 * Zero files or image caches are written to local storage, and decoded bitmaps are recycled immediately.
 * Long scrolling screenshots are tiled vertically in memory so text stays sharp while peak RAM stays low.
 */
class ScreenshotOcrExtractor(private val appContext: Context) {

    suspend fun extractFromImageUri(
        imageUri: Uri,
        existingUrl: String? = null,
        extraSharedText: String? = null,
        extraSharedSubject: String? = null
    ): ParsedProductMetadata = withContext(Dispatchers.IO) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val orderedLines = extractLinesInMemory(recognizer, imageUri)
                ?: return@withContext ParsedProductMetadata(
                    productUrl = existingUrl.orEmpty(),
                    title = "",
                    merchantName = "",
                    price = null,
                    currencyCode = "AUD",
                    isPartialFallback = true,
                    noticeMessage = "Could not decode the shared screenshot in memory (no image saved). Enter the product details manually below."
                )

            ScreenshotTextParser.parseOcrLines(
                rawLines = orderedLines,
                existingUrl = existingUrl,
                extraSharedText = extraSharedText,
                extraSharedSubject = extraSharedSubject
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            ParsedProductMetadata(
                productUrl = existingUrl.orEmpty(),
                title = "",
                merchantName = "",
                price = null,
                currencyCode = "AUD",
                isPartialFallback = true,
                noticeMessage = "Could not read text from the screenshot in memory (no image saved). Enter the product details manually below."
            )
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private suspend fun extractLinesInMemory(
        recognizer: TextRecognizer,
        imageUri: Uri
    ): List<String>? {
        val dimensions = readImageDimensions(imageUri)
        // For tall scrolling screenshots (e.g. 1080x7301), decode crisp vertical strips in RAM one at a time
        if (dimensions != null && dimensions.second > STRIP_HEIGHT_PX) {
            val tiledLines = extractLinesFromVerticalStrips(
                recognizer = recognizer,
                imageUri = imageUri,
                rawWidth = dimensions.first,
                rawHeight = dimensions.second
            )
            if (tiledLines != null) {
                return tiledLines
            }
        }

        val bitmap = decodeSingleBoundedBitmap(imageUri, dimensions) ?: return null
        return try {
            val visionText = recognizeTextSuspending(recognizer, InputImage.fromBitmap(bitmap, 0))
            extractOrderedLines(visionText)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private suspend fun extractLinesFromVerticalStrips(
        recognizer: TextRecognizer,
        imageUri: Uri,
        rawWidth: Int,
        rawHeight: Int
    ): List<String>? {
        val stream = appContext.contentResolver.openInputStream(imageUri) ?: return null
        return stream.use { input ->
            val regionDecoder = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BitmapRegionDecoder.newInstance(input)
                } else {
                    @Suppress("DEPRECATION")
                    BitmapRegionDecoder.newInstance(input, false)
                }
            } catch (_: Exception) {
                null
            } ?: return@use null

            try {
                val stripSampleSize = computeSampleSize(
                    rawWidth = rawWidth,
                    rawHeight = minOf(rawHeight, STRIP_HEIGHT_PX),
                    maxWidth = MAX_OCR_WIDTH_PX,
                    maxHeight = STRIP_HEIGHT_PX,
                    maxPixels = MAX_STRIP_PIXELS
                )
                val strips = computeVerticalStripRanges(
                    totalHeight = minOf(rawHeight, MAX_SCROLL_SCAN_HEIGHT_PX),
                    stripHeight = STRIP_HEIGHT_PX,
                    overlap = STRIP_OVERLAP_PX
                )

                val allLines = mutableListOf<String>()
                var prevStripTail = emptySet<String>()

                for ((top, bottom) in strips) {
                    val rect = Rect(0, top, rawWidth, bottom)
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = stripSampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inMutable = false
                    }
                    val stripBitmap = regionDecoder.decodeRegion(rect, options) ?: continue
                    val stripLines = try {
                        val visionText = recognizeTextSuspending(
                            recognizer,
                            InputImage.fromBitmap(stripBitmap, 0)
                        )
                        extractOrderedLines(visionText)
                    } finally {
                        if (!stripBitmap.isRecycled) stripBitmap.recycle()
                    }

                    // Deduplicate lines repeated in the small strip-overlap band
                    stripLines.forEachIndexed { idx, line ->
                        val normalized = line.trim()
                        if (idx < 3 && normalized in prevStripTail) {
                            return@forEachIndexed
                        }
                        allLines.add(line)
                    }
                    prevStripTail = stripLines.takeLast(3).map { it.trim() }.toSet()
                }
                allLines
            } finally {
                regionDecoder.recycle()
            }
        }
    }

    private fun readImageDimensions(uri: Uri): Pair<Int, Int>? {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        val opened = appContext.contentResolver.openInputStream(uri)?.use { stream ->
            // Note: decodeStream always returns null when inJustDecodeBounds == true; inspect outWidth/outHeight
            BitmapFactory.decodeStream(stream, null, boundsOptions)
            true
        } ?: false

        if (!opened || boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            return null
        }
        return boundsOptions.outWidth to boundsOptions.outHeight
    }

    private fun decodeSingleBoundedBitmap(
        uri: Uri,
        knownDimensions: Pair<Int, Int>?
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val rawW = info.size.width
                    val rawH = info.size.height
                    val sample = computeSampleSize(
                        rawWidth = rawW,
                        rawHeight = rawH,
                        maxWidth = MAX_OCR_WIDTH_PX,
                        maxHeight = MAX_SINGLE_BITMAP_HEIGHT_PX,
                        maxPixels = MAX_SINGLE_BITMAP_PIXELS
                    )
                    if (sample > 1) {
                        decoder.setTargetSize(maxOf(1, rawW / sample), maxOf(1, rawH / sample))
                    }
                }
            }.getOrNull()
            if (decoded != null) return decoded
        }

        val sampleSize = if (knownDimensions != null) {
            computeSampleSize(
                rawWidth = knownDimensions.first,
                rawHeight = knownDimensions.second,
                maxWidth = MAX_OCR_WIDTH_PX,
                maxHeight = MAX_SINGLE_BITMAP_HEIGHT_PX,
                maxPixels = MAX_SINGLE_BITMAP_PIXELS
            )
        } else {
            1
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        return appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        }
    }

    private fun extractOrderedLines(visionText: Text): List<String> {
        return visionText.textBlocks
            .sortedBy { it.boundingBox?.top ?: Int.MAX_VALUE }
            .flatMap { block ->
                block.lines
                    .sortedBy { it.boundingBox?.top ?: Int.MAX_VALUE }
                    .map { it.text }
            }
    }

    /**
     * Runs one recognition pass to completion before honouring cancellation, so the caller's
     * `finally { bitmap.recycle() }` / `recognizer.close()` can never free pixels that an in-flight
     * ML Kit task is still reading.
     */
    private suspend fun recognizeTextSuspending(
        recognizer: TextRecognizer,
        image: InputImage
    ): Text = completeThenCheckCancellation { awaitRecognition(recognizer, image) }

    private suspend fun awaitRecognition(
        recognizer: TextRecognizer,
        image: InputImage
    ): Text = suspendCancellableCoroutine { cont ->

        recognizer.process(image)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result)
            }
            .addOnFailureListener { error ->
                if (cont.isActive) cont.resumeWithException(error)
            }
            .addOnCanceledListener {
                if (cont.isActive) cont.cancel()
            }
    }

    companion object {
        private const val MAX_OCR_WIDTH_PX = 1440
        private const val STRIP_HEIGHT_PX = 2400
        private const val STRIP_OVERLAP_PX = 160
        private const val MAX_SCROLL_SCAN_HEIGHT_PX = 24_000
        private const val MAX_STRIP_PIXELS = 4_000_000L
        private const val MAX_SINGLE_BITMAP_HEIGHT_PX = 6400
        private const val MAX_SINGLE_BITMAP_PIXELS = 8_000_000L

        internal fun computeSampleSize(
            rawWidth: Int,
            rawHeight: Int,
            maxWidth: Int,
            maxHeight: Int,
            maxPixels: Long
        ): Int {
            if (rawWidth <= 0 || rawHeight <= 0) return 1
            var sampleSize = 1
            while ((rawWidth / sampleSize) > maxWidth ||
                (rawHeight / sampleSize) > maxHeight ||
                ((rawWidth / sampleSize).toLong() * (rawHeight / sampleSize).toLong()) > maxPixels
            ) {
                sampleSize *= 2
            }
            return sampleSize
        }

        internal fun computeVerticalStripRanges(
            totalHeight: Int,
            stripHeight: Int = STRIP_HEIGHT_PX,
            overlap: Int = STRIP_OVERLAP_PX
        ): List<Pair<Int, Int>> {
            if (totalHeight <= 0 || stripHeight <= 0) return emptyList()
            val safeOverlap = overlap.coerceIn(0, stripHeight - 1)
            val step = maxOf(1, stripHeight - safeOverlap)
            val ranges = mutableListOf<Pair<Int, Int>>()
            var top = 0
            while (top < totalHeight) {
                val bottom = minOf(totalHeight, top + stripHeight)
                ranges.add(top to bottom)
                if (bottom >= totalHeight) break
                top += step
            }
            return ranges
        }
    }
}
