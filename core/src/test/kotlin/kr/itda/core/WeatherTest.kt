package kr.itda.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime

class WeatherTest {
    private val day = LocalDate.of(2026, 12, 22); private val book = WorkBook(listOf(threeTwo(LocalDate.of(2026, 12, 22))))
    private fun hours(from: LocalDate = day, n: Int = 72, f: (Hourly) -> Hourly = { it }) = Forecast((0 until n).map { f(Hourly(from.atStartOfDay().plusHours(it.toLong()), 5.0)) })
    private fun at(h: Int, m: Int = 0, d: LocalDate = day, fc: Forecast = hours(d), got: Measured? = null, b: WorkBook = book, off: Boolean = false, last: Double? = null) = WeatherNow(d.atTime(h, m), 35.1, 129.03, fc, got, b, off, last)
    private fun got(h: Int, m: Int = 0, temp: Double = 5.0, d: LocalDate = day) = Measured(d.atTime(h, m), 159, temp, 0.0, 0.0)
    private fun Said.t() = text; private fun WeatherNow.said() = line.joinToString("") { it.t() }

    @Test fun `풍경은 비가 오면 젖고 눈이 쌓이면 덮인다`() { assertNull(at(12).wear); assertEquals(Wear.WET, at(12, fc = hours { it.copy(fall = 1, rain = 2.0) }).wear); assertEquals(Wear.SNOWY, at(12, fc = hours { it.copy(temp = -1.0, fall = 3, snow = 1.0) }).wear)
        // 저녁에 온다는 예보만으로는 입지 않고, 그친 뒤에도 쌓인 날은 덮여 있다
        assertNull(at(9, fc = hours { if (it.at.hour > 17) it.copy(fall = 1, rain = 2.0) else it }).wear); val snow = hours { if (it.at.hour in 5..10) it.copy(temp = -1.0, fall = 3, snow = 0.5) else it.copy(temp = if (it.at.hour < 14) 0.0 else 6.0) }; assertEquals(Wear.SNOWY, at(13, fc = snow).wear); assertNull(at(16, fc = snow).wear)
        assertNull(at(13, fc = hours { if (it.at.hour == 10) it.copy(temp = 0.0, fall = 3, snow = .3) else it.copy(temp = 0.0) }).wear) }
    @Test fun `위도와 경도를 5km 칸으로 바꾼다`() {
        assertEquals(98 to 76, Kma.cell(35.1796, 129.0756)); assertEquals(60 to 127, Kma.cell(37.5665, 126.9780)); assertEquals(52 to 38, Kma.cell(33.4856, 126.5003))
    }
    @Test fun `발표 시각을 고른다`() {
        assertEquals("202612220800", Kma.text(Kma.shortBase(day.atTime(9, 40)))); assertEquals("202612220500", Kma.text(Kma.shortBase(day.atTime(8, 5)))); assertEquals("202612212300", Kma.text(Kma.shortBase(day.atTime(1, 0))))
        assertEquals("202612212300", Kma.text(Kma.shortBase(day.atTime(2, 5)))); assertEquals("202612220200", Kma.text(Kma.shortBase(day.atTime(2, 15))))
        assertEquals("202612220930", Kma.text(Kma.nearBase(day.atTime(10, 16)))); assertEquals("202612220830", Kma.text(Kma.nearBase(day.atTime(10, 10)))); assertEquals("202612212330", Kma.text(Kma.nearBase(day.atTime(0, 20))))
    }
    @Test fun `지점과 매분 자료를 읽는다`() {
        val st = Kma.stations("#START7777\n# STN_ID LON LAT\n 159 129.03203000  35.10468000 26110124   69.60  70.60  1.60 17.80  0.70 159 부산     Busan   11H20201 2611010100 2301 부산광역시 중구 대청동1가\n 160 129.05 35.18 x 1 부산(레) Busan 11H 부산광역시 서구 서대신동3가\n 98 1 2 x\n#7777END")
        assertEquals(listOf(159, 160), st.map { it.id }); assertEquals("부산", st[0].name); assertEquals("부산 중구", st[0].area)
        val fixed = " 202612220938  159   10.0    2.1   12.0    4.9   11.0    2.5    3.4    0.0    0.0    0.0    0.0    0.0   41.0 1010.0 1020.0   -8.0\n 202612220938 160 1 1 1 1 1 1 -99.9 0 0 0 0 0 40 1 1 1"
        val a = Kma.measured("#START7777\n#YYMMDDHHMI STN\n$fixed\n#7777END"); assertEquals(3.4, a[0].temp); assertEquals(41.0, a[0].humid); assertEquals(2.5, a[0].wind); assertNull(a[1].temp)
        assertEquals(a[0], Kma.measured(fixed.lines()[0].trim().replace(Regex("\\s+"), ",") + ",=")[0])
        val (s, m) = nearest(35.18, 129.05, st, a)!!; assertEquals(159, s.id); assertEquals(3.4, m.temp); assertTrue(apart(35.18, 129.05, s.lat, s.lon) in 8.0..9.0)
        assertEquals(450, Kma.sight("202612220938 159 129 35 1 500 450 0 0", 159)); assertNull(Kma.sight("202612220938 159 129 35 1 -99 -99 0 0", 159))
    }
    @Test fun `예보를 읽고 새것을 덮는다`() {
        fun it(c: String, t: String, v: String) = """{"baseDate":"20261222","baseTime":"0800","category":"$c","fcstDate":"20261222","fcstTime":"$t","fcstValue":"$v","nx":98,"ny":76}"""
        val a = Kma.forecast("""{"response":{"header":{"resultCode":"00"},"body":{"items":{"item":[${listOf(it("TMP", "1500", "7"), it("SKY", "1500", "4"), it("PTY", "1500", "1"), it("POP", "1500", "80"), it("PCP", "1500", "30.0~50.0mm"), it("SNO", "1500", "적설없음"), it("TMX", "1500", "9.0"), it("TMP", "1600", "6"), it("PCP", "1600", "1mm 미만")).joinToString(",")}]}}}}""")!!
        assertEquals(30.0, a.hours[0].rain); assertEquals(.5, a.hours[1].rain); assertEquals(80, a.hours[0].chance); assertEquals(9.0, a.days.single().high); assertNull(Kma.forecast("{\"message\":\"x\"}"))
        val n = Kma.forecast("""{"category":"T1H","fcstDate":"20261222","fcstTime":"1500","fcstValue":"8"},{"category":"LGT","fcstDate":"20261222","fcstTime":"1500","fcstValue":"0.8"},{"category":"PTY","fcstDate":"20261222","fcstTime":"1500","fcstValue":"0"}""", true)!!
        val m = Forecast().over(a, day).over(n, day); assertEquals(8.0, m.hours[0].temp); assertEquals(80, m.hours[0].chance); assertTrue(m.hours[0].bolt); assertEquals(0, m.hours[0].fall); assertEquals(m, unpackForecast(m.pack()))
        assertTrue(m.over(Forecast(), day.plusDays(1)).hours.isEmpty())
    }
    @Test fun `느끼는 온도와 해 뜨는 시각`() {
        assertEquals(35.0, feels(33.0, 65.0, 1.0, 8), 1.5); assertEquals(-19.0, feels(-12.0, 40.0, 4.5, 1), 1.5); assertEquals(20.0, feels(20.0, 40.0, 5.0, 4))
        val (a, b) = sunTimes(day, 35.1, 129.03); assertEquals(7 * 60 + 28.0, a.toDouble(), 4.0); assertEquals(17 * 60 + 15.0, b.toDouble(), 4.0)
    }
    @Test fun `맑은 날의 그림은 근무와 시각을 본다`() {
        val w = at(9, 40, got = got(9, 38, 3.4)); assertEquals(Sky.SUN, w.sky); assertEquals(3.4, w.temp); assertEquals(Moment.ON, w.moment); assertEquals("쨍한 빛살", w.picture); assertEquals("퇴근하는 17:00에는 맑고 5°예요. 비 걱정은 없어요.", w.said())
        assertEquals("빛 번짐", at(7, 30).picture); assertEquals("선글라스", at(12, d = day.plusDays(2)).picture); assertEquals(Sky.NIGHT, at(20).sky)
        // 야간근무: 저녁이 출근 전이고, 새벽은 근무 중이다
        val night = day.plusDays(1); assertEquals(Moment.BEFORE, at(15, d = night).moment); assertEquals("출근하는 17:00에는 맑고 5°예요. 비 걱정은 없어요.", at(15, d = night).said())
        assertEquals("부엉이", at(20, d = night).picture); assertEquals("부엉이", at(3, d = night.plusDays(1)).picture); assertEquals("보름달", at(20, d = LocalDate.of(2026, 12, 24)).picture); assertEquals("선글라스", at(12, b = WorkBook(), off = true).picture)
        assertNull(at(9, fc = Forecast(), got = got(7, 0)).temp); assertEquals(5.0, at(9, got = got(7, 0, 1.0)).temp)
    }
    @Test fun `비와 눈`() {
        val rain = hours { if (it.at.hour in 11..18) it.copy(sky = 4, fall = 1, chance = 80, rain = 2.0) else it.copy(sky = 4) }
        assertEquals("접은 우산", at(9, 30, fc = rain, got = got(9, 28)).picture); assertEquals("포개진 구름", at(8, 10, fc = rain, got = got(8, 8)).picture)
        val w = at(12, fc = rain); assertEquals(Sky.RAIN, w.sky); assertEquals("빗물 흐르는 창", w.picture); assertEquals("퇴근하는 17:00에 비가 올 확률이 80%예요. 우산을 챙기세요.", w.said())
        assertEquals("연잎 쓴 개구리", at(12, d = day.plusDays(2), fc = hours(day.plusDays(2)) { it.copy(fall = 1, rain = 1.0) }).picture)
        val pour = hours { it.copy(fall = 1, rain = 25.0, chance = 90) }; assertEquals(Sky.POUR, at(12, fc = pour).sky); assertEquals("떠가는 종이배", at(12, fc = pour).picture); assertEquals("우산에 후두둑", at(16, 30, fc = pour).picture)
        val hard = at(12, fc = rain, got = got(12).copy(rain15 = 9.0, rain60 = 35.0)); assertEquals("양동이로 붓듯", hard.picture); assertTrue(hard.said().startsWith("한 시간에 35mm가 와요. "))
        val snow = hours { if (it.at.hour in 5..10) it.copy(temp = -1.0, fall = 3, snow = 0.5, chance = 70) else it.copy(temp = 0.0) }; assertEquals("벙어리장갑", at(6, fc = snow).picture); assertEquals("눈구름", at(9, fc = snow).picture); assertEquals("눈 덮인 나무", at(12, fc = snow).picture); assertEquals(Sky.SUN, at(15, fc = snow).sky)
        assertEquals("눈 덮인 차", at(6, fc = hours { it.copy(temp = -1.0, fall = 3, snow = 1.0) }).picture)
    }
    @Test fun `특별한 날`() {
        val aug = LocalDate.of(2026, 8, 5); val hot = hours(aug) { it.copy(temp = if (it.at.hour in 11..17) 35.0 else 29.0, humid = 60) }
        val h = at(13, d = aug, fc = hot, b = WorkBook()); assertEquals(Sky.HEAT, h.sky); assertEquals("녹는 아이스바", h.picture); assertTrue(h.said().contains("11시부터 17시까지는 바깥일을 줄이고"), h.said()); assertEquals("바닷가 파라솔", at(13, d = aug, fc = hot, b = WorkBook(), off = true).picture)
        val cold = hours { it.copy(temp = -13.0, wind = 4.0) }; assertEquals("떠는 펭귄", at(6, fc = cold).picture); assertEquals("얼음에 갇힌 해", at(12, fc = cold).picture); assertTrue(at(12, fc = cold).said().contains("수도가 얼 수 있어요"))
        assertEquals(Sky.COLD, at(9, fc = hours { it.copy(temp = -3.0) }, last = 8.0).sky); assertEquals("언 온도계", at(9, fc = hours { it.copy(temp = -3.0) }, last = 8.0).picture); assertEquals(Sky.SUN, at(9, fc = hours { it.copy(temp = -3.0) }, last = 0.0).sky)
        val blow = at(12, got = got(12).copy(wind = 16.0)); assertEquals("펄럭이는 빨래", blow.picture); assertEquals("1초에 16m로 불어요. 날아갈 물건을 묶어 두세요.", blow.said())
        assertEquals("번쩍", at(12, fc = hours { it.copy(bolt = true, fall = 1, rain = 3.0) }).picture); assertEquals("안개 낀 산", at(12, got = got(12).copy(sight = 300)).picture)
        assertNotNull(at(12).plain(day)); for (d in 0..30L) for (t in 0..23) for (f in listOf(hours(day.plusDays(d)), hours(day.plusDays(d)) { it.copy(fall = 1, rain = 40.0) }, hours(day.plusDays(d)) { it.copy(fall = 3, snow = 2.0, temp = -14.0) })) { val w = at(t, d = day.plusDays(d), fc = f); w.said(); w.picture }
    }
}
