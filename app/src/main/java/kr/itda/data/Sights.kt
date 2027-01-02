package kr.itda.data

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kr.itda.core.PLAIN
import kr.itda.core.Scene
import kr.itda.core.Trip
import kr.itda.core.Visit
import kr.itda.core.plain
import kr.itda.core.plainScene
import kr.itda.core.readPlain
import kr.itda.core.readVisits
import kr.itda.core.text
import kr.itda.core.with

/** 내가 넣은 명소의 그림을 두는 곳 */
fun sightDir(c: Context) = File(c.filesDir, "sights")

/** 내 명소에 넣은 그림 한 장. [dark]는 같은 구도의 밤 그림 */
data class Shelf(val file: String, val line: Double? = null, val dark: String? = null, /** 앱의 이 그림을 바꾼 것이면 그 그림의 이름 */ val from: String? = null)
/** 한 줄에 그림 하나: 파일, 땅이 시작하는 높이, 밤 그림, 바꾼 그림 */
fun readShelf(t: String?): List<Shelf> = t.orEmpty().lines().filter { it.isNotBlank() }.map { l -> val c = l.split('|'); Shelf(c[0], c.getOrNull(1)?.toDoubleOrNull(), c.getOrNull(2)?.ifEmpty { null }, c.getOrNull(3)?.ifEmpty { null }) }
fun List<Shelf>.text(): String? = ifEmpty { null }?.joinToString("\n") { "${it.file}|${it.line ?: ""}|${it.dark ?: ""}" + (it.from?.let { k -> "|$k" } ?: "") }
/** 내가 넣은 그림 모두. 처음 넣은 것이 앞이다 */
val SightRow.shelf: List<Shelf> get() = (if (file == null) emptyList() else listOf(Shelf(file, line, dark))) + readShelf(pics)
/** 뺀 그림의 이름들 */
val SightRow.hidden: Set<String> get() = hid.orEmpty().lines().filterTo(LinkedHashSet()) { it.isNotBlank() }
fun SightRow.shelved(l: List<Shelf>): SightRow = l.first().let { copy(file = it.file, line = it.line, dark = it.dark, pics = l.drop(1).text()) }
/** 이 명소가 쓰는 그림 파일 */
fun SightRow.pictures(): List<String> = shelf.flatMap { listOfNotNull(it.file, it.dark) }

/** 아무 명소도 쓰지 않는 그림을 치운다. 방금 지운 것은 되돌릴 수 있게 하루를 둔다 */
fun sweepSights(c: Context, l: List<SightRow>, now: Long = System.currentTimeMillis()) { val used = l.flatMapTo(HashSet()) { it.pictures() }; sightDir(c).listFiles()?.forEach { f -> if (f.name !in used && now - f.lastModified() > 86_400_000) f.delete() } }

