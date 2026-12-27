package kr.ocrnote

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.content.Context
import android.graphics.*
import android.view.*
import android.widget.*
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.InkPoints
import kr.ocrnote.core.note.Nib
import kr.ocrnote.core.note.LabFilter
import kr.ocrnote.core.note.PenShape
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Stroke
import kotlin.math.*

/** Disposable test pad. Never opens the notebook database. */
class PenLabActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val d = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xfff0f4fb.toInt())
            setOnApplyWindowInsetsListener { v, i ->
                v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop,
                    i.systemWindowInsetRight, i.systemWindowInsetBottom)
                i
            }
        }
        val status = TextView(this).apply {
            setPadding((15*d).toInt(), (7*d).toInt(), 0, (6*d).toInt())
            setTextColor(0xff31547d.toInt())
            textSize = 14f
        }
        val pad = LabPad(this,status)
        root.addView(status)
        fun row(vararg options: Pair<String,()->Unit>) {
            val line = LinearLayout(this)
            for ((name,fn) in options) {
                val b = Button(this).apply {
                    text = name
                    isAllCaps = false
                    textSize = 13f
                    setPadding(0,0,0,0)
                    setTextColor(0xff263e62.toInt())
                    setOnClickListener { fn() }
                }
                line.addView(b,LinearLayout.LayoutParams(0,(47*d).toInt(),1f))
            }
            root.addView(line)
        }
        row("G 펜" to { pad.choose(7) }, "B 유로" to { pad.choose(1) }, "C 칼만" to { pad.choose(2) },
            "D 스플라인" to { pad.choose(3) }, "E 베지어" to { pad.choose(4) },
            "F 복합" to { pad.choose(5) })
        val bar=LinearLayout(this)
        bar.addView(SeekBar(this).apply {
            max=100
            progress=65
            contentDescription="보정 강도"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(view:SeekBar, value:Int, user:Boolean) { pad.adjust(value) }
                override fun onStartTrackingTouch(view:SeekBar) {}
                override fun onStopTrackingTouch(view:SeekBar) {}
            })
        }, LinearLayout.LayoutParams(0,(44*d).toInt(),1f))
        bar.addView(Button(this).apply {
            text="필압 맞춤"
            textSize=12f
            setOnClickListener { pad.calibrate() }
        })
        root.addView(bar)
        root.addView(pad,LinearLayout.LayoutParams(-1,0,1f))
        row("1× 재생" to { pad.play(1f) }, "느리게" to { pad.play(.35f) },
            "위치 교체" to { pad.swap() }, "한 획 취소" to { pad.undo() }, "비우기" to { pad.clearAll() })
        setContentView(root)
    }
}

