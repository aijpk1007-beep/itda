package kr.ocrnote

import android.graphics.*
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import java.io.File
import kotlin.math.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PressureSweepTest {
 @Test fun sweep(){
  val out=File("../app/build/outputs/roborazzi").apply{mkdirs()}
  val bmp=Bitmap.createBitmap(1080,480,Bitmap.Config.ARGB_8888)
  val canvas=Canvas(bmp).apply{scale(6f,6f)}
  val paint=Paint().apply{color=Color.BLACK}
  val pix=IntArray(1080*480)
  val csv=File(out,"pressure.csv").bufferedWriter()
  csv.appendLine("nib,mm,sensitivity,smoothing,dt,pattern,width_pt,rms_pt,corner_pt")
  for(n in Nib.entries) for(mm in listOf(.3f,.6f,1.2f)) for(sen in listOf(0,80)) for(sm in listOf(0,25,50,75,100)) for(dt in listOf(4,12)) for(k in 0..7){
   val pts=List(161){i->
    val p=when(k){0->.1f;1->.5f;2->.9f;3->i/160f;4->1f-abs(i-80)/80f;5->if(i<80).1f else .9f;else->.5f}
    val y=when(k){6->40f+1.25f*sin(i*1.8f);7->20f+min(40,abs(i-80));else->40f}
    InkPoint(10f+i,y,p,dt,.4f)
   }
   val stroke=Stroke(id="s",layerId="l",z=0,tool=InkTool.PEN,color=Color.BLACK,width=mmToPoints(mm),points=InkPoints(pts,sen,nib=n,smoothing=sm))
   val path=Path()
   stroke.outlines({x,y->path.moveTo(x,y)},{x,y->path.lineTo(x,y)},{path.close()})
   bmp.eraseColor(Color.WHITE)
   canvas.drawPath(path,paint)
   bmp.getPixels(pix,0,1080,0,0,1080,480)
   var w=0.0;var err=0.0;var corner=0.0;var count=0
   for(i in 20..140){
    var top=480;var bottom=-1
    for(j in 0..479) if(pix[j*1080+6*(10+i)]!=Color.WHITE){top=min(top,j);bottom=j}
    if(bottom<0)continue
    count++
    val mid=(top+bottom+1)/12.0
    w+=(bottom-top+1)/6.0
    err+=(mid-40)*(mid-40)
    if(i==80)corner=mid-20
   }
   csv.appendLine("$n,$mm,$sen,$sm,$dt,$k,${w/count},${sqrt(err/count)},${if(k==7)corner else 0.0}")
   if(mm==.6f && sen==80 && dt==4 && sm%50==0 && k in listOf(0,2,4,6,7))
    File(out,"pen-${n}-$sm-$k.png").outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)}
  }
  csv.close()
 }
}
