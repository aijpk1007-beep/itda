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
import kr.itda.core.Sky
import kr.itda.core.WeatherNow

/*
 * 날씨 자세히 보기의 낮은 풍경. 광안대교와 붉은 등대가 있는 부산 바다다.
 * 시안(design/home2)의 그림 세 겹과 움직임을 옮겼다. 자리는 시안의 너비 362칸으로 센다.
 */

/** 시안의 열 가지 가운데 하나. 앞의 다섯은 맑음, 구름, 비, 눈, 밤이고 뒤의 다섯은 유난한 날이다 */
internal fun scene(w: WeatherNow): Int = when (w.sky) { Sky.SUN -> 0; Sky.CLOUD, Sky.FOG -> 1; Sky.RAIN, Sky.THUNDER -> 2; Sky.SNOW -> 3; Sky.NIGHT -> 4; Sky.POUR -> 7; Sky.HEAVY -> 8; Sky.HEAT -> if (w.dark) 4 else 5; Sky.COLD -> if (w.dark) 4 else 6; Sky.WIND -> if (w.dark) 4 else 9 }
private val BASE = listOf(0, 1, 2, 3, 4, 0, 3, 2, 3, 1)
private val SKIES = listOf(0xFF0A3FB8 to 0xFF7CC6F5, 0xFF4F7FAE to 0xFFA9C8DC, 0xFF33496A to 0xFF7D97AB, 0xFF5279AD to 0xFFA3BFDB, 0xFF0A1445 to 0xFF3A5AA5)
private val CLOUDS = listOf(R.drawable.w_sun_c, R.drawable.w_cloud_c, R.drawable.w_rain_c, R.drawable.w_snow_c, R.drawable.w_night_c)
private val LANDS = listOf(R.drawable.w_sun_land, R.drawable.w_cloud_land, R.drawable.w_rain_land, R.drawable.w_snow_land, R.drawable.w_night_land)
private val GRASS = listOf(R.drawable.w_sun_g, R.drawable.w_cloud_g, R.drawable.w_rain_g, R.drawable.w_snow_g, R.drawable.w_night_g)

private fun wave(x: Float) = (1 - cos(x * PI.toFloat())) / 2
private fun frac(x: Float) = x - floor(x)
/** 갔다가 돌아오는 0에서 1 */
private fun sway(t: Float, time: Float, late: Float = 0f): Float { val n = (t + late) / time; val f = frac(n); return wave(if (floor(n).toInt() % 2 == 0) f else 1 - f) }
private fun mix(a: Float, b: Float, x: Float) = a + (b - a) * x
private inline fun many(n: Int, f: (Int, Float, Float, Float) -> Unit) { for (i in 0 until n) f(i, frac(i * .61803f), frac(i * .41421f), frac(i * .73205f)) }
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

