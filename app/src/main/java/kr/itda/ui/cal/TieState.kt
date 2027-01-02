package kr.itda.ui.cal

import kr.itda.core.on
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import kr.itda.core.Board
import kr.itda.core.Spot
import kr.itda.core.Event
import kr.itda.core.Flow
import kr.itda.core.MAX_STEPS
import kr.itda.core.Memo
import kr.itda.core.MemoGuess
import kr.itda.core.MemoText
import kr.itda.core.Step
import kr.itda.core.nearDay
import kr.itda.core.Tie
import kr.itda.core.Place
import kr.itda.core.Tied
import kr.itda.core.StepKind
import kr.itda.core.clock
import kr.itda.data.ViewPrefs
import kr.ocrnote.ui.note.UseFor

/** 메모와 이음, 일정이나 날짜의 이음 판, 일정용 사본 */
@Stable
open class TieState(prefs: ViewPrefs, now: LocalDateTime, savePrefs: (ViewPrefs) -> Unit, change: (Change) -> Unit) : CalCore(prefs, now, savePrefs, change) {
    // ---- 모아 둔 링크
    fun url(id: String?) = if (id == null) null else urls.firstOrNull { it.id == id }
    /** 이미 담은 주소면 그 링크 */
    fun kept(u: String) = kr.itda.core.Links.key(u).let { k -> urls.firstOrNull { kr.itda.core.Links.key(it.url) == k } }
    /** 담는다. 이미 담은 주소면 있는 것을 돌려준다 */
    fun keepUrl(name: String, u: String, tag: String = ""): kr.itda.core.Link = kept(u) ?: kr.itda.core.Link(UUID.randomUUID().toString(), name.trim().take(kr.itda.core.Links.LONG).ifEmpty { kr.itda.core.Links.host(u) }, u, tag, false, System.currentTimeMillis()).also { apply(Change(urls = listOf(it))) }
    fun setUrl(x: kr.itda.core.Link) { if (url(x.id) != null && url(x.id) != x) apply(Change(urls = listOf(x))) }
    /** 링크를 뺀다. 일정에 이어 둔 것도 함께 풀리고, 되돌리면 함께 돌아온다 */
    fun dropUrl(x: kr.itda.core.Link) { sheet = null; doing("링크를 뺐어요", Change(urlsGone = listOf(x.id), tiesGone = links.filter { it.linkId == x.id }.map { it.id })) }
    /** 이 링크를 이은 곳 */
    fun spotsOf(x: kr.itda.core.Link) = links.filter { it.linkId == x.id && (it.eventId == null || known(it.eventId)) }
    /** 이름표. 다른 기기에서 온 링크에만 있는 것은 뒤에 붙는다 */
    val tags: List<String> get() = (prefs.linkTags + urls.map { it.tag }.filter { it.isNotEmpty() }.sorted()).distinct()
    fun addTag(t: String): String? { val n = t.trim().take(10); if (n.isEmpty()) return null; if (n !in tags) set(prefs.copy(linkTags = tags + n)); return n }
    /** 이름표의 이름을 바꾼다. 붙어 있던 링크도 함께 바뀐다 */
    fun renameTag(old: String, new: String) { val n = new.trim().take(10); if (n.isEmpty() || n == old) return; if (n in tags) { notice = Notice("같은 이름표가 있어요"); return }
        set(prefs.copy(linkTags = tags.map { if (it == old) n else it })); urls.filter { it.tag == old }.takeIf { it.isNotEmpty() }?.let { l -> apply(Change(urls = l.map { it.copy(tag = n) })) } }
    fun dropTag(t: String) { val was = tags; val l = urls.filter { it.tag == t }; set(prefs.copy(linkTags = was - t)); if (l.isNotEmpty()) apply(Change(urls = l.map { it.copy(tag = "") }))
        notice = Notice("이름표를 지웠어요. 링크는 그대로예요") { set(prefs.copy(linkTags = was)); if (l.isNotEmpty()) apply(Change(urls = l.mapNotNull { o -> url(o.id)?.copy(tag = t) })) } }

