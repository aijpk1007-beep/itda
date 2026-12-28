package kr.ocrnote.data

import android.util.Base64
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteStatement
import kr.itda.core.Trace
import kr.itda.core.blend
import org.json.JSONObject
import java.security.MessageDigest

/**
 * 동기화하는 표 하나. [loud]는 두 기기에서 다르게 고쳐 한쪽을 버릴 때 그 글을 남겨 둘 칸이다.
 * [slim]은 획처럼 많고 거의 고치지 않는 것이라 갈라지기 전의 내용을 따로 두지 않는다. [units]의 칸들은 함께 움직인다.
 */
class Kept(val name: String, val keys: List<String> = listOf("id"), val loud: Set<String> = emptySet(), val slim: Boolean = false, val units: List<Set<String>> = emptyList(), /** 이것이 없으면 놓일 곳이 없다: 칸과 표 */ val under: List<Pair<String, String>> = emptyList(), /** 없어지면 비울 칸 */ val loose: List<Pair<String, String>> = emptyList()) {
    /** 줄의 이름. 열쇠가 둘이면 이어 적는다 */
    fun id(at: String = "") = keys.joinToString(" || '|' || ") { "$at`$it`" }
}

/** 적어 둘 한 줄. [row]가 없으면 지운 것이다. [saw]는 지울 때 그 안의 무엇까지 보았는지다 */
class Line(val table: String, val id: String, val owner: String, val trace: Trace, val row: JSONObject?, val saw: Trace? = null) {
    fun json(): JSONObject = JSONObject().put("t", table).put("i", id).put("o", owner).put("v", trace.text).apply { if (row != null) put("d", row) else { put("g", 1); if (saw != null) put("s", saw.text) } }
    companion object { fun read(o: JSONObject) = Line(o.getString("t"), o.getString("i"), o.getString("o"), Trace(o.getString("v")), o.optJSONObject("d"), o.optString("s").takeIf { it.isNotEmpty() }?.let(::Trace)) }
}

/** 들어온 것을 적은 결과. 노트가 바뀌었으면 [notes]에, 획이 바뀐 쪽은 [pages]에 든다. [files]는 이제 가리키지 않을 수 있는 파일이다 */
class Landed { val tables = HashSet<String>(); val notes = HashSet<String>(); val pages = HashSet<String>(); val files = HashSet<String>(); /** 획을 뺀 바뀐 줄. "표|번호" */ val rows = HashSet<String>(); var count = 0; var clashes = 0
    operator fun plusAssign(o: Landed) { tables += o.tables; notes += o.notes; pages += o.pages; files += o.files; rows += o.rows; count += o.count; clashes += o.clashes } }

/** 두 기기에서 다르게 고쳐서 쓰이지 않은 쪽. 사용자가 보고 되살리거나 지운다 */
class Clash(val table: String, val id: String, val row: JSONObject, val at: Long)

/**
 * 동기화 장부. 데이터베이스마다 하나씩, 그 안의 Room이 모르는 표에 적는다.
 * 줄마다 마지막으로 맞춘 내용의 지문과 [Trace]를 두고, 지금 내용과 견주어 무엇을 보낼지 안다.
 * 들어온 것은 줄마다 [Trace]를 견주어, 새 것이면 받고 따로 고친 것이면 합친다. 어느 순서로 몇 번을 받아도 같은 결과가 된다.
 */
