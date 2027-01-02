package kr.itda.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.UUID
import kr.itda.core.Scene
import kr.itda.core.apart

/** 내 자리 하나: 우리 집, 회사처럼 늘 있는 곳. [pic]은 고른 그림. 풍경의 이름이거나 [nestDir]의 파일이다. 없으면 그 자리에 맞는 그림이 나온다 */
data class Nest(val id: String, val name: String, val lat: Double? = null, val lon: Double? = null, val pic: Shelf? = null)
/** 내 자리의 그림을 두는 곳. 백업과 동기화가 보지 않는 폴더다 */
fun nestDir(c: Context) = File(c.noBackupFilesDir, "nests")
/** 내가 넣은 그림 파일. 명소의 그림이 아니면 내 자리의 그림이다 */
fun sightPic(c: Context, name: String): File = File(sightDir(c), name).takeIf { it.exists() } ?: File(nestDir(c), name)

/**
 * 내 자리. 명소가 아니라서 가본 곳, 여행, 사진에서 찾기에 들지 않는다.
 * 자리는 이 기기에만 적는다. 따로 둔 이 파일은 동기화와 백업, 공유가 보지 않는다
 */
class Nests(private val app: Context) {
    private val kept = app.getSharedPreferences("nests", Context.MODE_PRIVATE)
    var all by mutableStateOf(kept.getString("all", null).orEmpty().lines().mapNotNull(::read)); private set
    private fun read(l: String): Nest? { val c = l.split('\t'); return if (c.size < 4) null else Nest(c[0], c[1], c[2].toDoubleOrNull(), c[3].toDoubleOrNull(), readShelf(c.getOrNull(4)).firstOrNull()) }
    private fun put(l: List<Nest>) { all = l; kept.edit().putString("all", l.joinToString("\n") { n -> listOf(n.id, n.name.replace(Regex("\\s"), " "), n.lat ?: "", n.lon ?: "", n.pic?.let { listOf(it).text() }.orEmpty()).joinToString("\t") }).apply() }
    fun set(n: Nest) = put(if (all.any { it.id == n.id }) all.map { if (it.id == n.id) n else it } else all + n)
    /** 지운다. 되돌리는 일을 준다 */ fun remove(id: String): () -> Unit { val was = all; put(was.filter { it.id != id }); return { put(was) } }
    /** 와 있는 내 자리. 실내에서는 잰 자리가 흔들리므로 [was]에 있었으면 조금 더 벗어나야 나간 것으로 본다 */
    fun near(lat: Double, lon: Double, was: String?): Nest? = all.mapNotNull { n -> if (n.lat == null || n.lon == null) null else n to apart(lat, lon, n.lat, n.lon) }.filter { (n, d) -> d <= if (n.id == was) .35 else .25 }.minByOrNull { it.second }?.first
    /** 고른 그림. 없거나 이 기기에서 사라졌으면 null */
    fun scene(n: Nest): Scene? { val p = n.pic ?: return null; return if ('.' in p.file) Scene(p.file, "", (p.line ?: .64).toFloat(), false, emptyList(), file = p.file, dark = p.dark).takeIf { File(nestDir(app), p.file).exists() }
        else (Scenery.scenes(app).asSequence() + Scenery.more(app).values.asSequence().flatten()).firstOrNull { it.key == p.file }?.takeIf { Scenery.has(app, it.key) }?.copy(name = "") }
    /** 내가 넣은 명소의 그림은 그 명소를 지워도 남게 베껴 둔다 */
    fun take(x: Scene): Shelf { val f = x.file ?: return Shelf(x.key); val to = nestDir(app).apply { mkdirs() }; for (n in listOfNotNull(f, x.dark)) File(sightDir(app), n).let { if (it.exists() && !File(to, n).exists()) it.copyTo(File(to, n)) }; return Shelf(f, x.line.toDouble(), x.dark) }
    /** 아무 자리도 쓰지 않는 그림을 치운다 */
    fun sweep() { val used = all.flatMapTo(HashSet()) { listOfNotNull(it.pic?.file, it.pic?.dark) }; nestDir(app).listFiles()?.forEach { if (it.name !in used && System.currentTimeMillis() - it.lastModified() > 86_400_000) it.delete() } }
    companion object { fun id() = UUID.randomUUID().toString(); val NAMES = listOf("우리 집", "회사", "부모님 댁") }
}
