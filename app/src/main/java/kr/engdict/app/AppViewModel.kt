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
import kr.engdict.app.data.DictionaryRepository
import kr.engdict.app.data.Entry
import kr.engdict.app.data.OnlineDictionary
import kr.engdict.app.data.OnlineInfo
import kr.engdict.app.data.WordbookItem
import kr.engdict.app.data.WordbookRepository
import kotlin.random.Random

data class QuizQuestion(
    val lemma: String,
    val options: List<String>,
    val answerIndex: Int,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val dict = DictionaryRepository(app)
    private val wordbook = WordbookRepository(app)

    var wordbookItems by mutableStateOf<List<WordbookItem>>(emptyList())
        private set

    init {
        viewModelScope.launch(Dispatchers.IO) {
            dict.warmUp()
            val items = wordbook.all()
            withContext(Dispatchers.Main) { wordbookItems = items }
        }
    }

    private fun refreshWordbook() {
        viewModelScope.launch(Dispatchers.IO) {
            val items = wordbook.all()
            withContext(Dispatchers.Main) { wordbookItems = items }
        }
    }

    suspend fun lookup(word: String): Entry? = withContext(Dispatchers.IO) { dict.lookup(word) }

    suspend fun online(word: String): OnlineInfo? = withContext(Dispatchers.IO) { OnlineDictionary.fetch(word) }

    suspend fun suggestions(prefix: String): List<String> = withContext(Dispatchers.IO) { dict.suggestions(prefix) }

    fun isInWordbook(lemma: String): Boolean = wordbookItems.any { it.lemma == lemma }

    fun toggleWordbook(lemma: String, definition: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (wordbook.contains(lemma)) wordbook.remove(lemma) else wordbook.add(lemma, definition)
            refreshWordbook()
        }
    }

    fun removeFromWordbook(lemma: String) {
        viewModelScope.launch(Dispatchers.IO) {
            wordbook.remove(lemma)
            refreshWordbook()
        }
    }

    /** 단어장에서 한 단어를 골라 4지선다 문제를 만든다. 자주 틀린 단어가 더 자주 나온다. */
    suspend fun nextQuestion(previous: String?): QuizQuestion? = withContext(Dispatchers.IO) {
        val items = wordbook.all()
        if (items.isEmpty()) return@withContext null
        val pool = if (items.size > 1) items.filter { it.lemma != previous } else items
        val weights = pool.map { (1 + it.wrong * 2 - it.correct).coerceIn(1, 10) }
        var r = Random.nextInt(weights.sum())
        val target = pool[weights.indexOfFirst { w -> (r < w).also { r -= w } }]

        val distractors = LinkedHashSet<String>()
        items.filter { it.lemma != target.lemma && it.definition != target.definition }
            .shuffled().take(3).forEach { distractors += it.definition }
        if (distractors.size < 3) {
            distractors += dict.randomDefinitions(3 - distractors.size, setOf(target.definition))
        }
        val options = (distractors.take(3) + target.definition).shuffled()
        QuizQuestion(target.lemma, options, options.indexOf(target.definition))
    }

    fun recordAnswer(lemma: String, correct: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            wordbook.recordAnswer(lemma, correct)
            refreshWordbook()
        }
    }
}
