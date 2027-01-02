package kr.itda.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.core.Scene
import kr.itda.core.common
import kr.itda.core.readGrounds
import kr.itda.core.readScenes
import kr.itda.core.shaped

/**
 * 풍경 그림. 그림은 앱에 들지 않고, 사용자가 `풍경 넣기`로 넣은 풍경 묶음에서 이 기기의 앱 폴더로 옮겨 온다. 앱에는 처음 그림(busan)만 들었다.
 * 묶음은 zip이다: pack.txt(이름과 판), index.txt와 where.txt(그 묶음의 명소), 명소마다 <이름>.webp와 _n, _m, _l. 만드는 법은 design/scene/pack.py에 있다.
 * 같은 명소의 다른 그림은 more.txt에 <명소>_<번호>로 적혀 온다. 다른 그림만 든 묶음에는 index.txt와 where.txt가 없다.
 * 명소의 자리와 모양은 앱에도 들어 있어, 묶음이 없어도 사진에서 찾기와 가본 곳은 그대로 된다.
 */
object Scenery {
    /** 앱에 든 그림 */ const val BASIC = "busan"
    private const val MOST = 4L shl 20
    private val KEY = Regex("[a-z][a-z0-9_]{0,39}"); private val PIC = Regex("([a-z][a-z0-9_]{0,39})\\.webp"); private val ID = Regex("[a-z0-9-]{1,30}")
    /** 그림이 새로 들어오면 오른다. 읽어 둔 그림을 다시 읽게 한다 */ var turn by mutableIntStateOf(0); private set
    /** 넣는 중이면 0에서 1 */ var busy by mutableStateOf(false); private set
    var done by mutableFloatStateOf(0f); private set
    /** 넣은 뒤의 한마디 */ var said by mutableStateOf(""); private set
    @Volatile private var keys: Pair<String, Set<String>>? = null; @Volatile private var list: Pair<String, List<Scene>>? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun dir(c: Context) = File(c.filesDir, "scenery")
    private fun files(c: Context): Set<String> { val t = "$turn ${c.filesDir}"; keys?.takeIf { it.first == t }?.let { return it.second }; return dir(c).list().orEmpty().filterTo(HashSet()) { it.endsWith("_m.webp") }.mapTo(HashSet()) { it.removeSuffix("_m.webp") }.also { keys = t to it } }
    /** 비에 젖은 그림이나 눈 쌓인 그림이 있나 */ fun has(c: Context, key: String, wear: kr.itda.core.Wear) = File(dir(c), "$key${wear.tail}.webp").isFile
    fun has(c: Context, key: String) = key == BASIC || key in files(c)
    /** 그림 하나를 연다. 묶음에 없으면 앱에 든 것을 찾는다 */
    fun open(c: Context, name: String): InputStream = File(dir(c), name).takeIf { it.isFile }?.inputStream() ?: c.assets.open("scene/$name")

    /** 앱에 든 명소와 묶음에 실려 온 명소. 같은 명소면 새 판을 쓴다 */
    fun scenes(c: Context): List<Scene> { val t = "$turn ${c.filesDir}"; list?.takeIf { it.first == t }?.let { return it.second }
        fun asset(n: String) = c.assets.open("scene/$n.txt").use { it.readBytes().decodeToString() }
        val own = asset("index"); var all = runCatching { read(own, asset("where")) }.getOrDefault(emptyList()); val rev = revOf(own)
        dir(c).listFiles { f -> f.name.endsWith(".index.txt") }.orEmpty().map { f -> val text = f.readText(); Triple(revOf(text), text, File(f.path.removeSuffix(".index.txt") + ".where.txt")) }.sortedBy { it.first }.forEach { (r, text, where) -> val l = runCatching { read(text, where.readText()) }.getOrDefault(emptyList()).associateBy { it.key }
            val had = all.mapTo(HashSet()) { it.key }; if (r > rev) all = all.map { l[it.key] ?: it }; all = all + l.values.filter { it.key !in had } }
        return all.also { list = t to it } }
    @Volatile private var others: Pair<String, Map<String, List<Scene>>>? = null
    /** 명소마다 더 있는 그림 */
    fun more(c: Context): Map<String, List<Scene>> { val t = "$turn ${c.filesDir}"; others?.takeIf { it.first == t }?.let { return it.second }
        return dir(c).listFiles { f -> f.name.endsWith(".more.txt") }.orEmpty().sortedBy { it.name }.flatMap { runCatching { readScenes(it.readText()) }.getOrDefault(emptyList()) }.distinctBy { it.key }.groupBy { it.key.substringBeforeLast('_') }.mapValues { (_, l) -> l.sortedBy { it.key.substringAfterLast('_').toIntOrNull() ?: 0 } }.also { others = t to it } }
    private fun read(index: String, where: String) = readScenes(index).shaped(runCatching { readGrounds(where) }.getOrDefault(emptyMap()))
    /** 목록의 첫 줄 끝에 적힌 판 */ private fun revOf(text: String) = text.lineSequence().first().substringAfterLast("판 ", "").trim().toIntOrNull() ?: 0

