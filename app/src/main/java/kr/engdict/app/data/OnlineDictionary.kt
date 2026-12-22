package kr.engdict.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.HttpURLConnection
import java.net.URL

/**
 * 온라인 사전(앱 안 웹 화면). 아이가 사전 밖 인터넷으로 나가지 못하도록
 * 페이지 이동과 페이지가 불러오는 모든 파일을 [OnlineProvider]의 허용 목록으로 검사한다.
 * 허용 목록에 없는 것은 열지도, 바깥 브라우저로 넘기지도 않는다.
 */
interface OnlineProvider {
    val label: String

    /** 단어(또는 숙어) 검색 주소. 영어·한글 모두 같은 주소로 찾는다. */
    fun searchUrl(query: String): String

    /** 화면이 이 주소로 이동해도 되는가(링크·주소 바뀜·작은 창 모두). */
    fun allowsPage(uri: Uri): Boolean

    /** 페이지가 이 주소의 파일(스크립트·그림·발음 등)을 불러와도 되는가. */
    fun allowsResource(uri: Uri): Boolean
}

object OnlineDictionary {
    /** 설정에서 고르는 온라인 사전. 나중에 다른 사전을 [OnlineProvider]로 만들어 여기에 더한다. */
    enum class Choice(val label: String, val provider: OnlineProvider?) {
        Off("사용 안 함", null),
        Naver("네이버", NaverDictionary),
    }

    /** 휴대폰이 "실제로 인터넷이 된다"고 확인한 연결이 있는가. 끊기면 [온라인 사전] 버튼을 회색으로 만든다. */
    var online by mutableStateOf(false)
        private set

    private var watching = false

    fun watchNetwork(context: Context) {
        if (watching) return
        watching = true
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        fun check(caps: NetworkCapabilities?) =
            caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        online = check(cm.getNetworkCapabilities(cm.activeNetwork))
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { online = check(caps) }
                override fun onLost(network: Network) { online = false }
            })
        }
    }

    sealed class Probe {
        data class Ok(val millis: Long) : Probe()
        data object NoInternet : Probe()
        data class Failed(val reason: String) : Probe()
    }

    /** 설정의 [지금 확인]: 고른 사전의 검색 주소에 실제로 접속해 본다. 화면 밖(IO)에서 부른다. */
    fun probe(provider: OnlineProvider): Probe {
        if (!online) return Probe.NoInternet
        val start = System.currentTimeMillis()
        return try {
            val c = URL(provider.searchUrl("apple")).openConnection() as HttpURLConnection
            c.connectTimeout = 6000
            c.readTimeout = 6000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", USER_AGENT)
            val code = c.responseCode
            val finalHost = c.url.host
            c.disconnect()
            when {
                code !in 200..399 -> Probe.Failed("사전 서버가 응답하지 않아요 (코드 $code)")
                !provider.allowsPage(Uri.parse(c.url.toString())) -> Probe.Failed("사전이 아닌 곳($finalHost)으로 연결돼요. 와이파이 로그인이나 차단 설정을 확인해 주세요.")
                else -> Probe.Ok(System.currentTimeMillis() - start)
            }
        } catch (e: Exception) {
            Probe.Failed("사전 서버에 연결할 수 없어요 (${e.javaClass.simpleName})")
        }
    }

    /** 모바일 브라우저처럼 보여야 사전이 휴대폰 화면용으로 나온다. */
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
}

/** 주소가 https이고 호스트가 [hosts] 중 하나와 정확히 같은가. */
internal fun Uri.isHttpsHost(hosts: Set<String>): Boolean =
    scheme == "https" && (host?.lowercase() in hosts) && (port == -1 || port == 443) && userInfo == null
