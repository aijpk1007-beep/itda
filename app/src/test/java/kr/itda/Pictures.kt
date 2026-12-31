package kr.itda

import android.content.Context
import java.io.File
import java.nio.file.Files
import kr.itda.data.Scenery

/** 풍경 묶음을 넣은 기기로 만든다. 그림은 저장소의 design/scene/pic에 있고, 이어만 두어 베끼지 않는다 */
val PICS = listOf("../design/scene/pic", "design/scene/pic").map(::File).first { it.isDirectory }.canonicalFile!!
fun pictures(c: Context, which: (String) -> Boolean = { true }) { val to = Scenery.dir(c).apply { mkdirs() }; PICS.listFiles()!!.filter { which(it.name) }.forEach { val l = File(to, it.name); if (!l.exists()) Files.createSymbolicLink(l.toPath(), it.toPath()) }; Scenery.fresh() }
