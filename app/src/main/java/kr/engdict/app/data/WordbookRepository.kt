package kr.engdict.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** 사용자 단어장(기기에 저장). 영어 단어는 한국어 뜻, 한국어 단어는 영어 뜻을 함께 저장한다. */
class WordbookRepository(context: Context) :
    SQLiteOpenHelper(context, "wordbook.db", null, 2) {

    init {
        // 백업은 wordbook.db 파일 하나만 담는다(res/xml/data_extraction_rules.xml).
        // WAL 모드면 최근 변경이 -wal 파일에 남아 백업에서 빠질 수 있어 끈다.
        setWriteAheadLoggingEnabled(false)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE wordbook(
                 lemma TEXT PRIMARY KEY,
                 definition TEXT NOT NULL,
                 lang TEXT NOT NULL DEFAULT 'en',
                 added_at INTEGER NOT NULL,
                 correct INTEGER NOT NULL DEFAULT 0,
                 wrong INTEGER NOT NULL DEFAULT 0)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE wordbook ADD COLUMN lang TEXT NOT NULL DEFAULT 'en'")
    }

    fun all(): List<WordbookItem> =
        readableDatabase.rawQuery(
            "SELECT lemma, definition, lang, added_at, correct, wrong FROM wordbook ORDER BY added_at DESC", null,
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    WordbookItem(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getInt(4), c.getInt(5))
                )
            }
        }

    fun contains(word: String): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM wordbook WHERE lemma = ?", arrayOf(word)).use { it.moveToFirst() }

    fun add(word: String, meaning: String, lang: String) {
        writableDatabase.insertWithOnConflict(
            "wordbook", null,
            ContentValues().apply {
                put("lemma", word)
                put("definition", meaning)
                put("lang", lang)
                put("added_at", System.currentTimeMillis())
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    fun remove(word: String) {
        writableDatabase.delete("wordbook", "lemma = ?", arrayOf(word))
    }

    fun recordAnswer(word: String, correct: Boolean) {
        val col = if (correct) "correct" else "wrong"
        writableDatabase.execSQL("UPDATE wordbook SET $col = $col + 1 WHERE lemma = ?", arrayOf(word))
    }
}
