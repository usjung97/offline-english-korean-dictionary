package kr.engdict.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kr.engdict.app.BuildConfig
import java.io.File
import kotlin.random.Random

/**
 * 앱에 내장된 영한·한영 사전(assets/dictionary.db, tools/build_dictionary.py로 생성)을 읽는다.
 * 첫 실행(또는 앱 업데이트) 때 asset을 내부 저장소로 복사한 뒤 읽기 전용으로 연다. 인터넷이 필요 없다.
 */
class DictionaryRepository(private val context: Context) {

    private val db: SQLiteDatabase by lazy { open() }

    private fun open(): SQLiteDatabase {
        val file = context.getDatabasePath(DB_NAME)
        val prefs = context.getSharedPreferences("dict", Context.MODE_PRIVATE)
        if (!file.exists() || prefs.getInt(KEY_VERSION, -1) != BuildConfig.VERSION_CODE) {
            context.deleteDatabase("dictionary.db.old")
            copyAsset(file)
            prefs.edit().putInt(KEY_VERSION, BuildConfig.VERSION_CODE).apply()
        }
        return SQLiteDatabase.openDatabase(
            file.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
    }

    private fun copyAsset(target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        context.assets.open(DB_NAME).use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
        target.delete()
        File(target.path + "-journal").delete()
        tmp.renameTo(target)
    }

    fun warmUp() { db }

    // ------------------------------------------------------------------ 검색

    /** 입력/촬영한 글자를 영어 또는 한국어 사전에서 찾는다(글자 종류로 자동 판별). */
    fun lookup(raw: String): LookupResult {
        val text = raw.trim()
        return if (Script.isKorean(text)) {
            lookupKorean(text)?.let { LookupResult.Korean(it) }
                ?: LookupResult.NotFound(text, suggestions(text, 5))
        } else {
            lookupEnglish(text)?.let { LookupResult.English(it) }
                ?: LookupResult.NotFound(text, spellSuggestions(text))
        }
    }

    private fun enWordRow(word: String): Long? =
        db.rawQuery("SELECT id FROM en_words WHERE word = ?", arrayOf(word)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }

    fun lookupEnglish(raw: String): EnglishEntry? {
        val query = Morphy.normalize(raw)
        if (query.isEmpty()) return null
        val candidates = LinkedHashSet<String>()
        candidates += query
        db.rawQuery("SELECT base FROM en_exceptions WHERE inflected = ?", arrayOf(query)).use { c ->
            while (c.moveToNext()) candidates += c.getString(0)
        }
        candidates += Morphy.candidates(query)
        if (query.contains('-')) candidates += query.replace('-', ' ')

        val found = candidates.mapNotNull { cand -> enWordRow(cand)?.let { it to cand } }.distinctBy { it.first }
        if (found.isEmpty()) return null
        // 입력한 형태(mice, studied)에 사람이 만든 영어 Wiktionary 뜻이 없으면 기본형(mouse, study)을 보여 준다.
        // saw(톱)·better처럼 그 자체로 표제어인 단어는 그대로 둔다.
        val main = found.firstOrNull { hasSource(it.first, "wikt") } ?: found.first()
        val (id, word) = main
        return englishEntry(id, query, found.filter { it.first != id }.map { it.second }.filter { it != word })
    }

    private fun hasSource(wordId: Long, src: String): Boolean =
        db.rawQuery("SELECT 1 FROM en_senses WHERE word_id = ? AND src = ? LIMIT 1", arrayOf(wordId.toString(), src))
            .use { it.moveToFirst() }

    private fun englishEntry(id: Long, query: String, baseForms: List<String>): EnglishEntry {
        var word = query
        var ipa: String? = null
        var audio: AudioRef? = null
        db.rawQuery("SELECT word, ipa, audio_off, audio_len FROM en_words WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) {
                word = c.getString(0)
                ipa = c.getString(1)
                if (!c.isNull(2)) audio = AudioRef(c.getLong(2), c.getLong(3))
            }
        }
        val senses = db.rawQuery(
            "SELECT pos, ko, src FROM en_senses WHERE word_id = ? ORDER BY rank", arrayOf(id.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(KoSense(c.getString(0), c.getString(1), c.getString(2))) } }
        val examples = db.rawQuery(
            "SELECT en, ko FROM en_examples WHERE word_id = ?", arrayOf(id.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(Example(c.getString(0), c.getString(1))) } }
        return EnglishEntry(word, query, ipa, senses, examples, audio, baseForms)
    }

    private fun koWordRow(word: String): Long? =
        db.rawQuery("SELECT id FROM ko_words WHERE word = ?", arrayOf(word)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }

    private fun koHasGoodSenses(id: Long): Boolean =
        db.rawQuery("SELECT 1 FROM ko_senses WHERE word_id = ? AND src <> 'kengdic' LIMIT 1", arrayOf(id.toString()))
            .use { it.moveToFirst() }

