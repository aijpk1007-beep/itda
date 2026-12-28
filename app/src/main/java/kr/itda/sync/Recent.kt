package kr.itda.sync

import android.content.Context
import org.json.JSONArray

/** 최근에 연 노트와 문서. 연 때와 보던 쪽을 기기끼리 맞춘다. 책마다 나중에 연 쪽을 따르고, 최근 [MOST]권만 오간다 */
class Recent(c: Context) {
    private data class One(val id: String, val at: Long, val page: String)
    private val views = c.getSharedPreferences("pageViews", Context.MODE_PRIVATE)
    private val reads = c.getSharedPreferences("reader", Context.MODE_PRIVATE)

    /** 이 기기의 것. 연 적이 없으면 null */
    fun text(): String? = views.all.mapNotNull { (k, v) -> if (v is Long && v > 0 && k.endsWith(OPENED)) k.removeSuffix(OPENED).let { One(it, v, views.getString("$it.page", null).orEmpty()) } else null }
        .sortedWith(compareByDescending<One> { it.at }.thenBy { it.id }).take(MOST).ifEmpty { return null }
        .let { l -> JSONArray().also { a -> l.forEach { a.put(JSONArray().put(it.id).put(it.at).put(it.page)) } }.toString() }

    /** 다른 기기의 것을 얹는다. 여기서 더 나중에 연 책은 그대로 둔다 */
    fun take(text: String) {
        val a = runCatching { JSONArray(text) }.getOrNull() ?: return; val e = views.edit(); val r = reads.edit(); var n = 0
        for (i in 0 until a.length()) { val o = a.optJSONArray(i) ?: continue; val id = o.optString(0); val at = o.optLong(1); val page = o.optString(2)
            if (id.isEmpty() || at <= views.getLong(id + OPENED, 0)) continue; n++
            e.putLong(id + OPENED, at)
            if (page.isNotEmpty() && page != views.getString("$id.page", null)) { e.putString("$id.page", page).remove("$id.x").remove("$id.y"); r.remove("$id.at") } }
        if (n > 0) { r.apply(); e.commit() }
    }

    companion object { /** 설정 표에 적는 이름 */ const val KEY = "recent"; private const val OPENED = ".opened"; private const val MOST = 12
        /** 보던 쪽만 다르고 연 책의 차례는 같다 */
        fun sameBooks(a: String, b: String) = ids(a) == ids(b)
        private fun ids(t: String) = runCatching { JSONArray(t).let { a -> List(a.length()) { a.getJSONArray(it).getString(0) } } }.getOrNull() }
}
