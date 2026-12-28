package com.example.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.CalendarDate
import com.example.data.FatEntry
import com.example.data.MilkRecord
import com.example.data.PaymentRecord
import com.example.data.formatInr
import com.example.data.formatQuantity
import com.example.data.formatRate
import com.example.data.round2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class ExportScope {
    MONTH,
    ALL_TIME,
}

data class ExportReportData(
    val periodLabel: String,
    val fileSlug: String,
    val dairyName: String?,
    val defaultRate: Double,
    val records: List<MilkRecord>,
    val payments: List<PaymentRecord>,
    val totalEarnings: Double,
    val totalLitres: Double,
    val morningLitres: Double,
    val eveningLitres: Double,
    val morningAmount: Double,
    val eveningAmount: Double,
    val avgFat: Double,
    val avgRatePerLitre: Double,
    val daysWithMilk: Int,
    val avgLitresPerDay: Double,
    val allTimeEarned: Double,
    val allTimeReceived: Double,
    val balanceDue: Double,
)

private data class ShiftDetailLine(
    val shiftLabel: String,
    val isMorning: Boolean,
    val entry: FatEntry,
    val rateMultiplier: Double,
) {
    val ratePerLitre: Double get() = round2(entry.fat * rateMultiplier)
    val amount: Double get() = entry.amount(rateMultiplier)
}

private fun MilkRecord.detailLines(): List<ShiftDetailLine> {
    val list = mutableListOf<ShiftDetailLine>()
    morningEntries.forEach { e ->
        list.add(ShiftDetailLine("Morning", true, e, rateMultiplier))
    }
    eveningEntries.forEach { e ->
        list.add(ShiftDetailLine("Evening", false, e, rateMultiplier))
    }
    return list
}

private fun MilkRecord.weightedAvgFat(): Double {
    val valid = (morningEntries + eveningEntries).filter { it.litre > 0.0 && it.fat > 0.0 }
    val denom = valid.sumOf { it.litre }
    return if (denom > 0.0) round2(valid.sumOf { it.litre * it.fat } / denom) else 0.0
}

object MilkReportExporter {

    private val ColorDeepForest = Color.parseColor("#0B2A20")
    private val ColorEmeraldDark = Color.parseColor("#0E5E46")
    private val ColorMintSoft = Color.parseColor("#E6F7F0")
    private val ColorDayHeader = Color.parseColor("#EEF7F3")
    private val ColorDayTotalBg = Color.parseColor("#F5FAF8")
    private val ColorCardBorder = Color.parseColor("#CBE2D8")
    private val ColorInk = Color.parseColor("#0D1F18")
    private val ColorMuted = Color.parseColor("#4F6A5F")
    private val ColorAmberText = Color.parseColor("#B45309")
    private val ColorIndigoText = Color.parseColor("#3158B5")
    private val ColorWhite = Color.WHITE
    private val ColorBgLight = Color.parseColor("#F7FAF8")

    suspend fun exportPdf(context: Context, data: ExportReportData): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val outFile = File(exportsDir, "MilkRecord_${data.fileSlug}.pdf")

                val pageWidth = 595
                val pageHeight = 842
                val margin = 30f
                val contentWidth = pageWidth - margin * 2f
                val maxY = pageHeight - 54f

                val pdf = PdfDocument()
                var pageNumber = 1
                var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                var canvas = page.canvas

