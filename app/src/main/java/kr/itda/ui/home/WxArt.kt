package kr.itda.ui.home

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import kotlin.math.tan
import kr.itda.R
import org.xmlpull.v1.XmlPullParser

/*
 * 날씨 그림 51장. 시안(design/wxicon)의 그림과 움직임을 그대로 옮긴 res/raw/weather.xml을 읽어 그린다.
 * 그림은 64칸 안에 그려져 있고, 쓰는 꼴이 정해져 있어 이만큼만 읽는다.
 */

/** 칠하는 법. 이어지는 색은 칠할 모양의 네모에 맞춰 만든다 */
private class Paint(val color: Color? = null, val stops: List<Pair<Float, Color>> = emptyList(), val a: Offset = Offset.Zero, val b: Offset = Offset.Zero, val r: Float = 0f) {
    fun on(z: Rect): Brush = color?.let { SolidColor(it) } ?: run {
        fun at(o: Offset) = Offset(z.left + z.width * o.x, z.top + z.height * o.y)
        val s = stops.toTypedArray()
        if (r > 0) Brush.radialGradient(*s, center = at(a), radius = r * (z.width + z.height) / 2) else Brush.linearGradient(*s, start = at(a), end = at(b))
    }
}

/** 한 값이 시간에 따라 바뀌는 길. 자리와 값의 짝이다 */
private typealias Way = List<Pair<Float, Float>>
/** 움직임 하나. [soft]면 마디마다 천천히 시작하고 천천히 멈춘다. [box]면 그 조각의 가운데를 축으로 삼는다 */
private class Move(val time: Float, val soft: Int = 1, val dx: Way? = null, val dy: Way? = null, val turn: Way? = null, val sx: Way? = null, val sy: Way? = null, val skew: Way? = null, val alpha: Way? = null, val swing: Boolean = false, val back: Boolean = false, val at: Offset = Offset(32f, 32f), val box: Offset? = null)

