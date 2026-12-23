package kr.ocrnote.core.note

import kotlin.math.abs

/**
 * 글씨 위를 여러 번 문지른 손짓인지 본다. 한 방향의 폭 안에서 다섯 번 넘게 오가야 한다.
 * 옆으로 나아가며 쓰는 "www"나 두세 번 꺾이는 "ㄹ"은 문지르기가 아니다.
 */
fun isScrub(points: List<InkPoint>): Boolean {
    if (points.size < 8) return false
    val box = inkBounds(points)
    val wide = box.w >= box.h
    val span = if (wide) box.w else box.h
    if (span < 12f) return false
    fun at(p: InkPoint) = if (wide) p.x else p.y
    // 손떨림은 방향이 바뀐 것으로 세지 않는다
    val slack = maxOf(3f, span * .15f)
    val legs = ArrayList<Float>()
    var start = at(points.first())
    var peak = start
    var way = 0
    for (p in points.drop(1)) {
        val v = at(p)
        when {
            way == 0 -> if (abs(v - start) > slack) { way = if (v > start) 1 else -1; peak = v }
            (v - peak) * way >= 0 -> peak = v
            abs(v - peak) > slack -> { legs += abs(peak - start); start = peak; peak = v; way = -way }
        }
    }
    if (way != 0) legs += abs(peak - start)
    return legs.size >= 5 && legs.average() >= span * .55f
}

/** 문지른 자리에 거의 다 들어온 획인지 */
fun InkPoints.underScrub(scrub: List<InkPoint>): Boolean {
    val b = inkBounds(scrub)
    val inside = samples.count { it.x in b.x - 4f..b.x + b.w + 4f && it.y in b.y - 4f..b.y + b.h + 4f }
    return inside >= samples.size * .6f
}
