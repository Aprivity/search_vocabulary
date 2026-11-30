package com.aprivity.quickdict.data

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object CsvExporter {
    private val formatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")

    /** Scoped-storage export to the shared Documents directory, no storage permission. */
    fun export(context: Context, words: List<WordEntry>): String {
        val name = "QuickDict-${LocalDateTime.now().format(formatter)}.csv"
        val directory = "${Environment.DIRECTORY_DOCUMENTS}/QuickDict/"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
            put(MediaStore.MediaColumns.RELATIVE_PATH, directory)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = checkNotNull(resolver.insert(collection, values)) { "Cannot create CSV in Documents" }
        try {
            checkNotNull(resolver.openOutputStream(uri, "w")).bufferedWriter(Charsets.UTF_8).use { out ->
                out.write("\uFEFFword,phonetic,translation\r\n")
                for (entry in words) {
                    out.write(listOf(entry.word, entry.phonetic, entry.translation).joinToString(",") { quote(it) })
                    out.write("\r\n")
                }
            }
            check(resolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null) > 0) { "Cannot finish CSV export" }
            return directory + name
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    internal fun quote(value: String): String = "\"" + value.replace("\"", "\"\"") + "\""
}