    /** 고른 묶음들을 차례로 넣는다. 창을 닫아도 이어서 한다 */
    fun add(c: Context, l: List<Uri>) { if (busy || l.isEmpty()) return; busy = true; done = 0f; said = ""; val app = c.applicationContext
        scope.launch { val got = ArrayList<Pack>(); var bad = ""
            for ((i, u) in l.withIndex()) try { got += withContext(Dispatchers.IO) { take(app, u) { done = (i + it) / l.size } } } catch (e: Refused) { bad = e.message!! } catch (e: Exception) { bad = if (dir(app).usableSpace < 20L shl 20) "저장 공간이 모자라요" else "파일을 읽지 못했어요" }
            if (got.isNotEmpty()) fresh(); busy = false
            val spots = got.filter { it.count > 0 }; val more = got.sumOf { it.more }; val shared = got.sumOf { it.shared }
            said = listOfNotNull(if (spots.isNotEmpty()) "${spots.flatMap { it.places }.distinct().joinToString(", ")} 풍경 ${spots.sumOf { it.count }}곳을 넣었어요" else null, if (shared > 0) "공용 풍경 ${shared}장을 넣었어요" else null, if (more > 0) "넘겨 볼 그림 ${more}장을 ${if (spots.isEmpty()) "" else "함께 "}넣었어요" else null, bad.ifEmpty { null }?.let { if (l.size > 1) "넣지 못한 파일이 있어요. $it" else it }).joinToString(". "); android.widget.Toast.makeText(app, said, android.widget.Toast.LENGTH_LONG).show() } }
    /** 지금까지 나눠 준 묶음. 차례는 묶음의 번호다 */
    private val PACKS = listOf("first" to "1 부산 서울 제주 경상 강원", "jeonnam" to "2 전남", "jeonbuk" to "3 전북", "gwangju" to "4 광주", "busan2" to "5 부산 추가", "more1" to "6 넘겨 보기", "seoul2" to "7 서울 추가", "capital" to "8 인천 경기", "chungnam" to "9 충남", "chungbuk" to "10 충북", "daejeon" to "11 대전 세종", "common" to "12 공용")
    /** 묶음의 이름과 이 기기에 들었는지. 앱이 모르는 새 묶음은 든 지역으로 부른다 */
    fun packs(c: Context): List<Pair<String, Boolean>> { val had = dir(c).list().orEmpty().filter { it.endsWith(".index.txt") || it.endsWith(".more.txt") }.mapTo(LinkedHashSet()) { it.substringBefore('.') }
        return PACKS.map { (id, n) -> n to (id in had) } + had.filter { id -> PACKS.none { it.first == id } }.map { id -> (runCatching { readScenes(File(dir(c), "$id.index.txt").readText()).map { it.region }.distinct().joinToString(" ") }.getOrNull()?.ifEmpty { null } ?: "넘겨 보기") to true } }
    /** 그림이 바뀌었다고 알린다 */ internal fun fresh() { turn++ }
    fun hush() { said = "" }

