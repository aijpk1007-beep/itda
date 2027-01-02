package kr.itda.core

/** 고를 수 있는 동네. [name]이 비면 시군구 하나다 */
data class Town(val area: String, val name: String, val lat: Double, val lon: Double) {
    /** 찾은 줄에 적는 이름: '경남 양산시 물금읍' */ val full: String get() = "$area $name".trim()
    /** Home에 적는 짧은 이름: '양산시 물금읍' */ val short: String get() = if (name.isEmpty()) area else "${area.substringAfterLast(' ').let { a -> if (a.endsWith("구")) a.replace(Regex("^.+시(?=.+구$)"), "") else a }} $name"
    /** 풍경에 적는 구와 동: '부산진구 부전동'. 부전1동의 숫자는 빼고, '성남시분당구'는 분당구만 적는다 */ val spot: String get() = "${area.substringAfterLast(' ').let { a -> if (a.endsWith("구")) a.replace(Regex("^.+시(?=.+구$)"), "") else a }} ${number.replace(name, "")}".trim()
    /** 읍이나 면인가 */ val rural: Boolean get() = name.endsWith("읍") || name.endsWith("면")
}

/** 동네 목록을 읽는다. 시군구마다 그 안의 가운데에 가장 가까운 동네의 자리로 한 줄을 더 둔다 */
fun readTowns(text: String): List<Town> { val out = ArrayList<Town>(); var area = ""; val here = ArrayList<Town>()
    fun close() { if (here.isEmpty()) return; val a = here.sumOf { it.lat } / here.size; val b = here.sumOf { it.lon } / here.size; val m = here.minBy { apart(a, b, it.lat, it.lon) }; out += Town(area, "", m.lat, m.lon); out += here; here.clear() }
    text.lineSequence().forEach { l -> when { l.isEmpty() || l[0] == '!' -> {}; l[0] == '#' -> { close(); val w = l.drop(1).split(' '); area = (listOf(shortCity(w[0])) + w.drop(1)).joinToString(" ") }
        else -> { val (n, a, b) = l.split('|'); here += Town(area, n, a.toDouble(), b.toDouble()) } } }
    close(); return out }

private val number = Regex("제?[0-9]+(?=동$)"); private val city = Regex(".+(특별자치도|특별자치시|특별시|광역시)|[가-힣]{2}[남북]도|경기도|강원도|제주도")
/** 띄어 쓴 말이 모두 들어 있는 동네. '우동'으로 '우1동'도 찾는다. 이름이 같은 것, 그 말로 시작하는 것, 시군구 순으로 앞에 둔다 */
fun List<Town>.find(word: String, most: Int = 30): List<Town> { val w = word.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { if (city.matches(it)) shortCity(it) else it }; if (w.isEmpty()) return emptyList(); val last = w.last()
    return mapNotNull { p -> val plain = number.replace(p.name, ""); if (!w.all { it in p.full || it in plain || it.length > 2 && it.endsWith("시") && p.area.startsWith(it.dropLast(1) + " ") }) return@mapNotNull null
        val own = p.name.ifEmpty { p.area.substringAfterLast(' ') }; p to when { own == last || plain == last -> 0; p.name.isEmpty() -> 1; own.startsWith(last) -> 2; last in own -> 3; else -> 4 } }.sortedBy { it.second }.take(most).map { it.first } }
