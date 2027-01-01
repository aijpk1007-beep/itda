package kr.itda.ui.ieum

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import java.util.UUID
import kr.ocrnote.core.note.decodeArea
import kr.ocrnote.ui.note.cutting
import kr.itda.core.Memo
import kr.itda.core.Place
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.ui.cal.todo
import kr.itda.core.monthWeeks
import kr.itda.ui.cal.nameOf
import kr.itda.ui.Glyph
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.TabIcon
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.TieCard
import kr.itda.ui.hold
import kr.itda.ui.tap
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.encodeArea
import kr.ocrnote.ui.note.Marked
import kr.ocrnote.ui.note.Material
import kr.ocrnote.ui.note.copyPicture
import kr.ocrnote.ui.note.marks
import kr.ocrnote.ui.note.pages
import kr.ocrnote.ui.note.paperSize
import kr.ocrnote.ui.note.quoteAt
import kr.ocrnote.ui.note.sentences

/** 가져올 곳의 그림. 앞의 셋은 메인탭의 아이콘 그대로다 */
@Composable
fun SourceIcon(x: Source, size: androidx.compose.ui.unit.Dp, on: Boolean = false) {
    val p = LocalPalette.current; val shape = RoundedCornerShape(11.dp)
    val (c, b, g) = when (x) { Source.CAL -> Triple(p.cal, p.calB, null); Source.NOTE -> Triple(p.note, p.noteB, null); Source.VIEW -> Triple(p.view, p.viewB, null); Source.PHOTO -> Triple(p.home, p.homeB, Glyph.PICTURE); Source.NET -> Triple(p.tabs[4], p.tabsB[4], Glyph.WEB); Source.WRITE -> Triple(p.slipMut, p.slip, Glyph.MEMO); Source.BOX -> Triple(p.sun, p.sunB, Glyph.TRAY); Source.SIGHT -> Triple(p.cal, p.calB, Glyph.PIN) }
    Box(Modifier.size(size).clip(shape).background(b).then(if (on) Modifier.border(2.dp, c, shape) else Modifier).padding(if (g == null) 5.dp else 0.dp), Alignment.Center) { if (g == null) TabIcon(when (x) { Source.CAL -> 1; Source.NOTE -> 2; else -> 3 }) else Icon(g, size * .56f, c) }
}

/** 누르면 [tap], 꾹 누르거나 [aside]면 옆으로 끌면 판으로 가져간다 */
@Composable
fun Modifier.carry(i: IeumState, id: Any, aside: Boolean, things: () -> List<Thing>, label: String, tap: () -> Unit): Modifier {
    val here = remember { arrayOfNulls<LayoutCoordinates>(1) }; val get by rememberUpdatedState(things); val go by rememberUpdatedState(tap); val view = LocalView.current
    return onGloballyPositioned { here[0] = it }.semantics(mergeDescendants = true) { contentDescription = label; onClick { go(); true } }.pointerInput(id, aside) {
        awaitEachGesture {
            val down = awaitFirstDown(); var last = down.position; val slop = viewConfiguration.touchSlop; var lift = false
            try { withTimeout(260) { while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeout
                if (!c.pressed) { if (!c.isConsumed) { c.consume(); go() }; return@withTimeout }
                if (c.isConsumed) return@withTimeout
                val d = c.position - down.position; last = c.position
                if (aside && kotlin.math.abs(d.x) > slop && kotlin.math.abs(d.x) > kotlin.math.abs(d.y)) { c.consume(); lift = true; return@withTimeout }
                if (d.getDistance() > slop * 1.5f) return@withTimeout
            } } } catch (_: PointerEventTimeoutCancellationException) { lift = true }
            if (!lift) return@awaitEachGesture
            val l = get(); fun at(o: Offset) = here[0]?.takeIf { it.isAttached }?.localToRoot(o) ?: o
            // 전체 화면에서는 끄는 동안 패널이 비켜난다. 움직였는지는 화면 전체 자리로 잰다
            val from = at(last); var moved = false; view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); if (l.isNotEmpty()) i.hover(l, at(last))
            var ok = false
            try { while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break; if ((at(c.position) - from).getDistance() > slop) moved = true; last = c.position; c.consume(); if (!c.pressed) { ok = true; break }; if (l.isNotEmpty()) i.hover(l, at(last)) } } finally { if (ok && moved) i.drop() else { i.held = null; i.over = null }; if (ok && !moved) go() }
        }
    }
}
/** 고른 것이 여럿이면 함께 끈다 */
private fun IeumState.with(t: Thing) = if (pick.any { it.id == t.id }) pick else listOf(t)
fun IeumState.flip(t: Thing) { pick = if (pick.any { it.id == t.id }) pick.filter { it.id != t.id } else pick + t }

