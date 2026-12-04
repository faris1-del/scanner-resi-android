package com.faris1del.scannerresi.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XlsxWorkbookReaderTest {
    @Test fun readsInlineStringWorkbookAndKeepsLeadingZeroes() {
        val bytes = workbook()
        val table = XlsxWorkbookReader.read(bytes.inputStream())
        assertEquals(listOf("No. Resi", "Nama Produk"), table.headers)
        assertEquals("004690323342", table.rows.single()["No. Resi"])
    }

    @Test fun returnsHeaderOnlySheetWithoutInventingRows() {
        val table = XlsxWorkbookReader.read(workbook(headerOnly = true).inputStream())
        assertTrue(table.rows.isEmpty())
    }

    private fun workbook(headerOnly: Boolean = false): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun add(name: String, value: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray())
                zip.closeEntry()
            }
            add("xl/workbook.xml", """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="orders" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            add("xl/_rels/workbook.xml.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>""")
            val rows = if (headerOnly) "" else """<row r="2"><c r="A2" t="inlineStr"><is><t>004690323342</t></is></c><c r="B2" t="inlineStr"><is><t>Teh Poci</t></is></c></row>"""
            add("xl/worksheets/sheet1.xml", """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>No. Resi</t></is></c><c r="B1" t="inlineStr"><is><t>Nama Produk</t></is></c></row>$rows</sheetData></worksheet>""")
        }
        return output.toByteArray()
    }
}
