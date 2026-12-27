package org.commitmentblocker.expenses

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.res.ResourcesCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.commitmentblocker.BuildConfig
import org.commitmentblocker.R
import org.commitmentblocker.persistence.ExpenseBudgetEntity
import org.commitmentblocker.persistence.ExpenseEntity
import org.commitmentblocker.persistence.IncomeEntity
import org.commitmentblocker.security.IntegritySigner
import org.commitmentblocker.security.KeystoreIntegrityManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class PdfExportResult(
    val succeeded: Boolean,
    val displayPath: String,
    val statementId: String? = null,
    val dataFingerprint: String? = null,
    val error: String? = null
)

enum class PdfVerificationStatus {
    VERIFIED_THIS_DEVICE,
    VERIFIED_INTEGRITY_OTHER_DEVICE,
    TAMPERED,
    UNVERIFIED_NO_SEAL
}

data class PdfVerificationResult(
    val status: PdfVerificationStatus,
    val headline: String,
    val details: String,
    val statementId: String? = null,
    val monthIso: String? = null,
    val currencyCode: String? = null,
    val profileName: String? = null,
    val generatedAt: String? = null,
    val shortFingerprint: String? = null
)

/**
 * Generates an official, Nerd-branded multi-page PDF financial statement using Android's
 * native [PdfDocument] (100% offline, zero third-party PDF bloat) and embeds a
 * tamper-evident SHA-256 + Android Keystore HMAC-SHA256 cryptographic seal.
 */
