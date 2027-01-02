package kr.itda.sync

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import kr.itda.core.Ieum
import kr.itda.core.PhoneCal
import kr.itda.core.ThingKind
import kr.itda.core.joinIeum
import kr.itda.data.PhoneCalendar
import kr.itda.data.Store
import kr.itda.data.pictures
import kr.itda.data.row
import kr.itda.ui.cal.picture
import kr.itda.ui.ieum.file
import kr.ocrnote.data.Kept
import kr.ocrnote.data.Ledger
import kr.ocrnote.data.row
import org.json.JSONObject

/** 동기화가 일정 쪽에서 쓰는 것. 일정, 할 일, 메모, 이음, 근무 기록과 보기 설정을 맡는다 */
class Rows(private val c: Context, private val db: Store = Store.get(c), private val view: SharedPreferences = c.getSharedPreferences("view", Context.MODE_PRIVATE), private val phone: PhoneCalendar = PhoneCalendar(c)) {
    private val sql get() = db.openHelper.writableDatabase
    val ledger = Ledger(db, tables, mapOf("event" to one("event"), "memo" to one("memo"), "tie" to one("tie"), "todo" to one("todo"), "ieum" to one("ieum"), "sight" to one("sight"), "trip" to one("trip"), "link" to one("link"), "record" to one("work_record"), "board" to listOf("board" to "eventId = ?"), "pref" to one("sync_pref")),
        mapOf("ieum" to ::join))
    private fun one(t: String) = listOf(t to "id = ?")

    private fun open() {
        sql.execSQL("CREATE TABLE IF NOT EXISTS sync_pref (id TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID")
        sql.execSQL("CREATE TABLE IF NOT EXISTS sync_seen (name TEXT NOT NULL PRIMARY KEY) WITHOUT ROWID")
        sql.execSQL("CREATE TABLE IF NOT EXISTS sync_idle (name TEXT NOT NULL PRIMARY KEY, since INTEGER NOT NULL) WITHOUT ROWID")
        ledger.open()
    }
    init { open() }
    fun forget() = db.runInTransaction { ledger.forget(); listOf("sync_pref", "sync_seen", "sync_idle").forEach { sql.execSQL("DELETE FROM $it") } }
    fun changed(): Long = sql.query("SELECT ifnull(max(at), 0) FROM journal").use { it.moveToFirst(); it.getLong(0) }

    // ---- 받은 묶음
    fun seen(): Set<String> = sql.query("SELECT name FROM sync_seen").use { l -> buildSet { while (l.moveToNext()) add(l.getString(0)) } }
    fun see(name: String) = sql.execSQL("INSERT OR IGNORE INTO sync_seen VALUES (?)", arrayOf(name))
    /** 드라이브에서 사라진 묶음은 잊는다 */
    fun keep(names: Set<String>) = db.runInTransaction { (seen() - names).forEach { sql.execSQL("DELETE FROM sync_seen WHERE name = ?", arrayOf(it)) } }
    /** 아무도 쓰지 않는 채로 [wait]가 지난 파일. 그 사이에 다시 쓰이면 세던 것을 잊는다 */
    fun idle(names: Set<String>, now: Long, wait: Long): Set<String> { val out = HashSet<String>()
        db.runInTransaction {
            val was = sql.query("SELECT name, since FROM sync_idle").use { l -> buildMap { while (l.moveToNext()) put(l.getString(0), l.getLong(1)) } }
            (was.keys - names).forEach { sql.execSQL("DELETE FROM sync_idle WHERE name = ?", arrayOf(it)) }
            for (n in names) { val t = was[n]; if (t == null) sql.execSQL("INSERT INTO sync_idle VALUES (?, ?)", arrayOf(n, now)) else if (now - t >= wait) out += n }
        }
        return out }

