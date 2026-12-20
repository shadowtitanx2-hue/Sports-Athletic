package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ExportReportSpec(
    val filePrefix: String,
    val title: String,
    val subtitle: String,
    val sheetName: String,
    val headers: List<String>,
    val rows: List<List<String>>
)

object ReportExportHelper {

    fun exportAndSharePdf(context: Context, spec: ExportReportSpec): Result<File> = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = spec.filePrefix.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val file = File(dir, "${safeName}.pdf")

        val doc = PdfDocument()
        val pageWidth = 595 // A4 width at 72dpi
        val pageHeight = 842
        val margin = 36f
        val contentWidth = pageWidth - margin * 2

        val titlePaint = Paint().apply {
            color = Color.rgb(18, 52, 86)
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val subtitlePaint = Paint().apply {
            color = Color.rgb(90, 98, 110)
            textSize = 10f
            isAntiAlias = true
        }
        val headerBgPaint = Paint().apply {
            color = Color.rgb(25, 118, 210)
            style = Paint.Style.FILL
        }
        val headerTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val rowTextPaint = Paint().apply {
            color = Color.rgb(32, 36, 42)
            textSize = 8.8f
            isAntiAlias = true
        }
        val stripePaint = Paint().apply {
            color = Color.rgb(243, 246, 250)
            style = Paint.Style.FILL
        }
        val linePaint = Paint().apply {
            color = Color.rgb(215, 222, 230)
            strokeWidth = 0.8f
        }

        val colCount = spec.headers.size.coerceAtLeast(1)
        val colWidth = contentWidth / colCount

        fun startNewPage(pageNum: Int): Pair<PdfDocument.Page, Float> {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas
            var y = margin + 12f
            canvas.drawText("SPORTS ATHLETIC LAMBAYEQUE", margin, y, titlePaint)
            y += 16f
            canvas.drawText("${spec.title} · ${spec.subtitle}", margin, y, subtitlePaint)
            y += 10f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 14f

            canvas.drawRect(margin, y, pageWidth - margin, y + 20f, headerBgPaint)
            spec.headers.forEachIndexed { idx, h ->
                val x = margin + idx * colWidth + 4f
                canvas.drawText(ellipsize(h, (colWidth / 5.4f).toInt().coerceAtLeast(6)), x, y + 13.5f, headerTextPaint)
            }
            return page to (y + 24f)
        }

        var pageNum = 1
        var (currentPage, y) = startNewPage(pageNum)

        val effectiveRows = if (spec.rows.isEmpty()) listOf(listOf("Sin registros para mostrar")) else spec.rows
        effectiveRows.forEachIndexed { rowIdx, row ->
            if (y > pageHeight - margin - 24f) {
                doc.finishPage(currentPage)
                pageNum++
                val next = startNewPage(pageNum)
                currentPage = next.first
                y = next.second
            }
            val canvas = currentPage.canvas
            if (rowIdx % 2 == 1) {
                canvas.drawRect(margin, y - 10f, pageWidth - margin, y + 7f, stripePaint)
            }
            row.forEachIndexed { colIdx, cell ->
                if (colIdx < colCount) {
                    val x = margin + colIdx * colWidth + 4f
                    canvas.drawText(ellipsize(cell, (colWidth / 5.0f).toInt().coerceAtLeast(6)), x, y + 2f, rowTextPaint)
                }
            }
            canvas.drawLine(margin, y + 7f, pageWidth - margin, y + 7f, linePaint)
            y += 18f
        }

        doc.finishPage(currentPage)
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()

        shareFile(context, file, "application/pdf", "Compartir reporte PDF")
        file
    }

    fun exportAndShareXlsx(context: Context, spec: ExportReportSpec): Result<File> = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = spec.filePrefix.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val file = File(dir, "${safeName}.xlsx")
        val bytes = buildXlsxBytes(spec.sheetName, spec.headers, spec.rows)
        file.writeBytes(bytes)
        shareFile(
            context,
            file,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "Compartir reporte Excel (.xlsx)"
        )
        file
    }

    fun exportAndShareCsv(context: Context, spec: ExportReportSpec): Result<File> = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = spec.filePrefix.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val file = File(dir, "${safeName}.csv")
        file.writeText(buildCsvString(spec), Charsets.UTF_8)
        shareFile(
            context,
            file,
            "text/csv",
            "Compartir reporte CSV"
        )
        file
    }

    fun buildCsvString(spec: ExportReportSpec): String = buildString {
        append('\uFEFF') // UTF-8 BOM for spreadsheet compatibility
        fun escapeCsvCell(raw: String): String {
            val safe = sanitizeSpreadsheetCell(raw)
            val needsQuotes = safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
            return if (needsQuotes) "\"${safe.replace("\"", "\"\"")}\"" else safe
        }
        append(spec.headers.joinToString(",") { escapeCsvCell(it) })
        append("\r\n")
        spec.rows.forEach { row ->
            append(row.joinToString(",") { escapeCsvCell(it) })
            append("\r\n")
        }
    }

    fun buildXlsxBytes(
        sheetName: String,
        headers: List<String>,
        rows: List<List<String>>
    ): ByteArray {
        val safeSheet = sheetName.replace(Regex("[\\\\/?*\\[\\]:]"), " ").trim().ifBlank { "Reporte" }.take(31)
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun addEntry(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            addEntry(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""
            )

            addEntry(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )

            addEntry(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )

            addEntry(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="${escapeXml(safeSheet)}" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""
            )

            addEntry(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF1976D2"/><bgColor indexed="64"/></patternFill></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
            )

            val allRows = buildList {
                add(headers)
                addAll(rows)
            }
            val sheetXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                allRows.forEachIndexed { rIdx, rValues ->
                    val rowNum = rIdx + 1
                    append("""<row r="$rowNum">""")
                    rValues.forEachIndexed { cIdx, rawVal ->
                        val colRef = columnLetters(cIdx) + rowNum
                        val styleAttr = if (rIdx == 0) """ s="1"""" else ""
                        val numeric = rawVal.toDoubleOrNull()
                        if (rIdx > 0 && numeric != null && (!rawVal.startsWith("0") || rawVal == "0")) {
                            append("""<c r="$colRef"$styleAttr><v>$rawVal</v></c>""")
                        } else {
                            append("""<c r="$colRef" t="inlineStr"$styleAttr><is><t>${escapeXml(sanitizeSpreadsheetCell(rawVal))}</t></is></c>""")
                        }
                    }
                    append("</row>")
                }
                append("</sheetData></worksheet>")
            }
            addEntry("xl/worksheets/sheet1.xml", sheetXml)
        }
        return baos.toByteArray()
    }

    private fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun columnLetters(zeroBasedIndex: Int): String {
        var idx = zeroBasedIndex
        val sb = StringBuilder()
        while (idx >= 0) {
            sb.insert(0, ('A' + (idx % 26)))
            idx = (idx / 26) - 1
        }
        return sb.toString()
    }

    fun sanitizeSpreadsheetCell(raw: String): String {
        if (raw.isEmpty()) return raw
        val first = raw.first()
        val trimmedFirst = raw.trimStart().firstOrNull()
        val dangerous = setOf('=', '+', '-', '@', '\t', '\r')
        return if (first in dangerous || (trimmedFirst != null && trimmedFirst in dangerous)) {
            "'$raw"
        } else {
            raw
        }
    }

    private fun escapeXml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    private fun ellipsize(text: String, maxChars: Int): String {
        val clean = text.replace("\n", " ").trim()
        return if (clean.length <= maxChars) clean else clean.take((maxChars - 1).coerceAtLeast(1)) + "…"
    }
}
