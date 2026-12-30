package org.commitmentblocker.focus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

data class TimetableOcrResult(
    val reconstructedText: String,
    val drafts: List<ParsedTimetableDraft>
)

internal data class OcrLineBox(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val width: Int get() = (right - left).coerceAtLeast(1)
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

/**
 * 100% offline, bundled on-device ML Kit OCR scanner for timetable screenshots & photos.
 * Safely decodes large photos without OOM and reconstructs both 2D table grids
 * (Days-across-top OR Times-across-top) and list-style schedules.
 */
object TimetableOcrScanner {

    private const val MAX_IMAGE_DIMENSION = 2048

    private val DAY_LABEL_ONLY_REGEX = Regex(
        """^(monday|mon|tuesday|tues|tue|wednesday|weds|wed|thursday|thurs|thur|thu|friday|fri|saturday|sat|sunday|sun)\.?$""",
        RegexOption.IGNORE_CASE
    )
    private val TIME_TOKEN_REGEX = Regex(
        """(\d{1,2}[:.]\d{2}\s*(?:am|pm)?\s*(?:-|–|—|to)\s*\d{1,2}[:.]\d{2}\s*(?:am|pm)?|\d{4}\s*(?:-|–|—|to)\s*\d{4}|\d{1,2}\s*(?:am|pm)\s*(?:-|–|—|to)\s*\d{1,2}\s*(?:am|pm))""",
        RegexOption.IGNORE_CASE
    )

    suspend fun scanImageUri(context: Context, uri: Uri): TimetableOcrResult {
        var decodedBitmap: Bitmap? = null
        val image = try {
            decodedBitmap = decodeScaledBitmap(context, uri)
            if (decodedBitmap != null) {
                InputImage.fromBitmap(decodedBitmap, 0)
            } else {
                InputImage.fromFilePath(context, uri)
            }
        } catch (_: Exception) {
            InputImage.fromFilePath(context, uri)
        }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val visionText = try {
            suspendCancellableCoroutine<Text> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { error ->
                        if (cont.isActive) cont.resumeWithException(error)
                    }
            }
        } finally {
            runCatching { recognizer.close() }
            runCatching { decodedBitmap?.recycle() }
        }

        val boxes = visionText.textBlocks
            .flatMap { it.lines }
            .mapNotNull { line ->
                val txt = line.text.trim()
                val b = line.boundingBox
                if (txt.isBlank() || b == null) null
                else OcrLineBox(txt, b.left, b.top, b.right, b.bottom)
            }

        val gridText = reconstruct2DGrid(boxes)
        val rowText = reconstructReadingRows(boxes).ifBlank { visionText.text }

        val gridDrafts = if (gridText.isNotBlank()) TimetableImportParser.parse(gridText) else emptyList()
        val rowDrafts = TimetableImportParser.parse(rowText)
        val rawDrafts = TimetableImportParser.parse(visionText.text)

        val (bestText, bestDrafts) = when {
            gridDrafts.size >= rowDrafts.size && gridDrafts.isNotEmpty() -> gridText to gridDrafts
            rowDrafts.size >= rawDrafts.size && rowDrafts.isNotEmpty() -> rowText to rowDrafts
            rawDrafts.isNotEmpty() -> visionText.text to rawDrafts
            else -> (gridText.ifBlank { rowText }) to emptyList()
        }

        return TimetableOcrResult(reconstructedText = bestText, drafts = bestDrafts)
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > MAX_IMAGE_DIMENSION ||
            bounds.outHeight / sampleSize > MAX_IMAGE_DIMENSION
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    /**
     * Reconstructs 2D tabular timetables into clean `Day | Time | Subject` lines.
     * Supports both:
     *  - Mode A: Days across the top (Mon, Tue, Wed, Thu, Fri) + Times down the left column
     *  - Mode B: Times across the top + Days down the left column
     */
    internal fun reconstruct2DGrid(boxes: List<OcrLineBox>): String {
        if (boxes.size < 4) return ""

        reconstructDaysTopGrid(boxes)?.let { return it }
        reconstructTimesTopGrid(boxes)?.let { return it }
        return ""
    }

    private fun reconstructDaysTopGrid(boxes: List<OcrLineBox>): String? {
        val dayBoxes = boxes.filter { DAY_LABEL_ONLY_REGEX.matches(it.text.trim()) }
        if (dayBoxes.size < 2) return null

        // Find the horizontal band with the most day headers
        val headerBand = dayBoxes.maxByOrNull { anchor ->
            val tol = (anchor.height * 1.5f).coerceAtLeast(24f)
            dayBoxes.count { abs(it.centerY - anchor.centerY) <= tol }
        }?.let { anchor ->
            val tol = (anchor.height * 1.5f).coerceAtLeast(24f)
            dayBoxes.filter { abs(it.centerY - anchor.centerY) <= tol }
                .sortedBy { it.centerX }
        } ?: return null

        if (headerBand.size < 2) return null
        val headerBottom = headerBand.maxOf { it.bottom }
        val firstDayLeft = headerBand.first().left

        val belowHeader = boxes.filter { it.top >= headerBottom - 10 && it !in headerBand }
        val timeBoxes = belowHeader
            .filter { TIME_TOKEN_REGEX.containsMatchIn(it.text) && it.centerX <= firstDayLeft + 40 }
            .sortedBy { it.centerY }
            .ifEmpty {
                belowHeader.filter { TIME_TOKEN_REGEX.containsMatchIn(it.text) }.sortedBy { it.centerY }
            }
        if (timeBoxes.isEmpty()) return null

        val contentBoxes = belowHeader.filter { it !in timeBoxes && !DAY_LABEL_ONLY_REGEX.matches(it.text.trim()) }
        if (contentBoxes.isEmpty()) return null

        // Group content boxes into (dayHeader, timeBox) cells
        val cells = linkedMapOf<Pair<OcrLineBox, OcrLineBox>, MutableList<OcrLineBox>>()
        for (box in contentBoxes) {
            val nearestDay = headerBand.minByOrNull { abs(it.centerX - box.centerX) } ?: continue
            val nearestTime = timeBoxes.minByOrNull { abs(it.centerY - box.centerY) } ?: continue
            cells.getOrPut(nearestDay to nearestTime) { mutableListOf() }.add(box)
        }

        val lines = cells.entries.mapNotNull { (key, cellBoxes) ->
            val (dayBox, timeBox) = key
            val timeStr = TIME_TOKEN_REGEX.find(timeBox.text)?.value ?: return@mapNotNull null
            val merged = cellBoxes.sortedWith(compareBy({ it.top }, { it.left }))
                .joinToString(" ") { it.text.trim() }
                .trim()
            if (merged.length < 2) return@mapNotNull null
            "${dayBox.text.trim()} | $timeStr | $merged"
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    private fun reconstructTimesTopGrid(boxes: List<OcrLineBox>): String? {
        val timeBoxes = boxes.filter { TIME_TOKEN_REGEX.containsMatchIn(it.text) }
        if (timeBoxes.size < 2) return null

        val timeHeaderBand = timeBoxes.maxByOrNull { anchor ->
            val tol = (anchor.height * 1.5f).coerceAtLeast(24f)
            timeBoxes.count { abs(it.centerY - anchor.centerY) <= tol }
        }?.let { anchor ->
            val tol = (anchor.height * 1.5f).coerceAtLeast(24f)
            timeBoxes.filter { abs(it.centerY - anchor.centerY) <= tol }
                .sortedBy { it.centerX }
        } ?: return null

        if (timeHeaderBand.size < 2) return null
        val headerBottom = timeHeaderBand.maxOf { it.bottom }

        val belowHeader = boxes.filter { it.top >= headerBottom - 10 && it !in timeHeaderBand }
        val dayRows = belowHeader
            .filter { DAY_LABEL_ONLY_REGEX.matches(it.text.trim()) }
            .sortedBy { it.centerY }
        if (dayRows.isEmpty()) return null

        val contentBoxes = belowHeader.filter { it !in dayRows && !TIME_TOKEN_REGEX.containsMatchIn(it.text) }
        if (contentBoxes.isEmpty()) return null

        val cells = linkedMapOf<Pair<OcrLineBox, OcrLineBox>, MutableList<OcrLineBox>>()
        for (box in contentBoxes) {
            val nearestDay = dayRows.minByOrNull { abs(it.centerY - box.centerY) } ?: continue
            val nearestTime = timeHeaderBand.minByOrNull { abs(it.centerX - box.centerX) } ?: continue
            cells.getOrPut(nearestDay to nearestTime) { mutableListOf() }.add(box)
        }

        val lines = cells.entries.mapNotNull { (key, cellBoxes) ->
            val (dayBox, timeBox) = key
            val timeStr = TIME_TOKEN_REGEX.find(timeBox.text)?.value ?: return@mapNotNull null
            val merged = cellBoxes.sortedWith(compareBy({ it.top }, { it.left }))
                .joinToString(" ") { it.text.trim() }
                .trim()
            if (merged.length < 2) return@mapNotNull null
            "${dayBox.text.trim()} | $timeStr | $merged"
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    internal fun reconstructReadingRows(boxes: List<OcrLineBox>): String {
        if (boxes.isEmpty()) return ""
        val sorted = boxes.sortedBy { it.centerY }
        val rows = mutableListOf<MutableList<OcrLineBox>>()
        for (line in sorted) {
            val tolerance = (line.height * 0.65f).coerceAtLeast(10f)
            val lastRow = rows.lastOrNull()
            val lastCy = lastRow?.firstOrNull()?.centerY
            if (lastRow != null && lastCy != null && abs(line.centerY - lastCy) <= tolerance) {
                lastRow += line
            } else {
                rows += mutableListOf(line)
            }
        }
        return rows.joinToString("\n") { row ->
            row.sortedBy { it.left }.joinToString(" | ") { it.text.trim() }
        }
    }
}
