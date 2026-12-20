package kr.engdict.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kr.engdict.app.data.AudioRef

/**
 * 영어 발음 재생. 인터넷이 필요 없다.
 * 1) 앱에 미리 만들어 넣은 발음(assets/audio.bin, Kokoro 미국 남자 음성)
 * 2) 없으면 기기에서 Norman 음성(미국 남자, 퍼블릭 도메인)으로 바로 합성
 *
 * @param phonemeLookup 단어(소문자)의 발음기호를 사전 DB에서 찾는다.
 */
class PronunciationPlayer(private val context: Context, phonemeLookup: (String) -> String?) {

    private var player: MediaPlayer? = null
    private var track: AudioTrack? = null
    private var tts: PiperVoice? = null
    private val phonemizer = Phonemizer(phonemeLookup)
    private val ttsLock = Mutex()

    suspend fun play(word: String, audio: AudioRef?) {
        stop()
        if (audio != null && playBundled(audio)) return
        speak(word)
    }

    private suspend fun playBundled(ref: AudioRef): Boolean = withContext(Dispatchers.Main) {
        runCatching {
            // audio.bin은 압축하지 않고 APK에 넣어(build.gradle의 noCompress) 파일 구간을 바로 재생한다.
            context.assets.openFd(AUDIO_PACK).use { afd ->
                val mp = MediaPlayer()
                mp.setAudioAttributes(attributes())
                mp.setDataSource(afd.fileDescriptor, afd.startOffset + ref.offset, ref.length)
                mp.setOnCompletionListener { it.release(); if (player === it) player = null }
                mp.prepare()
                mp.start()
                player = mp
            }
            true
        }.getOrDefault(false)
    }

    /** 문장(예문)이나 녹음이 없는 단어를 기기에서 합성해 읽는다. */
    suspend fun speak(text: String) {
        stop()
        var rate = 22050
        val samples = withContext(Dispatchers.Default) {
            ttsLock.withLock {
                val engine = tts ?: createTts().also { tts = it }
                rate = engine.sampleRate
                engine.synthesize(phonemizer.phonemize(text))
            }
        }
        if (samples.isEmpty()) return
        withContext(Dispatchers.Main) {
            val t = AudioTrack.Builder()
                .setAudioAttributes(attributes())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 4)
                .build()
            t.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
            t.play()
            track = t
        }
    }

    /** 미리 불러 두기(첫 재생 지연 감소). */
    suspend fun warmUp() = withContext(Dispatchers.Default) {
        ttsLock.withLock { if (tts == null) tts = createTts() }
    }

    private fun createTts(): PiperVoice {
        val model = context.assets.open("tts/$VOICE_MODEL").use { it.readBytes() }
        val config = context.assets.open("tts/$VOICE_CONFIG").bufferedReader().use { it.readText() }
        return PiperVoice(model, config)
    }

    fun stop() {
        player?.let { runCatching { it.stop(); it.release() } }
        player = null
        track?.let { runCatching { it.stop(); it.release() } }
        track = null
    }

    fun release() {
        stop()
        tts?.close()
        tts = null
    }

    private fun attributes() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    companion object {
        const val AUDIO_PACK = "audio.bin"
        const val VOICE_MODEL = "en_US-norman-medium.onnx"
        const val VOICE_CONFIG = "en_US-norman-medium.onnx.json"
    }
}
