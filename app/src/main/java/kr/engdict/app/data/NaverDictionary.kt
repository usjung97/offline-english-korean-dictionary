package kr.engdict.app.data

import android.net.Uri

/**
 * 네이버 영어사전(영한·한영·숙어). 실제 사전 페이지가 불러오는 주소를 조사해서(2026-12) 꼭 필요한 것만 허용한다.
 *
 * - 화면 이동: en.dict.naver.com 안에서만. 네이버 메인·통합검색·블로그·다른 언어 사전·출판사 사이트·
 *   오픈사전(사용자 글)·로그인 등은 모두 막는다.
 * - 페이지가 불러오는 파일: 사전 자체(en.dict.naver.com), 사전 화면 파일(ssl.pstatic.net의 사전 경로),
 *   사전 그림(dic-phinf), 발음(dict-dn)만. 광고(veta, tveta, melona), 통계·추적(lcs, pinpoint),
 *   페이스북, 블로그 사진 등은 빈 응답으로 막는다.
 *
 * 네이버가 주소를 바꾸면 일부가 안 보일 수는 있지만, 그때도 바깥으로 열리지는 않는다(막히는 쪽으로 실패).
 */
object NaverDictionary : OnlineProvider {
    override val label = "네이버"

    private const val DICT_HOST = "en.dict.naver.com"
    private val PAGE_HOSTS = setOf(DICT_HOST)
    /** 통째로 허용하는 파일 서버: 사전 그림, 발음. */
    private val FILE_HOSTS = setOf("dic-phinf.pstatic.net", "dict-dn.pstatic.net")
    /** ssl.pstatic.net은 네이버 전체가 함께 쓰는 서버라 사전 화면에 쓰는 경로만 허용한다(광고 경로 /tveta, /melona는 막음). */
    private const val STATIC_HOST = "ssl.pstatic.net"
    private val STATIC_PATHS = listOf("/dicimg/", "/spi/", "/static/common/")

    override fun searchUrl(query: String): String =
        "https://$DICT_HOST/#/search?query=" + Uri.encode(query.trim())

    override fun allowsPage(uri: Uri): Boolean = uri.isHttpsHost(PAGE_HOSTS)

    override fun allowsResource(uri: Uri): Boolean {
        if (uri.isHttpsHost(PAGE_HOSTS) || uri.isHttpsHost(FILE_HOSTS)) return true
        if (!uri.isHttpsHost(setOf(STATIC_HOST))) return false
        val path = uri.path ?: return false
        return !path.contains("..") && STATIC_PATHS.any { path.startsWith(it) }
    }
}
