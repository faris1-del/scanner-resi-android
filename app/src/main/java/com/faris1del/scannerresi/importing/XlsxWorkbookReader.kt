package com.faris1del.scannerresi.importing

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class XlsxTable(
    val headers: List<String>,
    val rows: List<Map<String, String>>
)

/** Small, dependency-free XLSX reader for marketplace exports (first worksheet). */
object XlsxWorkbookReader {
    fun read(input: InputStream): XlsxTable {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) entries[entry.name] = zip.readBytes()
                zip.closeEntry()
            }
        }
        require(entries.isNotEmpty()) { "File bukan XLSX yang valid." }

        val workbook = parseXml(entries["xl/workbook.xml"]
            ?: throw IllegalArgumentException("Struktur workbook.xlsx tidak ditemukan."))
        val firstSheet = workbook.getElementsByTagNameNS("*", "sheet").item(0) as? Element
            ?: throw IllegalArgumentException("Sheet Excel tidak ditemukan.")
        val relationshipId = firstSheet.getAttributeNS(
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id"
        ).ifBlank { firstSheet.getAttribute("r:id") }
        val relationships = entries["xl/_rels/workbook.xml.rels"]
            ?.let(::parseXml)
            ?: throw IllegalArgumentException("Relasi worksheet tidak ditemukan.")
        val relation = relationships.getElementsByTagNameNS("*", "Relationship")
        var target: String? = null
        for (i in 0 until relation.length) {
            val element = relation.item(i) as Element
            if (element.getAttribute("Id") == relationshipId) {
                target = element.getAttribute("Target")
                break
            }
        }
        val sheetPath = resolveSheetPath(target
            ?: throw IllegalArgumentException("Lokasi worksheet tidak ditemukan."))
        val sheetBytes = entries[sheetPath]
            ?: throw IllegalArgumentException("Isi worksheet tidak ditemukan: $sheetPath")
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let(::readSharedStrings).orEmpty()
        val sheet = parseXml(sheetBytes)
        val xmlRows = sheet.getElementsByTagNameNS("*", "row")
        val matrix = mutableListOf<List<String>>()
        for (r in 0 until xmlRows.length) {
            val row = xmlRows.item(r) as Element
            val cells = row.childNodes
            val values = sortedMapOf<Int, String>()
            for (c in 0 until cells.length) {
                val cell = cells.item(c) as? Element ?: continue
                if (cell.localName != "c" && !cell.tagName.endsWith(":c")) continue
                val column = columnIndex(cell.getAttribute("r"))
                if (column < 0) continue
                val type = cell.getAttribute("t")
                val value = when (type) {
                    "inlineStr" -> textNodes(cell, "t")
                    "s" -> cellText(cell, "v").toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                    "b" -> if (cellText(cell, "v") == "1") "TRUE" else "FALSE"
                    else -> cellText(cell, "v")
                }
                values[column] = value
            }
            if (values.isNotEmpty()) {
                val width = (values.keys.maxOrNull() ?: -1) + 1
                matrix += (0 until width).map { values[it].orEmpty() }
            }
        }
        val headerRow = matrix.firstOrNull()
            ?: throw IllegalArgumentException("Worksheet tidak memiliki baris header.")
        val headers = headerRow.map { it.trim() }
        require(headers.any { it.isNotBlank() }) { "Header Excel kosong." }
        val rows = matrix.drop(1).mapNotNull { cells ->
            val mapped = headers.mapIndexedNotNull { index, header ->
                if (header.isBlank()) null else header to cells.getOrElse(index) { "" }.trim()
            }.toMap()
            mapped.takeIf { row -> row.values.any { it.isNotBlank() } }
        }
        return XlsxTable(headers, rows)
    }

    private fun readSharedStrings(bytes: ByteArray): List<String> {
        val document = parseXml(bytes)
        val items = document.getElementsByTagNameNS("*", "si")
        return (0 until items.length).map { textNodes(items.item(it) as Element, "t") }
    }

    private fun parseXml(bytes: ByteArray) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isXIncludeAware = false
        setExpandEntityReferences(false)
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun cellText(cell: Element, name: String): String {
        val nodes = cell.getElementsByTagNameNS("*", name)
        return if (nodes.length == 0) "" else nodes.item(0).textContent.orEmpty()
    }

    private fun textNodes(element: Element, name: String): String {
        val nodes = element.getElementsByTagNameNS("*", name)
        return buildString { for (i in 0 until nodes.length) append(nodes.item(i).textContent.orEmpty()) }
    }

    private fun columnIndex(reference: String): Int {
        val letters = reference.takeWhile { it.isLetter() }.uppercase()
        if (letters.isBlank()) return -1
        var result = 0
        letters.forEach { result = result * 26 + (it - 'A' + 1) }
        return result - 1
    }

    private fun resolveSheetPath(target: String): String {
        val clean = target.replace("\\", "/")
        if (clean.startsWith("/")) return clean.removePrefix("/")
        return if (clean.startsWith("xl/")) clean else "xl/$clean"
    }
}
