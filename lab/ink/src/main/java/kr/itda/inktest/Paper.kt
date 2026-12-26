package kr.itda.inktest

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View

/** 쓰는 종이. 펜이 한 번이라도 닿으면 그 뒤로 손가락은 받지 않는다 */
@SuppressLint("ViewConstructor")
internal class Paper(context: Context, private val changed: (writing: Boolean) -> Unit) : View(context) {
    val strokes = mutableListOf<MutableList<Dot>>()
    private val dp = resources.displayMetrics.density
    private val ink = pen(0xff2c56b0.toInt(), 2.2f * dp); private val rule = pen(0xffe6e6ea.toInt(), dp)
    private var id = -1; private var pens = false
    init { contentDescription = "쓰는 종이" }

    fun clear() { strokes.clear(); id = -1; invalidate(); changed(false) }
    fun undo() { strokes.removeLastOrNull(); invalidate(); changed(false) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex; val pen = e.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> if (id < 0 && (pen || !pens)) {
                if (pen) pens = true
                id = e.getPointerId(i); requestUnbufferedDispatch(e); strokes += mutableListOf(Dot(e.getX(i), e.getY(i), e.eventTime)); changed(true)
            } else if (pen && !pens) { pens = true; strokes.removeLastOrNull(); id = e.getPointerId(i); strokes += mutableListOf(Dot(e.getX(i), e.getY(i), e.eventTime)) }
            MotionEvent.ACTION_MOVE -> e.findPointerIndex(id).takeIf { id >= 0 && it >= 0 }?.let { k ->
                for (h in 0 until e.historySize) strokes.last() += Dot(e.getHistoricalX(k, h), e.getHistoricalY(k, h), e.getHistoricalEventTime(h))
                strokes.last() += Dot(e.getX(k), e.getY(k), e.eventTime)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(i) == id) { id = -1; changed(false) }
            MotionEvent.ACTION_CANCEL -> if (id >= 0) { id = -1; strokes.removeLastOrNull(); changed(false) }
        }
        invalidate(); return true
    }
    override fun onDraw(c: Canvas) {
        c.drawColor(0xffffffff.toInt())
        var y = 56 * dp; while (y < height) { c.drawLine(0f, y, width.toFloat(), y, rule); y += 56 * dp }
        for (s in strokes) c.drawPath(line(s), ink)
    }
}