/** 가져올 곳을 고르는 한 줄. 고른 곳만 이름을 적어 줄이 낮다. 사진 서랍에도 같은 줄이 있다 */
@Composable
fun SourceRail(i: IeumState, src: Source, to: (Source) -> Unit, end: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val at = rememberScrollState(); LaunchedEffect(src, at.maxValue) { at.scrollTo(if (src.ordinal > 3) at.maxValue else 0) }
        Row(Modifier.weight(1f).horizontalScroll(at), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) { Source.entries.filter { it != Source.BOX || i.waiting.isNotEmpty() || src == Source.BOX }.forEach { x -> val on = x == src
            Row(Modifier.height(44.dp).tap { to(x) }.semantics(mergeDescendants = true) { selected = on; contentDescription = x.label }.clip(RoundedCornerShape(13.dp)).background(if (on) p.s2 else Color.Transparent).padding(start = 3.dp, end = if (on) 9.dp else 3.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { SourceIcon(x, 32.dp); if (on) T(x.label, 14.sp, weight = FontWeight.Bold, lines = 1) } } }
        end()
    }
}
/** 넣기를 화면 가득 펴거나 원래 크기로 돌린다 */
@Composable
internal fun FullTap(i: IeumState, wide: Boolean) = if (i.full) Quiet("작게", g = if (wide) Glyph.FULL else null, soft = true) { i.full = false } else IconTap(Glyph.FULL, "넣기 크게 펴기", size = 18.dp, box = 40.dp) { i.full = true }

/** 웹을 아래로 읽는 동안 비켜나는 줄. 위의 줄(0), 주소 줄(1), 아래 줄(2) */
@Composable
internal fun Yield(i: IeumState, at: Int, body: @Composable () -> Unit) {
    DisposableEffect(at) { onDispose { i.bars[at] = 0 } }
    Box(Modifier.clipToBounds().layout { m, c -> val q = m.measure(c); i.bars[at] = q.height; val h = (q.height * (1 - i.aside.value)).roundToInt(); layout(q.width, h) { q.place(0, if (at < 2) h - q.height else 0) } }) { body() }
}
/**
 * 창이 움직이는 동안 웹 화면을 다 폈을 때의 높이([big])로 한 번만 놓고 보이는 만큼만 자른다.
 * 웹 화면은 크기가 바뀔 때마다 쪽을 다시 짜므로 장면마다 바꾸면 뚝뚝 끊긴다
 */
@Composable
internal fun Modifier.steady(i: IeumState, big: () -> Int): Modifier {
    val held = remember { IntArray(1) }
    return clipToBounds().layout { m, c ->
        val a = i.aside.value; val all = big(); val bars = i.bars.sum()
        val h = if (all > 0) maxOf(c.maxHeight, all) else if (a > 0f && a < 1f) maxOf(c.maxHeight, held[0].takeIf { it > 0 } ?: (c.maxHeight + bars * (1 - a)).roundToInt()) else c.maxHeight
        held[0] = if (h == c.maxHeight) 0 else h
        val q = m.measure(c.copy(minWidth = c.maxWidth, minHeight = h, maxHeight = h)); layout(c.maxWidth, c.maxHeight) { q.place(0, 0) }
    }
}
internal val LocalBig = androidx.compose.runtime.staticCompositionLocalOf { { 0 } }

/** 가져오기. 휴대폰은 아래에서 올라오고 태블릿은 옆에 선다. [grip]은 손잡이를 끄는 방법, [big]은 움직이는 동안 웹 화면의 높이 */
@Composable
fun IeumPanel(i: IeumState, wide: Boolean, modifier: Modifier, photos: () -> Unit, grip: Modifier = Modifier, /** 닫히는 동안에도 보일 곳 */ last: Source? = null, big: () -> Int = { 0 }) {
    val folded = kr.itda.ui.LocalSpace.current.fold; val p = LocalPalette.current; val src = i.panel ?: last ?: return
    fun to(x: Source) { i.pick = emptyList(); if (x == Source.PHOTO) photos() else i.panel = x }
    /** 전체 화면으로 웹을 볼 때는 웹의 줄이 이 줄까지 맡는다 */
    val solo = src == Source.NET && i.full && i.s.prefs.ties.web && i.url != null
    @Composable fun rail() { if (!solo) SourceRail(i, src, ::to) { FullTap(i, wide); IconTap(Glyph.CLOSE, "넣기 닫기", size = 18.dp, box = 40.dp) { i.panel = null; i.tying = null; i.tall = false; i.pick = emptyList() } } }
    LaunchedEffect(i.away) { i.aside.animateTo(if (i.away) 1f else 0f, androidx.compose.animation.core.tween(200)) }
    Column(modifier.background(p.bg).hold()) {
        val large = i.tall || i.full
        if (i.full && wide) { if (!folded) rail() }
        // 휴대폰의 손잡이. 밀어 올리면 화면 가득, 내리면 절반, 더 내리면 닫힌다
        else if (!wide) Yield(i, 0) { Box(Modifier.fillMaxWidth().height(24.dp).then(grip).tap(if (large) "패널 줄이기" else "패널 키우기") { i.full = !large; i.tall = false }.semantics { contentDescription = if (large) "패널 줄이기" else "패널 키우기" }, Alignment.Center) { Box(Modifier.size(44.dp, 5.dp).clip(CircleShape).background(p.mut.copy(alpha = .45f))) } }
        else if (!folded) Yield(i, 0) { Column { rail(); Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln)) } }
        Box(Modifier.weight(1f).fillMaxWidth()) { when (src) { Source.CAL -> Scrolled("cal", if (i.full && wide) 1100.dp else 720.dp) { Days(i, wide) }; Source.NOTE -> Books(i, wide, false); Source.VIEW -> Books(i, wide, true); Source.NET -> androidx.compose.runtime.CompositionLocalProvider(LocalBig provides big) { IeumWeb(i, wide) }; Source.WRITE -> Scrolled("write") { Write(i, wide) }; Source.BOX -> Scrolled("box") { Box1(i, wide) }; Source.SIGHT -> Scrolled("sight") { SightSource(i, wide) }; Source.PHOTO -> {} } }
        if (i.pick.isNotEmpty()) Row(Modifier.fillMaxWidth().shadow(6.dp).background(p.bg).padding(horizontal = 12.dp, vertical = 7.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            T("${i.pick.size}개", 16.sp, weight = FontWeight.Bold); IconTap(Glyph.CLOSE, "고른 것 풀기", size = 17.dp, box = 42.dp) { i.pick = emptyList() }; Spacer(Modifier.weight(1f))
            if (i.pick.size > 1) Quiet("그룹으로 놓기", soft = true) { i.place(i.pick, group = groupName(i)) }; Go(null, "놓기") { if (i.trip != null && i.tour == Tour.PLAN && i.pick.all { it.kind == ThingKind.SIGHT && it.page == 0 }) { val by = i.sights?.all.orEmpty().associateBy { it.key }; i.plan(i.pick.mapNotNull { by[it.ref] }, i.planned().let { l -> l.indices.minByOrNull { l[it].size } ?: 0 }); i.pick = emptyList() } else i.place(i.pick) }
        }
        if (!wide && !folded && !solo) Yield(i, 2) { Column { Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln)); rail() } }
    }
}
private fun groupName(i: IeumState): String { val t = i.pick.first(); return if (t.kind == ThingKind.PAGE || t.kind == ThingKind.QUOTE) i.brief(t.from, 20) else if (i.panel == Source.CAL) "${i.day.monthValue}월 ${i.day.dayOfMonth}일" else "" }

