package kr.ocrnote.ui.note

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*

/** 손가락으로 누른다. 옆으로 미는 줄에서 가려진 도구는 먼저 보이게 민 다음 누른다 */
fun SemanticsNodeInteraction.press() {
    fun covered(): Boolean {
        val n = fetchSemanticsNode(); val full = n.size; val seen = n.boundsInRoot
        if (seen.width < full.width - 1f || seen.height < full.height - 1f) return true
        // 줄 끝에 걸린 도구는 넘기는 화살표에 가려진다
        val row = generateSequence(n.parent) { it.parent }.firstOrNull { SemanticsProperties.HorizontalScrollAxisRange in it.config } ?: return false
        val axis = row.config[SemanticsProperties.HorizontalScrollAxisRange]; val edge = 40 * n.layoutInfo.density.density; val box = row.boundsInRoot
        return axis.value() < axis.maxValue() && seen.center.x > box.right - edge || axis.value() > 0f && seen.center.x < box.left + edge
    }
    if (!covered()) { performClick(); return }
    if (runCatching { performScrollTo() }.isSuccess) performSemanticsAction(SemanticsActions.OnClick) else performClick()
}
