package kr.itda.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.round
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kr.itda.R
import kr.itda.core.Alert
import kr.itda.core.FarDay
import kr.itda.core.Forecast
import kr.itda.core.Kma
import kr.itda.core.Measured
import kr.itda.core.Town
import kr.itda.core.Station
import kr.itda.core.Scene
import kr.itda.core.Terrains
import kr.itda.core.Wear
import kr.itda.core.beside
import kr.itda.core.common
import kr.itda.core.readTerrains
import kr.itda.core.near
import kr.itda.core.WeatherNow
import kr.itda.core.WorkBook
import kr.itda.core.alerts
import kr.itda.core.apart
import kr.itda.core.at
import kr.itda.core.far
import kr.itda.core.farBase
import kr.itda.core.farLand
import kr.itda.core.find
import kr.itda.core.nearest
import kr.itda.core.pack
import kr.itda.core.packFar
import kr.itda.core.unpackFar
import kr.itda.core.readTowns
import kr.itda.core.unpackForecast
import kr.itda.sync.Locker

/** 날씨를 볼 자리. 소수 둘째 자리(1km쯤)까지만 둔다 */
data class Spot(val lat: Double, val lon: Double, val name: String, /** 있는 곳을 따라간다 */ val here: Boolean)

/** 기상청이 받아 주지 않은 까닭 */
class KmaNo(val code: Int) : IOException("기상청 $code")

/** 기상청에서 글을 받는다. 주소에 열쇠가 들어 있으니 주소를 기록에 남기지 않는다 */
internal fun kmaGet(url: String): ByteArray {
    val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 25_000; useCaches = false; instanceFollowRedirects = false }
    try { val code = c.responseCode; if (code != 200) throw KmaNo(code); return c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
}

/**
 * 기상청 날씨. 사용자가 켜고 자기 인증키를 넣기 전에는 아무것도 보내지 않는다.
 * 인증키는 이 기기의 보관소로 잠가 두고 동기화와 백업에 넣지 않는다. 나가는 자리는 5km 칸의 번호뿐이다.
 */
