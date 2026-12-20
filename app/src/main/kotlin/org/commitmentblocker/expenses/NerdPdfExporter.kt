package org.commitmentblocker.expenses

import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.IncomeEntity
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

data class PdfExportResult(
    val succeeded: Boolean,
    val displayPath: String,
    val error: String? = null
)

/**
 * Generates a clean, multi-page native PDF monthly financial report using Android's
 * built-in [PdfDocument] (100% offline, zero third-party PDF bloat) and saves it to Downloads/Nerd/.
 */
@Singleton
class NerdPdfExporter @Inject constructor(
    @ApplicationContext private val context: Context
) {

    suspend fun exportMonthlyExpensesPdf(
        userDisplayName: String,
        currency: SupportedCurrency,
        monthIso: String, // e.g. "2026-12"
        expenses: List<ExpenseEntity>,
        incomes: List<IncomeEntity>,
        budgets: List<ExpenseBudgetEntity>
    ): PdfExportResult = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        try {
            val pageWidth = 595 // A4 at 72 dpi
            val pageHeight = 842
            val margin = 40f

            val titlePaint = Paint().apply {
                color = Color.parseColor("#111114")
                textSize = 20f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                isAntiAlias = true
            }
            val subPaint = Paint().apply {
                color = Color.parseColor("#555560")
                textSize = 11f
                isAntiAlias = true
            }
            val sectionPaint = Paint().apply {
                color = Color.parseColor("#111114")
                textSize = 14f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                isAntiAlias = true
            }
            val bodyPaint = Paint().apply {
                color = Color.parseColor("#222228")
                textSize = 11f
                isAntiAlias = true
            }
            val rightPaint = Paint(bodyPaint).apply {
                textAlign = Paint.Align.RIGHT
            }
            val linePaint = Paint().apply {
                color = Color.parseColor("#DDDDDF")
                strokeWidth = 1f
            }

            val monthExpenses = expenses.filter {
                it.currencyCode.equals(currency.code, ignoreCase = true) && it.localDateIso.startsWith(monthIso)
            }
            val monthIncome = incomes.filter {
                it.currencyCode.equals(currency.code, ignoreCase = true) && it.localDateIso.startsWith(monthIso)
            }
            val totalSpent = monthExpenses.sumOf { it.amountMinorUnits }
            val totalIncome = monthIncome.sumOf { it.amountMinorUnits }
            val netBalance = totalIncome - totalSpent
            val totalBudget = budgets.firstOrNull {
                it.currencyCode.equals(currency.code, ignoreCase = true) && it.category == TOTAL_BUDGET_KEY
            }?.monthlyLimitMinorUnits

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas
            var y = 56f

            fun newPageIfNeeded(neededHeight: Float) {
                if (y + neededHeight > pageHeight - 48f) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                    canvas = page.canvas
                    y = 52f
                }
            }

            // Header
            canvas.drawText("Nerd — Monthly Financial Report", margin, y, titlePaint)
            y += 18f
            canvas.drawText(
                "Profile: ${userDisplayName.ifBlank { "Local User" }}  |  Period: $monthIso  |  Currency: ${currency.code}  |  Generated: ${LocalDate.now()}",
                margin,
                y,
                subPaint
            )
            y += 14f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 26f

            // Summary block
            canvas.drawText("Summary", margin, y, sectionPaint)
            y += 20f
            canvas.drawText("Total Income", margin, y, bodyPaint)
            canvas.drawText(currency.formatMinorUnits(totalIncome), pageWidth - margin, y, rightPaint)
            y += 18f
            canvas.drawText("Total Expenses", margin, y, bodyPaint)
            canvas.drawText(currency.formatMinorUnits(totalSpent), pageWidth - margin, y, rightPaint)
            y += 18f
            canvas.drawText("Net Balance", margin, y, sectionPaint)
            canvas.drawText(
                (if (netBalance < 0) "-" else "") + currency.formatMinorUnits(kotlin.math.abs(netBalance)),
                pageWidth - margin,
                y,
                rightPaint
            )
            y += 18f
            if (totalBudget != null && totalBudget > 0L) {
                val pct = ((totalSpent * 100L) / totalBudget).toInt()
                canvas.drawText("Monthly Budget Cap ($pct% used)", margin, y, bodyPaint)
                canvas.drawText(currency.formatMinorUnits(totalBudget), pageWidth - margin, y, rightPaint)
                y += 18f
            }
            y += 12f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 24f

            // Category Breakdown
            val byCategory = monthExpenses
                .groupBy { it.category }
                .mapValues { (_, list) -> list.sumOf { it.amountMinorUnits } }
                .entries
                .sortedByDescending { it.value }

            if (byCategory.isNotEmpty()) {
                canvas.drawText("Spending by Category", margin, y, sectionPaint)
                y += 20f
                byCategory.forEach { (cat, sum) ->
                    newPageIfNeeded(20f)
                    canvas.drawText(cat, margin, y, bodyPaint)
                    canvas.drawText(currency.formatMinorUnits(sum), pageWidth - margin, y, rightPaint)
                    y += 18f
                }
                y += 10f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 24f
            }

            // Itemized Ledger
            newPageIfNeeded(36f)
            canvas.drawText("Itemized Expenses (${monthExpenses.size})", margin, y, sectionPaint)
            y += 20f

            if (monthExpenses.isEmpty()) {
                canvas.drawText("No expenses logged for $monthIso in ${currency.code}.", margin, y, subPaint)
            } else {
                monthExpenses.forEach { item ->
                    newPageIfNeeded(22f)
                    val label = "${item.localDateIso}  ·  ${item.title} (${item.category})"
                    canvas.drawText(label.take(62), margin, y, bodyPaint)
                    canvas.drawText(currency.formatMinorUnits(item.amountMinorUnits), pageWidth - margin, y, rightPaint)
                    y += 18f
                }
            }

            doc.finishPage(page)

            val fileName = "Nerd-Expenses-$monthIso-${currency.code}.pdf"
            val savedPath = writePdfToDownloads(doc, fileName)
            PdfExportResult(succeeded = true, displayPath = savedPath)
        } catch (e: Exception) {
            PdfExportResult(succeeded = false, displayPath = "", error = e.message ?: "PDF export failed")
        } finally {
            doc.close()
        }
    }

    private fun writePdfToDownloads(doc: PdfDocument, fileName: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Nerd")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create PDF file in Downloads/Nerd")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                doc.writeTo(out)
            } ?: throw IllegalStateException("Could not open PDF output stream")
            "Downloads/Nerd/$fileName"
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "Nerd"
            ).apply { mkdirs() }
            val file = File(dir, fileName)
            FileOutputStream(file).use { out -> doc.writeTo(out) }
            file.absolutePath
        }
    }

    companion object {
        const val TOTAL_BUDGET_KEY = "__TOTAL__"
    }
}
