package kr.engdict.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** 사용자 단어장(기기에 저장). */
class WordbookRepository(context: Context) :
    SQLiteOpenHelper(context, "wordbook.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE wordbook(
                 lemma TEXT PRIMARY KEY,
                 definition TEXT NOT NULL,
                 added_at INTEGER NOT NULL,
                 correct INTEGER NOT NULL DEFAULT 0,
                 wrong INTEGER NOT NULL DEFAULT 0)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun all(): List<WordbookItem> =
        readableDatabase.rawQuery(
            "SELECT lemma, definition, added_at, correct, wrong FROM wordbook ORDER BY added_at DESC", null,
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    WordbookItem(c.getString(0), c.getString(1), c.getLong(2), c.getInt(3), c.getInt(4))
                )
            }
        }

    fun contains(lemma: String): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM wordbook WHERE lemma = ?", arrayOf(lemma)).use { it.moveToFirst() }

    fun add(lemma: String, definition: String) {
        writableDatabase.insertWithOnConflict(
            "wordbook", null,
            ContentValues().apply {
                put("lemma", lemma)
                put("definition", definition)
                put("added_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_IGNORE,
        )
    }

    fun remove(lemma: String) {
        writableDatabase.delete("wordbook", "lemma = ?", arrayOf(lemma))
    }

    fun recordAnswer(lemma: String, correct: Boolean) {
        val col = if (correct) "correct" else "wrong"
        writableDatabase.execSQL("UPDATE wordbook SET $col = $col + 1 WHERE lemma = ?", arrayOf(lemma))
    }
}
