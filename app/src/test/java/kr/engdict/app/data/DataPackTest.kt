package kr.engdict.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 사전 데이터 묶음 설치: 정상 설치, 손상된 파일, 형식 번호, 업데이트(다음 실행 때 교체), 릴리스 고르기. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DataPackTest {
    private lateinit var context: Context
    private var savedDir: String? = null

    @Before fun setUp() {
        // 테스트는 저장소의 datapack/files를 가리키도록 설정되어 있다. 여기서는 그 폴더를 건드리지 않게 끈다.
        savedDir = System.getProperty("engdict.datadir")
        System.clearProperty("engdict.datadir")
        context = ApplicationProvider.getApplicationContext()
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    @After fun tearDown() {
        savedDir?.let { System.setProperty("engdict.datadir", it) }
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun pack(version: String, schema: Int = DataPack.SCHEMA, corrupt: Boolean = false): ByteArray {
        val files = mapOf(
            "dictionary.db" to "db-$version".toByteArray(),
            "audio.bin" to ByteArray(1000) { it.toByte() },
            "tts/en_US-norman-medium.onnx" to "model".toByteArray(),
            "tts/en_US-norman-medium.onnx.json" to "{}".toByteArray(),
        )
        val meta = JSONObject().put("format", "engdict-data").put("schema", schema).put("version", version)
            .put("files", JSONObject().apply { files.forEach { (n, b) -> put(n, JSONObject().put("size", b.size).put("sha256", sha(b))) } })
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("pack.json")); z.write(meta.toString().toByteArray()); z.closeEntry()
            files.forEach { (n, b) ->
                z.putNextEntry(ZipEntry(n))
                z.write(if (corrupt && n == "audio.bin") b.copyOf().also { it[5] = 99 } else b)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun install(bytes: ByteArray) = DataPack.installZip(context, ByteArrayInputStream(bytes), bytes.size.toLong()) { _, _ -> }

    @Test fun firstInstall() {
        assertNull(DataPack.installed(context))
        install(pack("2026.12.20"))
        assertEquals("2026.12.20", DataPack.installed(context)?.version)
        assertEquals("db-2026.12.20", DataPack.file(context, DataPack.DB).readText())
        assertNull(DataPack.pendingUpdate(context))
    }

    @Test fun corruptedFileIsRejected() {
        val e = runCatching { install(pack("1", corrupt = true)) }.exceptionOrNull()
        assertTrue(e is IOException && e.message!!.contains("손상"))
        assertNull(DataPack.installed(context))
    }

    @Test fun otherSchemaIsRejected() {
        val e = runCatching { install(pack("1", schema = DataPack.SCHEMA + 1)) }.exceptionOrNull()
        assertTrue(e?.message, e is IOException && e.message!!.contains("맞지 않는"))
    }

    @Test fun updateIsAppliedOnNextStart() {
        install(pack("old"))
        install(pack("new"))
        // 사전을 쓰는 중이라 바로 바꾸지 않는다.
        assertEquals("old", DataPack.installed(context)?.version)
        assertEquals("new", DataPack.pendingUpdate(context)?.version)
        DataPack.prepare(context)
        assertEquals("new", DataPack.installed(context)?.version)
        assertEquals("db-new", DataPack.file(context, DataPack.DB).readText())
        assertNull(DataPack.pendingUpdate(context))
    }

    @Test fun missingFileMeansNotInstalled() {
        install(pack("x"))
        DataPack.file(context, DataPack.AUDIO).delete()
        assertNull(DataPack.installed(context))
    }

    @Test fun picksNewestCompatibleRelease() {
        fun asset(name: String) = JSONObject().put("name", name).put("size", 123).put("browser_download_url", "https://example.invalid/$name")
        val releases = JSONArray()
            .put(JSONObject().put("tag_name", "v3.1").put("assets", JSONArray().put(asset("engdict-v3.1.apk"))))
            .put(JSONObject().put("tag_name", "data-2027.01.05").put("draft", true).put("assets", JSONArray().put(asset("engdict-data-s1-2027.01.05.zip"))))
            .put(JSONObject().put("tag_name", "data-2027.01.01").put("assets", JSONArray().put(asset("engdict-data-s2-2027.01.01.zip"))))
            .put(JSONObject().put("tag_name", "data-2026.12.20").put("assets", JSONArray().put(asset("engdict-data-s1-2026.12.20.zip"))))
            // 순서가 뒤섞여 있어도(예전 버전이 뒤에 와도) 버전이 높은 것을 고른다.
            .put(JSONObject().put("tag_name", "data-2026.11.30").put("assets", JSONArray().put(asset("engdict-data-s1-2026.11.30.zip"))))
        val r = DataPack.pickRelease(releases)
        assertNotNull(r)
        assertEquals("2026.12.20", r!!.version)
        assertEquals(123L, r.sizeBytes)
        assertTrue(DataPack.compareVersions("2026.12.20.2", "2026.12.20") > 0)
        assertTrue(DataPack.compareVersions("2027.1.5", "2026.12.20") > 0)
        assertEquals(0, DataPack.compareVersions("2026.12.20", "2026.12.20"))
    }

    /** 다른 휴대폰에 주기: 설치된 묶음을 zip으로 다시 묶으면 그대로 설치할 수 있어야 한다. */
    @Test fun exportedZipInstallsAgain() {
        install(pack("2026.12.21"))
        assertEquals("engdict-data-s${DataPack.SCHEMA}-2026.12.21.zip", DataPack.exportName(context))
        val out = ByteArrayOutputStream()
        DataPack.exportZip(context, out) { _, _ -> }
        context.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        assertNull(DataPack.installed(context))
        install(out.toByteArray())
        assertEquals("2026.12.21", DataPack.installed(context)?.version)
        assertEquals("db-2026.12.21", DataPack.file(context, DataPack.DB).readText())
        assertEquals(1000L, DataPack.file(context, DataPack.AUDIO).length())
    }

    /** 앱 업데이트: v 태그의 APK 중 가장 높은 버전. 사전 데이터·미리보기·초안은 건너뛴다. */
    @Test fun fourPartVersionsCompareByEachNumber() {
        assertTrue(DataPack.compareVersions("0.1.1.2", "0.1.1.1") > 0)
        assertTrue(DataPack.compareVersions("0.1.1.10", "0.1.1.9") > 0)
        assertTrue(DataPack.compareVersions("0.1.2.0", "0.1.1.10") > 0)
        assertTrue(DataPack.compareVersions("0.2.0.0", "0.1.9.9") > 0)
        assertTrue(DataPack.compareVersions("0.1.1.1", "0.1.1.1") == 0)
    }

    /** 앱 업데이트: 네 자리 v 태그의 APK 중 가장 높은 버전. 옛 태그(v4.0 등)·사전 데이터·미리보기·초안은 건너뛴다. */
    @Test fun picksNewestAppRelease() {
        fun rel(tag: String, file: String, pre: Boolean = false, draft: Boolean = false) = JSONObject()
            .put("tag_name", tag).put("prerelease", pre).put("draft", draft).put("body", "notes $tag")
            .put("assets", JSONArray().put(JSONObject().put("name", file).put("size", 26_000_000L)
                .put("browser_download_url", "https://example.invalid/$file")))
        val releases = JSONArray()
            .put(rel("data-2026.12.21", "engdict-data-s1-2026.12.21.zip"))
            .put(rel("v4.0", "engdict-v4.0-arm64.apk"))
            .put(rel("v3.31", "engdict-v3.31.apk"))
            .put(rel("v3.0.1", "engdict-v3.0.1.apk"))
            .put(rel("v0.1.2.0", "engdict-v0.1.2.0-arm64.apk", draft = true))
            .put(rel("v0.1.1.9", "engdict-v0.1.1.9-arm64.apk", pre = true))
            .put(rel("v0.1.1.1", "engdict-v0.1.1.1-arm64.apk"))
            .put(rel("v0.1.1.2", "engdict-v0.1.1.2-arm64.apk"))
        val r = AppUpdate.pick(releases, "arm64")!!
        assertEquals("0.1.1.2", r.version)
        assertEquals("engdict-v0.1.1.2-arm64.apk", r.name)
        // 옛 릴리스만 있으면 고를 것이 없다.
        assertEquals(null, AppUpdate.pick(JSONArray().put(rel("v4.0", "engdict-v4.0-arm64.apk")), "arm64"))
        assertTrue(AppUpdate.isNewer("99.0.0.0"))
        assertTrue(!AppUpdate.isNewer("0.0.0.1"))
    }

    /** 64비트용 APK만 있으면 32비트 휴대폰은 받지 않는다. 이름에 CPU 표시가 없으면 모든 CPU용으로 본다. */
    @Test fun picksApkForThisCpu() {
        fun asset(name: String) = JSONObject().put("name", name).put("size", 26_000_000L)
            .put("browser_download_url", "https://example.invalid/$name")
        fun rel(tag: String, vararg files: String) = JSONObject().put("tag_name", tag).put("prerelease", false).put("draft", false)
            .put("assets", JSONArray().apply { files.forEach { put(asset(it)) } })
        val releases = JSONArray()
            .put(rel("v0.1.1.2", "engdict-v0.1.1.2-arm64.apk"))
            .put(rel("v0.1.1.1", "engdict-v0.1.1.1.apk"))
        assertEquals("engdict-v0.1.1.2-arm64.apk", AppUpdate.pick(releases, "arm64")!!.name)
        assertEquals("0.1.1.1", AppUpdate.pick(releases, "arm32")!!.version)
    }
}