private class LabPad(context: Context, val status: TextView) : View(context) {
    private val d = resources.displayMetrics.density
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private class Line(val begin:Long) {
        val pts = ArrayList<InkPoint>()
        val times = ArrayList<Long>()
        val paths = arrayOfNulls<Path>(8)
        var last = -1L
    }
    private val lines = ArrayList<Line>()
    private var active:Line? = null
    private var pointer = -1
    private var mode = 7
    private var reverse = false
    private var selected = 0
    private var baseTime = 0L
    private var replay = -1L
    private var factor = 1f
    private var range:Pair<Float,Float>? = null
    private val names=listOf("A  기존 볼펜","B  One Euro","C  Kalman","D  Catmull-Rom","E  Bézier","F  One Euro + Bézier","필압 만년필","G  정돈 · 가변 굵기")
    private var level=65
    fun adjust(value:Int) {
        level=value
        lines.forEach { it.paths.fill(null,1) }
        refresh()
    }
    private val boxes = arrayOf(RectF(),RectF())
    private var scale = 1f
    private var paperW = 0f
    private var paperH = 0f
    private var locked = false
    init { refresh() }
    private fun refresh() {
        status.text = "강도 $level%   ·   "+lines.size+"획   "+lines.sumOf { it.pts.size }+"점"+
            (range?.let { "   필압 %.2f–%.2f".format(it.first,it.second) } ?: "")
        invalidate()
    }
    fun choose(n:Int) { mode=n; refresh() }
    fun swap() { reverse=!reverse; invalidate() }
    fun play(speed:Float) {
        if (lines.isEmpty() || active!=null) return
        factor=speed
        replay=SystemClock.uptimeMillis()
        invalidate()
    }
    fun undo() { if (active==null && lines.isNotEmpty()) lines.removeAt(lines.lastIndex); replay=-1; refresh() }
    fun clearAll() { lines.clear(); active=null; pointer=-1; replay=-1; refresh() }
    fun calibrate() {
        val found=LabFilter.range(lines.flatMap { it.pts })
        if (found==null) {
            Toast.makeText(context,"펜으로 약하게, 보통, 강하게 세 줄을 써 주세요",Toast.LENGTH_LONG).show()
            return
        }
        range=found
        lines.forEach { it.paths[6]=null }
        choose(6)
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        val side=w>h
        val ww=if(side) w*.5f else w.toFloat()
        val hh=if(side) h.toFloat() else h*.5f
        for (i in 0..1) {
            val x=if(side) ww*i else 0f
            val y=if(side) 0f else hh*i
            boxes[i].set(x+8*d,y+32*d,x+ww-8*d,y+hh-5*d)
        }
        if (!locked) {
            paperW=max(1f,boxes[0].width()/d)
            paperH=max(1f,boxes[0].height()/d)
        }
        scale=min(boxes[0].width()/paperW,boxes[0].height()/paperH).coerceAtLeast(.01f)
    }

    override fun onTouchEvent(e:MotionEvent):Boolean {
        val a=e.actionMasked
        val j=e.actionIndex
        val begin=a==MotionEvent.ACTION_DOWN || a==MotionEvent.ACTION_POINTER_DOWN
        if (a==MotionEvent.ACTION_CANCEL) { active=null;pointer=-1;invalidate();return true }
        if (begin) {
            val penInput=e.getToolType(j)==MotionEvent.TOOL_TYPE_STYLUS
            if (active!=null && !penInput) return true
            val index=boxes.indexOfFirst { it.contains(e.getX(j),e.getY(j)) }
            if(index<0) return true
            selected=index
            locked=true
            if(a==MotionEvent.ACTION_DOWN) requestUnbufferedDispatch(e)
            pointer=e.getPointerId(j)
            replay=-1
            if(lines.isEmpty()) baseTime=e.eventTime
            val prev=lines.lastOrNull()?.times?.lastOrNull()
            if(prev!=null) baseTime+=max(0L,e.eventTime-baseTime-prev-900L)
            active=Line(e.eventTime-baseTime)
        }
        val l=active ?: return true
        val i=e.findPointerIndex(pointer)
        if(i<0) return true
        val end=a==MotionEvent.ACTION_UP || a==MotionEvent.ACTION_POINTER_UP
        if ((end || begin) && i!=j) return true
        if (end && android.os.Build.VERSION.SDK_INT>=33 && e.flags and MotionEvent.FLAG_CANCELED != 0) {
            active=null;pointer=-1;invalidate();return true
        }
        val b=boxes[selected]
        fun sample(x:Float,y:Float,p:Float,t:Long,tilt:Float) {
            if(t<l.last || !x.isFinite() || !y.isFinite()) return
            val dt=if(l.last<0) 0 else (t-l.last).toInt()
            val pressure=if(e.getToolType(i)==MotionEvent.TOOL_TYPE_FINGER) .5f else p.coerceIn(0f,1f)
            l.pts.add(InkPoint(((x-b.left)/scale).coerceIn(0f,paperW), ((y-b.top)/scale).coerceIn(0f,paperH),
                pressure,dt,tilt.coerceIn(0f,1.5707963f)))
            l.times.add(t-baseTime)
            l.last=t
        }
        if (a==MotionEvent.ACTION_MOVE) for(k in 0 until e.historySize) {
            sample(e.getHistoricalX(i,k),e.getHistoricalY(i,k),e.getHistoricalPressure(i,k),
                e.getHistoricalEventTime(k),e.getHistoricalAxisValue(MotionEvent.AXIS_TILT,i,k))
        }
        sample(e.getX(i),e.getY(i),e.getPressure(i),e.eventTime,e.getAxisValue(MotionEvent.AXIS_TILT,i))
        if(end) {
            if(l.pts.isNotEmpty()) lines.add(l)
            active=null;pointer=-1;refresh()
        }
        invalidate()
        return true
    }

