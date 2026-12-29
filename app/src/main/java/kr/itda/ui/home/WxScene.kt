package kr.itda.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.itda.core.Heavens
import kr.itda.core.Orb
import kr.itda.core.Scene
import kr.itda.core.Sky
import kr.itda.core.WeatherNow
import kr.itda.core.heavens

/*
 * 동네 풍경. 맑은 낮 그림 한 장에 지금의 하늘빛, 해와 달, 구름, 불빛을 입힌다.
 * 1분에 한 번 바탕을 구워 두고(bake), 물결과 별처럼 움직이는 것만 매번 그린다.
 * 그림과 자리는 assets/scene, 만드는 법은 design/scene에 있다. 그림은 가로 3, 세로 1이고 자리는 0에서 1로 센다.
 */

/** 하늘의 모양: 갬, 구름, 비, 눈, 안개 */
internal enum class Veil { CLEAR, CLOUD, RAIN, SNOW, FOG }
internal fun veil(w: WeatherNow): Veil = when (w.sky) { Sky.SUN, Sky.NIGHT -> Veil.CLEAR; Sky.CLOUD -> Veil.CLOUD; Sky.FOG -> Veil.FOG; Sky.RAIN, Sky.THUNDER, Sky.POUR -> Veil.RAIN; Sky.SNOW, Sky.HEAVY -> Veil.SNOW; Sky.HEAT, Sky.COLD, Sky.WIND -> if (w.overcast) Veil.CLOUD else Veil.CLEAR }
/** 풍경 속의 해와 달이 대신하는 그림. 풍경이 있으면 따로 보이지 않는다 */
internal val SKY_SAYS = setOf("쨍한 빛살", "빛 번짐", "초승달과 별", "보름달")

private class Shot(val key: String, val pic: Bitmap, /** 땅과 물이 있는 곳 */ val land: Bitmap)
@Volatile private var held: Shot? = null
private fun load(c: Context, s: Scene): Shot? = held?.takeIf { it.key == s.key } ?: runCatching {
    fun read(n: String) = c.assets.open("scene/$n").use { BitmapFactory.decodeStream(it)!! }
    Shot(s.key, read("${s.key}.webp"), read("${s.key}_m.webp").let { m -> Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ALPHA_8).also { a -> val b = m.extractAlpha(); Canvas(a).drawBitmap(b, 0f, 0f, null) } }) }.getOrNull()?.also { held = it }

/** 구워 둔 바탕과 그 위에서 움직일 것들 */
internal class Baked(val scene: Scene, val base: ImageBitmap, val sky: Heavens, val veil: Veil, /** 그림이 놓인 왼쪽과 폭(틀의 폭이 1) */ val left: Float, val wide: Float, /** 종이로 스미는 꼴 */ val soft: Boolean, val stars: List<Triple<Float, Float, Float>>, /** 그림 위로 번진 하늘(그림 높이가 1) */ val rise: Float) {
    /** 움직일 것이 있다. 없으면 시계를 돌리지 않는다 */
    val moves: Boolean get() = stars.isNotEmpty() || veil == Veil.RAIN || veil == Veil.SNOW || glint != null
    /** 물에 비치는 것 */ val glint: Orb? get() = if (!scene.water || veil != Veil.CLEAR) null else if (sky.sun.alt in -1.0..22.0) sky.sun else if (sky.night > .4 && sky.moon.alt > 0) sky.moon else null
}

/** 해가 다니는 길: 그림의 가운데 빈 하늘 */
private const val FROM = .47f; private const val TO = .69f
internal fun spotOf(o: Orb, line: Float, top: Float): Offset = Offset(FROM + (TO - FROM) * o.x.toFloat(), line - (line - top) * max(0.0, sin(o.alt * PI / 180)).pow(.52).toFloat() + (if (o.alt < 0) -o.alt.toFloat() * .035f else 0f))

private fun hex(c: Long) = c.toInt()
private fun fade(c: Int, a: Float) = (c and 0xFFFFFF) or (((c ushr 24) * a.coerceIn(0f, 1f)).toInt() shl 24)
/** 곱하기의 짙기: 흰빛에서 [c]까지 */
private fun toward(c: Int, o: Float): Int { fun k(s: Int) = (255 + (((c shr s) and 255) - 255) * o.coerceIn(0f, 1f)).toInt()
    return (0xFF shl 24) or (k(16) shl 16) or (k(8) shl 8) or k(0) }

