package org.commitmentblocker.focus

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TimetableOcrResult(
    val reconstructedText: String,
    val drafts: List<ParsedTimetableDraft>
)

/**
 * Fully on-device ML Kit OCR scanner for timetable screenshots & photos.
 * Reconstructs visual reading order by grouping lines with similar vertical coordinates so
 * tabular schedules (Day | Time | Subject | Room) parse accurately offline.
 */
object TimetableOcrScanner {

    suspend fun scanImageUri(context: Context, uri: Uri): TimetableOcrResult {
        val image = InputImage.fromFilePath(context, uri)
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
        }

        val reconstructed = reconstructReadingOrder(visionText)
        val drafts = TimetableImportParser.parse(reconstructed)
            .ifEmpty { TimetableImportParser.parse(visionText.text) }
        return TimetableOcrResult(reconstructedText = reconstructed, drafts = drafts)
    }

    private fun reconstructReadingOrder(visionText: Text): String {
        val allLines = visionText.textBlocks
            .flatMap { it.lines }
            .filter { it.text.isNotBlank() }
        if (allLines.isEmpty()) return visionText.text

        // Sort top-to-bottom, then cluster lines that sit on the same visual row
        val sorted = allLines.sortedBy { it.boundingBox?.centerY() ?: 0 }
        val rows = mutableListOf<MutableList<Text.Line>>()
        for (line in sorted) {
            val box = line.boundingBox
            val cy = box?.centerY() ?: 0
            val height = (box?.height() ?: 24).coerceAtLeast(12)
            val tolerance = (height * 0.65f).toInt().coerceAtLeast(10)

            val lastRow = rows.lastOrNull()
            val lastCy = lastRow?.firstOrNull()?.boundingBox?.centerY()
            if (lastRow != null && lastCy != null && kotlin.math.abs(cy - lastCy) <= tolerance) {
                lastRow += line
            } else {
                rows += mutableListOf(line)
            }
        }

        return rows.joinToString("\n") { row ->
            row.sortedBy { it.boundingBox?.left ?: 0 }
                .joinToString(" | ") { it.text.trim() }
        }
    }
}
