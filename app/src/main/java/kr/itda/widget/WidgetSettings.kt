package kr.itda.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.concurrent.thread
import kr.itda.ui.Glyph
import kr.itda.ui.ItdaTheme
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.Segments
import kr.itda.ui.cal.Wide
import kr.itda.ui.hold
import kr.itda.ui.home.Title
import kr.itda.ui.tap

/** 위젯 하나의 글자 크기, 바탕 진하기, 근무 앞 그림. 첫 화면에서 위젯을 꾹 눌러 고르는 설정과 앱의 설정이 함께 연다 */
class WidgetSettings : ComponentActivity() {
    companion object { fun intent(c: Context, id: Int): Intent = Intent(c, WidgetSettings::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        // 그냥 닫아도 놓은 위젯은 남는다
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val name = Widgets.placed(this).firstOrNull { it.first == id }?.second ?: "위젯"
        setContent { ItdaTheme { Body(name, Widgets.look(this, id)) { Widgets.setLook(this, id, it); val app = applicationContext; thread { Widgets.update(app) } } } }
    }

    @Composable
    private fun Body(name: String, first: Look, onSet: (Look) -> Unit) {
        val p = LocalPalette.current; var k by remember { mutableStateOf(first) }
        fun set(l: Look) { k = l; onSet(l) }
        Box(Modifier.fillMaxSize().tap("닫기") { finish() }.windowInsetsPadding(WindowInsets.safeDrawing), Alignment.BottomCenter) {
            Column(Modifier.widthIn(max = 520.dp).padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.bg).hold().verticalScroll(rememberScrollState()).padding(18.dp)) {
                Title("$name 위젯")
                Line("글자") { Segments(listOf(false to "보통", true to "크게"), k.big) { set(k.copy(big = it)) } }
                if (name != "할 일") Line("근무 앞 그림") { Segments(listOf(true to "넣기", false to "빼기"), k.pictures) { set(k.copy(pictures = it)) } }
                Line("바탕 진하기") {
                    Slider(k.solid / 100f, { k = k.copy(solid = (it * 20).toInt() * 5) }, Modifier.padding(start = 24.dp).semantics { contentDescription = "바탕 진하기" }, valueRange = .3f..1f, onValueChangeFinished = { onSet(k) },
                        colors = SliderDefaults.colors(thumbColor = p.cal, activeTrackColor = p.cal, inactiveTrackColor = p.calB))
                }
                Wide("다 됐어요", Glyph.OK, false, Modifier.padding(top = 10.dp), true) { finish() }
            }
        }
    }
    @Composable
    private fun Line(name: String, choice: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) { T(name, 15.sp, if (name == "바탕 진하기") Modifier else Modifier.weight(1f)); choice() }
}
