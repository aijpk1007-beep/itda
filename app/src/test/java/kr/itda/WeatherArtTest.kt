package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDate
import java.time.LocalDateTime
import kr.itda.core.Forecast
import kr.itda.core.Hourly
import kr.itda.core.WeatherNow
import kr.itda.core.WorkBook
import kr.itda.core.threeTwo
import kr.itda.ui.home.WxPicture
import kr.itda.ui.home.wxNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 날씨 그림 51장이 시안과 같은 꼴로 그려지고, 고르는 이름이 모두 그림에 있다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w800dp-h600dp-land-320dpi")
class WeatherArtTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    @Test fun `모든 그림`() {
        val names = wxNames(c.activity).sorted(); assertEquals(51, names.size); val clock = mutableFloatStateOf(1f); var still = false; val turn = androidx.compose.runtime.mutableStateOf(false)
        c.setContent { Column(Modifier.background(Color(0xFFFFFDF7))) { names.chunked(10).forEach { l -> Row { l.forEach { WxPicture(it, Modifier.padding(8.dp).size(64.dp), if (turn.value) null else clock) } } } } }
        c.onRoot().captureRoboImage("build/outputs/roborazzi/wx-all.png"); c.runOnIdle { clock.floatValue = 2.3f }; c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/wx-all2.png"); c.runOnIdle { turn.value = true }; c.waitForIdle(); c.onRoot().captureRoboImage("build/outputs/roborazzi/wx-still.png")
    }
    @Test fun `고르는 이름은 모두 있다`() {
        val names = wxNames(c.activity); val seen = HashSet<String>(); val book = WorkBook(listOf(threeTwo(LocalDate.of(2026, 12, 22))))
        val kinds = listOf<(Hourly) -> Hourly>({ it }, { it.copy(sky = 3) }, { it.copy(sky = 4) }, { it.copy(fall = 1, rain = 2.0) }, { it.copy(fall = 1, rain = 22.0) }, { it.copy(fall = 1, rain = 40.0) }, { it.copy(fall = if (it.at.hour in 5..12) 3 else 0, snow = if (it.at.hour in 5..12) .3 else 0.0, temp = 0.0) }, { val on = it.at.hour in 1..12 && it.at.dayOfMonth % 2 == 0; it.copy(fall = if (on) 3 else 0, snow = if (on) 2.0 else 0.0, temp = -2.0) }, { it.copy(fall = if (it.at.hour in 12..20) 1 else 0) }, { it.copy(bolt = true) }, { it.copy(bolt = true, fall = 1) }, { it.copy(temp = 36.0) }, { it.copy(temp = if (it.at.hour == 14) 36.0 else 35.0) }, { it.copy(temp = -14.0) }, { it.copy(wind = 16.0) }, { it.copy(wind = 16.0, fall = 1) }, { it.copy(temp = 30.0) }, { it.copy(sky = if (it.at.hour % 6 < 3) 1 else 4) })
        for (d in 0..30L) for (h in 0..23) for (b in listOf(book, WorkBook())) for (rest in listOf(false, true)) for ((k, f) in kinds.withIndex()) { if (d > 6 && k > 2) continue; val day = LocalDate.of(2026, 12, 21).plusDays(d); val fc = Forecast((0..47).map { f(Hourly(day.atStartOfDay().plusHours(it.toLong()), 5.0)) })
            for (sight in listOf<Int?>(null, 300)) { val at: LocalDateTime = day.atTime(h, 10); val w = WeatherNow(at, 35.1, 129.0, fc, sight?.let { kr.itda.core.Measured(at, 1, fc.hours[h].temp, sight = it) }, b, rest, 9.0); seen += w.picture; seen += w.plain(fc.hours[h]) } }
        assertTrue("${seen - names}", names.containsAll(seen)); assertEquals("아직 안 나오는 그림", emptySet<String>(), names - seen)
    }
}