@Composable
private fun Scrolled(id: String, most: androidx.compose.ui.unit.Dp = 720.dp, body: @Composable ColumnScope.() -> Unit) = key(id) { Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) { Column(Modifier.widthIn(max = most).fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 16.dp), content = body) } }
@Composable
internal fun Say(t: String) = T(t, 13.sp, Modifier.padding(vertical = 8.dp), LocalPalette.current.mut)

/** 패널의 한 줄 */
@Composable
internal fun ThingRow(i: IeumState, t: Thing, wide: Boolean) {
    val p = LocalPalette.current; val on = i.pick.any { it.id == t.id }; val shape = RoundedCornerShape(13.dp); val title = i.title(t)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 54.dp).clip(shape).background(if (t.kind == ThingKind.MEMO) p.slip else if (t.kind == ThingKind.EVENT) p.calB else p.sf).border(if (on) 2.5.dp else 1.dp, if (on) p.tabs[4] else p.ln, shape).carry(i, t.id, wide, { i.with(t) }, title) { i.flip(t) }.semantics { selected = on }.padding(horizontal = 13.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (t.kind == ThingKind.PHOTO || t.kind == ThingKind.CLIP) FilePicture(t, Modifier.size(56.dp, 44.dp).clip(RoundedCornerShape(8.dp))) else if (t.kind == ThingKind.SIGHT) i.sights?.all?.firstOrNull { it.key == t.ref }?.let { kr.itda.ui.home.SightFace(it, Modifier.size(66.dp, 42.dp).clip(RoundedCornerShape(8.dp)), !i.sights!![it.key].been) } ?: Unit else if (t.kind == ThingKind.QUOTE) Box(Modifier.size(5.dp, 34.dp).clip(CircleShape).background(if (t.color != 0) Color(t.color) else p.view)) else if (t.kind != ThingKind.MEMO) glyph(t, i.done(t))?.let { Icon(it, 19.dp, tint(t)) }
        Column(Modifier.weight(1f)) { if (t.kind == ThingKind.MEMO) HandText(title, 22.sp, lines = 2) else T(title.ifBlank { t.from.ifBlank { "사진" } }, 15.sp, weight = FontWeight.Medium, lines = 3, strike = i.done(t)); i.sub(t).takeIf { it.isNotEmpty() }?.let { T(it, 12.sp, color = p.mut, lines = 1) } }
        if (t.id in i.pan.spots) T("판에 있음", 12.sp, color = p.tabs[4], lines = 1)
    }
}

