package kr.itda.inktest

/** 써 볼 말. 받침, 겹받침, 숫자, 영어가 섞이게 골랐다. 마지막 빈 말은 마음대로 쓰는 칸이다 */
internal val prompts = listOf(
    "손인식", "손인식 테스트", "스마트 선", "오늘 할 일", "내일 병원 예약", "회의 오후 3시", "읽고 밑줄 긋기",
    "전기 분야 정리", "12월 26일 토요일", "닭볶음탕 재료", "PDF 3쪽 다시 보기", "값이 없으면 확인", "",
)

/** 띄어쓰기는 빼고 몇 퍼센트나 맞게 읽었는지. 찾기에서는 띄어쓰기를 따지지 않는다 */
internal fun score(want: String, got: String): Int {
    val a = want.filterNot(Char::isWhitespace).lowercase(); val b = got.filterNot(Char::isWhitespace).lowercase()
    if (a.isEmpty() || b.isEmpty()) return 0
    var row = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val next = IntArray(b.length + 1); next[0] = i + 1
        for (j in b.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
        row = next
    }
    return 100 - 100 * row[b.length] / maxOf(a.length, b.length)
}
