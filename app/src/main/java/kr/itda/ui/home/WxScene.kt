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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
import kr.itda.core.common
import kr.itda.core.Sky
import kr.itda.core.SkyWay
import kr.itda.core.WeatherNow
import kr.itda.core.heavens
import kr.itda.core.skyWay

/*
 * 동네 풍경. 맑은 낮 그림 한 장에 지금의 하늘빛, 해와 달, 구름, 불빛을 입힌다.
 * 1분에 한 번 바탕을 구워 두고(bake), 물결과 별처럼 움직이는 것만 매번 그린다.
 * 그림은 풍경 묶음([kr.itda.data.Scenery])에서 오고 자리는 assets/scene, 만드는 법은 design/scene에 있다. 그림은 가로 3, 세로 1이고 자리는 0에서 1로 센다.
 */

/** 하늘의 모양: 갬, 구름, 비, 눈, 안개 */
internal enum class Veil { CLEAR, CLOUD, RAIN, SNOW, FOG }
internal fun veil(w: WeatherNow): Veil = when (w.sky) { Sky.SUN, Sky.NIGHT -> Veil.CLEAR; Sky.CLOUD -> Veil.CLOUD; Sky.FOG -> Veil.FOG; Sky.RAIN, Sky.THUNDER, Sky.POUR -> Veil.RAIN; Sky.SNOW, Sky.HEAVY -> Veil.SNOW; Sky.HEAT, Sky.COLD, Sky.WIND -> if (w.overcast) Veil.CLOUD else Veil.CLEAR }
/** 풍경 속의 해와 달이 대신하는 그림. 풍경이 있으면 따로 보이지 않는다 */
internal val SKY_SAYS = setOf("쨍한 빛살", "빛 번짐", "초승달과 별", "보름달")