/** 풍경첩. 앱에 든 명소와 내가 넣은 명소에, 가본 곳과 가고 싶은 곳을 적는다. 이름과 자리는 이 기기에 두고, 동기화를 켰을 때만 잠가서 다른 기기로 간다 */
class Sights(private val app: Context, private val saveTrips: (List<Trip>, List<String>) -> Unit = { _, _ -> }, private val save: (List<SightRow>, List<String>) -> Unit = { _, _ -> }) {
    private var named: Pair<List<Scene>, List<Scene>>? = null
    private val built: List<Scene> get() { val l = Scenery.scenes(app); return named?.takeIf { it.first === l }?.second ?: l.filter { it.name.isNotEmpty() }.also { named = l to it } }
    private var rows by mutableStateOf<Map<String, SightRow>>(emptyMap()); var ready by mutableStateOf(false); private set
    var mine by mutableStateOf<List<Scene>>(emptyList()); private set
    /** 근처에 가면 Home에 보일 내 명소 */ var nearby by mutableStateOf<List<Scene>>(emptyList()); private set
    /** Home에서 방금 넣은 곳. 되돌릴 수 있게 잠깐 보인다 */ var added by mutableStateOf<String?>(null)
    /** 지금 있는 자리. 가까운 순서에만 쓰고 적지 않는다 */ var me by mutableStateOf<Pair<Double, Double>?>(null)
    /** 최근에 본 시도. 이 앱을 켠 동안만 안다 */ var lately by mutableStateOf<List<String>>(emptyList())
    /** 지도에서 마지막에 본 자리. 이 앱을 켠 동안만 안다 */ var looked: kr.itda.core.MapAt? = null
    /** 그림 없는 명소 가운데 무언가 적은 곳. 적는 순간부터 다른 명소와 똑같이 다룬다 */ private var met by mutableStateOf<List<Scene>>(emptyList())
    /** 그림 없는 명소의 목록. 풍경첩이나 찾기를 열 때 읽는다 */ var plain by mutableStateOf<Map<String, kr.itda.core.Plain>>(emptyMap()); private set
    suspend fun loadPlain() { if (plain.isEmpty()) plain = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { readPlain(app.assets.open("scene/plain.txt").use { it.readBytes().decodeToString() }).associateBy { it.scene.key } }.getOrDefault(emptyMap()) } }
    val all: List<Scene> get() = built + mine + met
    /** 아직 아무것도 적지 않은 그림 없는 명소 */ val rest: List<kr.itda.core.Plain> by androidx.compose.runtime.derivedStateOf { val had = met.mapTo(HashSet()) { it.key }; plain.values.filter { it.scene.key !in had } }
    /** 이름으로 명소를 찾는다. 그림 없는 곳도 안다 */ fun find(id: String?): Scene? = if (id == null) null else all.firstOrNull { it.key == id } ?: plain[id]?.scene ?: rows[id]?.bare()
    private fun SightRow.bare() = if (id.startsWith(PLAIN) && file == null && name != null && lat != null && lon != null) plainScene(id, name, area.orEmpty(), lat, lon) else null
    /** 여행에 넣은 그림 없는 곳의 이름과 자리를 남겨 둔다 */ fun hold(l: List<Scene>) = set(l.filter { it.plain && it.key !in rows }.map { this[it.key] })
    /** 갈래: 절, 해변 */ fun kind(x: Scene) = plain[x.key]?.kind
    /** 풍경 묶음을 넣으면 그림이 올 곳 */ fun lacks(x: Scene) = !x.plain && !pictured(x)
    /** 물어보지 않을 곳: 가봤거나 한 번 물었거나 묻지 않기로 했다 */ val known: Set<String> get() = rows.values.filter { it.been || it.asked || it.quiet }.mapTo(HashSet()) { it.id }
    fun show(l: List<SightRow>) { put(l.associateBy { it.id }); ready = true }
    private fun put(m: Map<String, SightRow>) { rows = m; val own = m.values.filter { it.file != null }.sortedBy { it.made }
        fun SightRow.scene() = Scene(id, area.orEmpty(), (line ?: .64).toFloat(), false, emptyList(), lat, lon, reach = round ?: 2.5, name = name.orEmpty(), file = file, dark = dark, shape = if (round != null && lat != null && lon != null) kr.itda.core.Ground(round, "P$lat,$lon") else null)
        val a = own.map { it.scene() }; val b = own.filter { it.near && it.lat != null }.map { it.scene() }; if (a != mine) mine = a; val t = m.values.filter { it.id.startsWith(PLAIN) && (it.been || it.want || it.kept || it.quiet || it.memo != null || it.pics != null) }.mapNotNull { it.bare() }; if (t != met) met = t; if (b != nearby) nearby = b }
    operator fun get(id: String): SightRow = rows[id] ?: plain[id]?.scene?.let { SightRow(id, name = it.name, area = it.area, lat = it.lat, lon = it.lon) } ?: SightRow(id)
    /** 그림이 이 기기에 있는 명소. 아직 받지 않은 그림이면 null */
    fun scene(id: String): Scene? = if (id.isEmpty()) null else all.firstOrNull { it.key == id }?.takeIf(::pictured)
    /** 이 기기에 그림이 있는가. 앱의 명소는 풍경 묶음을 넣어야 그림이 온다 */
    fun pictured(x: Scene): Boolean = there(x) || x.file == null && readShelf(rows[x.key]?.pics).any { File(sightDir(app), it.file).exists() }
    private fun there(x: Scene) = if (x.file == null) Scenery.has(app, x.key) else File(sightDir(app), x.file!!).exists()
    /** 내 명소인가: 직접 넣었거나 앱의 명소를 담았다 */ fun own(x: Scene) = x.file != null || this[x.key].kept
    /** 앱의 명소를 내 명소에 담거나 뺀다. 같은 명소이고 베끼지 않는다 */ fun keep(id: String) = set(this[id].let { it.copy(kept = !it.kept) })
    fun memo(id: String, t: String) { val m = t.replace('\n', ' ').trim().take(80).ifEmpty { null }; if (m != this[id].memo) set(this[id].copy(memo = m)) }
    /** 내가 넣은 그림을 명소의 그림으로. 앱 그림의 불빛과 물은 쓰지 않는다 */
    private fun Shelf.of(x: Scene) = x.copy(key = file, file = file, line = (line ?: .64).toFloat(), dark = dark, water = false, lights = emptyList(), lamps = emptyList(), beam = null, sea = emptyList(), inside = false)
    /** 뺀 것까지 모든 그림. 바꾼 그림은 처음 그림의 자리에 있다 */
    private fun every(x: Scene): List<Scene> { val r = this[x.key]; if (x.file != null) return r.shelf.map { s -> if (s.file == x.file) x else s.of(x) }; val l = readShelf(r.pics)
        return (listOf(x) + Scenery.more(app)[x.key].orEmpty().map { it.copy(area = x.area, lat = x.lat, lon = x.lon, reach = x.reach, name = x.name, shape = x.shape) }).map { b -> l.firstOrNull { it.from == b.key }?.of(x) ?: b } + l.filter { it.from == null }.map { it.of(x) } }
    /** 뺀 그림들 */ fun gone(x: Scene): List<Scene> { val h = this[x.key].hidden; return if (h.isEmpty()) emptyList() else every(x).filter { it.key in h && there(it) } }
    /** 바꾸기 전 그림의 이름. 바꾼 그림이 아니면 null */ fun before(x: Scene, pic: String): String? = if (x.file != null) null else readShelf(this[x.key].pics).firstOrNull { it.file == pic }?.from
    private fun put(r: SightRow): () -> Unit { val was = this[r.id]; set(r); return { set(was) } }
    /** 그림을 뺀다. 지우지 않고 감춘다. 한 장은 늘 남는다 */
    fun hide(x: Scene, pics: Collection<String>): (() -> Unit)? { val r = this[x.key]; if (looks(x).none { it.key !in pics }) return null; return put(r.copy(hid = (r.hidden + pics).joinToString("\n"), face = r.face.takeIf { it !in pics })) }
    /** 뺀 그림을 다시 보인다 */ fun unhide(x: Scene, pic: String) = put(this[x.key].let { r -> r.copy(hid = (r.hidden - pic).joinToString("\n").ifEmpty { null }) })
    /** 내 그림을 더한다 */ fun addPic(x: Scene, file: String, line: Double?) = put(this[x.key].let { r -> r.copy(pics = (readShelf(r.pics) + Shelf(file, line)).text()) })
    /** 그림 하나를 내 그림으로 바꾼다. 앱의 그림은 남아 있어서 언제든 돌아온다 */
    fun swap(x: Scene, pic: String, file: String, line: Double?): () -> Unit { val r = this[x.key]; val face = if (r.face == pic && (x.file == null || pic != x.key)) file else r.face; val l = readShelf(r.pics); val new = Shelf(file, line, from = if (x.file == null) l.firstOrNull { it.file == pic }.let { if (it == null) pic else it.from } else null)
        return put(if (x.file != null && pic == x.key) r.copy(file = file, line = line, dark = null) else if (l.any { it.file == pic }) r.copy(face = face, pics = l.map { if (it.file == pic) new else it }.text()) else r.copy(face = face, pics = (l + new).text())) }
    /** 바꾼 그림 하나를 원래 그림으로 */ fun unswap(x: Scene, pic: String) = put(this[x.key].let { r -> val b = before(x, pic); r.copy(pics = readShelf(r.pics).filter { it.file != pic }.text(), face = if (r.face == pic) b else r.face) })
    /** 처음 그림으로: 뺀 것, 바꾼 것, 더한 것, 대표를 모두 되돌린다 */ fun fresh(x: Scene) = put(this[x.key].let { it.copy(hid = null, face = null, pics = if (x.file == null) null else it.pics) })
    /** 그림을 손댔는가 */ fun touched(x: Scene) = this[x.key].let { it.hid != null || x.file == null && it.pics != null }
    /** 명소의 그림들. 대표 그림이 맨 앞이다. 아직 이 기기에 없는 그림은 뺀다 */
    fun looks(x: Scene): List<Scene> { val r = this[x.key]; val h = r.hidden; val a = every(x); val l = if (h.isEmpty()) a else a.filter { it.key !in h }.ifEmpty { a }
        val have = if (l.size > 1) l.filter(::there) else l; return have.sortedBy { it.key != r.face }.ifEmpty { listOf(x) } }
    /** 목록에 보일 그림 */ fun front(x: Scene): Scene = if (this[x.key].let { it.face == null && it.hid == null && it.pics == null } && pictured(x)) x else looks(x).first()
    /** Home에 보일 그림. 대표 그림을 정했으면 늘 그것이고, 아니면 바깥 그림들이 날마다 하나씩 돌아간다 */
    fun home(x: Scene?, day: LocalDate): Scene? { if (x == null || x.name.isEmpty()) return x; val l = looks(x); if (l.size < 2 || l.any { it.key == this[x.key].face }) return l.first(); val out = l.filter { !it.inside }.ifEmpty { l }; return out[Math.floorMod(day.toEpochDay(), out.size.toLong()).toInt()] }
    /** 이 그림을 대표로 한다. 처음 그림은 앱이 고른 것이어도 이름을 적어 날마다 바뀌지 않게 한다. null이면 정하지 않은 것으로 */
    fun face(id: String, pic: String?) = set(this[id].copy(face = pic))
    fun set(r: SightRow) { put(rows + (r.id to r)); save(listOf(r), emptyList()) }
    fun visit(id: String, day: LocalDate? = null) = set(this[id].copy(been = true, day = day?.toEpochDay(), want = false))
    /** 가본 곳에서 뺀다. 되돌리는 일을 준다 */
    fun leave(id: String): () -> Unit { val was = this[id]; set(was.copy(been = false, day = null, days = null)); return { set(was) } }
    fun set(l: List<SightRow>) { if (l.isEmpty()) return; put(rows + l.associateBy { it.id }); save(l, emptyList()) }
    /** 다녀온 날들. 손으로 적은 날도 든다 */
    fun visits(id: String): List<Visit> = this[id].let { r -> if (!r.been) return emptyList(); val l = readVisits(r.days); if (r.day == null || l.any { it.day == r.day }) l else l.with(listOf(Visit(r.day))) }
    val went: List<Pair<Scene, List<Visit>>> get() = all.filter { this[it.key].been }.map { it to visits(it.key) }.filter { it.second.isNotEmpty() }
    /** 그날의 사진이 한 장 늘거나 준다. 마지막 사진이 빠지면 그날도 빠진다 */
    fun bump(id: String, day: Long, minute: Int, by: Int) { val r = this[id]; val was = visits(id); val v = was.firstOrNull { it.day == day }; if (v == null && by < 0) return
        if (by > 0) return set(r.copy(been = true, want = false, day = r.day ?: day, days = was.with(listOf(Visit(day, (v?.count ?: 0) + 1, minOf(v?.from ?: minute, minute), maxOf(v?.to ?: minute, minute)))).text()))
        if (v!!.count > 1) set(r.copy(days = was.with(listOf(v.copy(count = v.count - 1))).text())) else drop(id, day) }
    /** 다녀온 날을 손으로 더한다. 이미 있는 날이면 그대로 둔다 */
    fun went(id: String, day: LocalDate) { val d = day.toEpochDay(); val was = visits(id); if (was.any { it.day == d }) return; val r = this[id]; set(r.copy(been = true, want = false, day = r.day ?: d, days = was.with(listOf(Visit(d))).text())) }
    /** 다녀온 날 하나를 뺀다 */
    fun drop(id: String, day: Long): () -> Unit { val was = this[id]; val left = visits(id).filter { it.day != day }; set(was.copy(been = left.isNotEmpty(), day = if (was.day == day) left.lastOrNull()?.day else was.day, days = left.text())); return { set(was) } }

    /** 여행. 새 여행부터 */ var trips by mutableStateOf<List<Trip>>(emptyList()); private set
    fun showTrips(l: List<Trip>) { trips = l.sortedByDescending { it.day } }
    fun set(t: Trip) = setTrips(listOf(t), emptyList())
    fun setTrips(put: List<Trip>, gone: List<String>) { if (put.isEmpty() && gone.isEmpty()) return; val ids = put.mapTo(HashSet()) { it.id } + gone; showTrips(trips.filter { it.id !in ids } + put); saveTrips(put, gone) }
    /** 사진에서 찾은 날들과 여행을 모두 비운다. 손으로 적은 날, 가고 싶은 곳, 내 명소, 묻지 않는 곳은 남는다. 되돌리는 일을 준다 */
    fun clear(): () -> Unit { val was = rows.values.filter { r -> visits(r.id).any { it.count > 0 } || readVisits(r.days).any { it.count > 0 } }; val had = trips
        set(was.map { r -> val left = visits(r.id).filter { it.count == 0 }; r.copy(been = left.isNotEmpty(), day = left.lastOrNull()?.day, days = left.ifEmpty { null }?.text()) }); setTrips(emptyList(), had.map { it.id }); return { set(was); setTrips(had, emptyList()) } }
    fun quiet(id: String) = set(this[id].let { it.copy(quiet = !it.quiet) })
    /** 가본 곳으로 세는가 */ fun counts(id: String) = this[id].let { it.been && !it.quiet }
    fun want(id: String) = set(this[id].let { it.copy(want = !it.want) })
    /** 내 명소를 지운다. 되돌리는 일을 준다 */
    fun remove(id: String): () -> Unit { val was = this[id]; put(rows - id); save(emptyList(), listOf(id)); return { set(was) } }
    /** 고른 사진에서 가로 3, 세로 1을 잘라 넣는다. [at]은 위아래의 자리(0에서 1). 옆이 남으면 오른쪽을 남긴다 */
    fun store(pic: Bitmap, at: Float): Pair<String, Double?> { val wide = minOf(pic.width, pic.height * 3); val high = (wide / 3).coerceIn(1, pic.height); val cut = Bitmap.createBitmap(pic, pic.width - wide, ((pic.height - high) * at.coerceIn(0f, 1f)).toInt(), wide, high)
        val out = Bitmap.createScaledBitmap(cut, 1500, 500, true); val name = "${UUID.randomUUID()}.jpg"; val dir = sightDir(app).apply { mkdirs() }; val part = File(dir, "$name.part")
        part.outputStream().use { check(out.compress(Bitmap.CompressFormat.JPEG, 90, it)) }; check(part.renameTo(File(dir, name))); return name to landOf(out).second?.toDouble() }
}

