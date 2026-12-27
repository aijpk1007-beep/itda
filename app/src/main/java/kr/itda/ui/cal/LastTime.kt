package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.itda.core.Event
import kr.itda.core.Memo
import kr.itda.core.MemoText
import kr.itda.ui.Glyph
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.ownSide
import kr.itda.ui.showEvent
import kr.itda.ui.tap

/** 함께 만든 반복이거나 이름이 같은 앞의 일정 가운데 메모나 이은 것이 남은 것. 가까운 날부터다 */
fun CalState.before(e: Event): List<Event> { val name = e.name.trim(); return if (e.holiday || name.isEmpty()) emptyList() else
    events.filter { it.id != e.id && !it.holiday && it.lastDay < e.day && (it.series != null && it.series == e.series || it.name.trim() == name) && (it.note.isNotBlank() || ties(Target(it.id)).isNotEmpty()) }.sortedWith(compareByDescending<Event> { it.day }.thenByDescending { it.start }) }

/** 지난 메모를 이 일정에 옮긴다. 지난 기록은 그대로 둔다 */
fun CalState.bring(from: Event, to: Event) { val now = event(to.id) ?: return; val t = from.note.trim(); val old = now.note.trim()
    val say = if (now.day == today) "오늘 메모" else "이 일정의 메모"
    if (t in old.split(JOIN)) notice = Notice("이미 ${say}에 있어요") else change("${say}에 옮겼어요", now.copy(note = listOf(old, t).filter { it.isNotEmpty() }.joinToString(JOIN))) }
private const val JOIN = " · "

/** 되풀이하는 일정에서 지난번 기록. 남은 것이 없으면 나오지 않는다 */
@Composable
fun LastTime(s: CalState, e: Event) {
    val past = remember(s.events, s.memos, s.links, e) { s.before(e) }; if (past.isEmpty()) return
    val p = LocalPalette.current; var open by rememberSaveable(e.id) { mutableStateOf(false) }; var at by rememberSaveable(e.id) { mutableStateOf(past[0].id) }
    val x = past.firstOrNull { it.id == at } ?: past[0]
    fun date(d: LocalDate) = (if (d.year != e.day.year) "${d.year}년 " else "") + "${d.monthValue}월 ${d.dayOfMonth}일"
    fun ties(v: Event) = s.ties(Target(v.id))
    Column(Modifier.padding(top = 6.dp, bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.calB)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).tap { open = !open; at = past[0].id }.semantics(mergeDescendants = true) { stateDescription = if (open) "펼침" else "접힘" }.padding(horizontal = 14.dp, vertical = 7.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(Glyph.CLOCK, 20.dp, p.cal)
            Column(Modifier.weight(1f)) {
                T("지난번 ${date(past[0].day)}", 15.sp, color = p.cal, weight = FontWeight.Bold, lines = 1)
                if (!open) T(past[0].note.trim().ifEmpty { ties(past[0]).let { l -> l.firstNotNullOfOrNull { (it as? Memo)?.let { m -> MemoText.preview(m.text).lines().first() } } ?: "이음 ${l.size}" } }, 13.5.sp, color = p.ink, lines = 1)
            }
            Icon(if (open) Glyph.UP else Glyph.DOWN, 18.dp, p.cal)
        }
        if (open) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            if (past.size > 1) Row(Modifier.fillMaxWidth().ownSide().padding(bottom = 6.dp), Arrangement.spacedBy(6.dp)) {
                for (v in past) { val on = v.id == x.id; Box(Modifier.height(44.dp).selectable(on) { at = v.id }, Alignment.Center) { T(date(v.day), 14.sp, Modifier.clip(RoundedCornerShape(11.dp)).background(if (on) p.cal else p.sf).padding(horizontal = 12.dp, vertical = 8.dp), if (on) p.bg else p.ink, FontWeight.Medium, 1) } }
            }
            if (x.note.isNotBlank()) HandText(x.note, 21.sp, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.slip).padding(horizontal = 13.dp, vertical = 9.dp), lines = 6)
            for (two in ties(x).chunked(2)) Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                for (m in two) Box(Modifier.weight(1f)) { TieSpot(s, m, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.sf)) {
                    TieCard(m, Modifier.fillMaxWidth().height(96.dp)); T(if (m is Memo) "메모" else tiedTitle(m), 13.sp, Modifier.padding(horizontal = 10.dp, vertical = 7.dp), lines = 1)
                } }
                if (two.size == 1) Spacer(Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                @Composable fun go(t: String, g: Glyph, lead: Boolean, f: () -> Unit) = Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(13.dp)).background(p.sf).tap(onClick = f), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { if (lead) Icon(g, 18.dp, p.cal); T(t, 14.5.sp, color = p.cal, weight = FontWeight.Bold, lines = 1); if (!lead) Icon(g, 16.dp, p.cal) }
                // 옮길 메모가 있을 때만
                if (x.note.isNotBlank()) go(if (e.day == s.today) "오늘 메모로" else "이 메모로", Glyph.COPY, true) { s.bring(x, e) }
                go("그날 보기", Glyph.RIGHT, false) { s.showEvent(x.id) }
            }
        }
    }
}
