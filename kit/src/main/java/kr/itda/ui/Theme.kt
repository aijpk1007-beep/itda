package kr.itda.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kr.itda.core.Event
import kr.itda.core.EventColor

/** 확정한 색. 값은 design/standard/src.html의 :root와 같다 */
@Immutable
class Palette(
    val dark: Boolean,
    val bg: Color, val sf: Color, val s2: Color, val ink: Color, val mut: Color, val ln: Color, val wd: Color,
    val home: Color, val homeB: Color, val cal: Color, val calB: Color, val note: Color, val noteB: Color, val view: Color, val viewB: Color,
    val sun: Color, val sunB: Color, val sat: Color, val dayText: Color, val nightText: Color,
    val dayFill: Color, val nightFill: Color,
) {
    val dayBar = Color(0xFF7296C4)
    val nightBar = Color(0xFFC98991)
    /** 노란 메모지와 그 위의 흐린 글 */
    val slip = Color(if (dark) 0xFF4B4224 else 0xFFFFF1B8)
    val slipMut = Color(if (dark) 0xFFECD58B else 0xFF7A5F14)
    /** 월 달력에서 앞뒤 달의 바탕과 칸을 나누는 줄 */
    val away = Color(if (dark) 0xFF292D35 else 0xFFEBE9E2)
    val cell = if (dark) Color(0xFF414856) else ln
    /** 하루 목록에서 근무하는 시간의 줄 */
    val duty = Color(if (dark) 0xFF3C4D69 else 0xFFCBD9EE)
    /** 시간표의 flow 선 */
    val twig = Color(if (dark) 0xFF5D8F79 else 0xFF8FBDA7)
    val onAccent: Color get() = bg
    /** 이음의 청록 */
    val tie = Color(if (dark) 0xFF8FD0E0 else 0xFF1F6F83)
    val tieB = Color(if (dark) 0xFF1D3D46 else 0xFFDCF0F4)
    val tabs = listOf(home, cal, note, view, tie)
    val tabsB = listOf(homeB, calB, noteB, viewB, tieB)
    /** 노트의 펜과 지우개를 다른 탭에서 쓸 때 그 탭의 색을 입힌다 */
    fun worn(at: Int) = Palette(dark, bg, sf, s2, ink, mut, ln, wd, home, homeB, cal, calB, tabs[at], tabsB[at], view, viewB, sun, sunB, sat, dayText, nightText, dayFill, nightFill)
    fun deep(c: EventColor) = Color(0xFF000000 or if (dark) c.deepDark else c.deep)
    fun soft(c: EventColor) = Color(0xFF000000 or if (dark) c.softDark else c.soft)
    fun of(e: Event): Color = if (e.holiday) sun else deep(e.color)
    fun soft(e: Event): Color = if (e.holiday) sunB else soft(e.color)
}

private fun c(v: Long) = Color(0xFF000000 or v)
val Light = Palette(
    false, c(0xFFFDF7), c(0xFFFFFF), c(0xE9EDF1), c(0x292E36), c(0x5B6571), c(0xE1E6EB), c(0xF3F3EF),
    c(0x4964A5), c(0xE3E9FA), c(0x2F6D54), c(0xE0F0E8), c(0x8A5024), c(0xF8E9D9), c(0x7349A0), c(0xEEE6F8),
    c(0xB14456), c(0xFAE5E8), c(0x3F66AD), c(0x3A659B), c(0xA8505D), c(0xE1EAF6), c(0xF8E6E8),
)
val Dark = Palette(
    true, c(0x20232A), c(0x1F2328), c(0x2B3138), c(0xE8EBF0), c(0xA9B2BD), c(0x343B44), c(0x2A2E36),
    c(0xAEBFF0), c(0x2A3552), c(0x97D2B7), c(0x213F33), c(0xE8B98F), c(0x452F1D), c(0xCBB3EC), c(0x392D4B),
    c(0xF1A3AE), c(0x4A2A31), c(0x9CB8EE), c(0xA9C6EA), c(0xE9ADB5), c(0x2A3A50), c(0x4A2E34),
)
val LocalPalette = staticCompositionLocalOf { Light }
/** 확정한 움직임 곡선 */
val Ease = CubicBezierEasing(.25f, .8f, .25f, 1f)

@Composable
fun ItdaTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    val scheme = if (dark) darkColorScheme(primary = p.cal, background = p.bg, surface = p.bg, onSurface = p.ink, onBackground = p.ink)
    else lightColorScheme(primary = p.cal, background = p.bg, surface = p.bg, onSurface = p.ink, onBackground = p.ink)
    MaterialTheme(scheme) { CompositionLocalProvider(LocalPalette provides p, content = content) }
}

/** 왼쪽 위의 ←를 메인탭 줄이 그리고 있다. 화면마다 따로 그리지 않는다 */
val LocalBarBack = staticCompositionLocalOf { false }
/** 화면이 제목 줄까지 쓸 때 메인탭이 차지하는 왼쪽 폭. 0이면 제목 줄이 따로 있다 */
val LocalBarRoom = staticCompositionLocalOf { 0.dp }
/** 휴대폰에서 메인탭을 펼친 동안 그 자리의 단추를 가린다 */
val LocalBarOpen = staticCompositionLocalOf { false }

/**
 * 지금 화면에 남은 자리. 기종 이름이 아니라 폭과 높이로 정한다.
 * [low]는 눕힌 휴대폰처럼 세로가 낮은 화면, [short]는 키보드가 올라와 세로가 좁아진 때,
 * [fold]는 그때 쪽이나 패널에 글을 쓰고 있어 위의 줄을 접은 때다
 */
data class Space(val low: Boolean = false, val short: Boolean = false, val fold: Boolean = false)
val LocalSpace = androidx.compose.runtime.compositionLocalOf { Space() }
