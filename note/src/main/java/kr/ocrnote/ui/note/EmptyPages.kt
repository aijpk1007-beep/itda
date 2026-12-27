package kr.ocrnote.ui.note

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.data.Document

/** 쪽 보기에서 여러 쪽을 골라 비운다. Note와 Viewer가 같이 쓴다. [picks]가 null이면 고르는 중이 아니다 */
@Composable
internal fun EmptyBar(doc: Document, model: NotesModel, picks: Set<String>?, modifier: Modifier = Modifier, set: (Set<String>?) -> Unit) {
    val p = LocalPalette.current; val outside = LocalOutside.current
    if (picks == null) { if (!model.locked && doc.sheets.size > 1) TextTap("여러 쪽 비우기", modifier.padding(horizontal = 4.dp), icon = Glyph.ERASER) { set(emptySet()) }; return }
    val can = remember(doc, picks) { doc.sheets.filter { it.strokes.isNotEmpty() || it.marks.isNotEmpty() || it.elements.isNotEmpty() }.map { it.page.id } }
    val kinds = model.ink.erases
    fun go(all: Boolean) { val n = model.emptyPages(picks, all); if (n == 0) outside?.say?.invoke("비울 것이 없어요", null, null) else { outside?.say?.invoke("${n}쪽을 비웠어요", null) { repeat(n) { model.replay(true) } }; set(null) } }
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(if (picks.isEmpty()) "비울 쪽을 누르세요" else "${picks.size}쪽을 골랐어요", 14.sp, Modifier.weight(1f).padding(start = 4.dp), p.mut)
            if (can.isNotEmpty()) TextTap(if (picks.containsAll(can)) "고르기 풀기" else "쓴 쪽 모두", Modifier.padding(horizontal = 6.dp)) { set(if (picks.containsAll(can)) emptySet() else can.toSet()) }
            TextTap("그만", Modifier.padding(horizontal = 6.dp)) { set(null) }
        }
        Row(Modifier.fillMaxWidth().alpha(if (picks.isEmpty()) .4f else 1f), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).background(p.sunB).then(if (picks.isEmpty()) Modifier else Modifier.tap { go(false) }), Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(Glyph.TRASH, 18.dp, p.sun); T(if (kinds.size == Erase.entries.size) "쓴 것 비우기" else kinds.joinToString(", ") { it.label } + "만 비우기", 14.sp, color = p.sun, weight = FontWeight.Bold, lines = 1) }
            Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, p.ln, RoundedCornerShape(12.dp)).then(if (picks.isEmpty()) Modifier else Modifier.tap { go(true) }), Alignment.Center) { T("사진과 표까지 모두", 14.sp, color = p.mut, lines = 1) }
        }
    }
}
/** 고른 쪽의 표시 */
@Composable
internal fun BoxScope.PagePicked(on: Boolean, tint: Color) { val p = LocalPalette.current; Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).clip(CircleShape).background(if (on) tint else p.bg.copy(alpha = .85f)).border(1.5.dp, if (on) tint else p.mut, CircleShape), Alignment.Center) { if (on) Icon(Glyph.OK, 15.dp, p.onAccent, 2.4f) } }
