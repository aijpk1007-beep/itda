package kr.itda.ui.home

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random
import kr.itda.R
import kr.itda.ui.tap
import androidx.compose.foundation.layout.padding
import kr.itda.core.Sky
import kr.itda.core.WeatherNow

/* 날씨 창의 풍경 띠. 바탕은 WxScene이 굽고, 여기서는 비와 눈, 유리창의 빗방울, 잎, 글자를 얹는다 */

private fun wave(x: Float) = (1 - cos(x * PI.toFloat())) / 2
private fun frac(x: Float) = x - floor(x)
/** 갔다가 돌아오는 0에서 1 */
private fun sway(t: Float, time: Float, late: Float = 0f): Float { val n = (t + late) / time; val f = frac(n); return wave(if (floor(n).toInt() % 2 == 0) f else 1 - f) }
private fun mix(a: Float, b: Float, x: Float) = a + (b - a) * x
internal inline fun many(n: Int, f: (Int, Float, Float, Float) -> Unit) { for (i in 0 until n) f(i, frac(i * .61803f), frac(i * .41421f), frac(i * .73205f)) }
private fun parse(d: String): Path = PathParser().parsePathString(d).toPath()
private val STAR by lazy { parse("M10 0l1.6 8.4L20 10l-8.4 1.6L10 20l-1.6-8.4L0 10l8.4-1.6z") }
private val WINGS by lazy { listOf(parse("M4 8q9-4 14 5 5-9 14-5-8 1-12 8h-4Q12 9 4 8z"), parse("M38 20q5-2 8 3 3-5 8-3-5 1-7 4h-2q-2-3-7-4z")) }
private val LEAF by lazy { parse("M0 0Q5 0 7 2.5Q3 5.4 0 2.8z") }

private fun DrawScope.stars(t: Float, u: Float, n: Int, x0: Float, x1: Float, y0: Float, y1: Float, z: Float) = many(n) { _, a, b, c ->
    val k = 1 - sin(frac((t + c * 4 + a * 3) / 3) * PI.toFloat()); val s = (5 + c * 8) * z * u / 20 * (.35f + .65f * k)
    withTransform({ translate((x0 + a * (x1 - x0)) / 100 * size.width, (y0 + b * (y1 - y0)) / 100 * size.height); scale(s, s, Offset.Zero) }) { drawPath(STAR, Color.White, .35f + .65f * k) } }
private fun DrawScope.rain(t: Float, u: Float, n: Int, much: Float) = withTransform({ rotate(9f, Offset(size.width / 2, 0f)) }) { many(n) { _, a, b, c ->
    val y = (-30 + 230 * frac((t + b * 2) / (.42f + b * .2f))) * u; val h = (12 + c * 16) * u; val x = a * 1.06f * size.width
    drawRect(Brush.verticalGradient(listOf(Color(0x00FFFFFF), Color(0xFFE8F1F8)), y, y + h), Offset(x, y), Size(1.3f * u, h), ((.25f + c * .4f) * much).coerceAtMost(1f)) } }
private val DRIFT = listOf(0f, 9f, -4f, 10f, 1f)
private fun DrawScope.snow(t: Float, u: Float, n: Int, z: Float) = many(n) { _, a, b, c ->
    val f = frac((t + b * 8) / ((4 + b * 4) / z)) * 4; val i = f.toInt().coerceAtMost(3); val r = (2 + c * 4) * z * u / 2
    drawCircle(Color.White, r, Offset(a * size.width + r + mix(DRIFT[i], DRIFT[i + 1], f - i) * u, (-10 + f * 50) * u + r), .7f + c * .3f) }