private class Shot(val key: String, val pic: Bitmap, /** 땅과 물이 있는 곳 */ val land: Bitmap, /** 밤에 비추는 빛. 검은 바탕이다 */ val glow: Bitmap?, /** 따로 받은 밤 그림. 낮과 구도가 같다 */ val dark: Bitmap? = null, /** 비에 젖거나 눈 쌓인 그림. 낮과 구도가 같다 */ val worn: Bitmap? = null) {
    /** 해와 달이 이 그림의 빈 하늘로 다니는 길 */
    fun way(line: Float): SkyWay = ways ?: run { val m = Bitmap.createBitmap(WAY_W, WAY_H, Bitmap.Config.ARGB_8888); Canvas(m).drawBitmap(land, null, RectF(0f, 0f, WAY_W.toFloat(), WAY_H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        val px = IntArray(WAY_W * WAY_H); m.getPixels(px, 0, WAY_W, 0, 0, WAY_W, WAY_H); skyWay(FloatArray(px.size) { (px[it] ushr 24) / 255f }, WAY_W, WAY_H, line) }.also { ways = it }
    private var ways: SkyWay? = null
}
private const val WAY_W = 180; private const val WAY_H = 60
@Volatile private var held: Shot? = null
private fun name(s: Scene, wear: kr.itda.core.Wear?) = if (s.file != null) "${s.file} ${s.dark}" else "${s.key} ${kr.itda.data.Scenery.turn} ${wear?.takeIf { s.common }}"
private fun load(c: Context, s: Scene, wear: kr.itda.core.Wear? = null): Shot? = held?.takeIf { it.key == name(s, wear) } ?: runCatching {
    fun read(n: String) = kr.itda.data.Scenery.open(c, n).use { BitmapFactory.decodeStream(it)!! }
    fun alpha(m: Bitmap) = Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ALPHA_8).also { a -> val b = m.extractAlpha(); Canvas(a).drawBitmap(b, 0f, 0f, null) }
    val f = s.file?.let { kr.itda.data.sightPic(c, it) }
    if (f == null) Shot(name(s, wear), read("${s.key}.webp"), alpha(read("${s.key}_m.webp")), read("${s.key}_l.webp"), runCatching { read("${s.key}_n.webp") }.getOrNull(), wear?.takeIf { s.common && kr.itda.data.Scenery.has(c, s.key, it) }?.let { runCatching { read("${s.key}${it.tail}.webp") }.getOrNull() })
    // 내가 넣은 사진은 하늘과 땅을 나누지 못했으면 모두 땅으로 본다. 그때는 전체의 빛깔만 바뀐다
    else { val pic = BitmapFactory.decodeFile(f.path)!!; Shot(name(s, wear), pic, kr.itda.data.landOf(pic).first, null, s.dark?.let { d -> BitmapFactory.decodeFile(kr.itda.data.sightPic(c, d).path) }) } }.getOrNull()?.also { held = it }

/** 구워 둔 바탕과 그 위에서 움직일 것들 */
internal class Baked(val scene: Scene, val base: ImageBitmap, val sky: Heavens, val veil: Veil, /** 그림이 놓인 왼쪽과 폭(틀의 폭이 1) */ val left: Float, val wide: Float, /** 종이로 스미는 꼴 */ val soft: Boolean, val stars: List<Triple<Float, Float, Float>>, /** 그림 위로 번진 하늘(그림 높이가 1) */ val rise: Float, /** 땅과 물만. 그 뒤로 구름이 지나간다 */ val front: ImageBitmap? = null, /** 가끔 켜지고 꺼지는 창 */ val blink: List<List<Float>> = emptyList(), /** 해와 달이 다니는 길 */ val way: SkyWay = SkyWay()) {
    /** 반짝이는 물결의 x, y, 길이(그림이 900x300). 물 위에만 둔다 */
    val waves: List<Triple<Float, Float, Float>> by lazy { val line = scene.line * 300; (0 until 26).mapNotNull { i -> (0..7).firstNotNullOfOrNull { n -> val o = i + n * 131f; val y = line + 14 + toss(o + 40f) * (300 - line) * .55f; val x = 240 + toss(o + 80f) * 300; val l = (6 + toss(i + 3f) * 16) * (.6f + (y - line) / 90)
        Triple(x, y, l).takeIf { listOf(-.5f, 0f, .5f).all { scene.wet((x + l * it) / 900, y / 300) && scene.wet((x + l * it) / 900, (y + 2.2f) / 300) } } } } }
    /** 움직일 것이 있다. 없으면 시계를 돌리지 않는다 */
    val moves: Boolean get() = true
    /** 물에 비치는 것 */ val glint: Orb? get() = if (!scene.water || veil != Veil.CLEAR) null else if (sky.sun.alt in -1.0..22.0) sky.sun else if (sky.night > .4 && sky.moon.alt > 0) sky.moon else null
}

/** 해와 달의 자리. 보통은 그림의 가운데 하늘이고, 거기가 가려진 그림에서는 [way]가 빈 하늘이다 */
internal fun spotOf(o: Orb, line: Float, top: Float, way: SkyWay = SkyWay()): Offset = Offset(way.from + (way.to - way.from) * o.x.toFloat(), line - (line - top - way.low) * max(0.0, sin(o.alt * PI / 180)).pow(way.bend.toDouble()).toFloat() + (if (o.alt < 0) -o.alt.toFloat() * .035f else 0f))

private fun hex(c: Long) = c.toInt()
private fun fade(c: Int, a: Float) = (c and 0xFFFFFF) or (((c ushr 24) * a.coerceIn(0f, 1f)).toInt() shl 24)
/** 곱하기의 짙기: 흰빛에서 [c]까지 */
private fun toward(c: Int, o: Float): Int { fun k(s: Int) = (255 + (((c shr s) and 255) - 255) * o.coerceIn(0f, 1f)).toInt()
    return (0xFF shl 24) or (k(16) shl 16) or (k(8) shl 8) or k(0) }

/** 지금의 풍경을 [w]x[h]로 굽는다. [zoom]은 그림 높이가 틀의 몇 배인가 */
internal fun bake(c: Context, s: Scene, h0: Heavens, v0: Veil, w: Int, h: Int, zoom: Float, soft: Boolean, /** 그림 위로 하늘을 더 그리는 높이 */ rise: Int = 0, /** 지금의 시. 깊은 밤에는 켜진 창이 적다 */ hour: Int = 20, wear: kr.itda.core.Wear? = null): Baked? {
    val shot = load(c, s, wear) ?: return null; val high = h * zoom; val wide = high * 3; val left = w - wide; val top = rise + (h - high) * (if (zoom > 1.13f) .3f else .5f); val frame = RectF(left, top, left + wide, top + high)
    val out = Bitmap.createBitmap(w, h + rise, Bitmap.Config.ARGB_8888); val g = Canvas(out); val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG); val full = RectF(0f, 0f, w.toFloat(), (h + rise).toFloat())
    // 실내와 동굴에는 날씨도 노을도 들지 않는다. 낮과 밤의 그림만 바뀐다
    val v = if (s.inside) Veil.CLEAR else v0; val night = h0.night.toFloat(); val grey = v != Veil.CLEAR; val dusk = if (grey || s.inside) 0f else h0.dusk.toFloat(); val line = top + s.line * high
    fun lay(vararg l: Pair<Float, Int>) = LinearGradient(0f, top, 0f, top + high, l.map { it.second }.toIntArray(), l.map { it.first }.toFloatArray(), Shader.TileMode.CLAMP)
    fun cover(sh: Shader, mode: PorterDuff.Mode? = null, on: Canvas = g) { p.shader = sh; p.xfermode = mode?.let(::PorterDuffXfermode); on.drawRect(full, p); p.shader = null; p.xfermode = null }
    fun carve(on: Canvas = g) { p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); p.color = -1; on.drawBitmap(shot.land, null, frame, p); p.xfermode = null }
    /** 하늘에만 칠한다 */
    fun sky(sh: Shader) { val n = g.saveLayer(full, null); cover(sh); carve(); g.restoreToCount(n) }
    if (grey) p.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(if (v == Veil.CLOUD || v == Veil.SNOW) .4f else .25f) })
    if (rise > 0) { // 그림 위의 하늘: 맨 윗줄의 하늘빛을 펴고, 그림은 위쪽부터 겹쳐 이음매를 없앤다
        val m = shot.land; val up = shot.pic; val l = (0 until up.width step 12).filter { m.getPixel(it * (m.width - 1) / up.width, 1) ushr 24 < 20 }.ifEmpty { (0 until up.width step 12).toList() }.map { up.getPixel(it, 2) }; fun mean(s: Int) = l.sumOf { (it shr s) and 255 } / max(1, l.size)
        p.color = (0xFF shl 24) or (mean(16) shl 16) or (mean(8) shl 8) or mean(0); g.drawRect(0f, 0f, w.toFloat(), top + high * .2f, p)
        val n = g.saveLayer(full, null); p.color = -1; g.drawBitmap(shot.pic, null, frame, p); p.colorFilter = null; cover(LinearGradient(0f, top, 0f, top + high * .13f, 0, -1, Shader.TileMode.CLAMP), PorterDuff.Mode.DST_IN); g.restoreToCount(n)
    } else { p.color = -1; g.drawBitmap(shot.pic, null, frame, p) }
    p.color = -1; p.colorFilter = null
    if (grey) { val light = v != Veil.RAIN; val a = hex(if (light) 0xB8A3AEBB else 0xB866727F); val b = hex(if (light) 0xB8CBD3DA else 0xB88C98A4); sky(lay(0f to a, s.line to b, 1f to b)); cover(lay(0f to 0, s.line - .1f to fade(b, .35f), s.line + .1f to 0, 1f to 0)); if (!light) cover(lay(0f to toward(hex(0xFF8B96A3), .7f), 1f to toward(hex(0xFF8B96A3), .7f)), PorterDuff.Mode.MULTIPLY) }
    // 젖거나 눈 쌓인 그림이 있으면 땅과 물은 그 그림이다. 하늘은 지금의 하늘 그대로다
    if (shot.worn != null) { val n = g.saveLayer(full, null); p.color = -1; g.drawBitmap(shot.worn, null, frame, p); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN); val k = g.saveLayer(full, p); p.xfermode = null; g.drawBitmap(shot.land, null, frame, p); g.restoreToCount(k); g.restoreToCount(n) }
    if (dusk > 0) { // 땅과 물은 붉은 그늘이 지고, 하늘은 노을을 새로 칠한다
        cover(lay(0f to toward(hex(0xFF9C7898), dusk * .8f), s.line to toward(hex(0xFFD8907A), dusk * .85f), s.line + .06f to toward(hex(0xFFE59E78), dusk * .8f), 1f to toward(hex(0xFF8A6C98), dusk * .85f)), PorterDuff.Mode.MULTIPLY)
        sky(lay(0f to fade(hex(0xFF6672C2), dusk * .88f), s.line * .5f to fade(hex(0xFFE39592), dusk * .92f), s.line * .82f to fade(hex(0xFFFFB45C), dusk * .95f), s.line to fade(hex(0xFFFFD68C), dusk * .97f), 1f to fade(hex(0xFFFFD68C), dusk * .97f))) }
    if (night > 0) { cover(lay(0f to toward(hex(0xFF101D5C), night * .93f), s.line to toward(hex(0xFF3C55AB), night * .93f), s.line + .01f to toward(hex(0xFF2B4290), night * .93f), 1f to toward(hex(0xFF1C2C66), night * .93f)), PorterDuff.Mode.MULTIPLY); sky(lay(0f to fade(hex(0xFF0B1650), night * .4f), s.line to fade(hex(0xFF33499A), night * .4f), 1f to fade(hex(0xFF33499A), night * .4f))) }
    // 밤 그림이 따로 있으면 땅과 물은 그 그림으로 넘어간다. 하늘은 지금의 달과 별을 그린다
    if (night > .2f && shot.worn == null) shot.dark?.let { d -> val n = g.saveLayerAlpha(full, (255 * ((night - .2f) / .6f).coerceAtMost(1f)).toInt()); if (grey) p.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(.75f) }); g.drawBitmap(d, null, frame, p); p.colorFilter = null
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN); val k = g.saveLayer(full, p); p.xfermode = null; g.drawBitmap(shot.land, null, frame, p); g.restoreToCount(k); g.restoreToCount(n) }
    if (v == Veil.FOG) cover(lay(0f to hex(0x40E9EEF2), s.line * .6f to hex(0x99E9EEF2), s.line to hex(0xD0E9EEF2), 1f to hex(0x70E9EEF2)).takeIf { night < .5f } ?: lay(0f to hex(0x305A6688), s.line to hex(0xB05A6688), 1f to hex(0x605A6688)))
    // 밤의 불빛: 비추는 빛을 더하고, 창은 어두워지는 대로 하나씩 켠다
    val lit = if (night > .3f) ((night - .3f) / .6f).coerceAtMost(1f) * (if (v == Veil.FOG) .55f else 1f) else 0f; val share = (if (shot.dark != null && shot.worn == null) .97f else lit.coerceAtMost(1f) * .5f) * when (hour) { 23 -> .8f; 0 -> .65f; 1 -> .5f; 2, 3, 4 -> .38f; 5 -> .5f; else -> 1f }; val blink = ArrayList<List<Float>>()
    if (lit > 0) { shot.glow?.let { l -> p.color = fade(-1, lit); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN); g.drawBitmap(l, null, frame, p); p.xfermode = null }
        // 밤 그림의 창은 이미 켜져 있다. 밤이 깊어 불을 끈 집만 어둡게 덮고, 가끔 켜지는 창은 그 위에 그린다
        if (shot.dark != null && shot.worn == null) s.lights.forEachIndexed { i, b -> val k = i / s.lights.size.toFloat(); if (k > share - .05f) { p.color = fade(hex(0xFF1E2C4C), lit * .92f); g.drawRect(left + b[0] * wide, top + b[1] * high, left + (b[0] + b[2]) * wide, top + (b[1] + b[3]) * high, p); if (k <= share + .05f) blink += b } }
        else s.lights.forEachIndexed { i, b -> val k = i / s.lights.size.toFloat(); if (k > share + .05f) return@forEachIndexed; if (k > share - .05f) { blink += b; return@forEachIndexed }
            p.color = fade(pane(i), lit * bright(i)); halves(b) { x, w -> g.drawRect(left + x * wide, top + b[1] * high, left + (x + w) * wide, top + (b[1] + b[3]) * high, p) } }
        s.lamps.forEach { l -> val c = l.color ?: return@forEach; for (i in l.at.indices step 2) { val x = left + l.at[i] * wide; val y = top + l.at[i + 1] * high; p.color = fade((0xFF shl 24) or c, lit * .3f); g.drawCircle(x, y, high * .013f, p); p.color = fade((0xFF shl 24) or c, lit); g.drawCircle(x, y, max(.8f, high * .0052f), p) } }; p.color = -1 }
    // 구름보다 앞에 있는 땅
    val near = if (s.file == null || shot.land.getPixel(shot.land.width / 8, 2) ushr 24 < 20) out.copy(Bitmap.Config.ARGB_8888, true).also { f -> val n = Canvas(f); p.color = -1; p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        // 땅은 [frame] 안에만 있다
        val k = n.saveLayer(full, p); p.xfermode = null; n.drawBitmap(shot.land, null, frame, p); n.restoreToCount(k) } else null
    if (soft) { // 종이에 스민다: 오른쪽 아래에서 왼쪽 위로 비스듬히 옅어지고, 맨 아래는 짧게
        val stops = FloatArray(13) { it / 12f }; p.color = -1; p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        p.shader = RadialGradient(0f, 0f, 1f, IntArray(13) { fade(-1, SOFT * melt(stops[it], rise / high)) }, stops, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(RX * high, ry(rise / high) * high); postTranslate(frame.right, top + RY * high) }) }; g.drawRect(full, p)
        p.shader = LinearGradient(0f, top, 0f, top + high, intArrayOf(-1, -1, fade(-1, .6f), 0), floatArrayOf(0f, .72f, .87f, 1f), Shader.TileMode.CLAMP); g.drawRect(full, p); p.shader = null; p.xfermode = null }
    // 해와 달은 산과 건물 뒤에 있다
    val way = shot.way(s.line)
    if (v == Veil.CLEAR || v == Veil.CLOUD) { val n = g.saveLayer(full, null); val veiled = if (v == Veil.CLOUD) .6f else 1f; fun at(o: Orb) = spotOf(o, s.line, if (soft) .13f else .17f, way).let { Offset(frame.left + it.x * wide, top + it.y * high) }
        if (h0.sun.alt > -4) { val o = at(h0.sun); val r = high * .062f * way.size; val warm = dusk > .25f; val halo = hex(if (warm) 0xFFFFC46E else 0xFFFFF6BE)
            p.shader = RadialGradient(o.x, o.y, r * (if (warm) 5f else 3.6f), intArrayOf(fade(halo, .8f * veiled), fade(halo, .3f * veiled), fade(halo, 0f)), floatArrayOf(.18f, .42f, 1f), Shader.TileMode.CLAMP); g.drawCircle(o.x, o.y, r * 5, p)
            p.shader = RadialGradient(o.x - r * .25f, o.y - r * .3f, r * 1.25f, fade(hex(0xFFFFFEF0), veiled), fade(hex(if (warm) 0xFFFFCF7A else 0xFFFFEC9C), veiled), Shader.TileMode.CLAMP); g.drawCircle(o.x, o.y, r, p); p.shader = null }
        if (h0.moon.alt > -3 && night > .25f) moon(g, p, at(h0.moon), high * .064f * way.size, h0.phase, night * veiled)
        carve(); g.restoreToCount(n) }
    // 별은 하늘에만 둔다
    val stars = if (night > .45f && v == Veil.CLEAR) { val r = Random(11); List(if (soft) 46 else 60) { Triple(r.nextFloat(), r.nextFloat() * (s.line * .95f + rise / high) - rise / high, r.nextFloat()) }.filter { (x, y, _) -> x * wide + frame.left > 0 && (y < 0 || shot.land.getPixel((x * (shot.land.width - 1)).toInt(), (y * (shot.land.height - 1)).toInt()) ushr 24 < 20) } } else emptyList()
    return Baked(s, out.asImageBitmap(), h0, v, left / w, wide / w, soft, stars, rise / high, near?.asImageBitmap(), blink, way)
}
/** 창의 빛깔. 거의 노랗고 가끔 희다 */
internal fun pane(i: Int): Int { val k = i * 37 % 100; return if (k < 8) hex(0xFFE1EBFF) else (0xFF shl 24) or (255 shl 16) or ((200 + k * 40 / 100) shl 8) or 130 }
/** 집마다 밝기가 다르다 */
internal fun bright(i: Int): Float = .5f + i * 53 % 100 * .0046f
/** 넓은 창은 가운데 창살을 남기고 두 쪽으로 비춘다 */
private inline fun halves(b: List<Float>, draw: (x: Float, w: Float) -> Unit) { val bar = .0009f; if (b[2] < .0046f) draw(b[0], b[2]) else { val w = (b[2] - bar) / 2; draw(b[0], w); draw(b[0] + w + bar, w) } }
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
/** 휴대폰 Home([rise]가 있을 때)에서는 위로 덜 번지고 왼쪽은 근무 칸 뒤까지 은은하게 닿는다 */
private fun ry(rise: Float) = (RY + rise) * if (rise > 0) .82f else 1f
private fun melt(d: Float, rise: Float): Float { val k = ((1 - d) / if (rise > 0) .6f else .66f).coerceIn(0f, 1f); return k * k * (3 - 2 * k) }
private fun edge(x: Float, y: Float, rise: Float) = melt(kotlin.math.hypot((1 - x) * 3 / RX, (y - RY) / ry(rise)), rise) * (1 - ((y - .74f) / .26f).coerceIn(0f, 1f))
/** 이미 그린 그림 위에만 얹는다. 종이로 스미는 곳에서는 함께 옅어진다 */
private val TOP = BlendMode.SrcAtop
private fun part(v: Float, m: Float) = ((v % m) + m) % m
/** 0에서 1 사이의 흩어진 수. 같은 [n]은 늘 같다 */
private fun toss(n: Float): Float { val x = sin(n * 127.1 + 11.7) * 43758.5453; return (x - kotlin.math.floor(x)).toFloat() }
/** 흐린 뭉게 자락 셋. 한 번 그려 두고 옮기기만 한다 */
private val wisps: List<ImageBitmap> by lazy { List(3) { s -> val b = Bitmap.createBitmap(210, 75, Bitmap.Config.ARGB_8888); val g = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG); g.scale(.5f, .5f)
    for (i in 0 until 34) { val a = toss(s * 200f + i); val k = toss(s * 200f + i + 50); val r = 26 + toss(s * 200f + i + 90) * 42; val x = 210 + (a - .5f) * 290; val y = 84 + (k - .5f) * 46 - (1 - abs(a - .5f) * 2) * 14; p.shader = RadialGradient(x, y, r, 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP); g.drawCircle(x, y, r, p) }; b.asImageBitmap() } }
