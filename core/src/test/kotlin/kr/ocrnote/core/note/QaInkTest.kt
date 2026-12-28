package kr.ocrnote.core.note
import org.junit.jupiter.api.Test
class QaInkTest {
    @Test fun matrix() {
        val failed=mutableListOf<String>()
        var count=0
        QaInk.run { name,ok,_ -> count++; if(!ok) failed+=name }
        check(count>=66 && failed.isEmpty()) { "$count / $failed" }
    }
}
