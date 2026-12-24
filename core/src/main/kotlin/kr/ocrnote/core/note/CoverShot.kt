package kr.ocrnote.core.note

import kotlin.math.roundToInt

/** 사진 표지에서 사진이 놓이는 모양. 네모와 동그라미는 흰 표지 가운데에 놓인다 */
enum class CoverShape(val code: Char, val label: String) { FULL('f', "꽉 차게"), SQUARE('s', "네모"), CIRCLE('c', "동그라미") }

/**
 * 사진 표지 한 장. 사진은 통째로 두고 보일 자리만 적어서 나중에 다시 고를 수 있다.
 * [x], [y]는 틀 한가운데에 오는 사진 속 자리(0~1), [zoom]은 틀을 꽉 채운 크기의 몇 배인가, [line]은 왼쪽 줄 색이다.
 * 글로는 `photo:길이름|모양,x,y,배율,색`이다. 뒤가 없으면 예전 표지이고 가운데를 꽉 차게 보인다.
 */
data class CoverShot(val source: String, val shape: CoverShape = CoverShape.FULL, val x: Float = .5f, val y: Float = .5f, val zoom: Float = 1f, val line: Int? = null) {
    val saved get() = source.startsWith(PHOTO)
    /** 앱 안의 파일. 아직 저장하지 않은 사진이면 없다 */
    val path get() = source.takeIf { saved }?.removePrefix(PHOTO)

    fun encode() = "$source|${shape.code},${cut(x)},${cut(y)},${cut(zoom)},${line?.let { "%08x".format(it) } ?: "-"}"

    /** 가로세로가 [w], [h]인 틀에 [iw], [ih]짜리 사진을 놓는 자리. 틀을 늘 다 덮는다 */
    fun place(w: Float, h: Float, iw: Float, ih: Float): PaperBox {
        val k = maxOf(w / iw, h / ih) * zoom.coerceIn(1f, MAX)
        return PaperBox((w / 2 - x * iw * k).coerceIn(minOf(w - iw * k, 0f), 0f), (h / 2 - y * ih * k).coerceIn(minOf(h - ih * k, 0f), 0f), iw * k, ih * k)
    }

    /** 손가락으로 [dx], [dy]만큼 밀고 [by]배로 벌린 뒤. 가장자리를 넘은 만큼은 버려서 되돌릴 때 바로 따라온다 */
    fun moved(dx: Float, dy: Float, by: Float, w: Float, h: Float, iw: Float, ih: Float): CoverShot {
        val now = place(w, h, iw, ih); val next = copy(zoom = (zoom * by).coerceIn(1f, MAX))
        val cx = (w / 2 - now.x) / now.w; val cy = (h / 2 - now.y) / now.h
        val size = next.place(w, h, iw, ih)
        val b = next.copy(x = cx - dx / size.w, y = cy - dy / size.h).place(w, h, iw, ih)
        return next.copy(x = (w / 2 - b.x) / b.w, y = (h / 2 - b.y) / b.h)
    }

    companion object {
        const val PHOTO = "photo:"
        const val PENDING = "pending:"
        const val MAX = 5f
        private val tail = Regex("""\|([fsc]),([\d.]+),([\d.]+),([\d.]+),([0-9a-f]{8}|-)$""")
        private fun cut(v: Float) = ((v * 10000).roundToInt() / 10000f).toString()

        /** 사진 표지가 아니면 null */
        fun parse(key: String): CoverShot? {
            if (!key.startsWith(PHOTO) && !key.startsWith(PENDING)) return null
            val m = tail.find(key) ?: return CoverShot(key)
            val (s, x, y, z, c) = m.destructured
            return CoverShot(key.substring(0, m.range.first), CoverShape.entries.first { it.code == s[0] }, x.toFloatOrNull() ?: .5f, y.toFloatOrNull() ?: .5f, z.toFloatOrNull() ?: 1f, c.toLongOrNull(16)?.toInt())
        }

        /** 사진에서 눈에 띄는 색 하나. 넓게 흐린 하늘보다 또렷한 것을 고른다. 흰 표지의 줄에 어울리게 밝기를 맞춘다. 흑백 사진이면 회색이다 */
        fun accent(pixels: IntArray): Int {
            val sum = Array(12) { FloatArray(4) }
            for (c in pixels) {
                val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
                val top = maxOf(r, g, b); val span = top - minOf(r, g, b); if (span < .06f) continue
                val hue = when (top) { r -> ((g - b) / span + 6) % 6; g -> (b - r) / span + 2; else -> (r - g) / span + 4 }
                val a = sum[(hue * 2).toInt().coerceIn(0, 11)]; val v = span * span; a[0] += r * v; a[1] += g * v; a[2] += b * v; a[3] += v
            }
            val best = sum.maxBy { it[3] }
            if (best[3] < pixels.size * .002f) return 0xFF9AA0AA.toInt()
            var rgb = FloatArray(3) { best[it] / best[3] }
            val light = (rgb.max() + rgb.min()) / 2
            rgb = if (light > .62f) FloatArray(3) { rgb[it] * .62f / light } else if (light < .5f) FloatArray(3) { rgb[it] + (1 - rgb[it]) * (.5f - light) / (1 - light) } else rgb
            return rgb.fold(255) { a, v -> (a shl 8) or (v * 255).roundToInt().coerceIn(0, 255) }
        }
    }
}
