package kr.ocrnote.ui.note

import kr.ocrnote.data.*
import kr.ocrnote.core.note.*
import android.graphics.pdf.PdfDocument
import android.graphics.Paint
import java.io.File
import java.security.MessageDigest

object MixedInk {
    fun prepare(dir:File,model:NotesModel,key:String) {
        val id=MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString(""){"%02x".format(it)}
        val file=File(dir,"pdfs/$id.pdf")
        file.parentFile!!.mkdirs()
        val pdf=PdfDocument()
        try {
            val paint=Paint().apply{textSize=18f}
            repeat(500){i->
                val p=pdf.startPage(PdfDocument.PageInfo.Builder(360,480,i+1).create())
                p.canvas.drawText("it:da  /  QA    "+(i+1)+" / 500",24f,45f,paint)
                repeat(18){y->p.canvas.drawLine(24f,80f+y*20,335f,80f+y*20,paint)}
                pdf.finishPage(p)
            }
            file.outputStream().use{pdf.writeTo(it)}
        }finally{pdf.close()}
        val book=Note(id=key,title="QA · 500쪽")
        model.store.save(Document(book,List(500){i->
            Sheet(Page(id="$key-$i",noteId=key,position=i,paper=Paper.BLANK,width=360f,height=480f,pdfId=id,pdfPage=i))
        }),index=false)
        val doc=Document(Note(id=key+"n",title="QA · 10000획"))
        val page=doc.sheets.first()
        val lines=List(10000){i->
            val x=10f+(i%100)*(page.page.width-30f)/100
            val y=10f+(i/100)*(page.page.height-90f)/100
            Stroke(id="$key-s$i",layerId=page.layer.id,z=i,tool=InkTool.PEN,color=0xff35627b.toInt(),width=1f,
                points=InkPoints(List(5){j->InkPoint(x+j,y+(j%2)*2,j*.2f,5)},nib=Nib.entries[i%9]))
        }
        model.store.save(doc.copy(sheets=listOf(page.copy(strokes=lines))),index=false)
    }
    fun add(m:NotesModel,i:Int):Stroke {
        val s=checkNotNull(m.document).sheets.first()
        val added=Stroke(layerId=s.activeId,z=10000+i,tool=InkTool.PEN,color=0xffb13450.toInt(),width=2f,
            points=InkPoints(List(80){j->InkPoint(20f+j*2,s.page.height-64+i%10*5+j%3,.5f,5)},nib=Nib.BALL))
        m.commitInk(s.page.id,s.activeId,emptyList(),listOf(added))
        return added
    }
    fun advance(m:NotesModel) {m.reader.step(1)}
    fun top(m:NotesModel):Float?=m.reader.spot?.second
    fun visible(m:NotesModel):Boolean {
        val r=m.reader
        val id=r.shownSheet?.page?.id ?: return false
        return r.frames[id]?.isAttached==true
    }
}