/** 지금의 풍경을 [w]x[h]로 굽는다. [zoom]은 그림 높이가 틀의 몇 배인가 */
internal fun bake(c: Context, s: Scene, h0: Heavens, v: Veil, w: Int, h: Int, zoom: Float, soft: Boolean, /** 그림 위로 하늘을 더 그리는 높이 */ rise: Int = 0): Baked? {
    val shot = load(c, s) ?: return null; val high = h * zoom; val wide = high * 3; val left = w - wide; val top = rise + (h - high) / 2; val frame = RectF(left, top, left + wide, top + high)
    val out = Bitmap.createBitmap(w, h + rise, Bitmap.Config.ARGB_8888); val g = Canvas(out); val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG); val full = RectF(0f, 0f, w.toFloat(), (h + rise).toFloat())
    val night = h0.night.toFloat(); val grey = v != Veil.CLEAR; val dusk = if (grey) 0f else h0.dusk.toFloat(); val line = top + s.line * high
    fun lay(vararg l: Pair<Float, Int>) = LinearGradient(0f, top, 0f, top + high, l.map { it.second }.toIntArray(), l.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
    fun cover(sh: Shader, mode: PorterDuff.Mode? = null, on: Canvas = g) { p.shader = sh; p.xfermode = mode?.let(::PorterDuffXfermode); on.drawRect(full, p); p.shader = null; p.xfermode = null }
    fun carve(on: Canvas = g) { p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); p.color = -1; on.drawBitmap(shot.land, null, frame, p); p.xfermode = null }
    /** 하늘에만 칠한다 */
    fun sky(sh: Shader) { val n = g.saveLayer(full, null); cover(sh); carve(); g.restoreToCount(n) }
    if (grey) p.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(if (v == Veil.CLOUD || v == Veil.SNOW) .4f else .25f) })
    if (rise > 0) { // 그림 위의 하늘: 맨 윗줄의 하늘빛을 펴고, 그림은 위쪽부터 겹쳐 이음매를 없앤다
        val m = shot.land; val up = shot.pic; val l = (0 until up.width step 12).filter { m.getPixel(it * (m.width - 1) / up.width, 1) ushr 24 < 20 }.map { up.getPixel(it, 2) }; fun mean(s: Int) = l.sumOf { (it shr s) and 255 } / max(1, l.size)
        p.color = (0xFF shl 24) or (mean(16) shl 16) or (mean(8) shl 8) or mean(0); g.drawRect(0f, 0f, w.toFloat(), top + high * .2f, p)
        val n = g.saveLayer(full, null); p.color = -1; g.drawBitmap(shot.pic, null, frame, p); p.colorFilter = null; cover(LinearGradient(0f, top, 0f, top + high * .13f, 0, -1, Shader.TileMode.CLAMP), PorterDuff.Mode.DST_IN); g.restoreToCount(n)
    } else { p.color = -1; g.drawBitmap(shot.pic, null, frame, p) }
    p.color = -1; p.colorFilter = null
    if (grey) { val light = v != Veil.RAIN; val a = hex(if (light) 0xB8A3AEBB else 0xB866727F); val b = hex(if (light) 0xB8CBD3DA else 0xB88C98A4); sky(lay(0f to a, s.line to b, 1f to b)); cover(lay(0f to 0, s.line - .1f to fade(b, .35f), s.line + .1f to 0, 1f to 0)); if (!light) cover(lay(0f to toward(hex(0xFF8B96A3), .7f), 1f to toward(hex(0xFF8B96A3), .7f)), PorterDuff.Mode.MULTIPLY) }
    if (dusk > 0) { // 땅과 물은 붉은 그늘이 지고, 하늘은 노을을 새로 칠한다
        cover(lay(0f to toward(hex(0xFF9C7898), dusk * .8f), s.line to toward(hex(0xFFD8907A), dusk * .85f), s.line + .06f to toward(hex(0xFFE59E78), dusk * .8f), 1f to toward(hex(0xFF8A6C98), dusk * .85f)), PorterDuff.Mode.MULTIPLY)
        sky(lay(0f to fade(hex(0xFF6672C2), dusk * .88f), s.line * .5f to fade(hex(0xFFE39592), dusk * .92f), s.line * .82f to fade(hex(0xFFFFB45C), dusk * .95f), s.line to fade(hex(0xFFFFD68C), dusk * .97f), 1f to fade(hex(0xFFFFD68C), dusk * .97f))) }
    if (night > 0) { cover(lay(0f to toward(hex(0xFF101D5C), night * .93f), s.line to toward(hex(0xFF3C55AB), night * .93f), s.line + .01f to toward(hex(0xFF2B4290), night * .93f), 1f to toward(hex(0xFF1C2C66), night * .93f)), PorterDuff.Mode.MULTIPLY); sky(lay(0f to fade(hex(0xFF0B1650), night * .4f), s.line to fade(hex(0xFF33499A), night * .4f), 1f to fade(hex(0xFF33499A), night * .4f))) }
    if (v == Veil.FOG) cover(lay(0f to hex(0x40E9EEF2), s.line * .6f to hex(0x99E9EEF2), s.line to hex(0xD0E9EEF2), 1f to hex(0x70E9EEF2)).takeIf { night < .5f } ?: lay(0f to hex(0x305A6688), s.line to hex(0xB05A6688), 1f to hex(0x605A6688)))
    // 밤의 창문 불빛
    if (night > .35f) { val r = Random(5); val a = ((night - .35f) * 2.2f).coerceAtMost(1f); val d = max(1f, high * .008f); s.lights.forEach { b -> repeat(b[4].toInt()) { val x = frame.left + (b[0] + r.nextFloat() * b[2]) * wide; val y = top + (b[1] + r.nextFloat() * b[3]) * high; val k = r.nextFloat(); if (shot.land.getPixel(((x - frame.left) / wide * (shot.land.width - 1)).toInt().coerceIn(0, shot.land.width - 1), ((y - top) / high * (shot.land.height - 1)).toInt().coerceIn(0, shot.land.height - 1)) ushr 24 < 128) return@repeat; p.color = fade((0xFF shl 24) or (255 shl 16) or ((205 + (k * 30).toInt()) shl 8) or 130, a * if (k > .28f) .92f else .3f); g.drawRect(x, y, x + d, y + d * 1.5f, p) } }; p.color = -1 }
    if (soft) { // 종이에 스민다: 오른쪽 아래에서 왼쪽 위로 비스듬히 옅어지고, 맨 아래는 짧게
        val stops = FloatArray(13) { it / 12f }; p.color = -1; p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        p.shader = RadialGradient(0f, 0f, 1f, IntArray(13) { fade(-1, SOFT * melt(stops[it])) }, stops, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(RX * high, ry(rise / high) * high); postTranslate(frame.right, top + RY * high) }) }; g.drawRect(full, p)
        p.shader = LinearGradient(0f, top, 0f, top + high, intArrayOf(-1, -1, fade(-1, .6f), 0), floatArrayOf(0f, .72f, .87f, 1f), Shader.TileMode.CLAMP); g.drawRect(full, p); p.shader = null; p.xfermode = null }
    // 해와 달은 산과 건물 뒤에 있다
    if (v == Veil.CLEAR || v == Veil.CLOUD) { val n = g.saveLayer(full, null); val veiled = if (v == Veil.CLOUD) .6f else 1f; fun at(o: Orb) = spotOf(o, s.line, if (soft) .13f else .17f).let { Offset(frame.left + it.x * wide, top + it.y * high) }
        if (h0.sun.alt > -4) { val o = at(h0.sun); val r = high * .062f; val warm = dusk > .25f; val halo = hex(if (warm) 0xFFFFC46E else 0xFFFFF6BE)
            p.shader = RadialGradient(o.x, o.y, r * (if (warm) 5f else 3.6f), intArrayOf(fade(halo, .8f * veiled), fade(halo, .3f * veiled), fade(halo, 0f)), floatArrayOf(.18f, .42f, 1f), Shader.TileMode.CLAMP); g.drawCircle(o.x, o.y, r * 5, p)
            p.shader = RadialGradient(o.x - r * .25f, o.y - r * .3f, r * 1.25f, fade(hex(0xFFFFFEF0), veiled), fade(hex(if (warm) 0xFFFFCF7A else 0xFFFFEC9C), veiled), Shader.TileMode.CLAMP); g.drawCircle(o.x, o.y, r, p); p.shader = null }
        if (h0.moon.alt > -3 && night > .25f) moon(g, p, at(h0.moon), high * .064f, h0.phase, night * veiled)
        carve(); g.restoreToCount(n) }
    // 별은 하늘에만 둔다
    val stars = if (night > .45f && v == Veil.CLEAR) { val r = Random(11); List(if (soft) 46 else 60) { Triple(r.nextFloat(), r.nextFloat() * (s.line * .95f + rise / high) - rise / high, r.nextFloat()) }.filter { (x, y, _) -> x * wide + frame.left > 0 && (y < 0 || shot.land.getPixel((x * (shot.land.width - 1)).toInt(), (y * (shot.land.height - 1)).toInt()) ushr 24 < 20) } } else emptyList()
    return Baked(s, out.asImageBitmap(), h0, v, left / w, wide / w, soft, stars, rise / high)
}
/** 달의 모양은 날짜를 따른다 */
private fun moon(g: Canvas, p: Paint, o: Offset, r: Float, phase: Double, a: Float) {
    p.shader = RadialGradient(o.x, o.y, r * 2.6f, fade(hex(0xFFFFF1BE), .45f * a), hex(0x00FFF1BE), Shader.TileMode.CLAMP); g.drawCircle(o.x, o.y, r * 2.6f, p); p.shader = null
    p.color = fade(hex(0xFF6E7EBA), .45f * a); g.drawCircle(o.x, o.y, r, p); val grow = phase < 180; val k = cos(phase * PI / 180).toFloat()
    val lit = Path().apply { arcTo(RectF(-r, -r, r, r), -90f, 180f); arcTo(RectF(-abs(k) * r, -r, abs(k) * r, r), 90f, if (k > 0) -180f else 180f); close() }
    g.save(); g.translate(o.x, o.y); g.rotate(if (grow) 20f else -20f); if (!grow) g.scale(-1f, 1f); p.color = fade(hex(0xFFFFEAA6), a); g.drawPath(lit, p); g.clipPath(lit); p.color = fade(hex(0xFFD6AC5C), .35f * a)
    for ((x, y, z) in listOf(Triple(-.22f, -.26f, .34f), Triple(.2f, -.02f, .24f), Triple(-.02f, .56f, .12f))) g.drawCircle(x * r, y * r, z * r, p); g.restore(); p.color = -1
}

