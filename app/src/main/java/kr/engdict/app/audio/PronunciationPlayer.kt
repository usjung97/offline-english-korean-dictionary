package kr.engdict.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kr.engdict.app.data.AudioRef
import java.io.File

/**
 * 영어 발음 재생. 인터넷이 필요 없다.
 * 1) 앱에 미리 만들어 넣은 발음(assets/audio.bin, Kokoro 미국 남자 음성)
 * 2) 없으면 기기에서 Piper 음성(미국 남자)으로 바로 합성
 */
class PronunciationPlayer(private val context: Context) {

    private var player: MediaPlayer? = null
    private var track: AudioTrack? = null
    private var tts: OfflineTts? = null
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
        val audio = withContext(Dispatchers.Default) {
            ttsLock.withLock {
                val engine = tts ?: createTts().also { tts = it }
                engine.generate(text, 0, 0.9f)
            }
        }
        if (audio.samples.isEmpty()) return
        withContext(Dispatchers.Main) {
            val t = AudioTrack.Builder()
                .setAudioAttributes(attributes())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(audio.sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(audio.samples.size * 4)
                .build()
            t.write(audio.samples, 0, audio.samples.size, AudioTrack.WRITE_BLOCKING)
            t.play()
            track = t
        }
    }

    /** 미리 불러 두기(첫 재생 지연 감소). */
    suspend fun warmUp() = withContext(Dispatchers.Default) {
        ttsLock.withLock { if (tts == null) tts = createTts() }
    }

    private fun createTts(): OfflineTts {
        // espeak-ng-data(발음 규칙)는 파일 경로로만 읽을 수 있어 처음 한 번 내부 저장소로 복사한다.
        val dataDir = File(context.filesDir, "tts/$VOICE/espeak-ng-data")
        val marker = File(dataDir, ".copied")
        if (!marker.exists()) {
            dataDir.deleteRecursively()
            copyAssetDir("tts/$VOICE/espeak-ng-data", dataDir)
            marker.createNewFile()
        }
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = "tts/$VOICE/$VOICE_MODEL",
                    tokens = "tts/$VOICE/tokens.txt",
                    dataDir = dataDir.absolutePath,
                ),
                numThreads = 2,
                debug = false,
                provider = "cpu",
            ),
        )
        return OfflineTts(context.assets, config)
    }

    private fun copyAssetDir(path: String, dst: File) {
        val children = context.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            dst.parentFile?.mkdirs()
            context.assets.open(path).use { input -> dst.outputStream().use { input.copyTo(it) } }
            return
        }
        dst.mkdirs()
        for (child in children) copyAssetDir("$path/$child", File(dst, child))
    }

    fun stop() {
        player?.let { runCatching { it.stop(); it.release() } }
        player = null
        track?.let { runCatching { it.stop(); it.release() } }
        track = null
    }

    fun release() {
        stop()
        tts?.release()
        tts = null
    }

    private fun attributes() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    companion object {
        const val AUDIO_PACK = "audio.bin"
        const val VOICE = "vits-piper-en_US-joe-medium"
        const val VOICE_MODEL = "en_US-joe-medium.onnx"
    }
}
