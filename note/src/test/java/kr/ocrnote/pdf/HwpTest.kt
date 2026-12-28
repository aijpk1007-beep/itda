package kr.ocrnote.pdf

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 한글 파일을 가려 PDF로 바꾸는 길. 그리는 부품은 기기에서만 돌아 여기서는 흉내로 바꾼다 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HwpTest {
    private val app = ApplicationProvider.getApplicationContext<Context>(); private val real = Hwp.engine; private val office = Office.engine
    @After fun back() { Hwp.engine = real; Office.engine = office }
    private fun file(name: String, bytes: ByteArray) = File(app.cacheDir, name).apply { writeBytes(bytes) }
    private val ole = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 1, 2, 3)
    private fun zip(name: String, vararg entries: Pair<String, String>) = File(app.cacheDir, name).apply { ZipOutputStream(outputStream()).use { z -> entries.forEach { (k, v) -> z.putNextEntry(ZipEntry(k)); z.write(v.toByteArray()); z.closeEntry() } } }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Test fun `앞부분을 보고 한글 파일을 가린다`() {
        assertTrue(Hwp.looks(file("a.hwp", ole))); assertTrue(Hwp.looks(file("b.hwp", "HWP Document File V3.00 ".toByteArray())))
        assertTrue(Hwp.looks(zip("c.hwpx", "Contents/header.xml" to "<a/>"))); assertFalse(Hwp.looks(zip("d.zip", "word/document.xml" to "<a/>")))
        assertFalse(Hwp.looks(file("e.pdf", "%PDF-1.7".toByteArray()))); assertFalse(Hwp.looks(file("f", ByteArray(0))))
    }
    @Test fun `PDF로 바꿔 넣고 고른 파일은 그대로 둔다`() = runBlocking {
        val pdf = "%PDF-1.7 예시".toByteArray(); var faces = emptyList<String>(); Hwp.engine = { _, out, fonts -> faces = fonts.list()!!.sorted(); out.writeBytes(pdf); 2 }
        val from = file("안내.hwp", ole); val temp = File(app.cacheDir, "t"); val said = mutableListOf<String>()
        assertEquals(sha(pdf), app.stagePdf(Uri.fromFile(from), temp) { said += it }); assertArrayEquals(pdf, temp.readBytes()); assertArrayEquals(ole, from.readBytes())
        assertEquals(listOf("한글 파일을 PDF로 바꾸는 중"), said); assertEquals(4, faces.size)
        // PDF는 하던 대로다
        val p = file("g.pdf", pdf); assertEquals(sha(pdf), app.stagePdf(Uri.fromFile(p), temp) { said += it }); assertEquals(1, said.size)
    }
    @Test fun `못 바꾸면 까닭을 알린다`() {
        fun why(n: Int) = assertThrows(HwpProblem::class.java) { Hwp.engine = { _, _, _ -> n }; Hwp.turn(app, file("x.hwp", ole)) }.message!!
        assertTrue("암호" in why(-2)); assertTrue("읽지 못했어요" in why(-1)); assertTrue("읽지 못했어요" in why(3))
        Hwp.engine = { _, _, _ -> throw UnsatisfiedLinkError() }; assertTrue("이 기기" in assertThrows(HwpProblem::class.java) { Hwp.turn(app, file("x.hwp", ole)) }.message!!)
    }
    @Test fun `워드와 엑셀과 파워포인트와 글을 가려 PDF로 바꾼다`() = runBlocking {
        val pdf = "%PDF-1.7 표".toByteArray(); val kinds = mutableListOf<Int>(); Office.engine = { _, from, out, fonts, kind -> assertEquals(4, fonts.list()!!.size); assertEquals("PK", String(from.readBytes().copyOf(2))); kinds += kind; out.writeBytes(pdf); 0 }; val said = mutableListOf<String>(); val temp = File(app.cacheDir, "t")
        val all = listOf(zip("a.docx", "word/document.xml" to "<a/>"), zip("b.xlsx", "xl/workbook.xml" to "<a/>"), zip("c.pptx", "ppt/presentation.xml" to "<a/>"), file("메모.txt", "글".toByteArray(charset("MS949"))), file("답.md", "# 글".toByteArray()), file("표.csv", "가,나".toByteArray()))
        for (f in all) { val before = f.readBytes(); assertEquals(sha(pdf), app.stagePdf(Uri.fromFile(f), temp) { said += it }); assertArrayEquals(pdf, temp.readBytes()); assertArrayEquals(before, f.readBytes()) }
        assertEquals(listOf(0, 1, 2, 0, 0, 1), kinds); assertEquals(listOf("워드", "엑셀", "파워포인트", "글", "마크다운", "표").map { "$it 파일을 PDF로 바꾸는 중" }, said)
        assertNull(Papers.kind(zip("c.zip", "a.txt" to "a"))); assertNull(Papers.kind(file("d.png", byteArrayOf(1, 2, 3)), "d.png")); assertNull(Papers.kind(file("e", ByteArray(0)))); assertNull(Papers.kind(file("f", pdf), "f.txt"))
        assertEquals("공문", Papers.title("공문.XLSX")); assertEquals("a.b", Papers.title("a.b.md")); assertEquals("PDF 문서", Papers.title(null))
    }
    @Test fun `못 바꾸는 파일은 까닭을 알린다`() {
        fun box(vararg names: String) = file("old", ole + ByteArray(65530) + names.joinToString("").toByteArray(Charsets.UTF_16LE))
        fun why(f: File) = assertThrows(HwpProblem::class.java) { Papers.turn(app, f, f.name) }.message!!
        assertTrue("docx" in why(box("WordDocument"))); assertTrue("xlsx" in why(box("Workbook"))); assertTrue("pptx" in why(box("PowerPoint Document"))); assertTrue("암호" in why(box("EncryptionInfo", "EncryptedPackage"))); assertEquals(PaperKind.HWP, Papers.kind(box("FileHeader", "DocInfo", "Workbook"))); assertEquals(PaperKind.HWP, Papers.kind(file("a.hwp", ole)))
        val x = zip("a.xlsx", "xl/workbook.xml" to "<a/>"); for ((n, t) in listOf(-2 to "암호", -1 to "엑셀 파일을 읽지 못했어요", 0 to "읽지 못했어요", -8 to "이 기기", -9 to "너무 커서")) { Office.engine = { _, _, _, _, _ -> n }; assertTrue(t in why(x)) }
        assertTrue("칸이 너무 많은" in why(zip("b.xlsx", "xl/workbook.xml" to "<a/>", "xl/worksheets/sheet1.xml" to "<cols><col/></cols>" + "<c r=\"A1\"/>".repeat(10001)))); assertEquals(2, Office.cells(zip("d.xlsx", "xl/worksheets/sheet1.xml" to "<cols><col/></cols><c r=\"A1\"/><c>")))
        assertTrue("글자를 읽지" in why(file("g.txt", byteArrayOf(1, 0, 2)))); assertTrue("빈 파일" in why(file("h.md", "\n".toByteArray())))
    }
}