class Weather(private val app: Context, private val scope: CoroutineScope, private val locker: Locker, private val get: (String) -> ByteArray = ::kmaGet, /** 근처에 가면 그림을 보일 내 명소 */ private val mine: () -> List<Scene> = { emptyList() }, /** 내 자리(우리 집 같은 곳) */ val nests: Nests? = null, private val clock: () -> LocalDateTime = { LocalDateTime.now(KOREA) }) {
    private val kept = app.getSharedPreferences("weather", Context.MODE_PRIVATE); private val dir = File(app.noBackupFilesDir, "weather")
    var on by mutableStateOf(kept.getBoolean("on", false)); private set
    var hasKey by mutableStateOf(kept.contains("key")); private set
    var spot by mutableStateOf(kept.getString("spot", null)?.split('|')?.let { runCatching { Spot(it[0].toDouble(), it[1].toDouble(), it[2], it[3] == "1") }.getOrNull() }); private set
    /** 지금 하는 일. 비어 있으면 쉬는 중 */ var doing by mutableStateOf(""); private set
    var trouble by mutableStateOf<String?>(null)
    var forecast by mutableStateOf(Forecast()); private set
    var station by mutableStateOf<Station?>(null); private set
    var measured by mutableStateOf<Measured?>(null); private set
    /** 이 동네에 내린 특보. 예비특보도 든다 */ var alerts by mutableStateOf<List<Alert>>(emptyList()); private set
    /** 단기예보 뒤로 열흘까지 */ var farDays by mutableStateOf<List<FarDay>>(emptyList()); private set
    /** 활용신청이 아직인 덤. 없어도 날씨는 나온다 */ var wanting by mutableStateOf<List<String>>(emptyList()); private set
    private var triedAlert: LocalDateTime? = null; private var baseFar: LocalDateTime? = null; private var triedFar: LocalDateTime? = null; @Volatile private var town: Pair<Spot, Town>? = null
    /** 옆 동네에서 받은 예보를 새것이 올 때까지 보이는 중 */ private var borrowed = false
    private var stations: List<Station> = emptyList(); private var ready = false; private var job: Job? = null
    private var triedHere: LocalDateTime? = null; private var triedNow: LocalDateTime? = null; private var baseShort: LocalDateTime? = null; private var baseNear: LocalDateTime? = null; private var triedAhead: LocalDateTime? = null
    /** 초단기예보만 막혔을 때의 까닭. 나머지 예보는 그대로 보인다 */ private var part: String? = null
    private val dongs: List<Town> by lazy { readTowns(app.resources.openRawResource(R.raw.dongs).use { it.readBytes().decodeToString() }) }
    /** 이 기기에 그림이 있는 풍경. 첫 그림은 앱에 들어 있다 */ val scenes: List<Scene> get() = Scenery.scenes(app).filter { Scenery.has(app, it.key) }
    /** 보고 있는 동네의 풍경 그림. 명소에서 1.2km 안이면 그 명소, 아니면 땅 모양에 맞는 공용 그림이다. 공용 그림을 넣지 않았으면 동네의 첫 그림이 나온다 */
    suspend fun scene(wear: Wear? = null): Scene? { val p = spot ?: return null; val e = exact; val (sc, t, n) = withContext(Dispatchers.IO) { val t = if (p.here && e != null) nearest(e.first, e.second, p.name) ?: townOf(p) else townOf(p)
        // 내 자리에 있으면 거기서 고른 그림이다. 아직 재지 못했으면 지난번에 있던 1km 칸으로 본다
        val n = if (!p.here || nests == null) null else if (e != null) nests.near(e.first, e.second, nest?.id) else nests.all.firstOrNull { it.lat != null && it.lon != null && cut(it.lat) == p.lat && cut(it.lon) == p.lon }
        Triple(n?.let { nests?.scene(it) } ?: town(p, e, t, wear), t, n) }; if (spot == p) { place = t.spot; nest = n }; return sc }
    /** 지금 보는 구와 동: '부산진구 부전동' */ var place by mutableStateOf(""); private set
    /** 지금 있는 내 자리 */ var nest by mutableStateOf<Nest?>(null); private set
    private fun town(p: Spot, e: Pair<Double, Double>?, t: Town, wear: Wear?): Scene? { val scenes = scenes
        // 시군구만 골랐으면 그곳의 첫 그림, 읍면동을 골랐으면 그 동네, 따라가는 중이면 있는 곳에서 가까운 명소
        return if (!p.here && t.name.isEmpty()) scenes.at(t.area) else { val la = if (p.here) e?.first ?: p.lat else t.lat; val lo = if (p.here) e?.second ?: p.lon else t.lon; val any = scenes.any { it.common }
            scenes.beside(t.area, la, lo, shown.takeIf { p.here }, mine(), if (any) 1.2 else 99.0) ?: (if (any) ground(la, lo, t.rural, scenes, wear)?.copy(area = t.area) else null) ?: scenes.at(t.area) }.also { shown = it?.key } }
    private val lands: Terrains? by lazy { runCatching { readTerrains(app.resources.openRawResource(R.raw.ground).use { it.readBytes() }) }.getOrNull() }
    /** 공용 그림을 고른 자리. 칸의 가장자리에서 그림이 오락가락하지 않게 400m는 벗어나야 다시 고른다 */ @Volatile private var chosen: Pair<Double, Double>? = null
    private fun ground(la: Double, lo: Double, rural: Boolean, l: List<Scene>, wear: Wear?): Scene? { val at = chosen?.takeIf { apart(it.first, it.second, la, lo) < .4 } ?: (la to lo); chosen = at
        return lands?.look(at.first, at.second, rural)?.let { k -> l.common(k, at.first, at.second) { wear != null && Scenery.has(app, it.key, wear) } } }
    @Volatile private var shown: String? = null
    /** 방금 잰 자리 그대로. 가까운 명소를 고를 때만 쓰고, 남기거나 보내지 않는다 */
    var exact by mutableStateOf<Pair<Double, Double>?>(null); private set
    /** 보고 있는 동네. 이름으로 골랐으면 그 이름, 따라가는 중이면 가장 가까운 읍면동 */
    private fun townOf(p: Spot): Town = town?.takeIf { it.first == p }?.second ?: ((if (p.here) nearest(p.lat, p.lon, p.name) else named(p)) ?: nearest(p.lat, p.lon)!!).also { town = p to it }
    private fun named(p: Spot) = dongs.filter { it.short == p.name }.minByOrNull { apart(p.lat, p.lon, it.lat, it.lon) }
    private fun nearest(lat: Double, lon: Double, area: String? = null) = dongs.filter { it.name.isNotEmpty() && (area == null || it.area == area) }.minByOrNull { apart(lat, lon, it.lat, it.lon) }
    private fun areaOf(p: Spot): String = townOf(p).area
    /** 잰 자리와 볼 자리 사이(km) */
    val far: Double? get() = station?.let { a -> spot?.let { b -> apart(b.lat, b.lon, a.lat, a.lon) } }