    // ---- 메모와 이음
    fun free(m: Memo) = m.eventId == null || !known(m.eventId)
    /** 이음이 걸린 곳이 아직 있는지 */
    protected fun known(id: String?) = id != null && (event(id) != null || todo(id) != null || id.startsWith("leave:"))
    /** 이음이 걸린 곳의 이름 */
    fun nameOf(id: String?): String? = event(id)?.let { "${nearDay(it.day, today)} ${it.name}" } ?: todo(id)?.name ?: id?.takeIf { it.startsWith("leave:") }?.drop(6)
    /** 오늘은 아직 잇지 않은 메모 모두, 다른 날은 그날 쓴 것 */
    fun slips(d: LocalDate) = memos.filter { free(it) && it.day == null && (d == today || it.written == d) }.sortedByDescending { it.order }
    /** 더 이은 메모는 그 자리에 있는 메모로 보인다 */
    fun ties(t: Target): List<Tied> = (memos.filter { if (t.eventId != null) it.eventId == t.eventId else free(it) && it.day == t.day } + links.filter { it.at(t) }.mapNotNull { x -> if (x.memoId == null) x else memo(x.memoId)?.copy(eventId = x.eventId, day = x.day, order = x.order) }).sortedBy { it.order }.distinctBy { it.id }
    protected fun Tie.at(t: Target) = to == null && if (t.eventId != null) eventId == t.eventId else to == null && eventId == null && day == t.day
    /** 메모를 더 이은 것 가운데 이 자리의 것 */
    protected fun extra(m: Memo) = links.firstOrNull { it.memoId == m.id && it.to == null && it.eventId == m.eventId && it.day == m.day }
    /** 달력 칸에 모이는 메모 */
    fun memosOn(d: LocalDate) = memos.filter { free(it) && (it.day ?: it.written) == d }.sortedBy { it.order }

    /** 그날 쓰고 아직 잇지 않은 메모. 날짜에 이은 것은 '이 날'에 있다 */
    fun wrote(d: LocalDate) = memosOn(d).filter { it.day == null }

