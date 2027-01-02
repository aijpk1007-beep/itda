package kr.itda

import kr.itda.data.HomeKind
import kr.itda.data.HomeLay
import kr.itda.data.HomePart
import kr.itda.data.HomePart.*
import kr.itda.data.ViewPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Home의 칸: 차례, 빼고 넣기, 저장 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HomeLayTest {
    private val c: android.content.Context get() = RuntimeEnvironment.getApplication()
    private fun file() = c.getSharedPreferences("view", 0)
    @Test fun `틀은 겹치는 칸이 없고 적었다 읽어도 같다`() { for (k in HomeKind.entries) for (wide in listOf(false, true)) { val l = k.lay(wide); assertEquals(k, l.kind); assertEquals(if (wide) 2 else 1, l.cols.size); assertEquals(l.all.toSet().size, l.all.size); assertEquals(l, HomeLay.read(l.text(), wide)); assertTrue(l.big.all { it.sized && it in l.all }) } }
    @Test fun `옮기고 빼고 넣는다`() { val a = HomeKind.MIX.lay(true); val b = a.move(TODO, 1, 1); assertEquals(listOf(MEMO, PLAN), b.cols[0]); assertEquals(listOf(WAYS, TODO, STUDY, TIES, NEXT), b.cols[1]); assertNull(b.kind); assertEquals(a, b.move(TODO, 0, 9)); assertEquals(listOf(PLAN, MEMO, TODO), a.move(MEMO, 0, 1).cols[0])
        val d = a.size(PLAN).drop(PLAN); assertTrue(PLAN in d.spare && d.big.isEmpty()); assertEquals(PLAN, d.add(PLAN).cols[1].last()); assertEquals(a, a.add(MEMO)) }
    @Test fun `모르는 칸은 버리고 줄 수가 다르면 읽지 않는다`() { assertEquals(listOf(MEMO, TODO), HomeLay.read("MEMO,WHAT,TODO+,MEMO", false)!!.all); assertTrue(HomeLay.read("TODO+", false)!!.big.isEmpty()); assertNull(HomeLay.read("MEMO", true)); assertEquals(emptyList<HomePart>(), HomeLay.read("|", true)!!.all) }
    @Test fun `전에 끈 칸은 빠진 채로 시작하고 꾸민 것은 백업에 들어간다`() { file().edit().putString("homeOff", "STUDY,LEFT,STAR").commit(); val p = ViewPrefs.load(c); assertEquals(HomeKind.MIX.lay(false).drop(STUDY), p.homePhone); assertEquals(HomeKind.MIX.lay(true).drop(STUDY), p.homeWide)
        p.copy(homePhone = HomeKind.TRIP.lay(false)).save(c); assertEquals(HomeKind.TRIP, ViewPrefs.load(c).homePhone.kind); val kept = ViewPrefs.dump(c); ViewPrefs.load(c).copy(homePhone = HomeKind.NOTE.lay(false)).save(c); ViewPrefs.fill(c, kept); assertEquals(HomeKind.TRIP, ViewPrefs.load(c).homePhone.kind)
        assertTrue("기기끼리는 맞추지 않는다", kr.itda.sync.Rows.HERE.containsAll(listOf("homePhone", "homeWide"))) }
    @Test fun `처음에는 복합파다`() { assertEquals(HomeKind.MIX, ViewPrefs.load(c).homePhone.kind); assertEquals(HomeKind.MIX, ViewPrefs.load(c).homeWide.kind) }
}
