package kr.ocrnote.data

import android.database.Cursor
import android.util.Base64
import androidx.sqlite.db.SupportSQLiteDatabase
import kr.ocrnote.core.note.*
import org.json.JSONObject
import java.io.*
import java.util.UUID
import java.util.zip.*

data class BackupScope(val note: String? = null, val bundle: Boolean = false)

private val tables = linkedMapOf(
    "Folder" to "id IN folders",
    "Note" to "id IN chosen",
    "Recording" to "noteId IN chosen",
    "Page" to "noteId IN chosen",
    "Shortcut" to "pageId IN sheets",
    "Highlight" to "pageId IN sheets",
    "Layer" to "pageId IN sheets",
    "Element" to "layerId IN layers",
    "Stroke" to "layerId IN layers",
    "StudyBundle" to "bookId IN target AND (SELECT grouped FROM options)",
    "Member" to "bookId IN target AND (SELECT grouped FROM options)",
    "SearchEntry" to "noteId IN chosen",
    "Tag" to "id IN (SELECT tagId FROM ExcerptTag WHERE excerptId IN clips)",
    "Excerpt" to "id IN clips",
    "ExcerptTag" to "excerptId IN clips",
    "TableForm" to "0",
    "Review" to "0",
    "ReviewLog" to "0"
)
/** 복습에 넣은 것과 다음 날짜. 전체 백업에만 들고, 12부터 들었다. 가리키는 발췌, 가리개, 칠한 글보다 뒤에 있어야 한다 */
private val reviewed = setOf("Review", "ReviewLog")

private const val selection = """WITH RECURSIVE options AS (SELECT ? AS root, ? AS grouped),
 target AS (SELECT root FROM options UNION SELECT noteId FROM Member, options WHERE grouped AND bookId=root),
 clips AS (SELECT id FROM Excerpt WHERE noteId IN target),
 chosen AS (SELECT * FROM target UNION SELECT snapshotId FROM Excerpt WHERE id IN clips),
 sheets AS (SELECT id FROM Page WHERE noteId IN chosen),
 layers AS (SELECT id FROM Layer WHERE pageId IN sheets),
 folders AS (SELECT folderId AS id FROM Note WHERE id IN chosen UNION SELECT shelfId FROM Note WHERE id IN chosen
  UNION SELECT f.parentId FROM Folder f JOIN folders k ON f.id=k.id) """

fun Cursor.row() = JSONObject().also { row ->
    columnNames.forEachIndexed { i, key ->
        row.put(key, when (getType(i)) {
            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
            Cursor.FIELD_TYPE_INTEGER -> getLong(i)
            Cursor.FIELD_TYPE_FLOAT -> getDouble(i)
            Cursor.FIELD_TYPE_BLOB -> Base64.encodeToString(getBlob(i), Base64.NO_WRAP)
            else -> getString(i)
        })
    }
}

private fun imagePath(path: String): String {
    require(path.matches(Regex("note-images/[a-zA-Z0-9_-]+")))
    return path
}

