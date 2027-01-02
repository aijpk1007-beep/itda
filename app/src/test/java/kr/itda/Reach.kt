package kr.itda

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.ComposeTestRule

/** 옆으로 미는 줄 안에 있어도, 화면을 아래로 내려 가운데쯤에 오게 한다. performScrollTo는 가장 가까운 줄만 민다 */
fun SemanticsNodeInteraction.reach(c: ComposeTestRule): SemanticsNodeInteraction {
    runCatching { performScrollTo() }; c.waitForIdle(); val n = fetchSemanticsNode(); var up = n.parent
    while (up != null && up.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) == null) up = up.parent
    val box = up ?: return this; val by = n.positionInRoot.y - box.positionInRoot.y - box.size.height * .4f
    c.runOnUiThread { box.config[SemanticsActions.ScrollBy].action!!(0f, by) }; c.waitForIdle(); Thread.sleep(300); c.waitForIdle(); return this
}
