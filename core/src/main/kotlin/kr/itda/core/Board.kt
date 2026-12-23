package kr.itda.core

/** 이음 판의 카드 자리. 판의 폭은 언제나 [Board.WIDTH]이고 화면에 맞춰 키우거나 줄여 보인다 */
data class Spot(val x: Float, val y: Float, val w: Float)

/** 일정 하나에 이은 자료를 펼쳐 놓은 판. 카드 번호는 이음의 번호이고 flow는 [FLOW]다 */
data class Board(val eventId: String, val spots: Map<String, Spot> = emptyMap(), val lines: List<Pair<String, String>> = emptyList()) {
    fun put(id: String, s: Spot) = copy(spots = spots + (id to s))
    /** 두 카드를 잇는다. 이미 이어져 있으면 지운다 */
    fun line(a: String, b: String): Board {
        if (a == b) return this
        val left = lines.filterNot { it == a to b || it == b to a }
        return copy(lines = if (left.size < lines.size) left else lines + (a to b))
    }

    /** 카드를 세 줄로 가지런히 놓는다. flow는 셋째 줄 맨 위에 둔다. [size]는 카드의 폭과 높이다 */
    fun sorted(ids: List<String>, size: (String) -> Pair<Float, Float>): Board {
        val ends = FloatArray(3) { GAP }; val out = LinkedHashMap<String, Spot>()
        fun put(id: String, c: Int) { val (w, h) = size(id); out[id] = Spot(COLUMNS[c], ends[c], w); ends[c] += h + 30 }
        if (FLOW in ids) put(FLOW, if (ids.size > 2) 2 else minOf(ids.size - 1, 2))
        ids.filter { it != FLOW }.forEach { id -> put(id, ends.indices.minBy { ends[it] }) }
        return copy(spots = out)
    }

    /** 새 카드를 놓을 빈자리. [taken]은 놓인 카드의 왼쪽, 위, 폭, 높이다 */
    fun free(w: Float, h: Float, taken: List<FloatArray>): Spot {
        var y = GAP
        while (y < 20_000) {
            for (x in COLUMNS) if (x + w < WIDTH && taken.none { (l, t, cw, ch) -> x < l + cw + 12 && x + w + 12 > l && y < t + ch + 12 && y + h + 12 > t }) return Spot(x, y, w)
            y += 40
        }
        return Spot(GAP, GAP, w)
    }

    fun spotText() = spots.entries.joinToString(";") { (k, s) -> "$k,${s.x},${s.y},${s.w}" }
    fun lineText() = lines.joinToString(";") { "${it.first},${it.second}" }

    companion object {
        const val WIDTH = 1000f
        const val FLOW = "flow"
        private const val GAP = 24f
        private val COLUMNS = floatArrayOf(24f, 268f, 512f, 756f)
        fun read(eventId: String, spots: String, lines: String) = Board(eventId,
            spots.split(';').mapNotNull { t -> t.split(',').takeIf { it.size == 4 }?.let { (k, x, y, w) -> k to Spot(x.toFloatOrNull() ?: return@mapNotNull null, y.toFloatOrNull() ?: return@mapNotNull null, w.toFloatOrNull() ?: return@mapNotNull null) } }.toMap(),
            lines.split(';').mapNotNull { t -> t.split(',').takeIf { it.size == 2 }?.let { it[0] to it[1] } })
    }
}
