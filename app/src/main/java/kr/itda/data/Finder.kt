package kr.itda.data

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.core.BareMap
import kr.itda.core.Click
import kr.itda.core.Guess
import kr.itda.core.PLAIN
import kr.itda.core.Pic
import kr.itda.core.Scene
import kr.itda.core.Seen
import kr.itda.core.Trip
import kr.itda.core.apart
import kr.itda.core.around
import kr.itda.core.between
import kr.itda.core.cell
import kr.itda.core.findTrips
import kr.itda.core.guesses
import kr.itda.core.photoAt
import kr.itda.core.plain
import kr.itda.core.off
import kr.itda.core.settle
import kr.itda.core.text
import kr.itda.core.usual
import kr.itda.core.with
import kr.ocrnote.ui.photo.Access
import kr.ocrnote.ui.photo.PhotoShelf
import kr.ocrnote.ui.photo.ShelfPhoto
import kr.ocrnote.ui.photo.Taken

/**
 * 사진 속 자리로 다녀온 명소를 찾는다. 사진은 읽기만 하고 옮기거나 베끼지 않는다.
 * 사진의 자리는 견줄 때만 쓰고 버린다. 이 기기에만 두는 것은 사진의 번호와 명소 이름, 찍은 때, 그림 없는 곳이면 그곳까지의 거리, 자주 찍는 곳을 어림하는 30km 칸, 그리고 사용자가 `이 근처는 명소가 아니에요`를 누른 자리다. 그곳이 무엇인지는 적지 않는다. 백업과 동기화에 넣지 않는다.
 */
class Finder(app: Context, private val scope: CoroutineScope, val shelf: PhotoShelf) {
    private val file = File(app.noBackupFilesDir, "found.txt"); private val io = Dispatchers.IO.limitedParallelism(4)
    /** 이 기기의 사진 */ var photos by mutableStateOf<Map<Long, ShelfPhoto>>(emptyMap()); private set
    /** 명소가 정해진 사진 */ var seen by mutableStateOf<List<Seen>>(emptyList()); private set
    /** 본 장 수와 볼 장 수. 찾는 중이 아니면 null */ var busy by mutableStateOf<Pair<Int, Int>?>(null); private set
    /** 한 번이라도 다 찾아 봤다 */ var began by mutableStateOf(false); private set
    /** 헷갈리는 두 명소 가운데 고른 곳 */ var picked by mutableStateOf<Map<Set<String>, String>>(emptyMap())
    /** 여행의 표지로 고른 사진 */ var covers by mutableStateOf<Map<String, Long>>(emptyMap()); private set
    /** 명소가 아니라고 한 자리들. 이 둘레 [NOT]km에서 찍은 사진은 어느 명소로도 보지 않는다 */ var spots by mutableStateOf<List<Pair<Double, Double>>>(emptyList()); private set
    /** 명소 자리를 고친 뒤 스스로 다시 보는 중이다 */ var again by mutableStateOf(false); private set
    /** 휴대폰이 아닌 카메라로 찍은 사진 */ var big by mutableStateOf<Set<Long>>(emptySet()); private set
    /** 여행과 카메라마다 카메라 시계가 빠른 분 */ var clocks by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    private var looked = HashSet<Long>(); private var fixed = HashSet<Long>(); private var no by mutableStateOf<Set<String>>(emptySet()); private var home: Pair<Int, Int>? = null; private var mark = 0; /** 그림 없는 곳의 목록이 달라졌는지 아는 표 */ private var bare = 0; private var plains: Map<String, kr.itda.core.Plain> = emptyMap(); private var loaded = false; /** 자리를 바로잡고 다시 보니 사진이 다른 데서 찍힌, 전에 적은 곳과 날 */ private var gone by mutableStateOf<Set<Pair<String, Long>>>(emptySet()); private var job: Job? = null

    // ---- 이 기기에 적어 두기
    private suspend fun load() { if (loaded) return; val l = withContext(Dispatchers.IO) { runCatching { file.readLines() }.getOrDefault(emptyList()) }; if (loaded) return; loaded = true
        fun longs(x: String) = x.split(',').mapNotNullTo(HashSet()) { it.toLongOrNull() }
        val s = ArrayList<Seen>(); val n = HashSet<String>(); val v = HashMap<String, Long>(); val off = HashSet<Pair<String, Long>>(); val not = ArrayList<Pair<Double, Double>>()
        for (x in l) runCatching { val c = x.split(' '); when (c[0]) { "p" -> s += Seen(c[1].toLong(), c[2], c[3].toLong(), c[4].toInt(), c.getOrNull(5)?.takeIf { it != "-" }, c.getOrNull(6)?.toIntOrNull()); "l" -> looked = longs(c[1]); "f" -> fixed = longs(c[1]); "n" -> n += c[1]; "h" -> home = c[1].toInt() to c[2].toInt(); "m" -> { mark = c[1].toInt(); began = true }; "q" -> bare = c[1].toInt(); "c" -> v[c[1]] = c[2].toLong(); "g" -> off += c[1] to c[2].toLong(); "s" -> not += c[1].toDouble() to c[2].toDouble(); "b" -> big = longs(c[1]); "k" -> clocks = clocks + (c[1] to c[2].toInt()) } }
        seen = s; no = n; covers = v; gone = off; spots = not }
    private fun save() { val t = buildString { if (began) append("m $mark\nq $bare\n"); home?.let { append("h ${it.first} ${it.second}\n") }; append("l ${looked.joinToString(",")}\nf ${fixed.joinToString(",")}\n"); no.forEach { append("n $it\n") }; covers.forEach { (k, v) -> append("c $k $v\n") }; gone.forEach { (k, d) -> append("g $k $d\n") }; spots.forEach { (a, b) -> append("s $a $b\n") }; if (big.isNotEmpty()) append("b ${big.joinToString(",")}\n"); clocks.forEach { (k, m) -> append("k $k $m\n") }
            seen.forEach { append("p ${it.id} ${it.sight} ${it.day} ${it.minute}${if (it.rival != null || it.off != null) " ${it.rival ?: "-"}" else ""}${it.off?.let { m -> " $m" } ?: ""}\n") } }
        scope.launch(Dispatchers.IO + NonCancellable) { synchronized(file) { runCatching { val part = File(file.path + ".part"); part.writeText(t); part.renameTo(file) } } } }

    // ---- 찾기
    val access: Access get() = shelf.access()
    /** 사진과 사진 속 자리를 읽어도 되는가 */ val allowed: Boolean get() = access != Access.NONE && shelf.placed()
    private fun mark(l: List<Scene>) = l.filter { !it.plain }.map { listOf(it.key, it.lat, it.lon, it.reach, it.shape) }.hashCode()
    /** 명소가 늘었거나 자리가 바뀌어서 다시 찾아야 한다 */
    fun stale(all: List<Scene>) = began && mark(all) != mark
    /** 풍경첩을 열 때. 이미 찾아 본 적이 있으면 그 뒤의 새 사진만 조용히 보고, 명소의 자리가 바뀌었으면 모두 다시 본다 */
    fun peek(all: List<Scene>, /** 그림 없는 곳의 목록을 읽는다 */ v: Sights? = null) { if (job?.isActive == true) return; job = scope.launch { load(); know(v); if (access == Access.NONE) return@launch; list(); if (began && allowed) try { again = stale(all); run(all, false) } finally { again = false } } }
    /** 찾는다. 명소가 늘었으면 처음부터 다시 보고, 아니면 새 사진만 본다. 끝나면 [done] */
    fun search(all: List<Scene>, v: Sights? = null, done: () -> Unit) { val was = job; job = scope.launch { was?.cancel(); was?.join(); load(); busy = 0 to 0; try { know(v); list(); run(all, true); done() } finally { busy = null } } }
    private suspend fun know(v: Sights?) { if (v != null) { v.loadPlain(); plains = v.plain } }
    fun stop() { job?.cancel() }
    /** 찾은 기록을 모두 비우고 처음 상태로 돌아간다. 사진은 건드리지 않는다. 되돌리는 일을 준다 */
    fun reset(v: Sights, done: (() -> Unit) -> Unit) { val was = job; job = scope.launch { was?.cancel(); was?.join(); load(); val back = v.clear(); val s = seen; val l = looked; val x = fixed; val n = no; val g = gone; val c = covers; val k = picked; val h = home; val m = mark; val q = bare; val b = began
        seen = emptyList(); looked = HashSet(); fixed = HashSet(); no = emptySet(); gone = emptySet(); covers = emptyMap(); picked = emptyMap(); home = null; mark = 0; bare = 0; began = false; save()
        done { job?.cancel(); seen = s; looked = l; fixed = x; no = n; gone = g; covers = c; picked = k; home = h; mark = m; bare = q; began = b; back(); save() } } }
    private suspend fun list() { val l = shelf.list(); photos = l.associateBy { it.id }; if (access == Access.ALL && l.isNotEmpty() && seen.any { it.id !in photos }) { seen = seen.filter { it.id in photos }; looked.retainAll(photos.keys); fixed.retainAll(photos.keys) } }

