package kr.engdict.app.data

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 온라인 사전 웹 화면이 사전 밖으로 나가지 않는지: 허용 목록 검사. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NaverDictionaryTest {
    private val n = NaverDictionary
    private fun page(u: String) = n.allowsPage(Uri.parse(u))
    private fun res(u: String) = n.allowsResource(Uri.parse(u))

    @Test fun searchUrls() {
        assertEquals("https://en.dict.naver.com/#/search?query=apple", n.searchUrl("apple"))
        assertEquals("https://en.dict.naver.com/#/search?query=look%20after", n.searchUrl(" look after "))
        assertTrue(page(n.searchUrl("사과")))
    }

    @Test fun onlyTheDictionaryPageCanBeOpened() {
        assertTrue(page("https://en.dict.naver.com/#/entry/enko/8a1e"))
        // 네이버의 다른 곳, 다른 사이트, 다른 앱
        listOf(
            "https://www.naver.com/", "https://m.naver.com/", "https://m.search.naver.com/search.naver?query=x",
            "https://m.blog.naver.com/abc/1", "https://open-pro.dict.naver.com/_ivo/x", "https://ko.dict.naver.com/",
            "https://korean.dict.naver.com/koendict/", "https://nid.naver.com/nidlogin.login", "https://help.naver.com/",
            "https://elt.oup.com/", "https://weverse.io/", "https://www.google.com/", "https://youtube.com/",
            "http://en.dict.naver.com/", // https가 아님
            "https://en.dict.naver.com.evil.com/", "https://evil.com/en.dict.naver.com", "https://user@en.dict.naver.com/",
            "https://en.dict.naver.com:8443/",
            "intent://scan/#Intent;scheme=zxing;end", "market://details?id=x", "tel:010", "javascript:alert(1)",
            "file:///sdcard/a", "content://x/y", "about:blank", "data:text/html,hi",
        ).forEach { assertFalse(it, page(it)) }
    }

    @Test fun onlyDictionaryFilesLoad() {
        listOf(
            "https://en.dict.naver.com/api3/enko/search?query=apple",
            "https://ssl.pstatic.net/dicimg/alldict3/js/main.js",
            "https://ssl.pstatic.net/spi/css/x.css",
            "https://ssl.pstatic.net/static/common/x.png",
            "https://dic-phinf.pstatic.net/20170424_242/a.jpg",
            "https://dict-dn.pstatic.net/naver/dic/naverdic/endic/pron/new/us/093/093381.mp3",
        ).forEach { assertTrue(it, res(it)) }
        listOf(
            "https://ssl.pstatic.net/tveta/libs/glad.js", "https://ssl.pstatic.net/melona/libs/x.js",
            "https://ssl.pstatic.net/dicimg/../tveta/x.js",
            "https://nam.veta.naver.com/gfp/v1", "https://lcs.naver.com/m", "https://fe-collector-pinpoint.navercorp.com/api/rum",
            "https://connect.facebook.net/ko_KR/sdk.js", "https://blogpfthumb-phinf.pstatic.net/a.png",
            "https://static-audiop.pstatic.net/x.js", "https://www.vlive.tv/", "https://v-phinf.pstatic.net/a.jpg",
            "http://dic-phinf.pstatic.net/a.jpg",
        ).forEach { assertFalse(it, res(it)) }
    }
}
