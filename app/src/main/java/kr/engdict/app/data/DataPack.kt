package kr.engdict.app.data

import android.content.Context
import android.os.StatFs
import kr.engdict.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * 사전 데이터 묶음(사전 DB, 발음 녹음, 음성 합성 모델). 앱(APK)과 따로 배포한다.
 *
 * 묶음은 zip 파일 하나(`engdict-data-s<SCHEMA>-<버전>.zip`)로, 안에 `pack.json`과 데이터 파일이 들어 있다.
 * `pack.json`은 묶음 버전, 형식 번호(schema), 파일마다 크기와 SHA-256을 적는다(tools/make_data_pack.py가 만든다).
 * 앱은 묶음을 내부 저장소의 `data/`에 풀어 두고 거기서 바로 읽는다.
 *
 * 받는 곳: GitHub Releases에서 태그가 `data-`로 시작하는 가장 최근 릴리스의 zip.
 * 형식이 바뀌어(사전 DB 표가 바뀌는 등) 예전 앱이 읽을 수 없는 묶음은 [SCHEMA]를 올리고 파일 이름에도 넣는다.
 * 그래서 예전 앱은 자기가 읽을 수 있는 묶음만 고른다.
 */
object DataPack {
    /** 이 앱이 읽을 수 있는 데이터 묶음 형식. DB 표 구조나 파일 구성이 바뀌면 올린다. */
    const val SCHEMA = 1

    const val DB = "dictionary.db"
    const val AUDIO = "audio.bin"
    const val VOICE_MODEL = "tts/en_US-norman-medium.onnx"
    const val VOICE_CONFIG = "tts/en_US-norman-medium.onnx.json"
    private val REQUIRED = listOf(DB, AUDIO, VOICE_MODEL, VOICE_CONFIG)

    const val RELEASES_API = "https://api.github.com/repos/usjung97/offline-english-korean-dictionary/releases?per_page=50"
    const val RELEASES_PAGE = "https://github.com/usjung97/offline-english-korean-dictionary/releases"
    private val ASSET_NAME = Regex("""engdict-data-s(\d+)-([0-9][0-9A-Za-z.\-]*)\.zip""")

    data class Info(val version: String, val schema: Int, val totalBytes: Long)

    /** GitHub에서 찾은 받을 수 있는 묶음. */
    data class Remote(val version: String, val url: String, val sizeBytes: Long, val name: String)

    /** 데이터 폴더. 단위 테스트는 저장소의 datapack/files를 바로 읽는다(build.gradle의 engdict.datadir). */
    fun dir(context: Context): File = System.getProperty("engdict.datadir")?.let(::File) ?: File(context.filesDir, "data")
    private fun newDir(context: Context) = File(context.filesDir, "data.new")
    private fun downloadFile(context: Context) = File(context.filesDir, "data-download.zip")

    fun file(context: Context, name: String) = File(dir(context), name)

    /** 설치된 묶음. 없거나, 이 앱이 읽을 수 없는 형식이거나, 파일이 빠졌으면 null. */
    fun installed(context: Context): Info? = readInfo(dir(context))?.takeIf { it.schema == SCHEMA }

    /** 설치는 되어 있지만 이 앱과 형식이 맞지 않는 묶음(앱을 업데이트한 경우). */
    fun installedButIncompatible(context: Context): Info? = readInfo(dir(context))?.takeIf { it.schema != SCHEMA }

    private fun readInfo(d: File): Info? = runCatching {
        val json = JSONObject(File(d, "pack.json").readText())
        val files = json.getJSONObject("files")
        var total = 0L
        for (name in files.keys()) {
            val size = files.getJSONObject(name).getLong("size")
            if (File(d, name).length() != size) return null
            total += size
        }
        if (REQUIRED.any { !files.has(it) }) return null
        Info(json.getString("version"), json.getInt("schema"), total)
    }.getOrNull()

    /**
     * 앱을 시작할 때 부른다.
     * - 지난번에 받아 둔 새 묶음(data.new)이 온전하면 지금 쓰는 묶음과 바꾼다(사전을 연 상태에서는 바꿀 수 없어서).
     * - 예전 버전 앱이 복사해 둔 사전 DB를 지운다.
     */
    fun prepare(context: Context) {
        val fresh = newDir(context)
        if (readInfo(fresh) != null) promote(context)
        else if (fresh.exists()) fresh.deleteRecursively()
        context.getDatabasePath(DB).let { if (it.exists()) context.deleteDatabase(DB) }
    }

    private fun promote(context: Context) {
        val current = dir(context)
        val old = File(context.filesDir, "data.old")
        old.deleteRecursively()
        if (current.exists() && !current.renameTo(old)) current.deleteRecursively()
        if (!newDir(context).renameTo(current)) throw IOException("데이터 폴더를 바꾸지 못했어요")
        old.deleteRecursively()
    }

    // ---------------------------------------------------------------------------------------------
    // 받기