    fun addMemo(text: String): Memo {
        val m = Memo(UUID.randomUUID().toString(), text, today, System.currentTimeMillis(), day = home.takeIf { it > today })
        apply(Change(memos = listOf(m)))
        if (m.day != null) notice = Notice("${nearDay(home, today)} 목록의 '이 날'에 두었어요")
        return m
    }
    fun saveMemo(id: String, text: String) {
        val m = memo(id) ?: return
        if (text.isBlank()) dropMemo(m, "빈 메모를 지웠어요") else if (text != m.text) apply(Change(memos = listOf(m.copy(text = text))))
    }
    /** 메모 공책으로 옮긴 뒤 쪽지를 뗀다 */
    fun moved(m: Memo, undo: () -> Unit) { dropMemo(m, "메모 노트에 옮겼어요"); val back = notice?.undo; notice = Notice("메모 노트에 옮겼어요") { undo(); back?.invoke() } }
    fun dropMemo(m: Memo, say: String = "메모를 지웠어요") { val more = links.filter { it.memoId == m.id }; sheet = null; doing(if (more.isEmpty()) say else "$say. ${more.size + if (free(m) && m.day == null) 0 else 1}곳에서 모두 없어졌어요", Change(memosGone = listOf(m.id), tiesGone = more.map { it.id })) }
    fun tie(x: Tied, t: Target) {
        sheet = null
        val to = nameOf(t.eventId)
        when (x) {
            // 더 이은 자리를 옮기면 그 자리만 옮긴다
            is Memo -> extra(x)?.let { doing("${to ?: nearDay(t.day!!, today)}에 옮겼어요", Change(ties = listOf(it.copy(eventId = t.eventId, day = t.day)))) } ?: doing(to?.let { "${it}에 이었어요" } ?: "${nearDay(t.day!!, today)}에 두었어요", Change(memos = listOf(x.copy(eventId = t.eventId, day = t.day))))
            is Tie -> if (tied(x, t)) notice = Notice("이미 이어져 있어요") else doing("${to ?: nearDay(t.day!!, today)}에 이었어요", Change(ties = listOf(x.copy(eventId = t.eventId, day = t.day))))
        }
        event(t.eventId)?.let(::open)
    }
    /** 고른 사진을 한꺼번에 잇는다 */
    /** 다른 앱에서 공유한 사진과 함께 쓴 메모. 화면은 옮기지 않는다 */
    fun takePhotos(l: List<Tie>, t: Target, m: Memo?) = apply(Change(memos = listOfNotNull(m), ties = l.map { it.copy(eventId = t.eventId, day = t.day) }))
    fun tiePhotos(l: List<Tie>, t: Target) {
        val e = event(t.eventId); if (l.isEmpty() || !known(t.eventId) && t.day == null) return
        sheet = null
        doing("${nameOf(t.eventId) ?: nearDay(t.day!!, today)}에 사진 ${l.size}장을 이었어요", Change(ties = l.map { it.copy(eventId = t.eventId, day = t.day) }))
        if (e != null && board == null) open(e)
    }
    fun tied(x: Tie, t: Target) = links.any { it.at(t) && it.same(x) }
    /** 자료 고르는 창에서 누를 때마다 잇고 푼다 */
    fun toggleTie(x: Tie, t: Target) {
        val old = links.filter { it.at(t) && it.same(x) }
        apply(if (old.isEmpty()) Change(ties = listOf(x.copy(eventId = t.eventId, day = t.day))) else Change(tiesGone = old.map { it.id }))
    }
    /** 꾹 누르기 안내. 써 본 적이 없으면 앱을 두 번 켤 때까지 보인다 */
    var tieHint by mutableStateOf(prefs.tieHints < 2); private set
    fun tiesSeen() { if (tieHint && !hinted) { hinted = true; set(prefs.copy(tieHints = prefs.tieHints + 1)) } }
    private var hinted = false
    fun knowsTies() { if (tieHint) { tieHint = false; set(prefs.copy(tieHints = 2)) } }
    /** 자료 고르는 창에서 이어 둔 것을 켜고 끈다. 창을 닫지 않는다 */
    fun toggle(x: Tied, t: Target) = when (x) {
        is Memo -> { val m = memo(x.id) ?: x; val more = extra(m.copy(eventId = t.eventId, day = t.day)); apply(if (more != null) Change(tiesGone = listOf(more.id)) else Change(memos = listOf(if (ties(t).any { it.id == x.id }) m.copy(eventId = null, day = null) else m.copy(eventId = t.eventId, day = t.day)))) }
        is Tie -> toggleTie(x, t)
    }
    fun untie(x: Tied) = when (x) {
        is Memo -> doing("이음을 풀었어요. 메모는 그대로예요", extra(x)?.let { Change(tiesGone = listOf(it.id)) } ?: Change(memos = listOf(x.copy(eventId = null, day = null))))
        is Tie -> doing(if (x.photo) "사진을 뺐어요" else "이음을 풀었어요. 자료는 그대로예요", Change(tiesGone = listOf(x.id)))
    }
    /** 이 공책이나 쪽이 이어진 곳. 지운 일정은 뺀다 */
    fun places(noteId: String, pageId: String? = null) = around(noteId, pageId).distinctBy { it.id }.sortedBy { it.day ?: event(it.eventId)?.day }
    /** 이 자리에서 본 이음. 다른 곳에서 여기로 이은 것은 뒤집어서 넣는다 */
    private fun around(noteId: String, pageId: String?) = links.filter { it.place.on(noteId, pageId) && (it.eventId == null || known(it.eventId)) } + links.mapNotNull { it.flip() }.filter { it.place.on(noteId, pageId) && (it.to!!.noteId.removePrefix(Tie.MEMO).let { m -> m == it.to!!.noteId || memo(m) != null }) }

