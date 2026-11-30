package com.aprivity.quickdict.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.Closeable
import java.io.File

data class WordEntry(val key: String, val word: String, val phonetic: String, val translation: String)
data class Suggestion(val entry: WordEntry, val correction: Boolean = false)
data class SearchResult(val exact: WordEntry?, val suggestions: List<Suggestion>)

/** Accessed only from the overlay's single background executor. */
class DictionaryRepository(private val context: Context) : Closeable {
    private var database: SQLiteDatabase? = null
    private val columns = "word_key, word, phonetic, translation"

    private fun db(): SQLiteDatabase {
        database?.let { return it }
        // A package update installs a fresh dictionary without touching the vocabulary database.
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val directory = File(context.filesDir, "dictionary").apply { mkdirs() }
        val file = File(directory, "dict-$version.db")
        if (!file.isFile) {
            val temporary = File(directory, file.name + ".tmp")
            try {
                context.assets.open("dict.db").use { input ->
                    temporary.outputStream().use { output -> input.copyTo(output) }
                }
                check(temporary.renameTo(file)) { "Cannot install dictionary" }
            } finally {
                temporary.delete()
            }
        }
        val opened = SQLiteDatabase.openDatabase(file.path, null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
        try {
            check(opened.version == 1) { "Unsupported dictionary schema: ${opened.version}" }
            database = opened
            directory.listFiles()?.filter { it != file }?.forEach { it.delete() }
            return opened
        } catch (error: Throwable) {
            opened.close()
            throw error
        }
    }

    fun warmUp() { db() }

    fun lookup(text: String): SearchResult {
        val key = Spelling.normalize(text)
        if (!Spelling.isValid(key)) return SearchResult(null, emptyList())
        val prefix = db().rawQuery(
            "SELECT $columns FROM words WHERE word_key >= ? AND word_key < ? ORDER BY word_key LIMIT 5",
            arrayOf(key, key + "\uffff")
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.entry()) }
        }
        val exact = prefix.firstOrNull { it.key == key }
        if (prefix.isNotEmpty()) return SearchResult(exact, prefix.map { Suggestion(it) })
        return SearchResult(null, corrections(key))
    }

    private fun corrections(key: String): List<Suggestion> {
        if (key.length < 2) return emptyList()
        val signatures = Spelling.signatures(key)
        val placeholders = signatures.joinToString(",") { "?" }
        val arguments = signatures.toList() +
            listOf((key.length - 1).toString(), (key.length + 1).toString())
        val candidates = db().rawQuery(
            """SELECT $columns, frequency FROM words WHERE spell_prefix IN
                (SELECT prefix FROM spell_index WHERE signature IN ($placeholders))
                AND word_length BETWEEN ? AND ?""", arguments.toTypedArray()
        ).use { cursor ->
            // Keep only the best three rather than allocating all matching candidates.
            val best = ArrayList<Triple<Int, Int, WordEntry>>(4)
            val order = compareBy<Triple<Int, Int, WordEntry>>({ it.first }, { it.second }, { it.third.key })
            while (cursor.moveToNext()) {
                val word = cursor.entry()
                val distance = Spelling.distance(key, word.key)
                if (distance == 1) {
                    best.add(Triple(distance, cursor.getInt(4), word))
                    best.sortWith(order)
                    if (best.size > 3) best.removeAt(best.lastIndex)
                }
            }
            best.map { Suggestion(it.third, correction = true) }
        }
        return candidates
    }

    private fun Cursor.entry() = WordEntry(getString(0), getString(1), getString(2), getString(3))

    override fun close() {
        database?.close()
        database = null
    }
}
