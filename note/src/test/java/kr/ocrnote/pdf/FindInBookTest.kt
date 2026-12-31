package kr.ocrnote.pdf

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import java.io.File
import kr.ocrnote.core.note.ReadText
import kr.ocrnote.data.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 연 문서 안에서 찾기. 쪽마다 PDF를 다시 열지 않고, 적어 둔 글자에서 찾은 쪽만 펼쳐도 모두 읽은 것과 같다 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FindInBookTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).allowMainThreadQueries().build()
    private val store = NoteStore(db, context.filesDir)
    @After fun close() { TextBook.close(); db.close() }

    private fun book(id: String, n: Int): Document { PDFBoxResourceLoader.init(context); val file = pdfFile(context.filesDir, id).apply { parentFile!!.mkdirs() }
        PDDocument().use { pdf -> val fonts = listOf("NanumGothic-Regular", "NanumMyeongjo-Regular").map { f -> context.assets.open("fonts/$f.ttf").use { PDType0Font.load(pdf, it) } }
            repeat(n) { i -> val page = PDPage(PDRectangle.A4); pdf.addPage(page); PDPageContentStream(pdf, page).use { c -> repeat(34) { k -> c.beginText(); c.setFont(fonts[k % 2], 11f); c.newLineAtOffset(60f, 780f - k * 21); c.showText("${i + 1}쪽 ${k + 1}줄 업무를 쉽게 하는 방법 " + if (i % 11 == 3 && k == 5) "컴퓨터로 포스트잇 붙이자" else "문서를 정리하고 다시 찾기 쉽게 둔다"); c.endText() } } }
            pdf.save(file) }
        val doc = context.openBookPdf(file).use { Document(Note(title = "책"), emptyList()).insertPdf(-1, it.bookPages(id, null) {}) }; store.save(doc); return doc }

    @Test fun `여러 쪽을 이어 읽어도 PDF는 한 번만 연다`() { val doc = book("1".repeat(64), 24); val was = TextBook.opens; doc.sheets.forEach { assertTrue(context.cacheText(it.page)) }; assertEquals(1, TextBook.opens - was) }

    @Test fun `적어 둔 글자에서 찾은 쪽만 펼쳐도 모두 읽은 것과 같다`() { val doc = book("2".repeat(64), 40); val id = doc.note.id
        doc.sheets.take(30).forEach { context.cacheText(it.page); store.indexPdf(it.page) }
        fun hits(l: List<Sheet>, q: String) = l.flatMap { s -> ReadText(context.pageRows(s.page)).byColumns(s.page.width, s.page.height).find(q).map { s.page.position to it.boxes } }.sortedBy { it.first }
        for (q in listOf("포스트", "포스트 잇", "정리하고", "7쪽", "없는 말", "100%")) { val f = store.inBook(q, id); assertEquals(30, f.ready.size)
            assertEquals(q, hits(doc.sheets, q), hits(doc.sheets.filter { it.page.id in f.on || it.page.id !in f.ready }, q)) }
        assertEquals(3, store.inBook("포스트", id).on.size); assertTrue(hits(doc.sheets, "정리하고").size > 1000) }

    @Test fun `걸리는 시간`() { val n = if (System.getProperty("ocrnote.perf") == "full") 132 else 6; val doc = book("3".repeat(64), n); val id = doc.note.id; val pages = doc.sheets.map { it.page }
        fun timed(f: () -> Unit) = System.nanoTime().let { f(); (System.nanoTime() - it) / 1_000_000 }
        context.cacheText(pages[0]); val dir = File(context.filesDir, "pdfs/${"3".repeat(64)}"); dir.deleteRecursively()
        val old = timed { pages.forEach { TextBook.close(); context.cacheText(it) } }; dir.deleteRecursively(); TextBook.close()
        val new = timed { pages.forEach { context.cacheText(it) } }; pages.forEach { store.indexPdf(it) }
        val again = timed { pages.forEach { p -> ReadText(context.pageRows(p)).byColumns(p.width, p.height).find("포스트") } }
        val quick = timed { val f = store.inBook("포스트", id); pages.filter { it.id in f.on }.forEach { p -> ReadText(context.pageRows(p)).byColumns(p.width, p.height).find("포스트") } }
        File("build/find-time.txt").writeText("$n pages: open every page $old ms, open once $new ms, closed and opened again $again ms, from index $quick ms\n") }
}