class Ledger(private val db: RoomDatabase, private val tables: List<Kept>, /** 종류마다 그 안에 드는 표와 찾는 조건 */ private val kinds: Map<String, List<Pair<String, String>>>,
    /** 표마다 따로 정한 합치기. 갈라지기 전, 먼저 고친 것, 나중에 고친 것을 받는다. 못 합치면 null */ private val join: Map<String, (JSONObject?, JSONObject, JSONObject) -> JSONObject?> = emptyMap()) {
    private val byName = tables.associateBy { it.name }
    private val rank = tables.withIndex().associate { it.value.name to it.index }
    private val sql: SupportSQLiteDatabase get() = db.openHelper.writableDatabase

    fun open() { sql.run {
        execSQL("CREATE TABLE IF NOT EXISTS sync_row (tbl TEXT NOT NULL, id TEXT NOT NULL, owner TEXT NOT NULL, hash TEXT NOT NULL, trace TEXT NOT NULL, gone INTEGER NOT NULL, dirty INTEGER NOT NULL, base TEXT, saw TEXT, PRIMARY KEY(tbl, id)) WITHOUT ROWID")
        execSQL("CREATE INDEX IF NOT EXISTS sync_row_owner ON sync_row(owner)"); execSQL("CREATE INDEX IF NOT EXISTS sync_row_dirty ON sync_row(dirty) WHERE dirty = 1")
        execSQL("CREATE TABLE IF NOT EXISTS sync_wait (tbl TEXT NOT NULL, id TEXT NOT NULL, line TEXT NOT NULL, PRIMARY KEY(tbl, id)) WITHOUT ROWID")
        execSQL("CREATE TABLE IF NOT EXISTS sync_clash (tbl TEXT NOT NULL, id TEXT NOT NULL, line TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY(tbl, id)) WITHOUT ROWID")
    } }
    /** 다른 보관함에 맞추기 시작할 때 장부를 비운다. 자료는 그대로다 */
    fun forget() = db.runInTransaction { open(); listOf("sync_row", "sync_wait", "sync_clash").forEach { sql.execSQL("DELETE FROM $it") } }
    val empty: Boolean get() { open(); return sql.query("SELECT NOT EXISTS (SELECT 1 FROM sync_row)").use { it.moveToFirst(); it.getInt(0) == 1 } }

    private class Now(val table: Kept, val id: String, val row: JSONObject) { val hash = mark(row) }
    private class Old(val owner: String, val hash: String, val trace: Trace, val gone: Boolean, val dirty: Boolean, val base: String?)
    private fun old(table: String, id: String) = sql.query("SELECT owner, hash, trace, gone, dirty, base FROM sync_row WHERE tbl = ? AND id = ?", arrayOf(table, id)).use { if (it.moveToFirst()) Old(it.getString(0), it.getString(1), Trace(it.getString(2)), it.getInt(3) == 1, it.getInt(4) == 1, it.getString(5)) else null }
    private fun put(table: String, id: String, owner: String, hash: String, trace: Trace, gone: Boolean, dirty: Boolean, base: String?, saw: Trace? = null) = sql.compileStatement("INSERT OR REPLACE INTO sync_row VALUES (?,?,?,?,?,?,?,?,?)").use { s ->
        s.bindString(1, table); s.bindString(2, id); s.bindString(3, owner); s.bindString(4, hash); s.bindString(5, trace.text); s.bindLong(6, if (gone) 1 else 0); s.bindLong(7, if (dirty) 1 else 0); if (base == null) s.bindNull(8) else s.bindString(8, base); if (saw == null) s.bindNull(9) else s.bindString(9, saw.text); s.executeInsert(); Unit }
    private fun read(table: Kept, id: String): JSONObject? = sql.query("SELECT * FROM `${table.name}` WHERE ${table.id()} = ?".let { q -> if (table.keys.size == 1) "SELECT * FROM `${table.name}` WHERE `${table.keys[0]}` = ?" else q }, arrayOf(id)).use { if (it.moveToFirst()) it.row() else null }
    private fun ids(q: String, vararg a: Any) = sql.query(q, a).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /**
     * 바뀐 것을 찾아 보낼 것으로 적는다. 처음([whole])에는 있는 것을 모두 본다.
     * [first]는 언제 고쳤는지 모르는 것의 때다. 이미 맞추던 보관함에 새로 들어온 기기는 1로 두어 보관함의 것을 앞세운다.
     */
    fun scan(me: String, whole: Boolean, first: Long = 1) = db.runInTransaction { open(); look(me, whole, first) }
    private fun look(me: String, whole: Boolean, first: Long) {
        val marks = LinkedHashMap<Pair<String, String>, Long>()
        if (whole) kinds.forEach { (kind, parts) -> val t = byName.getValue(parts[0].first); ids("SELECT ${t.id()} FROM `${t.name}`").forEach { marks[kind to it] = first } }
        sql.query("SELECT kind, id, at FROM journal").use { while (it.moveToNext()) marks[it.getString(0) to it.getString(1)] = it.getLong(2) }
        for ((mark, at) in marks) {
            val (kind, key) = mark; val parts = kinds[kind] ?: continue; val owner = "$kind:$key"
            val was = HashMap<Pair<String, String>, Old>()
            sql.query("SELECT tbl, id, hash, trace, gone, dirty, base FROM sync_row WHERE owner = ?", arrayOf(owner)).use { while (it.moveToNext()) was[it.getString(0) to it.getString(1)] = Old(owner, it.getString(2), Trace(it.getString(3)), it.getInt(4) == 1, it.getInt(5) == 1, it.getString(6)) }
            val live = HashSet<Pair<String, String>>()
            for ((name, where) in parts) { val t = byName.getValue(name)
                sql.query("SELECT * FROM `$name` WHERE $where", arrayOf(key)).use { c -> while (c.moveToNext()) {
                    val row = c.row(); val id = t.keys.joinToString("|") { row.getString(it) }; val now = Now(t, id, row); live += name to id
                    val o = was[name to id] ?: old(name, id)
                    if (o != null && !o.gone && o.hash == now.hash) { if (o.owner != owner) put(name, id, owner, o.hash, o.trace, false, o.dirty, o.base); continue }
                    put(name, id, owner, now.hash, (o?.trace ?: Trace("")).by(me, at), false, true, o?.base)
                } } }
            val left = was.filter { (k, o) -> k !in live && !o.gone }
            if (left.isEmpty()) continue
            val saw = was.values.fold(Trace("")) { a, o -> a + o.trace }
            for ((k, o) in left) { val t = byName.getValue(k.first)
                // 다른 쪽으로 옮겨 간 획은 지운 것이 아니다. 그 쪽을 볼 때 적는다
                if (read(t, k.second) != null) continue
                put(k.first, k.second, owner, "", o.trace.by(me, at), true, true, o.base, saw.takeIf { k.first in TOPS })
            }
        }
        sql.execSQL("DELETE FROM journal")
    }

    /** 보낼 것이 있는지 */
    val pending: Int get() = sql.query("SELECT count(*) FROM sync_row WHERE dirty = 1").use { it.moveToFirst(); it.getInt(0) }

    /** 보낼 것을 묶음으로 나눈다. 노트 한 권의 줄은 되도록 한 묶음에 둔다. [emit]이 돌려준 크기의 합이 [most]를 넘으면 다음 묶음으로 넘어간다 */
    fun outgoing(): Sequence<List<Pair<String, String>>> {
        class Row(val table: String, val id: String, val owner: String)
        val rows = sql.query("SELECT tbl, id, owner FROM sync_row WHERE dirty = 1").use { c -> buildList { while (c.moveToNext()) add(Row(c.getString(0), c.getString(1), c.getString(2))) } }
        val book = if ("Page" in byName) sql.query("SELECT id, noteId FROM Page").use { c -> buildMap { while (c.moveToNext()) put("page:" + c.getString(0), "note:" + c.getString(1)) } } else emptyMap()
        return rows.groupBy { book[it.owner] ?: it.owner }.entries.sortedWith(compareBy({ e -> e.value.minOf { rank.getValue(it.table) } }, { it.key })).asSequence().map { e -> e.value.sortedBy { rank.getValue(it.table) }.map { it.table to it.id } }
    }
    /** 보낼 한 줄의 지금 내용. 그 사이에 사라졌으면 null */
    fun line(table: String, id: String): Line? { val saw = sql.query("SELECT saw FROM sync_row WHERE tbl = ? AND id = ?", arrayOf(table, id)).use { if (it.moveToFirst()) it.getString(0) else null }; val o = old(table, id) ?: return null
        if (o.gone) return Line(table, id, o.owner, o.trace, null, saw?.let(::Trace))
        val row = read(byName.getValue(table), id) ?: return null
        // 장부에 적은 뒤에 또 고쳤으면 다음에 보낸다. 적은 때와 내용이 어긋나지 않게 한다
        return if (mark(row) == o.hash) Line(table, id, o.owner, o.trace, row) else null }
    /** 올렸다. 올리는 사이에 또 바뀐 것은 남는다 */
    fun sent(lines: List<Triple<String, String, String>>) = db.runInTransaction { for ((t, id, trace) in lines) { val o = old(t, id) ?: continue; if (o.trace.text == trace) put(t, id, o.owner, o.hash, o.trace, o.gone, false, if (o.gone || byName.getValue(t).slim) null else read(byName.getValue(t), id)?.takeIf { mark(it) == o.hash }?.toString() ?: o.base) } }

    // ---- 받기

    /** [lines]를 두 번 읽는다. 적기 전에 지금 바뀐 것부터 장부에 적으므로 저장된 것이 묻히지 않는다 */
    fun take(me: String, first: Long, lines: () -> Sequence<Line>): Landed {
        val out = Landed()
        db.runInTransaction {
            open(); look(me, empty, first)
            sql.execSQL("PRAGMA defer_foreign_keys = ON")
            val spared = spared(lines)
            val waiting = sql.query("SELECT line FROM sync_wait").use { c -> buildList { while (c.moveToNext()) add(Line.read(JSONObject(c.getString(0)))) } }
            for (l in lines()) land(l, me, spared, out)
            waiting.sortedBy { rank[it.table] ?: 0 }.forEach { l -> sql.execSQL("DELETE FROM sync_wait WHERE tbl = ? AND id = ?", arrayOf(l.table, l.id)); land(l, me, emptySet(), out) }
            settle(out)
            writes.values.forEach { it.close() }; writes.clear()
        }
        return out
    }

    /** 다른 기기에서 지웠지만 그 기기가 못 본 글씨가 든 쪽과 노트. 지우지 않는다 */
    private fun spared(lines: () -> Sequence<Line>): Set<String> {
        if ("Page" !in byName) return emptySet()
        val gone = lines().filter { it.row == null && it.table in TOPS }.toList(); if (gone.isEmpty()) return emptySet()
        val keep = HashSet<String>(); val dead = gone.filter { it.table == "Page" }.mapTo(HashSet()) { it.id }
        fun unseen(q: String, id: String, saw: Trace) = sql.query("SELECT trace, dirty FROM sync_row r WHERE gone = 0 AND $q", arrayOf(id)).use { c -> var hit = false; while (!hit && c.moveToNext()) hit = c.getInt(1) == 1 || !saw.covers(Trace(c.getString(0))); hit }
        for (l in gone) { val saw = l.trace + (l.saw ?: Trace(""))
            if (l.table == "Page" && unseen("owner = 'page:' || ?", l.id, saw)) keep += "Page|" + l.id
            if (l.table == "Layer" && l.owner.removePrefix("page:") !in dead && (unseen("tbl = 'Stroke' AND id IN (SELECT id FROM Stroke WHERE layerId = ?)", l.id, saw) || unseen("tbl = 'Element' AND id IN (SELECT id FROM Element WHERE layerId = ?)", l.id, saw))) keep += "Layer|" + l.id }
        for (l in gone) if (l.table == "Note" && ids("SELECT id FROM Page WHERE noteId = ?", l.id).any { it !in dead || "Page|$it" in keep }) keep += "Note|" + l.id
        return keep
    }

    private fun land(l: Line, me: String, spared: Set<String>, out: Landed) {
        val t = byName[l.table] ?: return; val o = old(l.table, l.id)
        val row = l.row
        if (row == null && ("${l.table}|${l.id}" in spared || "Page|" + l.owner.removePrefix("page:") in spared)) {
            if (o != null && !o.gone && !o.trace.covers(l.trace)) put(l.table, l.id, o.owner, o.hash, (o.trace + l.trace).by(me, 0), false, true, o.base); return
        }
        if (o == null) { if (row == null) put(l.table, l.id, l.owner, "", l.trace, true, false, null, l.saw) else write(t, l, row, l.trace, false, row, out); return }
        if (o.trace.covers(l.trace)) return
        if (l.trace.covers(o.trace)) { if (row == null) drop(t, l, l.trace, out) else if (!o.gone && mark(row) == o.hash) put(l.table, l.id, l.owner, o.hash, l.trace, false, false, base(t, row)) else write(t, l, row, l.trace, false, row, out); return }
        // 두 기기에서 따로 고쳤다
        val both = o.trace + l.trace
        when {
            row == null && o.gone -> put(l.table, l.id, l.owner, "", both, true, o.dirty, null, l.saw)
            row == null -> put(l.table, l.id, o.owner, o.hash, both, false, o.dirty, o.base) // 지운 것보다 고친 것을 남긴다
            o.gone -> write(t, l, row, both, false, row, out)
            mark(row) == o.hash -> put(l.table, l.id, l.owner, o.hash, both, false, o.dirty, base(t, row))
            else -> {
                val mine = read(t, l.id) ?: return write(t, l, row, both, false, row, out)
                val theirs = l.trace.later(o.trace); val early = if (theirs) mine else row; val late = if (theirs) row else mine; val base = o.base?.let(::JSONObject)
                val made = join[t.name]?.invoke(base, early, late)
                val lost: Set<String>; val next: JSONObject; var redo = false
                if (made != null) { next = made; lost = emptySet(); redo = o.dirty && base != null }
                else if (o.dirty && base != null && !t.slim) { val b = blend(base.map(), early.map(), late.map(), t.units); next = JSONObject().also { j -> b.row.forEach { (k, v) -> j.put(k, v ?: JSONObject.NULL) } }; lost = b.lost; redo = true }
                else { next = late; lost = late.keys().asSequence().filterTo(HashSet()) { !same(late.opt(it), early.opt(it)) } }
                // 버려지는 쪽의 글을 남긴다. 합치는 기기가 어느 쪽이든 같다
                val left = if (theirs) mine else row
                if ((o.dirty || o.trace.last.second == me) && lost.any { it in t.loud && !(left.isNull(it) || left.optString(it).isBlank()) }) { out.clashes++; sql.execSQL("INSERT OR REPLACE INTO sync_clash VALUES (?,?,?,?)", arrayOf(t.name, l.id, left.toString(), System.currentTimeMillis())) }
                write(t, l, next, if (redo) both.by(me, 0) else both, redo, row, out)
            }
        }
    }

    private fun base(t: Kept, row: JSONObject) = if (t.slim) null else row.toString()
    private val columns = HashMap<String, List<String>>()
    private fun columns(t: Kept) = columns.getOrPut(t.name) { sql.query("SELECT * FROM `${t.name}` LIMIT 0").use { it.columnNames.toList() } }
    private val writes = HashMap<String, SupportSQLiteStatement>()
    private fun SupportSQLiteStatement.bind(i: Int, v: Any?, blob: Boolean) { when { v == null || v == JSONObject.NULL -> bindNull(i); blob -> bindBlob(i, Base64.decode(v as String, Base64.DEFAULT)); v is Boolean -> bindLong(i, if (v) 1 else 0); v is Int -> bindLong(i, v.toLong()); v is Long -> bindLong(i, v); v is Number -> bindDouble(i, v.toDouble()); else -> bindString(i, v.toString()) } }

    private fun write(t: Kept, l: Line, row: JSONObject, trace: Trace, dirty: Boolean, base: JSONObject, out: Landed) {
        seen(t, l.id, out)
        // REPLACE는 딸린 줄까지 지우므로 고치고, 없으면 넣는다
        val all = columns(t).filter(row::has); val rest = all - t.keys.toSet()
        fun st(kind: String, make: () -> String) = writes.getOrPut("$kind ${t.name} ${all.size}") { sql.compileStatement(make()) }
        val up = if (rest.isEmpty()) 0 else st("u") { "UPDATE `${t.name}` SET ${rest.joinToString { "`$it` = ?" }} WHERE ${t.keys.joinToString(" AND ") { "`$it` = ?" }}" }.run { clearBindings(); (rest + t.keys).forEachIndexed { i, k -> bind(i + 1, row.opt(k), k == INK) }; executeUpdateDelete() }
        if (up == 0) st("i") { "INSERT OR IGNORE INTO `${t.name}` (${all.joinToString { "`$it`" }}) VALUES (${all.joinToString { "?" }})" }.run { clearBindings(); all.forEachIndexed { i, k -> bind(i + 1, row.opt(k), k == INK) }; executeInsert() }
        // 적힌 그대로 다시 읽어 지문을 뜬다. 수의 꼴이 달라도 같은 것으로 본다
        put(t.name, l.id, l.owner, mark(row), trace, false, dirty, base(t, base)); seen(t, l.id, out); out.tables += t.name; if (!t.slim) out.rows += "${t.name}|${l.id}"; out.count++
    }
    private fun drop(t: Kept, l: Line, trace: Trace, out: Landed) {
        seen(t, l.id, out); sql.execSQL("DELETE FROM `${t.name}` WHERE " + (if (t.keys.size == 1) "`${t.keys[0]}`" else t.id()) + " = ?", arrayOf(l.id))
        put(t.name, l.id, l.owner, "", trace, true, false, null, l.saw); out.tables += t.name; if (!t.slim) out.rows += "${t.name}|${l.id}"; out.count++
    }
    /** 바뀌는 줄이 어느 노트의 것인지, 어떤 파일을 가리키는지 적어 둔다 */
    private fun seen(t: Kept, id: String, out: Landed) { when (t.name) {
        "Note" -> { out.notes += id; ids("SELECT cover FROM Note WHERE id = ? AND cover LIKE 'photo:%'", id).forEach { c -> kr.ocrnote.core.note.CoverShot.parse(c)?.path?.let { out.files += it } } }
        "Page" -> sql.query("SELECT noteId, pdfId FROM Page WHERE id = ?", arrayOf(id)).use { if (it.moveToFirst()) { out.notes += it.getString(0); if (!it.isNull(1)) out.files += "pdfs/${it.getString(1)}.pdf" } }
        "Layer", "Highlight", "Shortcut" -> out.notes += ids("SELECT noteId FROM Page WHERE id = (SELECT pageId FROM `${t.name}` WHERE id = ?)", id)
        "Element", "Stroke" -> sql.query("SELECT p.id, p.noteId FROM Page p JOIN Layer l ON l.pageId = p.id WHERE l.id = (SELECT layerId FROM `${t.name}` WHERE id = ?)", arrayOf(id)).use { if (it.moveToFirst()) { out.notes += it.getString(1); if (t.name == "Stroke") out.pages += it.getString(0) else ids("SELECT imagePath FROM Element WHERE id = ? AND imagePath IS NOT NULL", id).forEach { p -> out.files += p } } }
        "Recording" -> out.files += "recordings/$id.m4a"
    } }

    /** 놓일 곳이 아직 오지 않은 줄은 따로 두고 기다린다. 겹친 쪽 번호와 층 없는 쪽을 바로잡는다 */
    private fun settle(out: Landed) {
        val bad = HashMap<String, HashSet<String>>()
        for (t in tables) { val b = HashSet<String>()
            for ((col, up) in t.under) { b += ids("SELECT ${t.id()} FROM `${t.name}` WHERE `$col` NOT IN (SELECT `${byName.getValue(up).keys[0]}` FROM `$up`)"); bad[up]?.forEach { b += ids("SELECT ${t.id()} FROM `${t.name}` WHERE `$col` = ?", it) } }
            if (b.isNotEmpty()) bad[t.name] = b }
        for (t in tables.reversed()) bad[t.name]?.forEach { id -> val o = old(t.name, id) ?: return@forEach; val row = read(t, id) ?: return@forEach
            sql.execSQL("INSERT OR REPLACE INTO sync_wait VALUES (?,?,?)", arrayOf(t.name, id, Line(t.name, id, o.owner, o.trace, row).json().toString()))
            sql.execSQL("DELETE FROM `${t.name}` WHERE " + (if (t.keys.size == 1) "`${t.keys[0]}`" else t.id()) + " = ?", arrayOf(id)); sql.execSQL("DELETE FROM sync_row WHERE tbl = ? AND id = ?", arrayOf(t.name, id)) }
        for (t in tables) for ((col, up) in t.loose) sql.execSQL("UPDATE `${t.name}` SET `$col` = NULL WHERE `$col` IS NOT NULL AND `$col` NOT IN (SELECT id FROM `$up`)")
        if ("Page" !in byName) return
        for (id in ids("SELECT id FROM Page WHERE id NOT IN (SELECT pageId FROM Layer)")) sql.execSQL("INSERT INTO Layer (id, pageId, position, name, visible, hiddenForRetry) VALUES (?, ?, 0, '기본', 1, 0)", arrayOf(java.util.UUID.nameUUIDFromBytes("layer$id".toByteArray()).toString(), id))
        for (note in ids("SELECT noteId FROM Page GROUP BY noteId HAVING count(DISTINCT position) != count(*) OR max(position) != count(*) - 1")) { out.notes += note
            ids("SELECT id FROM Page WHERE noteId = ? ORDER BY position, id", note).forEachIndexed { i, id -> sql.execSQL("UPDATE Page SET position = ? WHERE id = ? AND position != ?", arrayOf(i, id, i)) } }
        // 찾기에 쓰는 글은 기기마다 다시 만든다
        out.pages.forEach { sql.execSQL("DELETE FROM SearchEntry WHERE pageId = ? AND kind IN ('HAND','READ')", arrayOf(it)) }
        out.notes.forEach { sql.execSQL("DELETE FROM SearchEntry WHERE noteId = ? AND kind NOT IN ('PDF','HAND','READ')", arrayOf(it)) }
    }

    // ---- 겹친 것

    fun clashes(): List<Clash> { open(); return sql.query("SELECT tbl, id, line, at FROM sync_clash ORDER BY at DESC").use { c -> buildList { while (c.moveToNext()) add(Clash(c.getString(0), c.getString(1), JSONObject(c.getString(2)), c.getLong(3))) } } }
    /** 지금 적혀 있는 줄 */
    fun row(table: String, id: String): JSONObject? = read(byName.getValue(table), id)
    fun dismiss(c: Clash) = sql.execSQL("DELETE FROM sync_clash WHERE tbl = ? AND id = ?", arrayOf(c.table, c.id))
    /** 버려진 쪽을 되살린다. 지금 것과 자리를 바꾸므로 다시 누르면 돌아온다. 이미 지워진 것이면 false */
    fun swap(c: Clash): Boolean = db.runInTransaction<Boolean> { val t = byName.getValue(c.table); val now = read(t, c.id) ?: return@runInTransaction false; val part = t.loud.filter(c.row::has)
        sql.compileStatement("UPDATE `${t.name}` SET ${part.joinToString { "`$it` = ?" }} WHERE `${t.keys[0]}` = ?").use { s -> part.forEachIndexed { i, k -> s.bind(i + 1, c.row.opt(k), false) }; s.bindString(part.size + 1, c.id); s.executeUpdateDelete() }
        if (t.name == "Element") ids("SELECT p.noteId FROM Page p JOIN Layer l ON l.pageId = p.id JOIN Element e ON e.layerId = l.id WHERE e.id = ?", c.id).forEach { sql.execSQL("DELETE FROM SearchEntry WHERE noteId = ? AND kind NOT IN ('PDF','HAND','READ')", arrayOf(it)) }
        sql.execSQL("UPDATE sync_clash SET line = ? WHERE tbl = ? AND id = ?", arrayOf(now.toString(), c.table, c.id)); true }

    companion object {
        private const val INK = "points"
        private val TOPS = setOf("Note", "Page", "Layer")
        private fun same(a: Any?, b: Any?) = plain(a) == plain(b)
        private fun plain(v: Any?): String? = when (v) { null, JSONObject.NULL -> null; is Boolean -> if (v) "1" else "0"; is Number -> { val d = v.toDouble(); if (v is Double || v is Float) { if (d == Math.rint(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString() } else v.toString() }; else -> v.toString() }
        private fun JSONObject.map() = keys().asSequence().associateWith { k -> opt(k).takeIf { it != JSONObject.NULL }.let { v -> if (v is Number && v !is Long) (v.toDouble().let { d -> if (d == Math.rint(d) && kotlin.math.abs(d) < 1e15) d.toLong() else d }) else v } }
        /** 내용의 지문. 빈 칸은 세지 않아서 나중에 칸이 늘어도 그대로다 */
        fun mark(row: JSONObject): String { val d = MessageDigest.getInstance("SHA-256"); row.keys().asSequence().sorted().forEach { k -> plain(row.opt(k))?.let { v -> d.update(k.toByteArray()); d.update(0); d.update(v.toByteArray()); d.update(1) } }
            return Base64.encodeToString(d.digest(), 0, 15, Base64.NO_WRAP) }

        private const val IN = "layerId IN (SELECT id FROM Layer WHERE pageId = ?)"
        val noteTables = listOf(
            Kept("Folder", loud = setOf("name")), Kept("Note", loud = setOf("title"), loose = listOf("folderId" to "Folder", "shelfId" to "Folder")), Kept("Page", under = listOf("noteId" to "Note"), units = listOf(setOf("paper", "paperData", "width", "height"))),
            Kept("Layer", under = listOf("pageId" to "Page")), Kept("Shortcut", under = listOf("pageId" to "Page"), units = listOf(setOf("x", "y", "w", "h"))), Kept("Highlight", loud = setOf("memo"), under = listOf("pageId" to "Page"), units = listOf(setOf("area", "quote"))),
            Kept("Element", loud = setOf("text", "grid", "formatting"), under = listOf("layerId" to "Layer"), units = listOf(setOf("x", "y", "w", "h", "angle"), setOf("text", "grid", "formatting"))), Kept("Stroke", slim = true, under = listOf("layerId" to "Layer")),
            Kept("TableForm"), Kept("Recording", under = listOf("noteId" to "Note")), Kept("Tag"), Kept("Excerpt", under = listOf("snapshotId" to "Note"), loose = listOf("noteId" to "Note")), Kept("ExcerptTag", listOf("excerptId", "tagId"), under = listOf("excerptId" to "Excerpt", "tagId" to "Tag")),
            Kept("StudyBundle", listOf("bookId"), under = listOf("bookId" to "Note")), Kept("Member", listOf("bookId", "noteId"), under = listOf("bookId" to "StudyBundle", "noteId" to "Note")), Kept("Review", units = listOf(setOf("due", "days"))))
        fun notes(db: NoteDatabase) = Ledger(db, noteTables, mapOf("folder" to listOf("Folder" to "id = ?"), "tag" to listOf("Tag" to "id = ?"), "note" to listOf("Note" to "id = ?"),
            "page" to listOf("Page" to "id = ?", "Layer" to "pageId = ?", "Shortcut" to "pageId = ?", "Highlight" to "pageId = ?", "Element" to IN, "Stroke" to IN), "table" to listOf("TableForm" to "id = ?"), "recording" to listOf("Recording" to "id = ? AND durationMs > 0"),
            "excerpt" to listOf("Excerpt" to "id = ?", "ExcerptTag" to "excerptId = ?"), "bundle" to listOf("StudyBundle" to "bookId = ?"), "member" to listOf("Member" to "bookId || '|' || noteId = ?"), "review" to listOf("Review" to "id = ?")))
    }
}
