package com.aprivity.quickdict.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class VocabularyStore(context: Context) : SQLiteOpenHelper(context, "vocabulary.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE favorites (
            word_key TEXT PRIMARY KEY, word TEXT NOT NULL, phonetic TEXT NOT NULL,
            translation TEXT NOT NULL, added_at INTEGER NOT NULL)""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun contains(key: String): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM favorites WHERE word_key = ?", arrayOf(key)
    ).use { it.moveToFirst() }

    fun toggle(entry: WordEntry): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val added = db.delete("favorites", "word_key = ?", arrayOf(entry.key)) == 0
            if (added) {
                db.insertOrThrow("favorites", null, ContentValues().apply {
                    put("word_key", entry.key); put("word", entry.word)
                    put("phonetic", entry.phonetic); put("translation", entry.translation)
                    put("added_at", System.currentTimeMillis())
                })
            }
            db.setTransactionSuccessful()
            return added
        } finally {
            db.endTransaction()
        }
    }

    fun remove(key: String) { writableDatabase.delete("favorites", "word_key = ?", arrayOf(key)) }

    fun all(): List<WordEntry> = readableDatabase.rawQuery(
        "SELECT word_key, word, phonetic, translation FROM favorites ORDER BY added_at DESC, word_key",
        null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(WordEntry(cursor.getString(0), cursor.getString(1),
                cursor.getString(2), cursor.getString(3)))
        }
    }
}
