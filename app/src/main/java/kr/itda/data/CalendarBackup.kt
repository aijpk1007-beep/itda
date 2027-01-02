package kr.itda.data

import android.app.Application
import android.content.Context
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kr.ocrnote.core.note.part
import kr.ocrnote.core.note.transferBackup
import kr.ocrnote.core.note.verified
import kr.ocrnote.data.BackupExtra
import kr.ocrnote.data.row
import org.json.JSONObject

class ItdaApp : Application() {
    override fun onCreate() { super.onCreate(); BackupExtra.installed = CalendarBackup(this) }
}

/** 일정, 할 일, 메모, 복무, 이음, 이음 판, 이음 탭, 풍경첩, 링크, 이은 그림, 보기 설정을 노트 백업 파일에 함께 넣는다 */
class CalendarBackup(private val c: Context) : BackupExtra {
    private val db get() = Store.get(c)

    override fun save(zip: ZipOutputStream, tick: () -> Unit): Int {
        val pictures = LinkedHashSet<String>()
        zip.part(ROWS) { out ->
            val w = out.bufferedWriter()
            db.runInTransaction {
                val sql = db.openHelper.writableDatabase
                TABLES.forEach { t -> sql.query("SELECT * FROM `$t`").use { l -> while (l.moveToNext()) { tick(); w.write(l.row().put(TABLE, t).toString()); w.newLine() } } }
            }
            w.flush()
        }
        zip.part(PREFS) { out -> out.write(ViewPrefs.dump(c).toString().toByteArray()) }
        DIRS.forEach { d -> File(c.filesDir, d).listFiles()?.filter { it.isFile && NAME.matches(it.name) }?.sortedBy { it.name }?.forEach { pictures += "$d/${it.name}" } }
        var n = 2
        pictures.forEach { p -> val f = File(c.filesDir, p); if (f.isFile) { zip.part(PRE + p) { out -> f.inputStream().use { it.transferBackup(out, tick) } }; n++ } }
        return n
    }

    override fun load(zip: ZipFile, replace: Boolean, tick: () -> Unit): Int {
        if (zip.getEntry(ROWS) == null) return 0
        val files = zip.entries().asSequence().map { it.name }.filter { it.startsWith(PRE) && it != ROWS && it != PREFS }.toList()
        val look = zip.verified(PREFS) { JSONObject(String(it.readBytes())) }
        val made = mutableListOf<File>()
        try {
            files.forEach { name ->
                val (dir, file) = name.removePrefix(PRE).split('/').also { require(it.size == 2 && it[0] in DIRS && NAME.matches(it[1])) }
                val to = File(File(c.filesDir, dir).apply { mkdirs() }, file)
                // 그림은 한 번 만들면 바뀌지 않는다. 있는 것은 그대로 두고 백업이 온전한지만 본다
                if (to.exists()) zip.verified(name) { it.transferBackup(NOWHERE, tick) }
                else { made += to; zip.verified(name) { i -> to.outputStream().use { i.transferBackup(it, tick) } } }
            }
            var fresh = replace
            db.runInTransaction {
                val sql = db.openHelper.writableDatabase
                if (replace) TABLES.forEach { sql.execSQL("DELETE FROM `$it`") }
                else fresh = listOf("event", "todo", "work_record", "memo").all { t -> sql.query("SELECT count(*) FROM `$t`").use { it.moveToFirst(); it.getInt(0) == 0 } }
                val columns = TABLES.associateWith { t -> sql.query("SELECT * FROM `$t` LIMIT 0").use { it.columnNames.toList() } }
                zip.verified(ROWS) { input ->
                    val r = input.bufferedReader()
                    while (true) {
                        tick()
                        val row = JSONObject(r.readLine() ?: break); val t = row.getString(TABLE)
                        val keys = columns.getValue(t).filter(row::has)
                        // 더할 때 이미 있는 것은 지금 것을 남긴다
                        sql.execSQL("INSERT OR IGNORE INTO `$t` (${keys.joinToString { "`$it`" }}) VALUES (${keys.joinToString { "?" }})", keys.map { k -> row.get(k).takeIf { it != JSONObject.NULL } }.toTypedArray())
                    }
                }
            }
            if (fresh) ViewPrefs.fill(c, look)
        } catch (e: Throwable) { made.forEach { it.delete() }; throw e }
        restored.value++
        return files.size + 2
    }

    override fun describe(zip: ZipFile): String {
        if (zip.getEntry(ROWS) == null) return ""
        val n = HashMap<String, Int>()
        zip.verified(ROWS) { i -> i.bufferedReader().lineSequence().forEach { l -> val t = JSONObject(l).getString(TABLE); n[t] = (n[t] ?: 0) + 1 } }
        return listOf("event" to "일정", "todo" to "할 일", "memo" to "메모", "work_record" to "복무", "tie" to "이음", "link" to "링크").mapNotNull { (t, k) -> n[t]?.let { "$k ${it}개" } }.joinToString(", ").ifEmpty { "일정 없음" }
    }

    companion object {
        private const val PRE = "itda/"
        private const val ROWS = "itda/rows.jsonl"
        private const val PREFS = "itda/view.json"
        private const val TABLE = "_table"
        private val TABLES = listOf("event", "memo", "tie", "board", "todo", "work_record", "ieum", "sight", "trip", "link")
        /** 이은 사진, 이은 부분의 그림, 이음 탭에 넣은 그림, 내 명소의 그림 */
        private val DIRS = listOf("photos", "ties", "ieum", "sights")
        private val NAME = Regex("[A-Za-z0-9_-]+(\\.[a-z0-9]+)?")
        private val NOWHERE = object : java.io.OutputStream() { override fun write(b: Int) {}; override fun write(b: ByteArray, off: Int, len: Int) {} }
        /** 되돌릴 때마다 하나씩 는다. 열려 있는 화면이 설정과 알림을 다시 읽는다 */
        val restored = MutableStateFlow(0)
    }
}