private fun DrawScope.gull(t: Float, u: Float) { val x = frac(t / 30 + .3f); val k = mix(.6f, .9f, x) * u * .7f; val a = (x / .08f).coerceAtMost((1 - x) / .1f).coerceIn(0f, 1f)
    withTransform({ translate(mix(170f, 440f, x) * u, size.height * .2f + mix(24f, -24f, x) * u); scale(k, k, Offset.Zero) }) { WINGS.forEachIndexed { i, w -> withTransform({ scale(1f, mix(1f, -.4f, sway(t, .8f, i * .4f)), Offset(0f, if (i == 0) 11f else 21f)) }) { drawPath(w, Color.White, a) } } } }
private val LEAVES = listOf(Color(0xFFA3DC52), Color(0xFFFFE3A6), Color.White)
private fun DrawScope.leaves(t: Float, u: Float) = many(9) { i, a, b, c -> val f = frac((t + b * 9) / (1.3f + c * 1.3f)); val one = f < .4f; val g = if (one) f / .4f else (f - .4f) / .6f
    withTransform({ translate((a - .2f) * size.width + (if (one) mix(-60f, 170f, g) else mix(170f, 560f, g)) * u, (8 + b * 66) / 100 * size.height + (if (one) mix(0f, 16f, g) else mix(16f, -12f, g)) * u); rotate(if (one) 330 * g else mix(330f, 900f, g), Offset.Zero); scale(u, u, Offset.Zero) }) { drawPath(LEAF, LEAVES[i % 3]) } }

/** 유리창의 빗방울. 맺힌 방울은 바탕에 그려 두고, 무거워진 방울이 흘러내리며 길을 닦는다 */
private class Glass(val big: Boolean, val w: Int, val h: Int, private val u: Float, images: List<ImageBitmap>) {
    private class Run(var x: Float, var y: Float, var r: Float, var t: Float, val k: Float) { var v = 0f; var now = 0f }
    private val beads = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); private val on = android.graphics.Canvas(beads).apply { scale(u, u) }; private val R = Random(7); private val wide = w / u; private val high = h / u
    /** 방울에 뒤집혀 비치는 풍경 */
    private val view = Bitmap.createBitmap(80, 54, Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b); c.scale(-1f, -1f, 40f, 27f); c.drawColor(0xFF7D97AB.toInt()); val f = Paint(Paint.FILTER_BITMAP_FLAG); images.forEach { c.drawBitmap(it.asAndroidBitmap().let { a -> if (a.config == Bitmap.Config.HARDWARE) a.copy(Bitmap.Config.ARGB_8888, false) else a }, null, RectF(0f, 0f, 80f, 54f), f) } }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }; private val wipe = Paint(line).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val path = android.graphics.Path(); private val box = RectF(); private val runs = ArrayList<Run>(); private var last = -1f
    private fun drop(c: android.graphics.Canvas, x: Float, y: Float, r: Float, l: Float) { path.rewind(); path.moveTo(x, y - r * l * 1.25f); path.cubicTo(x + r * .7f, y - r * l * .6f, x + r, y - r * .1f, x + r, y + r * .2f); box.set(x - r, y - r * .8f, x + r, y + r * 1.2f); path.arcTo(box, 0f, 180f); path.cubicTo(x - r, y - r * .1f, x - r * .7f, y - r * l * .6f, x, y - r * l * 1.25f); path.close()
        c.save(); c.clipPath(path); fill.color = 0xFF8FA9BF.toInt(); c.drawRect(x - r, y - r * 3, x + r, y + r * 2, fill); if (r > 2.2f) { fill.color = -1; box.set(x - r * 1.3f, y - r * 1.9f, x + r * 1.3f, y + r * 1.5f); c.drawBitmap(view, null, box, fill) }
        fill.color = 0x5510243C; c.drawRect(x - r, y - r * 3, x + r, y - r * .5f, fill); line.color = 0xCCE9F6FF.toInt(); line.strokeWidth = r * .42f; box.set(x - r * .92f, y - r * .77f, x + r * .92f, y + r * 1.07f); c.drawArc(box, 14.3f, 137f, false, line); c.restore()
        line.color = 0x6614283F; line.strokeWidth = .6f; c.drawPath(path, line); fill.color = -1; c.save(); c.rotate(28f, x - r * .34f, y - r * .28f); box.set(x - r * .54f, y - r * .58f, x - r * .14f, y + r * .02f); c.drawOval(box, fill); c.restore() }
    private fun bead() { val z = R.nextFloat(); drop(on, R.nextFloat() * wide, R.nextFloat() * high, .8f + z * z * z * 2.7f, .8f + R.nextFloat() * .25f) }
    private fun add(y: Float = -12f) { runs += Run(R.nextFloat() * wide, y, 2.8f + R.nextFloat() * (if (big) 2.6f else 1.7f), R.nextFloat() * 60, R.nextFloat() * 9) }
    init { repeat(if (big) 190 else 120) { bead() }; repeat(if (big) 6 else 3) { add(R.nextFloat() * high * .8f) }; step() }
    private fun step() { if (R.nextFloat() < (if (big) .5f else .22f)) bead(); if (runs.size < (if (big) 9 else 4) && R.nextFloat() < (if (big) .05f else .022f)) add()
        val i = runs.iterator(); while (i.hasNext()) { val s = i.next(); if (--s.t < 0) { s.t = 20 + R.nextFloat() * 70; s.v = if (R.nextFloat() < .36f) .1f else (if (big) 1.3f else .7f) + R.nextFloat() * 1.5f }
            s.now += (s.v - s.now) * .09f; val from = s.y; s.y += s.now; s.x += sin(s.y / 23 + s.k) * .28f * min(1f, s.now); wipe.strokeWidth = s.r * 1.9f; on.drawLine(s.x, from - 1, s.x, s.y + s.r * .6f, wipe)
            if (s.now > 1 && R.nextFloat() < .13f) { drop(on, s.x + (R.nextFloat() - .5f) * 2, s.y - s.r * 2.4f, .8f + R.nextFloat() * 1.5f, 1f); s.r = maxOf(2.2f, s.r - .05f) }; if (s.y >= high + 20) i.remove() } }
    /** 시각까지 흘려보내고 그린다. 1초에 예순 걸음이다 */
    fun draw(c: android.graphics.Canvas, t: Float) { if (last < 0) last = t; repeat(((t - last) * 60).toInt().coerceIn(0, 6)) { step(); last += 1 / 60f }; if (t - last > .2f) last = t
        c.drawBitmap(beads, 0f, 0f, null); c.save(); c.clipRect(0, 0, w, h); c.scale(u, u); runs.forEach { drop(c, it.x, it.y, it.r, 1.05f + min(.9f, it.now * .28f)) }; c.restore() }
}