/** 달을 옆으로 밀어 넘긴다 */
@Composable
private fun Modifier.sideways(go: (Long) -> Unit): Modifier { val to by rememberUpdatedState(go); return pointerInput(Unit) { var sum = 0f; detectHorizontalDragGestures({ sum = 0f }, { if (kotlin.math.abs(sum) > 45.dp.toPx()) to(if (sum < 0) 1 else -1) }) { c, x -> c.consume(); sum += x } } }

@Composable
private fun ColumnScope.Days(i: IeumState, wide: Boolean) {
    val p = LocalPalette.current; val view = LocalView.current; val s = i.s; var month by remember { mutableStateOf(YearMonth.from(i.day)) }
    // 휴대폰은 한 주만 보여 그날 것이 바로 보인다. 크게 펴면 한 달이다
    val short = !wide && !i.tall && !i.full; val m = if (short) YearMonth.from(i.day) else month
    fun go(k: Long) { if (short) { i.day = i.day.plusDays(7 * k); i.pick = emptyList() } else month = month.plusMonths(k) }
    val month1: @Composable () -> Unit = {
    Row(verticalAlignment = Alignment.CenterVertically) { T("${m.year}년 ${m.monthValue}월", 16.sp, Modifier.weight(1f).then(if (wide) Modifier else Modifier.tap(if (short) "한 달 보기" else "한 주 보기") { month = m; i.full = short; i.tall = false }).padding(start = 4.dp, top = 10.dp, bottom = 10.dp), weight = FontWeight.Bold); IconTap(Glyph.LEFT, if (short) "앞 주" else "앞 달", size = 17.dp, box = 42.dp) { go(-1) }; IconTap(Glyph.RIGHT, if (short) "다음 주" else "다음 달", size = 17.dp, box = 42.dp) { go(1) } }
    // 한 주는 Home의 날짜 줄과 같다. 옆으로 밀면 한 주씩 넘어가고, 날짜를 꾹 누르면 판으로 끌 수 있다
    if (short) kr.itda.ui.home.WeekStrip(s, i.day, { i.day = it; i.pick = emptyList() }, p.cal, p.calB, 0.dp) { d -> Modifier.carry(i, d, false, { listOf(Thing.day(d.toString())) }, "${d.monthValue}월 ${d.dayOfMonth}일 보기") { view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); i.day = d; i.pick = emptyList() } }
    else Column(if (wide) Modifier else Modifier.sideways(::go)) {
    val weeks = monthWeeks(m, s.prefs.mondayFirst).let { l -> if (short) l.filter { i.day in it } else l }
    Row { weeks[0].forEach { T(nameOf(it), 12.sp, Modifier.weight(1f), p.mut, align = TextAlign.Center) } }
    weeks.forEach { w -> Row { w.forEach { d -> val mine = short || YearMonth.from(d) == m; val on = d == i.day; val l = if (mine) i.ofDay(d) else emptyList()
        Box(Modifier.weight(1f).height(if (wide && i.full) 72.dp else if (wide) 46.dp else 44.dp).then(if (mine) Modifier.carry(i, d, wide, { listOf(Thing.day(d.toString())) }, "${d.monthValue}월 ${d.dayOfMonth}일 보기") { i.day = d; i.pick = emptyList() } else Modifier), Alignment.TopCenter) { if (mine) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 3.dp).size(30.dp).clip(CircleShape).background(if (on) p.cal else Color.Transparent), Alignment.Center) { T("${d.dayOfMonth}", 15.sp, color = if (on) p.onAccent else if (s.on(d).any { it.holiday } || d.dayOfWeek.value == 7) p.sun else p.ink, weight = if (on || d == s.today) FontWeight.Bold else FontWeight.Normal, lines = 1) }
            Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(3.dp)) { repeat(l.size.coerceAtMost(3)) { Box(Modifier.size(4.dp).clip(CircleShape).background(p.cal)) } }
        } }
    } } }
    } }
    val list: @Composable () -> Unit = {
    val l = i.ofDay(i.day); if (i.tying != null) Say("‘${i.brief(i.now?.get(i.tying!!)?.let(i::title).orEmpty().ifBlank { "사진" })}’ 카드를 묶을 날을 고르세요")
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) { T("${i.day.dayOfMonth}일 ${i.day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.KOREAN)}", 16.sp, Modifier.weight(1f).padding(start = 4.dp), weight = FontWeight.Bold); val tie = i.tying; if (tie != null) { Go(null, "이날에 묶기") { i.tieDay(tie, i.day) }; return@Row }; Quiet("날짜 놓기", soft = true) { i.place(listOf(Thing.day(i.day.toString()))) }; Box(Modifier.width(6.dp)); if (l.size > 1) Quiet("하루 통째로", g = Glyph.TRAY_IN, soft = true) { i.place(l, group = "${i.day.monthValue}월 ${i.day.dayOfMonth}일") } }
    if (i.tying == null) Say("날짜를 꾹 눌러 판으로 끌면 날짜 카드가 돼요")
    if (l.isEmpty()) Say("이날은 일정도 할 일도 없어요") else l.forEach { ThingRow(i, it, wide) }
    }
    // 넓은 전체 화면에서는 달력 옆에 그날 것을 편다
    if (i.full && wide) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp)) { Column(Modifier.weight(1.3f)) { month1() }; Column(Modifier.weight(1f)) { list() } } else { month1(); list() }
}

