package kr.itda

import kr.ocrnote.QaDraw
import kr.ocrnote.core.note.*
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaMatrixTest {
    @Test fun penAudit() {
        val out=File("build/outputs/roborazzi").apply { mkdirs() }
        val grid=Bitmap.createBitmap(1280,2304,Bitmap.Config.ARGB_8888)
        grid.eraseColor(Color.WHITE)
        val canvas=Canvas(grid)
        val text=StringBuilder()
        var count=0
        val bad=mutableListOf<String>()
        fun item(name:String,ok:Boolean,us:Long) {
            text.append(if(ok)"OK " else "FAIL ").append(name).append(" | ").append(us).append(" us\n")
            count++
            if(!ok)bad+=name
        }
        kr.ocrnote.ui.note.QaLoad.run(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(),{false},::item)
        QaInk.run(::item)
        QaDraw.run(text,::item,{false},{}) { i,k,b -> canvas.drawBitmap(b,256f*k,256f*i,null) }
        for(n in Nib.entries)item("지우개 계산 반경 가장자리 / "+n.label,QaInk.edge(n),0)
        File(out,"qa-ink.txt").writeText("cases="+count+" findings="+bad.size+"\n"+bad.joinToString("\n")+"\n"+text)
        File(out,"qa-ink.png").outputStream().use { grid.compress(Bitmap.CompressFormat.PNG,100,it) }
        // Audit reports product findings independently from incomplete harness runs.
        check(count==490) { "Incomplete pen audit: $count" }
    }
}
