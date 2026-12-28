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
    private val app = ApplicationProvider.getApplicationContext<Context>(); private val real = Hwp.engine
    @After fun back() { Hwp.engine = real }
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
}