@Singleton
class NerdPdfExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val keystoreIntegrityManager: KeystoreIntegrityManager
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
            val margin = 36f
            val contentWidth = pageWidth - margin * 2f

            val fontRegular = ResourcesCompat.getFont(context, R.font.plus_jakarta_sans_regular) ?: Typeface.SANS_SERIF
            val fontMedium = ResourcesCompat.getFont(context, R.font.plus_jakarta_sans_medium) ?: Typeface.SANS_SERIF
            val fontSemiBold = ResourcesCompat.getFont(context, R.font.plus_jakarta_sans_semibold) ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            val fontBold = ResourcesCompat.getFont(context, R.font.plus_jakarta_sans_bold) ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            val fontMono = Typeface.MONOSPACE

            val monthExpenses = expenses
                .filter { it.currencyCode.equals(currency.code, ignoreCase = true) && it.localDateIso.startsWith(monthIso) }
                .sortedWith(compareByDescending<ExpenseEntity> { it.localDateIso }.thenByDescending { it.timestampEpochMs })
            val monthIncome = incomes
                .filter { it.currencyCode.equals(currency.code, ignoreCase = true) && it.localDateIso.startsWith(monthIso) }
                .sortedWith(compareByDescending<IncomeEntity> { it.localDateIso }.thenByDescending { it.timestampEpochMs })

            val totalSpent = monthExpenses.sumOf { it.amountMinorUnits }
            val totalIncome = monthIncome.sumOf { it.amountMinorUnits }
            val netBalance = totalIncome - totalSpent
            val totalBudget = budgets.firstOrNull {
                it.currencyCode.equals(currency.code, ignoreCase = true) && it.category == TOTAL_BUDGET_KEY
            }?.monthlyLimitMinorUnits

            val safeProfile = userDisplayName.ifBlank { "Local User" }
            val generatedAtIso = Instant.now().toString()
            val generatedDateLabel = LocalDate.now().toString()
            val prettyMonth = runCatching {
                YearMonth.parse(monthIso).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US))
            }.getOrDefault(monthIso)

            val canonicalData = buildCanonicalStatementPayload(
                profile = safeProfile,
                monthIso = monthIso,
                currencyCode = currency.code,
                totalIncome = totalIncome,
                totalSpent = totalSpent,
                netBalance = netBalance,
                totalBudget = totalBudget,
                expenses = monthExpenses,
                incomes = monthIncome
            )
            val dataSha256 = sha256Hex(canonicalData.toByteArray(Charsets.UTF_8))
            val statementId = "NRD-${monthIso.replace("-", "")}-${dataSha256.take(8).uppercase(Locale.US)}"

            // Crisp X-inspired light-paper palette with Nerd's new brand colors (print-ready white page)
            val bgColor = Color.parseColor("#FFFFFF")
            val cardFillColor = Color.parseColor("#F7F9F9")
            val cardAltFillColor = Color.parseColor("#EFF3F4")
            val rowAltFillColor = Color.parseColor("#F7F9F9")
            val cardStrokeColor = Color.parseColor("#E1E8ED")
            val brandBlue = Color.parseColor("#1D9BF0")
            val emeraldAccent = Color.parseColor("#00BA7C")
            val amberAccent = Color.parseColor("#D97706")
            val dangerAccent = Color.parseColor("#F4212E")
            val textPrimary = Color.parseColor("#0F1419")
            val textSecondary = Color.parseColor("#536471")
            val textMuted = Color.parseColor("#657786")
            val pillBgColor = Color.parseColor("#E8F5FD")
            val barTrackColor = Color.parseColor("#E6ECF0")

            val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 21f
                typeface = fontBold
            }
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = brandBlue
                textSize = 8.5f
                typeface = fontBold
                letterSpacing = 0.08f
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 9.5f
                typeface = fontRegular
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textMuted
                textSize = 8.5f
                typeface = fontRegular
            }
            val mutedRightPaint = Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT }
            val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 12.5f
                typeface = fontSemiBold
            }
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 8.5f
                typeface = fontMedium
            }
            val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 15f
                typeface = fontBold
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 9.5f
                typeface = fontRegular
            }
            val bodyMediumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 9.5f
                typeface = fontMedium
            }
            val rightAmountPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 9.5f
                typeface = fontSemiBold
                textAlign = Paint.Align.RIGHT
            }
            val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 8.2f
                typeface = fontMono
            }
            val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cardFillColor
                style = Paint.Style.FILL
            }
            val cardStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cardStrokeColor
                style = Paint.Style.STROKE
                strokeWidth = 0.85f
            }
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cardStrokeColor
                strokeWidth = 0.8f
            }

            fun drawPageBackdrop(canvas: Canvas, pageNumber: Int) {
                canvas.drawColor(bgColor)

                // Crisp top X Electric Blue accent bar
                val accentLine = Paint().apply { color = brandBlue; strokeWidth = 3f }
                canvas.drawLine(0f, 1.5f, pageWidth.toFloat(), 1.5f, accentLine)

                // Clean footer on white paper
                canvas.drawLine(margin, pageHeight - 38f, pageWidth - margin, pageHeight - 38f, dividerPaint)
                canvas.drawText(
                    "Nerd Official Statement  ·  100% Local & Offline  ·  Built by Bagomwa Raphael",
                    margin,
                    pageHeight - 22f,
                    mutedPaint
                )
                canvas.drawText(
                    "Page $pageNumber  ·  $statementId",
                    pageWidth - margin,
                    pageHeight - 22f,
                    mutedRightPaint
                )
            }

            fun drawNerdMonogram(canvas: Canvas, left: Float, top: Float, size: Float) {
                // Black rounded-square tile with generous safe-zone margin + white double-struck ℕ (matches Nerd v4.3 app icon)
                val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#000000")
                    style = Paint.Style.FILL
                }
                canvas.drawRoundRect(
                    RectF(left, top, left + size, top + size),
                    size * 0.24f,
                    size * 0.24f,
                    tilePaint
                )
                val pad = size * 0.23f
                val x0 = left + pad
                val y0 = top + pad
                val w = size - pad * 2f
                val h = size - pad * 2f
                val stemW = w * 0.14f

                val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.FILL
                }
                val diagStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.STROKE
                    strokeWidth = w * 0.105f
                    strokeCap = Paint.Cap.SQUARE
                    strokeJoin = Paint.Join.MITER
                }
                // Left vertical stem
                canvas.drawRect(x0, y0, x0 + stemW, y0 + h, whiteFill)
                // Right vertical stem
                canvas.drawRect(x0 + w - stemW, y0, x0 + w, y0 + h, whiteFill)
                // Hollow double-struck diagonal ribbon
                val ribbon = Path().apply {
                    moveTo(x0 + stemW * 0.6f, y0 + h * 0.04f)
                    lineTo(x0 + w * 0.34f, y0 + h * 0.04f)
                    lineTo(x0 + w - stemW * 0.6f, y0 + h * 0.96f)
                    lineTo(x0 + w * 0.66f, y0 + h * 0.96f)
                    close()
                }
                canvas.drawPath(ribbon, diagStroke)
            }

            fun drawCard(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, radius: Float = 12f, fill: Int = cardFillColor) {
                val rect = RectF(left, top, right, bottom)
                cardFillPaint.color = fill
                canvas.drawRoundRect(rect, radius, radius, cardFillPaint)
                canvas.drawRoundRect(rect, radius, radius, cardStrokePaint)
            }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas
            drawPageBackdrop(canvas, pageNum)
            var y = 34f

            fun startContinuationPage(repeatTableHeader: Boolean) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                drawPageBackdrop(canvas, pageNum)

                // Compact continuation header
                drawNerdMonogram(canvas, margin, 25f, 18f)
                canvas.drawText("Nerd", margin + 25f, 39f, sectionPaint)
                canvas.drawText("Monthly Financial Statement ($prettyMonth · ${currency.code})", margin + 64f, 39f, subPaint)
                canvas.drawLine(margin, 52f, pageWidth - margin, 52f, dividerPaint)
                y = 70f

                if (repeatTableHeader) {
                    drawCard(canvas, margin, y - 14f, pageWidth - margin, y + 8f, radius = 6f, fill = cardAltFillColor)
                    canvas.drawText("DATE", margin + 10f, y, labelPaint)
                    canvas.drawText("DESCRIPTION", margin + 88f, y, labelPaint)
                    canvas.drawText("CATEGORY", margin + 322f, y, labelPaint)
                    canvas.drawText("AMOUNT", pageWidth - margin - 10f, y, Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT })
                    y += 22f
                }
            }

            fun ensureSpace(neededHeight: Float, repeatTableHeader: Boolean = false) {
                if (y + neededHeight > pageHeight - 54f) {
                    startContinuationPage(repeatTableHeader)
                }
            }

            // === 1. OFFICIAL BRAND HEADER ===
            drawNerdMonogram(canvas, margin, y, 28f)
            canvas.drawText("Nerd", margin + 38f, y + 21f, brandPaint)

            // "OFFICIAL STATEMENT" pill badge
            val badgeText = "OFFICIAL STATEMENT"
            val badgeWidth = badgePaint.measureText(badgeText) + 18f
            val badgeLeft = margin + 98f
            val badgeRect = RectF(badgeLeft, y + 5.5f, badgeLeft + badgeWidth, y + 22.5f)
            val pillFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pillBgColor }
            canvas.drawRoundRect(badgeRect, 9f, 9f, pillFill)
            canvas.drawText(badgeText, badgeLeft + 9f, y + 17f, badgePaint)

            // Right-aligned Statement ID & Date
            val rightHeaderTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 9.5f
                typeface = fontSemiBold
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(statementId, pageWidth - margin, y + 12f, rightHeaderTitle)
            canvas.drawText("Issued $generatedDateLabel", pageWidth - margin, y + 24f, mutedRightPaint)

            y += 42f

            // === 2. PROFILE & METADATA STRIP ===
            drawCard(canvas, margin, y, pageWidth - margin, y + 50f, radius = 12f)
            val colW = contentWidth / 4f
            val metaItems = listOf(
                "ACCOUNT HOLDER" to safeProfile.take(20),
                "STATEMENT PERIOD" to prettyMonth,
                "CURRENCY" to "${currency.code} (${currency.symbol})",
                "APP VERSION" to "Nerd v${BuildConfig.VERSION_NAME}"
            )
            metaItems.forEachIndexed { idx, (k, v) ->
                val x = margin + 12f + idx * colW
                canvas.drawText(k, x, y + 19f, mutedPaint)
                canvas.drawText(v, x, y + 36f, bodyMediumPaint)
            }
            y += 64f

            // === 3. KPI SUMMARY CARDS (Income / Expenses / Net Balance) ===
            val gap = 10f
            val kpiW = (contentWidth - gap * 2f) / 3f
            val kpiH = 66f
            val netSign = if (netBalance < 0) "-" else ""
            val kpis = listOf(
                Triple("TOTAL INCOME", currency.formatMinorUnits(totalIncome), emeraldAccent),
                Triple("TOTAL EXPENSES", currency.formatMinorUnits(totalSpent), brandBlue),
                Triple(
                    "NET BALANCE",
                    "$netSign${currency.formatMinorUnits(abs(netBalance))}",
                    if (netBalance >= 0) textPrimary else dangerAccent
                )
            )
            kpis.forEachIndexed { idx, (label, value, valueColor) ->
                val left = margin + idx * (kpiW + gap)
                drawCard(canvas, left, y, left + kpiW, y + kpiH, radius = 12f)
                canvas.drawText(label, left + 12f, y + 21f, labelPaint)
                kpiValuePaint.color = valueColor
                kpiValuePaint.textSize = 15f
                val maxValueW = kpiW - 24f
                while (kpiValuePaint.measureText(value) > maxValueW && kpiValuePaint.textSize > 9.5f) {
                    kpiValuePaint.textSize -= 0.5f
                }
                canvas.drawText(value, left + 12f, y + 46f, kpiValuePaint)
            }
            y += kpiH + 14f

            // === 4. MONTHLY BUDGET UTILIZATION BAR (if set) ===
            if (totalBudget != null && totalBudget > 0L) {
                val pct = ((totalSpent * 100L) / totalBudget).toInt()
                val clampedRatio = (totalSpent.toFloat() / totalBudget.toFloat()).coerceIn(0f, 1f)
                val barColor = when {
                    pct >= 100 -> dangerAccent
                    pct >= 80 -> amberAccent
                    else -> brandBlue
                }
                drawCard(canvas, margin, y, pageWidth - margin, y + 54f, radius = 12f)
                canvas.drawText("Monthly Budget Cap", margin + 12f, y + 20f, bodyMediumPaint)
                val budgetRight = Paint(rightAmountPaint).apply { color = barColor }
                canvas.drawText(
                    "${currency.formatMinorUnits(totalSpent)} / ${currency.formatMinorUnits(totalBudget)}  ($pct% used)",
                    pageWidth - margin - 12f,
                    y + 20f,
                    budgetRight
                )
                val barLeft = margin + 12f
                val barRight = pageWidth - margin - 12f
                val barTop = y + 32f
                val barBottom = y + 40f
                val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barTrackColor }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barColor }
                canvas.drawRoundRect(RectF(barLeft, barTop, barRight, barBottom), 4f, 4f, trackPaint)
                if (clampedRatio > 0f) {
                    val fillRight = (barLeft + (barRight - barLeft) * clampedRatio).coerceAtLeast(barLeft + 8f)
                    canvas.drawRoundRect(RectF(barLeft, barTop, fillRight, barBottom), 4f, 4f, fillPaint)
                }
                y += 68f
            }

            // === 5. SPENDING BY CATEGORY (with visual bars) ===
            val byCategory = monthExpenses
                .groupBy { it.category }
                .mapValues { (_, list) -> list.sumOf { it.amountMinorUnits } }
                .entries
                .sortedByDescending { it.value }

            if (byCategory.isNotEmpty()) {
                val catCardHeight = 36f + byCategory.size * 26f + 10f
                ensureSpace(catCardHeight.coerceAtMost(140f))
                canvas.drawText("Spending by Category", margin, y + 12f, sectionPaint)
                y += 22f

                val maxCatAmount = byCategory.first().value.coerceAtLeast(1L)
                val barTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barTrackColor }
                val barFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = brandBlue }

                byCategory.forEach { (cat, sum) ->
                    ensureSpace(28f)
                    val pct = if (totalSpent > 0L) ((sum * 100L) / totalSpent).toInt() else 0
                    val ratio = (sum.toFloat() / maxCatAmount.toFloat()).coerceIn(0.03f, 1f)

                    drawCard(canvas, margin, y, pageWidth - margin, y + 24f, radius = 8f)
                    canvas.drawText(cat.take(22), margin + 10f, y + 15.5f, bodyMediumPaint)

                    val barStart = margin + 155f
                    val barEnd = margin + 355f
                    canvas.drawRoundRect(RectF(barStart, y + 9.5f, barEnd, y + 15f), 3f, 3f, barTrackPaint)
                    canvas.drawRoundRect(
                        RectF(barStart, y + 9.5f, barStart + (barEnd - barStart) * ratio, y + 15f),
                        3f,
                        3f,
                        barFillPaint
                    )

                    canvas.drawText("$pct%", barEnd + 10f, y + 15.5f, mutedPaint)
                    canvas.drawText(currency.formatMinorUnits(sum), pageWidth - margin - 10f, y + 15.5f, rightAmountPaint)
                    y += 28f
                }
                y += 10f
            }

            // === 6. ITEMIZED EXPENSES TABLE ===
            ensureSpace(56f)
            canvas.drawText("Itemized Expenses (${monthExpenses.size})", margin, y + 12f, sectionPaint)
            y += 24f

            // Table header
            drawCard(canvas, margin, y, pageWidth - margin, y + 22f, radius = 6f, fill = cardAltFillColor)
            canvas.drawText("DATE", margin + 10f, y + 14.5f, labelPaint)
            canvas.drawText("DESCRIPTION", margin + 88f, y + 14.5f, labelPaint)
            canvas.drawText("CATEGORY", margin + 322f, y + 14.5f, labelPaint)
            canvas.drawText("AMOUNT", pageWidth - margin - 10f, y + 14.5f, Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT })
            y += 28f

            if (monthExpenses.isEmpty()) {
                drawCard(canvas, margin, y, pageWidth - margin, y + 32f, radius = 8f)
                canvas.drawText("No expenses recorded for $prettyMonth in ${currency.code}.", margin + 12f, y + 20f, subPaint)
                y += 42f
            } else {
                monthExpenses.forEachIndexed { idx, item ->
                    ensureSpace(24f, repeatTableHeader = true)
                    val rowFill = if (idx % 2 == 0) bgColor else rowAltFillColor
                    val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rowFill }
                    canvas.drawRoundRect(RectF(margin, y - 4f, pageWidth - margin, y + 18f), 4f, 4f, rowPaint)

                    canvas.drawText(item.localDateIso, margin + 10f, y + 10f, mutedPaint)
                    canvas.drawText(item.title.take(36), margin + 88f, y + 10f, bodyPaint)
                    canvas.drawText(item.category.take(18), margin + 322f, y + 10f, subPaint)
                    canvas.drawText(currency.formatMinorUnits(item.amountMinorUnits), pageWidth - margin - 10f, y + 10f, rightAmountPaint)
                    y += 23f
                }
                y += 10f
            }

            // === 7. OFFICIAL CRYPTOGRAPHIC VERIFICATION SEAL CARD ===
            ensureSpace(96f)
            drawCard(canvas, margin, y, pageWidth - margin, y + 84f, radius = 12f, fill = Color.parseColor("#F4FAFE"))
            val sealBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 29, 155, 240)
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
            canvas.drawRoundRect(RectF(margin, y, pageWidth - margin, y + 84f), 12f, 12f, sealBorder)

            canvas.drawText("OFFICIAL NERD CRYPTOGRAPHIC SEAL", margin + 14f, y + 20f, badgePaint)
            canvas.drawText("Statement ID:  $statementId", margin + 14f, y + 38f, monoPaint)
            canvas.drawText("Data SHA-256:  ${dataSha256.take(40)}...", margin + 14f, y + 52f, monoPaint)
            canvas.drawText(
                "Verify authenticity offline: Open Nerd -> Expenses -> PDF Statement -> Verify.",
                margin + 14f,
                y + 70f,
                subPaint
            )

            doc.finishPage(page)

            // Render PDF bytes in memory so we can seal the exact file bytes with SHA-256 + Keystore HMAC
            val rawOut = ByteArrayOutputStream()
            doc.writeTo(rawOut)
            val rawPdfBytes = rawOut.toByteArray()

            val sealedPdfBytes = appendVerificationSeal(
                rawPdfBytes = rawPdfBytes,
                statementId = statementId,
                monthIso = monthIso,
                currencyCode = currency.code,
                profileName = safeProfile,
                dataSha256 = dataSha256,
                generatedAtIso = generatedAtIso,
                appVersion = BuildConfig.VERSION_NAME,
                signer = keystoreIntegrityManager
            )

            val fileName = "Nerd-Statement-$monthIso-${currency.code}.pdf"
            val savedPath = writeBytesToDownloads(sealedPdfBytes, fileName)
            PdfExportResult(
                succeeded = true,
                displayPath = savedPath,
                statementId = statementId,
                dataFingerprint = dataSha256.take(16).uppercase(Locale.US)
            )
        } catch (e: Exception) {
            PdfExportResult(succeeded = false, displayPath = "", error = e.message ?: "PDF export failed")
        } finally {
            doc.close()
        }
    }

    suspend fun verifyPdfUri(uri: Uri): PdfVerificationResult = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_VERIFY_PDF_BYTES) {
                        return@withContext PdfVerificationResult(
                            status = PdfVerificationStatus.UNVERIFIED_NO_SEAL,
                            headline = "File too large",
                            details = "Selected PDF exceeds the 15 MB verification limit."
                        )
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
                ?: return@withContext PdfVerificationResult(
                    status = PdfVerificationStatus.UNVERIFIED_NO_SEAL,
                    headline = "Could not read PDF",
                    details = "Unable to open the selected file."
                )
            verifyPdfBytes(bytes, keystoreIntegrityManager)
        } catch (e: Exception) {
            PdfVerificationResult(
                status = PdfVerificationStatus.UNVERIFIED_NO_SEAL,
                headline = "Verification error",
                details = e.message ?: "Failed to read PDF file."
            )
        }
    }

    private fun writeBytesToDownloads(bytes: ByteArray, fileName: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Nerd")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create PDF file in Downloads/Nerd")
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } ?: throw IllegalStateException("Could not open PDF output stream")
            } catch (e: Exception) {
                runCatching { context.contentResolver.delete(uri, null, null) }
                throw e
            }
            "Downloads/Nerd/$fileName"
        } else {
            val publicTarget = runCatching {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "Nerd"
                ).apply { mkdirs() }
                val file = File(dir, fileName)
                FileOutputStream(file).use { out -> out.write(bytes) }
                file.absolutePath
            }.getOrNull()
            if (publicTarget != null) {
                publicTarget
            } else {
                val fallbackDir = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                    "Nerd"
                ).apply { mkdirs() }
                val file = File(fallbackDir, fileName)
                FileOutputStream(file).use { out -> out.write(bytes) }
                file.absolutePath
            }
        }
    }

    companion object {
        const val TOTAL_BUDGET_KEY = "__TOTAL__"
        private const val SEAL_MARKER = "\n%NERD_SEAL_V1:"
        private const val MAX_VERIFY_PDF_BYTES = 15 * 1024 * 1024

        fun buildCanonicalStatementPayload(
            profile: String,
            monthIso: String,
            currencyCode: String,
            totalIncome: Long,
            totalSpent: Long,
            netBalance: Long,
            totalBudget: Long?,
            expenses: List<ExpenseEntity>,
            incomes: List<IncomeEntity>
        ): String {
            val sb = StringBuilder()
            sb.append("NERD_STATEMENT_V1|")
            sb.append(profile).append('|')
            sb.append(monthIso).append('|')
            sb.append(currencyCode).append('|')
            sb.append(totalIncome).append('|')
            sb.append(totalSpent).append('|')
            sb.append(netBalance).append('|')
            sb.append(totalBudget ?: -1L).append('\n')
            expenses.forEach { e ->
                sb.append("E|").append(e.localDateIso).append('|').append(e.category).append('|')
                    .append(e.title).append('|').append(e.amountMinorUnits).append('\n')
            }
            incomes.forEach { i ->
                sb.append("I|").append(i.localDateIso).append('|').append(i.title).append('|')
                    .append(i.amountMinorUnits).append('\n')
            }
            return sb.toString()
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun sealSigningPayload(pdfSha256: String, statementId: String, dataSha256: String): String =
            "NERD_PDF_SEAL_V1|$statementId|$pdfSha256|$dataSha256"

        fun appendVerificationSeal(
            rawPdfBytes: ByteArray,
            statementId: String,
            monthIso: String,
            currencyCode: String,
            profileName: String,
            dataSha256: String,
            generatedAtIso: String,
            appVersion: String,
            signer: IntegritySigner
        ): ByteArray {
            val pdfSha256 = sha256Hex(rawPdfBytes)
            val hmac = signer.sign(sealSigningPayload(pdfSha256, statementId, dataSha256))
            val json = buildString {
                append('{')
                append("\"v\":\"1\",")
                append("\"statementId\":\"").append(escapeJson(statementId)).append("\",")
                append("\"month\":\"").append(escapeJson(monthIso)).append("\",")
                append("\"currency\":\"").append(escapeJson(currencyCode)).append("\",")
                append("\"profile\":\"").append(escapeJson(profileName)).append("\",")
                append("\"dataSha256\":\"").append(escapeJson(dataSha256)).append("\",")
                append("\"pdfSha256\":\"").append(escapeJson(pdfSha256)).append("\",")
                append("\"deviceHmac\":\"").append(escapeJson(hmac)).append("\",")
                append("\"generatedAt\":\"").append(escapeJson(generatedAtIso)).append("\",")
                append("\"appVersion\":\"").append(escapeJson(appVersion)).append('"')
                append('}')
            }

            val trailer = (SEAL_MARKER + json + "\n").toByteArray(Charsets.UTF_8)
            return rawPdfBytes + trailer
        }

        fun verifyPdfBytes(
            fileBytes: ByteArray,
            signer: IntegritySigner
        ): PdfVerificationResult {
            val markerBytes = SEAL_MARKER.toByteArray(Charsets.UTF_8)
            val markerIndex = lastIndexOfBytes(fileBytes, markerBytes)
            if (markerIndex < 0) {
                return PdfVerificationResult(
                    status = PdfVerificationStatus.UNVERIFIED_NO_SEAL,
                    headline = "Unverified PDF",
                    details = "No official Nerd cryptographic seal was found. This file was not generated by Nerd or was re-saved by an external PDF editor."
                )
            }

            val bodyBytes = fileBytes.copyOfRange(0, markerIndex)
            val jsonStr = String(
                fileBytes,
                markerIndex + markerBytes.size,
                fileBytes.size - (markerIndex + markerBytes.size),
                Charsets.UTF_8
            ).trim()

            return try {
                val fields = parseFlatJsonObject(jsonStr)
                val statementId = fields["statementId"] ?: error("missing statementId")
                val monthIso = fields["month"].orEmpty()
                val currencyCode = fields["currency"].orEmpty()
                val profileName = fields["profile"].orEmpty()
                val dataSha256 = fields["dataSha256"] ?: error("missing dataSha256")
                val expectedPdfSha256 = fields["pdfSha256"] ?: error("missing pdfSha256")
                val deviceHmac = fields["deviceHmac"] ?: error("missing deviceHmac")
                val generatedAt = fields["generatedAt"].orEmpty()

                val actualPdfSha256 = sha256Hex(bodyBytes)
                if (!actualPdfSha256.equals(expectedPdfSha256, ignoreCase = true)) {
                    return PdfVerificationResult(
                        status = PdfVerificationStatus.TAMPERED,
                        headline = "PDF Tampered / Modified",
                        details = "The PDF content does not match its embedded SHA-256 seal. Someone edited this document after Nerd exported it.",
                        statementId = statementId,
                        monthIso = monthIso,
                        currencyCode = currencyCode,
                        profileName = profileName,
                        generatedAt = generatedAt,
                        shortFingerprint = dataSha256.take(16).uppercase(Locale.US)
                    )
                }

                val hmacValid = signer.verify(
                    sealSigningPayload(expectedPdfSha256, statementId, dataSha256),
                    deviceHmac
                )
                if (hmacValid) {
                    PdfVerificationResult(
                        status = PdfVerificationStatus.VERIFIED_THIS_DEVICE,
                        headline = "Authentic Nerd Statement",
                        details = "Verified by Android Keystore hardware seal on this device. File bytes and financial totals are 100% untampered.",
                        statementId = statementId,
                        monthIso = monthIso,
                        currencyCode = currencyCode,
                        profileName = profileName,
                        generatedAt = generatedAt,
                        shortFingerprint = dataSha256.take(16).uppercase(Locale.US)
                    )
                } else {
                    PdfVerificationResult(
                        status = PdfVerificationStatus.VERIFIED_INTEGRITY_OTHER_DEVICE,
                        headline = "Unverified Signer (Other Device)",
                        details = "File bytes match the embedded SHA-256 checksum, but the Android Keystore hardware signature does not match this device, so authenticity cannot be confirmed here.",
                        statementId = statementId,
                        monthIso = monthIso,
                        currencyCode = currencyCode,
                        profileName = profileName,
                        generatedAt = generatedAt,
                        shortFingerprint = dataSha256.take(16).uppercase(Locale.US)
                    )
                }
            } catch (_: Exception) {
                PdfVerificationResult(
                    status = PdfVerificationStatus.TAMPERED,
                    headline = "Corrupted Seal",
                    details = "The embedded Nerd seal is malformed or damaged."
                )
            }
        }

        private fun escapeJson(value: String): String =
            value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")

        private fun parseFlatJsonObject(raw: String): Map<String, String> {
            val map = mutableMapOf<String, String>()
            val regex = Regex("\"([^\"]+)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            regex.findAll(raw).forEach { m ->
                val k = m.groupValues[1]
                val v = unescapeJsonString(m.groupValues[2])
                map[k] = v
            }
            return map
        }

        private fun unescapeJsonString(escaped: String): String {
            val sb = StringBuilder(escaped.length)
            var i = 0
            while (i < escaped.length) {
                val c = escaped[i]
                if (c == '\\' && i + 1 < escaped.length) {
                    when (val next = escaped[i + 1]) {
                        '\\' -> sb.append('\\')
                        '"' -> sb.append('"')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        else -> sb.append(next)
                    }
                    i += 2
                } else {
                    sb.append(c)
                    i++
                }
            }
            return sb.toString()
        }

        private fun lastIndexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
            if (needle.isEmpty() || haystack.size < needle.size) return -1
            for (i in haystack.size - needle.size downTo 0) {
                var matched = true
                for (j in needle.indices) {
                    if (haystack[i + j] != needle[j]) {
                        matched = false
                        break
                    }
                }
                if (matched) return i
            }
            return -1
        }
    }
}
