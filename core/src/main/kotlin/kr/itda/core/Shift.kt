package kr.itda.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 근무. 시각은 그날 0시부터 센 분이고, 야간의 끝은 다음 날이라 1440을 넘는다 */
enum class Shift(val label: String, val start: Int, val end: Int) {
    DAY("주간", 8 * 60, 17 * 60),
    NIGHT("야간", 17 * 60, 32 * 60),
    OFF("비번", 0, 0);

    val works: Boolean get() = this != OFF
    val title: String get() = if (works) "${label}근무" else label
}

/** 주간, 야간, 비번이 사흘마다 되풀이된다. [anchor]는 주간근무인 날 하루다 */
data class ShiftCycle(val anchor: LocalDate) {
    fun on(day: LocalDate): Shift = Shift.entries[Math.floorMod(ChronoUnit.DAYS.between(anchor, day), 3L).toInt()]

    /** 그날 시간표에 칠할 근무 구간. 어제 야간은 오늘 아침까지 이어진다 */
    fun spans(day: LocalDate): List<ShiftSpan> = buildList {
        if (on(day.minusDays(1)) == Shift.NIGHT) add(ShiftSpan(Shift.NIGHT, 0, Shift.NIGHT.end - DAY_MINUTES))
        val today = on(day)
        if (today.works) add(ShiftSpan(today, today.start, minOf(today.end, DAY_MINUTES)))
    }

    companion object {
        /** [day]의 근무가 [shift]일 때의 주기 */
        fun from(day: LocalDate, shift: Shift) = ShiftCycle(day.minusDays(shift.ordinal.toLong()))
    }
}

data class ShiftSpan(val shift: Shift, val start: Int, val end: Int)
