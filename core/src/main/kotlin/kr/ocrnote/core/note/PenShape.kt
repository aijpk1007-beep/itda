package kr.ocrnote.core.note

import kotlin.math.*

object PenShape {
    data class Node(val x:Float,val y:Float,val radius:Float)
    fun build(p:List<InkPoint>, strength:Float):List<Node> {
        if(p.isEmpty()) return emptyList()
        val s=strength.coerceIn(0f,1f)
        val dist=FloatArray(p.size)
        for(i in 1 until p.size) dist[i]=dist[i-1]+hypot(p[i].x-p[i-1].x,p[i].y-p[i-1].y)
        val length=dist.last()
        val reach=min(4f+8f*s,length*.36f)
        var pressure=p.first().pressure
        var speed=0f
        var left=0
        var right=0
        return p.mapIndexed { i,q ->
            while(left<i && dist[i]-dist[left]>reach) left++
            while(right<p.lastIndex && dist[right+1]-dist[i]<=reach) right++
            val a=p[left]
            val b=p[right]
            val u=dist[i]-dist[left]
            val v=dist[right]-dist[i]
            var x=q.x
            var y=q.y
            if(min(u,v)>.2f && length>5f) {
                val ax=q.x-a.x
                val ay=q.y-a.y
                val bx=b.x-q.x
                val by=b.y-q.y
                val cos=(ax*bx+ay*by)/max(.001f,hypot(ax,ay)*hypot(bx,by))
                // Preserve a sharp turn, reduce broad bends less than local wobble.
                val w=s*((cos-.25f)/.58f).coerceIn(0f,1f)
                var sx=0f
                var sy=0f
                var total=0f
                val span=min(u,v)
                for(j in max(left,i-48)..min(right,i+48)) {
                    val weight=max(0f,1f-abs(dist[j]-dist[i])/span)
                    sx+=(p[j].x-q.x)*weight
                    sy+=(p[j].y-q.y)*weight
                    total+=weight
                }
                val dx=.75f*sx/total+.25f*(bx*u-ax*v)/(u+v)
                val dy=.75f*sy/total+.25f*(by*u-ay*v)/(u+v)
                val gain=w*min(1f,2.8f/max(.001f,hypot(dx,dy)))
                x+=gain*dx
                y+=gain*dy
            }
            if(i>0) {
                val step=dist[i]-dist[i-1]
                val dt=q.dt.coerceIn(1,80).toFloat()
                speed+=(min(2f,step/dt)-speed)*dt/(dt+24f)
                pressure+=(q.pressure-pressure)*dt/(dt+18f)
            }
            val start=(dist[i]/5f).coerceAtMost(1f)
            val end=((length-dist[i])/8f).coerceAtMost(1f)
            val taper=if(length<6f) 1f else (.64f+.36f*start)*(.32f+.68f*end)
            val width=(1.15f+.95f*(pressure.coerceIn(0f,1f)-.4f)-.28f*speed).coerceIn(.66f,1.65f)
            Node(x,y,1.075f*(1f-s+s*width*taper))
        }
    }
}
