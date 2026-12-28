package kr.ocrnote.core.note

import java.io.*
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.*

data class BackupInfo(val date: Long, val count: Int, val version: Int = 9)

class BackupIds(private val occupied: (String, String) -> Boolean) {
    private val changes = mutableMapOf<Pair<String, String>, String>()
    fun map(table: String, id: String): String = changes.getOrPut(table to id) {
        if (occupied(table, id)) UUID.randomUUID().toString() else id
    }
    /** 앞에서 되돌린 것의 새 번호. 되돌린 적이 없으면 없다 */
    fun known(id: String, vararg tables: String): String? = tables.firstNotNullOfOrNull { changes[it to id] }
}

fun InputStream.transferBackup(out: OutputStream, tick: () -> Unit) {
    val buffer = ByteArray(65536)
    while (true) {
        tick()
        val n = read(buffer)
        if (n < 0) break
        out.write(buffer, 0, n)
    }
}

fun ZipOutputStream.part(name: String, write: (OutputStream) -> Unit) {
    putNextEntry(ZipEntry(name))
    write(this)
    closeEntry()
}

fun ZipOutputStream.header(info: BackupInfo) = part("format") {
    DataOutputStream(it).apply {
        writeInt(info.version)
        writeLong(info.date)
        writeInt(info.count)
    }
}

fun ZipFile.preview(): BackupInfo {
    require(getEntry("rows.jsonl") != null && getEntry("end") != null)
    return verified("format") { stream ->
        val input = DataInputStream(stream)
        val version = input.readInt()
        require(version in 1..12)
        BackupInfo(input.readLong(), input.readInt(), version).also { require(it.count >= 0) }
    }
}

fun <T> ZipFile.verified(name: String, read: (InputStream) -> T): T {
    val entry = requireNotNull(getEntry(name))
    return CheckedInputStream(getInputStream(entry), CRC32()).use {
        val result = read(it)
        require(it.read() == -1 && it.checksum.value == entry.crc)
        result
    }
}

fun File.backupHash(tick: () -> Unit): String = inputStream().use { it.backupHash(tick) }

fun InputStream.backupHash(tick: () -> Unit): String {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    while (true) {
        tick()
        val n = read(buffer)
        if (n < 0) break
        hash.update(buffer, 0, n)
    }
    return hash.digest().joinToString("") { "%02x".format(it) }
}

// 첫 형식은 Room 8에 해당한다. 2부터 여백과 다시 풀기 상태를, 3부터 녹음 시점을 함께 보관한다.
fun BackupInfo.migrationDefaults(table: String): Map<String, Any?> = buildMap {
    if (version < 9) when (table) {
        "Folder" -> putAll(mapOf("parentId" to null, "pinned" to 0, "viewer" to 0))
        "Note" -> put("shelfId", null)
        "Element" -> put("grid", null)
        "Stroke" -> put("cell", null)
    }
    if (version < 8 && table == "Element") put("angle", 0)
    if (version < 7 && table == "Note") putAll(mapOf("asForm" to 0, "formId" to null))
    if (version < 6 && table == "Page") put("paperData", null)
    if (version < 5) when (table) {
        "Note" -> putAll(mapOf("favorite" to 0, "trashed" to 0, "tagNames" to "", "language" to "한국어"))
        "Page" -> put("paperColor", -1)
    }
    if (version == 1) when (table) {
        "Page" -> putAll(mapOf("rightMargin" to 0, "bottomMargin" to 0, "retryFrom" to null))
        "Layer" -> put("hiddenForRetry", 0)
    }
    if (version < 4 && table == "Element") put("formatting", null)
    if (version < 3 && (table == "Stroke" || table == "Element")) putAll(mapOf("recordingId" to null, "recordingMs" to 0))
}

private val references = mapOf("folderId" to "Folder", "shelfId" to "Folder", "parentId" to "Folder", "noteId" to "Note", "formId" to "Note", "bookId" to "Note",
    "snapshotId" to "Note", "src_bookId" to "Note", "pageId" to "Page", "targetPageId" to "Page", "src_pageId" to "Page",
    "layerId" to "Layer", "recordingId" to "Recording", "retryFrom" to "Layer", "excerptId" to "Excerpt", "tagId" to "Tag")

fun BackupIds.reference(key: String, id: String): String? = references[key]?.let { map(it, id) }