fun NoteDatabase.backup(root: File, scope: BackupScope, output: OutputStream, extra: BackupExtra? = BackupExtra.installed.takeIf { scope.note == null }, tick: () -> Unit = {}) {
    ZipOutputStream(output.buffered()).use { zip ->
        zip.setLevel(1)
        runInTransaction {
            val sql = openHelper.writableDatabase
            val args = arrayOf<Any?>(scope.note, if (scope.bundle) 1 else 0)
            val count = sql.query(selection + """SELECT count(*) FROM Note WHERE
                ((SELECT root FROM options) IS NULL OR id IN target) AND id NOT IN (SELECT snapshotId FROM Excerpt)""", args)
                .use { it.moveToFirst(); it.getInt(0) }
            require(scope.note == null || count > 0)
            // 노트만 든 파일은 예전 앱도 열 수 있게 9로 적는다
            zip.header(BackupInfo(System.currentTimeMillis(), count, if (extra != null) 12 else 9))
            val files = linkedSetOf<String>()
            zip.part("rows.jsonl") { stream ->
                val writer = stream.bufferedWriter()
                for ((table, filter) in tables) {
                    if (extra == null && table in reviewed) continue
                    val query = selection + "SELECT * FROM $table WHERE (SELECT root FROM options) IS NULL OR ($filter) ORDER BY rowid"
                    sql.query(query, args).use { cursor ->
                        while (cursor.moveToNext()) {
                            tick()
                            val row = cursor.row()
                            // 손글씨를 읽어 둔 것은 되돌린 뒤에 다시 읽는다. 예전 앱도 열 수 있다
                            if (table == "SearchEntry" && row.getString("kind") in listOf("HAND", "READ")) continue
                            fun picture(path: String) {
                                files.add(imagePath(path))
                                if (File(root, "$path.original").isFile) files.add("$path.original")
                            }
                            if (!row.isNull("imagePath")) picture(row.getString("imagePath"))
                            val cover = row.optString("cover")
                            CoverShot.parse(cover)?.path?.let(::picture)
                            if (table == "Recording") {
                                val path = recordingPath(row.getString("id"))
                                if (File(root, path).isFile) files.add(path)
                            }
                            if (!row.isNull("pdfId")) files.add(pdfFile(root, row.getString("pdfId")).relativeTo(root).path)
                            writer.write(row.put("_table", table).toString())
                            writer.newLine()
                        }
                    }
                }
                writer.flush()
            }
            for (path in files) zip.part(path) { out ->
                File(root, path).inputStream().use { it.transferBackup(out, tick) }
            }
            val more = extra?.save(zip, tick) ?: 0
            zip.part("end") { DataOutputStream(it).writeInt(files.size + more) }
        }
    }
}

private fun SupportSQLiteDatabase.columns(table: String) = query("SELECT * FROM $table LIMIT 0").use { it.columnNames }

