package kr.ocrnote.core.note

import kotlin.math.*

/** Local to Pen Lab. All distances use 1/160 inch logical screen units (dp). */
object LabFilter {
    private fun gap(a: InkPoint, b: InkPoint) = hypot(a.x - b.x, a.y - b.y)

    /** Mild speed-dependent low-pass, bounded in paper space. C also smooths
     * the interior of a stroke symmetrically, protecting corners and dots. */
    fun run(src: List<InkPoint>, mode: Int, low: Float = 0f, high: Float = 1f): List<InkPoint> {
        if (mode == 0 || src.isEmpty()) return src
        if (mode == 3) {
            if (low == 0f && high == 1f) return src
            if (high - low < .08f) return src
            return src.map { it.copy(pressure = (.12f + .76f *
                ((it.pressure - low) / (high - low)).coerceIn(0f, 1f)).coerceIn(0f, 1f)) }
        }
        if (src.size < 4) return src
        val out = ArrayList<InkPoint>(src.size)
        var speed = 0f
        for ((i,p) in src.withIndex()) {
            if (i == 0 || i == src.lastIndex || p.dt !in 1..32 || src[i+1].dt !in 1..32) {
                speed = 0f
                out.add(p)
                continue
            }
            val l = src[i-1]
            val r = src[i+1]
            val u = gap(l,p)
            val v = gap(p,r)
            if (min(u,v) < .001f || max(u,v) > 18f) {
                out.add(p)
                continue
            }
            val cos = ((p.x-l.x)*(r.x-p.x)+(p.y-l.y)*(r.y-p.y))/(u*v)
            val blend = ((cos-.25f)/.65f).coerceIn(0f,1f)
            val dt = p.dt * .001f
            speed += (u/dt - speed) * (dt/(dt+.025f))
            val cutoff = 15f + .07f*speed
            val lag = 1f/(1f+6.283185f*cutoff*dt)
            val prev = out.last()
            val dx = if (mode == 1) (prev.x-p.x)*lag else
                ((l.x-p.x)*v+(r.x-p.x)*u)/(u+v)*.78f
            val dy = if (mode == 1) (prev.y-p.y)*lag else
                ((l.y-p.y)*v+(r.y-p.y)*u)/(u+v)*.78f
            val k = blend * min(1f,(if (mode == 1) .65f else .95f)/max(.001f,hypot(dx,dy)))
            out.add(p.copy(x=p.x+dx*k,y=p.y+dy*k))
        }
        return out
    }

    fun range(points: List<InkPoint>): Pair<Float,Float>? {
        val p = points.map { it.pressure }.filter { it.isFinite() && it > 0f }.sorted()
        if (p.size < 16) return null
        val lo = p[p.size/20]
        val hi = p[p.lastIndex-p.size/20]
        return if (hi-lo >= .08f) lo to hi else null
    }
}
