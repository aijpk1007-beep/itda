package kr.ocrnote

import android.app.Activity
import android.os.*
import android.graphics.*
import android.widget.*
import android.view.*
import android.content.*
import kr.ocrnote.core.note.*
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Stroke
import kotlin.math.*

class QaActivity:Activity(){
    private val data=StringBuilder()
    private lateinit var output:TextView
    private var busy=false
    @Volatile private var gone=false
    override fun onDestroy(){gone=true;super.onDestroy()}
    override fun onCreate(b:Bundle?){
        super.onCreate(b)
        
        val root=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL;setPadding(20,42,20,36);setBackgroundColor(0xffedf4f8.toInt())}
        fun title(s:String)=TextView(this).apply {text=s;textSize=16f;setTextColor(0xff153c50.toInt());setPadding(8,10,8,10)}
        root.addView(title("it:da   /   QA  5     •     "+Build.MODEL+"     •     원본 5acc0d8"))
        val controls=LinearLayout(this)
        root.addView(controls)
        output=title("자동 검사로 합성 획을 검사하세요. 아래 흰 영역은 실제 펜 입력 측정 전용입니다.")
        val stats=title("S펜으로 약하게 → 강하게, 빠르게 → 천천히 써 보세요.")
        val pad=Pad(this,stats)
        fun button(label:String,action:()->Unit){
            controls.addView(Button(this).apply {text=label;textSize=13f;setOnClickListener { action() }},LinearLayout.LayoutParams(0,-2,1f))
        }
        button("자동 검사"){start()}
        button("펜 초기화"){pad.resetPad()}
        button("결과 저장"){
            if(!busy) startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
                type="text/plain";addCategory(Intent.CATEGORY_OPENABLE);putExtra(Intent.EXTRA_TITLE,"ITDA-Pen-QA.txt")
            },71)
        }
        button("QA 본앱"){
            if(!busy) startActivity(Intent().setClassName(packageName,"kr.itda.MainActivity"))
        }
        root.addView(ScrollView(this).apply{addView(output)},LinearLayout.LayoutParams(-1,0,1f))
        root.addView(stats)
        root.addView(pad,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        val token=intent.getStringExtra("sweep")
        if(token!=null && token.matches(Regex("[a-f0-9]{32}"))){
            busy=true
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            output.text="4,320개 펜 조합 측정 중"
            Thread {
                try{
                    val out=java.io.File(checkNotNull(getExternalFilesDir(null)),"sweep")
                    check(out.isDirectory || out.mkdirs())
                    pressureSweep(out)
                    android.util.Log.i("ItdaSweep","DONE "+token)
                    runOnUiThread{output.text="펜 측정 완료";busy=false}
                }catch(e:Throwable){
                    android.util.Log.e("ItdaSweep","ERROR "+token+" "+e.toString())
                    runOnUiThread{output.text=e.toString();busy=false}
                }
            }.start()
            return
        }
        snapshot={stats.text.toString()}
        if(intent.getBooleanExtra("mixed",false)){
            startActivity(Intent().setClassName(packageName,"kr.itda.MixedActivity").putExtra("rounds",intent.getIntExtra("rounds",3)))
            return
        }
        if(intent.getBooleanExtra("runqa",false))start()
    }
    private var snapshot:()->String={""}
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==71 && resultCode==RESULT_OK) data?.data?.let { uri->
            runCatching { requireNotNull(contentResolver.openOutputStream(uri)).bufferedWriter().use {
                it.write(Build.MODEL+" / "+Build.VERSION.RELEASE+" / 5acc0d8\n"+this.data+"\n"+snapshot())
            }}.onFailure { Toast.makeText(this,"저장 실패",Toast.LENGTH_LONG).show() }
        }
    }
    private fun start(){
        if(busy)return
        busy=true
        output.text="시험용 DB에 10000획을 기록하고 있습니다…"
        Thread {
            val report=StringBuilder()
            var pass=0
            var fail=0
            fun result(label:String,ok:Boolean,us:Long){
                if(ok) pass++ else fail++
                report.append(if(ok)"OK " else "FAIL ").append(label).append(" | ").append(us).append(" µs\n")
            }
            try{
                kr.ocrnote.ui.note.QaLoad.run(applicationContext,{gone}) {name,ok,us->
                    result(name,ok,us)
                    runOnUiThread {output.text=name+" · "+(if(ok)"통과" else "실패")}
                }
                QaInk.run(::result)
                for(n in Nib.entries)result("지우개 계산 반경 가장자리 / "+n.label,QaInk.edge(n),0)
                QaDraw.run(report,::result,{gone},{label->runOnUiThread {output.text=label+" 완료 · "+pass+" 통과 / "+fail+" 실패"}})
            }catch(e:Exception){result("중단 "+e.javaClass.simpleName,false,0)}
            val txt="통과 "+pass+"   실패 "+fail+"   ·   부하 검사 + 합성 입력\n"+report
            if(!gone){
                android.util.Log.i("ItdaQA","BEGIN")
                txt.lines().forEach {android.util.Log.i("ItdaQA",it)}
                android.util.Log.i("ItdaQA","END")
                runOnUiThread {data.clear();data.append(txt);output.text=txt;busy=false}
            }
        }.start()
    }
}
private class Pad(c:Context,val stats:TextView):View(c){
    private val line=android.graphics.Path()
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=5f;color=0xff18566b.toInt()}
    private var pointerKey=-1
    private var count=0
    private var strokes=0
    private var cancel=0
    private var finger=0
    private var last=-1L
    private var gap=0L
    private var minP=Float.MAX_VALUE
    private var maxP=0f
    private var tilt=0f
    private val delays=ArrayList<Long>()
    init{setBackgroundColor(Color.WHITE)}
    fun resetPad(){
        line.reset();pointerKey=-1;count=0;strokes=0;cancel=0;finger=0;last=-1;gap=0
        minP=Float.MAX_VALUE;maxP=0f;tilt=0f;delays.clear();stats.text="S펜 입력 대기";invalidate()
    }
    override fun onDraw(canvas:Canvas){canvas.drawPath(line,pen)}
    private fun show(){
        val sorted=delays.sorted()
        val p95=if(sorted.isEmpty())0L else sorted[(sorted.size-1)*95/100]
        stats.text="횟수 $strokes / 점 $count / 취소 $cancel / 무시한 손 입력 $finger\n필압 %.3f~%.3f · 기울기 최대 %.2f rad · 최대 간격 %d ms · 이벤트 수신 p95 %d ms".format(if(count==0)0f else minP,maxP,tilt,gap,p95)
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{
        val action=e.actionMasked
        val j=e.actionIndex
        if(action==MotionEvent.ACTION_CANCEL){if(pointerKey>=0)cancel++;pointerKey=-1;show();return true}
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN){
            if(e.getToolType(j)!=MotionEvent.TOOL_TYPE_STYLUS && e.getToolType(j)!=MotionEvent.TOOL_TYPE_ERASER){finger++;show();return true}
            pointerKey=e.getPointerId(j);strokes++;last=-1
        }
        val i=e.findPointerIndex(pointerKey)
        if(i<0)return true
        if(action!=MotionEvent.ACTION_MOVE && i!=j)return true
        fun put(x:Float,y:Float,p:Float,t:Long,a:Float){
            if(count>=100000)return
            if(last<0)line.moveTo(x,y) else {line.lineTo(x,y);gap=max(gap,t-last)}
            last=t;count++;minP=min(minP,p);maxP=max(maxP,p);tilt=max(tilt,a)
        }
        for(h in 0 until e.historySize)put(e.getHistoricalX(i,h),e.getHistoricalY(i,h),e.getHistoricalPressure(i,h),e.getHistoricalEventTime(h),e.getHistoricalAxisValue(MotionEvent.AXIS_TILT,i,h))
        put(e.getX(i),e.getY(i),e.getPressure(i),e.eventTime,e.getAxisValue(MotionEvent.AXIS_TILT,i))
        if(delays.size<100000)delays.add(SystemClock.uptimeMillis()-e.eventTime)
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP){pointerKey=-1;show()}
        invalidate();return true
    }
}

