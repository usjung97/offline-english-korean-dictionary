package kr.engdict.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.engdict.app.audio.PronunciationPlayer
import kr.engdict.app.data.AudioRef
import kr.engdict.app.data.DictionaryRepository
import kr.engdict.app.data.IdiomHit
import kr.engdict.app.data.LookupResult
import kr.engdict.app.data.WordbookItem
import kr.engdict.app.data.WordbookRepository
import kotlin.random.Random

data class QuizQuestion(
    val word: String,
    val options: List<String>,
    val answerIndex: Int,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val dict = DictionaryRepository(app)
    private val wordbook = WordbookRepository(app)
    private val player = PronunciationPlayer(app) { dict.phonemes(it) }

    var wordbookItems by mutableStateOf<List<WordbookItem>>(emptyList())
        private set

    init {
        viewModelScope.launch(Dispatchers.IO) {
            dict.warmUp()
            val items = wordbook.all()
            withContext(Dispatchers.Main) { wordbookItems = items }
            runCatching { player.warmUp() }
        }
    }

    private fun refreshWordbook() {
        viewModelScope.launch(Dispatchers.IO) {
            val items = wordbook.all()
            withContext(Dispatchers.Main) { wordbookItems = items }
        }
    }

    suspend fun lookup(text: String): LookupResult = withContext(Dispatchers.IO) { dict.lookup(text) }

    suspend fun suggestions(prefix: String, limit: Int = 30): List<String> = withContext(Dispatchers.IO) { dict.suggestions(prefix, limit) }

    suspend fun searchIdioms(text: String): List<IdiomHit> = withContext(Dispatchers.IO) { dict.searchIdioms(text) }

    suspend fun idiomsWith(word: String): List<IdiomHit> = withContext(Dispatchers.IO) { dict.idiomsWith(word) }

    suspend fun idiomsInLine(line: List<String>, index: Int): List<IdiomHit> =
        withContext(Dispatchers.IO) { dict.idiomsInLine(line, index) }

    fun play(word: String, audio: AudioRef?) {
        viewModelScope.launch { runCatching { player.play(word, audio) } }
    }

    fun speak(text: String) {
        viewModelScope.launch { runCatching { player.speak(text) } }
    }

    fun isInWordbook(word: String): Boolean = wordbookItems.any { it.word == word }

    fun toggleWordbook(word: String, meaning: String, lang: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (wordbook.contains(word)) wordbook.remove(word) else wordbook.add(word, meaning, lang)
            refreshWordbook()
        }
    }

    fun removeFromWordbook(word: String) {
        viewModelScope.launch(Dispatchers.IO) {
            wordbook.remove(word)
            refreshWordbook()
        }
    }

    /** 단어장의 영어 단어로 "한국어 뜻 고르기" 4지선다 문제를 만든다. 자주 틀린 단어가 더 자주 나온다. */
    suspend fun nextQuestion(previous: String?): QuizQuestion? = withContext(Dispatchers.IO) {
        val items = wordbook.all().filter { it.lang == "en" }
        if (items.isEmpty()) return@withContext null
        val pool = if (items.size > 1) items.filter { it.word != previous } else items
        val weights = pool.map { (1 + it.wrong * 2 - it.correct).coerceIn(1, 10) }
        var r = Random.nextInt(weights.sum())
        val target = pool[weights.indexOfFirst { w -> (r < w).also { r -= w } }]

        val distractors = LinkedHashSet<String>()
        items.filter { it.word != target.word && it.meaning != target.meaning }
            .shuffled().take(3).forEach { distractors += it.meaning }
        if (distractors.size < 3) {
            distractors += dict.randomKoreanMeanings(3 - distractors.size, setOf(target.meaning))
        }
        val options = (distractors.take(3) + target.meaning).shuffled()
        QuizQuestion(target.word, options, options.indexOf(target.meaning))
    }

    fun recordAnswer(word: String, correct: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            wordbook.recordAnswer(word, correct)
            refreshWordbook()
        }
    }

    override fun onCleared() {
        player.release()
    }
}
