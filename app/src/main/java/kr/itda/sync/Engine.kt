package kr.itda.sync

import java.io.File
import java.io.OutputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kr.itda.core.Trace
import kr.ocrnote.data.Landed
import kr.ocrnote.data.Ledger
import kr.ocrnote.data.Line
import org.json.JSONArray
import org.json.JSONObject

/** 데이터베이스 하나. [land]는 화면과 맞물려 적는 일이다 */
class Side(val mark: String, val ledger: Ledger, val land: suspend (() -> Landed) -> Landed)

/** 한 번 맞춘 결과. [waiting]은 와이파이를 기다리는 파일의 수, [files]는 오간 파일의 수다 */
class Round(val got: Int, val sent: Int, val clashes: Int, val waiting: Int, val files: Int)

/**
 * 드라이브와 맞춘다. 바뀐 줄을 묶음으로 올리고, 다른 기기가 올린 묶음을 받아 적는다. 묶음은 고치지 않고 쌓기만 하며, 많아지면 작은 것부터 하나로 합친다.
 * 한 번에 하나만 부른다. 중간에 끊겨도 다음에 이어서 하면 같은 결과가 된다.
 */
class Engine(private val cloud: Cloud, private val vault: Vault, private val me: String, private val name: String, private val sides: List<Side>, private val rows: Rows, private val notes: () -> Set<String>, private val root: File, private val tmp: File,
    /** 언제 고쳤는지 모르는 것의 때. 보관함을 만든 기기는 1000, 들어온 기기는 1이다 */ private val first: Long, private val versions: Pair<Int, Int> = VERSIONS, private val most: Long = 8L * 1024 * 1024, private val heap: Int = 40, private val clock: () -> Long = System::currentTimeMillis,
    /** 보관함이 아직 있는지. 다른 기기가 드라이브의 자료를 지웠으면 false */ private val alive: () -> Boolean = { true }, /** 다 받고 보내기 전에 */ private val joined: () -> Unit = {}) {
    init { tmp.deleteRecursively(); tmp.mkdirs() }
    private fun temp() = File(tmp, UUID.randomUUID().toString())
    private inline fun <T> temp(f: (File) -> T): T { val t = temp(); try { return f(t) } finally { t.delete() } }

    /** 받고, 보내고, 파일을 맞춘다. [big]이면 사진과 문서 파일도 오간다. [scan]이면 파일이 그대로인지도 본다 */
    suspend fun round(big: Boolean, scan: Boolean = true, step: (String) -> Unit = {}): Round {
        rows.mirror(clock())
        val landed = try { pull(big, step) } catch (e: Locked) { throw if (alive()) e else Wiped() }
        joined()
        val sent = push(big, step)
        var waiting = 0; var files = 0
        if (scan || landed.count > 0 || sent > 0) files(big, step).let { (w, n) -> waiting = w; files = n }
        return Round(landed.count, sent, landed.clashes, waiting, files)
    }

    // ---- 받기
    private suspend fun pull(big: Boolean, step: (String) -> Unit): Landed {
        val out = Landed(); val all = cloud.list(Kind.ROWS); val seen = rows.seen()
        if (all.isEmpty() && seen.isNotEmpty() && !alive()) throw Wiped()
        val new = all.filter { it.name !in seen }
        for ((i, b) in new.withIndex()) {
            step(if (new.size > 1) "받는 중 ${i + 1}/${new.size}" else "받는 중")
            temp { gz -> try { open(b, gz) } catch (_: Refused.Gone) { return@temp /* 다른 기기가 합쳐서 치웠다. 합친 것에 들어 있다 */ }
                if (big) first(gz)
                for (s in sides) if (lines(gz) { l -> l.any { it.first == s.mark } }) out += s.land { s.ledger.take(me, first) { flow(gz, s.mark) } }
                rows.see(b.name) }
        }
        if (seen.size > all.size) rows.keep(all.mapTo(HashSet()) { it.name })
        return out
    }
    /** 묶음 하나를 받아 연다. 머리말에 적힌 앱이 이 앱보다 새것이면 [Vault.Newer]다 */
    private fun open(b: Blob, to: File) = temp { f -> cloud.get(b, f)
        val head = JSONObject(String(f.inputStream().use { vault.head(b.name, it) }))
        if (head.getInt("v") > FORMAT || head.getInt("n") > versions.first || head.getInt("c") > versions.second) throw Vault.Newer()
        f.inputStream().use { i -> to.outputStream().use { o -> vault.open(b.name, i, o) } }; Unit }
    private fun <T> lines(gz: File, read: (Sequence<Pair<String, String>>) -> T): T = GZIPInputStream(gz.inputStream().buffered()).bufferedReader().useLines { l -> read(l.filter { it.isNotEmpty() }.map { it.substring(0, 1) to it.substring(1) }) }
    private fun flow(gz: File, mark: String): Sequence<Line> = sequence { GZIPInputStream(gz.inputStream().buffered()).bufferedReader().use { r -> while (true) { val l = r.readLine() ?: break; if (l.startsWith(mark)) yield(Line.read(JSONObject(l.substring(1)))) } } }

    // ---- 보내기
    /** 쓰는 동안 줄을 묶음에 담는다 */
    private inner class Bundle { val file = temp(); private val raw = Count(file.outputStream()); private val out = GZIPOutputStream(raw, 64 * 1024, true).bufferedWriter(); val size get() = raw.n; var count = 0; val sent = HashMap<Side, ArrayList<Triple<String, String, String>>>()
        fun add(mark: String, json: String) { out.write(mark); out.write(json); out.write("\n"); if (++count % 200 == 0) out.flush() }
        fun done() = out.close()
        fun drop() { runCatching { out.close() }; file.delete() } }
    private class Count(private val to: OutputStream) : OutputStream() { var n = 0L; override fun write(b: Int) { to.write(b); n++ }; override fun write(b: ByteArray, o: Int, l: Int) { to.write(b, o, l); n += l }; override fun flush() = to.flush(); override fun close() = to.close() }

    private fun push(big: Boolean, step: (String) -> Unit): Int {
        for (s in sides) s.ledger.scan(me, s.ledger.empty, first)
        if (sides.all { it.ledger.pending == 0 }) return 0
        // 줄이 먼저 가면 받는 기기에 빈 그림이 보인다. 그림부터 올린다
        if (big) send(FEW)
        var n = 0; var b = Bundle()
        fun flush() { if (b.count == 0) return; b.done(); step("보내는 중"); upload(b.file, emptyList()); for ((s, l) in b.sent) s.ledger.sent(l); n += b.count; b.drop(); b = Bundle() }
        try {
            for (s in sides) for (group in s.ledger.outgoing()) { for ((t, i) in group) { val l = s.ledger.line(t, i) ?: continue; b.add(s.mark, l.json().toString()); b.sent.getOrPut(s) { ArrayList() } += Triple(t, i, l.trace.text) }; if (b.size > most) flush() }
            flush()
        } finally { b.drop() }
        return n
    }
    private fun upload(gz: File, from: List<String>) = temp { f -> val name = "r-" + UUID.randomUUID()
        val head = JSONObject().put("v", FORMAT).put("n", versions.first).put("c", versions.second).put("dev", me).put("name", name).put("who", this.name).put("from", JSONArray(from)).toString().toByteArray()
        f.outputStream().buffered().use { o -> gz.inputStream().use { vault.seal(name, if (head.size > Vault.FRAME) JSONObject(String(head)).put("from", JSONArray()).toString().toByteArray() else head, it, o) } }
        cloud.put(Kind.ROWS, name, f); rows.see(name) }

    /** 묶음이 많으면 작은 것부터 하나로 합친다. 새것에 덮인 줄은 버린다. 합친 것을 올린 뒤에 앞의 것을 지우므로 끊겨도 잃지 않는다 */
    fun compact(step: (String) -> Unit = {}): Boolean {
        val all = cloud.list(Kind.ROWS); val seen = rows.seen(); if (all.size <= heap || all.any { it.name !in seen }) return false
        var room = most; val some = all.sortedBy { it.size }.takeWhile { room -= it.size; room >= 0 }; if (some.size < maxOf(2, heap / 4)) return false
        step("정리하는 중"); val best = LinkedHashMap<String, List<Pair<Trace, String>>>()
        for (b in some.sortedBy { it.made }) temp { gz -> try { open(b, gz) } catch (_: Refused.Gone) { return false }
            lines(gz) { l -> l.forEach { (m, json) -> val o = JSONObject(json); val t = Trace(o.getString("v")); val k = "$m|${o.getString("t")}|${o.getString("i")}"; val was = best[k].orEmpty()
                if (was.none { it.first.covers(t) }) best[k] = was.filterNot { t.covers(it.first) } + (t to m + json) } } }
        val b = Bundle(); try { best.values.forEach { l -> l.forEach { b.add(it.second.substring(0, 1), it.second.substring(1)) } }; b.done(); upload(b.file, some.map { it.name }) } finally { b.drop() }
        some.forEach(cloud::remove); return true
    }

    // ---- 파일. 한 번 만든 파일은 바뀌지 않으므로 이름만 견준다
    private fun wanted() = (notes() + rows.files()).filter { SAFE.matches(it) }
    /** 드라이브에 있는 파일 */
    private var there: Map<String, Blob>? = null
    private fun there() = there ?: cloud.list(Kind.FILE).asReversed().associateBy { it.name }.also { there = it }
    private fun up(path: String, at: String) { val f = File(root, path); there = there() + (at to temp { t -> t.outputStream().buffered().use { o -> f.inputStream().use { vault.seal(at, ByteArray(0), it, o) } }; cloud.put(Kind.FILE, at, t) }) }
    private fun down(path: String, b: Blob): Boolean = temp { t -> temp { p -> try { cloud.get(b, t); t.inputStream().use { i -> p.outputStream().use { o -> vault.open(b.name, i, o) } } } catch (_: Refused.Gone) { there = null; return false }
        val to = File(root, path); to.parentFile!!.mkdirs(); val part = File(to.parentFile, "${to.name}.part"); p.copyTo(part, true); if (to.exists()) part.delete() else if (!part.renameTo(to)) { part.delete(); return false }; true } }
    private fun name(path: String) = "f-" + vault.name(path)
    private fun send(limit: Long) { val at = there(); for (p in wanted()) { val f = File(root, p); val n = name(p); if (n !in at && f.isFile && f.length() in 1..limit) up(p, n) } }
    /** 받은 줄이 가리키는 작은 그림을 먼저 받는다 */
    private fun first(gz: File) { val paths = LinkedHashSet<String>()
        lines(gz) { l -> l.forEach { (_, s) -> if ("note-images/" in s || "\\/" in s) IMAGE.findAll(s.replace("\\/", "/")).forEach { paths += it.value; paths += it.value + ".original" } } }
        if (paths.isEmpty()) return; val at = there(); for (p in paths) { val b = at[name(p)] ?: continue; if (b.size <= FEW && !File(root, p).exists()) down(p, b) } }

    private fun files(big: Boolean, step: (String) -> Unit): Pair<Int, Int> {
        val want = wanted().associateBy(::name); there = null; val at = there(); var moved = 0
        val out = want.filter { (n, p) -> n !in at && File(root, p).let { it.isFile && it.length() > 0 } }; val into = want.filter { (n, p) -> n in at && !File(root, p).exists() }
        if (!big) return out.size + into.size to 0
        val total = out.size + into.size
        for ((n, p) in out) { step("파일 보내는 중 ${++moved}/$total"); if (File(root, p).isFile) up(p, n) }
        for ((n, p) in into) { step("파일 받는 중 ${++moved}/$total"); down(p, at.getValue(n)) }
        // 아무 데서도 쓰지 않는 파일은 이레를 두었다가 지운다. 다른 기기의 되돌리기나 늦게 온 것이 다시 쓸 수 있다
        val idle = rows.idle(at.keys - want.keys, clock(), WEEK); if (idle.isNotEmpty() && sides.all { it.ledger.pending == 0 }) idle.forEach { cloud.remove(at.getValue(it)) }
        return 0 to moved
    }

    companion object {
        private const val FORMAT = 1
        /** 노트와 일정 데이터베이스의 판. 판이 오르면 여기도 올린다 */
        val VERSIONS = 17 to 10
        private const val FEW = 4L * 1024 * 1024
        private const val WEEK = 7 * 86_400_000L
        /** 받은 이름이 앱의 다른 파일을 가리키지 못하게 한다 */
        private val SAFE = Regex("note-images/[A-Za-z0-9_-]+(\\.original)?|pdfs/[A-Za-z0-9_-]+\\.pdf|recordings/[A-Za-z0-9_-]+\\.m4a|(photos|ieum|sights)/[A-Za-z0-9_-]+\\.jpg|ties/[A-Za-z0-9_-]+\\.webp")
        private val IMAGE = Regex("note-images/[A-Za-z0-9_-]+")
    }
}