@Composable
internal fun WxStrip(w: WeatherNow, place: String, clock: State<Float>?, modifier: Modifier = Modifier) {
    val k = scene(w); val b = BASE[k]; val tone = if (k == 6) 0 else b; val (top, low) = SKIES[tone]
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(1000f / 370).clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(0f to Color(top), .7f to Color(low), 1f to Color(low))).semantics(mergeDescendants = true) { contentDescription = "날씨 풍경" }) {
        val c = ImageBitmap.imageResource(CLOUDS[tone]); val land = ImageBitmap.imageResource(LANDS[b]); val g = ImageBitmap.imageResource(GRASS[b]); val wide = constraints.maxWidth; val high = constraints.maxHeight
        val glass = remember(k, wide, high) { if ((k == 2 || k == 7) && wide > 0 && high > 0) Glass(k == 7, wide, high, wide / 362f, listOf(c, land)) else null }
        Canvas(Modifier.fillMaxSize()) { val t = clock?.value ?: 0f; val u = size.width / 362; val fog = w.sky == Sky.FOG
            fun full(i: ImageBitmap, z: Float = 1f, x: Float = 0f) = drawImage(i, IntOffset.Zero, IntSize(i.width, i.height), IntOffset(x.toInt(), 0), IntSize((size.width * z).toInt() + 1, (size.width * z * i.height / i.width).toInt() + 1), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
            full(c, 1.1f, -.07f * 1.1f * size.width * sway(t, 44f)); full(land)
            when (k) { 0, 1 -> gull(t, u); 2 -> rain(t, u, 26, 1f); 3 -> snow(t, u, 34, 1f); 4 -> { stars(t, u, 16, 4f, 96f, 4f, 50f, .6f); stars(t, u, 5, 24f, 42f, 73f, 90f, .8f) }; 7 -> rain(t, u, 60, 1.5f); 8 -> snow(t, u, 80, 1.5f); 9 -> leaves(t, u) }
            if (k == 0 || k == 5 || k == 6) stars(t, u, 7, 24f, 42f, 73f, 90f, 1f)
            if (k == 5) { val a = 1 - .6f * sway(t, 2.6f); drawRect(Brush.verticalGradient(0f to Color(0x00FFB04A), .5f to Color(0x66FFB04A), 1f to Color(0x00FFB04A), startY = size.height * .44f, endY = size.height * .86f), Offset(0f, size.height * .44f), Size(size.width, size.height * .42f), a) }
            if (fog) for (i in 0..3) { val y = size.height * (.26f + i * .14f); drawRect(Brush.verticalGradient(listOf(Color(0x00E9EEF2), Color(0xB8E9EEF2), Color(0x00E9EEF2)), y, y + size.height * .3f), Offset(0f, y), Size(size.width, size.height * .3f), .75f + .25f * sway(t, 6f, i * 2f)) }
            // 풀은 아래를 붙잡고 기운다
            val time = if (k == 9) .9f else 4.6f; val f = frac(t / time); val lean = if (f < .45f) mix(.6f, -2f, wave(f / .45f)) else if (f < .7f) mix(-2f, -.4f, wave((f - .45f) / .25f)) else mix(-.4f, .6f, wave((f - .7f) / .3f))
            withTransform({ val z = tan(Math.toRadians(lean.toDouble())).toFloat(); transform(Matrix().apply { this[1, 0] = z; this[3, 0] = -z * size.height }) }) { full(g) }
            if (glass != null) drawIntoCanvas { glass.draw(it.nativeCanvas, t) }
        }
        val u = maxWidth / 362; val style = TextStyle(Color.White, shadow = if (k in listOf(1, 3, 6, 8, 9)) Shadow(Color(0xA62B4A75), Offset(0f, 2f), 12f) else null); @Composable fun say(t: String, m: Modifier = Modifier) = Text(t, m, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, lineHeight = 1.25.em, maxLines = 1, style = style)
        Column(Modifier.offset(maxWidth * .06f, maxHeight * .075f)) {
            Row(Modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Canvas(Modifier.size(17.dp)) { val s = size.width / 24; withTransform({ scale(s, s, Offset.Zero) }) { drawPath(PIN, Color.White) } }; say(place) }
            Row(Modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Text(WeatherNow.deg(w.temp), fontSize = 42.sp, fontWeight = FontWeight.Light, lineHeight = 1.06.em, letterSpacing = (-.03).em, maxLines = 1, style = style); WxPicture(w.picture, Modifier.size(if (w.sky.say != null) 52.dp else 44.dp), clock) }
            Row(Modifier, Arrangement.spacedBy(10.dp)) { say(w.sky.label); if (w.high != null && w.low != null) say("${WeatherNow.deg(w.high)} / ${WeatherNow.deg(w.low)}") }
        }
    }
}
private val PIN by lazy { parse("M12 21.5s-7-6.6-7-11.8a7 7 0 0 1 14 0c0 5.2-7 11.8-7 11.8zM12 12.3a2.6 2.6 0 1 0 0-5.2 2.6 2.6 0 0 0 0 5.2z").apply { fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd } }
