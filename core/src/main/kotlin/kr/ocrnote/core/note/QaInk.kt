package kr.ocrnote.core.note

import kotlin.math.*

object QaInk {
    fun path(k:Int,n:Int=96) = List(n) { i ->
        val u=i.toFloat()/max(1,n-1)
        val a=6.283185f*u
        val x=when(k) { 1->110f+76f*cos(a); 2->20f+min(u,.5f)*300; 3->100f; else->16+200*u }
        val y=when(k) { 1->110f+76f*sin(a); 2->30f+max(0f,u-.5f)*300; 3->20f+180*u; 4->100f; else->110f+34*sin(a*3) }
        InkPoint(x,y,u,if(i==0) 0 else listOf(1,4,8,16,32)[i%5],1.5f*u)
    }
    fun edge(n:Nib):Boolean {
        val a=InkPoint(0f,0f,1f,0,1.5f)
        val b=InkPoint(100f,0f,1f,1000,1.5f)
        val radius=n.diameter(10f,100,a,b)/2
        val p=InkPoint(50f,radius*.99f+1f)
        val ink=InkPoints(listOf(a,b),100,nib=n)
        return eraseInk(ink,10f,p,p,1f,true)?.isEmpty()==true
    }
    fun run(emit:(String,Boolean,Long)->Unit) {
        fun probe(name:String, block:()->Unit) {
            val start=System.nanoTime()
            val ok=runCatching { block() }.isSuccess
            emit(name,ok,(System.nanoTime()-start)/1000)
        }
        for(n in Nib.entries) for(s in listOf(0,50,100)) {
            probe("필압·기울기 / "+n.label+" "+s) {
                var prev=0f
                for(i in 0..100) {
                    val v=n.response(i/100f,s)
                    check(v in .08f..2f && v>=prev)
                    if(n==Nib.BALL || s==0) check(v==1f)
                    prev=v
                    check(n.spread(1.5f*i/100) in 1f..2.5f)
                }
            }
            probe("저장 왕복 / "+n.label+" "+s) {
                for(k in 0..4) for(style in LineStyle.entries) {
                    val v=InkPoints(path(k),s,style,nib=n,smoothing=s)
                    check(decodeInk(encodeInk(v))==v)
                }
            }
        }
        probe("예측 거리·정지·시간 경계") {
            val a=InkPoint(0f,0f)
            for(dt in 0..40) for(i in 0..100) {
                val b=InkPoint(i*.1f,0f,.8f,dt)
                val v=b.predictFrom(a)
                if(dt !in 1..24 || i<2) check(v==null)
                else check(v!=null && v.x-b.x in 0f..3.001f && v.pressure==b.pressure)
            }
        }
        probe("안정화·짧은 획·반복점") {
            for(s in 0..100) {
                var last:InkPoint?=null
                for(p in path(0)+path(1)+List(16){ InkPoint(1f,1f) }) {
                    val q=stabilize(last,p,s)
                    check(q.x.isFinite() && q.y.isFinite() && q.copy(x=p.x,y=p.y)==p)
                    if(s==0 || last==null) check(q==p)
                    last=q
                }
            }
        }
        probe("올가미 통과·안쪽·바깥") {
            val box=Lasso(listOf(InkPoint(0f,0f),InkPoint(100f,0f),InkPoint(100f,100f),InkPoint(0f,100f)))
            fun line(a:Float,b:Float)=InkPoints(listOf(InkPoint(a,50f),InkPoint(b,50f)))
            check(box.selects(line(3f,90f)) && box.touches(line(-50f,150f)) && !box.touches(line(110f,130f)))
        }
        probe("손상된 압축 데이터 거부") {
            val raw=encodeInk(InkPoints(path(1)))
            check(runCatching { decodeInk(raw.copyOf(raw.size/2)) }.isFailure)
        }
        for(count in listOf(1000,5000,10000)) probe("지우개 후보 검사 "+count+"획") {
            val page=List(count){i-> InkPoints(listOf(InkPoint(0f,i*10f),InkPoint(200f,i*10f))) }
            val p=InkPoint(100f,100f)
            check(page.count { eraseInk(it,2f,p,p,2f,true)!=null }==1)
            check(eraseInk(page[10],2f,p,p,2f,false)?.size==2)
            check(eraseInk(page[10],2f,p,p,2f,true)?.isEmpty()==true)
        }
        for(size in listOf(1,2,1000,10000,100000)) probe("단일 획 저장 복원 "+size+"점") {
            val v=InkPoints(path(0,size),nib=Nib.FOUNTAIN)
            check(decodeInk(encodeInk(v))==v)
        }
    }
}