    // ---- 한 자료를 여러 곳에 잇기
    /** 이음의 가운데. 여러 곳에 이은 자료 자신이다. [x]는 저장된 이음이다 */
    fun mates(x: Tie): List<Tie> = links.filter { it.same(x) && (it.eventId == null || known(it.eventId)) }.sortedBy { it.order }
    /** 메모가 맨 처음 놓인 곳도 센다 */
    fun home(x: Tie): Tie? = memo(x.memoId)?.takeIf { !free(it) || it.day != null }?.let { m -> Tie.of(m).copy(id = "home", eventId = m.eventId.takeIf { !free(m) }, day = m.day.takeIf { free(m) }) }
    fun spots(x: Tie): List<Tie> = listOfNotNull(home(x)) + mates(x)
    fun count(x: Tie) = spots(x).size
    /** 문서나 노트의 자리에 잇는다 */
    fun tie(x: Tie, to: Place) {
        sheet = null
        val name = to.title
        if (x.place == to || links.any { it.same(x) && it.to == to } || links.any { it.place == to && it.to == x.place }) { notice = Notice("이미 이어져 있어요"); return }
        doing("${name}에 이었어요", Change(ties = listOf(x.copy(id = x.id.takeIf { i -> i.isNotEmpty() && links.none { it.id == i } } ?: UUID.randomUUID().toString(), eventId = null, day = null, to = to, order = System.currentTimeMillis()))))
    }
    /** 옮긴 글([x])과 원래 자리를 잇고, 되돌리는 일을 돌려준다. 알림은 부르는 쪽이 띄운다 */
    fun settle(x: Tie, to: Place): () -> Unit { val t = x.copy(id = UUID.randomUUID().toString(), to = to, order = System.currentTimeMillis()); apply(Change(ties = listOf(t))); return { apply(Change(tiesGone = listOf(t.id))) } }
    /** 메모를 두고 한 곳 더 잇는다. 아직 아무 데도 없으면 그곳에 둔다 */
    fun more(m: Memo, t: Target) {
        if (free(m) && m.day == null) return tie(m, t)
        if (ties(t).any { it.id == m.id }) { sheet = null; notice = Notice("이미 이어져 있어요"); return }
        tie(Tie.of(m).copy(id = UUID.randomUUID().toString(), order = System.currentTimeMillis()), t)
    }
    /** 이미 이은 것을 다른 곳으로 옮긴다 */
    fun shift(x: Tie, t: Target) { sheet = null; if (tied(x, t)) notice = Notice("이미 이어져 있어요") else doing("${nameOf(t.eventId) ?: nearDay(t.day!!, today)}에 옮겼어요", Change(ties = listOf(x.copy(eventId = t.eventId, day = t.day, to = null)))) }
    fun shift(x: Tie, p: Place) { sheet = null; if (x.place == p) notice = Notice("같은 자리예요") else doing("${p.title}에 옮겼어요", Change(ties = listOf(x.copy(eventId = null, day = null, to = p)))) }
    /** 이 자리에서만 푼다 */
    fun untieAt(x: Tie) { if (x.id == "home") memo(x.memoId)?.let { doing("여기서만 풀었어요. 다른 곳에는 남아 있어요", Change(memos = listOf(it.copy(eventId = null, day = null)))) } else doing(if (count(links.firstOrNull { it.id == x.id } ?: x) > 1) "여기서만 풀었어요. 다른 곳에는 남아 있어요" else "이음을 풀었어요. 자료는 그대로예요", Change(tiesGone = listOf(x.id))) }
    /** 이음을 모두 푼다. 자료는 그대로다 */
    fun untieAll(x: Tie) { val l = mates(x); val m = memo(x.memoId)?.takeIf { home(x) != null }; doing("${l.size + if (m == null) 0 else 1}곳의 이음을 풀었어요. ${if (x.memoId != null) "메모" else "자료"}는 그대로예요", Change(memos = listOfNotNull(m?.copy(eventId = null, day = null)), tiesGone = l.map { it.id })) }

