package kr.ocrnote.ui.note

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap

/** 이 노트나 문서가 어디에 속하는지 보이는 이름표. 안 이었으면 작은 고리만 있고 누르면 이을 곳을 고른다. 이었으면 누를 때 그리로 간다 */
@Composable
internal fun TieLabel(tied: Tied?, modifier: Modifier = Modifier, high: Dp = 44.dp, /** 함께 연 일정. 아직 안 이었으면 바로 이을 수 있게 이름을 보인다 */ quick: String? = null, /** 자리가 좁으면 그림만 */ bare: Boolean = false, tie: () -> Unit) {
    val p = LocalPalette.current
    val say = if (tied == null) (if (quick != null) "${quick}에 잇기" else "잇기") else "${if (tied.count > 1) "${tied.count}곳" else tied.text}에 이음"
    Row(modifier.height(high).clip(RoundedCornerShape(if (high < 40.dp) 10.dp else 13.dp)).then(if (tied == null && quick != null) Modifier.border(1.5.dp, p.cal, RoundedCornerShape(if (high < 40.dp) 10.dp else 13.dp)) else if (bare && tied == null) Modifier else Modifier.background(p.calB)).tap { if (tied == null) tie() else tied.go() }.semantics(mergeDescendants = true) { contentDescription = say }.widthIn(min = high).padding(horizontal = 9.dp), Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Icon(Glyph.TIE, if (high < 40.dp) 17.dp else 20.dp, p.cal)
        if (tied == null && quick != null) T("이 일정에 잇기", if (high < 40.dp) 13.sp else 14.sp, Modifier.weight(1f, false), p.cal, FontWeight.Medium, 1)
        if (tied != null && !bare) T(if (tied.count > 1) "${tied.count}" else tied.text, if (high < 40.dp) 13.sp else 14.sp, Modifier.weight(1f, false), p.cal, FontWeight.Bold, 1)
    }
}