object QaDraw {
    fun run(report:StringBuilder,result:(String,Boolean,Long)->Unit,stopped:()->Boolean,progress:(String)->Unit,
            preview:(Int,Int,Bitmap)->Unit={_,_,_->}) {
                val bm=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888)
                val canvas=Canvas(bm)
                val paint=Paint(Paint.ANTI_ALIAS_FLAG)
                val pixels=IntArray(256*256)
                for(nib in Nib.entries){
                    if(stopped())return
                    val times=mutableListOf<Long>()
                    for(k in 0..4) for(s in listOf(0,50,100)) for(w in listOf(1f,4f,10f)){
                        var us=0L
                        val ok=runCatching {
                            val ink=InkPoints(QaInk.path(k),s,nib=nib,smoothing=s)
                            fun draw(points:InkPoints):Int {
                                val stroke=Stroke(layerId="qa",z=0,tool=InkTool.PEN,color=Color.BLACK,width=w,points=points)
                                val p=android.graphics.Path()
                                val begin=System.nanoTime()
                                stroke.outlines(p::moveTo,p::lineTo,p::close)
                                bm.eraseColor(0)
                                canvas.drawPath(p,paint)
                                us=(System.nanoTime()-begin)/1000
                                times.add(us)
                                bm.getPixels(pixels,0,256,0,0,256,256)
                                check(pixels.any { it!=0 })
                                return pixels.contentHashCode()
                            }
                            val original=draw(ink)
                            if(s==50 && w==4f)preview(nib.ordinal,k,bm)
                            check(original==draw(decodeInk(encodeInk(ink))))
                        }.isSuccess
                        result(nib.label+" 경로"+k+" 감도·보정"+s+" 폭"+w,ok,us)
                    }
                    times.sort()
                    if(times.isNotEmpty())report.append(nib.label+" 윤곽+비트맵 µs p50="+times[times.size/2]+" p95="+times[(times.size-1)*95/100]+"\n")
                    progress(nib.label)
                }
                bm.recycle()
                val watch=WetWatch()
                watch.begin();watch.lift(100)
                result("미완료 획 타임아웃",!watch.due(101)&&watch.due(1600),0)

    }
}

private fun pressureSweep(out:java.io.File){
  val bmp=Bitmap.createBitmap(1080,480,Bitmap.Config.ARGB_8888)
  val canvas=Canvas(bmp).apply{scale(6f,6f)}
  val paint=Paint().apply{color=Color.BLACK}
  val pix=IntArray(1080*480)
  val csv=java.io.File(out,"pressure.csv").bufferedWriter()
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
   check(count==121){"Missing columns $n $mm $sen $sm $dt $k $count"}
   csv.appendLine("$n,$mm,$sen,$sm,$dt,$k,${w/count},${sqrt(err/count)},${if(k==7)corner else 0.0}")
   if(mm==.6f && sen==80 && dt==4 && sm%50==0 && k in listOf(0,2,4,6,7))
    java.io.File(out,"pen-${n}-$sm-$k.png").outputStream().use{bmp.compress(Bitmap.CompressFormat.PNG,100,it)}
  }
  csv.close()
 }
