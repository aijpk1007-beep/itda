package kr.itda.sync

import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VaultTest {
    private fun Vault.shut(name: String, body: ByteArray, head: String = "머리") = ByteArrayOutputStream().also { seal(name, head.toByteArray(), body.inputStream(), it) }.toByteArray()
    private fun Vault.read(name: String, b: ByteArray) = ByteArrayOutputStream().also { open(name, b.inputStream(), it) }.toByteArray()
    private fun refuses(f: () -> Unit) = try { f(); fail("열렸다") } catch (e: Locked) { }

    @Test fun `어떤 크기든 잠갔다 열면 같다`() { val (v) = Vault.make("비밀번호 여덟", 1000)
        for (n in listOf(0, 1, Vault.FRAME - 1, Vault.FRAME, Vault.FRAME + 1, Vault.FRAME * 3)) { val b = ByteArray(n) { (it * 31).toByte() }; val s = v.shut("a", b); assertArrayEquals("$n", b, v.read("a", s)); assertEquals("머리", String(v.head("a", s.copyOf(200).inputStream()))) } }

    @Test fun `다른 기기에서 같은 비밀번호로 연다`() { val (v, h) = Vault.make("가나다라 1234", 1000); val s = v.shut("a", "안녕".toByteArray())
        val w = Vault.open(Vault.Head.of(h.json()), java.text.Normalizer.normalize("가나다라 1234", java.text.Normalizer.Form.NFD)); assertEquals("안녕", String(w.read("a", s))); assertEquals(v.name("x"), w.name("x")); assertNotEquals(v.name("x"), v.name("y"))
        refuses { Vault.open(h, "가나다라 1235") }
        val n = Vault.again(w, "새 비밀번호", 1000); assertEquals("안녕", String(Vault.open(n, "새 비밀번호").read("a", s))); refuses { Vault.open(n, "가나다라 1234") } }

    @Test fun `고치거나 자르거나 이름을 바꾼 파일은 열리지 않는다`() { val (v) = Vault.make("password", 1000); val s = v.shut("a", ByteArray(Vault.FRAME * 2 + 5) { 7 })
        for (i in listOf(0, 10, 30, 90, s.size / 2, s.size - 1)) refuses { v.read("a", s.copyOf().also { it[i] = (it[i] + 1).toByte() }) }
        val frame = 4 + Vault.FRAME + 16; val head = 20 + 4 + "머리".toByteArray().size + 16
        for (n in listOf(s.size - 1, head + frame, head + frame * 2, head, 10)) refuses { v.read("a", s.copyOf(n)) }
        refuses { v.read("b", s) }; refuses { Vault.make("password", 1000).first.read("a", s) }; refuses { v.read("a", s + 0) } }

    @Test fun `잠근 것에는 글이 보이지 않고 같은 것도 매번 다르다`() { val (v, h) = Vault.make("password", 1000); val a = v.shut("a", "비밀 메모".toByteArray(), "제목"); val b = v.shut("a", "비밀 메모".toByteArray(), "제목")
        assertFalse(String(a).contains("비밀")); assertFalse(String(a).contains("제목")); assertFalse(a.contentEquals(b)); assertFalse(h.json().contains("password")) }
}
