package kr.itda.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** 이름으로 찾은 자리 */
data class FoundPlace(val name: String, val address: String, val lat: Double, val lon: Double)

/**
 * 자리 찾기. 사용자가 `찾기`를 누를 때마다 한 번, 적은 이름만 오픈스트리트맵(nominatim.openstreetmap.org)에 보낸다.
 * 내 위치와 사진, 다른 명소는 보내지 않는다. 그쪽의 약속대로 1초에 한 번을 넘기지 않고, 목록을 한꺼번에 묻지 않으며, 받은 답은 이 창에서만 쓴다
 */
class PlaceFind(private val get: (String) -> String = ::ask) {
    suspend fun find(name: String): List<FoundPlace> { val word = name.trim().take(60); if (word.isEmpty()) return emptyList()
        return one.withLock { val wait = last + 1100 - System.currentTimeMillis(); if (wait in 1..1100) delay(wait); last = System.currentTimeMillis()
            withContext(Dispatchers.IO) { read(get("https://nominatim.openstreetmap.org/search?format=jsonv2&countrycodes=kr&accept-language=ko&limit=8&q=" + URLEncoder.encode(word, "UTF-8"))) } } }
    companion object {
        private val one = Mutex(); private var last = 0L
        internal fun read(text: String): List<FoundPlace> { val l = JSONArray(text); return (0 until l.length()).mapNotNull { i -> val o = l.getJSONObject(i); val lat = o.optString("lat").toDoubleOrNull(); val lon = o.optString("lon").toDoubleOrNull(); if (lat == null || lon == null) return@mapNotNull null
            // 주소는 작은 곳부터 쉼표로 이어 온다. 큰 곳부터 적고 우편번호와 나라는 뺀다
            val parts = o.optString("display_name").split(", ").filter { it.isNotBlank() && it != "대한민국" && !it.all(Char::isDigit) }; val name = o.optString("name").ifBlank { parts.firstOrNull() ?: return@mapNotNull null }
            FoundPlace(name, parts.filter { it != name }.reversed().joinToString(" "), lat, lon) }.distinctBy { it.name + it.address } }
        private fun ask(url: String): String { val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 15_000; useCaches = false; setRequestProperty("User-Agent", "PlaceFind/1.0 (Android app)") }
            try { if (c.responseCode != 200) throw IOException("${c.responseCode}"); return c.inputStream.use { it.readBytes().decodeToString() } } finally { c.disconnect() } }
    }
}