private fun way(vararg p: Pair<Float, Float>): Way = p.toList()
private fun bump(v: Float) = way(0f to 0f, .5f to v, 1f to 0f)
private fun swell(v: Float) = way(0f to 1f, .5f to v, 1f to 1f)
private val MID = Offset(.5f, .5f)
private val MOVES: Map<String, Move> = mapOf(
    "sp1" to Move(26f, 0, turn = way(0f to 0f, 1f to 360f)), "sp2" to Move(38f, 0, turn = way(0f to 0f, 1f to 360f), back = true),
    "spin" to Move(.9f, 0, turn = way(0f to 0f, 1f to 360f), box = MID), "sl" to Move(2.2f, 0, turn = way(0f to 0f, 1f to 360f), box = MID),
    "pul" to Move(2.4f, sx = swell(1.07f), sy = swell(1.07f)),
    "ring" to Move(3f, 2, sx = way(0f to .72f, 1f to 1.25f), sy = way(0f to .72f, 1f to 1.25f), alpha = way(0f to .75f, 1f to 0f)),
    "tw" to Move(2.2f, sx = swell(.35f), sy = swell(.35f), alpha = swell(.4f), box = MID),
    "gle" to Move(3.6f, dx = way(0f to -16f, .55f to -16f, .85f to 44f, 1f to 44f)),
    "brr" to Move(.15f, 0, dx = way(0f to -.6f, 1f to .7f), swing = true),
    "st" to Move(2.6f, dy = way(0f to 5f, 1f to -5f), alpha = way(0f to 0f, .4f to .95f, 1f to 0f)),
    "rn" to Move(.55f, 0, dx = way(0f to 1.5f, 1f to -1.5f), dy = way(0f to -7f, 1f to 7f), alpha = way(0f to 0f, .25f to 1f, .75f to 1f, 1f to 0f)),
    "sps" to Move(.7f, 2, dy = way(0f to 3f, 1f to -3f), alpha = way(0f to 0f, .4f to 1f, 1f to 0f)),
    "rock" to Move(2.6f, turn = way(0f to -6f, .5f to 6f, 1f to -6f), dy = bump(-1.5f), at = Offset(32f, 50f)),
    "wav" to Move(2.2f, dx = bump(-4f)), "pour" to Move(1.1f, dx = bump(-1.2f), sx = swell(1.05f), at = Offset(32f, 25f)),
    "fk" to Move(3f, 0, dx = way(0f to 0f, .5f to 2.5f, 1f to -1f), dy = way(0f to -8f, .5f to 2f, 1f to 11f), alpha = way(0f to 0f, .2f to 1f, .8f to 1f, 1f to 0f)),
    "sway" to Move(1.5f, turn = way(0f to 3f, .5f to 9f, 1f to 3f), at = Offset(32f, 60f)),
    "fly" to Move(2.6f, dx = way(0f to -2f, .5f to 3f, 1f to -2f), dy = way(0f to 2f, .5f to -3f, 1f to 2f), turn = way(0f to -4f, .5f to 5f, 1f to -4f)),
    "flap" to Move(1f, skew = way(0f to -3f, .5f to -14f, 1f to -3f), sy = swell(.96f), box = Offset(.5f, 0f)),
    "bob" to Move(5f, dx = bump(2.5f), dy = bump(-1f)), "fog" to Move(6f, dx = way(0f to -3f, 1f to 4f), swing = true),
    "zap" to Move(2.6f, 0, alpha = way(0f to 1f, .52f to 1f, .56f to .15f, .6f to 1f, .64f to .4f, .68f to 1f, 1f to 1f)),
    "sht" to Move(3.2f, 3, dx = way(0f to 16f, .55f to -12f, 1f to -12f), dy = way(0f to -12f, .55f to 10f, 1f to 10f), alpha = way(0f to 0f, .2f to 1f, .55f to 0f, 1f to 0f)),
    "win" to Move(1.8f, dx = way(0f to -7f, 1f to 7f), alpha = way(0f to 0f, .4f to 1f, 1f to 0f)),
    "dp" to Move(2.4f, 3, dy = way(0f to 0f, .3f to 0f, .9f to 12f, 1f to 12f), alpha = way(0f to 1f, .3f to 1f, .9f to 0f, 1f to 0f)),
    "wink" to Move(4f, 0, sy = way(0f to 1f, .92f to 1f, .96f to .1f, 1f to 1f), box = MID),
)
/** 0 고르게, 1 천천히-천천히, 2 끝에서 천천히, 3 처음에 천천히 */
private fun ease(k: Int, x: Float) = when (k) { 0 -> x; 1 -> if (x < .5f) 2 * x * x else 1 - 2 * (1 - x) * (1 - x); 2 -> 1 - (1 - x) * (1 - x); else -> x * x }
private fun Way?.at(t: Float, soft: Int, none: Float): Float { this ?: return none; for (i in 1 until size) { val (b, y) = this[i]; if (t <= b) { val (a, x) = this[i - 1]; return if (b == a) y else x + (y - x) * ease(soft, (t - a) / (b - a)) } }; return last().second }

/** 그림의 한 조각. 모양이거나, 조각을 묶은 것이다 */
private class Piece(val still: Matrix?, val move: Move?, val delay: Float, val alpha: Float, val clip: Path?, val parts: List<Piece>, val shape: Path?, val fill: Paint?, val line: Paint?, val stroke: Stroke?) {
    val box: Rect by lazy { val l = if (shape != null) listOf(shape.getBounds()) else parts.map { p -> p.still?.map(p.box) ?: p.box }; l.fold<Rect, Rect?>(null) { a, b -> if (a == null) b else Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) } ?: Rect.Zero }
    private val fillBrush by lazy { fill?.on(box) }; private val lineBrush by lazy { line?.on(box) }
    private val m = Matrix()
    fun draw(d: DrawScope, t: Float?, alpha: Float) {
        val c = d.drawContext.canvas; var a = alpha * this.alpha; val moving = move != null || still != null || clip != null
        if (moving) c.save(); if (clip != null) c.clipPath(clip, ClipOp.Intersect)
        if (still != null) c.concat(still)
        if (move != null) {
            // 멈춘 그림은 움직임의 가운데쯤이라 모든 조각이 보인다
            val x = if (t == null) (if (move.alpha != null) .4f else 0f) else { val n = (t + delay) / move.time; val f = n - kotlin.math.floor(n); if (move.swing && n.toInt() % 2 == 1) 1 - f else if (move.back) 1 - f else f }
            val o = move.box?.let { Offset(box.left + box.width * it.x, box.top + box.height * it.y) } ?: move.at; val s = move.soft
            m.reset(); m.translate(o.x + move.dx.at(x, s, 0f), o.y + move.dy.at(x, s, 0f)); move.turn?.let { m.rotateZ(it.at(x, s, 0f)) }
            if (move.skew != null) m.timesAssign(skew(move.skew.at(x, s, 0f))); if (move.sx != null || move.sy != null) m.scale(move.sx.at(x, s, 1f), move.sy.at(x, s, 1f)); m.translate(-o.x, -o.y); c.concat(m)
            a *= move.alpha.at(x, s, 1f)
        }
        if (a > .01f) { if (shape != null) { fillBrush?.let { d.drawPath(shape, it, a.coerceAtMost(1f)) }; lineBrush?.let { d.drawPath(shape, it, a.coerceAtMost(1f), stroke!!) } } else for (p in parts) p.draw(d, t, a) }
        if (moving) c.restore()
    }
}
private fun skew(deg: Float) = Matrix().apply { this[1, 0] = tan(Math.toRadians(deg.toDouble())).toFloat() }