/** 노트와 문서. 쪽을 누르면 펼치고, 끌면 통째로 놓인다 */
@Composable
private fun Books(i: IeumState, wide: Boolean, doc: Boolean) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return; val live = books.live.filter { (it.id in books.texts) == doc && it.formId == null }
    var book by rememberSaveable(doc) { mutableStateOf<String?>(if (doc) "" else null) }; var page by remember(doc, book) { mutableStateOf<Material?>(null) }; var word by rememberSaveable(doc) { mutableStateOf("") }
    val b = live.firstOrNull { it.id == book }
    page?.let { m -> OnePage(i, m, wide, { page = null }) { d -> page = d }; return }
    if (b != null) { androidx.activity.compose.BackHandler { book = if (doc) "" else null }
        val l by produceState<List<Material>?>(null, b.id) { value = books.model.pages(b.id, doc) }
        val cols = if (!wide) 3 else if (i.full) maxOf(3, androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 200) else 2
        Scrolled("b" + b.id, androidx.compose.ui.unit.Dp.Infinity) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { IconTap(Glyph.LEFT, "목록으로", size = 18.dp, box = 42.dp) { book = if (doc) "" else null }; T(books.name(b), 16.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1) }
            Say("쪽을 누르면 펼쳐져요. 끌면 통째로 놓여요"); var most by remember(b.id) { mutableStateOf(24) }
            l.orEmpty().take(most).chunked(cols).forEach { r -> Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
                r.forEach { x -> val t = Thing.page(x.place()); Column(Modifier.weight(1f).carry(i, x.pageId!!, wide, { listOf(t) }, "${x.page + 1}쪽 펼치기") { page = x }, horizontalAlignment = Alignment.CenterHorizontally) { TieCard(t.place!!.tie(), Modifier.fillMaxWidth().aspectRatio(.86f)); T("${x.page + 1}쪽" + if (t.id in i.pan.spots) ", 판에 있음" else "", 12.sp, Modifier.padding(top = 3.dp), if (t.id in i.pan.spots) p.tabs[4] else p.mut, lines = 1) } }
                repeat(cols - r.size) { Spacer(Modifier.weight(1f)) }
            } }
            if ((l?.size ?: 0) > most) Quiet("더 보기", Modifier.fillMaxWidth(), Glyph.DOWN) { most += 48 }
        }
        return
    }
    val marks by produceState<List<Marked>?>(null, live.map { it.id }, doc) { if (doc) value = books.model.marks(live.map { it.id }) }
    // 새로 불러온 문서는 그 쪽들을 바로 편다
    var had by remember { mutableStateOf<Set<String>?>(null) }; val import = if (doc) kr.ocrnote.ui.note.panelImport(books.model.reader) { had = live.mapTo(HashSet()) { it.id } } else null
    LaunchedEffect(live.map { it.id }) { val new = had?.let { h -> live.filter { it.id !in h } }.orEmpty(); if (new.isNotEmpty()) { had = null; book = new.singleOrNull()?.id ?: "-" } }
    Scrolled("list$doc") {
        Quiet(if (doc) "문서 불러오기" else "새 노트", Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), Glyph.ADD, soft = true) { if (import != null) import() else i.newNote(books.model) }
        if (doc) Segments(listOf("" to "칠한 글", "-" to "문서"), if (book == "-") "-" else "", Modifier.padding(vertical = 6.dp)) { book = it }
        if (live.size > 6 || doc && book == "" && (marks?.size ?: 0) > 8) Find(word, if (doc && book == "") "칠한 글에서 찾기" else if (doc) "문서 이름" else "노트 이름") { word = it }
        if (doc && book == "") { val l = marks ?: return@Scrolled
            if (l.isEmpty()) Say("Viewer에서 칠한 글이 여기에 모여요") else l.filter { word.isBlank() || it.quote.contains(word.trim(), true) }.take(120).forEach { m -> ThingRow(i, Thing.quote(m.quote, m.at.place()).copy(color = m.color), wide) }
        } else { val l = live.filter { word.isBlank() || books.name(it).contains(word.trim(), true) }
            if (l.isEmpty()) Say(if (doc) "아직 문서가 없어요" else "아직 노트가 없어요")
            l.take(60).forEach { n -> Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).tap { book = n.id }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { kr.ocrnote.ui.note.NoteFace(books.model, n, doc, Modifier.size(34.dp, 45.dp)); T(books.name(n), 15.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 2); Icon(Glyph.RIGHT, 16.dp, p.mut) } }
        }
    }
}
fun Material.place() = Place(noteId, pageId, page, title, textbook, area)

