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
import kr.itda.core.Scene
import kr.itda.core.Trip
import kr.itda.core.Visit
import kr.itda.core.readGrounds
import kr.itda.core.readScenes
import kr.itda.core.shaped
import kr.itda.core.readVisits
import kr.itda.core.text
import kr.itda.core.with

/** 내가 넣은 명소의 그림을 두는 곳 */
fun sightDir(c: Context) = File(c.filesDir, "sights")

/** 아무 명소도 쓰지 않는 그림을 치운다. 방금 지운 것은 되돌릴 수 있게 하루를 둔다 */
fun sweepSights(c: Context, l: List<SightRow>, now: Long = System.currentTimeMillis()) { val used = l.mapNotNullTo(HashSet()) { it.file }; sightDir(c).listFiles()?.forEach { f -> if (f.name !in used && now - f.lastModified() > 86_400_000) f.delete() } }

/** 앱에 든 명소와 그 진짜 모양. Home과 풍경첩, 사진에서 찾기가 모두 이것을 쓴다 */
fun builtScenes(c: Context): List<Scene> { fun read(n: String) = c.assets.open("scene/$n.txt").use { it.readBytes().decodeToString() }
    return runCatching { readScenes(read("index")).shaped(runCatching { readGrounds(read("where")) }.getOrDefault(emptyMap())) }.getOrDefault(emptyList()) }

/** 풍경첩. 앱에 든 명소와 내가 넣은 명소에, 가본 곳과 가고 싶은 곳을 적는다. 이름과 자리는 이 기기에 두고, 동기화를 켰을 때만 잠가서 다른 기기로 간다 */
class Sights(private val app: Context, private val saveTrips: (List<Trip>, List<String>) -> Unit = { _, _ -> }, private val save: (List<SightRow>, List<String>) -> Unit = { _, _ -> }) {
    private val built: List<Scene> by lazy { builtScenes(app).filter { it.name.isNotEmpty() } }
    private var rows by mutableStateOf<Map<String, SightRow>>(emptyMap()); var ready by mutableStateOf(false); private set
    var mine by mutableStateOf<List<Scene>>(emptyList()); private set
    /** 근처에 가면 Home에 보일 내 명소 */ var nearby by mutableStateOf<List<Scene>>(emptyList()); private set
    /** Home에서 방금 넣은 곳. 되돌릴 수 있게 잠깐 보인다 */ var added by mutableStateOf<String?>(null)
    val all: List<Scene> get() = built + mine
    /** 물어보지 않을 곳: 가봤거나 한 번 물었거나 묻지 않기로 했다 */ val known: Set<String> get() = rows.values.filter { it.been || it.asked || it.quiet }.mapTo(HashSet()) { it.id }
    fun show(l: List<SightRow>) { put(l.associateBy { it.id }); ready = true }
    private fun put(m: Map<String, SightRow>) { rows = m; val own = m.values.filter { it.file != null }.sortedBy { it.made }
        fun SightRow.scene() = Scene(id, area.orEmpty(), (line ?: .64).toFloat(), false, emptyList(), lat, lon, name = name.orEmpty(), file = file)
        val a = own.map { it.scene() }; val b = own.filter { it.near && it.lat != null }.map { it.scene() }; if (a != mine) mine = a; if (b != nearby) nearby = b }
    operator fun get(id: String): SightRow = rows[id] ?: SightRow(id)
    /** 그림이 이 기기에 있는 명소. 아직 받지 않은 그림이면 null */
    fun scene(id: String): Scene? = if (id.isEmpty()) null else all.firstOrNull { it.key == id }?.takeIf { it.file == null || File(sightDir(app), it.file!!).exists() }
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
