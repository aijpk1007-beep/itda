package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import kr.itda.core.*
import kr.itda.ui.home.Veil
import kr.itda.ui.home.alive
import kr.itda.ui.home.bake
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 풍경: 목록의 그림이 모두 있고, 때와 날씨마다 하늘이 바뀐다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w900dp-h800dp-land-320dpi")
class SceneTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    @org.junit.Before fun `그림을 둔다`() = pictures(c.activity)
    private val scenes by lazy { readScenes(c.activity.assets.open("scene/index.txt").use { it.readBytes().decodeToString() }).shaped(shapes) }
    private val shapes by lazy { readGrounds(c.activity.assets.open("scene/where.txt").use { it.readBytes().decodeToString() }) }
    private val day = LocalDate.of(2026, 12, 22)
    private fun sky(h: Int, m: Int = 0) = heavens(day.atTime(h, m), 35.3, 129.0)
    @Test fun `물결은 물 위에만 있다`() { val h = scenes.first { it.key == "harborbridge" }; assertTrue(h.wet(.3f, .7f)); assertFalse(h.wet(.6f, .85f)); assertFalse(h.wet(.545f, .66f)); assertTrue(h.copy(sea = emptyList()).wet(.6f, .85f))
        for (x in scenes.filter { it.water }) assertTrue(x.key, x.sea.size == 50 && x.sea.sumOf { java.lang.Long.bitCount(it) } > 60) }

    @Test fun `목록의 그림이 모두 있다`() { assertTrue(scenes.size >= 3); assertEquals(scenes.size, scenes.map { it.key }.toSet().size); assertEquals("busan", scenes.first().key)
        val towns = readTowns(c.activity.resources.openRawResource(R.raw.dongs).use { it.readBytes().decodeToString() }); val gu = towns.filter { it.area.startsWith("부산 ") }.map { it.area }.toSet(); assertEquals(16, gu.size); assertTrue(gu.all { g -> scenes.any { it.area == g } }); val seoul = towns.filter { it.area.startsWith("서울 ") }.map { it.area }.toSet(); assertEquals(25, seoul.size); assertTrue(seoul.all { g -> scenes.any { it.area == g } })
        assertEquals(scenes.filter { it.lat != null }.map { it.key }.toSet(), shapes.keys); for (s in scenes) if (s.lat != null) { assertTrue(s.key, s.off(s.lat!!, s.lon!!) < .02); assertTrue(s.key, s.close in .02..3.0) }
        // 명소마다 그 자리에서는 자기 그림이 나온다
        assertEquals(emptyList<String>(), scenes.filter { it.lat != null }.mapNotNull { s -> scenes.near(s.area, s.lat!!, s.lon!!)!!.key.takeIf { it != s.key }?.let { "${s.key}>$it" } })
        for (s in scenes) { val b = bake(c.activity, s, sky(12), Veil.CLEAR, 300, 100, 1f, false); assertNotNull(s.key, b); assertTrue(s.key, s.line in .3f..<.85f); assertEquals(s.key, s.key == "busan" || s.area == "공용", s.name.isBlank()) }
        val jeju = towns.filter { it.area.startsWith("제주 ") }.map { it.area }.toSet(); assertEquals(setOf("제주 제주시", "제주 서귀포시"), jeju); for (a in jeju) assertEquals(a, 12, scenes.count { it.area == a }); assertEquals(setOf("j_manjang", "j_aqua", "b_seongryu", "w_hwanseon", "w_daegeum", "a_sajikgym", "t_lottehall", "t_starfield"), scenes.filter { it.inside }.map { it.key }.toSet())
        val gn = towns.filter { it.area.startsWith("경남 ") }.map { it.area }.toSet(); assertEquals(22, gn.size); for (a in gn) assertTrue(a, scenes.any { it.area == a }); assertEquals(50, scenes.count { it.region == "경남" }); assertTrue(scenes.filter { it.region == "경남" }.all { it.area in gn })
        val gb = towns.filter { it.area.startsWith("경북 ") }.map { it.area }.toSet(); assertEquals(23, gb.size); for (a in gb) assertTrue(a, scenes.any { it.area == a }); assertEquals(60, scenes.count { it.region == "경북" }); assertTrue(scenes.filter { it.region == "경북" }.all { it.area in gb })
        for ((r, gus, n) in listOf(Triple("대구", 9, 22), Triple("울산", 5, 16), Triple("강원", 18, 56), Triple("전남광주", 27, 90), Triple("전북", 15, 50))) { val t = towns.filter { it.area.startsWith("$r ") }.map { it.area }.toSet(); assertEquals(gus, t.size); for (a in t) assertTrue(a, scenes.any { it.area == a }); assertEquals(n, scenes.count { it.region == r }); assertTrue(scenes.filter { it.region == r }.all { it.area in t }) }
        assertEquals(14, scenes.count { it.region == "인천" }); assertEquals(28, scenes.count { it.region == "경기" }); assertTrue(scenes.filter { it.region == "인천" || it.region == "경기" }.all { s -> towns.any { it.area == s.area } })
        val cn = towns.map { it.area }.filter { it.startsWith("충남 ") }.toSet(); val drawn = scenes.filter { it.region == "충남" }; assertEquals(22, drawn.size); assertEquals(cn - "충남 천안시서북구", drawn.map { it.area }.toSet())
        for ((r, gus, n) in listOf(Triple("충북", 14, 22), Triple("대전", 5, 15), Triple("세종", 1, 10))) { val t = towns.map { it.area }.filter { it.substringBefore(' ') == r }.toSet(); val l = scenes.filter { it.region == r }; assertEquals(gus, t.size); assertEquals(n, l.size); assertEquals(t, l.map { it.area }.toSet()) }
        // 모든 명소에 밤 그림이 있다. 없는 그림을 더하면 앱이 그리는 불이라도 있어야 한다
        val dark = PICS.list()!!.filter { it.endsWith("_n.webp") && !it.startsWith("z_") }.map { it.removeSuffix("_n.webp") }.toSet(); assertEquals(scenes.map { it.key }.toSet() + PICS.resolveSibling("more_index.txt").readLines().drop(1).map { it.substringBefore("|") }, dark)
        assertEquals(emptySet<String>(), scenes.filter { it.key !in dark && it.lights.isEmpty() && it.lamps.isEmpty() && kr.itda.data.Scenery.open(c.activity, "${it.key}_l.webp").use { f -> android.graphics.BitmapFactory.decodeStream(f)!! }.let { b -> (0 until b.width step 10).all { x -> (0 until b.height step 5).all { y -> b.getPixel(x, y) and 0xFFFFFF == 0 } } } }.map { it.key }.toSet()) }
    @Test fun `동네 이름은 앱의 동네 목록에 있다`() { val areas = readTowns(c.activity.resources.openRawResource(R.raw.dongs).use { it.readBytes().decodeToString() }).map { it.area }.toSet(); for (s in scenes.filter { it.area != "공용" }) assertTrue(s.area, areas.any { it == s.area || it.startsWith(s.area + " ") }) }
    private fun sheet(n: String, soft: Boolean, cells: List<Triple<Scene, Heavens, Veil>>, each: Int) { val w = if (soft) 276 else 362; val h = if (soft) 92 else 134; val l = cells.map { (s, k, v) -> bake(c.activity, s, k, v, w * 2, h * 2, if (soft) 1f else 1.12f, soft)!! }
        c.setContent { Column(Modifier.background(Color(0xFFFFFEF9)), Arrangement.spacedBy(6.dp)) { l.chunked(each).forEach { r -> Row(Modifier, Arrangement.spacedBy(6.dp)) { r.forEach { b -> Canvas(Modifier.size(w.dp, h.dp).graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) { drawImage(b.base, dstSize = IntSize(size.width.toInt(), size.height.toInt())); alive(b, 3f, true) } } } } } }; c.onRoot().captureRoboImage("build/outputs/roborazzi/$n.png") }
    private val times = listOf(sky(12), sky(16, 50), sky(17, 20), sky(20, 30))
    @Test fun `Home의 풍경`() = sheet("sc-home", true, times.flatMap { t -> scenes.take(3).map { Triple(it, t, Veil.CLEAR) } }, 3)
    @Test fun `밤 그림이 따로 있는 곳`() { val h = scenes.first { it.key == "harborbridge" }; sheet("sc-dark", false, times.map { Triple(h, it, Veil.CLEAR) } + listOf(Veil.CLOUD, Veil.RAIN, Veil.FOG).map { Triple(h, times[3], it) }, 2) }
    @Test fun `밤이 깊으면 켜진 창이 줄어든다`() { val s = scenes.first { it.key == "mandeok" }; assertTrue(s.lights.size > 100); fun at(h: Int) = bake(c.activity, s, sky(21), Veil.CLEAR, 1500, 500, 1f, false, hour = h)!!
        val a = at(21); val b = at(3); fun on(x: kr.itda.ui.home.Baked) = x.base.asAndroidBitmap().let { p -> s.lights.count { l -> val q = p.getPixel(((l[0] + l[2] / 2) * 1500).toInt(), ((l[1] + l[3] / 2) * 500).toInt()); (q shr 16 and 255) > 120 } }
        assertTrue("${on(a)} ${on(b)}", on(b) < on(a) * .6f && on(b) > on(a) * .2f); assertTrue(a.blink.isNotEmpty() && b.blink.isNotEmpty()) }
    @Test fun `밤 그림의 움직임`() = sheet("sc-move", false, listOf("busan", "gwangan", "gwangalli", "gadeok", "geumbit", "mandeok", "citizens", "s_banpo").map { k -> Triple(scenes.first { it.key == k }, times[3], Veil.CLEAR) } + listOf(Veil.CLOUD, Veil.RAIN, Veil.SNOW, Veil.FOG).map { Triple(scenes.first { it.key == "haeundae" }, times[3], it) }, 2)
    private fun jeju(n: Int, t: Int) = sheet("sc-jeju$t$n", false, scenes.filter { it.key.startsWith("j_") }.chunked(8)[n].map { Triple(it, times[t], Veil.CLEAR) }, 2)
    @Test fun `제주의 낮 하나`() = jeju(0, 0)
    @Test fun `제주의 낮 둘`() = jeju(1, 0)
    @Test fun `제주의 낮 셋`() = jeju(2, 0)
    @Test fun `제주의 노을 하나`() = jeju(0, 2)
    @Test fun `제주의 노을 둘`() = jeju(1, 2)
    @Test fun `제주의 노을 셋`() = jeju(2, 2)
    @Test fun `제주의 밤 하나`() = jeju(0, 3)
    @Test fun `제주의 밤 둘`() = jeju(1, 3)
    @Test fun `제주의 밤 셋`() = jeju(2, 3)
    @Test fun `제주의 비`() = sheet("sc-jeju4", true, scenes.filter { it.key.startsWith("j_") }.map { Triple(it, times[0], Veil.RAIN) }, 3)
    private fun gyeongnam(n: Int, t: Int) = sheet("sc-gn$t$n", false, scenes.filter { it.region == "경남" }.chunked(8)[n].map { Triple(it, times[t], Veil.CLEAR) }, 2)
    @Test fun `경남의 밤 1`() = gyeongnam(0, 3)
    @Test fun `경남의 밤 2`() = gyeongnam(1, 3)
    @Test fun `경남의 밤 3`() = gyeongnam(2, 3)
    @Test fun `경남의 밤 4`() = gyeongnam(3, 3)
    @Test fun `경남의 밤 5`() = gyeongnam(4, 3)
    @Test fun `경남의 밤 6`() = gyeongnam(5, 3)
    @Test fun `경남의 밤 7`() = gyeongnam(6, 3)
    private fun gyeongbuk(n: Int, t: Int) = sheet("sc-gb$t$n", false, scenes.filter { it.region == "경북" }.chunked(8)[n].map { Triple(it, times[t], Veil.CLEAR) }, 2)
    @Test fun `경북의 노을 1`() = gyeongbuk(0, 2)
    @Test fun `경북의 노을 2`() = gyeongbuk(1, 2)
    @Test fun `경북의 노을 3`() = gyeongbuk(2, 2)
    @Test fun `경북의 노을 4`() = gyeongbuk(3, 2)
    @Test fun `경북의 노을 5`() = gyeongbuk(4, 2)
    @Test fun `경북의 노을 6`() = gyeongbuk(5, 2)
    @Test fun `경북의 노을 7`() = gyeongbuk(6, 2)
    @Test fun `경북의 노을 8`() = gyeongbuk(7, 2)
    @Test fun `경북의 밤 1`() = gyeongbuk(0, 3)
    @Test fun `경북의 밤 2`() = gyeongbuk(1, 3)
    @Test fun `경북의 밤 3`() = gyeongbuk(2, 3)
    @Test fun `경북의 밤 4`() = gyeongbuk(3, 3)
    @Test fun `경북의 밤 5`() = gyeongbuk(4, 3)
    @Test fun `경북의 밤 6`() = gyeongbuk(5, 3)
    @Test fun `경북의 밤 7`() = gyeongbuk(6, 3)
    @Test fun `경북의 밤 8`() = gyeongbuk(7, 3)
    private fun gangwon(n: Int, t: Int, v: Veil = Veil.CLEAR) = sheet("sc-gw$t$n", false, scenes.filter { it.region == "강원" }.chunked(10)[n].map { Triple(it, times[t], v) }, 2)
    @Test fun `강원의 낮 하나`() = gangwon(0, 0)
    @Test fun `강원의 눈 둘`() = gangwon(1, 0, Veil.SNOW)
    @Test fun `강원의 밤 셋`() = gangwon(2, 3)
    @Test fun `강원의 노을 넷`() = gangwon(3, 2)
    @Test fun `강원의 밤 다섯`() = gangwon(4, 3)
    @Test fun `강원의 낮 여섯`() = gangwon(5, 0)
    private fun daegu(n: Int, t: Int, v: Veil = Veil.CLEAR) = sheet("sc-du$t$n" + if (v == Veil.CLEAR) "" else "r", false, scenes.filter { it.region == "대구" || it.region == "울산" }.chunked(10)[n].map { Triple(it, times[t], v) }, 2)
    @Test fun `대구와 울산의 노을 1`() = daegu(0, 2)
    @Test fun `대구와 울산의 노을 2`() = daegu(1, 2)
    @Test fun `대구와 울산의 노을 3`() = daegu(2, 2)
    @Test fun `대구와 울산의 노을 4`() = daegu(3, 2)
    @Test fun `대구와 울산의 밤 1`() = daegu(0, 3)
    @Test fun `대구와 울산의 밤 2`() = daegu(1, 3)
    @Test fun `대구와 울산의 밤 3`() = daegu(2, 3)
    @Test fun `대구와 울산의 밤 4`() = daegu(3, 3)
    private fun jeonnam(n: Int, t: Int, v: Veil = Veil.CLEAR) = sheet("sc-jn$n", false, scenes.filter { it.key.startsWith("n_") }.chunked(10)[n].map { Triple(it, times[t], v) }, 2)
    @Test fun `전남의 밤 하나`() = jeonnam(0, 3)
    @Test fun `전남의 노을 둘`() = jeonnam(1, 2)
    @Test fun `전남의 밤 셋`() = jeonnam(2, 3)
    @Test fun `전남의 비 넷`() = jeonnam(3, 0, Veil.RAIN)
    @Test fun `전남의 밤 다섯`() = jeonnam(4, 3)
    @Test fun `전남의 노을 여섯`() = jeonnam(5, 2)
    @Test fun `전남의 밤 일곱`() = jeonnam(6, 3)
    @Test fun `전남의 밤 여덟`() = jeonnam(7, 3)
    private fun jeonbuk(n: Int, t: Int) = sheet("sc-jb$n", false, scenes.filter { it.key.startsWith("p_") || it.key.startsWith("q_") }.chunked(10)[n].map { Triple(it, times[t], Veil.CLEAR) }, 2)
    @Test fun `전북과 광주의 밤 하나`() = jeonbuk(0, 3)
    @Test fun `전북과 광주의 노을 둘`() = jeonbuk(1, 2)
    @Test fun `전북과 광주의 밤 셋`() = jeonbuk(2, 3)
    @Test fun `전북과 광주의 밤 넷`() = jeonbuk(3, 3)
    @Test fun `전북과 광주의 노을 다섯`() = jeonbuk(4, 2)
    @Test fun `전북과 광주의 밤 여섯`() = jeonbuk(5, 3)
    @Test fun `전북과 광주의 낮 일곱`() = jeonbuk(6, 0)
    private fun busan2(n: Int, t: Int) = sheet("sc-bs$n", false, scenes.filter { it.key.startsWith("a_") }.chunked(10)[n].map { Triple(it, times[t], Veil.CLEAR) }, 2)
    @Test fun `더한 부산의 밤 하나`() = busan2(0, 3)
    @Test fun `더한 부산의 노을 둘`() = busan2(1, 2)
    @Test fun `더한 부산의 낮 셋`() = busan2(2, 0)
    @Test fun `더한 부산의 밤 넷`() = busan2(3, 3)
    private fun chungnam(n: Int, t: Int) = sheet("sc-cn$n$t", false, scenes.filter { it.key.startsWith("c_") }.chunked(8)[n].map { Triple(it, times[t], Veil.CLEAR) }, 2)
    @Test fun `충남의 낮 하나`() = chungnam(0, 0)
    @Test fun `충남의 밤 하나`() = chungnam(0, 3)
    @Test fun `충남의 노을 둘`() = chungnam(1, 2)
    @Test fun `충남의 밤 둘`() = chungnam(1, 3)
    @Test fun `충남의 낮 셋`() = chungnam(2, 0)
    @Test fun `충남의 밤 셋`() = chungnam(2, 3)
    private fun chung(n: Int, t: Int) = sheet("sc-hfe$n$t", false, scenes.filter { it.key.take(2) in setOf("h_", "f_", "e_") }.chunked(8)[n].map { Triple(it, times[t], Veil.CLEAR) }, 2)
    @Test fun `충북 대전 세종의 낮 하나`() = chung(0, 0)
    @Test fun `충북 대전 세종의 밤 하나`() = chung(0, 3)
    @Test fun `충북 대전 세종의 낮 둘`() = chung(1, 0)
    @Test fun `충북 대전 세종의 밤 둘`() = chung(1, 3)
    @Test fun `충북 대전 세종의 낮 셋`() = chung(2, 0)
    @Test fun `충북 대전 세종의 밤 셋`() = chung(2, 3)
    @Test fun `충북 대전 세종의 낮 넷`() = chung(3, 0)
    @Test fun `충북 대전 세종의 밤 넷`() = chung(3, 3)
    @Test fun `충북 대전 세종의 낮 다섯`() = chung(4, 0)
    @Test fun `충북 대전 세종의 밤 다섯`() = chung(4, 3)
    @Test fun `충북 대전 세종의 낮 여섯`() = chung(5, 0)
    @Test fun `충북 대전 세종의 밤 여섯`() = chung(5, 3)
    private fun capital(n: Int, t: Int) = sheet("sc-cap$n$t", false, scenes.filter { it.key.startsWith("i_") || it.key.startsWith("k_") }.chunked(10)[n].map { Triple(it, times[t], Veil.CLEAR) }, 2)
    @Test fun `인천과 경기의 낮 하나`() = capital(0, 0)
    @Test fun `인천과 경기의 낮 둘`() = capital(1, 0)
    @Test fun `인천과 경기의 노을 셋`() = capital(2, 2)
    @Test fun `인천과 경기의 밤 넷`() = capital(3, 3)
    @Test fun `인천과 경기의 밤 다섯`() = capital(4, 3)
    private fun seoul2(n: Int, t: Int) = sheet("sc-se$n", false, scenes.filter { it.key.startsWith("t_") }.chunked(10)[n].map { Triple(it, times[t], Veil.CLEAR) }, 2)
    @Test fun `더한 서울의 밤 하나`() = seoul2(0, 3)
    @Test fun `더한 서울의 노을 둘`() = seoul2(1, 2)
    @Test fun `더한 서울의 낮 셋`() = seoul2(2, 0)
    @Test fun `더한 서울의 밤 넷`() = seoul2(3, 3)
    /** 하늘이 없는 곳은 비가 와도 맑은 날과 똑같다 */
    @Test fun `실내에는 날씨가 들지 않는다`() { for (s in scenes.filter { it.inside }) { fun at(v: Veil, h: Int) = bake(c.activity, s, sky(h), v, 300, 100, 1f, false)!!.base.asAndroidBitmap()
        assertTrue(s.key, at(Veil.RAIN, 12).sameAs(at(Veil.CLEAR, 12))); assertFalse(s.key, at(Veil.CLEAR, 21).sameAs(at(Veil.CLEAR, 12))) } }
    @Test fun `서울의 밤 하나`() = sheet("sc-seoul1", true, scenes.filter { it.key.startsWith("s_") }.take(24).map { Triple(it, times[3], Veil.CLEAR) }, 3)
    @Test fun `서울의 밤 둘`() = sheet("sc-seoul2", true, scenes.filter { it.key.startsWith("s_") }.drop(24).map { Triple(it, times[3], Veil.CLEAR) }, 3)
    @Test fun `부산의 밤`() = sheet("sc-busan", true, scenes.filter { it.area.startsWith("부산") }.take(24).map { Triple(it, times[3], Veil.CLEAR) }, 3)
    @Test fun `창의 풍경`() = sheet("sc-sheet", false, times.flatMap { t -> scenes.drop(1).take(2).map { Triple(it, t, Veil.CLEAR) } }, 2)
    @Test fun `궂은 날의 풍경`() = sheet("sc-veil", true, listOf(Veil.CLOUD, Veil.RAIN, Veil.SNOW, Veil.FOG).flatMap { v -> listOf(Triple(scenes[1], times[0], v), Triple(scenes[2], times[0], v), Triple(scenes[2], times[3], v)) }, 3)
    @Test fun `밤은 낮보다 어둡고 왼쪽은 비어 있다`() { val s = scenes[1]; fun light(b: android.graphics.Bitmap) = (0 until 40).sumOf { val p = b.getPixel(170 + it * 3, 50); (p shr 16 and 255) + (p shr 8 and 255) + (p and 255) }
        val a = bake(c.activity, s, sky(12), Veil.CLEAR, 300, 100, 1f, true)!!; val b = bake(c.activity, s, sky(21), Veil.CLEAR, 300, 100, 1f, true)!!; assertTrue(light(b.base.asAndroidBitmap()) < light(a.base.asAndroidBitmap()) * .75); assertTrue(a.base.asAndroidBitmap().getPixel(20, 50) ushr 24 < 8); assertTrue(a.stars.isEmpty() && b.stars.size > 15) }
    /** 나무나 건물에 가려지던 그림. 낮에는 해, 밤에는 달이 빈 하늘에 보여야 한다 */
    private val hidden = listOf("g_mongdol","g_haeinsa","b_unmun","u_onggi","w_hanbando","n_mphistory","n_jeokbyeok","p_maisan","p_manghae","q_acc","a_concert","a_library")
    private fun orbs(n: Int) = sheet("sc-orb$n", n % 2 == 0, hidden.drop(n * 8).take(8).flatMap { k -> val s = scenes.first { it.key == k }; listOf(times[0], times[3]).map { Triple(s, it, Veil.CLEAR) } }, 2)
    @Test fun `가려지던 해와 달 하나`() = orbs(0)
    @Test fun `가려지던 해와 달 둘`() = orbs(1)
}
