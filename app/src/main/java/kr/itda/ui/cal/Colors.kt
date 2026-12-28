package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.EventColor
import kr.itda.core.LeaveNames
import kr.itda.core.Tints
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.home.Help
import kr.itda.ui.home.Next
import kr.itda.ui.home.Title
import kr.itda.ui.Glyph
import kr.itda.ui.tap

/** 파스텔 열두 가지를 여섯씩 두 줄로 */
@Composable
fun ColorDots(now: EventColor?, modifier: Modifier = Modifier, onPick: (EventColor) -> Unit) = Column(modifier) {
    val p = LocalPalette.current
    EventColor.entries.chunked(6).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { c ->
                val on = c == now
                Box(Modifier.weight(1f).heightIn(min = 48.dp).tap { onPick(c) }.semantics { contentDescription = c.label; selected = on }, Alignment.Center) {
                    Box(Modifier.size(38.dp).then(if (on) Modifier.border(2.5.dp, p.deep(c), CircleShape) else Modifier), Alignment.Center) { Box(Modifier.size(29.dp).clip(CircleShape).background(p.soft(c))) }
                }
            }
        }
    }
}

/** 근무, 휴가, 출장, 할 일, 공휴일의 색. 위젯과 달력이 함께 쓴다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorSheet(s: CalState) {
    val p = LocalPalette.current; val o = s.prefs
    val keys = Tints.keys(s.book, if (o.official) LeaveNames.often.filter { it !in LeaveNames.hourly } else LeaveNames.simple - "반차")
    var at by remember { mutableStateOf(keys.first().first) }
    fun color(k: Pair<String, kr.itda.core.Tone?>) = Tints.of(k.first, o.tints, k.second)
    Title("색 정하기"); Help("먼저 이름을 누르고 아래에서 색을 고르세요. 위젯과 파스텔 바탕 달력이 이 색을 함께 써요.")
    FlowRow(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        keys.forEach { k ->
            val on = k.first == at
            Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(p.soft(color(k))).border(2.dp, if (on) p.ink else Color.Transparent, RoundedCornerShape(12.dp)).tap { at = k.first }.semantics { selected = on }.padding(horizontal = 14.dp), Alignment.Center) {
                T(k.first, 15.sp, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 1)
            }
        }
    }
    keys.firstOrNull { it.first == at }?.let { k -> ColorDots(color(k)) { s.set(o.copy(tints = o.tints + (k.first to it))) } }
    if (o.tints.isNotEmpty()) Next("처음 색으로", Glyph.UNDO) { s.set(o.copy(tints = emptyMap())) }
    Help("일정의 색은 일정마다 그 창에서 골라요.")
}
