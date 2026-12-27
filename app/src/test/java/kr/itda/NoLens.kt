package kr.itda

import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** 시험 환경에는 화면을 확대해 주는 창이 없다. 뜬 자리만 센다 */
@Implements(android.widget.Magnifier::class)
class NoLens {
    @Implementation fun show(x: Float, y: Float) { shown++ }
    @Implementation fun show(x: Float, y: Float, wx: Float, wy: Float) { shown++ }
    @Implementation fun update() {}
    @Implementation fun dismiss() {}
    companion object { var shown = 0 }
}
