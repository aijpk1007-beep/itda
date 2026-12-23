package kr.itda.core

import java.time.LocalDate

enum class StepKind(val label: String) { CHECK("체크"), DOT("점"), NUMBER("번호") }
const val MAX_STEPS = 8
const val MAX_FLOWS = 3
const val MAX_STEP_TEXT = 40

/** 할 순서 한 줄. [split]이면 이 줄부터 다른 flow다. 첫 줄에서는 뜻이 없다 */
data class Step(val text: String, val kind: StepKind = StepKind.CHECK, val done: Boolean = false, val split: Boolean = false)

object Flow {
    fun splits(all: List<Step>, i: Int) = i > 0 && all[i].split
    fun count(all: List<Step>) = if (all.isEmpty()) 0 else 1 + all.indices.count { splits(all, it) }

    /** flow마다 1부터 다시 센다 */
    fun number(all: List<Step>, i: Int): Int {
        var n = 0
        for (k in 0..i) { if (splits(all, k)) n = 0; if (all[k].kind == StepKind.NUMBER) n++ }
        return n
    }

    /** 다음에 할 줄. 점은 적어 두기만 한 것이라 세지 않는다 */
    fun next(all: List<Step>): Int? = all.indices.firstOrNull { !all[it].done && all[it].kind != StepKind.DOT }
    fun toggle(all: List<Step>, i: Int) = all.mapIndexed { k, s -> if (k == i && s.kind != StepKind.DOT) s.copy(done = !s.done) else s }

    /** 줄을 빼도 다른 flow로 나뉜 자리는 남는다 */
    fun without(all: List<Step>, gone: Set<Int>): List<Step> {
        var carry = false
        return buildList {
            all.forEachIndexed { i, s ->
                carry = carry || splits(all, i)
                if (i !in gone) { add(s.copy(split = isNotEmpty() && carry)); carry = false }
            }
        }
    }

    /** 순서를 옮긴다. 나뉜 자리는 그대로 두고 내용만 자리를 바꾼다 */
    fun move(all: List<Step>, from: Int, to: Int): List<Step> {
        val cut = all.map { it.split }
        return all.toMutableList().apply { add(to, removeAt(from)) }.mapIndexed { i, s -> s.copy(split = cut[i]) }
    }

    /** 저장하기 전에 빈 줄을 뺀다 */
    fun clean(all: List<Step>): List<Step> =
        without(all, all.indices.filterTo(HashSet()) { all[it].text.isBlank() }).map { it.copy(text = it.text.trim(), done = it.done && it.kind != StepKind.DOT) }

    data class Place(val column: Int, val row: Int)

    /** 시간표의 자리. 네 줄이 한 칸이고, 다섯째와 다른 flow는 새 칸에 선다 */
    fun places(all: List<Step>): List<Place> {
        var c = 0; var r = -1
        return all.indices.map { i -> if (splits(all, i) || r == 3) { c++; r = 0 } else r++; Place(c, r) }
    }
    fun rows(all: List<Step>) = places(all).maxOfOrNull { it.row + 1 } ?: 0

    /** 메모의 줄을 뒤에 붙인다. 이미 있는 줄은 넣지 않고, 있던 flow 뒤에는 다른 flow로 들어간다 */
    fun append(all: List<Step>, lines: List<Step>): List<Step> {
        val new = lines.distinctBy { it.text }.filter { l -> all.none { it.text == l.text } }.take((MAX_STEPS - all.size).coerceAtLeast(0))
        val split = all.isNotEmpty() && count(all) < MAX_FLOWS
        return all + new.mapIndexed { i, s -> s.copy(split = i == 0 && split) }
    }

    fun encode(all: List<Step>) = all.joinToString("\n") { "${it.kind.name[0]}${if (it.done) 1 else 0}${if (it.split) 1 else 0}${it.text.replace('\n', ' ')}" }
    fun decode(s: String): List<Step> = s.split('\n').filter { it.length > 3 }.map { l ->
        Step(l.drop(3), StepKind.entries.firstOrNull { it.name[0] == l[0] } ?: StepKind.CHECK, l[1] == '1', l[2] == '1')
    }

    data class Left(val event: Event, val index: Int)
    /** 지난 7일 안에 못 끝낸 줄. 가까운 날부터 넷 */
    fun leftovers(events: List<Event>, today: LocalDate): List<Left> =
        events.filter { !it.allDay && it.day < today && it.day >= today.minusDays(7) }.sortedWith(compareByDescending<Event> { it.day }.thenBy { it.start })
            .flatMap { e -> e.steps.indices.filter { !e.steps[it].done && e.steps[it].kind != StepKind.DOT }.map { Left(e, it) } }.take(4)
}