    private fun outline(l:Line,n:Int,count:Int,save:Boolean):Path {
        if(save) l.paths[n]?.let { return it }
        val src=l.pts.subList(0,count)
        if(n==7 && level>0) {
            val nodes=PenShape.build(src,level/100f)
            val result=Path()
            nodes.forEachIndexed { i,p ->
                result.addCircle(p.x,p.y,p.radius,Path.Direction.CW)
                if(i>0) {
                    val a=nodes[i-1]
                    val len=hypot(p.x-a.x,p.y-a.y)
                    if(len>.001f) {
                        val nx=(a.y-p.y)/len
                        val ny=(p.x-a.x)/len
                        result.moveTo(a.x-nx*a.radius,a.y-ny*a.radius)
                        result.lineTo(p.x-nx*p.radius,p.y-ny*p.radius)
                        result.lineTo(p.x+nx*p.radius,p.y+ny*p.radius)
                        result.lineTo(a.x+nx*a.radius,a.y+ny*a.radius)
                        result.close()
                    }
                }
            }
            if(save) l.paths[n]=result
            return result
        }
        val points=LabFilter.run(src,n,range?.first ?: 0f, range?.second ?: 1f,level/100f)
        val stroke=Stroke(layerId="lab",z=0,tool=InkTool.PEN,color=Color.BLACK,width=2.15f,
            points=InkPoints(points,nib=if(n==6) Nib.FOUNTAIN else Nib.BALL,smoothing=20))
        val path=Path()
        stroke.outlines(path::moveTo,path::lineTo,path::close)
        if (save) l.paths[n]=path
        return path
    }
    override fun onDraw(c:Canvas) {
        val elapsed=if(replay<0) Long.MAX_VALUE else ((SystemClock.uptimeMillis()-replay)*factor).toLong()
        for (i in 0..1) {
            val n=if((i==0) xor reverse) 0 else mode
            val b=boxes[i]
            pen.style=Paint.Style.FILL
            pen.color=if(n==0) 0xff405c97.toInt() else 0xff267960.toInt()
            pen.textSize=14*d
            c.drawText(names[n],b.left+6*d,b.top-10*d,pen)
            pen.color=Color.WHITE
            c.drawRoundRect(b,12*d,12*d,pen)
            c.save()
            c.clipRect(b)
            c.translate(b.left,b.top)
            c.scale(scale,scale)
            pen.color=0xffe0e7f2.toInt()
            pen.strokeWidth=.6f
            var y=43f
            while(y<paperH){ c.drawLine(0f,y,paperW,y,pen);y+=43f }
            if(lines.isEmpty() && active==null) {
                pen.color=0xff8090ab.toInt()
                pen.textSize=15f
                c.drawText(if(n==0) "아무 칸에나 한 번 써 보세요" else "두 결과가 같이 나타나요",15f,32f,pen)
            }
            pen.color=0xff1a2b40.toInt()
            for (l in lines) {
                if(elapsed<l.begin) break
                val complete=elapsed>=l.times.last()
                val k=if(complete) l.pts.size else l.times.indexOfFirst { it>elapsed }
                if(k>0) c.drawPath(outline(l,n,k,complete),pen)
            }
            active?.let { if(it.pts.isNotEmpty()) c.drawPath(outline(it,n,it.pts.size,false),pen) }
            c.restore()
        }
        if(replay>=0) {
            if(elapsed<(lines.lastOrNull()?.times?.lastOrNull() ?: 0L)) postInvalidateOnAnimation()
            else replay=-1
        }
    }
}
