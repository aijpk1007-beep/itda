package kr.itda.core

import java.io.File
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class PlainTest {
    private val l = readPlain(File("../app/src/main/assets/scene/plain.txt").readText())
    @Test fun `그림 없는 명소를 빠짐없이 읽는다`() { assertTrue(l.size > 11000); assertEquals(l.size, l.map { it.scene.key }.toSet().size); assertTrue(l.all { it.scene.plain && it.scene.name.isNotBlank() && it.kind.isNotBlank() && it.scene.lat!! in 33.0..38.7 && it.scene.lon!! in 124.0..132.0 })
        val zones = l.map { it.scene.zone(false) }.toSet(); assertEquals((CITIES + DOS).toSet(), zones); assertTrue(l.filter { it.scene.region != "세종" }.all { it.scene.town.isNotEmpty() && "광역시" !in it.scene.town }) }
    @Test fun `앱에 그림이 있는 명소와 겹치지 않는다`() { val built = readScenes(File("../app/src/main/assets/scene/index.txt").readText()).filter { it.lat != null }; val by = l.groupBy { it.scene.name }; assertTrue(built.none { b -> by[b.name].orEmpty().any { apart(b.lat!!, b.lon!!, it.scene.lat!!, it.scene.lon!!) < 2 } }) }
    @Test fun `칸마다 하나만 남긴다`() { val p = listOf(1f to 1f, 2f to 3f, 11f to 1f, -1f to 1f); assertEquals(3, thin(p, 10f, { it.first }, { it.second }).size); assertEquals(4, thin(p, 0f, { it.first }, { it.second }).size) }

    @Test fun `그림 없는 곳은 150m 안에서 가장 가까운 곳이고 적은 곳은 300m까지다`() { fun at(k: String, m: Int) = plainScene(PLAIN + k, k, "부산 중구", 35.1 + m / 111200.0, 129.0)
        val a = at("가", 0); val b = at("나", 400); val m = BareMap(listOf(a, b)); 
        fun find(x: BareMap, d: Int) = x.near(35.1 + d / 111200.0, 129.0)
        assertEquals("가" to 20, find(m, 20)!!.let { it.first.name to it.third }); assertNull(find(m, 200)); assertEquals("나", find(m, 300)!!.first.name); assertEquals("가", find(BareMap(listOf(b), listOf(a)), 200)!!.first.name)
        val c = at("다", 30); assertEquals("다", find(BareMap(listOf(a, c)), 10)!!.second!!.name); assertNull(find(BareMap(listOf(a, at("라", 100))), 10)!!.second)
        fun g(l: List<Long>) = Guess("x", l.map { Visit(it, 1) }, false, false)
        assertTrue(g((0L..5L).map { it * 20 }).daily()); assertFalse(g((0L..5L).toList()).daily()); assertFalse(g(listOf(0L, 40, 80)).daily()) }
}