/** 종이에 스미는 꼴: 오른쪽 아래에 가운데를 둔 타원. 가로와 세로는 그림 높이로 센다 */
private const val RX = 2.89f; private const val RY = .63f; private const val SOFT = .95f
private fun ry(rise: Float) = RY + rise
private fun melt(d: Float): Float { val k = ((1 - d) / .66f).coerceIn(0f, 1f); return k * k * (3 - 2 * k) }
private fun edge(x: Float, y: Float, rise: Float) = melt(kotlin.math.hypot((1 - x) * 3 / RX, (y - RY) / ry(rise))) * (1 - ((y - .74f) / .26f).coerceIn(0f, 1f))
/** 바탕 위에서 움직이는 것: 별, 물에 비친 빛, 비와 눈. 광안대교와 등대는 밤에 빛난다 */
internal fun DrawScope.alive(b: Baked, t: Float, wet: Boolean) {
    val ox = b.left * size.width; val wide = b.wide * size.width; val high = wide / 3; val oy = if (b.rise > 0) size.height - high else (size.height - high) / 2; val night = b.sky.night.toFloat(); fun at(x: Float, y: Float) = Offset(ox + x * wide, oy + y * high)
    fun dim(x: Float, y: Float) = if (b.soft) edge(x, y, b.rise) else 1f
    b.stars.forEach { (x, y, k) -> drawCircle(Color(0xFFFFF6D6), high * (.0045f + k * .0065f), at(x, y), ((night - .45f) * 1.8f * (.35f + .65f * k) * (.6f + .4f * sin(t * 1.6f + k * 40)) * dim(x, y)).coerceIn(0f, 1f)) }
    b.glint?.let { o -> val sun = o === b.sky.sun; val x = spotOf(o, b.scene.line, .15f).x; val r = high * .064f; val f = if (sun) ((22 - o.alt) / 16).toFloat().coerceIn(0f, 1f) * .55f else (1 - cos(b.sky.phase * PI / 180)).toFloat() / 2 * .5f * night; val c = if (sun) Color(0xFFFFE2A0) else Color(0xFFFFF6CD)
        for (k in 0..8) { val y = b.scene.line + .02f + k * .028f; val w = r * (1.1f + k * .18f + .4f * sin(t * 2 + k * 2)); val p = at(x, y); drawRect(c, Offset(p.x - w / 2 + sin(t * 1.3f + k) * high * .013f, p.y), Size(w, high * .011f), (f * (1 - k / 9f) * dim(x, y)).coerceIn(0f, 1f)) } }
    if (b.scene.key == "busan" && night > .4f && b.veil != Veil.FOG) lamps(t, ((night - .4f) * 2.2f).coerceAtMost(1f), high, ::at, ::dim)
    if (wet && b.veil == Veil.RAIN) many(40) { _, x0, y0, c -> val y = (y0 + t * (1.5f + c * .6f)) % 1.15f; drawLine(Color(0xFFEBF3FA), at(x0, y), at(x0 - .005f, y + .085f), max(1f, high / 170), alpha = .5f * dim(x0, y)) }
    if (wet && b.veil == Veil.SNOW) many(40) { _, x0, y0, c -> val y = (y0 + t * (.06f + c * .09f)) % 1.08f - .04f; val x = x0 + sin(t * .8f + c * 20) * .017f; drawCircle(Color.White, max(1f, high * (.009f + c * .015f)), at(x, y), (.6f + .4f * c) * dim(x, y)) }
}
/** 광안대교의 줄 불빛과 도는 등대 */
private fun DrawScope.lamps(t: Float, a: Float, high: Float, at: (Float, Float) -> Offset, dim: (Float, Float) -> Float) {
    val turn = floatArrayOf(.385f, .625f, .4945f, .55f, .5575f, .525f, .6f, .6f)
    for (k in 0..46) { val x = .385f + k * .215f / 46; val i = (0..2).first { x <= turn[it * 2 + 2] + .001f }; val u = (x - turn[i * 2]) / (turn[i * 2 + 2] - turn[i * 2]); val p = turn[i * 2 + 1]; val q = turn[i * 2 + 3]
        val y = if (i == 1) p + (q - p) * u - .055f * u * (u - 1) + .12f * u * (1 - u) else p + (q - p) * if (i == 0) u * u else 1 - (1 - u) * (1 - u); drawCircle(Color.hsl(200 + 90 * sin(t * .5f + k * .12f), .9f, .78f), high * .0055f, at(x, y), a * dim(x, y)) }
    val l = at(.8268f, .3f); for (k in 0..1) { val c = cos(t * .6f + k * PI.toFloat()); val far = high * .75f * c; drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(l.x, l.y - 1); lineTo(l.x + far, l.y - high * .1f); lineTo(l.x + far, l.y + high * .07f); lineTo(l.x, l.y + 1); close() }, Brush.horizontalGradient(listOf(Color(0xFFFFF0BE).copy(alpha = .5f * abs(c)), Color(0x00FFF0BE)), l.x, l.x + far + if (far == 0f) 1f else 0f), a) }
    drawCircle(Brush.radialGradient(listOf(Color(0xF2FFF6CD), Color(0x00FFDC8C)), l, high * .1f), high * .1f, l, a)
}

/** 동네 풍경을 굽는다. 다른 실에서 1분에 한 번, 또는 동네나 크기가 바뀔 때 */
@Composable
internal fun rememberBaked(n: WeatherNow, scene: Scene?, w: Int, h: Int, zoom: Float, soft: Boolean, rise: Int = 0): Baked? {
    val c = LocalContext.current; var b by remember { mutableStateOf<Baked?>(null) }; val v = veil(n)
    LaunchedEffect(scene, n.now, v, w, h, rise) { if (scene != null && w > 0 && h > 0) withContext(Dispatchers.Default) { bake(c.applicationContext, scene, heavens(n.now, n.lat, n.lon), v, w, h, zoom, soft, rise) }?.let { b = it } }
    return b?.takeIf { scene != null }
}
