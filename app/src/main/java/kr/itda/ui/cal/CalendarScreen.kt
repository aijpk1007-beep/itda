package kr.itda.ui.cal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.platform.LocalContext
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
        if (!s.book.used && s.prefs.show == Show.DUTY) Hint("근무 형태를 고르면 근무가 달력에 채워져요") { s.workOpen = true }
        when (s.mode) {
            Mode.MONTH -> {
                WeekdayHeader(s.prefs.mondayFirst)
                Months(s, Modifier.weight(1f)) { MonthView(s, it, wide) }
            }
            Mode.WEEK -> WeekView(s, wide)
            Mode.LIST -> Months(s, Modifier.weight(1f)) { ListView(s, it, wide) }
            Mode.YEAR -> YearView(s, wide)
        }
    }
    if (s.prefs.show != Show.ALL && s.mode != Mode.YEAR) Row(
        Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 20.dp).height(48.dp).shadow(6.dp, CircleShape).background(p.sf).tap("모두 보기") { s.set(s.prefs.copy(show = Show.ALL)) }.padding(start = 16.dp, end = 14.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) { T("${s.prefs.show.label} 보는 중", 14.sp, color = p.cal, weight = FontWeight.Bold); Icon(Glyph.CLOSE, 16.dp, p.cal) }
}

@Composable
private fun Months(s: CalState, modifier: Modifier, content: @Composable (YearMonth) -> Unit) =
    Turning(s.month, { it.year * 12 + it.monthValue }, { YearMonth.of((it - 1).floorDiv(12), (it - 1).mod(12) + 1) }, modifier.fillMaxWidth(), !s.carrying, s::go, content)

@Composable
private fun Settings(s: CalState) {
    val o = s.prefs
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
        T("보기 설정", 20.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.Bold)
        Go("근무", s.book.planOn(s.today)?.name ?: "안 씀") { s.settingsOpen = false; s.workOpen = true }
        Go("할 일과 알림", "") { s.settingsOpen = false; s.sheet = Sheet.TodoSettings }
        Go("색 정하기", "") { s.settingsOpen = false; s.sheet = Sheet.Colors }
        Setting("근무 모양") { Segments(listOf(false to "글자만", true to "파스텔 바탕"), o.pastel) { s.set(o.copy(pastel = it)) } }
        if (o.pastel) Setting("근무 앞 그림") { Segments(listOf(true to "넣기", false to "빼기"), o.pictures) { s.set(o.copy(pictures = it)) } }
        Setting("볼 것") { Segments(Show.entries.map { it to it.label }, o.show) { s.set(o.copy(show = it)) } }
        Setting("일정 이름") { Segments(listOf(1 to "한 줄", 2 to "두 줄"), o.lines) { s.set(o.copy(lines = it)) } }
        Setting("일정 색") { Segments(listOf(false to "옅게", true to "진하게"), o.solid) { s.set(o.copy(solid = it)) } }
        Setting("지난 일정") { Segments(Past.entries.map { it to it.label }, o.past) { s.set(o.copy(past = it)) } }
        Setting("메모") { Segments(listOf(true to "보임", false to "숨김"), o.memos) { s.set(o.copy(memos = it)) } }
        Setting("한 주의 시작") { Segments(listOf(false to "일", true to "월"), o.mondayFirst) { s.set(o.copy(mondayFirst = it)) } }
        val c = LocalContext.current; val name = remember(c) { runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull() }
        Setting("앱 버전") { T(name ?: "알 수 없음", 14.sp, color = LocalPalette.current.mut, lines = 1) }
    }
}

/** 따로 된 화면으로 가는 설정 줄 */
@Composable
private fun Go(name: String, now: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).tap(onClick = onClick), verticalAlignment = Alignment.CenterVertically) { T(name, 15.sp, Modifier.weight(1f)); T(now, 14.sp, color = p.cal, weight = FontWeight.Medium, lines = 1); Icon(Glyph.RIGHT, 16.dp, p.mut) }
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
