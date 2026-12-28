package kr.itda.sync

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import java.io.File
import kr.itda.data.Store
import kr.ocrnote.data.Journal
import kr.ocrnote.data.Landed
import kr.ocrnote.data.Ledger
import kr.ocrnote.data.NoteDatabase
import kr.ocrnote.data.NoteStore

/** 메모리에 있는 드라이브. 이름과 크기와 잠긴 내용만 안다 */
class FakeCloud : Cloud {
    class Item(val kind: Kind, val blob: Blob, val body: ByteArray)
    val items = ArrayList<Item>(); private var n = 0
    /** 이만큼 부른 뒤에 끊는다 */ var cut = Int.MAX_VALUE; var fail: (() -> Exception)? = null
    private fun call() { fail?.let { throw it() }; if (cut-- <= 0) throw Refused.Later(503) }
    @Synchronized override fun list(kind: Kind): List<Blob> { call(); return items.filter { it.kind == kind }.map { it.blob } }
    @Synchronized override fun get(blob: Blob, to: File) { call(); to.writeBytes((items.find { it.blob.id == blob.id } ?: throw Refused.Gone()).body) }
    @Synchronized override fun put(kind: Kind, name: String, from: File): Blob { call(); val b = from.readBytes(); return Blob("id${n}", name, b.size.toLong(), 1000L + n++).also { items += Item(kind, it, b) } }
    @Synchronized override fun remove(blob: Blob) { call(); items.removeAll { it.blob.id == blob.id } }
    override fun owner(): Owner? = Owner("sample@example.com", 10, 100)
}

/** 파일과 설정을 따로 쓰는 기기 하나 */
class Machine(base: Context, val name: String, private val cloud: Cloud, val vault: Vault, first: Long = if (name == "a") 1000 else 1, heap: Int = 40) {
    val context: Context = object : ContextWrapper(base) {
        override fun getFilesDir() = File(super.getFilesDir(), "dev-$name").apply { mkdirs() }
        override fun getCacheDir() = File(super.getCacheDir(), "dev-$name").apply { mkdirs() }
        override fun getSharedPreferences(n: String, mode: Int) = super.getSharedPreferences("$name-$n", mode)
    }
    val db = Room.inMemoryDatabaseBuilder(base, Store::class.java).addCallback(Journal.calendar).allowMainThreadQueries().build()
    val book = Room.inMemoryDatabaseBuilder(base, NoteDatabase::class.java).addCallback(Journal.notes).allowMainThreadQueries().build()
    val store = NoteStore(book, context.filesDir)
    val rows = Rows(context, db); val notes = Ledger.notes(book); val view = context.getSharedPreferences("view", 0); var now = 1_000_000L; var after: () -> Unit = {}
    val engine = Engine(cloud, vault, name, "기기 $name", listOf(Side("c", rows.ledger) { take -> val was = rows.prefs(); take().also { rows.reflect(was) } }, Side("n", notes) { take -> take().also { after() } }), rows, { store.files() }, context.filesDir, File(context.cacheDir, "sync"), first, heap = heap, clock = { now })
    suspend fun sync(big: Boolean = true) = engine.round(big)
    fun file(path: String) = File(context.filesDir, path)
    fun put(path: String, body: ByteArray) = file(path).run { parentFile!!.mkdirs(); writeBytes(body) }
    fun close() { db.close(); book.close() }
}
