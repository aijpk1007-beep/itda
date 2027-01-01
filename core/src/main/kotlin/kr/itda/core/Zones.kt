package kr.itda.core

/** 시도를 고르는 차례 */
val CITIES = listOf("서울", "부산", "대구", "인천", "광주", "대전", "울산", "세종")
val DOS = listOf("경기", "강원", "충북", "충남", "전북", "전남", "경북", "경남", "제주")
/** 광주와 전남이 합친 시. 동네 이름과 날씨는 이 이름을 쓴다 */
const val JOINED = "전남광주"
private val GWANGJU = setOf("동구", "서구", "남구", "북구", "광산구")
/** 시도 안의 시군구. 세종처럼 없으면 비어 있다 */
val Scene.town: String get() = area.substringAfter(' ', "")
/** 시도 고르기에 보이는 이름. 전남광주는 [one]이 아니면 광주와 전남으로 나눠 보인다 */
fun Scene.zone(one: Boolean): String = region.let { if (it != JOINED || one) it else if (town in GWANGJU) "광주" else "전남" }
/** 고른 시도 안의 명소인가. 나눈 이름과 묶은 이름을 모두 안다 */
fun Scene.within(zone: String?): Boolean = zone != null && zone.isNotEmpty() && (region == zone || region == JOINED && zone(false) == zone)
/** 나눈 이름을 묶은 이름으로. 지난 여행과 견줄 때 쓴다 */
fun wider(zone: String?): String? = if (zone == "광주" || zone == "전남") JOINED else zone
/** 묶거나 나눴을 때 보고 있던 시도를 옮긴다 */
fun rezone(zone: String, one: Boolean): String = if (one) wider(zone)!! else if (zone == JOINED) "전남" else zone
/** 시군구를 이르는 말 */
fun townWord(zone: String): String = when (zone) { JOINED -> "시·군·구"; in CITIES -> "구·군"; else -> "시·군" }
