package kr.itda

import android.os.*
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import kr.itda.core.*
import kr.itda.data.ViewPrefs
import kr.itda.ui.ItdaTheme
import kr.itda.ui.cal.CalState
import kr.itda.ui.ieum.IeumState
import kr.ocrnote.ui.note.MixedInk
import kr.ocrnote.ui.note.NotesModel
import kotlinx.coroutines.*
import java.time.LocalDateTime
import java.util.UUID

class MixedActivity:ComponentActivity(){
    private val notes:NotesModel by viewModels()
    private val samples=mutableListOf<Long>()
    private var lost=0
    private val listener=Window.OnFrameMetricsAvailableListener { _,fm,dropped->
        val duration=fm.getMetric(FrameMetrics.TOTAL_DURATION)
        if(duration>0)samples.add(duration)
        lost+=dropped
    }
    private fun log(s:String){android.util.Log.i("ItdaMixed",s)}
    override fun onDestroy(){window.removeOnFrameMetricsAvailableListener(listener);super.onDestroy()}
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.addOnFrameMetricsAvailableListener(listener,Handler(Looper.getMainLooper()))
        val rounds=intent.getIntExtra("rounds",3).coerceIn(1,20)
        val now=LocalDateTime.now()
        val s=CalState(ViewPrefs(),now,{},{})
        val key="mix-"+UUID.randomUUID()
        val ie=IeumState(s)
        val ids=List(1000){"qa"+it}
        val pan=Pan("QA",ids.mapIndexed{i,id->id to Pt((i%32)*230f,(i/32)*150f)}.toMap(),ids.zipWithNext())
        val project=Ieum(key,"QA 1000",ids.associateWith{Thing(it,ThingKind.MEMO,"QA "+it)},listOf(pan))
        ie.show(listOf(project))
        s.events=List(10000){Event("e"+it,"QA "+it,now.toLocalDate().plusDays((it%365).toLong()),480,540)}
        setContent {
            ItdaTheme(false){App(s,notes,ie=ie,time={s.now})}
            LaunchedEffect(key) {
                var failures=0
                fun verify(name:String,ok:Boolean){if(!ok)failures++;log((if(ok)"OK " else "FAIL ")+name)}
                suspend fun ready(label:String,ok:()->Boolean){
                    val end=SystemClock.elapsedRealtime()+45000
                    while(!ok()){if(SystemClock.elapsedRealtime()>end)error(label);delay(100)}
                    delay(750)
                }
                suspend fun phase(name:String,body:suspend ()->Unit){
                    samples.clear();lost=0
                    val start=SystemClock.elapsedRealtime()
                    log("START "+name)
                    body()
                    delay(450)
                    val frames=samples.sorted()
                    val p95=if(frames.isEmpty())"NA" else (frames[(frames.size-1)*95/100]/1000000.0).toString()
                    val pss=withContext(Dispatchers.IO){Debug.getPss()}
                    log("METRIC "+name+" elapsed_ms="+(SystemClock.elapsedRealtime()-start)+" frames="+frames.size+" p95_ms="+p95+" dropped_reports="+lost+" pss_kb="+pss)
                }
                log("BEGIN "+rounds)
                try{
                    phase("seed"){
                        withContext(Dispatchers.IO){MixedInk.prepare(filesDir,notes,key)}
                    }
                    val r=notes.reader
                    phase("viewer"){
                        s.tab=3;r.open(key,"$key-249")
                        ready("viewer-open"){r.bookId==key && !r.busy && r.shownSheet?.page?.position==249}
                        verify("viewer-250",r.shownSheet?.page?.position==249)
                    }
                    val extra=mutableListOf<kr.ocrnote.data.Stroke>()
                    repeat(rounds){i->
                        val previous=r.shownSheet?.page?.position
                        phase("pdf-"+i){
                            MixedInk.advance(notes)
                            ready("page-step"){r.shownSheet?.page?.position!=null && r.shownSheet?.page?.position!=previous}
                        }
                        val page=r.shownSheet?.page?.id
                        val top=MixedInk.top(notes)
                        phase("ink-"+i){
                            s.tab=2
                            if(i==0)notes.openBook(key+"n")
                            ready("note-open"){notes.document?.note?.id==key+"n" && !notes.busy}
                            verify("before-ink-"+i,notes.document?.sheets?.first()?.strokes?.size==10000+i)
                            extra.add(MixedInk.add(notes,i))
                            verify("edit-"+i,notes.document?.sheets?.first()?.strokes?.lastOrNull()==extra.last())
                            notes.flush()
                        }
                        phase("board-"+i){
                            s.tab=4
                            if(i==0)ie.open(key)
                            delay(950)
                            verify("board-"+i,!ie.deskOn && ie.pan.spots.size==1000 && ie.pan.lines.size==999)
                        }
                        val label="QA-"+i
                        phase("calendar-"+i){
                            s.tab=1;s.openDay(now.toLocalDate(),false)
                            delay(650)
                            s.change("QA",s.events.first{it.id=="e0"}.copy(name=label))
                            delay(350)
                            verify("calendar-"+i,s.events.any{it.id=="e0" && it.name==label})
                        }
                        phase("return-"+i){
                            s.tab=3
                            delay(1200)
                            verify("pdf-page-"+i,page!=null && r.shownSheet?.page?.id==page)
                            val after=MixedInk.top(notes)
                            if(top==null || after==null)log("SKIP pdf-height-"+i)
                            else verify("pdf-height-"+i,kotlin.math.abs(after-top)<.01f)
                            verify("event-"+i,s.events.any{it.id=="e0" && it.name==label})
                            val saved=withContext(Dispatchers.IO){notes.store.load(key+"n")?.sheets?.first()?.strokes.orEmpty()}
                            verify("db-"+i,saved.size==10000+extra.size && saved.containsAll(extra))
                            verify("pdf-layout-"+i,MixedInk.visible(notes))
                        }
                    }
                    log("END failures="+failures)
                }catch(e:CancellationException){throw e}
                catch(e:Exception){log("ABORT "+e.javaClass.simpleName+" "+(e.message?.takeIf{it in listOf("viewer-open","page-step","note-open")} ?: ""))}
            }
        }
    }
}
