package kr.engdict.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kr.engdict.app.BuildConfig
import java.io.File
import kotlin.random.Random

/**
 * 앱에 내장된 WordNet 사전(assets/dictionary.db)을 읽는다. 인터넷이 필요 없다.
 * 첫 실행(또는 앱 업데이트) 때 asset을 앱 내부 저장소로 복사한 뒤 읽기 전용으로 연다.
 */
class DictionaryRepository(private val context: Context) {

    private val db: SQLiteDatabase by lazy { open() }
    private val synsetCount: Int by lazy {
        db.rawQuery("SELECT MAX(id) FROM synsets", null).use { c -> c.moveToFirst(); c.getInt(0) }
    }

    private fun open(): SQLiteDatabase {
        val file = context.getDatabasePath(DB_NAME)
        val prefs = context.getSharedPreferences("dict", Context.MODE_PRIVATE)
        if (!file.exists() || prefs.getInt(KEY_VERSION, -1) != BuildConfig.VERSION_CODE) {
            copyAsset(file)
            prefs.edit().putInt(KEY_VERSION, BuildConfig.VERSION_CODE).apply()
        }
        return SQLiteDatabase.openDatabase(
            file.path, null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
    }

    private fun copyAsset(target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        context.assets.open(DB_NAME).use { input -> tmp.outputStream().use { input.copyTo(it) } }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    /** 미리 열어 두기(첫 검색 지연을 줄이기 위해 앱 시작 시 백그라운드에서 호출). */
    fun warmUp() { db }

    private fun wordId(lemma: String): Pair<Long, String>? =
        db.rawQuery("SELECT id, lemma FROM words WHERE lemma = ?", arrayOf(lemma)).use { c ->
            if (c.moveToFirst()) c.getLong(0) to c.getString(1) else null
        }

    /** 입력/촬영한 단어를 찾는다. 원형이 없으면 불규칙형 표 → 규칙 변화 순으로 기본형을 찾는다. */
    fun lookup(raw: String): Entry? {
        val query = Morphy.normalize(raw)
        if (query.isEmpty()) return null
        val candidates = LinkedHashSet<String>()
        candidates += query
        db.rawQuery("SELECT base FROM exceptions WHERE inflected = ?", arrayOf(query)).use { c ->
            while (c.moveToNext()) candidates += c.getString(0)
        }
        candidates += Morphy.candidates(query)
        if (query.contains('-')) candidates += query.replace('-', ' ')

        val found = candidates.mapNotNull { wordId(it) }.distinctBy { it.first }
        val (id, lemma) = found.firstOrNull() ?: return null
        return Entry(
            lemma = lemma,
            query = query,
            senses = senses(id),
            baseForms = found.drop(1).map { it.second },
        )
    }

    private fun senses(wordId: Long): List<Sense> {
        val result = ArrayList<Sense>()
        db.rawQuery(
            """SELECT s.id, s.pos, s.definition, s.examples FROM senses x
               JOIN synsets s ON s.id = x.synset_id WHERE x.word_id = ?
               ORDER BY CASE s.pos WHEN 'n' THEN 0 WHEN 'v' THEN 1 WHEN 'a' THEN 2 ELSE 3 END, x.rank""",
            arrayOf(wordId.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val synsetId = c.getLong(0)
                result += Sense(
                    pos = c.getString(1),
                    definition = c.getString(2),
                    examples = c.getString(3).split('\n').filter { it.isNotBlank() },
                    synonyms = synonyms(synsetId, wordId),
                )
            }
        }
        return result
    }

    private fun synonyms(synsetId: Long, exceptWordId: Long): List<String> =
        db.rawQuery(
            "SELECT w.lemma FROM senses x JOIN words w ON w.id = x.word_id WHERE x.synset_id = ? AND w.id <> ? LIMIT 8",
            arrayOf(synsetId.toString(), exceptWordId.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /** 검색창 자동완성: 접두어로 시작하는 표제어. */
    fun suggestions(prefix: String, limit: Int = 30): List<String> {
        val p = Morphy.normalize(prefix)
        if (p.isEmpty()) return emptyList()
        val escaped = p.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return db.rawQuery(
            "SELECT lemma FROM words WHERE lemma LIKE ? ESCAPE '\\' ORDER BY length(lemma), lemma LIMIT $limit",
            arrayOf("$escaped%"),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    }

    /** 퀴즈 오답 보기용 임의의 뜻풀이. */
    fun randomDefinitions(count: Int, exclude: Set<String>): List<String> {
        val out = LinkedHashSet<String>()
        var guard = 0
        while (out.size < count && guard++ < count * 20) {
            val id = Random.nextInt(1, synsetCount + 1)
            db.rawQuery("SELECT definition FROM synsets WHERE id = ?", arrayOf(id.toString())).use { c ->
                if (c.moveToFirst()) {
                    val d = c.getString(0)
                    if (d.isNotBlank() && d !in exclude) out += d
                }
            }
        }
        return out.toList()
    }

    companion object {
        private const val DB_NAME = "dictionary.db"
        private const val KEY_VERSION = "db_version"
    }
}