    /** 화면에 그릴 지금. 아직 받은 것이 없으면 null */
    fun now(at: LocalDateTime, book: WorkBook, holiday: Boolean): WeatherNow? { val p = spot ?: return null; if (!on) return null
        return WeatherNow(at, p.lat, p.lon, forecast, measured, book, holiday, kept.getString("low", null)?.split(',')?.let { (d, v) -> v.toDoubleOrNull().takeIf { d == at.toLocalDate().minusDays(1).toString() } }).takeIf { it.temp != null } }

    private fun key(): String = kept.getString("key", null)?.let(locker::unlock)?.let { String(it) } ?: throw KmaNo(401)
    private fun ask(path: String, q: String, key: String): String { val b = get("$HOST/$path?$q&authKey=${URLEncoder.encode(key, "UTF-8")}"); val t = text(b)
        // 열쇠나 신청이 맞지 않아도 200으로 답할 때가 있다
        if (t.length < 2000) Regex("\"status\"\\s*:\\s*\"?(\\d{3})").find(t)?.groupValues?.get(1)?.toInt()?.let { if (it != 200) throw KmaNo(it) }; return t }
    private fun text(b: ByteArray): String = try { Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString() } catch (e: java.nio.charset.CharacterCodingException) { String(b, Charset.forName("MS949")) }
    private fun askStations(key: String) = Kma.stations(ask("api/typ01/url/stn_inf.php", "inf=AWS&stn=&help=0", key))
    private fun askMeasured(key: String) = Kma.measured(ask("api/typ01/cgi-bin/url/nph-aws2_min", "tm2=&stn=0&disp=1&help=0", key))
    private fun askAhead(key: String, near: Boolean, base: LocalDateTime, p: Spot): Forecast? { val (x, y) = Kma.cell(p.lat, p.lon); val t = Kma.text(base)
        fun page(n: Int) = ask("api/typ02/openApi/VilageFcstInfoService_2.0/" + if (near) "getUltraSrtFcst" else "getVilageFcst", "pageNo=$n&numOfRows=1000&dataType=JSON&base_date=${t.take(8)}&base_time=${t.drop(8)}&nx=$x&ny=$y", key)
        val a = page(1); val all = Regex("\"totalCount\"\\s*:\\s*\"?(\\d+)").find(a)?.groupValues?.get(1)?.toInt() ?: 0
        return Kma.forecast(if (all > 1000) a + "\n" + page(2) else a, near) }

    private fun say(e: Exception, what: String) = when { e is KmaNo && e.code == 401 -> "인증키가 맞지 않아요. 마이페이지의 인증키를 다시 복사해 넣어 주세요."; e is KmaNo && e.code == 403 -> "'$what' 활용신청이 아직이에요. 기상청 API허브에서 신청한 뒤 다시 눌러 주세요."
        e is KmaNo && e.code == 429 -> "오늘 받을 수 있는 횟수를 다 썼어요."; e is IOException -> "기상청에 닿지 않아요. 인터넷을 확인하고 다시 눌러 주세요."; else -> "날씨를 읽지 못했어요." }

