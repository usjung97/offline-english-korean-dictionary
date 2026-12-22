package kr.engdict.app.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.View
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kr.engdict.app.data.OnlineDictionary
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import kr.engdict.app.data.AppSettings
import androidx.compose.runtime.staticCompositionLocalOf
import kr.engdict.app.data.OnlineProvider
import java.io.ByteArrayInputStream

/**
 * 온라인 사전 페이지. 사전 밖으로는 절대 나가지 않는다:
 * - 페이지 이동: 허용된 사전 주소만. 나머지는 막고(바깥 브라우저로도 넘기지 않음) 알려 준다.
 * - 페이지가 불러오는 파일: 허용된 주소만. 광고·추적·다른 사이트 파일은 빈 응답.
 * - 새 창, 다른 앱 부르기(intent:, market: 등), 내려받기, 위치·카메라·파일 요청: 모두 거절.
 * - 글자 길게 누르기 메뉴("웹 검색", "공유", "번역")가 뜨지 않게 길게 누르기를 막는다.
 */
/** 웹 화면 안에서 뒤로 가기(사전 안의 다른 단어를 눌러 이동했을 때). */
class OnlineNav {
    var canGoBack by mutableStateOf(false)
        internal set
    internal var webView: WebView? = null
    fun goBack() { webView?.takeIf { it.canGoBack() }?.goBack() }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OnlineDictView(provider: OnlineProvider, query: String, modifier: Modifier = Modifier, nav: OnlineNav = remember { OnlineNav() }) {
    var progress by remember { mutableStateOf(0) }
    var failed by remember(query) { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    val holder = remember { arrayOfNulls<WebView>(1) }
    DisposableEffect(Unit) {
        onDispose { nav.webView = null; nav.canGoBack = false; holder[0]?.apply { stopLoading(); destroy() } }
    }

    Box(modifier.fillMaxSize().testTag("onlineDict")) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    holder[0] = this
                    nav.webView = this
                    configureLocked(provider, onHistory = { nav.canGoBack = canGoBack() }) { msg -> failed = msg }
                    webChromeClient = LockedChromeClient { progress = it }
                    tag = "${provider.searchUrl(query)}#0"
                    loadUrl(provider.searchUrl(query))
                }
            },
            update = { wv ->
                val want = provider.searchUrl(query)
                if (wv.tag != "$want#$reload") {
                    wv.tag = "$want#$reload"
                    failed = null
                    wv.loadUrl(want)
                }
            },
        )
        if (progress in 1..99) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth().align(Alignment.TopCenter))
        failed?.let { msg ->
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("온라인 사전을 열 수 없어요", style = MaterialTheme.typography.titleMedium)
                Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { failed = null; reload++ }) { Text("다시 시도") }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun WebView.configureLocked(provider: OnlineProvider, onHistory: () -> Unit, onFail: (String) -> Unit) {
    settings.apply {
        javaScriptEnabled = true // 사전 페이지가 자바스크립트로 그려진다
        domStorageEnabled = true
        userAgentString = OnlineDictionary.USER_AGENT
        allowFileAccess = false
        allowContentAccess = false
        setSupportMultipleWindows(false) // target=_blank, window.open도 새 창 없이 이 검사를 거친다
        javaScriptCanOpenWindowsAutomatically = false
        setGeolocationEnabled(false)
        mediaPlaybackRequiresUserGesture = true
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        cacheMode = WebSettings.LOAD_DEFAULT
        builtInZoomControls = false
        setSupportZoom(false)
        if (android.os.Build.VERSION.SDK_INT >= 26) safeBrowsingEnabled = true
    }
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
    // 글자를 길게 누르면 뜨는 메뉴에 "웹 검색"·"공유"·"번역"이 있어 사전 밖으로 나갈 수 있으므로 길게 누르기를 막는다.
    isLongClickable = false
    setOnLongClickListener { true }
    isHapticFeedbackEnabled = false
    setDownloadListener { _, _, _, _, _ -> } // 내려받기는 하지 않는다
    overScrollMode = View.OVER_SCROLL_NEVER

    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            if (provider.allowsPage(uri)) return false
            if (request.isForMainFrame) {
                Toast.makeText(view.context, "사전 밖으로는 갈 수 없어요", Toast.LENGTH_SHORT).show()
            }
            return true // 막는다(바깥 브라우저·다른 앱으로도 넘기지 않음)
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            // 이동 검사를 거치지 않고 시작된 페이지(자바스크립트 이동 등)도 다시 확인한다.
            if (!provider.allowsPage(Uri.parse(url))) {
                view.stopLoading()
                if (view.canGoBack()) view.goBack() else view.loadUrl("about:blank")
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) = onHistory()

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val uri = request.url
            val ok = if (request.isForMainFrame) provider.allowsPage(uri) else provider.allowsResource(uri) || provider.allowsPage(uri)
            return if (ok) null else BLOCKED
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) {
                onFail(if (OnlineDictionary.online) "사전 서버에 연결하지 못했어요. 잠시 뒤에 다시 해 보세요." else "인터넷에 연결되어 있지 않아요.")
            }
        }
    }
}