/** 물려받는 칠과 선 */
private data class Pen(val fill: Paint? = Paint(Color.Black), val line: Paint? = null, val width: Float = 1f, val cap: StrokeCap = StrokeCap.Butt, val join: StrokeJoin = StrokeJoin.Miter, val dash: FloatArray? = null)

private class Reader(val x: XmlPullParser) {
    private val paints = HashMap<String, Paint>(); private val clips = HashMap<String, Path>(); val art = HashMap<String, Piece>()
    private fun s(n: String): String? = x.getAttributeValue(null, n)
    private fun f(n: String, or: Float = 0f) = s(n)?.toFloat() ?: or
    private fun color(t: String) = Color(("FF" + t.removePrefix("#").let { if (it.length == 3) it.map { c -> "$c$c" }.joinToString("") else it }).toLong(16))
    private fun paint(t: String): Paint? = if (t == "none") null else if (t.startsWith("url")) paints.getValue(t.substring(5, t.length - 1)) else Paint(color(t))
    private fun nums(t: String) = Regex("-?[0-9.]*\\.?[0-9]+").findAll(t).map { it.value.toFloat() }.toList()
    private fun matrix(t: String): Matrix { val m = Matrix(); for (g in Regex("(\\w+)\\(([^)]*)\\)").findAll(t)) { val v = nums(g.groupValues[2]); when (g.groupValues[1]) {
        "translate" -> m.translate(v[0], v.getOrElse(1) { 0f }); "scale" -> m.scale(v[0], v.getOrElse(1) { v[0] }); "rotate" -> { if (v.size > 2) m.translate(v[1], v[2]); m.rotateZ(v[0]); if (v.size > 2) m.translate(-v[1], -v[2]) } } }; return m }
    private fun shape(tag: String): Path? = when (tag) {
        "path" -> PathParser().parsePathString(s("d")!!).toPath()
        "circle" -> Path().apply { val r = f("r"); addOval(Rect(f("cx") - r, f("cy") - r, f("cx") + r, f("cy") + r)) }
        "ellipse" -> Path().apply { addOval(Rect(f("cx") - f("rx"), f("cy") - f("ry"), f("cx") + f("rx"), f("cy") + f("ry"))) }
        "rect" -> Path().apply { addRoundRect(RoundRect(Rect(f("x"), f("y"), f("x") + f("width"), f("y") + f("height")), CornerRadius(f("rx")))) }
        else -> null
    }
    private fun skip() { var n = 1; while (n > 0) when (x.next()) { XmlPullParser.START_TAG -> n++; XmlPullParser.END_TAG -> n-- } }
    /** 열린 꼬리표 안의 조각들 */
    private fun inside(pen: Pen): List<Piece> = buildList { while (x.next() != XmlPullParser.END_TAG) if (x.eventType == XmlPullParser.START_TAG) add(piece(pen)) }
    private fun piece(up: Pen): Piece {
        val tag = x.name; var pen = up
        s("fill")?.let { pen = pen.copy(fill = paint(it)) }; s("stroke")?.let { pen = pen.copy(line = paint(it)) }; s("stroke-width")?.let { pen = pen.copy(width = it.toFloat()) }
        s("stroke-linecap")?.let { pen = pen.copy(cap = if (it == "round") StrokeCap.Round else StrokeCap.Butt) }; s("stroke-linejoin")?.let { pen = pen.copy(join = if (it == "round") StrokeJoin.Round else StrokeJoin.Miter) }; s("stroke-dasharray")?.let { pen = pen.copy(dash = nums(it).toFloatArray()) }
        val still = s("transform")?.let(::matrix); val alpha = f("opacity", 1f); val clip = s("clip-path")?.let { clips.getValue(it.substring(5, it.length - 1)) }; val delay = f("dl")
        val base = s("class")?.split(' ')?.lastOrNull { it in MOVES }?.let(MOVES::getValue); val og = s("og")?.let(::nums); val rv = s("rv") != null
        val move = if (base == null || og == null && !rv) base else base.run { Move(time, soft, dx, dy, turn, sx, sy, skew, this.alpha, swing, back != rv, og?.let { Offset(it[0], it[1]) } ?: at, box) }
        val p = shape(tag); if (p != null) { skip(); return Piece(still, move, delay, alpha, clip, emptyList(), p, pen.fill, pen.line, Stroke(pen.width, 4f, pen.cap, pen.join, pen.dash?.let { PathEffect.dashPathEffect(it) })) }
        return Piece(still, move, delay, alpha, clip, inside(pen), null, null, null, null)
    }
    private fun defs() { while (x.next() != XmlPullParser.END_TAG) if (x.eventType == XmlPullParser.START_TAG) { val id = s("id")!!; when (x.name) {
        "clipPath" -> { while (x.next() != XmlPullParser.START_TAG) Unit; clips[id] = shape(x.name)!!; skip(); while (x.next() != XmlPullParser.END_TAG) Unit }
        else -> { val radial = x.name == "radialGradient"; val a = if (radial) Offset(f("cx"), f("cy")) else Offset(f("x1"), f("y1")); val b = Offset(f("x2"), f("y2")); val r = if (radial) f("r") else 0f; val l = ArrayList<Pair<Float, Color>>()
            while (x.next() != XmlPullParser.END_TAG) if (x.eventType == XmlPullParser.START_TAG) { l += f("offset") to color(s("stop-color")!!); skip() }; paints[id] = Paint(null, l, a, b, r) }
    } } }
    fun read() { while (x.next() != XmlPullParser.END_DOCUMENT) if (x.eventType == XmlPullParser.START_TAG) when (x.name) { "defs" -> defs(); "i" -> { val n = s("n")!!; art[n] = Piece(null, null, 0f, 1f, null, inside(Pen()), null, null, null, null) } } }
}

