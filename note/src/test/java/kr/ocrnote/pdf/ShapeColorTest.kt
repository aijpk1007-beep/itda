package kr.ocrnote.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import kr.ocrnote.ui.note.trace
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShapeColorTest {
    @Test fun `도형은 고른 색으로 보인다`() {
        for (kind in ShapeKind.entries) for (tool in listOf(InkTool.PEN, InkTool.SHAPE)) {
            val p = shapePoints(kind, InkPoint(20f, 20f), InkPoint(180f, 120f), false, 5)
            val s = Stroke(layerId = "l", z = 0, tool = tool, color = 0xff1f8a5c.toInt(), width = 6f, points = p)
            val b = Bitmap.createBitmap(200, 140, Bitmap.Config.ARGB_8888)
            s.trace().draw(Canvas(b), CanvasStrokeRenderer.create(), Matrix())
            val px = IntArray(200 * 140).also { b.getPixels(it, 0, 200, 0, 0, 200, 140) }.filter { Color.alpha(it) == 255 }.groupingBy { it }.eachCount().maxByOrNull { it.value }
            org.junit.Assert.assertEquals("$kind $tool", s.color, px?.key)
        }
    }
}
