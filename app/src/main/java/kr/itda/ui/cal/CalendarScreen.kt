package kr.itda.ui.cal

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import kr.itda.core.Past
import kr.itda.core.Shift
import kr.itda.core.ShiftCycle
import kr.itda.core.Show
import kr.itda.ui.BottomSheet
import kr.itda.ui.Ease
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Pill
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.tap

@Composable
fun CalendarScreen(s: CalState) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val p = LocalPalette.current
    val wide = maxWidth >= 600.dp; val land = maxWidth > maxHeight
    val panel = wide && s.mode != Mode.WEEK
    val side = (maxWidth * .33f).coerceIn(330.dp, 440.dp)
    if (panel && land) Row(Modifier.fillMaxSize()) {
        Main(s, true, Modifier.weight(1f).fillMaxHeight())
        Box(Modifier.width(1.dp).fillMaxHeight().background(p.ln))
        Panel(s, Modifier.width(side).fillMaxHeight())
    } else if (panel) Column(Modifier.fillMaxSize()) {
        Main(s, true, Modifier.weight(.6f).fillMaxWidth())
        Box(Modifier.height(1.dp).fillMaxWidth().background(p.ln))
        Panel(s, Modifier.weight(.4f).fillMaxWidth())
    } else Main(s, wide, Modifier.fillMaxSize())

    if (!panel) Box(Modifier.align(Alignment.BottomEnd).padding(16.dp).size(56.dp).shadow(8.dp, RoundedCornerShape(19.dp)).background(p.cal).tap { s.create() }.semantics { contentDescription = "일정 넣기" }, Alignment.Center) { Icon(Glyph.ADD, 26.dp, p.bg) }
    BottomSheet(s.dayOpen, { s.dayOpen = false }) { Column(Modifier.verticalScroll(rememberScrollState())) { DayPanel(s, s.day) } }
    BottomSheet(s.settingsOpen, { s.settingsOpen = false }) { Settings(s) }
}

@Composable
private fun Panel(s: CalState, modifier: Modifier) = Column(modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 18.dp, top = 10.dp)) { DayPanel(s, s.day) }

@Composable
private fun Main(s: CalState, wide: Boolean, modifier: Modifier) = Box(modifier) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(start = 16.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val year = s.mode == Mode.YEAR
            Row(Modifier.height(48.dp).then(if (s.mode == Mode.WEEK) Modifier else Modifier.tap(if (year) "닫기" else "한 해 보기") { s.show(if (year) Mode.MONTH else Mode.YEAR) }), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                T(if (year) "${s.month.year}" else "${s.month.monthValue}월", 23.sp, weight = FontWeight.Bold, lines = 1, tight = true)
                if (!year && (wide || s.month.year != s.today.year)) T("${s.month.year}", 14.sp, color = p.mut, lines = 1)
                if (s.mode != Mode.WEEK) Icon(if (year) Glyph.CLOSE else Glyph.DOWN, 16.dp, p.mut)
            }
            if (s.mode != Mode.WEEK) {
                val step = if (year) 12L else 1L
                fun go(n: Long) = if (year) s.month = s.month.plusMonths(n) else s.go(s.month.plusMonths(n))
                IconTap(Glyph.LEFT, if (year) "앞 해" else "앞 달", Modifier.width(42.dp), 18.dp, color = p.mut) { go(-step) }
                IconTap(Glyph.RIGHT, if (year) "다음 해" else "다음 달", Modifier.width(42.dp), 18.dp, color = p.mut) { go(step) }
            }
            Spacer(Modifier.weight(1f))
            Pill(listOf(Mode.MONTH, Mode.WEEK, Mode.LIST).map { it to it.label }, s.mode, p.cal, pad = if (wide) 16.dp else 11.dp) { s.show(it) }
        }
        if (s.prefs.cycle == null && s.prefs.show == Show.DUTY) Hint("오늘 근무를 고르면 근무가 달력에 채워져요") { s.settingsOpen = true }
        when (s.mode) {
            Mode.MONTH -> {
                WeekdayHeader(s.prefs.mondayFirst)
                AnimatedContent(s.month, Modifier.weight(1f).clipToBoundsX(), {
                    val k = s.direction
                    (slideInHorizontally(tween(280, easing = Ease)) { it * k } + fadeIn(tween(200))) togetherWith (slideOutHorizontally(tween(280, easing = Ease)) { -it * k } + fadeOut(tween(200)))
                }, label = "month") { MonthView(s, it, wide) }
            }
            Mode.WEEK -> WeekView(s, wide)
            Mode.LIST -> AnimatedContent(s.month, Modifier.weight(1f), { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "list") { ListView(s, it, wide) }
            Mode.YEAR -> YearView(s, wide)
        }
    }
    if (s.prefs.show != Show.ALL && s.mode != Mode.YEAR) Row(
        Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 20.dp).height(48.dp).shadow(6.dp, CircleShape).background(p.sf).tap("모두 보기") { s.set(s.prefs.copy(show = Show.ALL)) }.padding(start = 16.dp, end = 14.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) { T("${s.prefs.show.label} 보는 중", 14.sp, color = p.cal, weight = FontWeight.Bold); Icon(Glyph.CLOSE, 16.dp, p.cal) }
}

