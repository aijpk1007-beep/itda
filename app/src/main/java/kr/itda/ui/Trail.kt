package kr.itda.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.YearMonth
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Mode
import kr.ocrnote.ui.note.NotesModel

/** 지금 보는 화면. [key]가 바뀌면 다른 화면으로 간 것이고, 나머지는 돌아왔을 때 되살릴 자리다 */
data class Spot(
    val tab: Int, val note: String? = null, val page: String? = null, val doc: String? = null, val docPage: String? = null,
    val timeline: Boolean = false, val work: Boolean = false, val board: String? = null,
    val side: Int = 0, val home: LocalDate, val day: LocalDate, val month: YearMonth, val mode: Mode = Mode.MONTH, val dayOpen: Boolean = false,
    /** 찾기 화면 */ val find: Int? = null, /** 보던 이음 */ val ieum: String? = null,
) {
    val key: List<Any?> get() = listOf(tab, note.takeIf { tab == 2 }, doc.takeIf { tab == 3 }, timeline && tab != 2, work && tab == 1, board.takeIf { tab < 2 }, find != null, ieum.takeIf { tab == 4 })
    /** 앱을 다시 켰을 때 쓴다. 번호에는 '|'가 없다 */
    fun encode() = listOf(tab, note.takeIf { tab == 2 }.orEmpty(), page.orEmpty(), doc.takeIf { tab == 3 }.orEmpty(), docPage.orEmpty(), if (timeline) 1 else 0, side, home, day, month, mode.name, ieum.takeIf { tab == 4 }.orEmpty()).joinToString("|")
    companion object {
        fun decode(t: String): Spot? = runCatching {
            val l = t.split('|'); fun s(i: Int) = l[i].ifEmpty { null }
            Spot(l[0].toInt().coerceIn(0, 4), s(1), s(2), s(3), s(4), l[5] == "1", side = l[6].toInt(), home = LocalDate.parse(l[7]), day = LocalDate.parse(l[8]), month = YearMonth.parse(l[9]), mode = Mode.valueOf(l[10]), ieum = l.getOrNull(11)?.ifEmpty { null })
        }.getOrNull()
    }
}

/** 문서나 노트를 여닫는 동안에는 null이다. 스쳐 가는 화면을 길로 세지 않는다 */
fun spot(s: CalState, notes: NotesModel, ieum: kr.itda.ui.ieum.IeumState? = null): Spot? {
    val r = notes.reader
    if (s.tab == 2 && notes.busy || s.tab == 3 && !r.home && (r.busy || r.coming != null)) return null
    return Spot(s.tab, notes.document?.note?.id, notes.here, r.bookId.takeIf { !r.home }, r.here, s.timeline, s.workOpen, s.board,
        if (s.prefs.homeTies) 2 else if (s.prefs.homeNotes) 1 else 0, s.home, s.day, s.month, s.mode, s.dayOpen, s.find, ieum?.id)
}

/** 온 길. 뒤로 가기는 언제나 방금 있던 화면으로 간다. 메인탭을 직접 고르면 길을 새로 시작한다 */
class Trail {
    val past = mutableStateListOf<Spot>()
    private var last: Spot? = null
    /** 돌아가는 중인 화면. 거기 닿을 때까지는 길에 더하지 않는다 */
    var aim by mutableStateOf<Spot?>(null)

    fun seen(x: Spot) {
        val was = last; last = x
        aim?.let { if (it.key == x.key) aim = null; return }
        if (was == null || was.key == x.key) return
        past += was
        if (past.size > 40) past.removeAt(0)
    }
    /** 메인탭에서 골랐다 */
    fun restart() { past.clear(); last = null; aim = null }
    fun pop(): Spot? = past.removeLastOrNull()?.also { aim = it }
}

/** 그 화면을 되살린다 */
fun restore(x: Spot, s: CalState, notes: NotesModel, ieum: kr.itda.ui.ieum.IeumState? = null) {
    s.sheet = null; s.finder = null; s.setting = null
    val r = notes.reader
    s.home = x.home; s.day = x.day; s.month = x.month; s.mode = x.mode
    s.set(s.prefs.copy(homeNotes = x.side == 1, homeTies = x.side == 2))
    s.timeline = x.timeline; s.workOpen = x.work; s.board = x.board; s.dayOpen = x.dayOpen; s.find = x.find
    s.tab = x.tab
    if (x.tab == 4 && ieum != null) { if (x.ieum == null) ieum.close() else if (ieum.id != x.ieum) ieum.reopen(x.ieum) }
    val now = notes.document?.note?.id
    if (now != x.note) { if (x.note == null) notes.close() else if (x.tab == 2) notes.openBook(x.note, x.page) }
    if (x.tab == 3) { if (x.doc == null) { if (!r.home) r.toHome() } else if (r.home || r.bookId != x.doc) r.open(x.doc, x.docPage) }
}
