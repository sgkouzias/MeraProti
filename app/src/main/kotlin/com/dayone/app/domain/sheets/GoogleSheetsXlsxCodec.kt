package com.dayone.app.domain.sheets

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

/**
 * Result of extracting raw daily-summary and feeding-slot tables from an OOXML `.xlsx` archive.
 */
internal sealed interface XlsxDecodeResult {
    data class Success(
        val dailyRows: List<List<String>>,
        val slotRows: List<List<String>>,
    ) : XlsxDecodeResult

    data class Error(val message: String) : XlsxDecodeResult
}

/**
 * Encodes and decodes minimal OOXML `.xlsx` workbooks using bounded ZIP extraction and
 * XXE-hardened DOM XML parsing.
 */
internal object GoogleSheetsXlsxCodec {

    private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val MAX_XLSX_ENTRIES = 128
    private const val MAX_XLSX_UNCOMPRESSED_BYTES = 20L * 1024L * 1024L

    /** Returns `true` when [bytes] starts with the standard PK\x03\x04 ZIP magic header. */
    fun isZipArchive(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()

    /** Writes [dailyRows] and [slotRows] into a two-sheet Google Sheets-compatible `.xlsx` archive. */
    fun encode(
        dailyRows: List<List<ExportCell>>,
        slotRows: List<List<ExportCell>>,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, StandardCharsets.UTF_8).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            writeZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml())
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
            writeZipEntry(zip, "xl/styles.xml", STYLES_XML)
            writeZipEntry(
                zip,
                "xl/worksheets/sheet1.xml",
                buildWorksheetXml(
                    headers = GoogleSheetsSchema.DAILY_SUMMARY_HEADERS,
                    rows = dailyRows,
                    colWidths = listOf(14, 20, 18, 25, 11, 11, 12, 20, 26, 12, 26),
                ),
            )
            writeZipEntry(
                zip,
                "xl/worksheets/sheet2.xml",
                buildWorksheetXml(
                    headers = GoogleSheetsSchema.FEEDING_SLOTS_HEADERS,
                    rows = slotRows,
                    colWidths = listOf(14, 16, 14, 17, 34),
                ),
            )
        }
        return out.toByteArray()
    }

    /** Parses an `.xlsx` byte array into raw daily-summary and feeding-slot table rows. */
    fun decodeTables(bytes: ByteArray): XlsxDecodeResult {
        val entries = try {
            readZipEntries(bytes)
        } catch (e: Exception) {
            return XlsxDecodeResult.Error("Αδυναμία ανάγνωσης του αρχείου .xlsx (${e.message ?: "μη έγκυρο ZIP"}).")
        }

        val workbookBytes = entries["xl/workbook.xml"]
            ?: return XlsxDecodeResult.Error("Μη έγκυρο αρχείο .xlsx: λείπει το xl/workbook.xml.")
        val relsBytes = entries["xl/_rels/workbook.xml.rels"]
            ?: return XlsxDecodeResult.Error("Μη έγκυρο αρχείο .xlsx: λείπει το xl/_rels/workbook.xml.rels.")

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { ssBytes ->
            try {
                parseSharedStrings(ssBytes)
            } catch (_: Exception) {
                return XlsxDecodeResult.Error("Σφάλμα κατά την ανάγνωση κειμένων .xlsx.")
            }
        } ?: emptyList()

        val relTargets = try {
            parseRelationships(relsBytes)
        } catch (_: Exception) {
            return XlsxDecodeResult.Error("Σφάλμα κατά την ανάγνωση συσχετίσεων φύλλων .xlsx.")
        }

        val sheetNameToPath = try {
            parseWorkbookSheets(workbookBytes, relTargets)
        } catch (_: Exception) {
            return XlsxDecodeResult.Error("Σφάλμα κατά την ανάγνωση φύλλων εργασίας .xlsx.")
        }

        val dailyPath = sheetNameToPath[GoogleSheetsSchema.SHEET_DAILY_SUMMARY]
            ?: return XlsxDecodeResult.Error(
                "Λείπει η καρτέλα «${GoogleSheetsSchema.SHEET_DAILY_SUMMARY}» από το αρχείο .xlsx.",
            )
        val slotsPath = sheetNameToPath[GoogleSheetsSchema.SHEET_FEEDING_SLOTS]
            ?: return XlsxDecodeResult.Error(
                "Λείπει η καρτέλα «${GoogleSheetsSchema.SHEET_FEEDING_SLOTS}» από το αρχείο .xlsx.",
            )

        val dailySheetBytes = entries[dailyPath]
            ?: return XlsxDecodeResult.Error("Δεν βρέθηκαν δεδομένα για την καρτέλα «${GoogleSheetsSchema.SHEET_DAILY_SUMMARY}».")
        val slotsSheetBytes = entries[slotsPath]
            ?: return XlsxDecodeResult.Error("Δεν βρέθηκαν δεδομένα για την καρτέλα «${GoogleSheetsSchema.SHEET_FEEDING_SLOTS}».")

        val dailyRawRows = try {
            parseWorksheetRows(dailySheetBytes, sharedStrings)
        } catch (_: Exception) {
            return XlsxDecodeResult.Error("Σφάλμα ανάγνωσης της καρτέλας «${GoogleSheetsSchema.SHEET_DAILY_SUMMARY}».")
        }
        val slotsRawRows = try {
            parseWorksheetRows(slotsSheetBytes, sharedStrings)
        } catch (_: Exception) {
            return XlsxDecodeResult.Error("Σφάλμα ανάγνωσης της καρτέλας «${GoogleSheetsSchema.SHEET_FEEDING_SLOTS}».")
        }

        return XlsxDecodeResult.Success(dailyRows = dailyRawRows, slotRows = slotsRawRows)
    }

    private fun readZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        var totalUncompressed = 0L
        var entryCount = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_XLSX_ENTRIES) {
                    error("Υπερβολικός αριθμός αρχείων στο .xlsx.")
                }
                val rawName = entry.name
                if (!isSafeZipEntryName(rawName)) {
                    error("Μη ασφαλής διαδρομή αρχείου στο .xlsx.")
                }
                if (!entry.isDirectory) {
                    val normalizedName = rawName.trimStart('/')
                    if (result.containsKey(normalizedName)) {
                        error("Διπλότυπο αρχείο '$normalizedName' στο .xlsx.")
                    }
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var read = zis.read(buffer)
                    while (read > 0) {
                        totalUncompressed += read
                        if (totalUncompressed > MAX_XLSX_UNCOMPRESSED_BYTES) {
                            error("Υπερβολικά μεγάλο αρχείο .xlsx.")
                        }
                        out.write(buffer, 0, read)
                        read = zis.read(buffer)
                    }
                    result[normalizedName] = out.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return result
    }

    private fun isSafeZipEntryName(name: String): Boolean {
        if (name.isBlank()) return false
        if (name.contains('\u0000')) return false
        if (name.contains('\\')) return false
        return name.split('/').none { it == ".." }
    }

    private fun DocumentBuilderFactory.setFeatureIfSupported(name: String, value: Boolean) {
        try {
            setFeature(name, value)
        } catch (_: ParserConfigurationException) {
            // Feature not supported by the platform XML parser implementation.
        }
    }

    private fun newXmlDocument(bytes: ByteArray) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeatureIfSupported("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeatureIfSupported("http://xml.org/sax/features/external-general-entities", false)
        setFeatureIfSupported("http://xml.org/sax/features/external-parameter-entities", false)
    }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val doc = newXmlDocument(bytes)
        val siNodes = doc.getElementsByTagName("si")
        val list = ArrayList<String>(siNodes.length)
        for (i in 0 until siNodes.length) {
            val si = siNodes.item(i) as? Element ?: continue
            val tNodes = si.getElementsByTagName("t")
            if (tNodes.length == 0) {
                list.add("")
            } else if (tNodes.length == 1) {
                list.add(tNodes.item(0).textContent ?: "")
            } else {
                val sb = StringBuilder()
                for (j in 0 until tNodes.length) {
                    sb.append(tNodes.item(j).textContent ?: "")
                }
                list.add(sb.toString())
            }
        }
        return list
    }

    private fun parseRelationships(bytes: ByteArray): Map<String, String> {
        val doc = newXmlDocument(bytes)
        val rels = doc.getElementsByTagName("Relationship")
        val map = linkedMapOf<String, String>()
        for (i in 0 until rels.length) {
            val el = rels.item(i) as? Element ?: continue
            val id = el.getAttribute("Id")
            val target = el.getAttribute("Target")
            if (id.isNotBlank() && target.isNotBlank()) {
                val normalized = target.trimStart('/').let {
                    if (it.startsWith("xl/")) it else "xl/$it"
                }
                map[id] = normalized
            }
        }
        return map
    }

    private fun parseWorkbookSheets(bytes: ByteArray, relTargets: Map<String, String>): Map<String, String> {
        val doc = newXmlDocument(bytes)
        val sheets = doc.getElementsByTagName("sheet")
        val map = linkedMapOf<String, String>()
        for (i in 0 until sheets.length) {
            val el = sheets.item(i) as? Element ?: continue
            val name = el.getAttribute("name")
            val rId = el.getAttributeNS(REL_NS, "id")
                .ifBlank { el.getAttribute("r:id") }
                .ifBlank { el.getAttribute("id") }
            val target = relTargets[rId]
            if (name.isNotBlank() && target != null) {
                map[name] = target
            }
        }
        return map
    }

    private fun parseWorksheetRows(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val doc = newXmlDocument(bytes)
        val rowNodes = doc.getElementsByTagName("row")
        val parsedRows = ArrayList<List<String>>(rowNodes.length)

        for (i in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(i) as? Element ?: continue
            val rowMap = sortedMapOf<Int, String>()
            val children = rowEl.childNodes
            var fallbackCol = 0

            for (j in 0 until children.length) {
                val node = children.item(j)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val cellEl = node as Element
                val localName = cellEl.localName ?: cellEl.tagName
                if (localName != "c") continue

                val ref = cellEl.getAttribute("r")
                val colIndex = if (ref.isNotBlank()) columnIndexFromRef(ref) else fallbackCol
                fallbackCol = colIndex + 1

                val value = extractCellValue(cellEl, sharedStrings)
                rowMap[colIndex] = value
            }

            if (rowMap.isEmpty()) {
                parsedRows.add(emptyList())
            } else {
                val maxCol = rowMap.lastKey()
                val rowList = MutableList(maxCol + 1) { "" }
                rowMap.forEach { (col, text) -> rowList[col] = text }
                parsedRows.add(rowList)
            }
        }
        return parsedRows
    }

    private fun extractCellValue(cellEl: Element, sharedStrings: List<String>): String {
        val type = cellEl.getAttribute("t")
        return when (type) {
            "inlineStr" -> {
                val isNode = findFirstChildElement(cellEl, "is") ?: return ""
                val tNodes = isNode.getElementsByTagName("t")
                buildString {
                    for (i in 0 until tNodes.length) {
                        append(tNodes.item(i).textContent ?: "")
                    }
                }
            }
            "s" -> {
                val vText = findFirstChildElement(cellEl, "v")?.textContent?.trim() ?: return ""
                val idx = vText.toIntOrNull() ?: return ""
                sharedStrings.getOrElse(idx) { "" }
            }
            "b" -> {
                val vText = findFirstChildElement(cellEl, "v")?.textContent?.trim() ?: return ""
                if (vText == "1" || vText.equals("true", ignoreCase = true)) "TRUE" else "FALSE"
            }
            else -> {
                findFirstChildElement(cellEl, "v")?.textContent ?: ""
            }
        }
    }

    private fun findFirstChildElement(parent: Element, name: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                if ((el.localName ?: el.tagName) == name) return el
            }
        }
        return null
    }

    private fun columnIndexFromRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun columnRef(colIndex: Int): String {
        var index = colIndex
        val sb = StringBuilder()
        while (index >= 0) {
            sb.append(('A'.code + (index % 26)).toChar())
            index = index / 26 - 1
        }
        return sb.reverse().toString()
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildWorkbookXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
          <sheets>
            <sheet name="${escapeXml(GoogleSheetsSchema.SHEET_DAILY_SUMMARY)}" sheetId="1" r:id="rId1"/>
            <sheet name="${escapeXml(GoogleSheetsSchema.SHEET_FEEDING_SLOTS)}" sheetId="2" r:id="rId2"/>
          </sheets>
        </workbook>
    """.trimIndent()

    private fun buildWorksheetXml(
        headers: List<String>,
        rows: List<List<ExportCell>>,
        colWidths: List<Int>,
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append('\n')
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("<cols>")
        colWidths.forEachIndexed { idx, width ->
            val colIdx = idx + 1
            sb.append("""<col min="$colIdx" max="$colIdx" width="$width" customWidth="1"/>""")
        }
        sb.append("</cols>")
        sb.append("<sheetData>")

        sb.append("""<row r="1">""")
        headers.forEachIndexed { colIdx, header ->
            val cellRef = "${columnRef(colIdx)}1"
            sb.append("""<c r="$cellRef" t="inlineStr" s="1"><is><t>${escapeXml(header)}</t></is></c>""")
        }
        sb.append("</row>")

        rows.forEachIndexed { rowOffset, rowCells ->
            val excelRow = rowOffset + 2
            sb.append("""<row r="$excelRow">""")
            rowCells.forEachIndexed { colIdx, cell ->
                val cellRef = "${columnRef(colIdx)}$excelRow"
                when (cell) {
                    is ExportCell.TextCell -> {
                        val preserveSpace = if (cell.text.startsWith(" ") || cell.text.endsWith(" ")) {
                            """ xml:space="preserve""""
                        } else {
                            ""
                        }
                        sb.append("""<c r="$cellRef" t="inlineStr"><is><t$preserveSpace>${escapeXml(cell.text)}</t></is></c>""")
                    }
                    is ExportCell.NumberCell -> {
                        sb.append("""<c r="$cellRef"><v>${cell.numericText}</v></c>""")
                    }
                    ExportCell.EmptyCell -> Unit
                }
            }
            sb.append("</row>")
        }

        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun escapeXml(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private val CONTENT_TYPES_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Default Extension="xml" ContentType="application/xml"/>
          <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
          <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
          <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
          <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
        </Types>
    """.trimIndent()

    private val ROOT_RELS_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
        </Relationships>
    """.trimIndent()

    private val WORKBOOK_RELS_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
          <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
        </Relationships>
    """.trimIndent()

    private val STYLES_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <fonts count="2">
            <font><sz val="11"/><name val="Calibri"/></font>
            <font><b/><sz val="11"/><color rgb="FF13273E"/><name val="Calibri"/></font>
          </fonts>
          <fills count="3">
            <fill><patternFill patternType="none"/></fill>
            <fill><patternFill patternType="gray125"/></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FFFFEBA8"/><bgColor indexed="64"/></patternFill></fill>
          </fills>
          <borders count="1">
            <border><left/><right/><top/><bottom/><diagonal/></border>
          </borders>
          <cellStyleXfs count="1">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
          </cellStyleXfs>
          <cellXfs count="2">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
            <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
          </cellXfs>
        </styleSheet>
    """.trimIndent()
}
