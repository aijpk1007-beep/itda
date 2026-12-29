package kr.itda.core

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class KnotKind(val label: String) { NOTE("노트"), DOC("문서"), DAY("일정"), MEMO("메모") }
/** 이음 지도의 동그라미 하나. [near]는 이어진 다른 동그라미다 */
data class KnotDot(val id: String, val kind: KnotKind, val name: String, val x: Float, val y: Float, val near: List<String>) { /** 많이 이어질수록 크다 */ val r: Float get() = if (near.isEmpty()) 12f else 12f + minOf(near.size, 6) * 3.2f }

/**
 * 무엇이 서로 이어져 있는지 보이는 그림. 이은 것이 많은 것부터 [MOST]개까지 놓고, 안 이은 것도 두셋 함께 보인다.
 * 같은 자료로는 언제나 같은 모양이 나온다. 자리는 [W] x [H] 안이다
 */
class TieMap(names: Map<String, Pair<KnotKind, String>>, ties: List<Pair<String, String>>) {
    val lines: List<Pair<String, String>>
    val dots: List<KnotDot>
    init {
        val all = ties.filter { (a, b) -> a != b && a in names && b in names }.map { (a, b) -> if (a < b) a to b else b to a }.distinct()
        val near = LinkedHashMap<String, MutableSet<String>>(); all.forEach { (a, b) -> near.getOrPut(a) { LinkedHashSet() } += b; near.getOrPut(b) { LinkedHashSet() } += a }
        val loose = names.keys.filter { it !in near }; val room = MOST - minOf(loose.size, LOOSE); val on = LinkedHashSet<String>()
        // 가장 많이 이어진 것에서 시작해 이웃을 많이 이어진 차례로 넓힌다
        while (on.size < minOf(room, near.size)) { val edge = near.keys.filter { it !in on && near.getValue(it).any { n -> n in on } }.ifEmpty { near.keys.filter { it !in on } }; on += edge.maxBy { near.getValue(it).size } }
        on += loose.take(MOST - on.size)
        lines = all.filter { (a, b) -> a in on && b in on }
        val at = place(on.toList(), lines)
        dots = on.map { id -> val (k, n) = names.getValue(id); KnotDot(id, k, n, at.getValue(id).x, at.getValue(id).y, near[id].orEmpty().filter { it in on }.sortedByDescending { near.getValue(it).size }) }
    }
    operator fun get(id: String?) = dots.firstOrNull { it.id == id }

    private fun place(ids: List<String>, lines: List<Pair<String, String>>): Map<String, Pt> {
        val n = ids.size; if (n == 0) return emptyMap(); if (n == 1) return mapOf(ids[0] to Pt(W / 2, H / 2 - 8))
        val tied = lines.flatMapTo(HashSet()) { listOf(it.first, it.second) }; val x = FloatArray(n); val y = FloatArray(n)
        // 처음 자리: 첫째가 가운데, 나머지는 둘레. 안 이은 것은 아래에 둔다
        ids.forEachIndexed { i, id -> if (id !in tied && tied.isNotEmpty()) { val k = ids.filter { it !in tied }.indexOf(id); x[i] = 60f + k * 118f; y[i] = H - 44 } else { val t = i * 2.399f; val r = if (i == 0) 0f else 1f; x[i] = W / 2 + r * 105 * cos(t); y[i] = H / 2 - 26 + r * 80 * sin(t) } }
        val pos = ids.withIndex().associate { it.value to it.index }; val pairs = lines.map { pos.getValue(it.first) to pos.getValue(it.second) }
        repeat(320) { step ->
            val heat = 9f * (1 - step / 320f) + .3f; val fx = FloatArray(n); val fy = FloatArray(n)
            for (i in 0 until n) for (j in i + 1 until n) {
                // 이름이 옆으로 길어서 옆 사이를 더 띄운다
                val dx = (x[i] - x[j]) / 1.25f; val dy = y[i] - y[j]; val d = hypot(dx, dy).coerceAtLeast(6f); val f = 5200f / (d * d) + if (d < 66) (66 - d) * .35f else 0f
                fx[i] += dx / d * f; fx[j] -= dx / d * f; fy[i] += dy / d * f; fy[j] -= dy / d * f }
            for ((i, j) in pairs) { val dx = x[j] - x[i]; val dy = y[j] - y[i]; val d = hypot(dx, dy).coerceAtLeast(1f); val f = (d - 92) * .055f; fx[i] += dx / d * f; fx[j] -= dx / d * f; fy[i] += dy / d * f; fy[j] -= dy / d * f }
            for (i in 0 until n) { fx[i] += (W / 2 - x[i]) * .006f; fy[i] += (H / 2 - 14 - y[i]) * .008f; val s = hypot(fx[i], fy[i]); val k = if (s > heat) heat / s else 1f
                x[i] = (x[i] + fx[i] * k).coerceIn(44f, W - 44); y[i] = (y[i] + fy[i] * k).coerceIn(38f, H - 48) }
        }
        return ids.indices.associate { ids[it] to Pt(x[it], y[it]) }
    }
    companion object { const val W = 356f; const val H = 306f; const val MOST = 10; const val LOOSE = 3 }
}