    private class Refused(m: String) : Exception(m)
    class Pack(val places: List<String>, val count: Int, /** 같은 명소의 다른 그림 */ val more: Int = 0, /** 공용 그림 */ val shared: Int = 0)
    /** 묶음 하나를 옮겨 온다. 끝까지 읽고 살핀 다음에만 제자리에 놓아, 도중에 끊겨도 있던 그림이 상하지 않는다 */
    internal fun take(c: Context, u: Uri, tick: (Float) -> Unit): Pack { val new = File(c.filesDir, "scenery.new"); new.deleteRecursively(); check(new.mkdirs())
        try { val size = runCatching { c.contentResolver.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null } }.getOrNull() ?: 0
            if (size > 0 && new.usableSpace < size + (20L shl 20)) throw Refused("저장 공간이 모자라요"); var read = 0L; val text = HashMap<String, String>(); val pics = HashSet<String>()
            val from = object : FilterInputStream(c.contentResolver.openInputStream(u) ?: throw IOException()) { override fun read(b: ByteArray, o: Int, n: Int) = super.read(b, o, n).also { if (it > 0) read += it } }
            ZipInputStream(from.buffered(1 shl 16)).use { zip -> var n = 0; var shown = 0f
                while (true) { val e = zip.nextEntry ?: break; if (++n > 8000) throw Refused(NOT); val name = e.name
                    when { name == "pack.txt" || name == "index.txt" || name == "where.txt" || name == "more.txt" -> text[name] = zip.limited().decodeToString()
                        PIC.matches(name) -> { val b = zip.limited(); if (b.size < 16 || String(b, 0, 4, Charsets.ISO_8859_1) != "RIFF" || String(b, 8, 4, Charsets.ISO_8859_1) != "WEBP") throw Refused(NOT); File(new, name).writeBytes(b); pics += name.removeSuffix(".webp") } }
                    if (size > 0) (read / size.toFloat()).coerceAtMost(1f).let { if (it - shown > .01f) { shown = it; tick(it) } } } }
            val head = text["pack.txt"]?.lines().orEmpty(); if (head.firstOrNull() != "itda-scenery 1") throw Refused(if (head.firstOrNull()?.startsWith("itda-scenery ") == true) "새 앱에서 만든 묶음이에요. 앱을 먼저 새로 받아 주세요" else NOT)
            val id = head.firstOrNull { it.startsWith("id ") }?.drop(3)?.trim()?.takeIf { ID.matches(it) } ?: throw Refused(NOT); val extra = text["more.txt"]; val index = text["index.txt"]; val where = text["where.txt"]; if (extra == null && (index == null || where == null)) throw Refused(NOT)
            val l = if (index == null || where == null) emptyList() else runCatching { read(index, where) }.getOrNull()?.filter { KEY.matches(it.key) }.orEmpty(); val m = extra?.let { runCatching { readScenes(it) }.getOrNull() }?.filter { KEY.matches(it.key) }.orEmpty(); if (l.isEmpty() && (index != null || m.isEmpty()) || (l + m).any { x -> listOf("", "_m", "_l").any { x.key + it !in pics } }) throw Refused("풍경 묶음이 온전하지 않아요. 다시 받아 주세요")
            if (index != null && where != null) { File(new, "$id.index.txt").writeText(index); File(new, "$id.where.txt").writeText(where) }; if (extra != null) File(new, "$id.more.txt").writeText(extra); val to = dir(c).apply { mkdirs() }
            // 목록은 그림이 모두 놓인 다음에 놓는다
            new.listFiles().orEmpty().sortedBy { it.name.endsWith(".txt") }.forEach { f -> val t = File(to, f.name); if (!f.renameTo(t)) { t.delete(); if (!f.renameTo(t)) throw IOException() } }
            val named = l.filter { it.name.isNotEmpty() }; return Pack(named.map { it.region }.distinct(), named.size, m.size, l.count { it.common })
        } finally { new.deleteRecursively() } }
    private const val NOT = "풍경 묶음 파일이 아니에요"
    private fun InputStream.limited(): ByteArray { val out = java.io.ByteArrayOutputStream(); val b = ByteArray(1 shl 14); while (true) { val n = read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > MOST) throw Refused(NOT) }; return out.toByteArray() }
}
