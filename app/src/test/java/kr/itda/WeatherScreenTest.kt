package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.semantics.getOrNull
import kr.itda.core.Scene
import kr.itda.core.WorkBook
import kr.itda.core.close
import kr.itda.core.label
import kr.itda.core.near
import kr.itda.data.KmaNo
import kr.itda.data.Weather
import kr.itda.data.pictures
import kr.itda.data.shelved
import kr.itda.sync.Locker
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import androidx.compose.ui.semantics.getOrNull
import kr.itda.ui.home.LocalWeather
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 날씨: 켜기, 받기, Home의 그림, 자세히. 기상청 대신 만든 글로 시험한다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class WeatherScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    @org.junit.Before fun `그림을 둔다`() = pictures(c.activity)
    private val today = LocalDate.of(2026, 12, 22); private var clock: LocalDateTime = today.atTime(9, 40)
    private class Plain : Locker { override fun lock(key: ByteArray) = "z" + String(key).reversed(); override fun unlock(text: String) = text.drop(1).reversed().toByteArray() }
    /** 만든 기상청 */
    private inner class Fake(var kind: String = "sun") : (String) -> ByteArray {
        val asked: MutableList<String> = java.util.concurrent.CopyOnWriteArrayList(); var no: Int? = null; var block = ""; var off = false; var warn = emptyList<Pair<String, String>>()
        private fun item(c: String, t: LocalDateTime, v: Any) = """{"category":"$c","fcstDate":"${t.toLocalDate().toString().replace("-", "")}","fcstTime":"%02d00","fcstValue":"$v"}""".format(t.hour)
        override fun invoke(u: String): ByteArray { asked += u; if (off) throw IOException("x"); no?.let { if (block in u) throw KmaNo(it) }
            return when { "stn_inf" in u -> "#START7777\n 159 129.03 35.10 26110124 69.60 70.60 1.60 17.80 0.70 159 부산 Busan 11H20201 2611010100 2301 부산광역시 중구 대청동1가\n 937 129.08 35.05 26110124 69.60 70.60 1.60 17.80 0.70 159 영도(레) Busan 11H20201 2611010100 2301 부산광역시 영도구 동삼동\n 108 126.96 37.57 1 1 1 1 1 1 서울 Seoul 11B 1 1 서울특별시 종로구 송월길\n#7777END".toByteArray(java.nio.charset.Charset.forName("MS949"))
                "wrn_now" in u -> ("#START7777\n" + warn.joinToString("\n") { (k, l) -> "L1080000, 경상남도, L1080500, 양산 , 202612211600, 202612220600, $k , $l , 발표 , " } + "\n#7777END").toByteArray(java.nio.charset.Charset.forName("MS949"))
                "getMidTa" in u -> ("{\"item\":[{" + (4..10).joinToString(",") { "\"taMin$it\":${it - 9},\"taMax$it\":${it + 1}" } + "}]}").toByteArray()
                "getMidLand" in u -> ("{\"item\":[{" + (4..10).joinToString(",") { "\"wf$it\":\"${if (it == 6) "흐리고 비" else if (it == 8) "구름많음" else "맑음"}\",\"rnSt$it\":${if (it == 6) 70 else 10}" } + "}]}").toByteArray()
                "aws2_min_vis" in u -> "202612220938,159,129,35,1,500,300,0,0,=".toByteArray()
                "aws2_min" in u -> "#START7777\n202612220938,159,10,2.1,12,4.9,11,2.5,${mapOf("heat" to 35.0, "cold" to -12.0, "rain" to 6.0, "pour" to 21.0, "snow" to -1.0).getOrDefault(kind, 3.4)},0,${mapOf("pour" to 9, "rain" to 1).getOrDefault(kind, 0)},${mapOf("pour" to 35, "rain" to 2).getOrDefault(kind, 0)},0,0,41,1010,1020,-8,=\n#7777END".toByteArray()
                else -> { val near = "UltraSrt" in u; val from = today.atTime(if (near) 9 else 3, 0); (0 until if (near) 6 else 90).flatMap { i -> val t = from.plusHours(i.toLong()); val warm = 4 - kotlin.math.abs(t.hour - 14) * .5 + mapOf("heat" to 31, "cold" to -12, "pour" to 18).getOrDefault(kind, 2)
                    val wet = kind == "snow" || kind == "rain" && t.hour !in 12..14 || kind == "pour" || t.toLocalDate() == today.plusDays(2)
                    listOf(item(if (near) "T1H" else "TMP", t, warm), item("SKY", t, if (wet) 4 else if (t.hour in 12..15) 3 else 1), item("PTY", t, if (!wet) 0 else if (kind == "snow") 3 else 1), item("REH", t, 55)) + if (near) emptyList() else listOf(item("POP", t, if (wet) 80 else 0), item("PCP", t, if (kind == "pour") "30.0~50.0mm" else if (wet) "2.0mm" else "강수없음")) }.joinToString(",", """{"response":{"body":{"items":{"item":[""", "]},\"totalCount\":900}}}").toByteArray() } } }
    }
    private fun make(f: Fake) = Weather(c.activity.applicationContext, CoroutineScope(Dispatchers.Main), Plain(), f) { clock }
    private fun wait(what: () -> Boolean) = c.waitUntil(8000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); what() }
    private fun ready(f: Fake): Weather { val w = make(f); w.start(" key1 "); wait { w.doing.isEmpty() }; assertNull(w.trouble); w.pick(w.places("부산 중구").first()); wait { w.measured != null && w.forecast.hours.isNotEmpty() }; return w }
    private val asked = ArrayList<String>(); private val PLACE = """[{"lat":"35.0477","lon":"128.9652","name":"다대포 해변공원","display_name":"다대포 해변공원, 다대동, 사하구, 부산, 49526, 대한민국"}]"""
    private val rows = ArrayList<kr.itda.data.SightRow>(); private var v: kr.itda.data.Sights? = null
    private fun open(w: Weather, dark: Boolean = false, tab: Int = 0): CalState { val s = Sample.state(); s.tab = tab; s.tick(clock); val notes = ViewModelProvider(c.activity)[NotesModel::class.java]; NoteSample.fill(notes)
        c.setContent { ItdaTheme(dark) { CompositionLocalProvider(LocalWeather provides w, kr.itda.ui.home.LocalSights provides v, kr.itda.ui.home.LocalPlaceFind provides kr.itda.data.PlaceFind { asked += it; PLACE }) { App(s, notes) { s.now } } } }; repeat(6) { Thread.sleep(30); c.waitForIdle() }; return s }
    private fun shot(n: String) { c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/$n.png") }

    @Test fun `켜기 전에는 아무것도 묻지 않는다`() { val f = Fake(); val w = make(f); open(w); w.refresh(); Thread.sleep(200); c.waitForIdle(); assertTrue(f.asked.isEmpty()); c.onNodeWithContentDescription("날씨", substring = true).assertDoesNotExist() }
    @Test fun `받아서 Home과 자세히에 보인다`() {
        val f = Fake(); val w = ready(f); assertEquals("부산 중구", w.spot!!.name); assertEquals(159, w.station!!.id)
        // 자리는 5km 칸으로만 나가고 위도와 경도는 나가지 않는다
        assertTrue(f.asked.none { "35.1" in it || "129.0" in it }); assertTrue(f.asked.any { "nx=97&ny=74" in it || "nx=98&ny=75" in it }); assertTrue(f.asked.any { "base_time=0200" in it } && f.asked.any { "base_time=0800" in it } && f.asked.any { "getUltraSrtFcst" in it && "base_time=0830" in it })
        open(w); shot("wx-home"); c.onNodeWithContentDescription("날씨 맑음 3°").performClick(); c.onNodeWithText(kr.itda.ui.keepWords("퇴근하는 17:00에는"), substring = true).assertExists(); shot("wx-sheet"); c.onNodeWithText("온도는 가까운", substring = true).performScrollTo(); shot("wx-sheet2")
        // 열 분이 지나야 다시 묻는다
        val n = f.asked.size; w.refresh(); Thread.sleep(150); c.waitForIdle(); assertEquals(n, f.asked.size); clock = today.atTime(9, 51); w.refresh(); wait { f.asked.size > n }; Thread.sleep(150); assertEquals(1, f.asked.size - n)
        // 다시 켜도 지난번 것이 먼저 보이고, 인증키는 글자 그대로 남지 않는다
        f.off = true; val again = make(f); assertTrue(again.on); again.refresh(); wait { again.forecast.hours.isNotEmpty() && again.measured != null }; val kept = c.activity.getSharedPreferences("weather", 0); assertTrue(kept.all.values.none { "key1" in it.toString() })
        again.wipe(); assertFalse(again.on); assertTrue(kept.all.isEmpty())
    }
    @Test fun `비 오는 날`() { val s = open(ready(Fake("rain"))); s.sheet = Sheet.Weather; c.waitForIdle(); shot("wx-rain") }
    @Test fun `세찬 비`() { val s = open(ready(Fake("pour"))); shot("wx-pour-home"); s.sheet = Sheet.Weather; c.waitForIdle(); shot("wx-pour") }
    @Test fun `더운 날`() { val s = open(ready(Fake("heat"))); shot("wx-heat-home"); s.sheet = Sheet.Weather; c.waitForIdle(); shot("wx-heat") }
    @Test fun `추운 날과 어두운 화면`() { val s = open(ready(Fake("cold")), true); shot("wx-cold-home"); s.sheet = Sheet.Weather; c.waitForIdle(); shot("wx-cold") }
    @Test fun `밤`() { clock = today.atTime(20, 10); val s = open(ready(Fake())); s.sheet = Sheet.Weather; c.waitForIdle(); shot("wx-night") }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-240dpi") fun `태블릿`() { val s = open(ready(Fake("heat"))); shot("wx-tablet"); s.sheet = Sheet.Weather; c.waitForIdle(); shot("wx-tablet-sheet") }
    @Test fun `켜는 창과 막힌 까닭`() {
        val f = Fake(); val w = make(f); val s = open(w); s.sheet = Sheet.WeatherSet; c.waitForIdle(); shot("wx-set1"); f.no = 403; f.block = "getVilage"
        w.start("key1"); wait { w.trouble != null }; assertEquals("'단기예보 조회' 활용신청이 아직이에요. 기상청 API허브에서 신청한 뒤 다시 눌러 주세요.", w.trouble); assertFalse(w.on); shot("wx-set2")
        f.no = 401; f.block = ""; w.start("key1"); wait { w.trouble?.startsWith("인증키") == true }; f.no = null; f.off = true; w.start("key1"); wait { w.trouble?.startsWith("기상청에 닿지") == true }
        f.off = false; w.start("key1"); wait { w.on }; c.waitForIdle(); c.onNodeWithText("어느 동네를 볼까요?").assertExists(); c.onAllNodes(hasSetTextAction()).onLast().performTextInput("부산"); c.waitForIdle(); shot("wx-set3"); c.onNodeWithText("부산 중구").performScrollTo().performClick(); wait { w.measured != null }; c.waitForIdle(); shot("wx-set4"); assertNotNull(w.now(clock, WorkBook(), false))
    }
    @Test fun `시간마다는 노을과 밤으로 흐르고 퇴근 시각이 보인다`() { clock = today.atTime(13, 20); val s = open(ready(Fake())); s.sheet = Sheet.Weather; c.waitForIdle(); c.onNodeWithText("지금").assertExists(); c.onNodeWithText("주간근무 · 3시간 40분 남음").assertExists(); shot("wx-left"); c.onNodeWithText("17:00 퇴근").performScrollTo(); c.onNodeWithText("19시").performScrollTo(); c.waitForIdle(); shot("wx-dusk") }
    @Test fun `어두운 화면의 노을`() { clock = today.atTime(13, 20); val s = open(ready(Fake()), true); s.sheet = Sheet.Weather; c.waitForIdle(); c.onNodeWithText("21시").performScrollTo(); c.waitForIdle(); shot("wx-dusk2") }
    @Test fun `물금읍을 찾아 고른다`() { val f = Fake(); val w = ready(f); val s = open(w); s.sheet = Sheet.WeatherSet; c.waitForIdle(); c.onNodeWithText("부산 중구").performScrollTo().performClick(); c.waitForIdle()
        c.onAllNodes(hasSetTextAction()).onLast().performTextInput("물금"); c.waitForIdle(); shot("wx-place"); c.onNodeWithText("경남 양산시 물금읍").performScrollTo().performClick(); wait { w.spot?.name == "양산시 물금읍" && w.forecast.hours.isNotEmpty() }
        assertTrue(f.asked.none { "35.3" in it }); s.sheet = Sheet.Weather; c.waitForIdle(); shot("wx-place2") }
    private fun at(area: String, kind: String = "sun"): Weather { val f = Fake(kind); val w = make(f); w.start("key1"); wait { w.on }; w.pick(w.places(area).first()); wait { w.forecast.hours.isNotEmpty() && w.measured != null }; return w }
    private fun baked() { repeat(14) { Thread.sleep(40); c.waitForIdle() } }
    @Test fun `Home의 풍경은 동네를 따라간다`() { val w = at("양산시"); val s = open(w); baked(); shot("wx-sc-yangsan"); c.onNodeWithText("08:00 – 17:00", useUnmergedTree = true).assertExists(); assertEquals("yangsan", kotlinx.coroutines.runBlocking { w.scene() }!!.key)
        w.pick(w.places("해운대구").first()); wait { w.forecast.hours.isNotEmpty() && w.measured != null }; c.mainClock.advanceTimeBy(1500); baked(); shot("wx-sc-haeundae"); assertEquals("haeundae", kotlinx.coroutines.runBlocking { w.scene() }!!.key)
        s.select(today.plusDays(1)); c.waitForIdle(); c.onNodeWithContentDescription("날씨 맑음", substring = true).assertDoesNotExist(); shot("wx-sc-other") }
    @Test fun `풍경은 밤과 노을로 바뀐다`() { clock = today.atTime(16, 55); val w = at("해운대구"); val s = open(w); baked(); shot("wx-sc-dusk"); clock = today.atTime(20, 10); c.runOnIdle { s.tick(clock) }; baked(); shot("wx-sc-night"); s.sheet = Sheet.Weather; baked(); shot("wx-sc-night2") }
    @Test fun `근무 이름이 길어도 시각과 풍경은 그대로다`() { val s = open(at("해운대구")); s.set(s.prefs.copy(plans = s.prefs.plans.map { p -> p.copy(shifts = p.shifts.map { if (it.works) it.copy(label = "재난안전상황실 비상대기 근무") else it }) })); baked(); shot("wx-sc-long"); c.onNodeWithText("08:00 – 17:00", useUnmergedTree = true).assertIsDisplayed() }
    @Test fun `한 주 줄은 날을 바꿔도 제자리다`() { val s = open(at("해운대구")); baked(); fun y() = c.onNodeWithContentDescription("날짜 줄").fetchSemanticsNode().boundsInRoot.top
        val a = y(); c.onNodeWithContentDescription("12월 24일 보기").performClick(); baked(); assertEquals(LocalDate.of(2026, 12, 24), s.home); assertEquals(a, y(), .5f) }
    @Test fun `날씨 창에서 동네를 바로 바꾼다`() { val w = at("물금읍"); val s = open(w); s.sheet = Sheet.Weather; baked(); shot("wx-switch1"); c.onNode(hasClickLabel("동네 바꾸기")).performClick(); c.waitForIdle(); c.onNodeWithText("최근에 본 동네").assertExists(); c.onAllNodes(hasSetTextAction()).onLast().performTextInput("덕천2동"); c.waitForIdle()
        c.onNodeWithText("부산 북구 덕천2동").performScrollTo().performClick(); wait { w.spot?.name == "북구 덕천2동" && w.forecast.hours.isNotEmpty() }; baked(); assertEquals("geumbit", runBlocking { w.scene() }!!.key); shot("wx-switch2")
        c.onNode(hasClickLabel("동네 바꾸기")).performClick(); c.waitForIdle(); shot("wx-switch3"); assertEquals(listOf("부산 북구 덕천2동", "경남 양산시 물금읍"), w.recent.map { it.full }); c.onNodeWithText("경남 양산시 물금읍").performClick(); wait { w.spot?.name == "양산시 물금읍" }; assertEquals("g_hwangsan", runBlocking { w.scene() }!!.key) }
    @Test fun `있는 곳을 따라 그림이 바뀐다`() { val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.location.LocationManager::class.java)); org.robolectric.Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION); m.setProviderEnabled("network", true)
        fun put(lat: Double, lon: Double, ago: Int = 0) = m.setLastKnownLocation("network", android.location.Location("network").apply { latitude = lat; longitude = lon; time = System.currentTimeMillis() - ago * 60_000L; elapsedRealtimeNanos = 1 })
        val w = at("물금읍"); put(35.2103, 129.0357); w.here(); wait { w.spot?.here == true && w.doing.isEmpty() }; assertEquals("부산 북구", w.spot!!.name); assertEquals("mandeok", runBlocking { w.scene() }!!.key); wait { w.forecast.hours.isNotEmpty() }; Thread.sleep(200); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        // 5분이 지나면 다시 보고, 가까이 다녀도 그림이 바뀐다
        put(35.2466, 129.0335); w.refresh(); Thread.sleep(200); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); assertEquals("mandeok", runBlocking { w.scene() }!!.key); clock = clock.plusMinutes(6); wait { w.refresh(); w.spot!!.lat > 35.24 }; assertEquals("arboretum", runBlocking { w.scene() }!!.key) }
    @Test fun `출근하며 동네가 바뀌어도 날씨가 사라지지 않는다`() { val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.location.LocationManager::class.java)); org.robolectric.Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION); m.setProviderEnabled("network", true)
        fun put(lat: Double, lon: Double) = m.setLastKnownLocation("network", android.location.Location("network").apply { latitude = lat; longitude = lon; time = System.currentTimeMillis(); elapsedRealtimeNanos = 1 })
        fun rest() { Thread.sleep(300); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        fun temp(w: Weather) = w.now(clock, kr.itda.core.WorkBook(), false)?.temp
        val f = Fake(); val w = ready(f); put(35.2103, 129.0357); w.here(); wait { w.spot?.here == true && w.measured != null && w.forecast.hours.isNotEmpty() && w.farDays.isNotEmpty() }; rest(); assertNotNull(temp(w))
        // 기상청에 닿지 않는 동안에도 보이고, 닿으면 새것으로 모두 바뀐다
        f.off = true; put(35.3380, 129.0260); clock = clock.plusMinutes(20); wait { w.refresh(); w.spot!!.name == "경남 양산시" }; rest(); assertNotNull("새것이 오기 전에도 보인다", temp(w))
        // 그대로 앱이 꺼졌다 켜져도 보인다
        val x = make(f); x.refresh(); wait { x.forecast.hours.isNotEmpty() }; assertNotNull(temp(x)); rest(); f.off = false; f.kind = "heat"; clock = clock.plusMinutes(11); wait { x.refresh(); x.forecast.hours.any { it.temp!! > 20 } }; assertTrue("옛 동네의 예보와 섞이지 않는다", x.forecast.hours.all { it.temp!! > 20 })
        // 먼 곳으로 갔으면 비우고 새로 받는다
        f.off = true; put(37.5700, 126.9800); clock = clock.plusMinutes(20); wait { x.refresh(); x.spot!!.name.startsWith("서울") }; assertNull(temp(x)) }

    @Test fun `풍경은 큰 날짜의 오른쪽 어디를 눌러도 날씨가 뜬다`() { val s = open(at("해운대구")); baked(); val d = c.activity.resources.displayMetrics.density
        val wide = (c.activity.resources.displayMetrics.widthPixels / d).toInt(); for ((x, y) in listOf(wide - 12 to 75, wide - 150 to 90, wide - 60 to 85, 110 to 72)) { s.sheet = null; baked(); c.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(x * d, y * d)) }; c.waitForIdle(); assertEquals("$x,$y", Sheet.Weather, s.sheet) }
        s.sheet = null; baked(); c.onNode(hasClickLabel("근무 적기")).performClick(); c.waitForIdle(); assertTrue(s.sheet is Sheet.Work) }
    @Test fun `정확한 자리로 명소를 고르고 남기지 않는다`() { val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.location.LocationManager::class.java)); org.robolectric.Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION); m.setProviderEnabled("network", true); m.setProviderEnabled("gps", true)
        fun put(by: String, lat: Double, lon: Double, wide: Float) = m.setLastKnownLocation(by, android.location.Location(by).apply { latitude = lat; longitude = lon; time = System.currentTimeMillis(); accuracy = wide; elapsedRealtimeNanos = 1 })
        // 넓게 잰 자리보다 좁게 잰 자리를 쓴다
        val w = at("물금읍"); put("network", 35.2466, 129.0335, 1800f); put("gps", 35.21234, 129.03456, 20f); w.here(); wait { w.spot?.here == true && w.doing.isEmpty() }; assertEquals("mandeok", runBlocking { w.scene() }!!.key); assertEquals(35.21234 to 129.03456, w.exact); assertEquals(35.21, w.spot!!.lat, 1e-9)
        val kept = c.activity.getSharedPreferences("weather", 0).all.values.joinToString(); assertFalse(kept, "35.212" in kept); w.pick(w.places("덕천2동").first()); assertNull(w.exact) }
    @Test fun `풍경의 이름표가 와 있는 곳과 지나가는 곳을 나눈다`() { sights(); val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.location.LocationManager::class.java)); org.robolectric.Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION); m.setProviderEnabled("gps", true)
        fun put(lat: Double, lon: Double) = m.setLastKnownLocation("gps", android.location.Location("gps").apply { latitude = lat; longitude = lon; time = System.currentTimeMillis(); accuracy = 20f; elapsedRealtimeNanos = 1 })
        val w = at("부산 수영구"); val s = open(w); baked(); c.onNode(androidx.compose.ui.test.hasText("수영구 명소", substring = true)).assertExists(); shot("tag-area")
        val x = w.scenes.first { it.key == "haeundae" }; put(x.lat!!, x.lon!!); c.runOnIdle { w.here() }; wait { w.exact != null && w.doing.isEmpty() }; baked(); assertEquals("마린시티", x.label(w.exact).toString()); c.onNode(androidx.compose.ui.test.hasText("구 명소", substring = true)).assertDoesNotExist(); shot("tag-at")
        put(x.lat!! + .008, x.lon!!); c.runOnIdle { w.here() }; wait { w.exact?.first == x.lat!! + .008 && w.doing.isEmpty() }; baked(); shot("tag-near"); c.runOnIdle { s.set(s.prefs.copy(hung = "haeundae")) }; baked(); c.onNode(androidx.compose.ui.test.hasText("m", substring = true) and androidx.compose.ui.test.hasText("마린시티")).assertDoesNotExist(); shot("tag-hung") }
    /** 공용 그림을 흉내 낸다: 있는 그림을 z_ 이름으로 둔다. 젖은 그림은 푸르게, 눈 그림은 희게 */
    private fun commons() { val d = kr.itda.data.Scenery.dir(c.activity); fun tint(n: String, to: String, k: Float, r: Float, g: Float, b: Float) { val x = android.graphics.BitmapFactory.decodeFile(File(PICS, "$n.webp").path); val o = android.graphics.Bitmap.createBitmap(x.width, x.height, android.graphics.Bitmap.Config.ARGB_8888); android.graphics.Canvas(o).drawBitmap(x, 0f, 0f, android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(k, 0f, 0f, 0f, r, 0f, k, 0f, 0f, g, 0f, 0f, k, 0f, b, 0f, 0f, 0f, 1f, 0f)) }); File(d, to).outputStream().use { o.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        val l = mapOf("z_city1" to "cityhall", "z_river1" to "c_yedang", "z_mount1" to "c_magok", "z_field1" to "cityhall", "z_sea1" to "c_daecheon"); for ((k, n) in l) for (e in listOf("", "_m", "_n", "_l")) File(PICS, "$n$e.webp").copyTo(File(d, "$k$e.webp"), true)
        tint("cityhall", "z_city1_r.webp", .55f, 0f, 20f, 60f); tint("cityhall", "z_city1_s.webp", .5f, 120f, 120f, 128f)
        File(d, "common.index.txt").writeText("!공용|판 1\n" + l.keys.joinToString("\n") { "$it|공용|.66|0||||" }); File(d, "common.where.txt").writeText("!"); kr.itda.data.Scenery.fresh() }
    @Test fun `지나가는 곳은 땅 모양에 맞는 공용 그림이다`() { sights(); commons(); val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.location.LocationManager::class.java)); org.robolectric.Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION); m.setProviderEnabled("gps", true)
        fun put(lat: Double, lon: Double) = m.setLastKnownLocation("gps", android.location.Location("gps").apply { latitude = lat; longitude = lon; time = System.currentTimeMillis(); accuracy = 20f; elapsedRealtimeNanos = 1 })
        val w = at("부산 수영구"); assertEquals("시군구만 고르면 그곳의 명소", "부산 수영구", runBlocking { w.scene() }!!.area); assertFalse(runBlocking { w.scene() }!!.key.startsWith("z_"))
        fun go(lat: Double, lon: Double, wear: kr.itda.core.Wear? = null): Scene { put(lat, lon); c.runOnIdle { w.here() }; wait { w.exact == lat to lon && w.doing.isEmpty() }; return runBlocking { w.scene(wear) }!! }
        for ((k, x) in listOf("z_mount1" to go(35.285, 129.045), "z_river1" to go(35.37, 128.93), "z_field1" to go(35.80, 126.80))) assertEquals(k, x.key)
        val x = w.scenes.first { it.key == "haeundae" }; assertEquals("haeundae", go(x.lat!!, x.lon!!).key); val city = go(35.338, 129.026); assertEquals("z_city1", city.key); assertTrue(city.area, city.area.startsWith("경남 양산시"))
        val s = open(w); baked(); c.onNodeWithText("양산시").assertExists(); shot("cm-city"); c.onNode(hasClickLabel("풍경첩 열기")).performClick(); baked(); assertEquals(Sheet.Album(open = null), s.sheet) }
    @Test fun `비와 눈이 오면 공용 그림이 옷을 입는다`() { sights(); commons(); for (k in listOf("rain", "snow")) { val w = at("양산시 물금읍", k); clock = today.atTime(9, 41); assertEquals(if (k == "rain") kr.itda.core.Wear.WET else kr.itda.core.Wear.SNOWY, w.now(clock, WorkBook(), false)!!.wear); if (k == "rain") { val s = open(w); baked(); shot("cm-rain"); clock = today.atTime(20, 30); c.runOnIdle { s.tick(clock) }; baked(); shot("cm-rain-night") }; wears(w, k) } }
    private fun wears(w: Weather, k: String) { val n = w.now(clock, WorkBook(), false)!!; val sc = runBlocking { w.scene(n.wear) }!!; val b = runBlocking { kr.itda.ui.home.bake(c.activity, sc, kr.itda.core.heavens(today.atTime(11, 0), 35.3, 129.0), kr.itda.ui.home.veil(n), 1200, 400, 1f, false, wear = n.wear) }!!; File("build/outputs/roborazzi/cm-$k-bake.png").outputStream().use { b.base.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    @Test fun `열면 바로 다시 받고 1분 안에는 다시 묻지 않는다`() { val f = Fake(); val w = ready(f); val s = open(w); fun rest() { Thread.sleep(200); c.waitForIdle() }; rest(); val n = f.asked.size
        s.sheet = Sheet.Weather; rest(); assertEquals("방금 받았으면 묻지 않는다", n, f.asked.size); c.onNodeWithText("방금 확인").assertExists(); shot("wx-fresh"); s.sheet = null; rest()
        clock = clock.plusMinutes(3); c.runOnIdle { s.tick(clock) }; rest(); assertEquals(n, f.asked.size); s.sheet = Sheet.Weather; wait { f.asked.size == n + 1 }; rest(); assertEquals(n + 1, f.asked.size); c.onNodeWithText("방금 확인").performClick(); rest(); assertEquals(n + 1, f.asked.size)
        clock = clock.plusMinutes(2); c.runOnIdle { s.tick(clock) }; rest(); c.onNodeWithText("2분 전 확인").performClick(); wait { f.asked.size == n + 2 }; rest(); c.onNodeWithText("방금 확인").assertExists() }
    @Test fun `움직이는 동안에는 1분마다 자리를 본다`() { val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.location.LocationManager::class.java)); org.robolectric.Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION); m.setProviderEnabled("gps", true)
        fun put(lat: Double) = m.setLastKnownLocation("gps", android.location.Location("gps").apply { latitude = lat; longitude = 129.06; time = System.currentTimeMillis(); accuracy = 20f; elapsedRealtimeNanos = 1 })
        fun later(n: Long) { clock = clock.plusMinutes(n) }; fun tick(w: Weather) { c.runOnIdle { w.refresh() }; Thread.sleep(200); c.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        val w = at("부산 중구"); put(35.16); c.runOnIdle { w.here() }; wait { w.exact?.first == 35.16 && w.doing.isEmpty() }; tick(w); later(6); tick(w); put(35.17); later(1); tick(w); assertEquals("가만히 있으면 5분마다", 35.16, w.exact!!.first, 1e-9)
        c.runOnIdle { w.look() }; wait { w.exact!!.first == 35.17 }; put(35.18); later(1); tick(w); assertEquals("움직이면 1분마다", 35.18, w.exact!!.first, 1e-9) }
    @Test fun `부산의 풍경`() { clock = today.atTime(19, 30); val w = at("만덕"); val s = open(w); baked(); shot("wx-sc-mandeok"); for ((g, k) in listOf("부산 영도구" to "harborbridge", "부산 북구" to "geumbit")) { w.pick(w.places(g).first()); wait { w.forecast.hours.isNotEmpty() && runBlocking { w.scene() }?.key == k }; baked(); shot("wx-sc-$k") }; w.pick(w.places("부산 중구").first()); wait { w.forecast.hours.isNotEmpty() }; clock = today.atTime(11, 0); c.runOnIdle { s.tick(clock) }; baked(); shot("wx-sc-jagalchi"); w.pick(w.places("부산 남구").first()); baked(); shot("wx-sc-igidae") }
    private fun sights() = kr.itda.data.Sights(c.activity.applicationContext) { put, gone -> rows.removeAll { r -> r.id in gone || put.any { it.id == r.id } }; rows += put }.also { it.show(emptyList()); v = it }
    private fun photo(): android.graphics.Bitmap = android.graphics.Bitmap.createBitmap(900, 1200, android.graphics.Bitmap.Config.ARGB_8888).also { b -> val g = android.graphics.Canvas(b); g.drawColor(0xFF6FB2EE.toInt()); g.drawRect(0f, 640f, 900f, 1200f, android.graphics.Paint().apply { color = 0xFF3E7A3A.toInt() }); g.drawRect(560f, 420f, 760f, 700f, android.graphics.Paint().apply { color = 0xFFB0562E.toInt() }) }
    private fun back() { c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; baked() }
    private fun more() { c.onAllNodesWithText("더 보기").onLast().performScrollTo().performClick(); c.waitForIdle() }
    @Test fun `풍경첩에서 가본 곳을 적고 Home에 건다`() { val x = sights(); val s = open(at("해운대구")); s.sheet = Sheet.Weather; baked(); c.onAllNodes(androidx.compose.ui.test.hasText("풍경첩", substring = true) and !androidx.compose.ui.test.hasText("여행·풍경첩", substring = true)).assertCountEquals(0); shot("al-row"); s.sheet = null; baked(); shot("al-tag"); c.onNode(hasClickLabel("풍경첩 열기")).performClick(); baked(); assertEquals(Sheet.Album(open = "haeundae"), s.sheet); shot("al-tag2"); back(); shot("al-book")
        c.onNodeWithText("모두 67").assertExists(); c.onNodeWithText("광안대교").performScrollTo().performClick(); baked(); shot("al-one"); c.onNodeWithText("아직 안 가봤어요").assertExists(); c.onNodeWithText("밤").performClick(); baked(); shot("al-night")
        c.onNodeWithText("가본 곳").performClick(); c.waitForIdle(); assertTrue(rows.single().been); c.onNodeWithText("날짜는 적지 않았어요").assertExists(); for (n in listOf("다녀온 날 적기", "다녀온 날 더 적기")) { c.onNodeWithText(n).performScrollTo().performClick(); c.waitForIdle(); c.onNodeWithContentDescription(if ("더" in n) "12월 3일" else "12월 5일", substring = true).performScrollTo().performClick(); c.waitForIdle() }; c.onNodeWithText("2026년 12월 5일 토").assertExists(); c.onNodeWithText("2026년 12월 3일 목").assertExists(); assertEquals(listOf(3, 5), x.visits("gwangan").map { it.date.dayOfMonth }); shot("al-days"); c.onNodeWithContentDescription("12월 3일 빼기").performScrollTo().performClick(); c.waitForIdle(); assertEquals(1, x.visits("gwangan").size)
        c.onNodeWithContentDescription("한 줄 메모", substring = true).performScrollTo().performTextInput("주차는 뒤쪽이 편함"); c.onNodeWithText("내 명소").performScrollTo().performClick(); c.waitForIdle(); assertTrue(rows.single().kept); more(); shot("al-more"); c.onNodeWithText("Home에 걸어 두기").performScrollTo().performClick(); baked(); assertEquals("gwangan", s.prefs.hung); shot("al-hung")
        c.onNodeWithText("지도 앱으로 열기").performScrollTo().performClick(); org.robolectric.Shadows.shadowOf(c.activity.application).nextStartedActivity.let { i -> assertEquals("geo", i.data!!.scheme); assertTrue(i.dataString!!, "q=35." in i.dataString!!) }; back(); assertEquals("주차는 뒤쪽이 편함", rows.single().memo); c.onAllNodesWithText("가본 곳 1").onLast().assertExists(); shot("al-book2")
        // 시도와 시군구를 고른다
        c.onNodeWithText("부산").performScrollTo().performClick(); baked(); shot("al-zone"); c.onNodeWithContentDescription("광주 14곳 가운데 0곳 가봄").assertExists(); c.onNodeWithContentDescription("전남 76곳 가운데 0곳 가봄").performScrollTo().performClick(); baked(); c.onNodeWithText("모두 76").assertExists(); shot("al-jeonnam"); c.onNodeWithText("전남").performScrollTo().performClick(); baked(); c.onNodeWithText("전남광주통합특별시로 묶기").performScrollTo().performClick(); c.waitForIdle(); assertTrue(s.prefs.joined); c.onNodeWithContentDescription("전남광주 90곳 가운데 0곳 가봄").performScrollTo(); shot("al-joined"); back(); c.onNodeWithText("모두 90").assertExists()
        c.onNodeWithText("전남광주").performScrollTo().performClick(); baked(); c.onNodeWithText("지금 있는 곳").assertExists(); c.onNodeWithContentDescription("부산 67곳 가운데 1곳 가봄").performScrollTo().performClick(); baked(); c.onNodeWithText("모든 구·군").performScrollTo().performClick(); baked(); shot("al-town"); c.onNodeWithContentDescription("해운대구", substring = true).performScrollTo().performClick(); baked(); shot("al-town2"); c.onNodeWithText("모두 11").assertExists()
        // 이름으로 찾는다
        c.onNodeWithText("부산").performScrollTo().performClick(); baked(); c.onNodeWithContentDescription("명소나 지역 찾기").performTextInput("성산"); baked(); shot("al-find"); c.onNodeWithText("성산일출봉").performClick(); baked(); c.onNodeWithText("제주 서귀포시", substring = true).assertExists(); back(); c.onNodeWithText("모두 24").assertExists(); c.onNodeWithText("제주").performScrollTo().performClick(); baked(); c.onNodeWithText("내 명소").performClick(); baked(); c.onAllNodesWithText("광안대교").onLast().assertIsDisplayed(); shot("al-mine"); c.runOnIdle { s.set(s.prefs.copy(joined = false)) }
        back(); assertNull(s.sheet); baked(); shot("al-home"); assertEquals("haeundae", runBlocking { v; at("해운대구").scene() }!!.key) }
    @Test fun `추가에서 명소를 담고 묶음을 본다`() { val x = sights(); val s = open(at("해운대구")); s.sheet = Sheet.Album(); baked(); c.onNode(hasClickLabel("추가")).performClick(); baked(); shot("al-add"); c.onNodeWithText("잇다 풍경 11 대전 세종").assertExists(); c.onNodeWithText("풍경 넣기").assertExists(); c.onNodeWithText("있는 명소 담기").performClick(); baked(); c.onAllNodes(hasClickLabel("내 명소에 담기")).onFirst().performClick(); c.waitForIdle(); shot("al-keep"); assertTrue(rows.single().kept); assertNull(rows.single().file); assertEquals(1, x.all.count(x::own)); back(); back(); c.onNodeWithText("풍경첩").assertExists() }
    @Test fun `그림을 빼고 되돌리고 처음으로 돌린다`() { val x = sights(); val s = open(at("해운대구")); val o = x.all.first { it.key == "haeundae" }; val (f, line) = x.store(photo(), .5f); val (g, _) = x.store(photo(), .2f); c.runOnIdle { x.addPic(o, f, line); x.addPic(o, g, line) }; val n = x.looks(o).size; assertTrue(n >= 3); s.sheet = Sheet.Album(open = "haeundae"); baked(); shot("al-pics"); c.onNodeWithText("빼기").performScrollTo().performClick(); baked(); assertEquals(n - 1, x.looks(o).size); assertFalse(x.looks(o).any { it.key == "haeundae" })
        c.onNodeWithText("그림 정리").performClick(); baked(); c.onNodeWithText("뺀 그림 1").assertExists(); repeat(n - 1) { c.onNodeWithContentDescription("해운대", substring = true).let { }; c.onAllNodesWithContentDescription("그림 ${it + 1}", substring = true).onFirst().performScrollTo().performClick() }; c.waitForIdle(); shot("al-tidy"); c.onNodeWithText("${n - 1}장 빼기").performScrollTo().performClick(); c.waitForIdle(); c.onNodeWithText("한 장은 남겨야 해요").assertExists(); assertEquals(n - 1, x.looks(o).size)
        c.onAllNodesWithText("되돌리기").let { l -> l[0].performScrollTo(); l[0] }.performClick(); baked(); assertEquals(n, x.looks(o).size); c.onNodeWithText("처음 그림으로").performScrollTo().performClick(); baked(); assertEquals(n - 2, x.looks(o).size); c.onNodeWithText("처음 그림으로").assertDoesNotExist(); c.runOnIdle { s.notice!!.undo!!() }; assertEquals(n, x.looks(o).size) }
    @Test fun `가까운 순서와 이 근처`() { val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.location.LocationManager::class.java)); org.robolectric.Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION); m.setProviderEnabled("gps", true); val x = sights(); val h = x.all.first { it.key == "gwangan" }
        m.setLastKnownLocation("gps", android.location.Location("gps").apply { latitude = h.lat!!; longitude = h.lon!!; time = System.currentTimeMillis(); accuracy = 20f; elapsedRealtimeNanos = 1 }); val s = open(at("해운대구")); s.sheet = Sheet.Album(); baked(); c.onNodeWithText("가까운 순서").performScrollTo().performClick(); wait { x.me != null }; baked(); shot("al-near"); c.onAllNodesWithText("m · ", substring = true).onFirst().assertExists(); c.onNodeWithText("부산").performScrollTo().performClick(); baked(); c.onNodeWithText("이 근처 명소").performClick(); baked(); shot("al-around"); c.onNodeWithText("이 근처").assertExists(); assertTrue("잰 자리는 적지 않는다", rows.isEmpty()) }
    @Test fun `내 명소를 넣고 고치고 지운다`() { val x = sights(); val s = open(at("해운대구")); s.sheet = Sheet.Album(); baked(); c.onNode(hasClickLabel("추가")).performClick(); c.waitForIdle(); c.onNodeWithText("내 명소 새로 만들기").performClick(); c.waitForIdle(); shot("al-form"); c.onNodeWithText("GPT 부탁말 복사").performClick(); c.waitForIdle(); assertEquals(kr.itda.ui.home.ASK_GPT, c.activity.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text)
        c.onNodeWithText("풍경첩에 넣기").performScrollTo().performClick(); c.waitForIdle(); c.onNodeWithText("그림이나 사진을 먼저 골라 주세요").assertExists(); assertTrue(rows.isEmpty())
        // 사진 고르는 창은 시험에서 열 수 없다. 고른 다음은 저장부터 본다
        val (f, line) = x.store(photo(), .5f); assertTrue(line!! in .5..<.7); val file = java.io.File(kr.itda.data.sightDir(c.activity), f); assertTrue(file.exists()); c.runOnIdle { x.set(kr.itda.data.SightRow("own", true, name = "좋아하는 산책길", area = "부산 북구", lat = 35.2, lon = 129.0, near = true, file = f, line = line)); s.sheet = Sheet.Album(open = "own") }; baked(); shot("al-own"); c.onNodeWithText("밤").performClick(); baked(); shot("al-own-night")
        assertEquals("own", x.nearby.single().key); more(); c.onNodeWithText("고치기").performScrollTo().performClick(); c.waitForIdle(); c.onNodeWithContentDescription("예: 좋아하는 산책길").performTextClearance(); c.onNodeWithContentDescription("예: 좋아하는 산책길").performTextInput("저녁 산책길"); shot("al-edit"); c.onNodeWithText("고친 대로 두기").performScrollTo().performClick(); wait { rows.single().name == "저녁 산책길" }; baked(); assertEquals(f, rows.single().file)
        // 그림을 더 넣고 밤 그림을 붙인다. 이름으로 자리를 찾고 둘레를 좁힌다
        val (g, _) = x.store(photo(), .2f); val (n, _) = x.store(photo(), .9f); c.runOnIdle { x.set(rows.single().shelved(listOf(kr.itda.data.Shelf(f, line, n), kr.itda.data.Shelf(g, line))).copy(face = g)) }; baked(); shot("al-own-more"); assertEquals(2, x.looks(x.mine.single()).size); assertEquals(g, x.front(x.mine.single()).file)
        if (c.onAllNodesWithText("접기").fetchSemanticsNodes().isEmpty()) more(); c.onNodeWithText("고치기").performScrollTo().performClick(); c.waitForIdle(); c.onNodeWithText("자리 찾기").performScrollTo().performClick(); c.waitForIdle(); assertTrue(asked.isEmpty()); c.onNodeWithText("이 이름으로 찾기").performScrollTo().performClick(); wait { c.onAllNodesWithText("다대포 해변공원").fetchSemanticsNodes().isNotEmpty() }; assertEquals(1, asked.size); c.onNodeWithText("다대포 해변공원").performScrollTo(); shot("al-seek")
        c.onNodeWithText("다대포 해변공원").performClick(); wait { c.onAllNodesWithText("부산 사하구").fetchSemanticsNodes().isNotEmpty() }; c.onNodeWithText("300m").performScrollTo().performClick(); c.onNodeWithText("밤 그림").performScrollTo().performClick(); c.waitForIdle(); shot("al-edit-night"); c.onNodeWithText("밤 그림 빼기").performScrollTo().performClick(); c.onNodeWithText("고친 대로 두기").performScrollTo().performClick(); wait { rows.single().round == .3 }; baked()
        assertEquals(listOf(f, g), rows.single().pictures()); assertEquals(g, rows.single().face); assertEquals("부산 사하구", rows.single().area); val own = x.mine.single(); assertEquals(.3, own.close, 1e-9); assertEquals("own", x.nearby.near("부산 사하구", 35.0477, 128.9652)?.key); assertNull(listOf<Scene>().near("부산 사하구", 35.06, 128.9652, mine = x.nearby))
        if (c.onAllNodesWithText("접기").fetchSemanticsNodes().isEmpty()) more(); c.onNodeWithText("내 명소에서 지우기").performScrollTo().performClick(); c.waitForIdle(); assertTrue(rows.isEmpty()); c.runOnIdle { s.notice!!.undo!!() }; assertEquals("저녁 산책길", rows.single().name)
        kr.itda.data.sweepSights(c.activity, rows, System.currentTimeMillis() + 200_000_000); assertTrue(file.exists()); kr.itda.data.sweepSights(c.activity, emptyList(), System.currentTimeMillis() + 200_000_000); assertFalse(file.exists()); assertNull(x.scene("own")) }
    @Test fun `하늘이 없는 사진은 통째로 물들인다`() { val b = android.graphics.Bitmap.createBitmap(600, 200, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF6A4B32.toInt()) }; assertNull(kr.itda.data.landOf(b).second) }
    @Test fun `명소에 오면 한 번만 묻는다`() { val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.location.LocationManager::class.java)); org.robolectric.Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION); m.setProviderEnabled("gps", true)
        fun put(lat: Double, lon: Double) = m.setLastKnownLocation("gps", android.location.Location("gps").apply { latitude = lat; longitude = lon; time = System.currentTimeMillis(); accuracy = 20f; elapsedRealtimeNanos = 1 })
        val x = sights(); val all = x.all; fun of(k: String) = all.first { it.key == k }.let { it.lat!! to it.lon!! }
        val w = at("물금읍"); of("huinnyeoul").let { put(it.first, it.second) }; w.here(); wait { w.spot?.here == true && w.doing.isEmpty() }; wait { w.forecast.hours.isNotEmpty() }; val s = open(w); baked(); shot("al-ask")
        c.onNodeWithText("흰여울문화마을에 왔어요").assertExists(); c.onNodeWithText("넣기").performClick(); c.waitForIdle(); assertEquals(today.toEpochDay(), rows.single().day); shot("al-added"); c.onNodeWithText("되돌리기").performClick(); c.waitForIdle(); assertFalse(rows.single().been); c.onNodeWithText("왔어요", substring = true).assertDoesNotExist()
        of("beomeosa").let { put(it.first, it.second) }; w.here(); wait { w.doing.isEmpty() && w.exact == of("beomeosa") }; baked(); c.onNodeWithText("범어사에 왔어요").assertExists(); c.onNodeWithText("안 넣기").performClick(); c.waitForIdle(); c.onNodeWithText("왔어요", substring = true).assertDoesNotExist(); assertTrue(x["beomeosa"].asked); assertFalse(x["beomeosa"].been) }
    @Test fun `묻지 않기를 켜면 카드가 없고 세지 않는다`() { val m = org.robolectric.Shadows.shadowOf(c.activity.getSystemService(android.location.LocationManager::class.java)); org.robolectric.Shadows.shadowOf(c.activity.application).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION); m.setProviderEnabled("gps", true)
        val x = sights(); val g = x.all.first { it.key == "beomeosa" }; m.setLastKnownLocation("gps", android.location.Location("gps").apply { latitude = g.lat!!; longitude = g.lon!!; time = System.currentTimeMillis(); accuracy = 20f; elapsedRealtimeNanos = 1 })
        val w = at("물금읍"); w.here(); wait { w.spot?.here == true && w.doing.isEmpty() }; wait { w.forecast.hours.isNotEmpty() }; val s = open(w); baked(); c.onNodeWithText("범어사에 왔어요").assertExists()
        s.sheet = Sheet.Album(open = "beomeosa"); baked(); more(); c.onNodeWithText("여기는 묻지 않기").performScrollTo().performClick(); c.waitForIdle(); assertTrue(rows.single().quiet); c.onNodeWithText("아직 안 가봤어요").assertDoesNotExist(); shot("al-quiet"); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; c.waitForIdle(); c.onNodeWithText("모두 66").assertExists(); shot("al-quiet2")
        s.sheet = null; baked(); c.onNodeWithText("왔어요", substring = true).assertDoesNotExist(); s.sheet = Sheet.Weather; baked(); c.onAllNodesWithText("0%").onLast().performScrollTo(); c.waitForIdle(); shot("wx-zero") }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-240dpi") fun `태블릿의 풍경첩`() { sights(); val s = open(at("해운대구")); s.sheet = Sheet.Album(); baked(); shot("al-tab") }
    private fun hasClickLabel(l: String) = androidx.compose.ui.test.SemanticsMatcher(l) { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == l }
    @Test fun `어두운 화면의 풍경`() { open(at("해운대구"), true); baked(); shot("wx-sc-dark") }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-240dpi") fun `태블릿의 풍경`() { val s = open(at("해운대구", "rain")); baked(); shot("wx-sc-tab"); s.sheet = Sheet.Weather; baked(); shot("wx-sc-tab2") }
    private fun yangsan(f: Fake): Weather { val w = make(f); w.start("key1"); wait { w.on }; w.pick(w.places("물금읍").single()); wait { w.forecast.hours.isNotEmpty() && f.asked.any { "wrn_now" in it } && (w.farDays.isNotEmpty() || w.wanting.size > 1) }; return w }
    /** 태블릿의 Home: 풍경은 오른쪽 칸의 카드이고 날짜 옆에는 날씨가 없다 */
    private fun card(n: String, area: String = "양산시", kind: String = "sun") { val s = open(at(area, kind)); baked(); shot(n); fun x(t: String) = c.onNodeWithText(t).fetchSemanticsNode().boundsInRoot
        val scene = c.onNodeWithContentDescription("날씨 풍경").fetchSemanticsNode().boundsInRoot
        assertTrue(scene.left > c.onNodeWithContentDescription("메모 적기").fetchSemanticsNode().boundsInRoot.right); assertTrue(scene.bottom < x("이어 하기").top); val was = x("이어 하기").top; s.select(today.plusDays(1)); baked(); assertEquals("다른 날을 골라도 제자리다", was, x("이어 하기").top, 1f)
        c.onNodeWithContentDescription("날씨 풍경").performClick(); c.waitForIdle(); assertEquals(Sheet.Weather, s.sheet) }
    @Test @Config(qualifiers = "ko-rKR-w640dp-h1024dp-port-400dpi") fun `작은 태블릿을 세운 Home의 날씨 카드`() { clock = today.atTime(20, 10); card("wx-card-y700") }
    @Test @Config(qualifiers = "ko-rKR-w1024dp-h640dp-land-400dpi") fun `작은 태블릿을 눕힌 Home의 날씨 카드`() = card("wx-card-y700-land")
    @Test @Config(qualifiers = "ko-rKR-w1480dp-h924dp-land-320dpi") fun `큰 태블릿을 눕힌 Home의 날씨 카드`() = card("wx-card-ultra", "해운대구", "rain")
    @Test @Config(qualifiers = "ko-rKR-w924dp-h1480dp-port-320dpi") fun `큰 태블릿을 세운 Home의 날씨 카드`() { clock = today.atTime(16, 55); card("wx-card-ultra-port", "해운대구") }

    @Test fun `특보와 열흘 예보`() { val f = Fake(); f.warn = listOf("한파" to "경보", "건조" to "주의", "강풍" to "예비"); val w = yangsan(f); val s = open(w); shot("wx-warn"); c.onNodeWithText("한파경보, 건조주의보").performClick(); c.waitForIdle(); shot("wx-warn2"); c.onNodeWithText("강풍 예비특보").assertExists(); c.onNodeWithText("열흘").performScrollTo(); c.onNodeWithText("70%").performScrollTo(); shot("wx-ten")
        assertTrue(f.asked.any { "getMidTa" in it && "regId=11H20201" in it && "tmFc=202612220600" in it }); assertTrue(f.asked.any { "getMidLandFcst" in it && "regId=11H20000" in it }); assertTrue(w.wanting.isEmpty()) }
    @Test fun `덤을 신청하지 않아도 날씨는 나온다`() { val f = Fake(); f.no = 401; f.block = "Mid"; val w = make(f); w.start("key1"); wait { w.on }; w.pick(w.places("물금읍").single()); wait { w.wanting.isNotEmpty() }; assertEquals(listOf(Weather.FAR_HEAT), w.wanting); assertNull(w.trouble); assertTrue(w.forecast.hours.isNotEmpty())
        val s = open(w); s.sheet = Sheet.WeatherSet; c.waitForIdle(); shot("wx-want"); c.onNodeWithText("신청하면 더 나와요").assertExists(); f.no = null; w.again(); wait { w.farDays.isNotEmpty() }; assertTrue(w.wanting.isEmpty()) }
    @Test fun `초단기예보만 막히면 나머지는 보인다`() { val f = Fake(); f.no = 403; f.block = "UltraSrt"; val w = make(f); w.start("key1"); wait { w.on }; assertTrue(w.trouble!!.startsWith("'초단기예보 조회' 활용신청이 아직이에요."))
        w.pick(w.places("물금읍").single()); wait { w.forecast.hours.isNotEmpty() }; c.waitForIdle(); assertTrue(w.trouble!!.endsWith("나머지 예보는 보여요.")); val n = f.asked.count { "UltraSrt" in it }; clock = clock.plusMinutes(5); w.refresh(); Thread.sleep(200); wait { true }; assertEquals(n, f.asked.count { "UltraSrt" in it }); assertNotNull(w.trouble)
        f.no = null; w.again(); wait { w.trouble == null && f.asked.count { "UltraSrt" in it } > n } }
}