    /**
     * GitHub Releases에서 이 앱이 읽을 수 있는 가장 새 버전의 묶음을 찾는다.
     * 릴리스를 올린 순서나 Latest·Pre-release 표시와 상관없이, 파일 이름의 버전을 비교해 고른다.
     */
    fun findLatest(): Remote? {
        var best: Remote? = null
        for (page in 1..5) {
            val conn = (URL("$RELEASES_API&page=$page").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", userAgent())
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            val releases = try {
                if (conn.responseCode != 200) throw IOException("GitHub 응답 ${conn.responseCode}")
                JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            } finally {
                conn.disconnect()
            }
            pickRelease(releases)?.let { if (best == null || compareVersions(it.version, best!!.version) > 0) best = it }
            if (releases.length() < 50) break
        }
        return best
    }

    /** 릴리스 목록에서 이 앱의 형식에 맞는 묶음 중 버전이 가장 높은 것을 고른다. */
    fun pickRelease(releases: JSONArray): Remote? {
        var best: Remote? = null
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            if (r.optBoolean("draft")) continue
            if (!r.optString("tag_name").startsWith("data-")) continue
            val assets = r.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                val m = ASSET_NAME.matchEntire(a.optString("name")) ?: continue
                if (m.groupValues[1].toInt() != SCHEMA) continue
                val found = Remote(m.groupValues[2], a.getString("browser_download_url"), a.optLong("size"), a.getString("name"))
                if (best == null || compareVersions(found.version, best.version) > 0) best = found
            }
        }
        return best
    }

    /** "2026.12.20" < "2026.12.20.2" < "2027.1.5"처럼 점으로 나눈 숫자를 차례로 비교한다. */
    fun compareVersions(a: String, b: String): Int {
        val x = a.split('.', '-'); val y = b.split('.', '-')
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrNull(i); val q = y.getOrNull(i)
            if (p == null) return -1
            if (q == null) return 1
            val c = (p.toIntOrNull() ?: 0).compareTo(q.toIntOrNull() ?: 0).takeIf { it != 0 } ?: p.compareTo(q)
            if (c != 0) return c
        }
        return 0
    }

    /**
     * 묶음을 받아 설치 준비(data.new)까지 한다. 끊겨도 다시 누르면 이어서 받는다.
     * 다 받은 뒤 [installZip]으로 풀고 검사한다.
     */
    fun download(
        context: Context,
        remote: Remote,
        onProgress: (done: Long, total: Long) -> Unit,
        cancelled: () -> Boolean,
        onPhase: (String) -> Unit = {},
    ) {
        val target = downloadFile(context)
        val marker = File(context.filesDir, "data-download.name")
        if (!marker.exists() || marker.readText() != remote.name) { target.delete(); marker.writeText(remote.name) }
        checkSpace(context, (remote.sizeBytes - target.length()) + remote.sizeBytes * 12 / 10)
        onPhase("받는 중")
        var attempt = 0
        while (true) {
            val have = target.length()
            if (remote.sizeBytes > 0 && have == remote.sizeBytes) break
            val conn = (URL(remote.url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent())
                if (have > 0) setRequestProperty("Range", "bytes=$have-")
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            try {
                val code = conn.responseCode
                val append = code == 206
                if (code != 200 && code != 206) throw IOException("받기 실패 (HTTP $code)")
                val total = if (remote.sizeBytes > 0) remote.sizeBytes else conn.contentLengthLong + (if (append) have else 0)
                var done = if (append) have else 0L
                conn.inputStream.use { input ->
                    FileOutputStream(target, append).use { out ->
                        val buf = ByteArray(1 shl 16)
                        while (true) {
                            if (cancelled()) throw IOException("취소했어요")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            onProgress(done, total)
                        }
                    }
                }
                if (remote.sizeBytes <= 0 || target.length() == remote.sizeBytes) break
            } catch (e: IOException) {
                if (cancelled() || ++attempt >= 5) throw e
                Thread.sleep(2000L * attempt)
            } finally {
                conn.disconnect()
            }
        }
        onPhase("풀고 확인하는 중")
        target.inputStream().use { installZip(context, it, target.length(), onProgress) }
        target.delete()
        marker.delete()
    }

    /**
     * zip 묶음을 data.new에 풀고, 파일마다 크기와 SHA-256을 확인한다.
     * 지금 쓰는 사전이 없으면 바로 바꿔 넣고, 있으면 다음 실행 때 바꾼다.
     * @return 설치한(또는 다음 실행 때 설치될) 묶음 정보
     */
    fun installZip(context: Context, input: InputStream, totalBytes: Long, onProgress: (done: Long, total: Long) -> Unit): Info {
        val fresh = newDir(context).apply { deleteRecursively(); mkdirs() }
        val digests = HashMap<String, String>()
        val sizes = HashMap<String, Long>()
        var packJson: String? = null
        var read = 0L
        val counting = object : InputStream() {
            override fun read(): Int = input.read().also { if (it >= 0) { read++; onProgress(read, totalBytes) } }
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                input.read(b, off, len).also { if (it > 0) { read += it; onProgress(read, totalBytes) } }
        }
        try {
            ZipInputStream(counting.buffered(1 shl 16)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.removePrefix("./")
                    if (entry.isDirectory) continue
                    if (name.contains("..") || name.startsWith("/")) throw IOException("잘못된 파일 이름: $name")
                    if (name == "pack.json") {
                        packJson = zip.readBytes().toString(Charsets.UTF_8)
                        continue
                    }
                    val target = File(fresh, name).apply { parentFile?.mkdirs() }
                    val md = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    FileOutputStream(target).use { out ->
                        val buf = ByteArray(1 shl 16)
                        while (true) {
                            val n = zip.read(buf)
                            if (n < 0) break
                            md.update(buf, 0, n)
                            out.write(buf, 0, n)
                            size += n
                        }
                    }
                    digests[name] = md.digest().joinToString("") { "%02x".format(it) }
                    sizes[name] = size
                }
            }
            val json = JSONObject(packJson ?: throw IOException("사전 데이터 파일이 아니에요 (pack.json 없음)"))
            val schema = json.getInt("schema")
            if (schema != SCHEMA) throw IOException("이 앱 버전과 맞지 않는 사전 데이터예요 (형식 $schema, 필요 $SCHEMA)")
            val files = json.getJSONObject("files")
            for (name in files.keys()) {
                val f = files.getJSONObject(name)
                if (sizes[name] != f.getLong("size") || digests[name] != f.getString("sha256").lowercase()) {
                    throw IOException("파일이 손상됐어요: $name. 다시 받아 주세요.")
                }
            }
            File(fresh, "pack.json").writeText(json.toString())
            val info = readInfo(fresh) ?: throw IOException("필요한 파일이 빠져 있어요")
            // 쓰던 사전이 없으면(첫 설치, 형식이 바뀐 경우) 바로 바꾸고, 있으면 다음 실행 때 바꾼다.
            if (installed(context) == null) promote(context)
            return info
        } catch (e: Exception) {
            fresh.deleteRecursively()
            throw e
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 다른 휴대폰에 주기

    /** 설치된 묶음을 받을 때와 같은 이름. */
    fun exportName(context: Context): String = "engdict-data-s$SCHEMA-${installed(context)?.version ?: "unknown"}.zip"

    /**
     * 설치된 묶음을 받을 때와 같은 zip으로 다시 묶는다. 다른 휴대폰에서 "내려받은 파일에서 가져오기"로 넣을 수 있다.
     * 이미 압축된 발음 묶음과 음성 모델은 다시 압축하지 않아 빠르다.
     */
    fun exportZip(context: Context, out: java.io.OutputStream, onProgress: (done: Long, total: Long) -> Unit) {
        val d = dir(context)
        val info = installed(context) ?: throw IOException("설치된 사전 데이터가 없어요")
        val json = File(d, "pack.json").readText()
        val names = JSONObject(json).getJSONObject("files").keys().asSequence().toList()
        var done = 0L
        java.util.zip.ZipOutputStream(out.buffered(1 shl 16)).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("pack.json"))
            zip.write(json.toByteArray())
            zip.closeEntry()
            for (name in names) {
                val f = File(d, name)
                val entry = java.util.zip.ZipEntry(name)
                if (name.endsWith(".bin") || name.endsWith(".onnx")) {
                    // STORED 항목은 크기와 CRC를 먼저 적어야 한다.
                    val crc = java.util.zip.CRC32()
                    f.inputStream().use { input ->
                        val buf = ByteArray(1 shl 16)
                        while (true) { val n = input.read(buf); if (n < 0) break; crc.update(buf, 0, n) }
                    }
                    entry.method = java.util.zip.ZipEntry.STORED
                    entry.size = f.length(); entry.compressedSize = f.length(); entry.crc = crc.value
                }
                zip.putNextEntry(entry)
                f.inputStream().use { input ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        zip.write(buf, 0, n)
                        done += n
                        onProgress(done, info.totalBytes)
                    }
                }
                zip.closeEntry()
            }
        }
    }

    /** 보내기용으로 만든 임시 zip(앱 캐시). 보낸 뒤 다음에 화면을 열 때 지운다. */
    fun shareFile(context: Context) = File(File(context.cacheDir, "share"), exportName(context))

    fun clearShareFiles(context: Context) { File(context.cacheDir, "share").deleteRecursively() }

    fun checkFreeSpace(context: Context, needed: Long) = checkSpace(context, needed)

    /** 새 묶음을 받아 두었고 앱을 다시 시작하면 바뀌는 상태인지. */
    fun pendingUpdate(context: Context): Info? = readInfo(newDir(context))

    private fun checkSpace(context: Context, needed: Long) {
        val free = StatFs(context.filesDir.path).availableBytes
        if (needed > 0 && free < needed + 50L * 1024 * 1024) {
            throw IOException("저장공간이 부족해요. ${needed / 1_000_000 + 50}MB 이상 비워 주세요 (지금 ${free / 1_000_000}MB).")
        }
    }

    private fun userAgent() = "OfflineKidsEnglishDictionary/${BuildConfig.VERSION_NAME}"
}
