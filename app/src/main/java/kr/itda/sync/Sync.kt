package kr.itda.sync

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kr.ocrnote.data.Clash
import kr.ocrnote.data.Landed
import kr.ocrnote.ui.note.NoteSync

/** 설정 창에서 어디까지 왔는지. 끔, 드라이브를 보는 중, 새 비밀번호, 있던 비밀번호, 켬 */
enum class Step { OFF, LOOK, NEW, ENTER, ON }
/** 멈춘 까닭. [fix]는 사람이 손을 써야 하는 것이다 */
enum class Halt(val say: String, val fix: Boolean) {
    OFFLINE("인터넷에 이어지면 다시 맞춰요", false), LATER("드라이브가 답하지 않아요. 잠시 뒤에 다시 해요", false),
    LOGIN("구글 허락이 필요해요", true), FULL("구글 저장 공간이 가득 찼어요", true), SETUP("구글에 앱을 아직 등록하지 않았어요", true),
    NEWER("다른 기기의 앱이 더 새것이에요. 이 앱을 먼저 업데이트하세요", true), WIPED("다른 기기에서 드라이브의 자료를 지웠어요", true), KEY("비밀번호를 다시 넣어 주세요", true), BROKEN("맞추지 못했어요. 자료는 이 기기에 그대로 있어요", false)
}
class Wiped : IOException("wiped")
/** 겹친 것 하나. [mine]은 지금 보이는 것이고 [other]는 밀려난 것이다 */
class Overlap(val calendar: Boolean, val clash: Clash, val title: String, val kind: String, val parts: List<Triple<String, String, String>>)