    fun lookupKorean(raw: String): KoreanEntry? {
        val cands = KoreanStemmer.candidates(raw)
        if (cands.isEmpty()) return null
        val query = cands.first()
        // 1) 품질 좋은 뜻이 있는 원형 2) 활용형 표(먹었다 → 먹다) 3) 조사를 뗀 형태 4) 보충 사전만 있는 원형
        val ordered = LinkedHashSet<String>()
        for (cand in cands) {
            db.rawQuery("SELECT base FROM ko_forms WHERE form = ?", arrayOf(cand)).use { c ->
                while (c.moveToNext()) {
                    val base = c.getString(0)
                    if (koWordRow(base)?.let(::koHasGoodSenses) == true) ordered += base
                }
            }
            val id = koWordRow(cand)
            if (id != null && koHasGoodSenses(id)) ordered += cand
        }
        ordered += cands
        for (cand in ordered) {
            val id = koWordRow(cand) ?: continue
            val senses = db.rawQuery(
                "SELECT pos, en, src FROM ko_senses WHERE word_id = ? ORDER BY rank", arrayOf(id.toString()),
            ).use { c -> buildList { while (c.moveToNext()) add(EnSense(c.getString(0), c.getString(1), c.getString(2))) } }
            val examples = db.rawQuery(
                "SELECT ko, en FROM ko_examples WHERE word_id = ?", arrayOf(id.toString()),
            ).use { c -> buildList { while (c.moveToNext()) add(Example(c.getString(0), c.getString(1))) } }
            return KoreanEntry(cand, query, senses, examples)
        }
        return null
    }

    /** 검색창 자동완성(영어/한국어 자동 판별). 자주 쓰는 단어가 먼저 나온다. */
    fun suggestions(prefix: String, limit: Int = 30): List<String> {
        val p = prefix.trim()
        if (p.isEmpty()) return emptyList()
        if (Script.isKorean(p)) {
            // 한글은 범위 검색으로 인덱스를 쓴다.
            return db.rawQuery(
                "SELECT word FROM ko_words WHERE word >= ? AND word < ? ORDER BY (word = ?) DESC, freq DESC, length(word), word LIMIT $limit",
                arrayOf(p, p + '\uFFFF', p),
            ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        }
        val escaped = p.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val table = "en_words"
        return db.rawQuery(
            "SELECT word FROM $table WHERE word LIKE ? ESCAPE '\\' ORDER BY (word = ?) DESC, freq DESC, length(word), word LIMIT $limit",
            arrayOf("$escaped%", p),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    }

    /** 철자가 틀린 영어 단어의 교정 후보. 첫 글자가 같고 길이가 비슷한 단어 중에서 고른다. */
    fun spellSuggestions(raw: String): List<String> {
        val w = Morphy.normalize(raw)
        if (w.length < 3 || w.contains(' ')) return emptyList()
        // rawQuery 인자는 문자열로 묶여 숫자와 비교되지 않으므로, 길이(정수)는 쿼리에 직접 넣는다.
        val minLen = w.length - 2
        val maxLen = w.length + 2
        val cands = db.rawQuery(
            """SELECT word, freq FROM en_words WHERE word LIKE ? AND length(word) BETWEEN $minLen AND $maxLen
               AND word NOT LIKE '% %' ORDER BY freq DESC LIMIT 20000""",
            arrayOf("${w.first()}%"),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getInt(1)) } }
        val firstLetter = SpellCorrector.suggest(w, cands)
        if (firstLetter.size >= 3) return firstLetter
        // 첫 글자를 틀린 경우(예: "nowledge")를 위해 자주 쓰는 단어 전체에서도 찾는다.
        val common = db.rawQuery(
            "SELECT word, freq FROM en_words WHERE freq > 0 AND length(word) BETWEEN $minLen AND $maxLen",
            null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getInt(1)) } }
        return (firstLetter + SpellCorrector.suggest(w, common)).distinct().take(5)
    }

    /** 퀴즈 오답 보기용: 임의 영어 단어의 첫 한국어 뜻. */
    fun randomKoreanMeanings(count: Int, exclude: Set<String>): List<String> {
        val out = LinkedHashSet<String>()
        val maxId = db.rawQuery("SELECT MAX(id) FROM en_words WHERE freq > 2", null).use { it.moveToFirst(); it.getLong(0) }
        var guard = 0
        while (out.size < count && guard++ < count * 30) {
            val id = Random.nextLong(1, maxId + 1)
            db.rawQuery(
                """SELECT s.ko FROM en_senses s JOIN en_words w ON w.id = s.word_id
                   WHERE w.id = ? AND w.freq > 2 AND s.src <> 'mt' ORDER BY s.rank LIMIT 1""",
                arrayOf(id.toString()),
            ).use { c -> if (c.moveToFirst()) c.getString(0).takeIf { it !in exclude }?.let { out += it } }
        }
        return out.toList()
    }

    /** 원어민·합성 음성 출처 표기용. */
    fun attributions(): List<Triple<String, String, String>> =
        db.rawQuery("SELECT title, author, license FROM attribution ORDER BY title", null).use { c ->
            buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "")) }
        }

    companion object {
        private const val DB_NAME = "dictionary.db"
        private const val KEY_VERSION = "db_version"
    }
}
