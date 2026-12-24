package kr.itda.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EmojiTest {
    private fun check(name: String, emoji: String, rest: String) { assertEquals(emoji, emojiOf(name)); assertEquals(rest, withoutEmoji(name)) }

    @Test fun `이름 앞의 이모지를 나눈다`() {
        check("⚡ 전기 공부", "⚡", "전기 공부"); check("✈️ 여행", "✈️", "여행"); check("📚공부", "📚", "공부"); check("🧯", "🧯", "")
        check("👨‍👩‍👧‍👦 가족", "👨‍👩‍👧‍👦", "가족"); check("👍🏽 좋아", "👍🏽", "좋아"); check("🇰🇷 한국", "🇰🇷", "한국"); check("1️⃣ 첫째", "1️⃣", "첫째")
        check("🤷‍♀️ 몰라", "🤷‍♀️", "몰라"); check("🏴󠁧󠁢󠁥󠁮󠁧󠁿 잉글랜드", "🏴󠁧󠁢󠁥󠁮󠁧󠁿", "잉글랜드")
    }

    @Test fun `글자와 특수문자는 이모지가 아니다`() {
        for (s in listOf("", "전기 공부", "3번 문제", "★ 중요", "※ 참고", "→ 다음", "#태그", "①번", "ABC")) check(s, "", s)
    }

    @Test fun `바꾸고 뗀다`() {
        assertEquals("🌊 부산 여행", withEmoji("🌊", "부산 여행")); assertEquals("🌊 부산 여행", withEmoji("🌊", "⚡ 부산 여행"))
        assertEquals("부산 여행", withEmoji("", "🌊 부산 여행")); assertEquals("🌊", withEmoji("🌊", ""))
    }
}