    /** 쪽 위에 보일 고리 하나. [hub]는 가운데 자료이고 [here]는 이 자리로 온 이음이다. 이 자리가 가운데면 null이다 */
    class Knot(val hub: Tie, val here: Tie?, val area: String?, val page: Int, val count: Int)
    /** 이 문서나 쪽의 고리들. 같은 자료는 하나로 모은다 */
    fun knots(noteId: String, pageId: String? = null): List<Knot> {
        val own = links.filter { it.place.on(noteId, pageId) && (it.eventId == null || known(it.eventId)) }.distinctBy { Triple(it.noteId, it.pageId, it.area) }.map { Knot(it, null, it.area, it.page, count(it)) }
        val come = links.filter { x -> x.to?.on(noteId, pageId) == true && (x.memoId == null || memo(x.memoId) != null) }.map { Knot(it, it, it.to!!.area, it.to!!.page, count(it)) }
        return (own + come).sortedBy { it.page }
    }
    /** 오늘 일정과 오늘 날짜에 이어 둔 문서. 일정 차례다 */
    fun booksToday(): List<Tie> { val e = on(today).map { it.id }; return links.filter { it.textbook && !it.photo && if (it.eventId == null) it.day == today else it.eventId in e }.sortedBy { e.indexOf(it.eventId).let { i -> if (i < 0) 99 else i } }.distinctBy { it.noteId to it.pageId } }
    fun placeName(x: Tie) = x.to?.let { p -> memo(p.noteId.removePrefix(Tie.MEMO))?.title?.ifBlank { "메모" } ?: p.title } ?: nameOf(x.eventId) ?: x.day?.let { nearDay(it, today) }.orEmpty()
    /** 이어진 일정이나 날로 간다 */
    fun goTo(x: Tie) {
        x.to?.let { p -> sheet = null; memo(p.noteId.removePrefix(Tie.MEMO))?.let { sheet = Sheet.MemoEdit(it.id); return }; opening = p; return }
        todo(x.eventId)?.let { sheet = Sheet.TodoEdit(it.id); return }
        val e = event(x.eventId); val d = e?.day ?: x.day ?: return
        sheet = null; timeline = false; board = null; tab = 0; select(d); e?.let(::open)
    }
    /** 메모의 줄을 flow에 넣고 메모는 이음으로 남긴다 */
    /** 열어 달라고 한 문서나 노트의 자리. 앱이 열고 비운다 */
    var opening by mutableStateOf<Place?>(null)
    fun intoFlow(m: Memo, e: Event) {
        val lines = MemoText.steps(m.text); val to = Flow.append(e.steps, lines); val n = to.size - e.steps.size
        if (n == 0) { notice = Notice(if (e.steps.size >= MAX_STEPS) "한 일정에 여덟 줄까지 넣을 수 있어요" else "이미 flow에 있어요"); return }
        sheet = null
        doing("${nearDay(e.day, today)} ${e.name} flow에 " + (if (n < lines.size) "${lines.size}줄 중 " else "") + "${n}줄 넣었어요", Change(listOf(e.copy(steps = to)), memos = if (ties(Target(e.id)).any { it.id == m.id }) emptyList() else listOf((memo(m.id) ?: m).copy(eventId = e.id, day = null))))
        open(e)
    }
    private fun stepsOf(x: Tied) = if (x is Memo) MemoText.steps(x.text) else listOf(Step(x.title.take(kr.itda.core.MAX_STEP_TEXT), StepKind.CHECK))
    fun intoFlow(x: Tied, e: Event) {
        if (x is Memo) return intoFlow(x, e)
        if (e.steps.size >= MAX_STEPS) { notice = Notice("한 일정에 여덟 줄까지 넣을 수 있어요"); return }
        sheet = null; doing("flow에 넣었어요", Change(listOf(e.copy(steps = Flow.append(e.steps, stepsOf(x)))))); open(e)
    }
    fun inFlow(m: Tied, e: Event) = stepsOf(m).let { l -> l.isNotEmpty() && l.all { x -> e.steps.any { it.text == x.text } } }
    fun outOfFlow(m: Tied, e: Event) {
        val names = stepsOf(m).map { it.text }
        doing("flow에서 뺐어요. 이음은 그대로예요", Change(listOf(e.copy(steps = Flow.without(e.steps, e.steps.indices.filterTo(HashSet()) { e.steps[it].text in names })))))
    }
    fun eventFrom(m: Memo, tie: Boolean, flow: Boolean = false) {
        sheet = null
        create(MemoGuess.day(m.text, today)?.takeIf { it >= today } ?: m.day ?: today)
        draft = draft?.let { it.copy(event = it.event.copy(name = m.title.take(40), steps = if (flow) Flow.append(emptyList(), MemoText.steps(m.text)) else emptyList()), memoId = m.id, tie = tie) }
    }

    fun eventFrom(x: Tie) {
        sheet = null
        create(today)
        draft = draft?.copy(material = x)
    }