private fun Modifier.clipToBoundsX() = this.clip(androidx.compose.ui.graphics.RectangleShape)

@Composable
private fun Settings(s: CalState) {
    val o = s.prefs
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
        T("보기 설정", 20.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.Bold)
        Setting("오늘 근무") { Segments(listOf<Pair<Shift?, String>>(null to "없음") + Shift.entries.map { it to it.label }, o.cycle?.on(s.today)) { v -> s.set(o.copy(dutyAnchor = v?.let { ShiftCycle.from(s.today, it).anchor })) } }
        Setting("볼 것") { Segments(Show.entries.map { it to it.label }, o.show) { s.set(o.copy(show = it)) } }
        Setting("일정 이름") { Segments(listOf(1 to "한 줄", 2 to "두 줄"), o.lines) { s.set(o.copy(lines = it)) } }
        Setting("일정 색") { Segments(listOf(false to "옅게", true to "진하게"), o.solid) { s.set(o.copy(solid = it)) } }
        Setting("지난 일정") { Segments(Past.entries.map { it to it.label }, o.past) { s.set(o.copy(past = it)) } }
        Setting("근무 글자") { Segments(listOf(true to "보임", false to "숨김"), o.dutyText) { s.set(o.copy(dutyText = it)) } }
        Setting("메모") { Segments(listOf(true to "보임", false to "숨김"), o.memos) { s.set(o.copy(memos = it)) } }
        Setting("한 주의 시작") { Segments(listOf(false to "일", true to "월"), o.mondayFirst) { s.set(o.copy(mondayFirst = it)) } }
    }
}

@Composable
private fun Setting(name: String, choice: @Composable () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { T(name, 15.sp, Modifier.weight(1f)); choice() }
}

/** 화면 위에 잠깐 뜨는 말. 되돌릴 수 있으면 단추가 붙는다 */
@Composable
fun BoxScope.NoticeBar(s: CalState) {
    var last by remember { mutableStateOf<Notice?>(null) }
    s.notice?.let { last = it }
    AnimatedVisibility(s.notice != null, Modifier.align(Alignment.TopCenter).padding(top = 68.dp, start = 16.dp, end = 16.dp), fadeIn(tween(200)) + slideInVertically(tween(200)) { -it / 2 }, fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it / 2 }) {
        val n = last ?: return@AnimatedVisibility
        Row(Modifier.shadow(8.dp, RoundedCornerShape(12.dp)).background(Color(0xFF292E36)).padding(start = 16.dp, end = if (n.undo != null || n.go != null) 4.dp else 16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            T(n.text, 14.sp, Modifier.widthIn(max = 260.dp).padding(vertical = 8.dp), Color.White)
            n.go?.let { (t, f) -> Box(Modifier.height(48.dp).tap { f(); s.notice = null }.padding(horizontal = 10.dp), Alignment.Center) { T(t, 14.sp, color = Color(0xFFD9C2F2), weight = FontWeight.Bold) } }
            n.undo?.let { u -> Box(Modifier.height(48.dp).tap { u(); s.notice = null }.padding(horizontal = 12.dp), Alignment.Center) { T("되돌리기", 14.sp, color = Color(0xFFA6DCC1), weight = FontWeight.Bold) } }
        }
    }
}