    private suspend fun run(all: List<Scene>, loud: Boolean) { val now = mark(all); val list = if (plains.isEmpty()) bare else plains.keys.hashCode(); val whole = !began || now != mark || list != bare
        if (whole) { mark = now; bare = list; began = true; looked = HashSet(fixed); gone = gone + seen.map { it.sight to it.day } }
        val todo = photos.values.filter { it.id !in looked && it.album != "스크린샷" }; if (todo.isEmpty()) { save(); return }; if (loud) busy = 0 to todo.size
        val got = HashMap<Long, Seen?>(); val days = HashMap<Pair<Int, Int>, HashSet<Long>>(); val clicks = ArrayList<Click>()
        // 그림이 있는 명소가 먼저다. 그 둘레 밖에서 찍은 사진만 그림 없는 곳과 견준다
        val drawn = all.filter { !it.plain }; val met = all.filter { it.plain }; val had = met.mapTo(HashSet()) { it.key }; val map = withContext(Dispatchers.Default) { BareMap(plains.values.mapNotNull { x -> x.scene.takeIf { it.key !in had } }, met) }; var full = false
        try { coroutineScope { for (part in todo.chunked(32)) { part.map { p -> async(io) { p to shelf.taken(p) } }.awaitAll().forEach { (p, t) -> val x = look(drawn, map, p, t, days); got[p.id] = x; val at = t.at; if (at != null && (t.lat != null || p.album == "카메라")) clicks += Click(p.id, at.toLocalDate().toEpochDay(), at.hour * 60 + at.minute, t.lat != null, x?.takeIf { it.rival == null }?.sight) }; if (loud) busy = got.size to todo.size } }; if (whole || home == null) home = usual(days); between(clicks + seen.filter { it.id !in got && it.rival == null }.map { Click(it.id, it.day, it.minute, true, it.sight) }).forEach { got[it.id] = it }; full = true }
        finally { looked += got.keys; if (!full) looked -= clicks.filter { !it.placed }.mapTo(HashSet()) { it.id }; seen = seen.filter { it.id !in got } + got.values.filterNotNull(); if (full) { val now = seen.flatMapTo(HashSet()) { x -> x.pair.map { it to x.day } }; gone = gone - now }; save() } }
    private fun look(all: List<Scene>, map: BareMap, p: ShelfPhoto, t: Taken, days: HashMap<Pair<Int, Int>, HashSet<Long>>): Seen? { val a = t.lat ?: return null; val b = t.lon ?: return null; val at = t.at?.takeIf { it.year > 1995 && it < LocalDateTime.now().plusDays(2) } ?: return null
        val d = at.toLocalDate().toEpochDay(); days.getOrPut(cell(a, b)) { HashSet() } += d; if (spots.any { (x, y) -> apart(a, b, x, y) < NOT }) return null; all.photoAt(a, b)?.let { (x, y) -> return Seen(p.id, x.key, d, at.hour * 60 + at.minute, y?.key) }; return map.near(a, b)?.let { (x, y, m) -> Seen(p.id, x.key, d, at.hour * 60 + at.minute, y?.key, m) } }

