package kr.engdict.app.ui

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.tasks.await
import com.google.mlkit.vision.digitalink.recognition.Ink as MlInk

/**
 * 손글씨 인식기. 결과는 사전 검색어로 다듬은 후보 목록(가장 그럴듯한 것이 먼저)이다.
 * [preContext]는 이미 입력된 글자로, 앞 글자에 이어 쓰는 글자를 더 잘 맞히는 데 쓴다.
 */
interface HandwritingEngine : AutoCloseable {
    suspend fun recognize(strokes: List<InkStroke>, area: Pair<Float, Float>, singleChar: Boolean, preContext: String): List<String>
    override fun close() {}
}

/** 사용자가 비교해 보고 고를 수 있는 인식기 종류. */
enum class HandwritingEngineKind(val label: String, val needs: List<String>) {
    Ocr("앱 내장", emptyList()),
    InkAuto("자동", listOf("en-US", "ko")),
    InkEn("영어", listOf("en-US")),
    InkKo("한글", listOf("ko")),
}

/** 앱에 들어 있는 ML Kit 글자 인식기(한글+영어)로 손글씨를 그림으로 그려 읽는다. 인터넷이 필요 없다. */
class OcrHandwritingEngine : HandwritingEngine {
    private val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())

    override suspend fun recognize(strokes: List<InkStroke>, area: Pair<Float, Float>, singleChar: Boolean, preContext: String): List<String> {
        val bmp = HandwritingImage.render(strokes.map { it.points }) ?: return emptyList()
        val result = recognizer.process(InputImage.fromBitmap(bmp, 0)).await()
        return listOf(HandwritingText.clean(result.text, singleChar)).filter { it.isNotEmpty() }
    }

    override fun close() = recognizer.close()
}

/**
 * ML Kit Digital Ink: 획의 순서와 시간까지 보고 읽는 손글씨 전용 인식기.
 * 언어 모델(언어마다 약 20MB)은 처음 한 번 인터넷으로 받아야 하고, 받은 뒤에는 인터넷 없이 동작한다.
 */
class DigitalInkEngine(private val tags: List<String>) : HandwritingEngine {
    private val recognizers = HashMap<String, DigitalInkRecognizer>()

    private fun recognizer(tag: String) = recognizers.getOrPut(tag) {
        val options = DigitalInkRecognizerOptions.builder(DigitalInkModels.model(tag)).setMaxResultCount(8).build()
        DigitalInkRecognition.getClient(options)
    }

    override suspend fun recognize(strokes: List<InkStroke>, area: Pair<Float, Float>, singleChar: Boolean, preContext: String): List<String> {
        if (strokes.isEmpty()) return emptyList()
        val ink = MlInk.builder().apply {
            for (s in strokes) {
                val sb = MlInk.Stroke.builder()
                s.points.forEachIndexed { i, p -> sb.addPoint(MlInk.Point.create(p.x, p.y, s.times.getOrElse(i) { 0L })) }
                addStroke(sb.build())
            }
        }.build()
        val context = RecognitionContext.builder()
            .setPreContext(if (singleChar) preContext.takeLast(20) else "")
            .setWritingArea(WritingArea(area.first.coerceAtLeast(1f), area.second.coerceAtLeast(1f)))
            .build()
        val perTag = tags.map { tag ->
            val r = recognizer(tag).recognize(ink, context).await()
            r.candidates.map { HandwritingText.clean(it.text, singleChar) }.filter { it.isNotEmpty() }
        }
        return onlyScript(merge(perTag), tags)
    }

    override fun close() = recognizers.values.forEach { it.close() }

    companion object {
        /**
         * 한 언어만 고른 경우 다른 글자의 후보는 뺀다. 한국어 모델은 알파벳(o, l 등)을 내기도 하고,
         * 영어 모델은 드물게 한글을 내므로 고른 언어의 글자만 남긴다.
         */
        fun onlyScript(candidates: List<String>, tags: List<String>): List<String> = when (tags) {
            listOf("ko") -> candidates.filter { c -> c.any { it in '가'..'힣' } && c.none { it in 'a'..'z' || it in 'A'..'Z' } }
            listOf("en-US") -> candidates.filter { c -> c.none { it in '가'..'힣' } }
            else -> candidates
        }

        /**
         * 여러 언어 모델의 후보를 하나로 합친다. 한국어 모델의 1등 후보가 한글이면 한국어 후보를 먼저,
         * 아니면 영어 후보를 먼저 둔다(한국어 모델은 영어를 써도 비슷한 한글로 읽는 경우가 많다).
         */
        fun merge(perTag: List<List<String>>): List<String> {
            val ordered = if (perTag.size == 2) {
                val (en, ko) = perTag
                val koFirst = ko.firstOrNull()?.any { it in '가'..'힣' } == true
                if (koFirst) ko + en else en + ko
            } else perTag.flatten()
            return ordered.distinct().take(6)
        }
    }
}

/** Digital Ink 언어 모델 받기·확인. */
object DigitalInkModels {
    fun model(tag: String): DigitalInkRecognitionModel {
        val id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag)
            ?: error("Digital Ink에 없는 언어: $tag")
        return DigitalInkRecognitionModel.builder(id).build()
    }

    suspend fun isDownloaded(tag: String): Boolean =
        RemoteModelManager.getInstance().isModelDownloaded(model(tag)).await()

    suspend fun download(tag: String) {
        RemoteModelManager.getInstance().download(model(tag), DownloadConditions.Builder().build()).await()
    }

    suspend fun delete(tag: String) {
        RemoteModelManager.getInstance().deleteDownloadedModel(model(tag)).await()
    }
}

/** 손글씨 결과 후보를 화면에 이미 넣은 글자에 반영한다. */
object CandidateText {
    /** [text] 끝에 붙어 있던 [last]를 [chosen]으로 바꾼다. 끝이 [last]가 아니면 그대로 끝에 붙인다. */
    fun replaceLast(text: String, last: String, chosen: String): String =
        if (last.isNotEmpty() && text.endsWith(last)) text.dropLast(last.length) + chosen else text + chosen
}