                val sortedRecords = data.records.sortedBy { it.dateKey }
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorWhite
                    textSize = 19f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#CCF7E7")
                    textSize = 9.5f
                }
                val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorEmeraldDark
                    textSize = 10.5f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorMuted
                    textSize = 8.8f
                }
                val valueBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorInk
                    textSize = 13f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                val dayTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorDeepForest
                    textSize = 9.5f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorInk
                    textSize = 8.8f
                }
                val cellBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorInk
                    textSize = 8.8f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val cellMonoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorInk
                    textSize = 8.8f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                }
                val cellMonoBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorInk
                    textSize = 8.8f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                val totalBarTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorEmeraldDark
                    textSize = 8.8f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val totalBarMonoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorEmeraldDark
                    textSize = 9f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = ColorCardBorder
                    strokeWidth = 0.9f
                }
                val dividerPaint = Paint().apply {
                    color = ColorCardBorder
                    strokeWidth = 0.7f
                }

                // Table column x-coordinates (total width = 535f)
                val colDate = margin + 8f
                val colShift = margin + 106f
                val colQtyRight = margin + 228f
                val colFatRight = margin + 292f
                val colMultRight = margin + 356f
                val colRateLRight = margin + 434f
                val colAmtRight = pageWidth - margin - 8f

                fun drawRight(c: Canvas, text: String, rightX: Float, baselineY: Float, paint: Paint) {
                    c.drawText(text, rightX - paint.measureText(text), baselineY, paint)
                }

                fun drawPageFooter(c: Canvas, num: Int) {
                    val footerY = pageHeight - 22f
                    c.drawLine(margin, footerY - 13f, pageWidth - margin, footerY - 13f, dividerPaint)
                    val fPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ColorMuted
                        textSize = 8.5f
                    }
                    c.drawText("Made by Sumit · Milk Record Detailed Statement", margin, footerY, fPaint)
                    val pageText = "Page $num"
                    drawRight(c, pageText, pageWidth - margin, footerY, fPaint)
                }

                fun drawTableHeader(c: Canvas, topY: Float): Float {
                    val hdr = RectF(margin, topY, pageWidth - margin, topY + 23f)
                    fillPaint.color = ColorDeepForest
                    c.drawRoundRect(hdr, 5f, 5f, fillPaint)
                    val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ColorWhite
                        textSize = 8.4f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    val baseY = topY + 14.8f
                    c.drawText("DATE", colDate, baseY, thPaint)
                    c.drawText("SHIFT", colShift, baseY, thPaint)
                    drawRight(c, "QTY (L/KG)", colQtyRight, baseY, thPaint)
                    drawRight(c, "FAT", colFatRight, baseY, thPaint)
                    drawRight(c, "MULT", colMultRight, baseY, thPaint)
                    drawRight(c, "RATE / L", colRateLRight, baseY, thPaint)
                    drawRight(c, "AMOUNT", colAmtRight, baseY, thPaint)
                    return topY + 26f
                }

                fun startNewPage(withLedgerHeader: Boolean): Float {
                    drawPageFooter(canvas, pageNumber)
                    pdf.finishPage(page)
                    pageNumber++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    canvas = page.canvas
                    var nextY = margin
                    if (withLedgerHeader) {
                        nextY = drawTableHeader(canvas, nextY)
                    }
                    return nextY
                }

                // Header Banner
                val headerRect = RectF(margin, margin, pageWidth - margin, margin + 74f)
                fillPaint.shader = LinearGradient(
                    headerRect.left, headerRect.top, headerRect.right, headerRect.bottom,
                    ColorDeepForest, ColorEmeraldDark, Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(headerRect, 12f, 12f, fillPaint)
                fillPaint.shader = null

                val mainHeading = data.dairyName?.takeIf { it.isNotBlank() }
                    ?.let { "Milk Record — $it" } ?: "Detailed Milk Record Statement"
                canvas.drawText(mainHeading, margin + 16f, margin + 30f, titlePaint)
                canvas.drawText(
                    "Period: ${data.periodLabel}   •   Default Rate ×${formatRate(data.defaultRate)}   •   Generated ${CalendarDate.today().formatLong()}",
                    margin + 16f,
                    margin + 52f,
                    subHeaderPaint
                )

                var y = headerRect.bottom + 14f

                // Summary KPI Row (4 cards)
                val boxGap = 8f
                val boxW = (contentWidth - boxGap * 3f) / 4f
                val boxH = 52f
                val kpis = listOf(
                    "Period Earnings" to formatInr(data.totalEarnings),
                    "Total Qty (L/kg)" to "${formatQuantity(data.totalLitres)} L",
                    "Avg Fat / Rate" to "${formatQuantity(data.avgFat)} · ${formatInr(data.avgRatePerLitre)}",
                    "Balance Due" to formatInr(data.balanceDue),
                )
                kpis.forEachIndexed { i, (k, v) ->
                    val left = margin + i * (boxW + boxGap)
                    val rect = RectF(left, y, left + boxW, y + boxH)
                    fillPaint.color = if (i == 0) ColorMintSoft else ColorBgLight
                    canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
                    canvas.drawRoundRect(rect, 8f, 8f, strokePaint)
                    canvas.drawText(k, left + 9f, y + 17f, labelPaint)
                    val p = if (v.length > 12) Paint(valueBoldPaint).apply { textSize = 10.5f } else valueBoldPaint
                    canvas.drawText(v, left + 9f, y + 38f, p)
                }
                y += boxH + 8f

                // Shift breakdown bar
                val shiftStrip = RectF(margin, y, pageWidth - margin, y + 24f)
                fillPaint.color = ColorBgLight
                canvas.drawRoundRect(shiftStrip, 6f, 6f, fillPaint)
                canvas.drawRoundRect(shiftStrip, 6f, 6f, strokePaint)
                val shiftSummary = "Morning: ${formatQuantity(data.morningLitres)} L (${formatInr(data.morningAmount)})   |   " +
                    "Evening: ${formatQuantity(data.eveningLitres)} L (${formatInr(data.eveningAmount)})   |   " +
                    "Days: ${data.daysWithMilk}   |   Avg/Day: ${formatQuantity(data.avgLitresPerDay)} L"
                canvas.drawText(shiftSummary, margin + 10f, y + 15.2f, labelPaint)
                y += 38f

                // Daily Detailed Ledger Section
                canvas.drawText("DAILY DETAILED MILK LEDGER (KG/L, FAT, RATE & TOTALS)", margin, y, sectionPaint)
                y += 8f
                y = drawTableHeader(canvas, y)

                val dayHdrH = 19f
                val entryRowH = 17.5f
                val dayTotH = 19.5f

                if (sortedRecords.isEmpty()) {
                    canvas.drawText("No milk records found for this period.", margin + 10f, y + 18f, labelPaint)
                    y += 30f
                } else {
                    sortedRecords.forEach { rec ->
                        val lines = rec.detailLines()
                        val minFirstBlock = dayHdrH + (if (lines.isEmpty()) entryRowH else minOf(lines.size, 2) * entryRowH)
                        if (y + minFirstBlock > maxY) {
                            y = startNewPage(withLedgerHeader = true)
                        }

                        val dateStr = CalendarDate.parseIso(rec.dateKey)?.formatLong() ?: rec.dateKey
                        val dayAvgFat = rec.weightedAvgFat()

                        // Day Header Strip
                        fillPaint.color = ColorDayHeader
                        canvas.drawRect(margin, y, pageWidth - margin, y + dayHdrH, fillPaint)
                        canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
                        canvas.drawText(dateStr, colDate, y + 13f, dayTitlePaint)
                        val dayRateText = "Day Rate: ×${formatRate(rec.rateMultiplier)}   •   Avg Fat: ${formatQuantity(dayAvgFat)}"
                        drawRight(canvas, dayRateText, colAmtRight, y + 13f, labelPaint)
                        y += dayHdrH

                        // Individual Morning & Evening Entry Rows
                        if (lines.isEmpty()) {
                            canvas.drawText("No shift entries", colShift, y + 12f, labelPaint)
                            y += entryRowH
                        } else {
                            lines.forEach { line ->
                                if (y + entryRowH > maxY) {
                                    y = startNewPage(withLedgerHeader = true)
                                    // Repeat mini date context on continuation page
                                    fillPaint.color = ColorDayHeader
                                    canvas.drawRect(margin, y, pageWidth - margin, y + 15f, fillPaint)
                                    canvas.drawText("$dateStr (cont.)", colDate, y + 11f, labelPaint)
                                    y += 15f
                                }
                                val baseY = y + 12.2f
                                val shiftPaint = Paint(cellBoldPaint).apply {
                                    color = if (line.isMorning) ColorAmberText else ColorIndigoText
                                }
                                canvas.drawText(dateStr, colDate, baseY, labelPaint)
                                canvas.drawText(line.shiftLabel, colShift, baseY, shiftPaint)
                                drawRight(canvas, "${formatQuantity(line.entry.litre)} L", colQtyRight, baseY, cellMonoPaint)
                                drawRight(canvas, formatQuantity(line.entry.fat), colFatRight, baseY, cellMonoPaint)
                                drawRight(canvas, "×${formatRate(line.rateMultiplier)}", colMultRight, baseY, cellMonoPaint)
                                drawRight(canvas, "${formatInr(line.ratePerLitre)}/L", colRateLRight, baseY, cellMonoPaint)
                                drawRight(canvas, formatInr(line.amount), colAmtRight, baseY, cellMonoBoldPaint)
                                y += entryRowH
                            }
                        }

                        // Day Total Row
                        if (y + dayTotH > maxY) {
                            y = startNewPage(withLedgerHeader = true)
                        }
                        fillPaint.color = ColorDayTotalBg
                        canvas.drawRect(margin, y, pageWidth - margin, y + dayTotH, fillPaint)
                        canvas.drawLine(margin, y, pageWidth - margin, y, Paint().apply {
                            color = ColorCardBorder
                            strokeWidth = 0.6f
                        })
                        val totBaseY = y + 13.2f
                        canvas.drawText(
                            "Day Total  (M ${formatQuantity(rec.morningLitres)} L · E ${formatQuantity(rec.eveningLitres)} L)",
                            colDate,
                            totBaseY,
                            totalBarTextPaint
                        )
                        drawRight(canvas, "${formatQuantity(rec.totalLitres)} L", colQtyRight, totBaseY, totalBarMonoPaint)
                        drawRight(canvas, formatQuantity(dayAvgFat), colFatRight, totBaseY, totalBarMonoPaint)
                        drawRight(canvas, "×${formatRate(rec.rateMultiplier)}", colMultRight, totBaseY, totalBarMonoPaint)
                        val dayAvgRate = if (rec.totalLitres > 0.0) round2(rec.totalAmount / rec.totalLitres) else 0.0
                        drawRight(canvas, "${formatInr(dayAvgRate)}/L", colRateLRight, totBaseY, totalBarMonoPaint)
                        drawRight(canvas, formatInr(rec.totalAmount), colAmtRight, totBaseY, totalBarMonoPaint)
                        y += dayTotH
                        canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
                        y += 5f
                    }

                    // Grand Total Bar
                    if (y + 26f > maxY) {
                        y = startNewPage(withLedgerHeader = false)
                    }
                    val gtRect = RectF(margin, y, pageWidth - margin, y + 24f)
                    fillPaint.color = ColorMintSoft
                    canvas.drawRoundRect(gtRect, 5f, 5f, fillPaint)
                    canvas.drawRoundRect(gtRect, 5f, 5f, strokePaint)
                    val gtBase = y + 15.5f
                    canvas.drawText("PERIOD GRAND TOTAL (${data.daysWithMilk} days)", colDate, gtBase, sectionPaint)
                    drawRight(canvas, "${formatQuantity(data.totalLitres)} L", colQtyRight, gtBase, totalBarMonoPaint)
                    drawRight(canvas, formatQuantity(data.avgFat), colFatRight, gtBase, totalBarMonoPaint)
                    drawRight(canvas, "avg", colMultRight, gtBase, labelPaint)
                    drawRight(canvas, "${formatInr(data.avgRatePerLitre)}/L", colRateLRight, gtBase, totalBarMonoPaint)
                    drawRight(canvas, formatInr(data.totalEarnings), colAmtRight, gtBase, totalBarMonoPaint)
                    y += 38f
                }

                // Payment History Section
                if (data.payments.isNotEmpty()) {
                    if (y + 70f > maxY) {
                        y = startNewPage(withLedgerHeader = false)
                    }
                    canvas.drawText("PAYMENT HISTORY (${data.periodLabel})", margin, y, sectionPaint)
                    y += 8f

                    val pHdr = RectF(margin, y, pageWidth - margin, y + 20f)
                    fillPaint.color = ColorDeepForest
                    canvas.drawRoundRect(pHdr, 4f, 4f, fillPaint)
                    val pTh = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ColorWhite
                        textSize = 8.4f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    canvas.drawText("DATE", margin + 8f, y + 13.2f, pTh)
                    canvas.drawText("MODE", margin + 120f, y + 13.2f, pTh)
                    canvas.drawText("NOTE", margin + 225f, y + 13.2f, pTh)
                    drawRight(canvas, "AMOUNT", colAmtRight, y + 13.2f, pTh)
                    y += 22f

                    data.payments.forEachIndexed { idx, p ->
                        if (y + 18f > maxY) {
                            y = startNewPage(withLedgerHeader = false)
                        }
                        if (idx % 2 == 1) {
                            fillPaint.color = ColorDayTotalBg
                            canvas.drawRect(margin, y, pageWidth - margin, y + 18f, fillPaint)
                        }
                        val base = y + 12.5f
                        val dateStr = CalendarDate.parseIso(p.dateKey)?.formatLong() ?: p.dateKey
                        val noteStr = (p.note?.takeIf { it.isNotBlank() } ?: "—").take(36)
                        canvas.drawText(dateStr, margin + 8f, base, cellPaint)
                        canvas.drawText(p.mode, margin + 120f, base, cellBoldPaint)
                        canvas.drawText(noteStr, margin + 225f, base, labelPaint)
                        drawRight(canvas, formatInr(p.amount), colAmtRight, base, cellMonoBoldPaint)
                        y += 18f
                    }
                    y += 14f
                }

                // Account Balance Summary
                if (y + 84f > maxY) {
                    y = startNewPage(withLedgerHeader = false)
                }
                canvas.drawText("ACCOUNT BALANCE SUMMARY", margin, y, sectionPaint)
                y += 8f
                val balRect = RectF(margin, y, pageWidth - margin, y + 60f)
                fillPaint.color = ColorMintSoft
                canvas.drawRoundRect(balRect, 9f, 9f, fillPaint)
                canvas.drawRoundRect(balRect, 9f, 9f, strokePaint)

                val colW = contentWidth / 3f
                val balItems = listOf(
                    "All-Time Earned" to formatInr(data.allTimeEarned),
                    "Total Received" to formatInr(data.allTimeReceived),
                    "Balance Due" to formatInr(data.balanceDue),
                )
                balItems.forEachIndexed { idx, (k, v) ->
                    val bx = margin + idx * colW + 14f
                    canvas.drawText(k, bx, y + 20f, labelPaint)
                    canvas.drawText(v, bx, y + 43f, valueBoldPaint)
                }

                drawPageFooter(canvas, pageNumber)
                pdf.finishPage(page)

                FileOutputStream(outFile).use { fos ->
                    pdf.writeTo(fos)
                }
                pdf.close()
                outFile
            }
        }

    suspend fun exportImage(context: Context, data: ExportReportData): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val outFile = File(exportsDir, "MilkRecord_${data.fileSlug}.png")

                val allSorted = data.records.sortedBy { it.dateKey }
                // Cap image rows gracefully so bitmap stays well within Android memory limits
                val maxImageDays = 40
                val isTruncated = allSorted.size > maxImageDays
                val displayRecords = if (isTruncated) allSorted.takeLast(maxImageDays) else allSorted

                val width = 1080
                val pad = 48f
                val contentW = width - pad * 2f

                val dayHdrH = 60f
                val entryLineH = 44f
                val dayFooterH = 44f
                val dayGapH = 16f

                val daysSectionH = if (displayRecords.isEmpty()) {
                    110f
                } else {
                    displayRecords.sumOf { rec ->
                        val linesCount = maxOf(1, rec.detailLines().size)
                        (dayHdrH + linesCount * entryLineH + dayFooterH + dayGapH).toDouble()
                    }.toFloat()
                }
                val truncatedNoticeH = if (isTruncated) 54f else 0f
                val paymentsBlockH = if (data.payments.isEmpty()) 0f else (78f + minOf(data.payments.size, 8) * 44f + 26f)

                val headerH = 164f
                val heroH = 186f
                val kpiGridH = 276f
                val ledgerTitleH = 62f
                val balanceH = 186f
                val footerH = 92f

                val totalHeight = (pad + headerH + heroH + kpiGridH + ledgerTitleH + daysSectionH +
                    truncatedNoticeH + paymentsBlockH + balanceH + footerH)
                    .toInt()
                    .coerceIn(1200, 9500)

                val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)

                val bgDark = Color.parseColor("#07110E")
                val cardDark = Color.parseColor("#11211B")
                val cardSubDark = Color.parseColor("#152A22")
                val cardBorderDark = Color.parseColor("#1F3A30")
                val mintBright = Color.parseColor("#56E3B6")
                val mintDeep = Color.parseColor("#2EC498")
                val amberAccent = Color.parseColor("#F7B963")
                val indigoAccent = Color.parseColor("#93B4FF")
                val textLight = Color.parseColor("#F0F7F4")
                val textMuted = Color.parseColor("#8AA89C")
                val onHero = Color.parseColor("#042219")

                canvas.drawColor(bgDark)

                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = cardBorderDark
                    strokeWidth = 2f
                }
                val dividerPaint = Paint().apply {
                    color = cardBorderDark
                    strokeWidth = 1.4f
                }

                val h1Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textLight
                    textSize = 46f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textMuted
                    textSize = 24f
                }
                val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = mintBright
                    textSize = 22f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val monoLargePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = onHero
                    textSize = 60f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                val monoMedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textLight
                    textSize = 31f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                val dayTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textLight
                    textSize = 25f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val entryMonoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textLight
                    textSize = 22f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                }
                val entryMonoBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = mintBright
                    textSize = 22f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
                val shiftTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 20f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }

                fun drawRight(text: String, rightX: Float, baselineY: Float, paint: Paint) {
                    canvas.drawText(text, rightX - paint.measureText(text), baselineY, paint)
                }

                var y = pad + 42f
                canvas.drawText("Milk Record", pad, y, h1Paint)

                val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = mintBright
                    textSize = 24f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val badgeW = badgePaint.measureText(data.periodLabel) + 40f
                val badgeRect = RectF(width - pad - badgeW, y - 36f, width - pad, y + 12f)
                fillPaint.color = Color.parseColor("#10382B")
                canvas.drawRoundRect(badgeRect, 24f, 24f, fillPaint)
                canvas.drawText(data.periodLabel, badgeRect.left + 20f, y - 4f, badgePaint)

                y += 40f
                val subtitle = buildString {
                    if (!data.dairyName.isNullOrBlank()) {
                        append(data.dairyName)
                        append("  •  ")
                    }
                    append("Default Rate ×${formatRate(data.defaultRate)}")
                    append("  •  Generated ${CalendarDate.today().formatLong()}")
                }
                canvas.drawText(subtitle, pad, y, subPaint)
                y += 38f

                // Hero Earnings Gradient Card
                val heroRect = RectF(pad, y, width - pad, y + 162f)
                fillPaint.shader = LinearGradient(
                    heroRect.left, heroRect.top, heroRect.right, heroRect.bottom,
                    mintBright, mintDeep, Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(heroRect, 28f, 28f, fillPaint)
                fillPaint.shader = null

                val heroLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = onHero
                    alpha = 210
                    textSize = 25f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                canvas.drawText("Total Earnings (${data.periodLabel})", pad + 32f, y + 50f, heroLabelPaint)
                canvas.drawText(formatInr(data.totalEarnings), pad + 32f, y + 124f, monoLargePaint)
                y = heroRect.bottom + 24f

                // 2x2 KPI Bento Grid
                val gap = 18f
                val cellW = (contentW - gap) / 2f
                val cellH = 112f
                val metrics = listOf(
                    "Total Qty (L/kg)" to "${formatQuantity(data.totalLitres)} L (${data.daysWithMilk}d)",
                    "Avg Fat  •  Avg Rate/L" to "${formatQuantity(data.avgFat)}  •  ${formatInr(data.avgRatePerLitre)}",
                    "Morning Shift" to "${formatQuantity(data.morningLitres)} L  •  ${formatInr(data.morningAmount)}",
                    "Evening Shift" to "${formatQuantity(data.eveningLitres)} L  •  ${formatInr(data.eveningAmount)}",
                )
                metrics.forEachIndexed { idx, (label, value) ->
                    val col = idx % 2
                    val row = idx / 2
                    val left = pad + col * (cellW + gap)
                    val top = y + row * (cellH + gap)
                    val rect = RectF(left, top, left + cellW, top + cellH)
                    fillPaint.color = cardDark
                    canvas.drawRoundRect(rect, 22f, 22f, fillPaint)
                    canvas.drawRoundRect(rect, 22f, 22f, strokePaint)
                    canvas.drawText(label, left + 24f, top + 40f, subPaint)
                    val vp = if (value.length > 18) Paint(monoMedPaint).apply { textSize = 25f } else monoMedPaint
                    canvas.drawText(value, left + 24f, top + 86f, vp)
                }
                y += (cellH + gap) * 2f + 22f

                // Daily Detailed Breakdown Cards
                canvas.drawText("DAILY DETAILED BREAKDOWN  (QTY · FAT · RATE · TOTAL)", pad, y, sectionPaint)
                y += 22f

                if (displayRecords.isEmpty()) {
                    val emptyRect = RectF(pad, y, width - pad, y + 92f)
                    fillPaint.color = cardDark
                    canvas.drawRoundRect(emptyRect, 22f, 22f, fillPaint)
                    canvas.drawRoundRect(emptyRect, 22f, 22f, strokePaint)
                    canvas.drawText("No milk records logged in this period.", pad + 26f, y + 54f, subPaint)
                    y += 110f
                } else {
                    displayRecords.forEach { rec ->
                        val lines = rec.detailLines()
                        val cardH = dayHdrH + maxOf(1, lines.size) * entryLineH + dayFooterH
                        val cardRect = RectF(pad, y, width - pad, y + cardH)
                        fillPaint.color = cardDark
                        canvas.drawRoundRect(cardRect, 20f, 20f, fillPaint)
                        canvas.drawRoundRect(cardRect, 20f, 20f, strokePaint)

                        // Day Header
                        val dateStr = CalendarDate.parseIso(rec.dateKey)?.formatLong() ?: rec.dateKey
                        val dayAvgFat = rec.weightedAvgFat()
                        canvas.drawText(dateStr, pad + 24f, y + 40f, dayTitlePaint)
                        drawRight(
                            "Rate ×${formatRate(rec.rateMultiplier)}  •  Avg Fat ${formatQuantity(dayAvgFat)}",
                            width - pad - 24f,
                            y + 40f,
                            subPaint
                        )
                        y += dayHdrH
                        canvas.drawLine(pad + 18f, y, width - pad - 18f, y, dividerPaint)

                        // Shift Entry Rows
                        val colQty = pad + 250f
                        val colFat = pad + 425f
                        val colRateL = pad + 675f
                        val colAmtR = width - pad - 24f

                        if (lines.isEmpty()) {
                            canvas.drawText("No shift entries", pad + 24f, y + 30f, subPaint)
                            y += entryLineH
                        } else {
                            lines.forEach { line ->
                                val rowBase = y + 30f
                                shiftTagPaint.color = if (line.isMorning) amberAccent else indigoAccent
                                canvas.drawText(
                                    if (line.isMorning) "MORNING" else "EVENING",
                                    pad + 24f,
                                    rowBase,
                                    shiftTagPaint
                                )
                                canvas.drawText(
                                    "${formatQuantity(line.entry.litre)} L",
                                    colQty,
                                    rowBase,
                                    entryMonoPaint
                                )
                                canvas.drawText(
                                    "Fat ${formatQuantity(line.entry.fat)}",
                                    colFat,
                                    rowBase,
                                    entryMonoPaint
                                )
                                canvas.drawText(
                                    "${formatInr(line.ratePerLitre)}/L",
                                    colRateL,
                                    rowBase,
                                    entryMonoPaint
                                )
                                drawRight(formatInr(line.amount), colAmtR, rowBase, entryMonoBold)
                                y += entryLineH
                            }
                        }

                        // Day Total Footer Strip
                        val ftRect = RectF(pad + 2f, y, width - pad - 2f, y + dayFooterH - 2f)
                        fillPaint.color = cardSubDark
                        canvas.drawRoundRect(ftRect, 14f, 14f, fillPaint)
                        val ftBase = y + 30f
                        canvas.drawText(
                            "Day Total: ${formatQuantity(rec.totalLitres)} L  (M ${formatQuantity(rec.morningLitres)} · E ${formatQuantity(rec.eveningLitres)})",
                            pad + 24f,
                            ftBase,
                            Paint(subPaint).apply { color = textLight; textSize = 21f }
                        )
                        drawRight(
                            formatInr(rec.totalAmount),
                            colAmtR,
                            ftBase,
                            Paint(entryMonoBold).apply { textSize = 24f }
                        )
                        y += dayFooterH + dayGapH
                    }
                }

                if (isTruncated) {
                    canvas.drawText(
                        "Showing latest $maxImageDays of ${allSorted.size} days. Export PDF or CSV for full history.",
                        pad,
                        y + 28f,
                        subPaint
                    )
                    y += truncatedNoticeH
                }

                // Payments Card (when present)
                if (data.payments.isNotEmpty()) {
                    y += 12f
                    canvas.drawText("PAYMENTS (${data.periodLabel})", pad, y, sectionPaint)
                    y += 18f
                    val shownPayments = data.payments.takeLast(8)
                    val pCardH = 26f + shownPayments.size * 44f
                    val pRect = RectF(pad, y, width - pad, y + pCardH)
                    fillPaint.color = cardDark
                    canvas.drawRoundRect(pRect, 20f, 20f, fillPaint)
                    canvas.drawRoundRect(pRect, 20f, 20f, strokePaint)
                    y += 12f
                    shownPayments.forEach { p ->
                        val dateStr = CalendarDate.parseIso(p.dateKey)?.formatLong() ?: p.dateKey
                        val note = p.note?.takeIf { it.isNotBlank() }?.let { " · ${it.take(24)}" } ?: ""
                        canvas.drawText("$dateStr  [${p.mode}]$note", pad + 24f, y + 30f, entryMonoPaint)
                        drawRight(formatInr(p.amount), width - pad - 24f, y + 30f, entryMonoBold)
                        y += 44f
                    }
                    y += 28f
                }

                // Balance Due Summary Card
                val balRect = RectF(pad, y, width - pad, y + 144f)
                fillPaint.color = cardDark
                canvas.drawRoundRect(balRect, 24f, 24f, fillPaint)
                canvas.drawRoundRect(balRect, 24f, 24f, strokePaint)

                val balColW = contentW / 3f
                val balCols = listOf(
                    "All-Time Earned" to formatInr(data.allTimeEarned),
                    "Total Received" to formatInr(data.allTimeReceived),
                    "Balance Due" to formatInr(data.balanceDue),
                )
                balCols.forEachIndexed { idx, (lbl, valStr) ->
                    val bx = pad + idx * balColW + 24f
                    canvas.drawText(lbl, bx, y + 50f, subPaint)
                    val p = if (idx == 2) Paint(monoMedPaint).apply { color = mintBright } else monoMedPaint
                    canvas.drawText(valStr, bx, y + 104f, p)
                }

                // Footer
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textMuted
                    textSize = 24f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val footerText = "Made by Sumit"
                canvas.drawText(
                    footerText,
                    (width - footerPaint.measureText(footerText)) / 2f,
                    totalHeight - 34f,
                    footerPaint
                )

                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
                bitmap.recycle()
                outFile
            }
        }

    suspend fun exportCsv(context: Context, data: ExportReportData): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val outFile = File(exportsDir, "MilkRecord_${data.fileSlug}.csv")

                fun csvCell(raw: String): String {
                    val escaped = raw.replace("\"", "\"\"")
                    return if (escaped.contains(',') || escaped.contains('"') || escaped.contains('\n')) {
                        "\"$escaped\""
                    } else escaped
                }

                val sb = StringBuilder()
                // UTF-8 BOM so Excel displays ₹ symbol properly
                sb.append('\uFEFF')
                sb.appendLine("Milk Record Detailed Statement,${csvCell(data.dairyName ?: "")}")
                sb.appendLine("Period,${csvCell(data.periodLabel)}")
                sb.appendLine("Default Rate Multiplier,${formatRate(data.defaultRate)}")
                sb.appendLine("Generated,${csvCell(CalendarDate.today().formatLong())}")
                sb.appendLine()
                sb.appendLine("Date,Shift,Qty (L/kg),Fat,Rate Multiplier,Rate per L (INR),Amount (INR),Day Avg Fat,Day Total Qty (L/kg),Day Total Amount (INR)")

                data.records.sortedBy { it.dateKey }.forEach { rec ->
                    val dateStr = CalendarDate.parseIso(rec.dateKey)?.formatLong() ?: rec.dateKey
                    val dayAvgFat = rec.weightedAvgFat()
                    val lines = rec.detailLines()
                    lines.forEach { line ->
                        sb.appendLine(
                            listOf(
                                csvCell(dateStr),
                                line.shiftLabel,
                                formatQuantity(line.entry.litre),
                                formatQuantity(line.entry.fat),
                                formatRate(line.rateMultiplier),
                                round2(line.ratePerLitre).toString(),
                                round2(line.amount).toString(),
                                formatQuantity(dayAvgFat),
                                "",
                                "",
                            ).joinToString(",")
                        )
                    }
                    sb.appendLine(
                        listOf(
                            csvCell(dateStr),
                            "DAY TOTAL",
                            formatQuantity(rec.totalLitres),
                            formatQuantity(dayAvgFat),
                            formatRate(rec.rateMultiplier),
                            if (rec.totalLitres > 0.0) round2(rec.totalAmount / rec.totalLitres).toString() else "0",
                            round2(rec.totalAmount).toString(),
                            formatQuantity(dayAvgFat),
                            formatQuantity(rec.totalLitres),
                            round2(rec.totalAmount).toString(),
                        ).joinToString(",")
                    )
                }

                sb.appendLine()
                sb.appendLine("PERIOD GRAND TOTAL,Days: ${data.daysWithMilk},${formatQuantity(data.totalLitres)},${formatQuantity(data.avgFat)},,${round2(data.avgRatePerLitre)},${round2(data.totalEarnings)},,,")
                sb.appendLine("Morning Total,,${formatQuantity(data.morningLitres)},,,,${round2(data.morningAmount)},,,")
                sb.appendLine("Evening Total,,${formatQuantity(data.eveningLitres)},,,,${round2(data.eveningAmount)},,,")

                if (data.payments.isNotEmpty()) {
                    sb.appendLine()
                    sb.appendLine("PAYMENT HISTORY")
                    sb.appendLine("Date,Mode,Note,Amount (INR)")
                    data.payments.sortedBy { it.dateKey }.forEach { p ->
                        val dateStr = CalendarDate.parseIso(p.dateKey)?.formatLong() ?: p.dateKey
                        sb.appendLine(
                            listOf(
                                csvCell(dateStr),
                                csvCell(p.mode),
                                csvCell(p.note ?: ""),
                                round2(p.amount).toString(),
                            ).joinToString(",")
                        )
                    }
                }

                sb.appendLine()
                sb.appendLine("ACCOUNT BALANCE SUMMARY")
                sb.appendLine("All-Time Earned (INR),${round2(data.allTimeEarned)}")
                sb.appendLine("Total Received (INR),${round2(data.allTimeReceived)}")
                sb.appendLine("Balance Due (INR),${round2(data.balanceDue)}")

                outFile.writeText(sb.toString(), Charsets.UTF_8)
                outFile
            }
        }

    fun shareExportedFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String,
    ) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Milk Record Statement")
            clipData = ClipData.newRawUri("Milk Record", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
