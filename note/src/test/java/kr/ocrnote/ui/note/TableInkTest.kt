package kr.ocrnote.ui.note

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import kr.ocrnote.pdf.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** 표와 칸의 획: 베끼기, 크기 바꾸기, PDF */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TableInkTest {
    private val page = Page(noteId = "n", position = 0, paper = Paper.BLANK)
    private val grid = Grid.of("k", 3, 3, 100f, 40f).write(0, 0, "점검 항목").write(1, 1, "정상 😀").copy(look = GridLook(head = true, fill = 2))
    private val blank = Sheet(page)
    private val table = Element(id = "t", layerId = blank.activeId, z = 1, type = BlockType.TABLE, x = 50f, y = 60f, w = 300f, h = 120f, textScale = 1f).with(grid)
    private fun ink(id: String, x: Float, y: Float, cell: String? = null, wide: Float = 12f) = Stroke(id, blank.activeId, 2, InkTool.PEN, -0x1000000, 2f, InkPoints(listOf(InkPoint(x, y), InkPoint(x + wide / 2, y + 8), InkPoint(x + wide, y)), 0), cell = cell)
    private val sheet = blank.copy(elements = listOf(table), strokes = listOf(ink("a", 160f, 110f, "k/${grid.name(1, 1)}"), ink("b", 260f, 150f), ink("long", 60f, 130f, wide = 280f), ink("out", 60f, 300f)))
    private fun loop(x: Float, y: Float, r: Float, b: Float) = buildList { for (i in 0..20) add(InkPoint(x + (r - x) * i / 20, y)); for (i in 0..20) add(InkPoint(r, y + (b - y) * i / 20)); for (i in 0..20) add(InkPoint(r - (r - x) * i / 20, b)); for (i in 0..20) add(InkPoint(x, b - (b - y) * i / 20)) }

    @Test fun `칸의 획을 가린다`() {
        val ink = sheet.inkIn(table, grid)
        assertEquals(listOf("a"), ink.cells[grid.name(1, 1)]!!.map { it.id }); assertEquals(listOf("b"), ink.cells[grid.name(2, 2)]!!.map { it.id }); assertEquals(listOf("long"), ink.whole.map { it.id })
        val r = sheet.regrid(table, grid.drop(false, 1)); assertEquals(setOf("b", "long"), r.after.strokes.map { it.id }.toSet()); assertEquals(-100f, r.carry["b"]!!.x, .01f)
        val back = sheet.replacePicked(r.before, r.after).replacePicked(r.after, r.before); assertEquals(sheet.strokes.toSet(), back.strokes.toSet()); assertEquals(sheet.elements, back.elements)
    }
    @Test fun `베낀 표와 글씨는 원래 표와 섞이지 않는다`() {
        val some = sheet.pick(loop(40f, 50f, 360f, 190f))!!.items; assertEquals(listOf("t"), some.elements.map { it.id }); assertEquals(setOf("a", "b", "long"), some.strokes.map { it.id }.toSet())
        val copy = some.transfer(sheet, sheet.activeId, true); val g = copy.elements.single().table!!; assertNotEquals("k", g.key); assertEquals("${g.key}/${g.name(1, 1)}", copy.strokes.first().cell); assertEquals(grid.words(), g.words())
        assertEquals("k/${grid.name(1, 1)}", some.transfer(sheet, sheet.activeId, false).strokes.first().cell)
        val big = some.transform(SelectionTransform(0f, 0f, 1.5f)); assertEquals(450f, big.elements.single().table!!.width, .1f); assertEquals(1.5f, big.elements.single().textScale); assertEquals(75f, big.elements.single().x, .1f)
        // 가운데만 둘러싸면 표는 걸리지 않는다
        assertTrue(sheet.pick(loop(150f, 100f, 240f, 140f))!!.items.elements.isEmpty())
    }
    @Test fun `PDF에 선과 글이 나온다`() {
        val out = ByteArrayOutputStream(); writeNotePdf(ApplicationProvider.getApplicationContext<Context>(), listOf(sheet), PdfOptions(), { error("그림이 아니다") }, out)
        PDDocument.load(out.toByteArray()).use { doc -> val text = PDFTextStripper().getText(doc); assertTrue(text, text.contains("점검 항목")); assertTrue(text, text.contains("정상"))
            val image = com.tom_roush.pdfbox.rendering.PDFRenderer(doc).renderImage(0, 1f); assertEquals(0xff8a8f98.toInt(), image.getPixel(150, 80)); assertNotEquals(-1, image.getPixel(140, 95))
val states = doc.getPage(0).resources; assertEquals(setOf(0x30 / 255f, 0x21 / 255f), states.extGStateNames.map { states.getExtGState(it).nonStrokingAlphaConstant }.toSet())
            java.io.File("build/outputs/roborazzi").mkdirs(); java.io.File("build/outputs/roborazzi/table.pdf").writeBytes(out.toByteArray()) }
    }
}
