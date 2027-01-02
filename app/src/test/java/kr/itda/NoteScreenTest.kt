package kr.itda

import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertFalse
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.ocrnote.ui.note.NotesModel
import kr.itda.core.Tie
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import androidx.compose.ui.test.*
import org.junit.Assert.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class NoteScreenTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    private fun open(dark: Boolean = false): CalState {
        val s = Sample.state()
        notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes)
        c.setContent { ItdaTheme(dark) { App(s, notes) { s.now } } }
        c.waitUntil(10000) { c.waitForIdle(); c.onAllNodesWithText("전기 공부").fetchSemanticsNodes().isNotEmpty() }
        settle(); return s
    }
    /** 저장소에서 읽는 동안 기다린다 */
    private fun settle() { repeat(12) { Thread.sleep(40); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun ready() = c.waitUntil(10000) { c.waitForIdle(); notes.editingBook && !notes.busy }

    @Test fun `홈의 노트 쪽에서 공책을 열고 돌아온다`() {
        val s = open(); shot("n-home")
        c.onNodeWithContentDescription("전기 공부 이어 하기").performScrollTo().performClick(); ready()
        assertEquals(2, s.tab); shot("n-edit")
        c.onNodeWithContentDescription("뒤로").performClick()
        c.waitUntil(10000) { c.waitForIdle(); !notes.editingBook && s.tab == 0 }
        c.onNodeWithText("이어 하기").assertExists()
    }
    @Test fun `어두운 노트 쪽`() { open(true); shot("n-home-dark") }
    @Test fun `서재`() { val s = open(); c.runOnIdle { s.tab = 2 }; settle(); shot("n-library") }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿`() {
        open(); shot("nt-home"); c.onNodeWithContentDescription("전기 공부 이어 하기").performScrollTo().performClick(); ready(); shot("nt-edit"); assertTrue(notes.editingBook)
    }

    private fun tap(label: String) { c.onNodeWithContentDescription(label).press(); settle() }
    private fun edit() { open(); c.onNodeWithContentDescription("전기 공부 이어 하기").performScrollTo().performClick(); ready(); settle() }

    @Test fun `도구 창들`() {
        edit(); text("펜")
        tap("내 펜 1 볼펜"); shot("n-pen")
        c.onNodeWithText("더 보기").performScrollTo().performClick(); shot("n-pen-more"); c.onNodeWithText("접기").performScrollTo().performClick()
        tap("펜 종류 레이저"); shot("n-laser")
        tap("펜 종류 볼펜"); tap("지우개"); assertTrue(notes.editingBook); tap("지우개"); shot("n-eraser")
        tap("필통"); shot("n-case"); tap("필통")
        tap("넣기"); shot("n-add"); tap("넣기")
        tap("더보기"); shot("n-more")
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 도구 창들`() {
        edit(); tap("내 펜 1 볼펜"); shot("nt-pen"); tap("필통"); shot("nt-case")
        c.onNodeWithText("왼쪽").performClick(); shot("nt-left"); tap("쪽만 크게 보기"); shot("nt-full")
    }

    private fun text(t: String, last: Boolean = true) { c.onAllNodesWithText(t).let { if (last) it.onLast() else it.onFirst() }.performClick(); settle() }
    private fun waitFor(ok: () -> Boolean) = c.waitUntil(10000) { c.waitForIdle(); ok() }
    private val today get() = Target("d")

    @Test fun `일정에 공책을 잇고 그림으로 보고 연다`() {
        val s = open(); s.sheet = Sheet.Attach(today); settle(); shot("t-attach")
        c.onAllNodesWithText("전기 공부").onLast().performScrollTo().performClick(); settle(); shot("t-attach-page"); text("노트 전체"); shot("t-attach-ok"); assertTrue(s.links.isEmpty()); text("잇기")
        val x = s.links.single(); assertEquals("study", x.noteId); assertEquals("d", x.eventId); assertNull(x.pageId); assertNull(s.sheet)
        s.sheet = Sheet.Card("d"); shot("t-card")
        s.sheet = null; s.openTimeline(s.today); shot("t-time"); s.timeline = false
        s.sheet = Sheet.Ties(today); shot("t-ties"); s.sheet = Sheet.Card("d"); settle()
        c.onAllNodesWithText("전기 공부").onLast().performScrollTo().performClick(); ready(); settle()
        assertEquals("d" to "study", s.watching); assertNull(s.sheet); c.onNodeWithContentDescription("전기설비 점검에 이음", substring = true).assertExists(); shot("t-edit")
        tap("더보기"); text("잇기"); shot("t-place"); text("노트 전체"); text("날짜"); shot("t-place-day"); text("내일"); text("잇기")
        assertEquals(2, s.links.size); c.onNodeWithContentDescription("2곳에 이음").performClick(); settle(); shot("t-where"); text("내일")
        assertEquals(0, s.tab); assertEquals(s.today.plusDays(1), s.home); shot("t-day")
    }

    @Test fun `이 쪽만 이으면 그 쪽으로 간다`() {
        val s = open(); edit2(); notes.current = 2; settle()
        tap("잇기"); text("이 쪽"); text("날짜"); text("오늘"); text("잇기")
        val x = s.links.single(); assertEquals(2, x.page); assertEquals("전기 공부 3쪽", x.title); assertEquals(s.today, x.day)
        c.onNodeWithContentDescription("뒤로").performClick(); waitFor { !notes.editingBook }
        c.runOnIdle { s.home = s.today }; settle()
        low("오늘에 이은 것"); c.onAllNodesWithText("전기 공부 3쪽").onLast().performClick(); ready(); settle(); assertEquals(2, notes.current)
    }
    private fun low(t: String) { c.onNodeWithText(t).performScrollTo(); c.onRoot().performTouchInput { swipe(center, androidx.compose.ui.geometry.Offset(centerX, height * .2f), 300) }; settle() }
    private fun edit2() { c.onNodeWithContentDescription("전기 공부 이어 하기").performScrollTo().performClick(); ready(); settle() }

    @Test fun `일정에서 연 공책은 저절로 잇지 않고 단추로 잇는다`() {
        val s = open(); s.sheet = Sheet.Card("d"); settle()
        c.onNodeWithText("노트에 쓰기").performScrollTo().performClick(); ready(); settle()
        // 같은 이름의 공책이 있으면 그것을 연다
        assertEquals("b3", s.watching!!.second); assertTrue(s.links.isEmpty())
        c.runOnIdle { notes.title("전기설비 점검") }; settle(); assertTrue(s.links.isEmpty()); assertNull(s.notice); shot("t-quick")
        tap("전기설비 점검에 잇기"); assertTrue(s.links.isEmpty()); shot("t-quick-ok"); text("잇기")
        assertEquals("d", s.links.single().eventId); text("되돌리기"); assertTrue(s.links.isEmpty())
    }

    @Test fun `이름이 같은 공책이 없으면 새로 만들고 쓰지 않으면 남기지 않는다`() {
        val s = open(); s.sheet = Sheet.Card("h"); settle()
        c.onNodeWithText("노트에 쓰기").performScrollTo().performClick(); waitFor { s.watching != null }; ready(); settle()
        c.onAllNodesWithText("펌프실 순회").onFirst().assertExists(); shot("t-new")
        c.onNodeWithContentDescription("뒤로").performClick(); waitFor { !notes.editingBook }; settle(); assertNull(s.watching)
        assertEquals(6, notes.allNotes().count { it.formId == null })
    }

    @Test fun `원본이 없어지면 알려 주고 되돌리면 돌아온다`() {
        val s = open()
        s.links = listOf(Tie("a", "study", null, 0, "전기 공부", false, 1, "d"), Tie("b", "none", null, 0, "버린 노트", false, 2, "d"))
        notes.update(NoteSample.study.copy(trashed = true)); settle()
        s.sheet = Sheet.Card("d"); settle(); c.onAllNodesWithText("휴지통에 있음").onLast().assertExists(); c.onAllNodesWithText("원본 없음").onLast().assertExists(); shot("t-lost")
        notes.update(NoteSample.study); settle(); c.onAllNodesWithText("휴지통에 있음").assertCountEquals(0)
        s.sheet = null; s.delete(listOf(s.event("d")!!)); assertTrue(s.links.isEmpty()); s.notice!!.undo!!(); assertEquals(2, s.links.size)
    }

    @Test fun `메모를 메모 공책으로 옮기고 되돌린다`() {
        val s = open(); val n = s.memos.size; s.sheet = Sheet.MemoEdit("n1"); settle()
        c.onNodeWithText("메모 노트에 옮기기").performScrollTo().performClick(); waitFor { s.memos.size == n - 1 }; settle()
        val before = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { notes.store.load("b0")!!.sheets.sumOf { it.elements.size } }
        assertEquals(2, before); text("되돌리기"); assertEquals(n, s.memos.size)
        waitFor { kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) { notes.store.load("b0")!!.sheets.sumOf { it.elements.size } } == 1 }
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 이음`() {
        val s = open(); s.links = listOf(Tie("a", "study", null, 0, "전기 공부", false, 1, "d"), Tie("b", "b1", null, 0, "업무 회의", false, 2, null, s.today)); settle(); shot("tt-home")
        s.openTimeline(s.today); shot("tt-time"); s.timeline = false; edit2(); shot("tt-edit"); tap("더보기"); text("잇기"); shot("tt-place")
    }

    // ---- 글쓰기, 옆줄, 공책 속 달력
    private fun fresh(s: CalState) { c.runOnIdle { s.tab = 2; notes.quickNote() }; ready(); settle() }
    private val field get() = c.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onLast()
    /** 한 글자씩 친다 */
    private fun keys(t: String) { t.forEach { field.performTextInput(it.toString()) }; settle() }
    private val body get() = notes.document!!.sheets[notes.current].let(notes::bodyOf)

    @Test fun `휴대폰에서는 바로 글을 치고 저절로 서식이 붙는다`() {
        val s = open(); fresh(s); assertTrue(notes.writing); assertTrue(notes.isSaved)
        keys("# 점검 준비\n1. 도면 확인\n공구 챙기기\n\n[]사진 찍기\n")
        assertEquals("점검 준비\n1. 도면 확인\n2. 공구 챙기기\n☐ 사진 찍기\n☐ ", body!!.text); shot("w-type")
        tap("되돌리기"); assertTrue(body?.text.orEmpty().length < 30); tap("다시 하기"); assertTrue(body!!.text.startsWith("점검 준비"))
        tap("글꼴과 색"); shot("w-letters"); tap("글꼴과 색")
    }

    @Test fun `네모를 누르면 체크된다`() {
        val s = open(); fresh(s); keys("[]사진 찍기"); val y = body!!.y
        c.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onLast().performTouchInput { click(androidx.compose.ui.geometry.Offset(8f, 20f)) }; settle()
        assertEquals("☑ 사진 찍기", body!!.text); assertEquals(y, body!!.y); shot("w-check")
    }

    @Test fun `빗금 메뉴에서 시간 있는 줄을 넣고 일정으로 만든다`() {
        val s = open(); fresh(s); keys("/"); shot("w-slash"); text("시간 있는 줄"); assertTrue(body!!.text, Regex("\\d\\d:00 - \\d\\d:00 ").matches(body!!.text))
        field.performTextReplacement("12월 24일 할 일\n10:00 - 11:30 배관 점검\n14:00 - 15:00 회의"); settle(); shot("w-lines")
        val n = s.events.size; text("일정으로"); shot("w-sheet"); text("일정 2개 넣기")
        assertEquals(n + 2, s.events.size); val made = s.events.filter { it.name == "배관 점검" }.single(); assertEquals(s.today.plusDays(2), made.day); assertEquals(630, made.start + 30)
        // 고르지 않으면 노트는 잇지 않는다
        assertTrue(s.links.isEmpty()); assertNull(s.sheet)
        c.onAllNodesWithText("일정으로").assertCountEquals(0); text("되돌리기"); assertEquals(n, s.events.size)
        text("일정으로"); text("이 노트도 잇기"); text("일정 2개 넣기"); assertEquals(2, s.links.count { it.noteId == notes.document!!.note.id }); text("되돌리기"); assertEquals(n, s.events.size); assertTrue(s.links.isEmpty())
    }

    @Test fun `글로 쓰다가 사진을 누르면 사진을 고른다`() {
        val s = open(); fresh(s); keys("사진 아래")
        val file = java.io.File(c.activity.cacheDir, "p.png"); file.outputStream().use { android.graphics.Bitmap.createBitmap(200, 100, android.graphics.Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(0xff88aa66.toInt()) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        c.runOnIdle { notes.photo(android.net.Uri.fromFile(file)) }; waitFor { notes.document!!.sheets[0].elements.size == 2 && !notes.busy }; settle()
        c.runOnIdle { notes.selected = null }; settle()
        val photo = notes.document!!.sheets[0].elements.first { it.imagePath != null }
        // 쪽 폭 390을 화면 폭에 맞춘다
        val k = c.activity.resources.displayMetrics.widthPixels / 390f
        c.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset((photo.x + photo.w / 2) * k, 124f * density + (photo.y + photo.h / 2) * k)) }; settle()
        assertEquals(photo.id, notes.selected); shot("w-photo")
    }

    @Test fun `목록을 flow로 보낸다`() {
        val s = open(); fresh(s); keys("1. 전원 내리기\n전압 재기"); text("flow로"); shot("w-flow")
        c.onAllNodesWithText("전기설비 점검").onLast().performClick(); settle()
        val e = s.event("d")!!; assertTrue(e.steps.takeLast(2).map { it.text } == listOf("전원 내리기", "전압 재기")); assertEquals(notes.document!!.note.id, s.links.single().noteId)
    }

    @Test fun `쪽을 넘친 글은 다음 쪽으로 이어진다`() {
        val s = open(); fresh(s); val all = (1..60).joinToString("\n") { "줄 $it" }
        field.performTextReplacement(all); settle(); settle()
        val pages = notes.document!!.sheets; assertTrue(pages.size > 1)
        assertEquals(all, pages.mapNotNull { notes.bodyOf(it)?.text }.joinToString("\n")); shot("w-spill")
        tap("되돌리기"); assertEquals(1, notes.document!!.sheets.size); tap("다시 하기"); assertEquals(all, notes.document!!.sheets.mapNotNull { notes.bodyOf(it)?.text }.joinToString("\n"))
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 옆줄과 글쓰기`() {
        val s = open(); edit2(); assertFalse(notes.writing); c.onNodeWithText("최근 고친 노트").assertExists(); shot("wt-side")
        c.onNodeWithContentDescription("다음 날").performClick(); settle(); shot("wt-next"); tap("옆줄"); c.onAllNodesWithText("최근 고친 노트").assertCountEquals(0); tap("옆줄")
        c.runOnIdle { notes.quickNote() }; settle(); c.runOnIdle { notes.startBook("새 노트") }; settle(); waitFor { notes.document?.note?.title == "새 노트" }; settle()
        text("글"); assertTrue(notes.writing)
        field.performTextReplacement("오늘 할 일\n10:00 - 11:30 배관 점검\n• 14:00 - 15:00 회의"); settle(); shot("wt-lines")
        val n = s.events.size; text("일정 2개 넣기"); assertEquals(n + 2, s.events.size); shot("wt-put"); c.onNodeWithText("모두 일정에 있어요").assertExists()
        text("펜"); assertFalse(notes.writing)
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `옆 패널을 접고 편다`() {
        val s = open(); edit2(); val paper = c.onNodeWithTag(notes.document!!.sheets[0].page.id)
        fun at() = paper.fetchSemanticsNode().let { it.positionInRoot to it.size }
        val was = at()
        c.onNodeWithContentDescription("옆 패널 접기").performClick(); settle(); shot("wt-fold")
        c.onAllNodesWithText("최근 고친 노트").assertCountEquals(0); assertEquals(was, at())
        val tab = c.onNodeWithContentDescription("옆 패널 펴기", substring = true); tab.performClick(); settle(); c.onNodeWithText("최근 고친 노트").assertExists()
        assertEquals(was, at())
        // 손잡이를 끌면 너비가 바뀌고, 패널을 오른쪽으로 밀면 접힌다
        val grip = c.onNodeWithContentDescription("옆 패널 접기"); val x = grip.fetchSemanticsNode().boundsInRoot.left
        grip.performTouchInput { swipe(center, center - androidx.compose.ui.geometry.Offset(160f, 0f), 800) }; settle(); shot("wt-wide")
        assertTrue(grip.fetchSemanticsNode().boundsInRoot.left < x - 60f)
        c.onNodeWithText("최근 고친 노트").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(500f, 0f), 200) }; settle()
        c.onAllNodesWithText("최근 고친 노트").assertCountEquals(0); c.onNodeWithContentDescription("옆 패널 펴기", substring = true).assertExists()
    }

    @Test fun `공책 속 달력에서 공책을 찾고 새로 만든다`() {
        val s = open(); edit2(); s.links = listOf(Tie("b", "b1", null, 0, "업무 회의", false, 2, null, s.today.plusDays(1))); settle()
        c.onNodeWithContentDescription("달력에서 노트 찾기", substring = true).performClick(); settle(); shot("w-cal")
        c.runOnIdle { s.finder = s.today.plusDays(1) }; settle(); c.onNodeWithText("이 날에 이음").performClick(); waitFor { notes.document?.note?.id == "b1" }; settle(); assertNull(s.finder)
        c.onNodeWithContentDescription("달력에서 노트 찾기", substring = true).performClick(); settle(); assertEquals(s.today.plusDays(1), s.finder)
        c.onNodeWithText("이 날 새 노트").performScrollTo().performClick(); settle(); waitFor { notes.document?.note?.title?.endsWith("일") == true }; settle(); shot("w-new")
        assertTrue(s.links.any { it.noteId == notes.document!!.note.id && it.day == s.today.plusDays(1) })
    }
    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 공책 속 달력`() { val s = open(); edit2(); c.onNodeWithContentDescription("달력에서 노트 찾기", substring = true).performClick(); shot("wt-cal"); assertTrue(s.finder != null) }
}