/**
 * 사진에서 하늘과 땅을 나눈다. 맨 윗줄에서 비슷한 빛깔을 따라 내려가며 하늘을 찾는다.
 * 땅의 꼴과, 땅이 시작하는 높이(0에서 1)를 준다. 하늘이 뚜렷하지 않으면 모두 땅이고 높이는 null이다
 */
fun landOf(pic: Bitmap): Pair<Bitmap, Float?> {
    val w = 300; val h = 100; val px = IntArray(w * h); Bitmap.createScaledBitmap(pic, w, h, true).getPixels(px, 0, w, 0, 0, w, h)
    fun r(i: Int) = (px[i] shr 16) and 255
    fun g(i: Int) = (px[i] shr 8) and 255
    fun b(i: Int) = px[i] and 255
    fun apart(i: Int, j: Int) = max(abs(r(i) - r(j)), max(abs(g(i) - g(j)), abs(b(i) - b(j))))
    // 파랗거나 아주 밝은 곳만 하늘이 될 수 있다. 나무와 산은 여기서 걸러진다
    fun may(i: Int) = b(i) >= g(i) - 4 && b(i) >= r(i) - 6 && b(i) > 110 && (b(i) > r(i) + 14 || r(i) > 175)
    val sky = BooleanArray(w * h); val go = ArrayDeque<Int>(); for (x in 0 until w) if (may(x)) { sky[x] = true; go += x }
    while (go.isNotEmpty()) { val i = go.removeFirst(); val x = i % w; for (j in intArrayOf(if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, i + w, i - w)) if (j in px.indices && !sky[j] && may(j) && apart(i, j) < 20) { sky[j] = true; go += j } }
    val clear = (0 until w).count { sky[it] } > w * .7f && sky.count { it } > w * h * .2f
    val a = IntArray(w * h) { if (clear && sky[it]) 0 else -1 }; val small = Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888); val full = Bitmap.createScaledBitmap(small, 1500, 500, true)
    val line = if (!clear) null else (0 until w / 2).map { x -> (0 until h).firstOrNull { !sky[it * w + x] } ?: h }.sorted().let { it[it.size / 2] / h.toFloat() }.coerceIn(.35f, .85f)
    return full.extractAlpha() to line
}
