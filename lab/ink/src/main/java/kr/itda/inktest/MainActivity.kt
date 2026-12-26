package kr.itda.inktest

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private const val INK = 0xff23272e.toInt(); private const val MUTED = 0xff6b7280.toInt(); private const val BROWN = 0xff8a4b1d.toInt()
private const val SOFT = 0xfff7e8d6.toInt(); private const val GOOD = 0xff2f6f52.toInt(); private const val BAD = 0xffb3363e.toInt()

/** 정해 준 말을 쓰면 두 가지 방법으로 읽어 견준다. 쓴 것은 저장하지도 보내지도 않는다 */
class MainActivity : Activity() {
    internal class Kept(val want: String, val heard: List<Heard>)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var paper: Paper; private lateinit var state: TextView; private lateinit var count: TextView; private lateinit var prompt: TextView
    private lateinit var lines: List<TextView>; private lateinit var more: List<TextView>; private lateinit var next: TextView; private lateinit var root: LinearLayout
    private val names = listOf("획으로 읽기", "그림으로 읽기")
    private val readers by lazy { make() }
    internal val kept = mutableListOf<Kept>()
    private var at = 0; private var ready = false; private var turn = 0
    private var heard = arrayOfNulls<Heard>(2)
    private val readNow = Runnable { read() }

    override fun onCreate(saved: Bundle?) { super.onCreate(saved); writing(); prepare() }

    private fun prepare() {
        ready = false; state.text = "한국어 자료를 받고 있어요. 20MB쯤이고 처음 한 번만 받아요"; state.setTextColor(MUTED); state.setOnClickListener(null)
        readers[0].prepare { why ->
            ready = why == null
            if (why == null) { state.text = "준비됐어요. 자료를 받은 뒤에는 인터넷 없이 읽어요"; state.setTextColor(GOOD); if (paper.strokes.isNotEmpty()) soon(0) }
            else { state.text = "자료를 받지 못했어요. 인터넷을 켜고 여기를 누르세요\n$why"; state.setTextColor(BAD); state.setOnClickListener { prepare() }; if (paper.strokes.isNotEmpty()) soon(0) }
        }
    }
    private fun soon(ms: Long) { main.removeCallbacks(readNow); main.postDelayed(readNow, ms) }

    private fun read() {
        val now = ++turn; val strokes = paper.strokes.map { it.toList() }; if (strokes.isEmpty()) return
        heard = arrayOfNulls(2)
        readers.forEachIndexed { i, r ->
            if (i == 0 && !ready) { heard[0] = Heard(emptyList(), 0, "한국어 자료가 아직 없어요"); show() }
            else r.read(strokes, paper.width.toFloat(), paper.height.toFloat()) { h -> if (now == turn) { heard[i] = h; show() } }
        }
        show()
    }
    private fun show() {
        val want = prompts[at]
        for (i in 0..1) {
            val h = heard[i]; val best = h?.all?.firstOrNull()
            lines[i].text = when { paper.strokes.isEmpty() -> "여기에 읽은 글이 나와요"; h == null -> "읽는 중"; h.error != null -> "읽지 못했어요"; best == null -> "글자를 찾지 못했어요"; else -> best }
            lines[i].setTextColor(if (best == null || paper.strokes.isEmpty()) MUTED else if (want.isEmpty()) INK else if (score(want, best) == 100) GOOD else INK)
            more[i].text = when {
                h == null || paper.strokes.isEmpty() -> ""
                h.error != null -> h.error
                best == null -> ""
                else -> listOfNotNull(if (want.isEmpty()) null else "${score(want, best)}% 맞음", "${h.ms / 1000f}초", h.all.drop(1).take(3).takeIf { it.isNotEmpty() }?.joinToString(", ", "다른 후보: ")).joinToString("   ")
            }
        }
        val empty = paper.strokes.isEmpty(); val done = empty || heard.all { it != null }
        next.text = if (at == prompts.lastIndex) "결과 보기" else if (empty) "건너뛰기" else "다음"
        next.isEnabled = done; next.alpha = if (done) 1f else .4f
    }
    private fun ask() { count.text = "${at + 1} / ${prompts.size}"; prompt.text = prompts[at].ifEmpty { "마음대로 써 보세요" }; paper.clear() }

