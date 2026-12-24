package kr.itda

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.rendering.PDFRenderer
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.encodeArea
import kr.ocrnote.data.Document
import kr.ocrnote.data.Highlight
import kr.ocrnote.data.MarkStyle
import kr.ocrnote.data.Note
import kr.ocrnote.data.Page
import kr.ocrnote.data.Sheet
import kr.ocrnote.ui.note.NotesModel

/** 시안과 같은 예시 교재. 시험에서 직접 만든 PDF이고 실제 교재가 아니다 */
object BookSample {
    private const val W = 360f; private const val H = 480f
    val book = Note(id = "book", title = "소방설비기사 문서", cover = "stripe")
    val pump = Note(id = "pump", title = "펌프 매뉴얼", cover = "sand")
    val form = Note(id = "form", title = "펌프 점검표", cover = "moss", asForm = true)

    private class Draw(val pdf: PDPageContentStream, val font: PDType0Font) {
        fun t(x: Int, y: Int, s: String, size: Float = 13f, c: Int = 0x323a46) { pdf.beginText(); pdf.setNonStrokingColor(c shr 16 and 255, c shr 8 and 255, c and 255); pdf.setFont(font, size); pdf.newLineAtOffset(x.toFloat(), H - y); pdf.showText(s); pdf.endText() }
        fun r(x: Int, y: Int, w: Int, h: Int, c: Int = 0xf3eefa) { pdf.setNonStrokingColor(c shr 16 and 255, c shr 8 and 255, c and 255); pdf.addRect(x.toFloat(), H - y - h, w.toFloat(), h.toFloat()); pdf.fill() }
        fun l(vararg p: Int) { pdf.setStrokingColor(0x4b, 0x55, 0x63); pdf.setLineWidth(1.4f); for (i in p.indices step 2) if (i == 0) pdf.moveTo(p[0].toFloat(), H - p[1]) else pdf.lineTo(p[i].toFloat(), H - p[i + 1]); pdf.stroke() }
    }
    private fun pdf(context: Context, id: String, vararg pages: Draw.() -> Unit) = PDDocument().use { doc ->
        val font = context.assets.open("fonts/NanumGothic-Regular.ttf").use { PDType0Font.load(doc, it, true) }
        for (draw in pages) { val page = PDPage(PDRectangle(W, H)); doc.addPage(page); PDPageContentStream(doc, page).use { Draw(it, font).draw() } }
        val file = File(context.filesDir, "pdfs/${key(id)}.pdf"); file.parentFile!!.mkdirs(); doc.save(file)
    }
    private fun key(id: String) = java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun box(x: Int, y: Int, w: Int, h: Int) = listOf(PaperBox(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat())).encodeArea()

    fun fill(context: Context, model: NotesModel) = runBlocking(Dispatchers.IO) {
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
        pdf(context, "book", {
            t(28, 48, "전류와 전압", 20f); t(28, 80, "전하가 흐르는 것을 전류라 하고 단위는 A이다."); t(28, 101, "전류를 흐르게 하는 힘을 전압이라 한다."); l(40, 150, 320, 150); l(40, 210, 320, 210)
        }, {
            t(28, 48, "1. 직류회로", 20f); t(28, 80, "전류는 전압에 비례하고 저항에 반비례한다."); t(28, 101, "이 관계를 옴의 법칙이라고 한다.")
            r(28, 120, 304, 62); t(128, 159, "V = I × R", 24f, 0x5d3d87); t(28, 216, "그림 1. 기본 회로", 12f)
            l(90, 300, 90, 240, 157, 240, 163, 232, 173, 248, 183, 232, 193, 248, 199, 240, 270, 240, 270, 370, 90, 370, 90, 324); l(74, 300, 106, 300); l(82, 324, 98, 324)
            t(28, 409, "전압이 일정할 때 저항이 두 배가 되면"); t(28, 430, "전류는 절반이 된다.")
        }, {
            t(28, 48, "2. 저항의 연결", 20f); t(28, 80, "직렬", 15f); t(28, 101, "저항을 한 줄로 이으면 전체 저항은 합이 된다."); t(28, 250, "병렬", 15f); t(28, 272, "나란히 이으면 전체 저항은 작아진다.")
        }, {
            t(28, 48, "3. 전력과 전력량", 20f); t(28, 80, "전력은 1초 동안 쓰는 전기 에너지이다."); r(28, 98, 304, 62); t(128, 137, "P = V × I", 24f, 0x5d3d87); t(28, 297, "전력량은 전력에 쓴 시간을 곱한 값이다."); t(28, 318, "단위는 Wh 또는 kWh를 쓴다.")
        })
        pdf(context, "pump", { t(28, 48, "운전 준비", 20f); t(28, 84, "작업 전에 책임자에게 알리고 다음을 준비한다.") }, { t(28, 48, "외관 점검", 20f) })
        pdf(context, "form", { t(28, 50, "펌프 점검표", 22f); t(28, 82, "점검일"); t(196, 82, "점검자"); for (i in 0..5) l(28, 120 + i * 34, 332, 120 + i * 34) })
        fun page(n: Note, i: Int, outline: String? = null, bookmark: String? = null, vararg marks: Highlight): Sheet {
            val p = Page(id = "${n.id}-$i", noteId = n.id, position = i, paper = kr.ocrnote.data.Paper.BLANK, width = W, height = H, pdfId = key(n.id), pdfPage = i, outline = outline, bookmark = bookmark)
            return Sheet(p, marks = marks.map { it.copy(pageId = p.id) })
        }
        model.store.save(Document(book, listOf(page(book, 0, "1장 직류회로\n전류와 전압"),
            page(book, 1, "옴의 법칙", "옴의 법칙", Highlight(id = "m1", pageId = "", style = MarkStyle.FILL, tint = 0, area = box(28, 67, 240, 17), quote = "전류는 전압에 비례하고 저항에 반비례한다."),
                Highlight(id = "m2", pageId = "", style = MarkStyle.LINE, tint = 2, area = box(28, 417, 106, 17), quote = "전류는 절반이 된다.", memo = "시험에 자주 나옴")),
            page(book, 2, "저항의 연결", null, Highlight(id = "m3", pageId = "", style = MarkStyle.FILL, tint = 3, area = box(28, 259, 200, 17), quote = "나란히 이으면 전체 저항은 작아진다.")),
            page(book, 3, "전력과 전력량"))))
        model.store.save(Document(pump, listOf(page(pump, 0, "운전 준비"), page(pump, 1, "외관 점검"))))
        model.store.save(Document(form, listOf(page(form, 0))))
    }