    // ---- 고르기
    /** 물어볼 짝과 그 사진들. 찍은 차례다 */ fun asks(v: Sights): Map<Set<String>, List<ShelfPhoto>> { val l = waiting(v).associateBy { it.id }; return settle(l.values.toList(), picked).second.mapValues { (_, x) -> x.sortedBy { l.getValue(it).let { s -> s.day * 1440 + s.minute } }.mapNotNull { photos[it] } }.filter { it.value.isNotEmpty() } }
    private fun waiting(v: Sights): List<Seen> { val went = HashMap<String, Set<Long>>(); return seen.filter { x -> !v[x.sight].quiet && x.day !in went.getOrPut(x.sight) { v.visits(x.sight).filter { it.count > 0 }.mapTo(HashSet()) { it.day } } } }
    /** 아직 풍경첩에 적지 않은 다녀온 곳. [new]면 전에 끈 날과 잠깐 지나친 곳, 늘 가는 곳은 뺀다 */
    fun guess(v: Sights, new: Boolean = false): List<Guess> { val known = v.all.mapTo(HashSet()) { it.key }; val l = settle(waiting(v), picked).first.filter { it.sight in known && !v[it.sight].quiet && (!new || "${it.sight}|${it.day}" !in no) }
        return guesses(l).filter { !new || !it.often && !it.brief }.sortedWith(compareBy({ !first(it) }, { -it.photos })) }
    /** 사진에서 찾은 그림 없는 곳. [pics]는 가까이서 찍은 것부터, [near]는 가장 가까운 거리(m) */
    class Bared(val guess: Guess, val pics: List<ShelfPhoto>, val near: Int?)
    /** 아직 풍경첩에 아무것도 적지 않은 그림 없는 곳 가운데 다녀온 것 같은 곳. 고르기 전에는 아무것도 적지 않고, 고르지 않아도 다음에 또 보인다. 가까운 날부터 준다 */
    fun guessPlain(v: Sights): List<Bared> { if (v.plain.isEmpty()) return emptyList(); val known = v.all.mapTo(HashSet()) { it.key }; val was = seen.associateBy { it.id }
        val by = settle(waiting(v), picked).first.filter { it.sight.startsWith(PLAIN) && it.sight !in known && it.sight in v.plain }.map { x -> if (was[x.id]?.sight == x.sight) x else x.copy(off = null) }.groupBy { it.sight }
        return guesses(by.values.flatten()).sortedByDescending { it.visits.last().day }.map { g -> val l = by.getValue(g.sight).sortedWith(compareBy({ it.off ?: 999 }, { it.day }, { it.minute })); Bared(g, l.mapNotNull { photos[it.id] }, l.firstNotNullOfOrNull { it.off }) } }
    /** 그림 없는 곳의 그림이 되어 줄 내 사진: 가장 가까이서 찍은 것 */
    private val fronts by derivedStateOf { seen.filter { it.sight.startsWith(PLAIN) && it.id in photos }.groupBy { it.sight }.mapValues { (_, l) -> photos.getValue(l.minWith(compareBy({ it.off ?: 999 }, { -it.day })).id) } }
    fun front(sight: String): ShelfPhoto? = fronts[sight]
    /** 처음부터 켜 둘 곳인가 */ fun first(g: Guess) = !g.often && !g.brief && g.visits.any { "${g.sight}|${it.day}" !in no }

    /** 전에 풍경첩에 적었지만 다시 보니 거기서 찍은 사진이 없는 날들. 손으로 적은 날과 다른 기기에서 찍은 날은 들지 않는다 */
    fun wrong(v: Sights): Map<String, List<Long>> = gone.filter { (k, d) -> v.visits(k).any { it.day == d && it.count > 0 } }.groupBy({ it.first }, { it.second })
    /** 그날들을 풍경첩에서 뺀다. 되돌리는 일을 준다 */
    fun mend(v: Sights): () -> Unit { val l = wrong(v); val was = l.keys.map { v[it] }; val had = gone; l.forEach { (k, d) -> d.forEach { v.drop(k, it) } }; gone = emptySet(); save(); return { v.set(was); gone = had; save() } }

