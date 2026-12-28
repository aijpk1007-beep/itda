package kr.ocrnote.ui.note

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.room.Room
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kr.ocrnote.data.*
import kr.ocrnote.core.note.*
import kr.itda.core.Event
import kr.itda.core.eventsOn
import kr.itda.core.Ieum
import kr.itda.core.Pan
import kr.itda.core.Pt
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.core.DeskOf
import kr.itda.core.DeskItem
import kr.itda.core.MindMap
import kr.itda.core.Twig

object QaLoad {
 fun run(c:Context, stopped:()->Boolean, emit:(String,Boolean,Long)->Unit) {
    val key="qa-"+UUID.randomUUID()
    val dir=File(c.cacheDir,key).apply{mkdirs()}
    fun test(name:String,task:()->Unit){
        if(stopped())return
        val start=System.nanoTime()
        val error=runCatching(task).exceptionOrNull()
        emit(name+(error?.let{" ["+it.javaClass.simpleName+"]"}?:""),error==null,(System.nanoTime()-start)/1000)
    }
    val doc=Document(Note(title="QA"))
    val base=doc.sheets.first()
    fun stroke(i:Int)=Stroke(id="s"+i,layerId=base.layer.id,z=i,tool=InkTool.PEN,color=Color.BLACK,width=2f,
        points=InkPoints(List(8){j->InkPoint(10f+i%100*5f+j*.45f,10f+i/100*5f,j/8f,4,.5f)},nib=Nib.entries[i%9]))
    try{
      test("노트 10000획 저장·DB 재개방 대조"){
        val batch=List(10000){stroke(it)}
        fun open()=Room.databaseBuilder(c,NoteDatabase::class.java,key).allowMainThreadQueries().build()
        val db=open()
        try{NoteStore(db,dir).save(doc.copy(sheets=listOf(base.copy(strokes=batch))),index=false)} finally {db.close()}
        val again=open()
        try{
            val read=checkNotNull(NoteStore(again,dir).load(doc.note.id)).sheets.single().strokes
            check(read.size==batch.size && read.sortedBy{it.z}==batch)
        }finally{again.close()}
      }
      test("필기 실행 취소·복원 각 100회"){
        repeat(2){
            val history=EditHistory()
            var sheet=base
            repeat(50){i->
                val e=Edit.Ink(base.page.id,base.layer.id,emptyList(),listOf(stroke(i)))
                history.record(e);sheet=e.apply(sheet,false)
            }
            val expected=sheet.strokes
            repeat(50){sheet=checkNotNull(history.take(true)).apply(sheet,true)}
            check(sheet.strokes.isEmpty() && history.take(true)==null)
            repeat(50){sheet=checkNotNull(history.take(false)).apply(sheet,false)}
            check(sheet.strokes==expected && history.take(false)==null)
        }
      }
      test("실행 취소 한도와 분기"){
        val h=EditHistory()
        fun add(i:Int)=h.record(Edit.Ink(base.page.id,base.layer.id,emptyList(),listOf(stroke(i))))
        repeat(101){add(it)}
        repeat(50){check(h.take(true)!=null)}
        check(h.take(true)==null);add(200);check(h.take(false)==null)
      }
      test("올가미 1000획 선택·좌표 이동·사본 복원"){
        val l=kr.ocrnote.core.note.Lasso(listOf(InkPoint(0f,0f),InkPoint(520f,0f),InkPoint(520f,65f),InkPoint(0f,65f)))
        val lines=List(1000){stroke(it)}
        val picked=lines.filter{l.selects(it.points)}
        check(picked.size==1000)
        val copies=picked.map{a->a.copy(id="copy"+a.id,z=a.z+1000,points=a.points.copy(samples=a.points.samples.map{it.copy(y=it.y+100)}))}
        val e=Edit.Ink(base.page.id,base.layer.id,emptyList(),copies)
        val sheet=e.apply(base.copy(strokes=lines),false)
        check(sheet.strokes.size==2000 && copies.none{l.touches(it.points)} && e.apply(sheet,true).strokes==lines)
      }
      test("무작위 2000회 지우기·재저장"){
        val random=kotlin.random.Random(741)
        repeat(2000){i->
            val ink=InkPoints(QaInk.path(i%5),i%101,nib=Nib.entries[i%9])
            val p=ink.samples[random.nextInt(ink.samples.size)]
            val q=p.copy(x=p.x+random.nextInt(-5,6))
            val parts=checkNotNull(eraseInk(ink,2f,p,q,3f,false))
            check(parts.all{it.samples.isNotEmpty() && decodeInk(encodeInk(it))==it})
            check(eraseInk(ink,2f,p,q,3f,true)?.isEmpty()==true)
        }
      }
      test("일정 10000개·120개월 조회"){
        val start=LocalDate.of(2025,1,1)
        val events=List(10000){i->Event("qa"+i,"QA",start.plusMonths((i%120).toLong()),480,540)}
        val seen=mutableSetOf<String>()
        repeat(120){i->eventsOn(start.plusMonths(i.toLong()),events).filter{it.id.startsWith("qa")}.forEach{check(seen.add(it.id))}}
        check(seen.size==events.size)
      }
      test("프로젝트 100개 × 책상 자료 100개"){
        repeat(100){j->
            var d=DeskOf()
            repeat(100){i->d=d.with(DeskItem("r"+i,i%2==0,"자료 "+i))}
            val x=Ieum("p"+j,"QA",desk=d)
            val y=Ieum.read(x.id,x.name,x.body())
            check(y.desk.items.toSet()==d.items.toSet() && y.desk.without("r0").items.size==99)
        }
      }
      test("이음판 카드 1000개·연결선 999개·마인드맵"){
        val ids=List(1000){"m"+it}
        val pan=Pan("QA",ids.associateWith{Pt(it.drop(1).toFloat()*2,100f)},ids.zipWithNext())
        val tree=Twig(ids.first(),ids.drop(1).map{Twig(it)})
        val x=Ieum("qa","QA",ids.associateWith{Thing(it,ThingKind.MEMO,"카드 "+it)},listOf(pan),MindMap(tree))
        val y=Ieum.read(x.id,x.name,x.body())
        check(y.things.size==1000 && y.pans.first().spots==pan.spots && y.pans.first().lines==pan.lines && y.map?.tree==tree)
      }
      test("PDF 500쪽 생성·순차 렌더·역방향 표본"){
        val f=File(dir,"qa.pdf")
        val pdf=PdfDocument()
        try{
            val paint=Paint()
            repeat(500){i->
                val page=pdf.startPage(PdfDocument.PageInfo.Builder(160,220,i+1).create())
                paint.color=Color.BLACK
                page.canvas.drawRect((i%100).toFloat(),20f,(i%100)+5f,80f,paint)
                page.canvas.drawText("QA "+i,20f,110f,paint)
                pdf.finishPage(page)
            }
            f.outputStream().use{pdf.writeTo(it)}
        }finally{pdf.close()}
        val bitmap=Bitmap.createBitmap(160,220,Bitmap.Config.ARGB_8888)
        val renderer=PdfRenderer(ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY))
        try{
            check(renderer.pageCount==500)
            for(i in (0..499).toList()+listOf(499,250,0)){
                if(stopped())error("stop")
                val page=renderer.openPage(i)
                bitmap.eraseColor(Color.WHITE)
                try{page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)}finally{page.close()}
                check(Color.red(bitmap.getPixel(i%100+2,45))<100)
            }
        }finally{renderer.close();bitmap.recycle()}
      }
    }finally{c.deleteDatabase(key);dir.deleteRecursively()}
 }
}