    // ---- 이음 판
    fun openBoard(id: String) { sheet = null; board = id }
    fun openBoard(t: Target) = openBoard(boardId(t))
    /** 날짜의 판은 일정 번호 대신 `day:`와 날짜를 쓴다 */
    fun boardId(t: Target) = t.eventId ?: "day:${t.day!!.toEpochDay()}"
    fun boardTarget(id: String) = if (id.startsWith("day:")) Target(day = LocalDate.ofEpochDay(id.removePrefix("day:").toLong())) else Target(id)
    /** 서랍에서 끌어 놓은 자료. 이으면서 놓은 자리도 적는다 */
    fun drop(x: Tie, t: Target, at: Spot?) {
        if (tied(x, t)) { notice = Notice("이미 판에 있어요"); return }
        val b = boardOf(boardId(t)) ?: Board(boardId(t))
        doing("${x.title}, 판에 놓았어요", Change(ties = listOf(x.copy(eventId = t.eventId, day = t.day, to = null)), boards = if (at == null) emptyList() else listOf(b.put(x.id, at))))
    }
    /** 이은 것의 차례를 바꾼다. 일정 창과 판에서 같은 차례로 보인다 */
    fun reorder(t: Target, id: String, to: Int) {
        val old = ties(t); val from = old.indexOfFirst { it.id == id }; if (from < 0 || to !in old.indices || from == to) return
        val new = old.toMutableList().apply { add(to, removeAt(from)) }
        val slots = old.map { it.order }.let { l -> if (l.toSet().size == l.size) l else l.indices.map { l.first() + it } }
        val moved = new.zip(slots).filter { (x, o) -> x.order != o }
        apply(Change(memos = moved.mapNotNull { (x, o) -> (x as? Memo)?.takeIf { extra(it) == null }?.let { memo(it.id)!!.copy(order = o) } },
            ties = moved.mapNotNull { (x, o) -> (x as? Tie)?.copy(order = o) ?: (x as? Memo)?.let(::extra)?.copy(order = o) }))
    }
    fun boardOf(id: String) = boards.firstOrNull { it.eventId == id }
    fun saveBoard(b: Board) { if (b != boardOf(b.eventId)) apply(Change(boards = listOf(b))) }
    fun tidyBoard(b: Board) { val old = boardOf(b.eventId); saveBoard(b); if (old != null) notice = Notice("가지런히 놓았어요") { saveBoard(old) } }
    /** 판에서 바로 쓴 메모 */
    fun memoOnBoard(id: String) { val t = boardTarget(id); val m = Memo(UUID.randomUUID().toString(), "", today, System.currentTimeMillis(), eventId = t.eventId, day = t.day); apply(Change(memos = listOf(m))); sheet = Sheet.MemoEdit(m.id, true) }

    // ---- 일정용 사본
    private fun useOf(e: Event) = nearDay(e.day, today).let { d -> UseFor(e.id, e.id, e.day, e.name, "$d ${e.name}", if (e.allDay) d else "$d ${clock(e.start)}") }
    private fun useOf(d: LocalDate) = UseFor("D$d", null, d, "", nearDay(d, today), nearDay(d, today))
    /** 오늘 날짜와 아직 지나지 않은 일정 */
    fun uses(): List<UseFor> = listOf(useOf(today)) + events.filter { !it.holiday && !past(it) && it.lastDay >= today }.sortedWith(compareBy({ it.day }, { it.start })).take(14).map(::useOf)
    fun useOfCopy(id: String): UseFor? = links.filter { it.noteId == id }.firstNotNullOfOrNull { x -> event(x.eventId)?.let(::useOf) ?: x.day?.takeIf { x.eventId == null }?.let(::useOf) }
    /** 이 양식을 지금 쓴다면 어느 일정인지. 함께 연 일정, 이어 둔 일정 가운데 가장 가까운 것 */
    fun nextUse(form: String, copies: List<String>): UseFor? {
        val ids = copies + form
        event(reading?.takeIf { it.second in ids }?.first)?.let { return useOf(it) }
        return links.filter { it.noteId in ids }.mapNotNull { event(it.eventId) }.distinctBy { it.id }.filter { !past(it) && it.lastDay >= today }.minWithOrNull(compareBy({ it.day }, { it.start }))?.let(::useOf)
    }
    /** 사본을 잇고, 같은 일정에 있던 양식의 이음은 뺀다. 되돌리는 일을 돌려준다 */
    fun tieCopy(u: UseFor, form: String, copy: Tie): () -> Unit {
        val t = if (u.eventId != null) Target(u.eventId) else Target(day = u.day)
        val old = links.filter { it.at(t) && it.noteId == form }; val x = copy.copy(eventId = t.eventId, day = t.day)
        apply(Change(ties = listOf(x), tiesGone = old.map { it.id }))
        return { apply(Change(ties = old, tiesGone = listOf(x.id))) }
    }
    fun untieCopy(copy: String, form: Tie): () -> Unit {
        val old = links.filter { it.noteId == copy }
        val back = old.map { form.copy(id = UUID.randomUUID().toString(), eventId = it.eventId, day = it.day, to = it.to) }
        apply(Change(ties = back, tiesGone = old.map { it.id }))
        return { apply(Change(ties = old, tiesGone = back.map { it.id })) }
    }
    /** 이 쪽에서 자리를 정해 이은 것 */
    fun parts(noteId: String, pageId: String) = knots(noteId, pageId).filter { it.area != null }
}