    class Filled(val sights: List<String>, val trips: List<Trip>, val undo: () -> Unit)
    /** 고른 곳을 풍경첩에 적고 여행을 찾는다. 고르지 않은 날은 다음에 다시 권하지 않는다 */
    fun fill(v: Sights, l: List<Guess>, on: Set<String>): Filled { val yes = l.filter { it.sight in on }; val was = yes.map { v[it.sight] }; val wasSeen = seen; val wasNo = no; val wasFixed = HashSet(fixed); val hadTrips = v.trips
        val given = settle(waiting(v), picked).first.filter { /* 고르지 않은 그림 없는 곳은 그대로 둔다 */ !it.sight.startsWith(PLAIN) || it.sight in on || v[it.sight].been }.associateBy { it.id }; val now = seen.map { given[it.id]?.copy(rival = null) ?: it }; fixed += seen.filter { it.rival != null && it.id in given }.map { it.id }; seen = now
        no = no + (l - yes.toSet()).flatMap { g -> g.visits.map { "${g.sight}|${it.day}" } }
        v.set(yes.map { g -> v[g.sight].let { r -> val d = v.visits(g.sight).with(g.visits); r.copy(been = true, want = false, day = r.day ?: d.last().day, days = d.text()) } })
        val trips = findTrips(v.went, yes.flatMapTo(HashSet()) { g -> g.visits.map { it.day } }, home, v.trips, { java.util.UUID.randomUUID().toString() }, System.currentTimeMillis()); v.setTrips(trips, emptyList()); save()
        return Filled(yes.map { it.sight }, trips) { seen = wasSeen; no = wasNo; fixed = wasFixed; v.set(was); v.setTrips(hadTrips.filter { h -> trips.any { it.id == h.id } }, trips.map { it.id }.filter { id -> hadTrips.none { it.id == id } }); save() } }