@Composable
internal fun Find(v: String, hint: String, modifier: Modifier = Modifier, done: (() -> Unit)? = null, /** 돋보기 없이 적을 자리를 넓힌다 */ slim: Boolean = false, end: (@Composable () -> Unit)? = null, change: (String) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().padding(vertical = 5.dp).height(46.dp).clip(RoundedCornerShape(13.dp)).background(p.s2).padding(start = 12.dp, end = if (slim) 2.dp else 12.dp), Arrangement.spacedBy(if (slim) 2.dp else 8.dp), Alignment.CenterVertically) {
        if (!slim) Icon(Glyph.FIND, 17.dp, p.mut)
        Box(Modifier.weight(1f), Alignment.CenterStart) { if (v.isEmpty()) T(hint, 15.sp, color = p.mut, lines = 1); BasicTextField(v, change, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = TextStyle(p.ink, 15.sp), singleLine = true, cursorBrush = SolidColor(p.tabs[4]), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = if (done == null) androidx.compose.ui.text.input.ImeAction.Done else androidx.compose.ui.text.input.ImeAction.Go), keyboardActions = if (done == null) androidx.compose.foundation.text.KeyboardActions.Default else androidx.compose.foundation.text.KeyboardActions(onGo = { done() })) }
        if (end != null) end() else if (v.isNotEmpty()) IconTap(Glyph.CLOSE, "지우기", size = 14.dp, box = 34.dp) { change("") }
    }
}