private val puff: ImageBitmap by lazy { val b = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888); Canvas(b).drawCircle(16f, 16f, 16f, Paint().apply { shader = RadialGradient(16f, 16f, 16f, intArrayOf(-1, 0xB0FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP) }); b.asImageBitmap() }

/**
 * 바탕 위에서 움직이는 것. 구름은 땅 뒤로 흐르고 그 그림자가 땅을 지나간다. 비와 눈은 멀리, 중간, 가까이 세 겹이다.
 * 자리는 그림 폭 900, 높이 300으로 센다. [wet]이 아니면 비와 눈은 부른 쪽에서 그린다.
 */
internal fun DrawScope.alive(b: Baked, t: Float, wet: Boolean, storm: Boolean = false) {
    if (b.scene.inside) return
    val ox = b.left * size.width; val wide = b.wide * size.width; val high = wide / 3; val oy = if (b.rise > 0) size.height - high else (size.height - high) / 2; val night = b.sky.night.toFloat(); val dusk = b.sky.dusk.toFloat(); fun at(x: Float, y: Float) = Offset(ox + x * wide, oy + y * high)
    fun dim(x: Float, y: Float) = if (b.soft) edge(x, y, b.rise) else 1f
    val u = high / 300; val up = b.rise * 300; val line = b.scene.line * 300; fun px(x: Float, y: Float) = Offset(ox + x * u, oy + y * u)
    val veil = b.veil
    fun image(i: ImageBitmap, x: Float, y: Float, w: Float, h: Float, a: Float, c: Color) { val p = px(x, y); drawImage(i, IntOffset.Zero, IntSize(i.width, i.height), IntOffset(p.x.toInt(), p.y.toInt()), IntSize((w * u).toInt().coerceAtLeast(1), (h * u).toInt().coerceAtLeast(1)), a.coerceIn(0f, 1f), colorFilter = ColorFilter.tint(c, BlendMode.Modulate), blendMode = TOP) }
    fun drift(n: Int, v: Float, y: Float, a: Float, sc: Float, c: Color) { for (i in 0 until n) { val q = (.8f + toss(i + 5f) * .7f) * sc; val w = 420 * q; image(wisps[i % 3], part(i * 1400f / n + t * v * (.7f + toss(i.toFloat()) * .6f), 1420f) - w * .9f, y + toss(i + 2f) * 90 - 40, w, 150 * q, a * (.65f + .35f * toss(i + 9f)), c) } }
    fun mix(day: Long, dark: Long): Color = androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.lerp(Color(day), Color(0xFFFFC9A2), if (veil == Veil.CLEAR || veil == Veil.CLOUD) dusk * .7f else 0f), Color(dark), night)
    // 해는 은은하게 밝아졌다 어두워진다
    if (veil == Veil.CLEAR && b.sky.sun.alt > 0) { val o = spotOf(b.sky.sun, b.scene.line, if (b.soft) .13f else .17f, b.way).let { at(it.x, it.y) }; val r = high * .42f; drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF0B8), Color(0x00FFF0B8)), o, r), r, o, .2f + .14f * sin(t * .8f), blendMode = TOP) }
    b.stars.forEach { (x, y, k) -> drawCircle(Color(0xFFFFF6D6), high * (.003f + k * k * .008f), at(x, y), ((night - .45f) * 1.8f * (.35f + .65f * k) * (if (k > .6f) .6f + .4f * sin(t * (.5f + k * .9f) + k * 40) else .7f) * dim(x, y)).coerceIn(0f, 1f)) }
    // 하늘: 구름과 번개, 별똥별. 땅은 그 앞에 다시 얹는다
    val white = mix(0xFFFFFFFF, 0xFF6F80B8); val grey = mix(0xFF5F6D7D, 0xFF39466B); var flash = 0f
    if (b.front != null) {
        when (veil) { Veil.CLEAR -> if (night < .5f) drift(4, 13f, 20 - up * .4f, .75f, .7f, white) else drift(2, 6f, 40f, .28f, .8f, white)
            Veil.CLOUD -> { drift(6, 10f, 10 - up * .5f, .9f, 1f, white); drift(4, 20f, 60f, .8f, .75f, white) }
            Veil.RAIN -> drift(7, 16f, -20 - up * .5f, if (storm) .95f else .7f, 1.1f, grey); Veil.SNOW -> drift(6, 8f, 0 - up * .5f, .7f, 1f, white); Veil.FOG -> {} }
        if (storm) { val k = part(t, 7.5f); flash = if (k < .5f) sin(k * PI.toFloat() * 2) else if (k > .62f && k < .9f) sin((k - .62f) / .28f * PI.toFloat()) * .6f else 0f; if (flash > 0) { val o = px(690f, 20f); drawCircle(Brush.radialGradient(listOf(Color(0xFFF3F0FF), Color(0x00DCD9FF)), o, 330 * u), 330 * u, o, flash * .75f, blendMode = TOP) } }
        // 별똥별은 23초에 한 번쯤, 다른 자리로 지나간다
        if (b.stars.isNotEmpty()) { val n = kotlin.math.floor((t + 14) / 23); val k = part(t + 14, 23f); if (k < .8f) { val q = k / .8f; val e = px(480 + toss(n) * 200 + q * 230, -20 + toss(n + .5f) * 40 + q * 74); val s = Offset(e.x - 90 * u, e.y - 29 * u); drawLine(Brush.linearGradient(listOf(Color(0x00FFFFFF), Color.White), s, e), s, e, 3 * u, androidx.compose.ui.graphics.StrokeCap.Round, alpha = sin(q * PI.toFloat()), blendMode = TOP) } }
        val shade = (veil == Veil.CLEAR || veil == Veil.CLOUD) && night < .5f
        run { fun land(m: BlendMode) = drawImage(b.front, dstSize = IntSize(size.width.toInt(), size.height.toInt()), blendMode = m)
            if (!shade) land(TOP) else drawIntoCanvas { c -> c.saveLayer(Rect(Offset.Zero, size), androidx.compose.ui.graphics.Paint().apply { blendMode = TOP }); land(BlendMode.SrcOver)
                // 구름 그림자와 그 사이의 햇살이 땅을 비스듬히 지나간다
                fun band(x: Float, w: Float, k: Color) { val s = px(x, 0f); val e = px(x + w, 60f); drawRect(Brush.linearGradient(listOf(k.copy(alpha = 0f), k, k, k.copy(alpha = 0f)), s, e), Offset(s.x - 20 * u, 0f), Size((w + 60) * u, size.height), blendMode = TOP) }
                val a = (1 - night * 2) * if (veil == Veil.CLOUD) .3f else .24f; for (i in 0..2) band(part(i * 520 + t * 30, 1560f) - 320, 300f, Color(0xFF13284A).copy(alpha = a)); if (veil == Veil.CLEAR) band(part(t * 30 + 320, 1560f) - 320, 200f, Color(0xFFFFF3C0).copy(alpha = .2f * (1 - night * 2))); c.restore() } }
        if (flash > 0) drawRect(Color(0xFFE8E6FF), alpha = flash * .14f, blendMode = TOP)
    }
    // 밤: 한 집씩 켜지고 꺼지는 창, 흐르는 무지갯빛, 도는 등대
    val lit = ((night - .3f) / .6f).coerceIn(0f, 1f) * if (veil == Veil.FOG) .55f else 1f
    if (lit > 0) { b.blink.forEachIndexed { i, w -> val k = sin(t * .16f + i * 2.4f) * 9; halves(w) { x, ww -> drawRect(Color(pane(i)), at(x, w[1]), Size(ww * wide, w[3] * high), (k.coerceIn(0f, 1f)) * lit * bright(i), blendMode = TOP) } }
        b.scene.lamps.forEach { l -> if (l.color == null) for (i in l.at.indices step 2) { val c = Color.hsl(part(205 + 95 * sin(t * .4f + i * .05f), 360f), .92f, .74f); val o = at(l.at[i], l.at[i + 1]); drawCircle(c, high * .014f, o, lit * .32f, blendMode = TOP); drawCircle(c, high * .0062f, o, lit, blendMode = TOP) } }
        if (b.scene.key == "busan" && veil != Veil.FOG) lamps(t, lit, high, ::at, ::dim)
        b.scene.beam?.let { beam(t, lit, high, at(it.first, it.second)) } }
    // 물: 해와 달이 비친 길, 반짝이는 물결, 빗방울의 동그라미
    b.glint?.let { o -> val sun = o === b.sky.sun; val x = spotOf(o, b.scene.line, .15f, b.way).x; val r = high * .064f * b.way.size; val f = if (sun) ((22 - o.alt) / 16).toFloat().coerceIn(0f, 1f) * .55f else (1 - cos(b.sky.phase * PI / 180)).toFloat() / 2 * .5f * night; val c = if (sun) Color(0xFFFFE2A0) else Color(0xFFFFF6CD)
        for (k in 0..8) { val y = b.scene.line + .02f + k * .028f; if (!b.scene.wet(x, y)) continue; val w = r * (1.1f + k * .18f + .4f * sin(t * 2 + k * 2)); val p = at(x, y); drawRect(c, Offset(p.x - w / 2 + sin(t * 1.3f + k) * high * .013f, p.y), Size(w, high * .011f), (f * (1 - k / 9f) * dim(x, y)).coerceIn(0f, 1f), blendMode = TOP) } }
    // 물결
    if (b.scene.water && veil == Veil.CLEAR) { val c = if (night > .5f) Color(0xFFFFEEC0) else Color(0xFFFFF4CF); b.waves.forEachIndexed { i, (x, y, l) -> val f = sin(t * (1 + toss(i.toFloat()) * 1.6f) + i * 2.4f); if (f >= .2f) drawRect(c, px(x - l / 2, y), Size(l * u, 2.2f * u), (if (night > .5f) .4f else .7f) * (f - .2f), blendMode = TOP) } }
    fun rings(n: Int) { for (i in 0 until n) { val e = t * .9f + toss(i.toFloat()) * 5; val k = part(e, 1f); val m = kotlin.math.floor(e) + i * 17; val y = line + 20 + toss(m) * (300 - line) * .7f; val x = 240 + toss(m + .5f) * 330; if (!b.scene.wet(x / 900, y / 300)) continue; val r = (3 + k * 15) * u; val o = px(x, y); drawOval(Color(0xFFEEF5FB), Offset(o.x - r, o.y - r * .3f), Size(r * 2, r * .6f), (1 - k) * .5f, androidx.compose.ui.graphics.drawscope.Stroke(1.8f * u), blendMode = TOP) } }
    if (veil == Veil.RAIN && b.scene.water) rings(14)
    val tall = 300 + up
    if (wet && veil == Veil.RAIN) { val hard = if (storm) 1.35f else 1f; val c = Color(0xFFF1F7FC)
        fun fall(n: Int, long: Float, v: Float, w: Float, a: Float, o: Int) { for (i in 0 until (n * hard).toInt()) { val z = .8f + toss(i + o + 7f) * .5f; val y = part(toss(i + o.toFloat()) + t * v * z, 1.3f) * tall - 60 - up; val x = toss(i + o + 99f) * 980 - y * .13f; val l = long * z; val s = px(x, y); val e = px(x - l * .13f, y + l); drawLine(c, s, e, max(.8f, w * u), androidx.compose.ui.graphics.StrokeCap.Round, alpha = a * (.6f + .4f * toss(i + o + 3f)), blendMode = TOP) } }
        // 멀리 있는 비는 가늘고 옅고 느리다
        fall(70, 26f, 1.05f, 1.2f, .3f, 0); drawRect(Brush.verticalGradient(listOf(Color(0x00C4D0DA), Color(0x55C4D0DA), Color(0x00C4D0DA)), px(0f, line - 70).y, px(0f, line + 50).y), Offset(0f, px(0f, line - 70).y), Size(size.width, 120 * u), blendMode = TOP); fall(36, 44f, 1.5f, 2f, .5f, 300); fall(8, 80f, 2.1f, 3f, .4f, 600) }
    if (wet && veil == Veil.SNOW) { fun flakes(n: Int, r: Float, v: Float, sw: Float, a: Float, o: Int) { for (i in 0 until n) { val z = .7f + toss(i + o + 7f) * .6f; val y = part(toss(i + o.toFloat()) + t * v * z, 1.15f) * tall - 30 - up; val x = part(toss(i + o + 99f) * 900 - t * 7 * z + sin(t * (.5f + toss(i + o + 3f) * .5f) + i * 2) * sw, 940f) - 20; val k = r * z; image(puff, x - k, y - k, k * 2, k * 2, a, Color.White) } }
        flakes(60, 5f, .05f, 5f, .9f, 0); flakes(30, 9f, .075f, 11f, 1f, 300); flakes(9, 16f, .11f, 20f, .75f, 600) }
    if (veil == Veil.FOG) { val c = mix(0xFFFFFFFF, 0xFF7383A8); drift(7, 11f, line - 130, .6f, 1.2f, c); drift(5, -15f, line - 60, .65f, 1.25f, c) }
}
/** 첫 그림의 광안대교 줄 불빛 */
private fun DrawScope.lamps(t: Float, a: Float, high: Float, at: (Float, Float) -> Offset, dim: (Float, Float) -> Float) {
    val turn = floatArrayOf(.385f, .625f, .4945f, .55f, .5575f, .525f, .6f, .6f)
    for (k in 0..46) { val x = .385f + k * .215f / 46; val i = (0..2).first { x <= turn[it * 2 + 2] + .001f }; val u = (x - turn[i * 2]) / (turn[i * 2 + 2] - turn[i * 2]); val p = turn[i * 2 + 1]; val q = turn[i * 2 + 3]
        val y = if (i == 1) p + (q - p) * u - .055f * u * (u - 1) + .12f * u * (1 - u) else p + (q - p) * if (i == 0) u * u else 1 - (1 - u) * (1 - u); drawCircle(Color.hsl(200 + 90 * sin(t * .5f + k * .12f), .9f, .78f), high * .0055f, at(x, y), a * dim(x, y)) }
}
/** 도는 등대의 빛줄기 */
private fun DrawScope.beam(t: Float, a: Float, high: Float, l: Offset) {
    for (k in 0..1) { val c = cos(t * .6f + k * PI.toFloat()); val far = high * .75f * c; drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(l.x, l.y - 1); lineTo(l.x + far, l.y - high * .1f); lineTo(l.x + far, l.y + high * .07f); lineTo(l.x, l.y + 1); close() }, Brush.horizontalGradient(listOf(Color(0xFFFFF0BE).copy(alpha = .5f * abs(c)), Color(0x00FFF0BE)), l.x, l.x + far + if (far == 0f) 1f else 0f), a, blendMode = TOP) }
    drawCircle(Brush.radialGradient(listOf(Color(0xF2FFF6CD), Color(0x00FFDC8C)), l, high * .1f), high * .1f, l, a, blendMode = TOP)
}

/** 동네 풍경을 굽는다. 다른 실에서 1분에 한 번, 또는 동네나 크기가 바뀔 때 */
@Composable
internal fun rememberBaked(n: WeatherNow, scene: Scene?, w: Int, h: Int, zoom: Float, soft: Boolean, rise: Int = 0): Baked? {
    val c = LocalContext.current; var b by remember { mutableStateOf<Baked?>(null) }; val v = veil(n)
    LaunchedEffect(scene, n.now, v, w, h, rise, n.wear) { if (scene != null && w > 0 && h > 0) withContext(Dispatchers.Default) { bake(c.applicationContext, scene, heavens(n.now, n.lat, n.lon), v, w, h, zoom, soft, rise, n.now.hour, n.wear) }?.let { b = it } }
    return b?.takeIf { scene != null }
}