    // ---- 설정
    private fun JSONObject.text() = toString()
    private val recent = Recent(c); private var flipped: Long? = null
    private fun wrap(t: String) = JSONObject().put("t", "s").put("v", t).text()
    private fun now(): Map<String, String> = mine() + listOfNotNull(recent.text()?.let { Recent.KEY to wrap(it) })
    private fun mine(): Map<String, String> = view.all.filterKeys { it !in HERE && it != Recent.KEY }.mapNotNull { (k, v) -> when (v) { is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is String -> "s"; else -> null }?.let { t -> k to JSONObject().put("t", t).put("v", v).text() } }.toMap()
    private fun kept(): Map<String, String> = sql.query("SELECT id, value FROM sync_pref").use { l -> buildMap { while (l.moveToNext()) put(l.getString(0), l.getString(1)) } }
    /** 설정에서 바뀐 것을 표로 옮긴다. 처음에는 언제 고쳤는지 모르므로 고친 것으로 치지 않는다 */
    fun mirror(at: Long = System.currentTimeMillis(), leaving: Boolean = false) { val kept = kept(); val now = now().let { m -> val a = m[Recent.KEY]; val b = kept[Recent.KEY]
            // 쪽을 넘길 때마다 보내지 않는다. 책이 그대로면 일 분에 한 번이다
            if (b != null && (a == null || a != b && !leaving && flipped.let { it != null && at - it < 60_000 } && Recent.sameBooks(plain(a), plain(b)))) m + (Recent.KEY to b) else m.also { if (a != b) flipped = at } }; if (now == kept) return; val first = kept.isEmpty() && ledger.empty
        db.runInTransaction {
            for (k in now.keys + kept.keys) { val v = now[k]; if (v == kept[k]) continue
                if (v == null) sql.execSQL("DELETE FROM sync_pref WHERE id = ?", arrayOf(k)) else sql.execSQL("INSERT OR REPLACE INTO sync_pref VALUES (?, ?)", arrayOf(k, v))
                if (!first) sql.execSQL("INSERT OR REPLACE INTO journal VALUES ('pref', ?, ?, ?)", arrayOf<Any>(k, at, if (v == null) 1 else 0)) }
        } }
    /** 받은 설정을 앱에 적는다. 그 사이에 손으로 바꾼 것은 두었다가 다음에 보낸다. 바뀐 것이 있으면 true */
    fun reflect(before: Map<String, String>): Boolean { val kept = kept(); val now = now(); val e = view.edit(); var n = 0
        kept[Recent.KEY]?.let { if (it != before[Recent.KEY]) recent.take(plain(it)) }
        for (k in kept.keys + before.keys) { val v = kept[k]; if (k in HERE || k == Recent.KEY || v == now[k] || now[k] != before[k]) continue; n++
            if (v == null) e.remove(k) else JSONObject(v).let { o -> when (o.getString("t")) { "b" -> e.putBoolean(k, o.getBoolean("v")); "i" -> e.putInt(k, o.getInt("v")); "l" -> e.putLong(k, o.getLong("v")); else -> e.putString(k, o.getString("v")) } } }
        return n > 0 && e.commit() }
    private fun plain(v: String) = JSONObject(v).getString("v")
    fun prefs() = kept()
    /** 앱을 떠나기 전에 아직 보내지 않은 최근 책이 있으면 적어 둔다 */
    fun leaving() = mirror(leaving = true)

    // ---- 휴대폰 달력에서 온 일정
    /** 휴대폰 달력의 번호는 기기마다 겹친다. 동기화를 켤 때 이 기기의 표를 끼워 다른 기기의 일정을 덮지 않게 한다 */
    fun own(mark: String) {
        if (phone.mark.isNotEmpty()) return
        db.runInTransaction {
            fun new(x: String) = PhoneCal.own(x, mark)
            fun ids(q: String) = sql.query(q).use { l -> buildList { while (l.moveToNext()) add(l.getString(0)) } }
            for ((t, k) in listOf("event" to "id", "event" to "series", "memo" to "eventId", "tie" to "eventId", "board" to "eventId")) for (x in ids("SELECT DISTINCT `$k` FROM `$t` WHERE `$k` LIKE 'cal:%'")) if (new(x) != x) sql.execSQL("UPDATE OR IGNORE `$t` SET `$k` = ? WHERE `$k` = ?", arrayOf(new(x), x))
            for (id in ids("SELECT id FROM ieum WHERE body LIKE '%cal:%'")) { val i = ieum(id) ?: continue
                val next = i.copy(things = i.things.mapValues { (_, t) -> if (t.kind == ThingKind.EVENT && t.ref != null) t.copy(ref = new(t.ref!!)) else t }); if (next != i) sql.execSQL("UPDATE ieum SET body = ? WHERE id = ?", arrayOf(next.body(), id)) }
        }
        phone.known = phone.known.mapKeys { PhoneCal.own(it.key, mark) }; phone.mark = mark
    }
    private fun ieum(id: String) = sql.query("SELECT * FROM ieum WHERE id = ?", arrayOf(id)).use { if (it.moveToFirst()) read(it.row()) else null }

