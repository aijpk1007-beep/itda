package kr.ocrnote.core.note

import kotlin.math.*

object LabFilter {
    private class Axis(start: Float) {
        var x=start
        var v=0f
        private var a=1f
        private var b=0f
        private var c=100000f
        fun euro(z:Float, rawPrev:Float, dt:Float):Float {
            fun alpha(hz:Float)=1f/(1f+1f/(6.283185f*hz*dt))
            v+=alpha(2f)*((z-rawPrev)/dt-v)
            x+=alpha(8f+.055f*abs(v))*(z-x)
            return x
        }
        // Constant velocity Kalman model with random acceleration in dp/s²
        fun kalman(z:Float,t:Float):Float {
            val q=4000000f*t*t
            val aa=a+2*t*b+t*t*(c+q*.25f)
            val bb=b+t*(c+q*.5f)
            val innovation=aa+.45f
            val residual=z-(x+t*v)
            x+=t*v+aa/innovation*residual
            v+=bb/innovation*residual
            a=aa*.45f/innovation
            b=bb*.45f/innovation
            c=max(0f,c+q-bb*bb/innovation)
            return x
        }
    }

    fun run(src:List<InkPoint>,mode:Int,low:Float=0f,high:Float=1f,strength:Float=.65f):List<InkPoint> {
        val s=strength.coerceIn(0f,1f)
        if(mode==0 || s==0f || src.isEmpty()) return src
        if(mode==6) {
            if(high-low<.08f) return src
            return src.map {
                val p=.12f+.76f*((it.pressure-low)/(high-low)).coerceIn(0f,1f)
                it.copy(pressure=it.pressure+s*(p-it.pressure))
            }
        }
        if(src.size<4) return src
        val data=if(mode==5) run(src,1,strength=s*.72f) else src
        var ax=Axis(data.first().x)
        var ay=Axis(data.first().y)
        return data.mapIndexed { i,p ->
            if(i==0 || i==data.lastIndex) return@mapIndexed p
            val l=data[i-1]
            val r=data[i+1]
            val u=hypot(p.x-l.x,p.y-l.y)
            val v=hypot(r.x-p.x,r.y-p.y)
            val cos=((p.x-l.x)*(r.x-p.x)+(p.y-l.y)*(r.y-p.y))/max(.000001f,u*v)
            if(p.dt !in 1..32 || r.dt !in 1..32 || min(u,v)<.001f || max(u,v)>18f || cos<=.15f) {
                ax=Axis(p.x)
                ay=Axis(p.y)
                return@mapIndexed src[i]
            }
            val t=p.dt*.001f
            val f=u/(u+v)
            fun value(axis:Axis,coord:(InkPoint)->Float):Float {
                val a=coord(l)
                val z=coord(p)
                val b=coord(r)
                return when(mode) {
                    1 -> axis.euro(z,a,t)
                    2 -> axis.kalman(z,t)
                    3 -> {
                        // Catmull-Rom segment between adjacent anchors, evaluated at the omitted sample
                        val h=if(i>=2 && l.dt in 1..32) coord(data[i-2]) else 2*a-z
                        val k=if(i+2<data.size && data[i+2].dt in 1..32) coord(data[i+2]) else 2*b-z
                        a+.5f*f*((b-h)+f*((2*h-5*a+4*b-k)+f*(3*(a-b)+k-h)))
                    }
                    // Quadratic Bezier, local chord-length parameter
                    else -> (1-f)*(1-f)*a+2*f*(1-f)*z+f*f*b
                }
            }
            val dx=value(ax){it.x}-p.x
            val dy=value(ay){it.y}-p.y
            val weight=s*((cos-.15f)/.65f).coerceIn(0f,1f)*
                min(1f,1.45f/max(.00001f,hypot(dx,dy)))
            p.copy(x=p.x+weight*dx,y=p.y+weight*dy)
        }
    }

    fun range(points: List<InkPoint>): Pair<Float,Float>? {
        val p = points.map { it.pressure }.filter { it.isFinite() && it > 0f }.sorted()
        if (p.size < 16) return null
        val lo = p[p.size/20]
        val hi = p[p.lastIndex-p.size/20]
        return if (hi-lo >= .08f) lo to hi else null
    }
}
