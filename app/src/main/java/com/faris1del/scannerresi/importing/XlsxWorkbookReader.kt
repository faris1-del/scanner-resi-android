package com.faris1del.scannerresi.importing

import android.content.ContentResolver
import android.net.Uri
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Reads the first worksheet of an XLSX workbook using Android's built-in XML pull parser. */
object XlsxWorkbookReader {
    data class WorkbookRows(val headers: List<String>, val rows: List<Map<String, String>>)

    fun read(resolver: ContentResolver, uri: Uri): WorkbookRows {
        val entries = mutableMapOf<String, ByteArray>()
        resolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && (entry.name == "xl/sharedStrings.xml" ||
                        (entry.name.startsWith("xl/worksheets/sheet") && entry.name.endsWith(".xml")))) {
                        entries[entry.name] = zip.readBytes()
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } ?: error("Tidak bisa membuka file Excel.")
        val sheet = entries.entries.firstOrNull { it.key.startsWith("xl/worksheets/sheet") }?.value
            ?: error("Sheet Excel tidak ditemukan.")
        val shared = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val raw = parseSheet(sheet, shared)
        if (raw.isEmpty()) error("Excel tidak berisi baris data.")
        val headers = raw.first().map { it.trim() }
        if (headers.all { it.isBlank() }) error("Baris judul kolom kosong.")
        val rows = raw.drop(1).mapNotNull { cells ->
            if (cells.all { it.isBlank() }) null else headers.mapIndexedNotNull { index, header ->
                if (header.isBlank()) null else header to cells.getOrElse(index) { "" }
            }.toMap()
        }
        return WorkbookRows(headers, rows)
    }

    private fun xml(bytes: ByteArray): XmlPullParser =
        XmlPullParserFactory.newInstance().newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }

    private fun textElement(parser: XmlPullParser): String {
        val out = StringBuilder()
        var event = parser.next()
        while (event != XmlPullParser.END_DOCUMENT && event != XmlPullParser.END_TAG) {
            if (event == XmlPullParser.TEXT) out.append(parser.text)
            event = parser.next()
        }
        return out.toString()
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val parser = xml(bytes)
        val result = mutableListOf<String>()
        var inItem = false
        var value = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> if (parser.name == "si") {
                    inItem = true
                    value = StringBuilder()
                } else if (parser.name == "t" && inItem) value.append(textElement(parser))
                XmlPullParser.END_TAG -> if (parser.name == "si" && inItem) {
                    result += value.toString()
                    inItem = false
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseSheet(bytes: ByteArray, shared: List<String>): List<List<String>> {
        val parser = xml(bytes)
        val result = mutableListOf<List<String>>()
        var row: MutableMap<Int, String>? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> row = mutableMapOf()
                    "c" -> if (row != null) {
                        val ref = parser.getAttributeValue(null, "r").orEmpty()
                        val type = parser.getAttributeValue(null, "t").orEmpty()
                        val value = readCell(parser, type, shared)
                        val index = columnIndex(ref)
                        if (index >= 0) row!![index] = value
                    }
                }
                XmlPullParser.END_TAG -> if (parser.name == "row" && row != null) {
                    val max = row!!.keys.maxOrNull() ?: -1
                    result += (0..max).map { row!![it].orEmpty() }
                    row = null
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun readCell(parser: XmlPullParser, type: String, shared: List<String>): String {
        var value = ""
        var inline = StringBuilder()
        var inInline = false
        var event = parser.next()
        while (event != XmlPullParser.END_DOCUMENT &&
            !(event == XmlPullParser.END_TAG && parser.name == "c")) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "is" -> inInline = true
                    "v" -> value = textElement(parser)
                    "t" -> if (inInline) inline.append(textElement(parser))
                }
            } else if (event == XmlPullParser.END_TAG && parser.name == "is") inInline = false
            event = parser.next()
        }
        return when (type) {
            "s" -> value.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
            "inlineStr" -> inline.toString()
            else -> value
        }
    }

    private fun columnIndex(reference: String): Int {
        val letters = reference.takeWhile { it.isLetter() }.uppercase()
        if (letters.isBlank()) return -1
        var result = 0
        for (letter in letters) {
            if (letter !in 'A'..'Z') return -1
            result = result * 26 + (letter.code - 'A'.code + 1)
        }
        return result - 1
    }
}
