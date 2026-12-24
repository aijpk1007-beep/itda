package kr.itda.core

/**
 * 이름 앞에 붙이는 이모지. 따로 저장하지 않고 이름의 맨 앞에 "⚡ 전기 공부"처럼 적는다.
 * 그래서 달력, 위젯, 알림, 백업 어디서나 이름과 함께 다닌다.
 */
private const val PICTURES = "⌚⌛⏩⏪⏫⏬⏰⏳◽◾☔☕♈♉♊♋♌♍♎♏♐♑♒♓♿⚓⚡⚪⚫⚽⚾⛄⛅⛎⛔⛪⛲⛳⛵⛺⛽✅✊✋✨❌❎❓❔❕❗➕➖➗➰➿⬛⬜⭐⭕"
private const val AS_PICTURE = 0xFE0F
private const val JOINER = 0x200D

private fun String.at(i: Int) = if (i < length) codePointAt(i) else -1
private fun region(c: Int) = c in 0x1F1E6..0x1F1FF

/** 맨 앞 이모지 하나의 길이. 이모지로 시작하지 않으면 0 */
private fun String.head(): Int {
    fun one(i: Int): Int {
        val c = at(i); if (c < 0) return i
        var n = i + Character.charCount(c)
        if (c in '0'.code..'9'.code || c == '#'.code || c == '*'.code) {
            if (at(n) == AS_PICTURE) n++
            return if (at(n) == 0x20E3) n + 1 else i
        }
        if (region(c)) return if (region(at(n))) n + 2 else i
        if (c !in 0x1F000..0x1FAFF && at(n) != AS_PICTURE && (c > 0xFFFF || c.toChar() !in PICTURES)) return i
        while (at(n) == AS_PICTURE || at(n) in 0x1F3FB..0x1F3FF || at(n) in 0xE0020..0xE007F) n += Character.charCount(at(n))
        return n
    }
    var n = one(0)
    while (n > 0 && at(n) == JOINER) {
        // 남녀 표시처럼 이어 붙은 조각은 그림 표시가 없을 때도 있다
        val c = at(n + 1); if (c < 0x2000) break
        val m = one(n + 1); n = if (m > n + 1) m else n + 1 + Character.charCount(c)
    }
    return n
}

/** 이름 앞의 이모지. 없으면 빈 글 */
fun emojiOf(name: String): String = name.take(name.head())

/** 이모지를 뺀 이름 */
fun withoutEmoji(name: String): String = name.head().let { if (it == 0) name else name.drop(it).trimStart() }

/** 이모지를 바꾸거나 뗀다([emoji]가 비었을 때) */
fun withEmoji(emoji: String, name: String): String = withoutEmoji(name).let { if (emoji.isEmpty()) it else if (it.isEmpty()) emoji else "$emoji $it" }