    /** 글자 없이 그림만 든 스캔 문서와, 정해 둔 글을 돌려주는 가짜 글자 인식 */
    fun scan(context: Context, model: NotesModel, lines: List<Pair<PaperBox, String>>) {
        runBlocking(Dispatchers.IO) {
            PDDocument.load(File(context.filesDir, "pdfs/${key("book")}.pdf")).use { from -> PDDocument().use { to ->
                val draw = PDFRenderer(from)
                for (i in 0 until 4) { val p = PDPage(PDRectangle(W, H)); to.addPage(p); val image = com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(to, draw.renderImage(i, 2f)); PDPageContentStream(to, p).use { it.drawImage(image, 0f, 0f, W, H) } }
                to.save(File(context.filesDir, "pdfs/${key("scan")}.pdf"))
            } }
            model.store.save(Document(Note(id = "scan", title = "스캔한 기출", cover = "sand"), (0..3).map { Sheet(Page(id = "scan-$it", noteId = "scan", position = it, paper = kr.ocrnote.data.Paper.BLANK, width = W, height = H, pdfId = key("scan"), pdfPage = it)) }))
        }
        val scan = model.reader.javaClass.methods.first { it.name.startsWith("getScan$") }.invoke(model.reader)!!
        val read: suspend (android.graphics.Bitmap) -> List<List<kr.ocrnote.core.note.PdfBox>> = { lines.map { (b, s) -> s.mapIndexed { i, ch -> val w = b.w / s.length; kr.ocrnote.core.note.PdfBox(ch.toString(), (b.x + w * i) / W, b.y / H, (b.x + w * (i + 1)) / W, (b.y + b.h) / H) }.filter { it.text.isNotBlank() } } }
        fun set(name: String, v: Any) = scan.javaClass.declaredFields.first { it.name == name }.apply { isAccessible = true }.set(scan, v)
        set("recognize", read); set("rest", 100L)
    }

    fun scanned(context: Context, page: Int) = File(context.filesDir, "pdfs/${key("scan")}/$page.ocr.boxes").length() > 0

    /** 두 단으로 짠 문서 */
    fun columns(context: Context, model: NotesModel) = runBlocking(Dispatchers.IO) {
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
        val two: Draw.() -> Unit = { t(90, 40, "전기설비 점검 요령", 20f); for (i in 0..18) { t(24, 76 + i * 20, "왼쪽 ${i + 1}째 줄 접지 저항", 10f); t(190, 76 + i * 20, "오른쪽 ${i + 1}째 줄 절연", 10f) } }
        pdf(context, "two", two, two)
        val n = Note(id = "two", title = "점검 요령", cover = "sand")
        model.store.save(Document(n, (0..1).map { Sheet(Page(id = "two-$it", noteId = "two", position = it, paper = kr.ocrnote.data.Paper.BLANK, width = W, height = H, pdfId = key("two"), pdfPage = it)) }))
    }

    /** JVM에는 안드로이드 PDF 그리기가 없어 같은 PDF를 PDFBox로 그린다 */
    fun drawWithBox(model: NotesModel) {
        val type = Class.forName("kr.ocrnote.ui.note.PdfImages")
        val open = { file: File ->
            val doc = PDDocument.load(file); val images = PDFRenderer(doc)
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, a -> synchronized(doc) {
                when (m.name) { "getCount" -> doc.numberOfPages; "render" -> images.renderImage(a[0] as Int, (a[1] as Int) / H); "part" -> { // 쪽의 한 부분: 자리는 비율, 끝은 그릴 너비
                    val f = List(4) { a[it + 1] as Float }; val box = doc.getPage(a[0] as Int).cropBox; val all = images.renderImage(a[0] as Int, (a[5] as Int) / (f[2] * box.width))
                    val x = (f[0] * all.width).toInt(); val y = (f[1] * all.height).toInt()
                    android.graphics.Bitmap.createBitmap(all, x, y, (f[2] * all.width).toInt().coerceIn(1, all.width - x), (f[3] * all.height).toInt().coerceIn(1, all.height - y))
                }; "close" -> { doc.close(); null }; else -> null }
            } }
        }
        val reader = model.reader.javaClass.methods.first { it.name.startsWith("getBook$") }.invoke(model.reader) as NotesModel
        val scan = model.reader.javaClass.methods.first { it.name.startsWith("getScan$") }.invoke(model.reader)!!
        for (renderer in listOf(model, reader).map { m -> NotesModel::class.java.methods.first { it.name.startsWith("getRenderer") }.invoke(m)!! } + scan.javaClass.declaredFields.first { it.name == "renderer" }.apply { isAccessible = true }.get(scan)!!) {
            renderer.javaClass.declaredFields.first { it.name == "open" }.apply { isAccessible = true }.set(renderer, open)
        }
    }
}
