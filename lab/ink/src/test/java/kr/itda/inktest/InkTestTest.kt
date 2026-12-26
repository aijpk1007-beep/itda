package kr.itda.inktest

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InkTestTest {
    private val asked = mutableListOf<(Heard) -> Unit>(); private var fail: String? = null; private var strokes = 0
    private inner class Fake(val answer: String?) : Reader {
        override fun prepare(done: (String?) -> Unit) = done(fail)
        override fun read(s: List<List<Dot>>, width: Float, height: Float, done: (Heard) -> Unit) { strokes = s.size; if (answer == null) asked += done else done(Heard(listOf(answer, "손 인식"), 120)) }
    }
    private val old = MainActivity.make
    @After fun back() { MainActivity.make = old }
    private fun start(a: String?, b: String?) = run { MainActivity.make = { listOf(Fake(a), Fake(b)) }; Robolectric.buildActivity(MainActivity::class.java).setup().get() }
    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun MainActivity.texts() = all(window.decorView).filterIsInstance<TextView>()
    private fun MainActivity.press(t: String) = texts().first { it.text.toString() == t }.performClick()
    private fun MainActivity.has(t: String) = texts().any { t in it.text }
    private fun MainActivity.paper() = all(window.decorView).filterIsInstance<Paper>().single()
    private fun MainActivity.draw(x: Float) {
        val p = paper(); val t = SystemClock.uptimeMillis()
        fun send(a: Int, x: Float, y: Float, at: Long) = MotionEvent.obtain(t, at, a, x, y, 0).let { p.dispatchTouchEvent(it); it.recycle() }
        send(MotionEvent.ACTION_DOWN, x, 200f, t); for (i in 1..12) send(MotionEvent.ACTION_MOVE, x + i * 6, 200f + (i % 5) * 22, t + i * 8); send(MotionEvent.ACTION_UP, x + 72, 220f, t + 110)
    }
    private fun rest() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900))
    private fun MainActivity.shot(n: String) { shadowOf(Looper.getMainLooper()).idle(); val v = window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File("build/shots").apply { mkdirs() }.resolve("$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    @Test fun scoresIgnoreSpaces() { assertEquals(100, score("손인식 테스트", "손 인식테스트")); assertEquals(67, score("손인식", "손인삭")); assertEquals(0, score("손인식", "")); assertEquals(100, score("PDF", "pdf")) }
    @Test fun readsAfterAPauseAndSumsUp() {
        val a = start("손인식", "손민식"); a.shot("empty"); a.draw(100f); a.draw(300f); assertFalse(a.has("100% 맞음")); rest()
        assertEquals(2, strokes); assertTrue(a.has("100% 맞음")); assertTrue(a.has("손민식")); a.shot("read")
        a.press("다음"); assertTrue(a.has("손인식 테스트")); assertEquals(0, a.paper().strokes.size)
        repeat(prompts.size - 2) { a.press("건너뛰기") }; assertTrue(a.has("마음대로 써 보세요")); a.draw(120f); rest(); a.press("결과 보기")
        assertTrue(a.has("획으로 읽기: 평균 100%, 1개 가운데 1개")); assertTrue(a.has("그림으로 읽기: 평균 67%")); assertTrue(a.has("다른 후보까지 보면 1개")); a.shot("result")
        a.press("처음부터 다시"); assertTrue(a.has("1 / ${prompts.size}"))
    }
    @Test fun lateAnswersOfOldWritingAreDropped() {
        val a = start(null, null); a.draw(100f); rest(); val first = asked.toList(); a.press("다음"); assertTrue("아직 읽는 중이면 넘어가지 않는다", a.has("1 / "))
        a.draw(300f); first.forEach { it(Heard(listOf("옛글"), 1)) }; assertFalse(a.has("옛글")); rest(); asked.takeLast(2).forEach { it(Heard(listOf("새글"), 1)) }; assertTrue(a.has("새글"))
    }
    @Test fun saysWhyWhenThePackIsMissing() { fail = "offline"; val a = start("x", "손인식"); assertTrue(a.has("offline")); a.draw(100f); rest(); assertTrue(a.has("한국어 자료가 아직 없어요")); assertTrue(a.has("100% 맞음")); fail = null; a.texts().first { "offline" in it.text }.performClick(); assertTrue(a.has("준비됐어요")) }
}
