package kr.itda.sync

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kr.itda.data.EventRow
import kr.itda.data.ViewPrefs
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.home.SheetBody
import kr.itda.ui.settings.LocalSync
import kr.ocrnote.ui.note.NoteSync
import kr.ocrnote.ui.note.NotesModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 설정 창에서 켜고, 다른 기기가 비밀번호로 들어오고, 끄고 지우기까지 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi", application = Application::class)
class SyncTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<Application>(); private val cloud = FakeCloud(); private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main); private val made = ArrayList<Machine>()
    private class Yes : Access { var login = false; override fun permit(): PendingIntent? { if (login) throw Refused.Login(); return null }; override fun back(result: Intent?) = false; override fun forget() {}; override fun token(fresh: Boolean) = "t" }
    private class Plain : Locker { override fun lock(key: ByteArray) = java.util.Base64.getEncoder().encodeToString(key); override fun unlock(text: String): ByteArray? = java.util.Base64.getDecoder().decode(text) }
    private fun machine(n: String) = Machine(app, n, cloud, Vault.make("x", 1000).first).also { made += it }
    private fun sync(m: Machine) = Sync(m.context, scope, { m.rows }, Yes(), cloud, Plain(), rounds = 1000).also { it.attach(NoteSync(NotesModel(app, SavedStateHandle()))) }
    @After fun close() { scope.cancel(); made.forEach { it.close() } }
    private fun settle() { repeat(8) { Thread.sleep(30); c.waitForIdle() } }
    /** 시험의 시계는 저절로 가지 않는다 */
    private fun turn() { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20)); Thread.sleep(20) }
    private fun until(why: String, f: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!f()) { if (System.currentTimeMillis() > end) fail(why); turn() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun hit(t: String) { c.onAllNodesWithText(t).onLast().performScrollTo().performClick(); settle() }
    private fun write(t: String, v: String) { c.onAllNodesWithContentDescription(t).onLast().performTextInput(v); settle() }
    private fun go(f: suspend () -> Unit) { var done = false; scope.launch { f(); done = true }; until("끝나지 않는다") { done } }
    private fun once(y: Sync) = go { y.once() }
    private fun event(m: Machine, id: String, name: String) = runBlocking { m.db.events().change(listOf(EventRow(id, name, 20000, 20000, 540, 600, false, "home", "NONE", false, null, "", "")), emptyList()); Thread.sleep(3) }
    private fun name(m: Machine, id: String) = m.db.openHelper.readableDatabase.query("SELECT name FROM event WHERE id = ?", arrayOf(id)).use { if (it.moveToFirst()) it.getString(0) else null }
    private fun show(y: Sync): CalState { val s = CalState(ViewPrefs(), LocalDateTime.of(2026, 12, 28, 9, 0), {}) {}
        s.sheet = Sheet.Sync; c.setContent { ItdaTheme { CompositionLocalProvider(LocalSync provides y) { Column { s.sheet?.let { SheetBody(s, it) } } } } }; settle(); return s }

    @Test fun `켜고 다른 기기가 들어오고 겹친 것을 고르고 끈다`() {
        val a = machine("a"); val b = machine("b"); val ya = sync(a); val yb = sync(b); event(a, "x", "회의"); assertTrue("켜기 전에는 아무것도 없다", cloud.items.isEmpty())
        show(ya); shot("sync-off"); hit("내 구글 드라이브로 켜기"); until("새 비밀번호") { ya.step == Step.NEW }; settle(); write("새 비밀번호", "sample-word"); write("한 번 더", "sample-wor"); assertTrue(c.onAllNodesWithText("두 비밀번호가 달라요.").fetchSemanticsNodes().isNotEmpty()); write("한 번 더", "d"); shot("sync-new")
        hit("켜기"); until("켜짐") { ya.on }; once(ya); assertNull(ya.halt?.say, ya.halt); assertEquals(1, cloud.list(Kind.HEAD).size); shot("sync-on")
        yb.connect {}; until("비밀번호 묻기") { yb.step == Step.ENTER }; yb.enter("wrong-word"); until("틀림") { yb.trouble != null }; assertEquals("비밀번호가 달라요", yb.trouble); assertEquals(Step.ENTER, yb.step)
        until("쉼") { yb.doing.isEmpty() }; yb.enter("sample-word"); until("들어옴") { yb.on }; once(yb); assertEquals("회의", name(b, "x"))
        event(a, "x", "가 회의"); event(b, "x", "나 회의"); once(yb); once(ya); once(yb); assertEquals("나 회의", name(a, "x")); assertEquals("나 회의", name(b, "x"))
        val y = if (ya.clashes > 0) ya else yb; assertEquals(1, y.clashes); var l: List<Overlap> = emptyList(); go { l = y.overlaps() }; assertEquals("가 회의", l[0].parts[0].third); assertEquals("나 회의", l[0].title)
        if (y === ya) { hit("두 기기에서 함께 고친 것 1개"); settle(); shot("sync-clash"); hit("돌아가기") }
        var done = false; y.swap(l[0]) { done = true }; until("바꿈") { done }; once(y); once(ya); once(yb); assertEquals("가 회의", name(a, "x")); assertEquals("가 회의", name(b, "x"))
        ya.change("next-word") { done = false }; until("비밀번호 바꿈") { !done }; assertEquals(1, cloud.list(Kind.HEAD).size); once(yb); assertNull(yb.halt)
        yb.stop(); event(a, "x", "다음 회의"); once(ya); once(yb); assertEquals("끈 동안에는 받지 않는다", "가 회의", name(b, "x")); yb.connect {}; until("비밀번호 없이 다시 켜진다") { yb.on }; once(yb); assertEquals("다음 회의", name(b, "x"))
        hit("드라이브의 자료 지우기"); shot("sync-wipe"); hit("드라이브에서 지우기"); until("지움") { ya.step == Step.OFF }; assertTrue(cloud.items.isEmpty()); assertEquals("다음 회의", name(a, "x")); once(yb); assertEquals(Halt.WIPED, yb.halt); assertEquals("다음 회의", name(b, "x"))
    }

    @Test fun `끊기면 까닭을 말하고 이어지면 저절로 낫는다`() { val a = machine("a"); val y = sync(a); y.connect {}; until("새로") { y.step == Step.NEW }; y.make("sample-word"); until("켜짐") { y.on }; once(y)
        cloud.fail = { java.net.UnknownHostException() }; once(y); assertEquals(Halt.OFFLINE, y.halt); show(y); shot("sync-offline"); cloud.fail = { Refused.Full() }; once(y); assertEquals(Halt.FULL, y.halt); shot("sync-full"); cloud.fail = null; once(y); assertNull(y.halt) }

    @Test fun `두 기기가 함께 켜도 보관함은 하나다`() { val a = machine("a"); val b = machine("b"); val ya = sync(a); val yb = sync(b); ya.connect {}; yb.connect {}; until("둘 다 새로") { ya.step == Step.NEW && yb.step == Step.NEW }; ya.make("sample-word"); until("켜짐") { ya.on }; yb.make("other-word1"); until("묻기") { yb.step == Step.ENTER }; assertEquals(1, cloud.list(Kind.HEAD).size) }

    @Test fun `켜 두면 누르지 않아도 오가고 손이 닿아 있는 동안에는 기다린다`() { val a = machine("a"); val b = machine("b"); val ya = sync(a); val yb = sync(b); ya.connect {}; until("새로") { ya.step == Step.NEW }; ya.make("sample-word"); until("켜짐") { ya.on }; yb.connect {}; until("묻기") { yb.step == Step.ENTER }; yb.enter("sample-word"); until("들어옴") { yb.on }
        val jobs = listOf(ya, yb).map { y -> scope.launch { y.loop() } }; until("처음 맞춤") { ya.last > 0 && yb.last > 0 }; val n = cloud.list(Kind.ROWS).size; event(a, "x", "회의"); val from = System.nanoTime(); until("저절로 올라감") { cloud.list(Kind.ROWS).size > n }; val took = (System.nanoTime() - from) / 1_000_000; assertTrue("$took", took in 3_000..9_000)
        yb.touch(true); yb.soon(); val end = System.currentTimeMillis() + 1500; while (System.currentTimeMillis() < end) { turn() }; assertNull("손이 닿아 있다", name(b, "x")); yb.touch(false); until("손을 떼면 들어온다") { name(b, "x") == "회의" }; jobs.forEach { it.cancel() } }
}
