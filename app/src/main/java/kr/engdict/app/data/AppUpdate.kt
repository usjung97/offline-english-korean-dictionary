package kr.engdict.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kr.engdict.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 앱 업데이트: GitHub Releases에서 새 버전 APK를 찾아 받고, 안드로이드 설치 화면을 연다.
 *
 * - 태그가 v와 숫자 네 자리이고(v0.1.1.1), Pre-release·초안이 아니며, `.apk` 파일이 붙은 릴리스 중 버전이 가장 높은 것.
 *   사전 데이터 릴리스(`data-…`)와 미리보기(Pre-release)는 건너뛴다.
 * - Play 스토어 밖의 앱은 몰래 설치할 수 없으므로, 받은 뒤 사용자가 설치 화면에서 "설치"를 눌러야 한다.
 * - 같은 서명 키로 만든 APK만 업데이트로 설치된다(docs/signing.md).
 */
object AppUpdate {
    data class Release(val version: String, val url: String, val sizeBytes: Long, val name: String, val notes: String)

    private const val PREFS = "app_update"
    private const val KEY_LAST_CHECK = "last_check"
    private const val KEY_DISMISSED = "dismissed"
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun currentVersion(): String = BuildConfig.VERSION_NAME

    fun isNewer(version: String): Boolean = DataPack.compareVersions(version, currentVersion()) > 0

    /** GitHub에서 가장 새 앱 릴리스. 없으면 null. */
    fun findLatest(): Release? {
        var best: Release? = null
        for (page in 1..5) {
            val conn = (URL("${DataPack.RELEASES_API}&page=$page").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "OfflineKidsEnglishDictionary/${BuildConfig.VERSION_NAME}")
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            val releases = try {
                if (conn.responseCode != 200) throw IOException("GitHub 응답 ${conn.responseCode}")
                JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            } finally {
                conn.disconnect()
            }
            pick(releases)?.let { if (best == null || DataPack.compareVersions(it.version, best!!.version) > 0) best = it }
            if (releases.length() < 50) break
        }
        return best
    }

    /**
     * 이 휴대폰에 맞는 APK 이름 표시: 64비트 ARM이면 "arm64", 아니면 "arm32".
     * 릴리스에는 engdict-v0.1.1.1-arm64.apk처럼 올린다.
     */
    fun abiTag(): String = if (android.os.Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")) "arm64" else "arm32"

    private val ABI_TAGS = listOf("arm64", "arm32")

    /**
     * 릴리스 목록에서 앱 릴리스 중 버전이 가장 높은 것.
     * 한 릴리스에 CPU별 APK가 있으면 [abi]에 맞는 것을, 없으면 이름에 CPU 표시가 없는 APK(모든 CPU용)를 고른다.
     */
    fun pick(releases: JSONArray, abi: String = abiTag()): Release? {
        var best: Release? = null
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
            val tag = r.optString("tag_name")
            // 0.1.1.1부터 쓰는 네 자리 버전 태그만 본다. 옛 태그(v4.0, v3.31 등)는 숫자가 커 보여도 더 오래된 앱이라 건너뛴다.
            val m = Regex("""v(\d+\.\d+\.\d+\.\d+)""").matchEntire(tag) ?: continue
            val assets = r.optJSONArray("assets") ?: continue
            var exact: JSONObject? = null
            var universal: JSONObject? = null
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                val name = a.optString("name").lowercase()
                if (!name.endsWith(".apk")) continue
                val tag = ABI_TAGS.firstOrNull { name.endsWith("-$it.apk") }
                if (tag == abi && exact == null) exact = a
                if (tag == null && universal == null) universal = a
            }
            val a = exact ?: universal ?: continue
            val found = Release(m.groupValues[1], a.getString("browser_download_url"), a.optLong("size"), a.optString("name"), r.optString("body"))
            if (best == null || DataPack.compareVersions(found.version, best.version) > 0) best = found
        }
        return best
    }

    /** 하루에 한 번만 자동으로 확인한다. */
    fun dueForAutoCheck(context: Context): Boolean {
        val last = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST_CHECK, 0L)
        return System.currentTimeMillis() - last > DAY_MS
    }

    fun markChecked(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
    }

    /** "나중에"를 누른 버전은 자동 알림에서 다시 묻지 않는다(앱 정보에서는 계속 보인다). */
    fun dismissed(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_DISMISSED, null)

    fun dismiss(context: Context, version: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_DISMISSED, version).apply()
    }

    private fun dir(context: Context) = File(context.cacheDir, "update")
    private fun apkFile(context: Context, r: Release) = File(dir(context), r.name)

    /** 지난번 업데이트 때 받은 APK를 지운다(설치가 끝난 뒤 앱이 다시 열리면 부른다). */
    fun cleanUp(context: Context) {
        dir(context).deleteRecursively()
    }

    /** APK를 받는다. 끊기면 다시 부를 때 이어서 받는다. */
    fun download(context: Context, r: Release, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): File {
        val target = apkFile(context, r)
        dir(context).listFiles()?.forEach { if (it.name != target.name) it.delete() }
        target.parentFile?.mkdirs()
        if (r.sizeBytes > 0 && target.length() > r.sizeBytes) target.delete()
        var attempt = 0
        while (r.sizeBytes <= 0 || target.length() < r.sizeBytes) {
            val have = target.length()
            val conn = (URL(r.url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "OfflineKidsEnglishDictionary/${BuildConfig.VERSION_NAME}")
                if (have > 0) setRequestProperty("Range", "bytes=$have-")
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            try {
                val code = conn.responseCode
                if (code != 200 && code != 206) throw IOException("받기 실패 (HTTP $code)")
                val append = code == 206
                var done = if (append) have else 0L
                val total = if (r.sizeBytes > 0) r.sizeBytes else done + conn.contentLengthLong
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
                if (r.sizeBytes <= 0) break
            } catch (e: IOException) {
                if (cancelled() || ++attempt >= 5) throw e
                Thread.sleep(2000L * attempt)
            } finally {
                conn.disconnect()
            }
        }
        return target
    }

    /** 이 앱이 APK를 설치할 수 있도록 허용되어 있는지(안드로이드 8 이상은 "출처를 알 수 없는 앱 설치" 허용 필요). */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** "이 출처 허용" 설정 화면을 연다. */
    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** 안드로이드 설치 화면을 연다. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
