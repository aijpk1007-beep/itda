package kr.ocrnote.ui.note

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.data.Page
import kr.ocrnote.core.note.PageScale
import kr.ocrnote.core.note.around
import kr.ocrnote.core.note.decodeArea

private val KnotColor = Color(0xFF2F7A5A)

/** 노트 쪽에서 한 부분을 이은 자리의 고리. 누르면 이은 곳이 나온다. 종이 색에 맞춰 늘 같은 색이다 */
@Composable
internal fun KnotMarks(model: NotesModel, page: Page, scale: PageScale) {
    val outside = LocalOutside.current ?: return; val doc = model.document ?: return
    val parts = outside.parts(doc.note.id, page.id); if (parts.isEmpty()) return
    val density = LocalDensity.current; val size = with(density) { 24.dp.toPx() }; val wide = scale.screen(page.width)
    for (x in parts) {
        val b = decodeArea(x.area).takeIf { it.isNotEmpty() }?.around() ?: continue
        val w = if (x.count > 1) size * 1.55f else size
        // 쪽 밖으로 나가면 눌리지 않으므로 안쪽으로 당긴다
        val left = (scale.screen(b.x + b.w) - w / 2).coerceIn(0f, wide - w); val top = (scale.screen(b.y) - size * .8f).coerceAtLeast(0f)
        Row(Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) }.height(24.dp).widthIn(min = 24.dp).clip(CircleShape).background(KnotColor).tap { x.go() }
            .semantics(mergeDescendants = true) { contentDescription = "${x.text}에 이은 부분" }.padding(horizontal = 5.dp), Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(Glyph.TIE, 14.dp, Color.White); if (x.count > 1) T("${x.count}", 12.sp, color = Color.White, weight = FontWeight.Bold, lines = 1)
        }
    }
}
