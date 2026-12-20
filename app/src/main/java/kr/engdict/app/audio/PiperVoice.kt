package kr.engdict.app.audio

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.json.JSONObject
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer

/**
 * Piper 음성 모델(VITS, ONNX)을 ONNX Runtime으로 직접 실행한다.
 * 목소리: en_US-norman-medium (퍼블릭 도메인, 처음부터 따로 학습된 모델).
 */
class PiperVoice(model: ByteArray, configJson: String) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val idMap: Map<Int, Long>
    val sampleRate: Int
    private val noiseScale: Float
    private val noiseW: Float

    init {
        val cfg = JSONObject(configJson)
        idMap = phonemeIdMap(cfg)
        sampleRate = cfg.getJSONObject("audio").getInt("sample_rate")
        val inf = cfg.optJSONObject("inference")
        noiseScale = inf?.optDouble("noise_scale", 0.667)?.toFloat() ?: 0.667f
        noiseW = inf?.optDouble("noise_w", 0.8)?.toFloat() ?: 0.8f
        val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
        session = env.createSession(model, opts)
    }

    /** IPA 기호열 → 음성(PCM float, -1..1). lengthScale이 클수록 느리게 읽는다. */
    fun synthesize(phonemes: String, lengthScale: Float = 1.1f): FloatArray {
        val ids = phonemeIds(phonemes, idMap)
        if (ids.size <= 3) return FloatArray(0)
        val input = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong()))
        val lengths = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(ids.size.toLong())), longArrayOf(1))
        val scales = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(noiseScale, lengthScale, noiseW)), longArrayOf(3))
        try {
            session.run(mapOf("input" to input, "input_lengths" to lengths, "scales" to scales)).use { out ->
                val tensor = out[0] as OnnxTensor
                val buf = tensor.floatBuffer
                return FloatArray(buf.remaining()).also { buf.get(it) }
            }
        } finally {
            input.close(); lengths.close(); scales.close()
        }
    }

    override fun close() {
        session.close()
    }

    companion object {
        private const val PAD = "_"
        private const val BOS = "^"
        private const val EOS = "$"

        fun phonemeIdMap(cfg: JSONObject): Map<Int, Long> {
            val map = cfg.getJSONObject("phoneme_id_map")
            val out = HashMap<Int, Long>()
            for (key in map.keys()) {
                val cp = key.codePointAt(0)
                out[cp] = map.getJSONArray(key).getLong(0)
            }
            return out
        }

        /** Piper 규칙: ^ _ p1 _ p2 _ ... $ (모르는 기호는 건너뛴다). */
        fun phonemeIds(phonemes: String, idMap: Map<Int, Long>): LongArray {
            val pad = idMap.getValue(PAD.codePointAt(0))
            val out = ArrayList<Long>(phonemes.length * 2 + 3)
            out += idMap.getValue(BOS.codePointAt(0))
            out += pad
            val nfd = Normalizer.normalize(phonemes, Normalizer.Form.NFD)
            var i = 0
            while (i < nfd.length) {
                val cp = nfd.codePointAt(i)
                i += Character.charCount(cp)
                val id = idMap[cp] ?: continue
                out += id
                out += pad
            }
            out += idMap.getValue(EOS.codePointAt(0))
            return out.toLongArray()
        }
    }
}