    // ---- 여행 사진 모으기
    private fun plain(x: String) = x.replace(Regex("\\s+"), "_")
    private fun clock(t: Trip, cam: String) = "${t.id}|${plain(cam)}"
    fun ahead(t: Trip, cam: String): Int? = clocks[clock(t, cam)]
    fun ahead(t: Trip, cam: String, by: Int?) { clocks = if (by == null) clocks - clock(t, cam) else clocks + (clock(t, cam) to by); save() }
    /** 여행 날에 찍은 사진들. 부를 때만 읽고, 위치는 명소를 정하는 데만 쓰고 버린다. 카메라 사진은 옮길 때 날짜가 바뀌므로 사진첩이 찍은 때를 모르면 여행 뒤 두 달 안에 들어온 것까지 본다 */
    suspend fun pics(v: Sights, t: Trip): List<Pic> { load(); list(); val all = v.all; val known = all.mapTo(HashSet()) { it.key }; /* 고르지 않은 그림 없는 곳은 아직 모르는 것으로 본다 */ val had = seen.filter { it.sight in known }.associateBy { it.id }
        val near = photos.values.filter { p -> p.album != "스크린샷" && (p.at?.let { Math.floorDiv(it, 1440L) in t.day - 1..t.lastDay + 1 } ?: (p.key.substringAfter('-').toLongOrNull()?.let { it / 86400 in t.day - 1..t.lastDay + 60 } == true)) }
        return coroutineScope { near.chunked(32).flatMap { part -> part.map { p -> async(io) { p to shelf.taken(p) } }.awaitAll() } }.mapNotNull { (p, x) -> val at = x.at ?: return@mapNotNull null; val day = at.toLocalDate().toEpochDay(); if (day !in t || p.id in fixed && p.id !in had) return@mapNotNull null
            val kept = p.id in fixed; val k = had[p.id]?.takeIf { kept || it.rival == null && x.lat != null }?.sight ?: x.lat?.let { a -> x.lon?.let { b -> if (spots.any { (c, d) -> apart(a, b, c, d) < NOT }) null else all.photoAt(a, b)?.first?.key } }
            // 메신저로 받은 사진처럼 기계 이름도 위치도 없는 것은 카메라 폴더에 있을 때만 센다
            if (x.cam == null && x.lat == null && p.id !in had && p.album != "카메라") null else Pic(p.id, day * 1440 + at.hour * 60 + at.minute, x.cam?.let(::plain), x.lat != null, k, kept) }.sortedBy { it.at } }
    /** 정한 사진들을 풍경첩에 적는다. 되돌리는 일을 준다 */
    fun take(v: Sights, l: List<Seen>, cams: Set<Long>, /** 명소가 아니라고 한 사진 */ not: List<Long> = emptyList()): () -> Unit { val ids = l.mapTo(HashSet()) { it.id }; val wasSeen = seen; val wasBig = big; val wasFixed = HashSet(fixed); val keys = l.map { it.sight }.distinct().filter { !v[it].quiet }; val off = seen.filter { s -> s.id in ids && l.any { it.id == s.id && it.sight != s.sight } && v.visits(s.sight).any { it.day == s.day } }; val was = (keys + off.map { it.sight }).distinct().map { v[it] }; val free = l.filter { it.sight in keys }
        // 시계를 맞추어 다른 곳이 된 사진은 전에 세던 곳에서 뺀다
        off.forEach { v.bump(it.sight, it.day, it.minute, -1) }
        seen = seen.filter { it.id !in ids } + free; looked += ids; fixed += ids + not; big = big + cams
        v.set(keys.map { k -> val r = v[k]; val had = v.visits(k); val new = free.filter { it.sight == k }.map { it.day }.distinct().map { d -> val s = seen.filter { it.sight == k && it.day == d }; val o = had.firstOrNull { it.day == d }; kr.itda.core.Visit(d, maxOf(s.size, o?.count ?: 0), minOf(s.minOf { it.minute }, o?.from ?: 1440), maxOf(s.maxOf { it.minute }, o?.to ?: 0)) }; val days = had.with(new); r.copy(been = true, want = false, day = r.day ?: days.last().day, days = days.text()) }); save()
        return { seen = wasSeen; big = wasBig; fixed = wasFixed; v.set(was); save() } }
    /** 사진을 가로 4, 세로 3으로 나눈 칸의 빛깔 */
    suspend fun hues(id: Long): FloatArray? { val b = shelf.thumb(photos[id] ?: return null) ?: return null; return withContext(Dispatchers.Default) { val s = android.graphics.Bitmap.createScaledBitmap(if (b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b, 16, 12, true); val px = IntArray(192); s.getPixels(px, 0, 16, 0, 0, 16, 12)
        FloatArray(36).also { o -> for (i in px.indices) { val c = (i / 16 / 4) * 4 + i % 16 / 4; for (k in 0..2) o[c * 3 + k] += ((px[i] shr (16 - k * 8)) and 255) / 255f / 16 } } } }
    /** 늘 지내는 곳에서 먼 명소인가 */
    fun far(x: Scene) = kr.itda.core.far(x, home)
    /** 날마다 찍은 사진 수 */
    fun shots(): Map<Long, Int> = photos.values.filter { it.at != null && it.album != "스크린샷" }.groupingBy { Math.floorDiv(it.at!!, 1440L) }.eachCount()
    fun on(day: Long): List<ShelfPhoto> = photos.values.filter { it.at != null && it.album != "스크린샷" && Math.floorDiv(it.at!!, 1440L) == day }.sortedBy { it.at }

    // ---- 명소와 여행의 사진
    fun of(sight: String, day: Long): List<ShelfPhoto> = seen.filter { it.sight == sight && it.day == day }.sortedBy { it.minute }.mapNotNull { photos[it.id] }
    fun has(sight: String, p: ShelfPhoto) = seen.any { it.id == p.id && it.sight == sight }
    fun at(id: Long): Seen? = seen.firstOrNull { it.id == id }
    /** 자리가 적히지 않은 사진을 손으로 넣는다. 넣은 장 수를 준다 */
    suspend fun add(v: Sights, sight: String, l: List<ShelfPhoto>): Int { load(); var n = 0; for (p in l) { if (p.id == 0L || has(sight, p)) continue
            val t = shelf.taken(p).at ?: p.key.substringAfter('-').toLongOrNull()?.let { LocalDateTime.ofInstant(java.time.Instant.ofEpochSecond(it), ZoneId.systemDefault()) } ?: continue
            if (p.id !in photos) photos = photos + (p.id to p); move(v, p.id, sight, t); n++ }; return n }
    /** 사진을 다른 명소로 옮긴다. [to]가 없으면 이 명소에서 빼기만 한다. 되돌리는 일을 준다 */
    fun move(v: Sights, id: Long, to: String?, at: LocalDateTime? = null): () -> Unit { val was = at(id); val day = at?.toLocalDate()?.toEpochDay() ?: was?.day ?: return {}; val minute = at?.let { it.hour * 60 + it.minute } ?: was!!.minute
        val rows = listOfNotNull(was?.sight, to).distinct().map { v[it] }; seen = seen.filter { it.id != id } + listOfNotNull(to?.let { Seen(id, it, day, minute) }); looked += id; fixed += id
        if (was != null) v.bump(was.sight, was.day, was.minute, -1); if (to != null) v.bump(to, day, minute, 1); save()
        return { seen = seen.filter { it.id != id } + listOfNotNull(was); v.set(rows); save() } }
    /** 이 사진을 찍은 자리는 명소가 아니다. 그 둘레에서 찍은 사진을 모든 명소에서 빼고, 앞으로도 찾지 않는다. 손으로 넣은 사진은 그대로 둔다. 뺀 장 수와 되돌리는 일을 준다. 자리가 적히지 않은 사진이면 null */
    suspend fun notHere(v: Sights, id: Long): Pair<Int, () -> Unit>? { val t = shelf.taken(photos[id] ?: return null); val cut = { x: Double -> Math.round(x * 1e4) / 1e4 }; val a = cut(t.lat ?: return null); val b = cut(t.lon ?: return null); val near = (v.all + plains.values.map { it.scene }).filter { it.lat != null && it.off(a, b) < 3 }.mapTo(HashSet()) { it.key }
        val look = seen.filter { it.sight in near && (it.id == id || it.id !in fixed) }; val at = coroutineScope { look.chunked(32).flatMap { part -> part.map { x -> async(io) { x to photos[x.id]?.let { shelf.taken(it) } } }.awaitAll() } }
        val out = at.filter { (x, t) -> x.id == id || t?.lat != null && t.lon != null && apart(a, b, t.lat!!, t.lon!!) < NOT }.mapTo(HashSet()) { it.first }; val left = at.filter { (x, t) -> x !in out && t?.lat != null }.mapTo(HashSet()) { it.first.sight to it.first.day }
        // 자리 없이 앞뒤 사진으로 정한 사진은, 그날 그 명소의 근거가 모두 빠졌으면 함께 뺀다
        val bases = out.mapTo(HashSet()) { it.sight to it.day } - left; out += at.filter { (x, t) -> x !in out && t != null && t.lat == null && (x.sight to x.day) in bases }.map { it.first }
        val had = seen; val rows = out.map { it.sight }.distinct().map { v[it] }; val spot = a to b; seen = seen - out; looked += out.map { it.id }; spots = spots + spot; out.forEach { v.bump(it.sight, it.day, it.minute, -1) }; save()
        return out.size to { spots = spots - spot; seen = seen + had.filter { it in out }; v.set(rows); save() } }
    /** 자리가 적힌 사진인가 */ suspend fun placed(id: Long) = photos[id]?.let { shelf.taken(it).lat } != null
    /** 명소가 아니라고 한 자리를 모두 지운다. 되돌리는 일을 준다 */
    fun forget(): () -> Unit { val had = spots; spots = emptyList(); save(); return { spots = had; save() } }
    /** 이 사진이 찍힌 곳에서 가까운 다른 명소 */
    suspend fun others(all: List<Scene>, id: Long): List<Scene> { val p = photos[id] ?: return emptyList(); val t = shelf.taken(p); return all.around(t.lat ?: return emptyList(), t.lon ?: return emptyList(), 3.0).map { it.first }.filter { it.key != at(id)?.sight }.take(4) }
    /** 뺀 날은 다시 권하지 않는다 */
    fun refuse(sight: String, day: Long) { no = no + "$sight|$day"; save() }
    fun cover(trip: String, id: Long?) { covers = if (id == null) covers - trip else covers + (trip to id); save() }
}
/** 명소가 아니라고 한 자리의 둘레(km) */ private const val NOT = .1
