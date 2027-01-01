package kr.itda

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.ocrnote.data.*
import kr.ocrnote.ui.note.NotesModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 폴더 안의 폴더와 정리하기 화면 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ko-rKR-w390dp-h800dp-port-420dpi")
class OrganizeTest {
    @get:Rule val c = createAndroidComposeRule<ComponentActivity>()
    private lateinit var notes: NotesModel
    @org.junit.Before fun warm() {
        val f = java.io.File(c.activity.cacheDir, "warm.jpg"); f.outputStream().use { android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f))
    }
    private fun settle() { repeat(8) { Thread.sleep(30); c.waitForIdle() } }
    private fun shot(name: String) { settle(); c.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().lastIndex] }.captureRoboImage("build/outputs/roborazzi/$name.png") }
    private fun until(what: () -> Boolean) { c.waitUntil(15000) { c.waitForIdle(); what() }; settle() }
    private fun tap(label: String) { c.onAllNodesWithContentDescription(label).onLast().press(); settle() }
    private fun text(t: String) { c.onAllNodesWithText(t).onLast().performClick(); settle() }
    private fun has(label: String) = c.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String, part: Boolean = false) = c.onAllNodesWithText(t, substring = part).fetchSemanticsNodes().isNotEmpty()
    private fun long(label: String) { c.onAllNodesWithContentDescription(label).onFirst().performSemanticsAction(SemanticsActions.OnLongClick); settle() }

    private fun folder(id: String, name: String, position: Int, parent: String? = null, color: Int = 0, pinned: Boolean = false, viewer: Boolean = false) =
        notes.putFolder(Folder(id, name, listOf(0xFF8FB0D6, 0xFF9CC9B8, 0xFFE0A9B2, 0xFFE6CF9A, 0xFFB9ADD9, 0xFFE2B48A)[color].toInt(), position, position + 1L, parent, pinned, viewer))
    private fun open(tab: Int = 2, dark: Boolean = false): CalState {
        val s = Sample.state(); notes = ViewModelProvider(c.activity)[NotesModel::class.java]
        NoteSample.fill(notes); BookSample.fill(c.activity, notes)
        runBlocking(Dispatchers.IO) {
            folder("k", "점검", 0, "f2"); folder("ed", "🎓 교육", 1, "f2", 5); folder("y5", "2025년", 0, "k"); folder("y6", "2026년", 1, "k"); folder("m1", "1월", 0, "y6"); folder("m2", "2월", 1, "y6")
            for (i in 1..4) folder("w$i", "${i}주차", i, "m1")
            listOf("여행", "가계부", "독서 기록", "🍳 요리", "자격증").forEachIndexed { i, t -> folder("x$i", t, i + 2, color = i + 1) }
            listOf("소방 점검표" to "w1", "전기 점검표" to "w1", "승강기 점검표" to "w1", "12월 점검" to null, "장보기" to null).forEachIndexed { i, (t, f) ->
                val n = Note("o$i", t, folderId = f, cover = "none", createdAt = i + 1L, updatedAt = kr.itda.Sample.now.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() - i * 1000L); notes.store.save(Document(n, listOf(Sheet(Page(noteId = n.id, position = 0, paper = Paper.LINED)))))
            }
            folder("vr", "설비", 0, viewer = true); folder("vm", "매뉴얼", 0, "vr", 3, viewer = true); folder("ve", "시험", 1, color = 4, viewer = true)
        }
        c.setContent { ItdaTheme(dark) { App(s, notes) { s.now } } }; c.runOnIdle { s.tab = tab }
        until { hasText("폴더") || has("폴더 접기") || has("파일트리") }; return s
    }
    private fun place(id: String) = notes.let { runBlocking(Dispatchers.IO) { it.store.load(id)!!.note } }
    private fun tidy() { tap("책장 더보기"); text("정리하기"); until { has("정리하기 닫기") } }

    @Test fun `폴더 한 줄에서 깊이 들어가고 한 단계씩 나온다`() {
        open(); shot("fo-line"); assertTrue(has("폴더 업무, 5권")); text("모두 보기"); shot("fo-all"); assertTrue(has("폴더 자격증, 0권")); text("한 줄로")
        tap("폴더 업무, 5권"); shot("fo-in"); for (x in listOf("폴더 점검, 3권", "폴더 2026년, 3권", "폴더 1월, 3권", "폴더 1주차, 3권")) tap(x)
        assertEquals("w1", notes.folder); shot("fo-deep"); assertTrue(hasText("소방 점검표")); tap("지나온 길 모두 보기"); shot("fo-way"); text("점검"); assertEquals("k", notes.folder)
        c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertEquals("f2", notes.folder); c.runOnIdle { c.activity.onBackPressedDispatcher.onBackPressed() }; settle(); assertNull(notes.folder)
        // 고정하면 깊이 있어도 맨 앞에 나온다
        c.runOnIdle { notes.enter("m1") }; settle(); until { has("폴더 1주차, 3권") }; long("폴더 1주차, 3권"); until { hasText("맨 앞에 고정") }; shot("fo-menu"); text("맨 앞에 고정"); until { notes.allFolders().single { it.id == "w1" }.pinned }; c.runOnIdle { notes.enter(null) }; until { has("폴더 1주차, 3권") }; shot("fo-pin")
    }

    @Test fun `들고 다니다가 넣고 바로 넣고 되돌린다`() {
        open(); tidy(); shot("or-root"); tap("12월 점검"); tap("장보기"); assertTrue(hasText("노트 2권 들고 있어요")); assertTrue(hasText("옮길 폴더를 누르세요"))
        for (x in listOf("폴더 업무, 5권", "폴더 점검, 3권", "폴더 2026년, 3권", "폴더 2월, 0권")) tap(x); shot("or-hold"); text("여기에 넣기"); until { place("o3").folderId == "m2" }; assertEquals("m2", place("o4").folderId); shot("or-put")
        // 옆 폴더로 가서 다시 들면 방금 넣은 폴더가 단추로 나온다
        text("2월"); shot("or-side"); text("1월"); tap("폴더 1주차, 3권"); tap("소방 점검표"); shot("or-quick"); text("2026년 › 2월에 바로 넣기"); until { place("o0").folderId == "m2" }
        tap("되돌리기"); until { place("o0").folderId == "w1" }; tap("되돌리기"); until { place("o3").folderId == null && place("o4").folderId == null }
    }

    @Test fun `폴더를 들고 옮기고 만들고 합치고 지운다`() {
        open(); tidy(); tap("폴더 업무, 5권"); tap("폴더 점검, 3권"); tap("폴더 메뉴"); shot("or-menu"); text("폴더 들고 옮기기"); assertTrue(hasText("'점검' 폴더 들고 있어요")); tap("바깥 폴더로"); tap("폴더 여행, 0권"); text("여기에 넣기")
        fun tree() = FolderTree(notes.allFolders())
        until { tree().path("w1") == "여행 › 점검 › 2026년 › 1월 › 1주차" }
        tap("폴더 메뉴"); text("안에 1월~12월 폴더 만들기"); until { tree().of("x0").size == 13 }; shot("or-months")
        tap("폴더 메뉴"); text("다른 폴더와 합치기"); shot("or-merge"); text("가계부"); until { "x0" !in tree() }; assertEquals(13, tree().of("x1").size); assertEquals("가계부 › 점검 › 2026년", tree().path("y6"))
        tap("폴더 메뉴"); text("폴더만 지우기"); until { "x1" !in tree() }; assertEquals("점검 › 2026년", tree().path("y6"))
        repeat(4) { tap("되돌리기"); settle() }; until { tree().path("y6") == "업무 › 점검 › 2026년" }; assertTrue("x0" in tree() && "x1" in tree())
        tap("폴더와 노트 찾기"); c.onAllNodes(hasSetTextAction()).onLast().performTextInput("점검"); settle(); shot("or-find"); c.onAllNodesWithText("소방 점검표").onLast().performClick(); settle(); assertEquals("w1", notes.desk!!.at)
    }

    private class Files(val at: java.io.File) : kr.ocrnote.ui.note.Place {
        override fun folder(name: String) = Files(java.io.File(at, name).also { it.mkdirs() })
        override fun file(name: String, mime: String, write: (java.io.OutputStream) -> Unit) { java.io.File(at, name).outputStream().use(write) }
    }
    @Test fun `폴더를 안의 폴더까지 휴대폰에 저장한다`() {
        open(); val out = java.io.File(c.activity.cacheDir, "out").also { it.deleteRecursively(); it.mkdirs() }; val before = notes.allNotes()
        long("폴더 업무, 5권"); text("휴대폰에 저장"); shot("fo-save"); assertTrue(hasText("노트 5권", true)); assertFalse(hasText("원본만"))
        val f = notes.allFolders().first { it.id == "f2" }; c.runOnIdle { notes.folderSave.start(f, false, true, true) { Files(out) } }
        until { hasText("폴더와 노트 5권을 저장했어요", true) }; shot("fo-saved"); text("확인")
        val made = out.walk().filter { it.isFile }.map { it.relativeTo(out).path }.toList()
        assertEquals("$made", 5, made.count { it.endsWith(".pdf") }); assertEquals(5, made.count { it.endsWith(".ocrnote") }); assertTrue("$made", made.any { it.endsWith("점검/2026년/1월/1주차/소방 점검표.pdf") })
        assertTrue(out.walk().any { it.isDirectory && it.name == "2025년" }); assertTrue(out.walk().filter { it.extension == "pdf" }.all { it.readBytes().take(4) == "%PDF".toByteArray().toList() })
        assertEquals(before, notes.allNotes())
    }

    /** 꾹 누른 뒤 [path]를 따라 끌고, 끝에서 [wait]만큼 머문다 */
    private fun haul(from: Offset, path: List<Pair<Offset, Long>>) {
        c.mainClock.autoAdvance = false; c.onRoot().performTouchInput { down(from) }; c.mainClock.advanceTimeBy(700); var at = from
        for ((to, wait) in path) { c.onRoot().performTouchInput { for (i in 1..8) { advanceEventTime(16); moveTo(at + (to - at) * (i / 8f)) } }; at = to; c.mainClock.advanceTimeBy(wait) }
        c.onAllNodes(isRoot()).onFirst().captureRoboImage("build/outputs/roborazzi/or-drag-${path.size}.png")
        c.onRoot().performTouchInput { up() }; c.mainClock.autoAdvance = true; settle()
    }
    private fun box(label: String) = c.onAllNodesWithContentDescription(label).onFirst().fetchSemanticsNode().boundsInRoot
    @Test fun `끌어서 머물면 들어가고 사이에 놓으면 차례가 바뀐다`() {
        open(); tidy(); haul(box("12월 점검").center, listOf(box("폴더 업무, 5권").center to 60L)); until { place("o3").folderId == "f2" }
        tap("되돌리기"); until { place("o3").folderId == null }
        val dad = box("폴더 업무, 5권").center; haul(box("12월 점검").center, listOf(dad to 1100L, dad + Offset(0f, 4f) to 100L)); until { place("o3").folderId != null }; assertTrue("${place("o3").folderId}", place("o3").folderId in listOf("k", "ed", "f2")); tap("되돌리기"); until { place("o3").folderId == null }
        c.runOnIdle { notes.desk = null; notes.enter(null) }; settle(); tidy()
        val a = box("폴더 여행, 0권"); val b = box("폴더 공부, 1권"); haul(a.center, listOf(Offset(b.center.x, b.top + 6) to 100L)); until { FolderTree(notes.allFolders().filter { !it.viewer }).of(null).first().id == "x0" }
    }

    @Test @Config(qualifiers = "ko-rKR-w1280dp-h800dp-land-320dpi") fun `태블릿 어두운 화면`() {
        val s = open(dark = true); shot("fo-tablet"); tidy(); for (x in listOf("폴더 업무, 5권", "폴더 점검, 3권", "폴더 2026년, 3권", "폴더 1월, 3권")) tap(x); shot("or-tablet")
        c.runOnIdle { notes.desk = null; s.tab = 3; notes.reader.folder = null }; settle(); shot("fo-viewer")
    }
    @Test fun `Viewer는 제 폴더만 쓴다`() {
        open(3); shot("fo-viewer-phone"); assertFalse(has("폴더 업무, 5권")); tap("문서 더보기"); text("정리하기"); until { has("정리하기 닫기") }; shot("or-viewer")
        c.onNodeWithText("펌프 매뉴얼").performClick(); settle(); tap("폴더 설비, 0권"); tap("폴더 매뉴얼, 0권"); text("여기에 넣기")
        until { FolderTree(notes.allFolders()).let { t -> notes.allNotes().any { it.shelfId == "vm" && it.folderId == null } } }; tap("정리하기 닫기"); tap("폴더 설비, 문서 1"); tap("폴더 매뉴얼, 문서 1"); shot("fo-viewer-in"); assertTrue(hasText("펌프 매뉴얼"))
    }

    private fun hold(t: String) { c.onAllNodesWithText(t).onFirst().performTouchInput { longClick() }; settle() }
    @Test fun `별을 누르고 여러 개를 골라 별을 넣고 뺀다`() {
        val s = open(); fun stars() = notes.allNotes().filter { it.favorite }.map { it.id }.toSet()
        val was = notes.allNotes().associate { it.id to it.updatedAt }; val first = stars()
        shot("st-phone"); c.onNodeWithContentDescription("장보기 즐겨찾기").performClick(); until { "o4" in stars() }; assertEquals("즐겨찾기에 넣었어요", s.notice?.text); c.runOnIdle { s.notice!!.undo!!.invoke() }; until { stars() == first }
        hold("장보기"); text("12월 점검"); shot("st-pick"); assertTrue(hasText("2개 고름")); text("즐겨찾기"); until { stars() == first + setOf("o3", "o4") }; assertEquals(was["o3"], notes.allNotes().single { it.id == "o3" }.updatedAt)
        hold("장보기"); text("12월 점검"); text("즐겨찾기 빼기"); until { stars() == first }
        // 폴더에도 별을 단다. 별만 보기에 폴더와 노트가 함께 나온다
        long("폴더 공부, 1권"); text("즐겨찾기"); until { notes.allFolders().single { it.name == "공부" }.favorite }; c.onNodeWithContentDescription("장보기 즐겨찾기").performClick(); until { "o4" in stars() }; tap("즐겨찾기만 보기"); until { has("폴더 공부, 1권") && hasText("장보기") && !hasText("12월 점검") }; shot("st-only"); assertTrue(has("폴더 공부, 1권") && hasText("장보기")); assertFalse(hasText("12월 점검"))
    }
    /** 동그라미를 누른 채 아래로 훑는다. 되돌아오면 풀린다 */
    @Test fun `동그라미를 훑어 여러 개를 고른다`() {
        open(); tap("보기 방식, 지금은 표지"); text("목록"); c.onNodeWithContentDescription("폴더 접기").press(); settle(); hold("12월 점검"); text("12월 점검"); assertTrue(hasText("0개 고름"))
        fun y(t: String) = c.onAllNodesWithText(t).onFirst().fetchSemanticsNode().boundsInRoot.center.y
        val x = 34 * c.density.density; val a = y("12월 점검"); val b = y("장보기"); assertTrue("$a $b", a < b)
        c.onAllNodes(isRoot()).onFirst().performTouchInput { down(androidx.compose.ui.geometry.Offset(x, a)); for (i in 1..12) { advanceEventTime(16); moveTo(androidx.compose.ui.geometry.Offset(x, a + (b - a) * i / 12)) } }; settle(); shot("st-sweep"); assertTrue(hasText("2개 고름"))
        c.onAllNodes(isRoot()).onFirst().performTouchInput { for (i in 1..12) { advanceEventTime(16); moveTo(androidx.compose.ui.geometry.Offset(x, b + (a - b) * i / 12)) }; up() }; settle(); assertTrue(hasText("1개 고름"))
        text("전체"); text("폴더"); shot("st-move"); tap("업무 펼치기"); text("점검"); until { notes.allNotes().single { it.id == "o4" }.folderId == "k" }
    }
    @Test fun `휴대폰은 파일트리가 밀려 나온다`() {
        open(); tap("파일트리 열기"); shot("tr-drawer"); tap("업무 펼치기"); shot("tr-drawer-open"); tap("파일트리 점검, 3개"); assertEquals("k", notes.folder); assertFalse(has("파일트리"))
        tap("파일트리 열기"); tap("휴지통, 0개"); assertTrue(hasText("휴지통이 비었습니다."))
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-320dpi") fun `넓은 화면은 파일트리가 옆에 있고 여러 개를 끌어 넣는다`() {
        open(); shot("tr-wide"); assertTrue(has("파일트리")); assertFalse(has("폴더 접기")); hold("장보기"); text("12월 점검"); assertTrue(hasText("2개 고름"))
        val to = c.onNodeWithContentDescription("파일트리 여행, 0개").fetchSemanticsNode().boundsInRoot.center; val from = c.onAllNodesWithText("장보기").onFirst().fetchSemanticsNode().boundsInRoot.center
        c.mainClock.autoAdvance = false; val root = c.onAllNodes(isRoot()).onFirst(); root.performTouchInput { down(from) }; c.mainClock.advanceTimeBy(700); root.performTouchInput { for (i in 1..10) { advanceEventTime(16); moveTo(from + (to - from) * (i / 10f)) } }; c.mainClock.advanceTimeBy(200)
        root.captureRoboImage("build/outputs/roborazzi/tr-drag.png"); root.performTouchInput { up() }; c.mainClock.autoAdvance = true
        until { notes.allNotes().count { it.folderId == "x0" } == 2 }; tap("파일트리 여행, 2개"); shot("tr-in"); tap("파일트리 접기"); assertFalse(has("파일트리")); shot("tr-shut")
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-land-320dpi") fun `Viewer도 똑같이 고르고 별을 단다`() {
        open(3); shot("tr-viewer"); assertTrue(has("파일트리")); hold("펌프 매뉴얼"); shot("tr-viewer-pick"); text("즐겨찾기"); until { notes.allNotes().single { it.title == "펌프 매뉴얼" }.favorite }
        tap("즐겨찾기만 보기"); assertTrue(hasText("펌프 매뉴얼")); hold("펌프 매뉴얼"); text("휴지통"); if (hasText("지우기")) text("지우기"); until { notes.allNotes().single { it.title == "펌프 매뉴얼" }.trashed }
        tap("휴지통, 1개"); shot("tr-viewer-gone"); hold("펌프 매뉴얼"); text("되돌리기"); until { !notes.allNotes().single { it.title == "펌프 매뉴얼" }.trashed }
    }

    private fun pdf(name: String, pages: Int): android.net.Uri { val f = java.io.File(c.activity.cacheDir, "$name.pdf")
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { d -> repeat(pages) { d.addPage(com.tom_roush.pdfbox.pdmodel.PDPage()) }; if (pages > 0) d.save(f) else f.writeText("깨진 파일") }; return android.net.Uri.fromFile(f) }
    @Test fun `PDF 여러 권을 고른 폴더에 넣는다`() {
        open(3); val r = notes.reader; c.runOnIdle { r.pickedPdfs(listOf(pdf("하나", 2), pdf("둘", 3))) }; settle(); shot("fo-import"); tap("설비 펼치기"); shot("fo-import-in"); text("매뉴얼")
        until { notes.allNotes().count { it.shelfId == "vm" } == 2 }; assertTrue(notes.allNotes().filter { it.shelfId == "vm" }.all { it.folderId == null })
        c.runOnIdle { r.folder = "vm" }; settle(); shot("fo-import-done"); assertTrue(hasText("3쪽"))
        // 깨진 파일이 섞여도 나머지는 들어가고, 다음에는 방금 넣은 폴더가 먼저 나온다
        c.runOnIdle { r.folder = null; r.pickedPdfs(listOf(pdf("셋", 1), pdf("넷", 0))) }; settle(); shot("fo-import-again"); c.onAllNodesWithText("매뉴얼").onFirst().performClick(); until { notes.allNotes().count { it.shelfId == "vm" } == 3 }; until { hasText("2개 가운데 1개를", true) }
    }
}