/** 한 쪽을 크게 보고 문장이나 부분을 가져온다 */
@Composable
private fun OnePage(i: IeumState, m: Material, wide: Boolean, back: () -> Unit, turn: (Material) -> Unit) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return; val context = LocalContext.current
    androidx.activity.compose.BackHandler(onBack = back)
    val pages by produceState<List<Material>>(emptyList(), m.noteId) { value = books.model.pages(m.noteId, m.textbook) }
    val paper by produceState<Pair<Float, Float>?>(null, m.pageId) { value = books.model.paperSize(m.noteId, m.pageId!!) }
    val lines by produceState<List<Pair<List<PaperBox>, String>>?>(null, m.pageId) { value = if (m.textbook) books.model.sentences(context, m) else emptyList() }
    var cut by rememberSaveable(m.textbook) { mutableStateOf(!m.textbook) }; var sel by remember(m.pageId, cut) { mutableStateOf<String?>(null) }; var free by rememberSaveable { mutableStateOf(false) }; val scroll = rememberScrollState(); val whole = Thing.page(m.place())
    fun part(): Thing? = sel?.let { Thing.page(m.copy(area = it).place()) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(Glyph.LEFT, "쪽 고르기로", size = 18.dp, box = 42.dp, onClick = back); T("${m.title} ${m.page + 1}쪽", 15.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
            pages.getOrNull(m.page - 1)?.let { x -> IconTap(Glyph.UP, "앞쪽", size = 18.dp, box = 42.dp) { i.pick = emptyList(); turn(x) } }; pages.getOrNull(m.page + 1)?.let { x -> IconTap(Glyph.DOWN, "뒤쪽", size = 18.dp, box = 42.dp) { i.pick = emptyList(); turn(x) } }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            if (m.textbook) Segments(listOf(false to "골라 오기", true to "오려 오기"), cut) { cut = it; i.pick = emptyList(); if (it && !wide) i.tall = true }
            if (cut) Segments(kr.ocrnote.ui.note.CutShapes, free) { free = it; sel = null }
            if (sel != null) { Go(null, "조각 놓기") { part()?.let { i.place(listOf(it)) }; sel = null }; Quiet("그림 복사", g = Glyph.COPY, soft = true) { val a = sel; sel = null; books.model.copyPicture(m.noteId, m.pageId!!, a) { i.s.copied(it) } } } else Quiet("이 쪽 통째로", g = Glyph.TRAY_IN, soft = true) { i.place(listOf(whole)) }
        }
        T(if (cut) "가져올 곳을 끌어서 고르세요. 고른 조각을 판으로 끌어도 돼요" else if (lines?.isEmpty() == true) "이 쪽에는 고를 글자가 없어요. 오려 오기로 가져와 주세요" else "문장을 누르세요. 끌면 바로 놓여요", 13.sp, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), p.mut)
        val (w, h) = paper ?: return@Column
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 14.dp).padding(bottom = 18.dp)) {
            BoxWithConstraints(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 900.dp).fillMaxWidth().aspectRatio(w / h).then(if (!cut) Modifier else Modifier.semantics { contentDescription = "오려 올 쪽" }.cutting(m.pageId, w, h, free, sel, p.tabs[4], scroll) { sel = it })) {
                TieCard(whole.place!!.tie(), Modifier.fillMaxSize(), true); val k = maxWidth / w
                if (cut) sel?.let(::decodeArea)?.firstOrNull()?.let { b -> Box(Modifier.offset(k * b.x, k * b.y).size(k * b.w, k * b.h).carry(i, "cut$b", wide, { listOfNotNull(part()) }, "오린 조각") {}) }
                else lines.orEmpty().forEach { (boxes, text) -> val t = Thing.quote(text, m.copy(area = boxes.encodeArea()).place()); val on = i.pick.any { it.id == t.id }; boxes.forEachIndexed { n, b -> Box(Modifier.offset(k * b.x, k * b.y).size(k * b.w, k * b.h).clip(RoundedCornerShape(3.dp)).background(if (on) p.tabs[4].copy(alpha = .28f) else Color.Transparent).carry(i, t.id + n, wide, { i.with(t) }, if (n == 0) text else "") { i.flip(t) }) } }
            }
        }
    }
}

