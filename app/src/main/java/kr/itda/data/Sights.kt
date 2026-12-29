package kr.itda.data

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/** 내가 넣은 명소의 그림을 두는 곳 */
fun sightDir(c: Context) = File(c.filesDir, "sights")

/**
 * 사진에서 하늘과 땅을 나눈다. 맨 윗줄에서 비슷한 빛깔을 따라 내려가며 하늘을 찾는다.
 * 땅의 꼴과, 땅이 시작하는 높이(0에서 1)를 준다. 하늘이 뚜렷하지 않으면 모두 땅이고 높이는 null이다
 */
fun landOf(pic: Bitmap): Pair<Bitmap, Float?> {
    val w = 300; val h = 100; val px = IntArray(w * h); Bitmap.createScaledBitmap(pic, w, h, true).getPixels(px, 0, w, 0, 0, w, h)
    fun r(i: Int) = (px[i] shr 16) and 255
    fun g(i: Int) = (px[i] shr 8) and 255
    fun b(i: Int) = px[i] and 255
    fun apart(i: Int, j: Int) = max(abs(r(i) - r(j)), max(abs(g(i) - g(j)), abs(b(i) - b(j))))
    // 파랗거나 아주 밝은 곳만 하늘이 될 수 있다. 나무와 산은 여기서 걸러진다
    fun may(i: Int) = b(i) >= g(i) - 4 && b(i) >= r(i) - 6 && b(i) > 110 && (b(i) > r(i) + 14 || r(i) > 175)
    val sky = BooleanArray(w * h); val go = ArrayDeque<Int>(); for (x in 0 until w) if (may(x)) { sky[x] = true; go += x }
    while (go.isNotEmpty()) { val i = go.removeFirst(); val x = i % w; for (j in intArrayOf(if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, i + w, i - w)) if (j in px.indices && !sky[j] && may(j) && apart(i, j) < 20) { sky[j] = true; go += j } }
    val clear = (0 until w).count { sky[it] } > w * .7f && sky.count { it } > w * h * .2f
    val a = IntArray(w * h) { if (clear && sky[it]) 0 else -1 }; val small = Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888); val full = Bitmap.createScaledBitmap(small, 1500, 500, true)
    val line = if (!clear) null else (0 until w / 2).map { x -> (0 until h).firstOrNull { !sky[it * w + x] } ?: h }.sorted().let { it[it.size / 2] / h.toFloat() }.coerceIn(.35f, .85f)
    return full.extractAlpha() to line
}