    /** 두 기기에 똑같이 들어 있던 일정과 할 일이 겹치지 않게, 아무것도 이어지지 않은 이 기기의 것을 뺀다. 처음 합칠 때 한 번만 한다 */
    fun dedupe(): Int { var n = 0
        db.runInTransaction {
            val used = HashSet<String>()
            for (q in listOf("SELECT eventId FROM memo", "SELECT eventId FROM tie", "SELECT eventId FROM board")) sql.query(q).use { while (it.moveToNext()) if (!it.isNull(0)) used += it.getString(0).removePrefix("todo:") }
            sql.query("SELECT * FROM ieum").use { while (it.moveToNext()) read(it.row()).things.values.forEach { t -> t.ref?.let(used::add) } }
            for (t in listOf("event", "todo", "work_record")) { val mine = HashSet<String>(); sql.query("SELECT id FROM sync_row WHERE tbl = ? AND dirty = 1 AND gone = 0", arrayOf(t)).use { while (it.moveToNext()) mine += it.getString(0) }
                val theirs = HashSet<String>(); val rows = ArrayList<Pair<String, String>>()
                sql.query("SELECT * FROM `$t`").use { while (it.moveToNext()) { val r = it.row(); val id = r.remove("id") as String; listOf("series", "order", "reminder", "color").forEach(r::remove); val k = Ledger.mark(r); if (id in mine) rows += id to k else theirs += k } }
                for ((id, k) in rows) if (k in theirs && id !in used) { sql.execSQL("DELETE FROM `$t` WHERE id = ?", arrayOf(id)); n++ } }
        }
        return n }

    // ---- 파일
    /** 이은 사진, 이은 부분의 그림, 이음에 넣은 그림, 명소에 내가 넣은 그림. filesDir 아래의 길이다 */
    fun files(): Set<String> { val out = HashSet<String>(); fun add(f: File) { if (f.path.startsWith(c.filesDir.path + "/")) out += f.path.removePrefix(c.filesDir.path + "/") }
        sql.query("SELECT * FROM tie").use { l -> while (l.moveToNext()) l.row().let { r -> fun s(k: String) = r.optString(k).takeIf { !r.isNull(k) }
            add(kr.itda.core.Tie(r.getString("id"), r.getString("noteId"), s("pageId"), r.getInt("page"), "", false, 0, area = s("area")).takeIf { it.photo || it.area != null }?.picture(c) ?: return@let) } }
        sql.query("SELECT * FROM ieum").use { l -> while (l.moveToNext()) read(l.row()).things.values.forEach { if (it.kind == ThingKind.PHOTO || it.kind == ThingKind.CLIP) add(it.file(c)) } }
        sql.query("SELECT file, pics, dark FROM sight WHERE file IS NOT NULL OR pics IS NOT NULL").use { l -> while (l.moveToNext()) kr.itda.data.SightRow("", file = l.getString(0), pics = l.getString(1), dark = l.getString(2)).pictures().forEach { out += "sights/$it" } }
        return out }

    fun title(table: String, id: String, row: JSONObject): String = when (table) { "memo" -> row.optString("text").lineSequence().firstOrNull().orEmpty(); else -> row.optString("name") }

    companion object {
        /** 기기마다 다른 것이 맞는 설정. 보던 쪽, 안내 횟수, 밝기, 글자 크기, 패널의 폭 */
        val HERE = setOf("homeNotes", "homeTies", "tieHints", "ieWeb", "ieBrowser", "bright", "large", "ieRoom", "ieTools", "thumb", "homePhone", "homeWide")
        val tables = listOf(Kept("event", loud = setOf("name", "note", "steps"), units = listOf(setOf("day", "lastDay", "start", "end", "allDay"))), Kept("memo", loud = setOf("text"), units = listOf(setOf("eventId", "day"))), Kept("tie"),
            Kept("todo", loud = setOf("name"), units = listOf(setOf("day", "time", "before", "again"), setOf("done", "repeat"))), Kept("work_record", loud = setOf("name", "note"), units = listOf(setOf("day", "lastDay", "start", "end", "minutes", "other", "shift"))),
            Kept("ieum"), Kept("sight", units = listOf(setOf("been", "day", "days"), setOf("file", "line", "pics", "dark", "face", "hid"), setOf("lat", "lon", "area", "round"))), Kept("trip", units = listOf(setOf("day", "lastDay"))), Kept("link", loud = setOf("name")), Kept("board", listOf("eventId")), Kept("sync_pref"))
        private fun read(r: JSONObject) = Ieum.read(r.getString("id"), r.getString("name"), r.getString("body"), r.getInt("pinned") != 0, if (r.isNull("trashed")) null else r.getLong("trashed"), r.getLong("made"), r.getLong("touched"))
        private fun join(base: JSONObject?, early: JSONObject, late: JSONObject): JSONObject = joinIeum(base?.let(::read), read(early), read(late)).let { i ->
            JSONObject().put("id", i.id).put("name", i.name).put("pinned", if (i.pinned) 1 else 0).put("trashed", i.trashed ?: JSONObject.NULL).put("made", i.made).put("touched", i.touched).put("body", i.body()) }
    }
}