fun NoteDatabase.restore(root: File, source: File, replace: Boolean, extra: BackupExtra? = BackupExtra.installed, tick: () -> Unit = {}) {
    val created = mutableListOf<File>()
    val obsolete = mutableSetOf<File>()
    var committed = false
    try {
        ZipFile(source).use { zip ->
            val info = zip.preview()
            val total = zip.verified("end") { DataInputStream(it).readInt() }
            require(zip.size() == total + 3)
            val paths = mutableMapOf<String, String>()
            fun picture(path: String) = paths.getOrPut(imagePath(path)) {
                if (File(root, path).exists() || File(root, "$path.original").exists()) "note-images/${UUID.randomUUID()}" else path
            }
            runInTransaction {
                val sql = openHelper.writableDatabase
                if (replace) {
                    sql.query("SELECT imagePath FROM Element UNION SELECT cover FROM Note WHERE cover LIKE 'photo:%'").use {
                        while (it.moveToNext()) if (!it.isNull(0)) {
                            val path = imagePath(it.getString(0).let { p -> CoverShot.parse(p)?.path ?: p })
                            obsolete.add(File(root, path))
                            obsolete.add(File(root, "$path.original"))
                        }
                    }
                    sql.query("SELECT id FROM Recording").use {
                        while (it.moveToNext()) obsolete.add(File(root, recordingPath(it.getString(0))))
                    }
                    sql.query("SELECT DISTINCT pdfId FROM Page WHERE pdfId IS NOT NULL").use {
                        while (it.moveToNext()) obsolete.add(pdfFile(root, it.getString(0)))
                    }
                    // 복습이 들지 않은 예전 파일이면 지금의 복습 날짜를 남긴다
                    tables.keys.reversed().filter { info.version >= 12 || it !in reviewed }.forEach { sql.execSQL("DELETE FROM $it") }
                }
                val ids = BackupIds { table, id ->
                    (table == "Recording" && File(root, recordingPath(id)).exists()) ||
                        !replace && sql.query("SELECT 1 FROM $table WHERE id=?", arrayOf(id)).use { it.moveToFirst() }
                }
                val columns = tables.keys.associateWith { sql.columns(it) }
                val inserts = columns.mapValues { (table, keys) ->
                    "INSERT ${if (table == "Review") "OR REPLACE " else ""}INTO $table (${keys.joinToString()}) VALUES (${keys.joinToString { "?" }})"
                }
                var count = 0
                val added = mutableListOf<String>()
                zip.verified("rows.jsonl") { input ->
                    val reader = input.bufferedReader()
                    while (true) {
                        tick()
                        val row = JSONObject(reader.readLine() ?: break)
                        val table = row.getString("_table")
                        val keys = columns.getValue(table)
                        if (table == "Note") count++
                        if (table == "Excerpt") count--
                        for ((key, default) in info.migrationDefaults(table)) {
                            row.put(key, default ?: JSONObject.NULL)
                        }
                        // 파일 판을 올리지 않고 더한 것이라 예전 파일에는 없다. 예전 앱은 모르는 것을 지나친다
                        if (table == "Folder" && !row.has("favorite")) row.put("favorite", 0)
                        // 원본이 없어진 복습은 되돌리지 않는다
                        val target = if (table in reviewed) ids.known(row.getString(if (table == "Review") "id" else "target"), "Excerpt", "Stroke", "Highlight") ?: continue else null
                        val values = keys.map { key ->
                            val value = row.get(key)
                            when {
                                value == JSONObject.NULL || key == "sequence" -> null
                                target != null && (key == "id" || key == "target") -> target
                                key == "points" -> Base64.decode(value as String, Base64.DEFAULT).also { decodeInk(it) }
                                key == "id" && table == "SearchEntry" -> {
                                    if (!replace && sql.query("SELECT 1 FROM SearchEntry WHERE id=?", arrayOf(value))
                                            .use { it.moveToFirst() }) null else value
                                }
                                key == "id" && table == "Recording" -> {
                                    val old = recordingPath(value as String)
                                    ids.map(table, value).also { if (zip.getEntry(old) != null) paths[old] = recordingPath(it) }
                                }
                                key == "id" -> ids.map(table, value as String)
                                key == "imagePath" -> picture(value as String)
                                key == "cover" && (value as String).startsWith("photo:") -> CoverShot.parse(value)!!.path!!.let { p -> value.replaceFirst(p, picture(p)) }
                                key == "pdfId" -> {
                                    val path = pdfFile(root, value as String).relativeTo(root).path
                                    paths[path] = path
                                    value
                                }
                                key == "paper" -> Paper.valueOf(value as String).name
                                key == "type" -> BlockType.valueOf(value as String).name
                                key == "kind" -> SearchKind.valueOf(value as String).name
                                key == "tool" -> InkTool.valueOf(value as String).name
                                value is String -> ids.reference(key, value) ?: value
                                else -> value
                            }
                        }.toTypedArray()
                        if (table == "Note") added += values[keys.indexOf("id")] as String
                        sql.execSQL(inserts.getValue(table), values)
                    }
                }
                require(count == info.count)
                if (info.version < 9) sql.splitShelves(added)
                var copied = 0
                fun extract(path: String, destination: String) {
                    val file = File(root, destination)
                    file.parentFile!!.mkdirs()
                    val pdf = path.startsWith("pdfs/")
                    val existing = pdf && file.exists()
                    if (!existing) {
                        check(file.createNewFile())
                        created.add(file)
                    }
                    zip.verified(path) { input ->
                        if (existing) require(input.backupHash(tick) == file.nameWithoutExtension)
                        else file.outputStream().use { input.transferBackup(it, tick) }
                    }
                    if (pdf) require(file.backupHash(tick) == file.nameWithoutExtension)
                    obsolete.remove(file)
                    copied++
                }
                for ((path, destination) in paths) {
                    extract(path, destination)
                    if (zip.getEntry("$path.original") != null) extract("$path.original", "$destination.original")
                }
                tick()
                // 맨 끝에 한다. 여기서 실패하면 노트도 함께 되돌아간다
                require(copied + (if (info.version >= 10) checkNotNull(extra).load(zip, replace, tick) else 0) == total)
            }
            committed = true
        }
    } catch (error: Throwable) {
        if (!committed) created.forEach { it.delete() }
        throw error
    }
    obsolete.forEach { it.delete() }
}