@Composable
private fun ColumnScope.Write(i: IeumState, wide: Boolean) {
    val p = LocalPalette.current; var kind by rememberSaveable { mutableStateOf(ThingKind.TODO) }; var text by rememberSaveable { mutableStateOf("") }; var late by remember { mutableStateOf<Boolean?>(null) }
    Box(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 82.dp).clip(RoundedCornerShape(14.dp)).background(p.slip).tap { i.newMemo() }, Alignment.Center) { HandText("＋ 새 메모", 23.sp) }
    if (kr.ocrnote.ui.note.copiedPicture()) { val context = LocalContext.current; val scope = androidx.compose.runtime.rememberCoroutineScope(); Quiet("복사한 그림 붙여넣기", Modifier.fillMaxWidth().padding(top = 8.dp), Glyph.PICTURE, true) { scope.launch { i.stick(context) } } }
    Say(if (i.s.prefs.ties.memoHome) "여기서 쓴 메모는 Home에도 보여요" else "여기서 쓴 메모는 이 판에만 있어요. 설정이나 ⋯에서 바꿀 수 있어요")
    val l = i.s.memos.filter { i.s.free(it) && it.text.isNotBlank() }.sortedByDescending { it.order }
    if (l.isNotEmpty()) { T("쓰던 메모", 15.sp, Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp), weight = FontWeight.Bold); l.take(40).forEach { ThingRow(i, Thing.of(ThingKind.MEMO, it.id, it.title), wide) } }
    T("할 일과 제목", 15.sp, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp), weight = FontWeight.Bold)
    Segments(listOf(ThingKind.TODO to "할 일", ThingKind.TEXT to "제목"), kind, Modifier.padding(vertical = 6.dp)) { kind = it }
    // 키보드가 올라와 자리가 줄면 적는 칸을 통째로 보이는 곳에 둔다
    val seen = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }; var on by remember { mutableStateOf(false) }; val short = kr.itda.ui.LocalSpace.current.let { it.short || it.fold }
    LaunchedEffect(on, short) { if (on) { delay(60); seen.bringIntoView() } }
    Row(Modifier.fillMaxWidth().bringIntoViewRequester(seen).onFocusChanged { on = it.hasFocus }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f).heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(14.dp)).padding(14.dp)) {
            if (text.isEmpty()) T(if (kind == ThingKind.TODO) "할 일을 쓰세요" else "가지나 그룹의 제목", 16.sp, color = p.mut)
            BasicTextField(text, { val x = it.replace("\n", " "); if (i.s.read(x).time != i.s.read(text).time) late = null; text = x }, Modifier.fillMaxWidth().semantics { contentDescription = "내용" }, textStyle = TextStyle(p.ink, 16.sp), cursorBrush = SolidColor(p.tabs[4]))
        }
        Go(null, "놓기", enabled = text.isNotBlank()) { i.place(listOf(i.written(kind, text.trim(), late))); text = "" }
    }
    if (kind == ThingKind.TODO) i.s.read(text, late).takeIf { it.time != null }?.let { g -> Say(kr.itda.ui.cal.todoWhen(g.todo(), i.s.today) + "에 넣어요"); if (g.unsure) kr.itda.ui.cal.Halves(g.time!!) { late = it } }
    if (kind == ThingKind.TODO) Say("여기서 만든 할 일은 Home에도 보여요")
}
/** 새로 쓴 메모와 할 일은 앱의 메모와 할 일이 된다 */
fun IeumState.written(kind: ThingKind, text: String, late: Boolean? = null): Thing = when (kind) {
    ThingKind.MEMO -> s.addMemo(text).let { Thing.of(ThingKind.MEMO, it.id, it.title) }
    ThingKind.TODO -> s.read(text, late).let { g -> if (g.name.isBlank()) g.copy(name = text) else g }.todo().let { s.saveTodo(it); Thing.of(ThingKind.TODO, it.id, it.name) }
    else -> Thing(newId(), ThingKind.TEXT, text)
}

@Composable
private fun ColumnScope.Box1(i: IeumState, wide: Boolean) { val l = i.waiting; Say("아직 어느 판에도 없는 것이에요. 다른 앱에서 공유한 것도 여기에 와요"); if (l.isEmpty()) T("모아 둔 것이 없어요", 15.sp, Modifier.padding(vertical = 8.dp)) else l.forEach { ThingRow(i, it, wide) } }
