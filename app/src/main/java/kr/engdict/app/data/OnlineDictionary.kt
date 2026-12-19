package kr.engdict.app.data

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Free Dictionary API(https://dictionaryapi.dev)로 발음기호와 추가 뜻·예문을 가져온다.
 * 인터넷이 없거나 실패하면 null을 돌려주고, 앱은 내장 사전만으로 동작한다.
 */
object OnlineDictionary {
    private const val BASE = "https://api.dictionaryapi.dev/api/v2/entries/en/"

    fun fetch(word: String): OnlineInfo? = try {
        val url = URL(BASE + URLEncoder.encode(word, "UTF-8").replace("+", "%20"))
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 6000
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode != 200) null
            else parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    } catch (e: Exception) {
        null
    }

    private fun parse(json: String): OnlineInfo? {
        val entries = JSONArray(json)
        var phonetic: String? = null
        val meanings = ArrayList<OnlineMeaning>()
        for (i in 0 until entries.length()) {
            val e = entries.getJSONObject(i)
            if (phonetic == null) {
                phonetic = e.optString("phonetic").takeIf { it.isNotBlank() }
                val ph = e.optJSONArray("phonetics")
                if (phonetic == null && ph != null) {
                    for (j in 0 until ph.length()) {
                        val t = ph.getJSONObject(j).optString("text")
                        if (t.isNotBlank()) { phonetic = t; break }
                    }
                }
            }
            val ms = e.optJSONArray("meanings") ?: continue
            for (j in 0 until ms.length()) {
                val m = ms.getJSONObject(j)
                val pos = m.optString("partOfSpeech")
                val defs = m.optJSONArray("definitions") ?: continue
                for (k in 0 until defs.length()) {
                    val d = defs.getJSONObject(k)
                    meanings += OnlineMeaning(
                        partOfSpeech = pos,
                        definition = d.optString("definition"),
                        example = d.optString("example").takeIf { it.isNotBlank() },
                    )
                }
            }
        }
        if (phonetic == null && meanings.isEmpty()) return null
        return OnlineInfo(phonetic, meanings)
    }
}