private var kept: Map<String, Piece>? = null
private fun art(c: Context): Map<String, Piece> = kept ?: c.resources.openRawResource(R.raw.weather).use { i -> Reader(android.util.Xml.newPullParser().apply { setInput(i, "UTF-8") }).apply { read() }.art }.also { kept = it }
/** 그림의 이름들 */
internal fun wxNames(c: Context): Set<String> = art(c).keys

/** 움직임에 쓰는 시계(초). 멈춰야 하면 null이다. 1초에 서른 번이면 넉넉하고 배터리를 덜 쓴다 */
@Composable
internal fun wxClock(on: Boolean): State<Float>? {
    val c = LocalContext.current; val move = remember { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0 }; val at = remember { mutableFloatStateOf(1f) }
    LaunchedEffect(on, move) { if (!on || !move) return@LaunchedEffect; val from = at.floatValue; var first = 0L; var last = 0L; while (true) withInfiniteAnimationFrameNanos { n -> if (first == 0L) first = n; if (n - last >= 30_000_000L) { last = n; at.floatValue = from + (n - first) / 1e9f } } }
    return if (move) at else null
}

/** 날씨 그림 하나. [clock]이 없으면 멈춘 그림이다 */
@Composable
internal fun WxPicture(name: String, modifier: Modifier, clock: State<Float>? = null) {
    val c = LocalContext.current; val p = remember(name) { art(c)[name] } ?: return
    Canvas(modifier) { val k = size.minDimension / 64f; val cv = drawContext.canvas; cv.save(); cv.translate((size.width - 64 * k) / 2, (size.height - 64 * k) / 2); cv.scale(k, k); p.draw(this, clock?.value, 1f); cv.restore() }
}