/** 새 창·권한 요청을 모두 거절하는 크롬 클라이언트. */
private class LockedChromeClient(private val onProgress: (Int) -> Unit) : WebChromeClient() {
    override fun onProgressChanged(view: WebView, newProgress: Int) = onProgress(newProgress)
    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?) = false
    override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
        callback?.invoke(origin, false, false)
    }
    override fun onPermissionRequest(request: PermissionRequest) = request.deny()
    override fun onShowFileChooser(
        webView: WebView?, filePathCallback: ValueCallback<Array<android.net.Uri>>?, fileChooserParams: FileChooserParams?,
    ): Boolean { filePathCallback?.onReceiveValue(null); return true }
}

private val BLOCKED get() = WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))

/** 검색·카메라 화면에서 "온라인 사전에서 찾기"를 누르면 그 단어를 온라인 사전 화면으로 연다(MainActivity가 넣어 준다). */
val LocalOpenOnline = staticCompositionLocalOf<(String) -> Unit> { {} }

/**
 * 오프라인 사전에 없을 때 보여 주는 [네이버 사전에서 찾기] 버튼.
 * 설정에서 온라인 사전을 껐으면 보이지 않고, 인터넷이 없으면 회색으로 누를 수 없다.
 */
@Composable
fun OnlineSearchButton(query: String, modifier: Modifier = Modifier) {
    val provider = AppSettings.onlineProvider ?: return
    val open = LocalOpenOnline.current
    val enabled = OnlineDictionary.online && query.isNotBlank()
    OutlinedButton(onClick = { open(query.trim()) }, enabled = enabled, modifier = modifier.testTag("onlineSearch")) {
        Icon(Icons.Filled.Public, null, Modifier.size(18.dp))
        Text(if (OnlineDictionary.online) " ${provider.label} 사전에서 찾기" else " ${provider.label} 사전 (인터넷 연결 없음)", maxLines = 1)
    }
}

/**
 * 카메라 미리보기 카드의 별표 옆 [온라인 사전] 버튼. 누르면 그 단어를 온라인 사전 화면으로 연다.
 * 설정에서 온라인 사전을 껐으면 보이지 않고, 인터넷이 없으면 회색으로 누를 수 없다.
 */
@Composable
fun OnlineCardButton(word: String) {
    val provider = AppSettings.onlineProvider ?: return
    val open = LocalOpenOnline.current
    androidx.compose.material3.FilledTonalButton(
        onClick = { open(word.trim()) },
        enabled = OnlineDictionary.online && word.isNotBlank(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
        modifier = Modifier.height(34.dp).testTag("onlineCard"),
    ) {
        Icon(Icons.Filled.Public, "${provider.label} 온라인 사전", Modifier.size(16.dp))
        Text(" 온라인사전", maxLines = 1, style = MaterialTheme.typography.labelLarge)
    }
}