/** 동기화를 켜고 끄고 돌린다. 켜기 전에는 아무것도 보내지 않는다 */
class Sync(private val app: Context, private val scope: CoroutineScope, make: () -> Rows, private val access: Access, private val cloud: Cloud, private val locker: Locker,
    /** 저장하던 것이 끝날 때까지 기다린다 */ private val settle: suspend () -> Unit = {}, /** 받은 것을 적은 뒤에 화면과 알림을 맞춘다 */ private val after: suspend (Landed) -> Unit = {}, private val rounds: Int = Vault.ROUNDS, private val io: CoroutineDispatcher = Dispatchers.IO) {
    private val rows by lazy(make)
    private val kept = app.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val me: String get() = kept.getString("dev", null) ?: hex(4).also { kept.edit().putString("dev", it).commit() }
    private fun hex(n: Int) = ByteArray(n).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }

    var step by mutableStateOf(if (kept.getBoolean("on", false)) Step.ON else Step.OFF); private set
    var halt by mutableStateOf<Halt?>(null); private set
    /** 지금 하는 일. 비어 있으면 쉬는 중이다 */ var doing by mutableStateOf(""); private set
    var last by mutableLongStateOf(kept.getLong("last", 0)); private set
    var mail by mutableStateOf(kept.getString("mail", "").orEmpty()); private set
    /** 와이파이를 기다리는 사진과 문서 */ var waiting by mutableIntStateOf(0); private set
    var clashes by mutableIntStateOf(0); private set
    /** 비밀번호가 틀렸을 때처럼 창에 바로 보일 말 */ var trouble by mutableStateOf<String?>(null)
    private var wifi by mutableStateOf(kept.getBoolean("wifi", true))
    var onlyWifi: Boolean get() = wifi; set(v) { wifi = v; kept.edit().putBoolean("wifi", v).apply(); if (!v) soon() }
    val on get() = step == Step.ON

    private var notes: NoteSync? = null
    fun attach(n: NoteSync) { notes = n }
    private val work = Mutex(); private var engine: Engine? = null; private var vault: Vault? = null; private var heads: List<Blob> = emptyList()

    // ---- 손
    @Volatile private var touched = 0L; @Volatile private var down = false
    /** 화면에 손이나 펜이 닿았다 */
    fun touch(pressed: Boolean) { down = pressed; touched = System.nanoTime() / 1_000_000 }
    private suspend fun quiet() { while (down || System.nanoTime() / 1_000_000 - touched < 250) delay(40) }

    // ---- 켜기
    /** 드라이브를 쓰겠다고 한다. 구글 창이 필요하면 [show]로 띄우고, 돌아오면 [back]을 부른다 */
    fun connect(show: (PendingIntent) -> Unit) { if (step == Step.LOOK) return; trouble = null; val was = step; step = Step.LOOK
        scope.launch { attempt(was) { val p = withContext(io) { access.permit() }; if (p != null) { step = was; show(p) } else look() } } }
    fun back(result: Intent?) { step = Step.LOOK; scope.launch { attempt(Step.OFF) { if (withContext(io) { access.back(result) }) look() else { step = if (kept.getBoolean("on", false)) Step.ON else Step.OFF; trouble = "허락하지 않아서 켜지 않았어요" } } } }
    private suspend fun attempt(was: Step, f: suspend () -> Unit) { try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { step = was; trouble = why(e).say } }
    private suspend fun look() {
        withContext(io) { heads = cloud.list(Kind.HEAD); cloud.owner()?.let { o -> withContext(Dispatchers.Main) { mail = o.mail } } }; kept.edit().putString("mail", mail).apply()
        // 이미 쓰던 보관함이면 비밀번호를 다시 묻지 않는다
        val id = kept.getString("vault", null); val key = kept.getString("key", null)?.let { k -> withContext(io) { locker.unlock(k) } }
        if (id != null && key != null && heads.firstOrNull()?.name == HEAD + id) { vault = Vault(id, key); start(); return }
        step = if (heads.isEmpty()) Step.NEW else Step.ENTER
    }
    /** 새 보관함을 만든다. 그 사이에 다른 기기가 먼저 만들었으면 그쪽의 비밀번호를 묻는다 */
    fun make(password: String) { if (doing.isNotEmpty()) return; trouble = null; doing = "보관함을 만드는 중"
        scope.launch { attempt(Step.NEW) {
            val made = withContext(io) { val (v, head) = Vault.make(password, rounds); val mine = write(v, head); heads = cloud.list(Kind.HEAD)
                if (heads.isNotEmpty() && heads[0].id != mine.id) { cloud.remove(mine); null } else v }
            if (made == null) { step = Step.ENTER; trouble = "다른 기기가 먼저 켰어요. 그 기기에서 정한 비밀번호를 넣으세요" } else adopt(made, true) }; doing = "" } }
    fun enter(password: String) { if (doing.isNotEmpty()) return; trouble = null; doing = "비밀번호를 확인하는 중"
        scope.launch { attempt(Step.ENTER) {
            val v = withContext(io) { val b = cloud.list(Kind.HEAD).firstOrNull() ?: throw Wiped(); val h = Vault.Head.of(read(b)); try { Vault.open(h, password) } catch (_: Locked) { null } }
            if (v == null) { step = Step.ENTER; trouble = "비밀번호가 달라요" } else adopt(v, false) }; doing = "" } }
    private fun write(v: Vault, head: Vault.Head): Blob { val f = File(app.cacheDir, "head-" + hex(4)); try { f.writeText(head.json()); return cloud.put(Kind.HEAD, HEAD + v.id, f) } finally { f.delete() } }
    private fun read(b: Blob): String { val f = File(app.cacheDir, "head-" + hex(4)); try { cloud.get(b, f); return f.readText() } finally { f.delete() } }
    private suspend fun adopt(v: Vault, creator: Boolean) { work.withLock { withContext(io) {
        if (kept.getString("vault", null) != v.id) { rows.forget(); checkNotNull(notes).ledger.forget(); kept.edit().putLong("first", if (creator) 1000 else 1).putBoolean("fresh", !creator).commit() }
        kept.edit().putString("vault", v.id).putString("key", locker.lock(v.raw())).commit()
        rows.own(me) }; vault = v; engine = null }; start() }
    private fun start() { kept.edit().putBoolean("on", true).apply(); halt = null; trouble = null; step = Step.ON; soon() }

    // ---- 끄기
    /** 멈춘다. 드라이브의 자료와 어디까지 맞췄는지는 남아 있어 다시 켜면 이어진다 */
    fun stop() { kept.edit().putBoolean("on", false).apply(); step = Step.OFF; halt = null; trouble = null; engine = null }
    fun cancel() { step = if (kept.getBoolean("on", false)) Step.ON else Step.OFF; trouble = null }
    /** 드라이브의 자료를 모두 지우고 끈다. 기기의 자료는 그대로다 */
    fun wipe() { if (doing.isNotEmpty()) return; doing = "드라이브의 자료를 지우는 중"; trouble = null
        scope.launch { attempt(step) { work.withLock { withContext(io) { for (k in listOf(Kind.HEAD, Kind.ROWS, Kind.FILE)) cloud.list(k).forEach(cloud::remove); rows.forget(); checkNotNull(notes).ledger.forget(); kept.edit().remove("vault").remove("key").commit() } }; vault = null; stop() }; doing = "" } }
    /** 비밀번호를 바꾼다. 다른 기기는 이미 연 열쇠를 그대로 쓰므로 다시 묻지 않는다 */
    fun change(password: String, done: () -> Unit) { val v = vault ?: return; if (doing.isNotEmpty()) return; doing = "비밀번호를 바꾸는 중"; trouble = null
        scope.launch { attempt(Step.ON) { work.withLock { withContext(io) { val old = cloud.list(Kind.HEAD); val mine = write(v, Vault.again(v, password, rounds)); old.filter { it.name == HEAD + v.id && it.id != mine.id }.forEach(cloud::remove) } }; done() }; doing = "" } }

    // ---- 돌리기
    private var asked = false; private var polled = 0L; private var active = 0L; private var fails = 0; private var checked = 0L; /** 마지막으로 본 바뀐 때와 그것을 본 때. 기기의 시계가 바뀌어도 어긋나지 않게 따로 잰다 */ private var mark = 0L; private var since = 0L
    private fun clock() = System.nanoTime() / 1_000_000
    /** 바로 맞춘다 */
    fun soon() { asked = true; fails = 0; if (halt?.fix != true) halt = null }
    fun retry(show: (PendingIntent) -> Unit) { if (halt == Halt.LOGIN || halt == Halt.SETUP || halt == Halt.WIPED || halt == Halt.KEY) { if (halt == Halt.KEY) kept.edit().remove("key").apply(); connect(show) } else { halt = null; soon() } }
    /** 앱이 보이는 동안 돈다. 쓰기를 멈추면 몇 초 뒤에 보내고, 다른 기기의 것은 열두 초마다 본다. 오래 가만히 있으면 뜸하게 본다 */
    suspend fun loop() { polled = 0; active = clock()
        while (true) {
            if (on && halt?.fix != true) {
                val now = clock(); val at = withContext(io) { maxOf(rows.changed(), notes?.changed() ?: 0) }; if (at > 0) active = now; if (at != mark) { mark = at; since = now }
                val gap = if (fails > 0) minOf(12_000L shl minOf(fails, 3), 60_000L) else if (now - maxOf(active, touched) > 300_000) 30_000L else 12_000L
                if (asked || polled == 0L || now - polled >= gap || fails == 0 && at > 0 && now - since >= 4_000) { scope.launch { once() }.join(); since = clock() }
            }
            delay(if (asked) 100 else 2_000)
        } }
    /** 앱을 떠날 때 남은 것을 보낸다 */
    fun leave() { if (on && halt?.fix != true) scope.launch { if (withContext(io) { rows.leaving(); rows.changed() > 0 || (notes?.changed() ?: 0) > 0 }) once() } }
    private fun big(): Boolean = !wifi || !(app.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: true)

    /** 한 번 맞춘다 */
    suspend fun once() { val n = notes ?: return; if (!on) return
        work.withLock {
            asked = false; polled = clock()
            try {
                val e = engine ?: build(n).also { engine = it }; val now = clock(); val scan = checked == 0L || now - checked > 60_000
                val r = withContext(io) { e.round(big(), scan) { t -> doing = t } }
                if (scan || r.got > 0 || r.sent > 0) { waiting = r.waiting; checked = now }
                if (r.sent > 0) withContext(io) { e.compact { t -> doing = t } }
                clashes = withContext(io) { rows.ledger.clashes().size + n.ledger.clashes().size }
                last = System.currentTimeMillis(); kept.edit().putLong("last", last).apply(); fails = 0; halt = null; if (r.got > 0 || r.sent > 0) active = clock()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { fails++; halt = why(e) } finally { doing = "" }
        } }
    private suspend fun build(n: NoteSync): Engine = withContext(io) {
        val v = vault ?: Vault(kept.getString("vault", null) ?: throw Locked("없다"), kept.getString("key", null)?.let(locker::unlock) ?: throw Locked("열쇠가 없다")).also { vault = it }
        val calendar = Side("c", rows.ledger) { take -> val before = rows.prefs(); withContext(Dispatchers.Main) { quiet(); settle(); quiet() }; val out = take(); if (out.count > 0) { val set = "sync_pref" in out.tables && rows.reflect(before); if (set) out.tables += "view"; withContext(Dispatchers.Main) { after(out) } }; out }
        val book = Side("n", n.ledger) { take -> n.land(::quiet, take) }
        Engine(cloud, v, me, Build.MODEL.orEmpty(), listOf(calendar, book), rows, n::files, app.filesDir, File(app.cacheDir, "sync"), kept.getLong("first", 1),
            alive = { cloud.list(Kind.HEAD).any { it.name == HEAD + v.id } }, joined = { if (kept.getBoolean("fresh", false)) { rows.dedupe(); kept.edit().putBoolean("fresh", false).apply() } })
    }
    private fun why(e: Exception): Halt = when (e) {
        is Refused.Login -> Halt.LOGIN; is Refused.Full -> Halt.FULL; is Refused.Setup -> Halt.SETUP; is Refused -> Halt.LATER; is Vault.Newer -> Halt.NEWER; is Wiped -> Halt.WIPED; is Locked -> Halt.KEY
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException, is java.net.SocketException -> Halt.OFFLINE; is IOException -> Halt.LATER; else -> Halt.BROKEN }

    // ---- 겹친 것
    suspend fun overlaps(): List<Overlap> = withContext(io) { val n = notes ?: return@withContext emptyList()
        fun parts(now: org.json.JSONObject?, c: Clash) = PARTS.filter { (k, _) -> c.row.has(k) }.map { (k, name) -> Triple(name, now?.takeIf { !it.isNull(k) }?.optString(k).orEmpty(), if (c.row.isNull(k)) "" else c.row.optString(k)) }.filter { it.second != it.third }
        (rows.ledger.clashes().map { true to it } + n.ledger.clashes().map { false to it }).sortedByDescending { it.second.at }.map { (cal, c) -> val now = (if (cal) rows.ledger else n.ledger).row(c.table, c.id); Overlap(cal, c, title(cal, c, now, n), KINDS[c.table] ?: "자료", parts(now, c)) } }
    private fun title(cal: Boolean, c: Clash, now: org.json.JSONObject?, n: NoteSync) = if (cal) rows.title(c.table, c.id, now ?: c.row) else if (c.table == "Note") n.title(c.id).orEmpty() else n.pageOf(c.table, c.id)?.let { (id, p) -> "${n.title(id).orEmpty()} ${p + 1}쪽" }.orEmpty()
    /** 밀려난 것을 되살린다. 지금 것이 그 자리에 대신 남아 다시 바꿀 수 있다 */
    fun swap(o: Overlap, done: () -> Unit) { scope.launch { val n = notes ?: return@launch; if (o.calendar) { withContext(io) { rows.ledger.swap(o.clash) }; after(Landed().apply { tables += o.clash.table; rows += "${o.clash.table}|${o.clash.id}"; count = 1 }) } else n.swap(::quiet, o.clash); soon(); done() } }
    fun dismiss(o: Overlap, done: () -> Unit) { scope.launch { withContext(io) { (if (o.calendar) rows.ledger else notes!!.ledger).dismiss(o.clash) }; clashes = maxOf(0, clashes - 1); done() } }

    companion object {
        const val HEAD = "vault-"
        private val PARTS = listOf("name" to "이름", "title" to "이름", "text" to "글", "note" to "메모", "steps" to "순서", "front" to "앞", "back" to "뒤", "memo" to "메모")
        private val KINDS = mapOf("event" to "일정", "memo" to "메모", "todo" to "할 일", "work_record" to "근무 기록", "Note" to "노트", "Element" to "노트의 글", "Highlight" to "표시", "Excerpt" to "발췌")
    }
}