    private fun writing() {
        root = page()
        root.addView(text("손글씨 시험", 20f, INK, true)); state = text("", 14f, MUTED); root.addView(state)
        val head = LinearLayout(this).apply { gravity = Gravity.BOTTOM; setPadding(0, dp(18), 0, dp(10)) }
        head.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(text("한 줄로 써 보세요", 14f, MUTED)); prompt = text("", 28f, INK, true); addView(prompt) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        count = text("", 14f, MUTED); head.addView(count); root.addView(head)
        paper = Paper(this) { writing ->
            turn++; main.removeCallbacks(readNow); heard = arrayOfNulls(2); show(); if (!writing && paper.strokes.isNotEmpty()) soon(700)
        }
        root.addView(paper, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        val l = mutableListOf<TextView>(); val m = mutableListOf<TextView>()
        names.forEach { n -> root.addView(text(n, 13f, BROWN, true).apply { setPadding(0, dp(12), 0, 0) }); l += text("", 21f, INK, true).also(root::addView); m += text("", 13f, MUTED).also(root::addView) }
        lines = l; more = m
        val foot = LinearLayout(this).apply { setPadding(0, dp(14), 0, 0) }
        foot.addView(button("한 획 되돌리기", false) { paper.undo() }); foot.addView(gap()); foot.addView(button("지우기", false) { paper.clear() })
        foot.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)); next = button("다음", true) { go() }; foot.addView(next); root.addView(foot)
        setContentView(root); ask()
    }
    private fun go() {
        if (paper.strokes.isNotEmpty() && heard.any { it == null }) return
        if (paper.strokes.isNotEmpty()) kept += Kept(prompts[at], heard.map { it!! })
        if (at == prompts.lastIndex) results() else { at++; ask() }
    }
    private fun results() {
        turn++; val list = page(); list.addView(text("결과", 24f, INK, true))
        val asked = kept.filter { it.want.isNotEmpty() }
        if (asked.isEmpty()) list.addView(text("쓴 것이 없어요", 16f, MUTED))
        else names.forEachIndexed { i, n ->
            val s = asked.map { k -> score(k.want, k.heard[i].all.firstOrNull().orEmpty()) }
            list.addView(text("$n: 평균 ${s.average().toInt()}%, ${asked.size}개 가운데 ${s.count { it == 100 }}개를 똑같이 읽음", 16f, INK, true).apply { setPadding(0, dp(8), 0, 0) })
            // 찾기는 맨 앞의 것만이 아니라 다른 후보에서도 찾을 수 있다
            if (i == 0) list.addView(text("다른 후보까지 보면 ${asked.count { k -> k.heard[0].all.any { score(k.want, it) == 100 } }}개", 14f, MUTED))
        }
        list.addView(text("이 화면을 찍어서 보내 주세요", 14f, MUTED).apply { setPadding(0, dp(6), 0, dp(8)) })
        for (k in kept) {
            list.addView(text(k.want.ifEmpty { "마음대로 쓴 것" }, 16f, INK, true).apply { setPadding(0, dp(12), 0, 0) })
            k.heard.forEachIndexed { i, h -> val b = h.all.firstOrNull(); list.addView(text("${if (i == 0) "획" else "그림"}: ${b ?: h.error ?: "못 읽음"}${if (i == 0 && h.all.size > 1) "  (후보: ${h.all.drop(1).joinToString(", ")})" else ""}", 15f, if (k.want.isNotEmpty() && b != null && score(k.want, b) == 100) GOOD else MUTED)) }
        }
        list.addView(button("처음부터 다시", true) { kept.clear(); at = 0; setContentView(root); ask() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(20) })
        setContentView(ScrollView(this).apply { addView(list) })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun page() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(14)) }
    private fun gap() = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) }
    private fun text(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply { text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD }
    private fun button(t: String, strong: Boolean, go: () -> Unit) = text(t, 15f, if (strong) 0xffffffff.toInt() else BROWN, true).apply {
        gravity = Gravity.CENTER; minHeight = dp(48); setPadding(dp(16), 0, dp(16), 0); background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(if (strong) BROWN else SOFT) }; setOnClickListener { go() }
    }
    companion object { internal var make: () -> List<Reader> = { listOf(InkReader(), PhotoReader()) } }
}