/** 풍경 띠의 크기. [most]보다 높아지면 옆으로만 길어지되, 그림이 너무 잘리지 않게 폭의 .23배까지는 함께 높아진다 */
internal fun Modifier.stripSize(most: androidx.compose.ui.unit.Dp) = this.fillMaxWidth().then(Modifier.layout { m, c -> val h = min(c.maxWidth * .37f, maxOf(most.toPx(), c.maxWidth * .23f)).toInt(); val x = m.measure(androidx.compose.ui.unit.Constraints.fixed(c.maxWidth, h)); layout(x.width, x.height) { x.place(0, 0) } })

/** 날씨 창과 태블릿 Home의 풍경. 비 오는 날은 유리창에 빗방울이 맺히고, 바람이 세면 잎이 날린다 */
@Composable
internal fun WxStrip(w: WeatherNow, place: String, scene: kr.itda.core.Scene?, clock: State<Float>?, modifier: Modifier = Modifier, most: androidx.compose.ui.unit.Dp = 999.dp, /** 동네 이름을 누를 때. 없으면 누르지 못한다 */ onPlace: (() -> Unit)? = null) {
    BoxWithConstraints(modifier.stripSize(most).clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(if (w.dark) listOf(Color(0xFF0A1445), Color(0xFF3A5AA5)) else listOf(Color(0xFF1D6FD0), Color(0xFF7CC6F5)))).semantics(mergeDescendants = true) { contentDescription = "날씨 풍경" }) {
        val wide = constraints.maxWidth; val high = constraints.maxHeight; val b = rememberBaked(w, scene, wide, high, maxOf(1.12f, wide / (high * 3f)), false); val inside = scene?.inside == true; val glassy = !inside && (w.sky == Sky.RAIN || w.sky == Sky.POUR || w.sky == Sky.THUNDER)
        val glass = remember(b?.scene, glassy, w.sky == Sky.POUR, wide, high) { if (glassy && b != null) Glass(w.sky == Sky.POUR, wide, high, min(wide / 362f, high / 134f), listOf(b.base)) else null }
        Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen)) { val t = clock?.value ?: 0f; val u = min(size.width / 362, size.height / 134); if (b != null) { drawImage(b.base, dstSize = IntSize(size.width.toInt(), size.height.toInt())); alive(b, t, false, w.sky == Sky.THUNDER) }
            if (!inside) when (w.sky) { Sky.SUN -> if (scene?.water == true) gull(t, u); Sky.RAIN, Sky.THUNDER -> rain(t, u, 26, 1f); Sky.SNOW -> snow(t, u, 34, 1f); Sky.POUR -> rain(t, u, 60, 1.5f); Sky.HEAVY -> snow(t, u, 80, 1.5f); Sky.WIND -> leaves(t, u)
                Sky.HEAT -> if (!w.dark) { val a = 1 - .6f * sway(t, 2.6f); drawRect(Brush.verticalGradient(0f to Color(0x00FFB04A), .5f to Color(0x66FFB04A), 1f to Color(0x00FFB04A), startY = size.height * .44f, endY = size.height * .86f), Offset(0f, size.height * .44f), Size(size.width, size.height * .42f), a) }; else -> {} }
            if (glass != null) drawIntoCanvas { glass.draw(it.nativeCanvas, t) }
        }
        val style = TextStyle(Color.White, shadow = Shadow(Color(0xA62B4A75), Offset(0f, 2f), 12f)); @Composable fun say(t: String, m: Modifier = Modifier) = Text(t, m, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, lineHeight = 1.25.em, maxLines = 1, style = style)
        Column(Modifier.offset((maxWidth * .06f).coerceAtMost(22.dp), maxHeight * .075f - 5.dp)) {
            Row(Modifier.offset(x = (-8).dp).clip(RoundedCornerShape(12.dp)).then(if (onPlace != null) Modifier.tap("동네 바꾸기", onClick = onPlace) else Modifier).padding(8.dp, 5.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Canvas(Modifier.size(17.dp)) { val s = size.width / 24; withTransform({ scale(s, s, Offset.Zero) }) { drawPath(PIN, Color.White) } }; say(place); if (onPlace != null) kr.itda.ui.Icon(kr.itda.ui.Glyph.DOWN, 13.dp, Color.White) }
            Row(Modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Text(WeatherNow.deg(w.temp), fontSize = 42.sp, fontWeight = FontWeight.Light, lineHeight = 1.06.em, letterSpacing = (-.03).em, maxLines = 1, style = style); if (inside || w.picture !in SKY_SAYS) WxPicture(w.picture, Modifier.size(if (w.sky.say != null) 52.dp else 44.dp), clock) }
            Row(Modifier, Arrangement.spacedBy(10.dp)) { say(w.sky.label); if (w.high != null && w.low != null) say("${WeatherNow.deg(w.high)} / ${WeatherNow.deg(w.low)}") }
        }
    }
}
private val PIN by lazy { parse("M12 21.5s-7-6.6-7-11.8a7 7 0 0 1 14 0c0 5.2-7 11.8-7 11.8zM12 12.3a2.6 2.6 0 1 0 0-5.2 2.6 2.6 0 0 0 0 5.2z").apply { fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd } }
