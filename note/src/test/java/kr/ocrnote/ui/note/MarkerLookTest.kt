package kr.ocrnote.ui.note

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.*

/** 자유롭게 긋는 형광펜은 어느 쪽으로 꺾어도 굵기가 같고, 가시나 구멍이 없다 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkerLookTest {
    private val renderer by lazy { @Suppress("RestrictedApi") CanvasStrokeRenderer.create(forcePathRendering = true) }

    /** S펜처럼 촘촘하고 조금 떨리는 점들. 글자는 40 x 50 칸 */
    private fun hand(x: Float, y: Float, vararg c: Int): List<InkPoint> {
        val rnd = java.util.Random(c.contentHashCode().toLong())
        val at = c.toList().chunked(2).map { x + it[0] to y + it[1] }
        val out = mutableListOf<InkPoint>()
        at.zipWithNext { a, b ->
            val n = max(2, (hypot(b.first - a.first, b.second - a.second) / .8f).toInt())
            for (i in 0 until n) out += InkPoint(a.first + (b.first - a.first) * i / n + (rnd.nextFloat() - .5f) * .5f, a.second + (b.second - a.second) * i / n + (rnd.nextFloat() - .5f) * .5f, .3f + .3f * rnd.nextFloat(), 4)
        }
        out += InkPoint(at.last().first, at.last().second, .3f, 4)
        return out
    }
    private fun letters() = listOf(
        hand(20f, 20f, 0, 50, 18, 0, 36, 50), hand(20f, 20f, 6, 34, 30, 32),
        hand(80f, 20f, 0, 0, 1, 50, 0, 2, 20, 4, 24, 14, 2, 24, 26, 30, 28, 42, 0, 50),
        hand(140f, 20f, 30, 6, 16, 0, 3, 12, 0, 30, 8, 48, 30, 46),
        hand(200f, 20f, 0, 50, 2, 0, 18, 30, 34, 0, 38, 50),
        hand(20f, 100f, 0, 50, 0, 0, 30, 50, 30, 0),
        hand(80f, 100f, 28, 4, 8, 0, 4, 18, 26, 30, 24, 48, 0, 46),
        hand(140f, 100f, 0, 0, 14, 50, 28, 0), hand(200f, 100f, 0, 0, 32, 0, 0, 50, 34, 50))
    private fun line(p: List<InkPoint>, nib: Nib, w: Float) = Stroke(layerId = "l", z = 0, tool = if (nib == Nib.HIGHLIGHT) InkTool.HIGHLIGHTER else InkTool.PEN,
        color = if (nib == Nib.HIGHLIGHT) 0xffffd94d.toInt() else 0xff173355.toInt(), width = w, points = InkPoints(p, 30, nib = nib, smoothing = 30))
    private fun Canvas.put(s: Stroke, zoom: Float) { save(); scale(zoom, zoom); s.trace().draw(this, renderer, android.graphics.Matrix().apply { setScale(zoom, zoom) }); restore() }

    @Test fun lettersPhoto() {
        val nibs = listOf(Nib.HIGHLIGHT to 12f, Nib.FOUNTAIN to 5f, Nib.SIGN to 4f, Nib.BRUSH to 4f, Nib.PAINT to 4f, Nib.CALLIGRAPHY to 4f)
        val photo = Bitmap.createBitmap(1600, 1080, Bitmap.Config.ARGB_8888)
        Canvas(photo).apply { drawColor(Color.WHITE)
            nibs.forEachIndexed { i, (nib, w) -> save(); translate(i % 3 * 530f, i / 3 * 540f); for (p in letters()) put(line(p, nib, w), 2f); restore() } }
        File("build/outputs/roborazzi/marker-letters.png").also { it.parentFile!!.mkdirs() }.outputStream().use { photo.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun screenAndPdfMatch() {
        val base = Sheet(kr.ocrnote.data.Page(noteId = "n", position = 0, width = 270f, height = 180f, paper = Paper.BLANK))
        val lines = letters().map { line(it, Nib.HIGHLIGHT, 12f).copy(layerId = base.activeId) } + line(listOf(InkPoint(250f, 90f, .5f)), Nib.HIGHLIGHT, 12f).copy(layerId = base.activeId)
        val screen = Bitmap.createBitmap(540, 360, Bitmap.Config.ARGB_8888); Canvas(screen).apply { drawColor(Color.WHITE); for (l in lines) put(l, 2f) }
        assertNotEquals(Color.WHITE, screen.getPixel(500, 180))
        val out = java.io.ByteArrayOutputStream(); kr.ocrnote.pdf.writeNotePdf(androidx.test.core.app.ApplicationProvider.getApplicationContext(), listOf(base.copy(strokes = lines)), kr.ocrnote.pdf.PdfOptions(paper = false), { error("그림 없음") }, out)
        com.tom_roush.pdfbox.pdmodel.PDDocument.load(out.toByteArray()).use { d -> val paper = com.tom_roush.pdfbox.rendering.PDFRenderer(d).renderImage(0, 2f)
            var off = 0; for (x in 0 until 540) for (y in 0 until 360) if (abs(Color.blue(screen.getPixel(x, y)) - Color.blue(paper.getPixel(x, y))) > 40) off++
            assertTrue("$off", off < 540 * 360 / 200) }
    }

    @Test fun thicknessComesFromTheTextBeneath() {
        val rows = listOf(PaperBox(20f, 20f, 100f, 14f), PaperBox(20f, 60f, 100f, 30f))
        assertEquals(14f, lineHeight(rows, InkPoint(30f, 27f))!!, 0f); assertEquals(30f, lineHeight(rows, InkPoint(4f, 75f))!!, 0f)
        assertNull(lineHeight(rows, InkPoint(30f, 200f))); assertNull(lineHeight(rows, InkPoint(230f, 27f)))
    }

    private fun near(p: List<InkPoint>, x: Float, y: Float) = p.zipWithNext().minOf { (a, b) ->
        val dx = b.x - a.x; val dy = b.y - a.y; val t = if (dx == 0f && dy == 0f) 0f else (((x - a.x) * dx + (y - a.y) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
        hypot(a.x + t * dx - x, a.y + t * dy - y) }

    @Test fun theFreeMarkerIsEvenInEveryDirection() {
        val w = 12f
        for ((at, p) in letters().withIndex()) {
            val b = Bitmap.createBitmap(270, 180, Bitmap.Config.ARGB_8888).also { Canvas(it).put(line(p, Nib.HIGHLIGHT, w), 1f) }
            var full = 0
            for (x in 0 until 270) for (y in 0 until 180) {
                val d = near(p, x + .5f, y + .5f); val a = Color.alpha(b.getPixel(x, y))
                if (d > w / 2 + 1.8f) assertEquals("가시 $at $x $y $d", 0, a)
                if (d < w / 2 - 2.2f) { if (full == 0) full = a; assertEquals("구멍이나 겹침 $at $x $y $d", full, a); assertTrue(a in 80..130) }
            }
        }
    }
}