    /** 인증키를 넣고 켠다. 네 가지를 하나씩 받아 보고, 막힌 것이 있으면 이름을 알려 준다. 초단기예보만 막혔으면 알리고 켠다 */
    fun start(typed: String) { val k = typed.trim(); if (k.isEmpty() || doing.isNotEmpty()) return; trouble = null; doing = "확인하는 중"
        scope.launch {
            var what = STATION; var less: String? = null
            try { withContext(Dispatchers.IO) {
                val l = askStations(k); if (l.isEmpty()) throw IllegalStateException(); what = MINUTE; if (askMeasured(k).isEmpty()) throw IllegalStateException(); what = AHEAD; val p = spot ?: Spot(35.1, 129.03, "", false); askAhead(k, false, Kma.shortBase(clock()), p) ?: throw IllegalStateException()
                try { askAhead(k, true, Kma.nearBase(clock()), p) } catch (e: KmaNo) { less = say(e, NEAR) + REST }
                val lock = locker.lock(k.toByteArray()); stations = l; save("stations", l.joinToString("\n") { it.line() }); kept.edit().putString("key", lock).putBoolean("on", true).putString("list", clock().toLocalDate().toString()).apply()
            }; hasKey = true; on = true; ready = true; trouble = less } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; trouble = say(e, what) } finally { doing = "" }
            if (on && spot != null) again()
        } }
    fun stop() { job?.cancel(); on = false; kept.edit().putBoolean("on", false).apply() }
    fun resume() { if (!hasKey) return; on = true; kept.edit().putBoolean("on", true).apply(); again() }
    /** 인증키와 받아 둔 것을 모두 지운다 */
    fun wipe() { stop(); kept.edit().clear().apply(); hasKey = false; spot = null; exact = null; forecast = Forecast(); measured = null; station = null; alerts = emptyList(); farDays = emptyList(); wanting = emptyList(); recent = emptyList(); town = null; triedHere = null; trouble = null; clean(); scope.launch(Dispatchers.IO) { dir.deleteRecursively() } }
    private fun clean() { triedNow = null; baseShort = null; baseNear = null; triedAhead = null; part = null; triedAlert = null; baseFar = null; triedFar = null }

    fun allowed() = has(Manifest.permission.ACCESS_COARSE_LOCATION)
    /** 정확한 위치까지 허용했다 */ fun sharp() = has(Manifest.permission.ACCESS_FINE_LOCATION)
    private fun has(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    /** 있는 곳으로 정한다. 정확한 위치를 허용하지 않았으면 대략의 위치로 찾는다 */
    fun here() { trouble = null; doing = "있는 곳을 찾는 중"; scope.launch { val l = locate(3, 15_000) ?: last(30); doing = ""; if (l == null) trouble = "있는 곳을 찾지 못했어요. 아래에서 동네를 골라 주세요." else { keep(); move(l, true); again() } } }
    /** 지금 있는 자리를 한 번 잰다. 내 명소의 자리를 적을 때만 쓴다. 찾지 못하면 null */
    /** 이 자리의 동네(시군구) */ fun areaOf(lat: Double, lon: Double): String = nearest(lat, lon)?.area.orEmpty()
    fun whereabouts(got: (Pair<Double, Double>, Town) -> Unit, none: () -> Unit) { scope.launch { val l = locate(3, 15_000) ?: last(30); if (l == null) none() else { val t = withContext(Dispatchers.IO) { nearest(l.latitude, l.longitude)!! }; got(l.latitude to l.longitude, t) } } }
    fun pick(x: Town) { keep(x); exact = null; set(Spot(cut(x.lat), cut(x.lon), x.short, false)); again() }
    /** 고를 수 있는 동네. 앱에 든 읍면동 목록에서 찾고, 없으면 관측소 이름(산과 섬)에서 찾는다 */
    fun places(word: String): List<Town> { val w = word.trim(); if (w.isEmpty()) return emptyList(); return dongs.find(w).ifEmpty { stations.filter { w in it.name || w in it.place }.sortedBy { it.area }.distinctBy { it.area + it.name }.take(30).map { Town(it.area, it.name, it.lat, it.lon) } } }
    /** 최근에 이름으로 고른 동네. 앞이 가장 최근이다 */
    var recent by mutableStateOf(kept.getString("recent", null)?.lines()?.mapNotNull { l -> l.split('|').takeIf { it.size == 4 }?.let { Town(it[0], it[1], it[2].toDouble(), it[3].toDouble()) } }.orEmpty()); private set
    private fun keep(x: Town? = null) { val was = spot?.takeIf { !it.here && it.name.isNotEmpty() }?.let(::named); recent = (listOfNotNull(x, was) + recent).distinctBy { it.full }.take(4); kept.edit().putString("recent", recent.joinToString("\n") { "${it.area}|${it.name}|${it.lat}|${it.lon}" }).apply() }
    private fun cut(v: Double) = round(v * 100) / 100
    private suspend fun move(l: Location, force: Boolean = false) { val a = cut(l.latitude); val b = cut(l.longitude); val o = spot; val name = withContext(Dispatchers.IO) { nearest(l.latitude, l.longitude)!!.area }; if (spot != o) return; exact = l.latitude to l.longitude
        val s = anchor; if (s == null || apart(s.first, s.second, l.latitude, l.longitude) > .3) { if (s != null) movedAt = clock(); anchor = exact }
        if (!force && o != null && o.name == name && apart(o.lat, o.lon, a, b) < 1) return; set(Spot(a, b, name, true)) }
    private fun set(p: Spot) { val o = spot; val moved = o?.let { Kma.cell(it.lat, it.lon) } != Kma.cell(p.lat, p.lon); spot = p; kept.edit().putString("spot", "${p.lat}|${p.lon}|${p.name}|${if (p.here) 1 else 0}").apply(); 
        // 따라가는 중에 옆 동네로 갔으면 새것이 올 때까지 받아 둔 날씨를 보인다. 비우면 그동안 Home에서 날씨와 풍경이 사라진다
        if (moved && p.here && o?.here == true && apart(o.lat, o.lon, p.lat, p.lon) < NEXT) { borrowed = forecast.hours.isNotEmpty(); alerts = emptyList(); clean() }
        else if (moved) { borrowed = false; alerts = emptyList(); farDays = emptyList(); forecast = Forecast(); measured = null; station = null; clean() } else { triedNow = null; triedAlert = null } }
    @SuppressLint("MissingPermission")
    private fun last(min: Int): Location? { if (!allowed()) return null; val m = app.getSystemService(LocationManager::class.java) ?: return null; val now = System.currentTimeMillis()
        return m.getProviders(true).mapNotNull { runCatching { m.getLastKnownLocation(it) }.getOrNull() }.filter { now - it.time < min * 60_000L }
            // 새로 잰 것일수록, 좁게 잰 것일수록 낫다
            .minByOrNull { (now - it.time) / 100 + if (it.hasAccuracy()) it.accuracy else 1500f } }
    /** 휴대폰이 [min]분 안에 잰 자리. 없으면 한 번 재고 [wait]밀리초까지 기다린다 */
    @SuppressLint("MissingPermission")
    private suspend fun locate(min: Int, wait: Long): Location? { val old = last(min); if (old != null && (!sharp() || old.accuracy <= 300)) return old; if (!allowed()) return null; val m = app.getSystemService(LocationManager::class.java) ?: return null; val by = m.getProviders(true)
        val from = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { it in by } ?: return old
        return withTimeoutOrNull(wait) { suspendCancellableCoroutine { c ->
            val heard = object : android.location.LocationListener { override fun onLocationChanged(l: Location) { if (c.isActive) c.resumeWith(Result.success(l)) }; override fun onProviderDisabled(p: String) {}; override fun onProviderEnabled(p: String) {}; @Deprecated("") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {} }
            c.invokeOnCancellation { m.removeUpdates(heard) }
            @Suppress("DEPRECATION") runCatching { m.requestSingleUpdate(from, heard, android.os.Looper.getMainLooper()) }.onFailure { if (c.isActive) c.resumeWith(Result.success(null)) } } } ?: old }

    private fun Station.line() = "$id|$lon|$lat|$name|$place|$zone"
    private fun save(name: String, t: String) { dir.mkdirs(); val f = File(dir, "$name.new"); f.writeText(t); f.renameTo(File(dir, name)) }
    private fun read(name: String) = File(dir, name).takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }
    /** 지난번에 받은 것을 먼저 보인다 */
    private suspend fun load() { if (ready) return; val today = clock().toLocalDate()
        val (l, f, m) = withContext(Dispatchers.IO) { Triple(read("stations").orEmpty().lines().mapNotNull { x -> x.split('|').takeIf { it.size == 6 }?.let { c -> Station(c[0].toInt(), c[1].toDouble(), c[2].toDouble(), c[3], c[4], c[5]) } }, read("ahead")?.let(::unpackForecast), read("now")?.split('|')) }
        if (ready) return; stations = l; ready = true
        val same = kept.getString("cell", "") == cellOf(); val by = !same && spot?.here == true && kept.getString("from", null)?.split(',')?.map { it.toDouble() }?.let { (a, b) -> apart(a, b, spot!!.lat, spot!!.lon) < NEXT } == true
        if (f != null && (same || by)) { forecast = Forecast().over(f, today); borrowed = by; if (same) baseShort = kept.getString("short", null)?.let(LocalDateTime::parse) }
        if (same || by) farDays = withContext(Dispatchers.IO) { read("far")?.let(::unpackFar) }.orEmpty().filter { it.day >= today }
        if (m != null) runCatching { station = l.first { it.id == m[0].toInt() }; measured = Measured(LocalDateTime.parse(m[1]), m[0].toInt(), m[2].toDouble(), wind = m[3].toDoubleOrNull(), humid = m[4].toDoubleOrNull()) } }
    private fun cellOf() = spot?.let { Kma.cell(it.lat, it.lon).toString() }.orEmpty()

    /** 손으로 다시 받는다. 받던 중이면 그만두고 처음부터 받는다 */
    fun again() { job?.cancel(); job = null; clean(); triedHere = null; refresh() }
    /** Home을 열거나 앱으로 돌아오면 있는 곳을 바로 다시 보고, 날씨 창을 열거나 새로고침을 누르면([all]) 잰 값도 바로 다시 받는다. 1분 안에 본 것은 그대로 쓴다 */
    fun look(all: Boolean = false) { if (!on || !hasKey) return; val was = job?.takeIf { it.isActive }; scope.launch { if (all) looking++
        try { was?.join(); if (triedHere.old(1)) { triedHere = null; eager = true }; if (all && triedNow.old(1)) triedNow = null; refresh(); if (all) job?.join() } finally { if (all) looking-- } } }
    /** 바로 다시 받는 중 */ val busy: Boolean get() = looking > 0
    private var looking by androidx.compose.runtime.mutableIntStateOf(0)
    /** 마지막으로 받기를 마친 때. 막혔으면 바뀌지 않는다 */ var seen by mutableStateOf<LocalDateTime?>(null); private set
    /** 새로 잰 자리를 바란다 */ private var eager = false
    /** 300m 넘게 옮긴 것을 마지막으로 안 때와 그때의 자리 */ private var movedAt: LocalDateTime? = null; private var anchor: Pair<Double, Double>? = null
    /** Home이 보일 때 1분마다 부른다. 잰 값은 10분, 예보는 새로 발표됐을 때만 받는다 */
    fun refresh() { if (!on || !hasKey || job?.isActive == true) return; job = scope.launch { load(); 
        // 따라가는 중이면 Home이 보이는 동안 5분마다, 움직이는 중이면 1분마다 있는 곳을 다시 본다
        val gap = if (!movedAt.old(5)) 1L else 5L; if (spot?.here == true && triedHere.old(gap)) { val soon = gap == 1L || eager; eager = false; triedHere = clock(); locate(if (soon) 1 else 5, 8_000)?.let { move(it) } }
        val p = spot ?: return@launch
        val at = clock(); val today = at.toLocalDate()
        try {
            if (triedNow.old(10)) { triedNow = at
                val (l, all) = withContext(Dispatchers.IO) { val k = key(); val old = kept.getString("list", null)?.let(LocalDate::parse)
                    val l = if (stations.isEmpty() || old == null || old.plusDays(30) < today) askStations(k).ifEmpty { stations }.also { if (it.isNotEmpty()) { save("stations", it.joinToString("\n") { s -> s.line() }); kept.edit().putString("list", today.toString()).apply() } } else stations
                    l to askMeasured(k) }
                stations = l
                nearest(p.lat, p.lon, l, all)?.let { (s, m) ->
                    // 안개는 축축할 때만 묻는다. 신청하지 않았으면 건너뛴다
                    val see = if ((m.humid ?: 0.0) < 90) null else withContext(Dispatchers.IO) { runCatching { Kma.sight(ask("api/typ01/cgi-bin/url/nph-aws2_min_vis", "tm2=&stn=${s.id}&disp=1&help=0", key()), s.id) }.getOrNull() }
                    if (spot == p) { station = s; measured = m.copy(sight = see); withContext(Dispatchers.IO) { save("now", "${s.id}|${m.at}|${m.temp}|${m.wind}|${m.humid}") } } } }
            val s = Kma.shortBase(at); val n = Kma.nearBase(at); val first = today.atTime(2, 0)
            if ((baseShort != s || baseNear != n) && triedAhead.old(3)) { triedAhead = at
                var f = if (borrowed) Forecast() else forecast; val had = baseShort
                // 하루의 가장 낮고 높은 온도는 새벽 두 시 발표에 다 있다
                val got = withContext(Dispatchers.IO) { val k = key(); listOfNotNull(if (s > first && (had == null || had < first)) askAhead(k, false, first, p) else null, if (had != s) askAhead(k, false, s, p) else null) to try { part = null; askAhead(k, true, n, p) } catch (e: IOException) { part = say(e, NEAR) + REST; null } }
                if (spot != p) return@launch
                for (x in got.first) f = f.over(x, today); got.second?.let { f = f.over(it, today) }
                if (f.hours.isNotEmpty()) { forecast = f; borrowed = false; baseNear = n; if (got.first.isNotEmpty() || had == s) baseShort = s
                    val low = f.days.firstOrNull { it.day == today }?.low; val was = kept.getString("lowNow", null)?.split(',')
                    kept.edit().apply { if (was != null && was[0] != today.toString()) putString("low", was.joinToString(",")); if (low != null) putString("lowNow", "$today,$low"); putString("short", s.toString()); putString("cell", cellOf()); if (p.here) putString("from", "${p.lat},${p.lon}") else remove("from") }.apply(); withContext(Dispatchers.IO) { save("ahead", f.pack()) } } }
            trouble = part; if (triedNow == at || seen == null) seen = clock()
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; trouble = say(e, if (triedAhead == at) AHEAD else MINUTE) }
        extras(p, at) } }
    /** 특보와 중기예보. 신청하지 않았거나 받지 못해도 나머지 날씨는 그대로다 */
    private suspend fun extras(p: Spot, at: LocalDateTime) {
        if (triedAlert.old(20)) { triedAlert = at
            try { val l = withContext(Dispatchers.IO) { val a = areaOf(p); Kma.alerts(ask("api/typ01/url/wrn_now_data_new.php", "fe=f&tm=&disp=0&help=0", key())).at(a) }; if (spot == p) alerts = l; wanting = wanting - ALERT
            } catch (e: IOException) { if (e is KmaNo && e.code in 401..403) { wanting = (wanting + ALERT).distinct(); alerts = emptyList(); triedAlert = at.plusHours(3) } } }
        val b = Kma.farBase(at); if (baseFar == b || !triedFar.old(10)) return; triedFar = at
        val t = "pageNo=1&numOfRows=10&dataType=JSON&tmFc=${Kma.text(b)}&regId="; val zones = stations.filter { it.zone.isNotEmpty() }.sortedBy { apart(p.lat, p.lon, it.lat, it.lon) }.map { it.zone }.distinct().take(3); var what = FAR_HEAT
        try { val got = withContext(Dispatchers.IO) { val k = key(); fun far(kind: String, z: String) = ask("api/typ02/openApi/MidFcstInfoService/$kind", t + z, k)
                // 중기 온도는 큰 시군에만 있다. 없으면 옆 구역에서 받는다
                zones.firstNotNullOfOrNull { z -> val heat = far("getMidTa", z); if ("taMax" !in heat) null else { what = FAR_SKY; val land = Kma.farLand(z)?.let { far("getMidLandFcst", it) }; Kma.far(heat, land, b) } } }
            if (spot != p) return; wanting = wanting - FAR_HEAT - FAR_SKY; if (got != null) { baseFar = b; farDays = got; withContext(Dispatchers.IO) { save("far", got.packFar()) } }
        } catch (e: IOException) { if (e is KmaNo && e.code in 401..403) { wanting = (wanting + what).distinct(); triedFar = at.plusHours(3) } } }
    private fun LocalDateTime?.old(min: Long) = this == null || Duration.between(this, clock()).toMinutes().let { it >= min || it < 0 }

    companion object { /** 이만큼(km) 안에서 옮겼으면 받아 둔 날씨를 잠깐 그대로 보인다 */ private const val NEXT = 50.0
        val KOREA: ZoneId = ZoneId.of("Asia/Seoul"); const val HOST = "https://apihub.kma.go.kr"; const val STATION = "지상관측 지점정보"; const val MINUTE = "방재기상관측(AWS) 매분자료"; const val AHEAD = "단기예보 조회"; const val NEAR = "초단기예보 조회"; const val ALERT = "특보현황 조회 서비스(신규)"; const val FAR_HEAT = "중기기온 조회"; const val FAR_SKY = "중기육상예보 조회"; private const val REST = " 나머지 예보는 보여요." }
}
