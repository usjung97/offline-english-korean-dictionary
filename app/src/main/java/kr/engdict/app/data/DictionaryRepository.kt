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

    /** 음성 합성용 발음기호(CMUdict에서 만든 en_phon 표). 소문자 단어로 찾는다. */
    fun phonemes(word: String): String? =
        db.rawQuery("SELECT ph FROM en_phon WHERE word = ?", arrayOf(word)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    // ------------------------------------------------------------------ 검색

    /** 입력/촬영한 글자를 영어 또는 한국어 사전에서 찾는다(글자 종류로 자동 판별). */
    fun lookup(raw: String): LookupResult {
        val text = raw.trim()
        return if (Script.isKorean(text)) {
            lookupKorean(text)?.let { LookupResult.Korean(it) }
                // 띄어 쓴 말이면 한국어 숙어로 찾아 본다(발이 넓어서 → 발이 넓다).
                ?: (if (' ' in text) searchKoIdioms(text, 1).firstOrNull()?.let { lookupKorean(it.phrase) } else null)
                    ?.let { LookupResult.Korean(it) }
                ?: LookupResult.NotFound(text, suggestions(text, 5))
        } else {
            lookupEnglish(text)?.let { LookupResult.English(it) }
                // 여러 단어면 숙어로 찾아 본다(looked forward to → look forward to, make up my mind → make up one's mind).
                ?: (if (' ' in text) searchIdioms(text, 1).firstOrNull()?.let { lookupEnglish(it.phrase) } else null)
                    ?.let { LookupResult.English(it) }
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

    /** 화면에 보여 줄 만한 영어 뜻인지: 활용형 안내, 한자 한 글자 풀이(奈: how), 영어 단어가 없는 조각(<, N)은 뺀다. */
    private fun showable(en: String): Boolean =
        !isFormGloss(en) && !HANJA_GLOSS.containsMatchIn(en) && HAS_WORD.containsMatchIn(en)

    /** "주다의 활용형"처럼 다른 단어를 가리키기만 하는 뜻풀이. */
    private fun isFormGloss(en: String): Boolean = FORM_GLOSS.containsMatchIn(en)

    private fun koSenses(id: Long): List<EnSense> = db.rawQuery(
        "SELECT pos, en, src FROM ko_senses WHERE word_id = ? ORDER BY rank", arrayOf(id.toString()),
    ).use { c -> buildList { while (c.moveToNext()) add(EnSense(c.getString(0), c.getString(1), c.getString(2))) } }

    /** 뜻의 질: 2 = Wiktionary 고유 뜻, 1 = 다른 사전의 고유 뜻, 0 = 활용형 안내나 보충 사전뿐. */
    private fun koQuality(senses: List<EnSense>): Int {
        val own = senses.filterNot { isFormGloss(it.en) }
        return when {
            own.any { it.src == "wikt" } -> 2
            own.any { it.src != "kengdic" } -> 1
            else -> 0
        }
    }

    private fun koForms(form: String): List<String> =
        db.rawQuery("SELECT base FROM ko_forms WHERE form = ?", arrayOf(form)).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    /**
     * 한국어 어절을 찾는다. 조사·어미 때문에 여러 표제어가 될 수 있으므로(나는 → 나/날다, 주어의 → 주어/주다)
     * 점수가 가장 높은 표제어를 보여 주고, 나머지는 [KoreanEntry.alternatives]로 골라 볼 수 있게 한다.
     */
    fun lookupKorean(raw: String): KoreanEntry? {
        val cands = KoreanStemmer.candidates(raw)
        if (cands.isEmpty()) return null
        val query = cands.first()
        val info = HashMap<String, Pair<Long, List<EnSense>>?>()
        fun load(w: String) = info.getOrPut(w) { koWordRow(w)?.let { it to koSenses(it) } }
        val score = LinkedHashMap<String, Int>()
        fun put(w: String, s: Int) { if (s > (score[w] ?: Int.MIN_VALUE)) score[w] = s }
        fun goodBases(w: String) = koForms(w).filter { b -> load(b)?.let { koQuality(it.second) >= 1 } == true }

        cands.forEachIndexed { i, cand ->
            val entry = load(cand)
            val q = entry?.let { koQuality(it.second) } ?: -1
            val bases = goodBases(cand)
            if (i == 0) {
                // 입력한 어절 그대로
                if (entry != null) put(cand, when {
                    q == 2 -> 100
                    q == 1 && bases.isEmpty() -> 85
                    q == 1 -> 50   // 먹었다처럼 활용형을 표제어로 둔 보충 항목
                    else -> 30
                })
                bases.forEach { put(it, 90) }       // 먹었다 → 먹다
            } else {
                // 조사를 뗀 형태: 학교에서 → 학교, 주어의 → 주어
                if (entry != null && q >= 1) {
                    val solid = cand.length >= 2 || cand in KoreanStemmer.commonShortNouns
                    put(cand, (if (solid) 95 else 40) - i)   // 사과를 → '사' 같은 한 글자 조각은 낮게
                } else if (entry != null) put(cand, 25 - i)
                bases.forEach { put(it, 70 - i) }
            }
        }
        // 활용형 표에 없는 어미: 먹으면서 → 먹다
        KoreanStemmer.verbStems(query).forEach { v ->
            if (load(v)?.let { koQuality(it.second) >= 1 } == true) put(v, 60)
        }
        if (score.isEmpty()) return null

        val ranked = score.entries.sortedByDescending { it.value }.map { it.key }
        val main = ranked.first()
        val (id, allSenses) = load(main)!!
        // 다른 표제어를 가리키기만 하는 뜻은 선택지로 대신 보여 준다.
        // 한자 한 글자의 뜻풀이(奈: how)는 아이에게 혼란스러워 뺀다.
        val senses = allSenses.filter { showable(it.en) }.ifEmpty { allSenses }
        val alternatives = ranked.drop(1).mapNotNull { w ->
            if ((score[w] ?: 0) < 45) return@mapNotNull null
            // 보충 사전이 어절(말을)을 따로 둔 경우: 조사를 뗀 표제어(말)와 같은 내용이므로 뺀다.
            if (w == query && main != query && query.startsWith(main)) return@mapNotNull null
            val (_, ss) = load(w) ?: return@mapNotNull null
            // 활용형만 담은 항목(먹었다, 아름다운)은 기본형과 겹치므로 빼고, 고유한 뜻이 있는 표제어만 보여 준다.
            if (koQuality(ss) == 0 && score.size > 1) return@mapNotNull null
            if (koQuality(ss) == 1 && goodBases(w).isNotEmpty()) return@mapNotNull null
            val first = ss.firstOrNull { showable(it.en) } ?: return@mapNotNull null
            w to first.en
        }.take(5)
        val examples = db.rawQuery(
            "SELECT ko, en FROM ko_examples WHERE word_id = ?", arrayOf(id.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(Example(c.getString(0), c.getString(1))) } }
        return KoreanEntry(main, query, senses, examples, alternatives)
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
                   WHERE w.id = ? AND w.freq > 2 AND s.src NOT LIKE 'mt%' ORDER BY s.rank LIMIT 1""",
                arrayOf(id.toString()),
            ).use { c -> if (c.moveToFirst()) c.getString(0).takeIf { it !in exclude }?.let { out += it } }
        }
        return out.toList()
    }

    /** 원어민·합성 음성 출처 표기용. */
    // ---------------------------------------------------------------- 숙어

    /** 한 단어의 기본형 후보 묶음(looked → look, took → take, mice → mouse). */
    private fun alts(word: String): Set<String> {
        val w = Idioms.clean(word)
        if (w.isEmpty()) return emptySet()
        val out = linkedSetOf(w)
        db.rawQuery("SELECT base FROM en_exceptions WHERE inflected = ?", arrayOf(w)).use { c ->
            while (c.moveToNext()) out += c.getString(0)
        }
        out += Morphy.candidates(w)
        return out
    }

    private data class IdiomRow(val id: Long, val phrase: String, val tokens: List<String>, val quality: Int)

    /** [anchor]의 기본형 후보 중 하나가 들어 있는 숙어들. */
    private fun idiomsContaining(anchor: Set<String>, limit: Int = 400): List<IdiomRow> {
        val out = LinkedHashMap<Long, IdiomRow>()
        for (a in anchor) {
            if (a.length < 2 && a != "a") continue
            db.rawQuery(
                "SELECT word_id, phrase, norm, quality FROM en_idioms WHERE (' ' || norm || ' ') LIKE ? LIMIT $limit",
                arrayOf("% $a %"),
            ).use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    out.getOrPut(id) { IdiomRow(id, c.getString(1), c.getString(2).split(' '), c.getInt(3)) }
                }
            }
        }
        return out.values.toList()
    }

    private fun firstMeaning(wordId: Long): String =
        db.rawQuery(
            "SELECT ko FROM en_senses WHERE word_id = ? ORDER BY (src LIKE 'mt%'), rank LIMIT 1", arrayOf(wordId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else "" }

    /** 고를 단어: 기능어가 아닌 가장 긴 단어(숙어 후보를 좁히는 데 쓴다). */
    private fun anchorIndex(words: List<String>): Int =
        words.indices.maxByOrNull { i -> (if (words[i] in IDIOM_STOP) 0 else 100) + words[i].length } ?: 0

    /**
     * 숙어 찾기. 검색어의 단어가 순서대로 들어 있는 숙어를 꼭 맞는 것 → 사람이 만든 뜻이 있는 것 → 짧은 것 순으로.
     * 한 단어만 넣으면 그 단어가 들어간 숙어를 모두 보여 준다(take → take care, take off …).
     */
    fun searchIdioms(query: String, limit: Int = 50): List<IdiomHit> {
        if (Script.isKorean(query)) return searchKoIdioms(query, limit)
        val words = query.split(Regex("\\s+")).map { Idioms.clean(it) }.filter { it.isNotEmpty() }
        if (words.isEmpty() || Script.isKorean(query)) return emptyList()
        val q = words.map { alts(it) }
        val anchor = q[anchorIndex(words)]
        return idiomsContaining(anchor)
            .mapNotNull { r -> Idioms.subsequence(q, r.tokens).takeIf { it >= 0 }?.let { r to it } }
            .sortedWith(compareBy({ it.second }, { -it.first.quality }, { it.first.tokens.size }, { it.first.phrase }))
            .take(limit)
            .map { (r, _) -> IdiomHit(r.phrase, firstMeaning(r.id)) }
    }

    private data class KoIdiom(val id: Long, val phrase: String, val key: String)

    /** 한국어 숙어는 수가 적어 한 번 읽어 두고 메모리에서 찾는다. */
    private val koIdioms: List<KoIdiom> by lazy {
        runCatching {
            db.rawQuery("SELECT word_id, phrase, key FROM ko_idioms", null).use { c ->
                buildList { while (c.moveToNext()) add(KoIdiom(c.getLong(0), c.getString(1), c.getString(2))) }
            }
        }.getOrDefault(emptyList())
    }

    private fun firstEnMeaning(wordId: Long): String =
        db.rawQuery(
            "SELECT en FROM ko_senses WHERE word_id = ? ORDER BY (src LIKE 'mt%'), rank LIMIT 1", arrayOf(wordId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else "" }

    /**
     * 한국어 숙어 찾기. 띄어쓰기는 무시한다.
     *  - 숙어 안에 검색어가 들어 있으면(시치미 → 시치미를 떼다)
     *  - 검색어가 활용된 숙어이면(발이 넓어서 → 발이 넓다, 시치미를 뗐다 → 시치미를 떼다)
     */
    fun searchKoIdioms(query: String, limit: Int = 50): List<IdiomHit> {
        val q = query.replace(" ", "").trim()
        if (q.isEmpty()) return emptyList()
        return koIdioms.mapNotNull { k ->
            val stem = k.key.removeSuffix("다")
            val score = when {
                k.key == q -> 0
                stem.length >= 2 && q.startsWith(stem) -> 1
                k.key.contains(q) -> 2
                stem.length >= 4 && q.startsWith(stem.dropLast(1)) -> 3
                else -> return@mapNotNull null
            }
            k to score
        }.sortedWith(compareBy({ it.second }, { it.first.key.length }, { it.first.phrase }))
            .take(limit)
            .map { (k, _) -> IdiomHit(k.phrase, firstEnMeaning(k.id)) }
    }

    /** 한국어 단어 화면용: 이 단어(뒤에 조사가 붙은 것 포함)가 들어간 숙어. 눈 → 눈이 높다, 눈에 띄다 */
    fun koIdiomsWith(word: String, limit: Int = 60): List<IdiomHit> {
        val w = word.trim()
        if (w.isEmpty() || ' ' in w) return emptyList()
        return koIdioms.filter { k ->
            k.phrase.split(' ').any { t -> t == w || (t.startsWith(w) && t.substring(w.length) in KO_PARTICLES) }
        }.sortedWith(compareBy({ it.phrase.length }, { it.phrase }))
            .take(limit)
            .map { IdiomHit(it.phrase, firstEnMeaning(it.id)) }
    }

    /** 단어 화면용: 이 단어가 들어간 숙어(단어 자신은 빼고). */
    fun idiomsWith(word: String, limit: Int = 60): List<IdiomHit> {
        if (' ' in word.trim()) return emptyList()
        if (Script.isKorean(word)) return koIdiomsWith(word, limit)
        val a = alts(word)
        return idiomsContaining(a)
            .filter { r -> r.tokens.any { it in a } }
            .sortedWith(compareBy({ -it.quality }, { it.tokens.size }, { it.phrase }))
            .take(limit)
            .map { IdiomHit(it.phrase, firstMeaning(it.id)) }
    }

    /** 카메라용: 책의 한 줄에서 [index]번째 단어를 포함하는 숙어(긴 것부터). */
    fun idiomsInLine(line: List<String>, index: Int, limit: Int = 3): List<IdiomHit> {
        if (index !in line.indices) return emptyList()
        val words = line.map { Idioms.clean(it) }
        val q = words.map { alts(it) }
        return idiomsContaining(q[index])
            .filter { r -> r.tokens.size <= line.size + 2 && Idioms.inLine(q, r.tokens, index) }
            .sortedWith(compareBy({ -it.tokens.size }, { -it.quality }, { it.phrase }))
            .take(limit)
            .map { IdiomHit(it.phrase, firstMeaning(it.id)) }
    }

    fun attributions(): List<Triple<String, String, String>> =
        db.rawQuery("SELECT title, author, license FROM attribution ORDER BY title", null).use { c ->
            buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "")) }
        }

    companion object {
        private val KO_PARTICLES = setOf(
            "이", "가", "을", "를", "은", "는", "에", "에서", "에게", "의", "도", "만", "으로", "로", "와", "과",
            "이나", "나", "보다", "처럼", "까지", "부터", "이랑", "랑", "하고",
        )
        private val IDIOM_STOP = setOf("a", "an", "the", "to", "of", "in", "on", "at", "for", "with", "by", "up", "out",
            "one's", "someone", "something", "it", "and", "my", "your", "his", "her", "our", "their")

        private val HAS_WORD = Regex("[A-Za-z]{2}")
        private val HANJA_GLOSS = Regex("^[\\u3400-\\u9FFF\\uF900-\\uFAFF]+\\s*:")
        private val FORM_GLOSS = Regex(
            "(form|adnominal|infinitive|conjugation|conjunctive|contraction|abbreviation|determiner|tense|participle|honorific|stem)( form)? of |-marked form of|: see -",
            RegexOption.IGNORE_CASE,
        )
        private const val DB_NAME = "dictionary.db"
        private const val KEY_VERSION = "db_version"
    }
}
