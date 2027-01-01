package kr.itda.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** 해와 달이 그림에서 다니는 길. 가로는 [from]에서 [to]까지(그림 폭이 1), [low]는 가장 높을 때 덜 올라가는 만큼, [bend]가 작을수록 낮게 떴을 때도 높이 보이고, [size]는 크기의 배수다 */
data class SkyWay(val from: Float = .47f, val to: Float = .69f, val low: Float = 0f, val bend: Float = .52f, val size: Float = 1f)

/** 해와 달의 반지름(그림 높이가 1) */
const val ORB = .063f
/** 뜨고 질 때는 산과 건물 뒤에 있어도 된다. 이 높이(도)보다 위에서만 가려졌는지 본다 */
private const val HIGH = 12.0
private val PATH: List<Pair<Float, Double>> = listOf(30.0, 55.0, 76.0).flatMap { top -> listOf(.15, .3, .5, .7, .85).map { it to top * sin(PI * it) } }.filter { it.second >= HIGH }.map { (x, a) -> x.toFloat() to sin(a * PI / 180) }

/**
 * 해와 달이 가려지지 않는 길. [land]는 땅이 있는 곳의 짙기(0에서 1)이고 가로 [w]칸, 세로 [h]줄이다.
 * 원래 길에서 넷에 셋이 보이면 그대로 두고, 아니면 가까운 빈 하늘로 옮긴다. 빈 하늘이 없는 숲이나 골목은 그대로 둔다. 날짜 글자가 있는 왼쪽으로는 가지 않는다
 */
fun skyWay(land: FloatArray, w: Int, h: Int, line: Float, top: Float = .13f): SkyWay {
    val sum = FloatArray((w + 1) * (h + 1)); for (y in 0 until h) { var r = 0f; for (x in 0 until w) { r += land[y * w + x]; sum[(y + 1) * (w + 1) + x + 1] = sum[y * (w + 1) + x + 1] + r } }
    fun seen(x: Float, y: Float, r: Float): Float { val k = r * h * .8f; val a = (x * w - k).roundToInt().coerceIn(0, w); val b = (x * w + k).roundToInt().coerceIn(0, w); val c = (y * h - k).roundToInt().coerceIn(0, h); val d = (y * h + k).roundToInt().coerceIn(0, h)
        return if (b <= a || d <= c) 0f else 1 - (sum[d * (w + 1) + b] - sum[c * (w + 1) + b] - sum[d * (w + 1) + a] + sum[c * (w + 1) + a]) / ((b - a) * (d - c)) }
    fun score(s: SkyWay): Float { var t = 0f; for ((x, a) in PATH) t += min(1f, seen(s.from + (s.to - s.from) * x, line - (line - top - s.low) * a.pow(s.bend.toDouble()).toFloat(), ORB * s.size) / .85f); return t / PATH.size }
    val was = SkyWay(); val now = score(was); if (now >= .75f) return was
    var best = was; var most = now
    for (size in listOf(1f, .72f)) for (wide in listOf(.22f, .15f, .09f, .05f)) { var c = .44f + wide / 2; while (c <= .95f - wide / 2) { for (low in listOf(0f, .04f)) for (bend in listOf(.52f, .35f, .2f)) { val s = SkyWay(c - wide / 2, c + wide / 2, low, bend, size)
        val q = score(s) - (if (size < 1) .06f else 0f) - .35f * abs(c - .58f) - .25f * (.22f - wide) - .25f * (.52f - bend); if (q > most + .05f) { most = q; best = s } }; c += .02f } }
    return best
}
