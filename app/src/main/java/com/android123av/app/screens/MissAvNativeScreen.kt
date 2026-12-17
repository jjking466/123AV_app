package com.android123av.app.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebSettings
import android.graphics.Bitmap
import android.webkit.ConsoleMessage
import android.webkit.WebResourceError
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.android123av.app.R
import com.android123av.app.VideoPlayerActivity
import com.android123av.app.models.Video
import com.android123av.app.models.VideoDetails
import com.android123av.app.network.setStreamReferer
import com.android123av.app.state.AppLog
import com.android123av.app.state.LocalFavoritesManager
import com.android123av.app.components.PaginationComponent
import com.android123av.app.ui.GlassChip
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassCard
import com.android123av.app.ui.glassCapsule
import com.android123av.app.ui.glassCircle
import com.android123av.app.ui.glassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import kotlin.coroutines.resume

/**
 * MissAV 原生页：与 123AV 一致的液态玻璃列表/详情，而非网页。
 *
 * missav.ws 直连被 Cloudflare 拦截，但真机 WebView 可通过验证。因此用一个
 * 1dp 隐藏 WebView（与可见网页版共享 Cookie 会话）加载页面，JS 注入提取
 * DOM 数据（标题/封面/时长/分页/详情/播放流），原生层玻璃 UI 渲染；
 * 详情提取到 m3u8 后进原生播放器（带 Referer）。提取失败可切回网页版兜底。
 * 收藏/历史 ID 带 missav_ws: 前缀隔离。首次加载需等待 WebView 过验证。
 */

private data class MissAvCategory(val name: String, val path: String)

private val MISSAV_CATEGORIES = listOf(
    MissAvCategory("全部", "/cn"),
    MissAvCategory("新发布", "/cn/new"),
    MissAvCategory("最近发行", "/cn/release"),
    MissAvCategory("今日热门", "/cn/today-hot"),
    MissAvCategory("本周热门", "/cn/weekly-hot"),
    MissAvCategory("本月热门", "/cn/monthly-hot"),
    MissAvCategory("无码流出", "/cn/uncensored-leak"),
    MissAvCategory("FC2", "/cn/fc2")
)

private const val MISSAV_BASE = "https://missav.ws"
private const val MISSAV_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

/**
 * WebView UA 必须与真机 WebView 内核对齐（v1.3.1 MissAV 卡验证修复）：
 * 写死 Chrome/131+Pixel 8 与真机内核版本/Client Hints 不一致，
 * Cloudflare 指纹核对不过、验证反复。改用系统默认 UA 只去掉 wv 标记。
 */
internal fun alignedWebViewUa(context: Context): String =
    runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull()
        ?.replace("; wv", "")?.replace("Version/4.0 ", "")
        ?.takeIf { it.isNotBlank() } ?: MISSAV_UA

/**
 * 封面候选链（2026-12-17 实测）：官网封面在 fourhoi.com/{code}/cover-n.jpg，
 * 备用域 fourhoi.mrstcdn.store 同路径同图（md5 一致），且能补 fourhoi.com
 * 对部分条目（如 fc2-ppv-4911951-uncensored-leak）的 403。
 * fourhoi.store 连接失败、surrit/nineyu 封面路径 403，均不接入。
 */
private fun missAvCoverCandidates(url: String?): List<String> {
    val u = url?.takeIf { it.isNotBlank() } ?: return emptyList()
    val alt = when {
        u.contains("://fourhoi.com/") ->
            u.replace("://fourhoi.com/", "://fourhoi.mrstcdn.store/")
        u.contains("://fourhoi.mrstcdn.store/") ->
            u.replace("://fourhoi.mrstcdn.store/", "://fourhoi.com/")
        else -> null
    }
    return listOfNotNull(u, alt)
}

/** 封面预取：与卡片同尺寸入 Coil 缓存，列表出来封面秒出。 */
private fun prefetchMissAvCovers(context: Context, videos: List<Video>) {
    val loader = context.imageLoader
    videos.take(24).forEach { v ->
        val url = v.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return@forEach
        loader.enqueue(
            ImageRequest.Builder(context).data(url)
                .setHeader("Referer", "$MISSAV_BASE/")
                .setHeader("User-Agent", MISSAV_UA)
                .size(512, 288)
                .build()
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createMissAvWebView(
    context: Context,
    onStream: (String) -> Unit,
    onMainFrameBlocked: () -> Unit = {}
): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    // 沿用 v1.2.5 设置（用户要求）：写死 Chrome/131 Pixel 8 UA，
    // 不加图片/窗口等额外开关，该版真机秒加载
    settings.userAgentString = MISSAV_UA
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    AppLog.info("MissAV", "创建 WebView UA=$MISSAV_UA")
    webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(msg: ConsoleMessage?): Boolean {
            msg?.let { AppLog.debug("MissAV-Console", "${it.messageLevel()} ${it.message()?.take(300)} @${it.sourceId()?.take(120)}:${it.lineNumber()}") }
            return super.onConsoleMessage(msg)
        }
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            if (newProgress == 100) AppLog.debug("MissAV", "页面加载进度100% url=${view?.url}")
            super.onProgressChanged(view, newProgress)
        }
    }
    webViewClient = object : WebViewClient() {
        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            AppLog.info("MissAV", "onPageStarted url=$url")
            super.onPageStarted(view, url, favicon)
        }
        override fun onPageFinished(view: WebView?, url: String?) {
            AppLog.info("MissAV", "onPageFinished url=$url title=${view?.title}")
            super.onPageFinished(view, url)
        }
        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
            // v1.3.4：用户回传日志全是 main=false 的广告/预览子资源错误
            // （greentrafsa ERR_CONNECTION_CLOSED、storagexhd 预览 mp4
            // ERR_FAILED），主页面其实已加载。子资源错误降为 debug 且
            // 不记 query，避免刷屏掩盖真正的轮询/主框架信息。
            val u = request?.url
            val where = if (u == null) "" else "${u.scheme}://${u.host}${u.path}"
            if (request?.isForMainFrame == true) {
                AppLog.warn("MissAV", "onReceivedError main=true code=${error?.errorCode} desc=${error?.description} url=$where")
                // 主框架连接关闭：多为 CF challenge 过程被断开
                view?.post { onMainFrameBlocked() }
            } else {
                AppLog.debug("MissAV", "子资源错误 code=${error?.errorCode} url=$where")
            }
            super.onReceivedError(view, request, error)
        }
        override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
            if (request?.isForMainFrame == true) {
                AppLog.warn("MissAV", "onReceivedHttpError main=true status=${errorResponse?.statusCode} url=${request.url}")
                // 主框架 403/503 = Cloudflare challenge 未通过
                if (errorResponse?.statusCode == 403 || errorResponse?.statusCode == 503) {
                    view?.post { onMainFrameBlocked() }
                }
            }
            super.onReceivedHttpError(view, request, errorResponse)
        }
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val url = request?.url?.toString().orEmpty()
            if (url.contains(".m3u8")) {
                view?.post { onStream(url) }
                return super.shouldInterceptRequest(view, request)
            }
            // v1.3.4 窄拦截（日志实锤）：只挡广告域名与预览视频文件。
            // 主页面已加载、广告 iframe/预览 mp4 却反复连接失败占满
            // 连接与渲染，提取轮询凑不满条数。不挡图片/脚本/样式/
            // CF 资源，避免重演 v1.2.8 全量拦截卡验证的回归。
            val host = request?.url?.host.orEmpty().lowercase()
            val path = request?.url?.path.orEmpty().lowercase()
            val isAdHost = host.endsWith("greentrafsa.com") ||
                host.endsWith("storagexhd.com")
            val isPreviewMedia = path.endsWith(".mp4") || path.endsWith(".webm")
            if (request?.isForMainFrame != true && (isAdHost || isPreviewMedia)) {
                return WebResourceResponse(
                    "text/plain", "utf-8", 204, "No Content",
                    emptyMap(), ByteArrayInputStream(ByteArray(0))
                )
            }
            return super.shouldInterceptRequest(view, request)
        }
    }
}

private val LIST_JS = """
(function(){
  var skip={'new':1,'release':1,'today-hot':1,'weekly-hot':1,'monthly-hot':1,
    'uncensored-leak':1,'fc2':1,'actresses':1,'genres':1,'makers':1,'search':1,
    'login':1,'register':1,'dmca':1,'about':1,'contact':1};
  var seen={}, out=[];
  var anchors=document.querySelectorAll('a[href]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i];
    var m=(a.href||'').match(/missav\.[a-z]+\/(?:dm\d+\/)?cn\/([a-z0-9][a-z0-9\-_.]*)\/?([?#].*)?$/i);
    if(!m) continue;
    var code=m[1].toLowerCase();
    if(skip[code]||seen[code]) continue;
    var img=a.querySelector('img');
    var thumb=img?(img.getAttribute('data-src')||img.getAttribute('data-original')||img.src||''):'';
    var title=((img&&img.alt)||a.getAttribute('title')||'').trim();
    var node=a, cardText='';
    for(var d=0;d<5&&node;d++){ node=node.parentElement; if(node) cardText=node.innerText||''; if(cardText.length>title.length+4) break; }
    if(!title){
      var lines=cardText.split('\n').map(function(x){return x.trim();}).filter(function(x){return x.length>3;});
      title=lines.length?lines[lines.length-1]:code.toUpperCase();
    }
    var dm=cardText.match(/\b\d{1,2}:\d{2}(:\d{2})?\b/);
    seen[code]=1;
    out.push({code:code,title:title,thumb:thumb,duration:dm?dm[0]:'',href:a.href});
    if(out.length>=60) break;
  }
  // v1.3.4 兜底：主页面已加载（广告/预览子资源都在跑）但锚点
  // 提取凑不满时，从封面图地址 fourhoi.com/{code}/cover 反推条目，
  // 避免页面明明出来了却一直转圈判失败。
  if(out.length<4){
    var imgs=document.querySelectorAll('img');
    for(var k=0;k<imgs.length&&out.length<60;k++){
      var im=imgs[k];
      var src=im.getAttribute('data-src')||im.getAttribute('data-original')||im.src||'';
      var cm=src.match(/(?:fourhoi\.com|fourhoi\.mrstcdn\.store|surrit\.com|nineyu\.com)\/([a-z0-9][a-z0-9\-_.]*)\//i);
      if(!cm) continue;
      var ccode=cm[1].toLowerCase();
      if(skip[ccode]||seen[ccode]) continue;
      seen[ccode]=1;
      out.push({code:ccode,title:(im.alt||'').trim()||ccode.toUpperCase(),thumb:src,duration:'',href:location.origin+'/cn/'+ccode});
    }
  }
  var maxPage=1;
  var pageLinks=document.querySelectorAll('a[href*="page="]');
  for(var j=0;j<pageLinks.length;j++){
    var pm=(pageLinks[j].href||'').match(/[?&]page=(\d+)/);
    if(pm) maxPage=Math.max(maxPage,parseInt(pm[1],10));
  }
  var bt=(document.body?document.body.innerText:'')||'';
  var challenge=!!document.querySelector('#challenge-form,.cf-turnstile,iframe[src*="challenges.cloudflare.com"],script[src*="challenge-platform"]')
    ||/just a moment|verify you are human|checking your browser/i.test(document.title+' '+bt.slice(0,2000))
    ||bt.indexOf('确认您是真人')>=0||bt.indexOf('正在验证')>=0;
  return JSON.stringify({items:out,maxPage:maxPage,title:document.title||'',url:location.href,challenge:challenge,anchors:anchors.length,bodyLen:bt.length,ready:document.readyState,htmlLen:document.documentElement.innerHTML.length});
})()
""".trimIndent()

private val DETAIL_JS = """
(function(){
  function meta(p){var e=document.querySelector('meta[property="'+p+'"]');return e?e.content:'';}
  var h1=document.querySelector('h1');
  var genres=[],actresses=[],maker='';
  var anchors=document.querySelectorAll('a[href]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i], href=a.href||'', text=(a.innerText||'').trim();
    if(!text||text.length>30) continue;
    if(/\/cn\/genres\//.test(href)&&genres.indexOf(text)<0) genres.push(text);
    else if(/\/cn\/actresses\//.test(href)&&actresses.indexOf(text)<0) actresses.push(text);
    else if(/\/cn\/makers\//.test(href)&&!maker) maker=text;
  }
  var html=document.documentElement.innerHTML.replace(/\\\//g,'/');
  var streams=[], re=/https?:\/\/[^"'\\ ]+\.m3u8[^"'\\ ]*/g, mm;
  while((mm=re.exec(html))!==null){ if(streams.indexOf(mm[0])<0) streams.push(mm[0]); if(streams.length>=5) break; }
  var bodyText=document.body?document.body.innerText:'';
  var dateM=bodyText.match(/(20\d{2})[-/](\d{1,2})[-/](\d{1,2})/);
  var durM=bodyText.match(/\b\d{1,2}:\d{2}:\d{2}\b/);
  var parts=location.pathname.split('/').filter(function(x){return x;});
  return JSON.stringify({
    title:(h1?h1.innerText.trim():'')||meta('og:title')||document.title||'',
    cover:meta('og:image'),
    genres:genres.slice(0,12), actresses:actresses.slice(0,8), maker:maker,
    streams:streams,
    releaseDate:dateM?dateM[0]:'', duration:durM?durM[0]:'',
    code:parts.length?parts[parts.length-1]:''
  });
})()
""".trimIndent()

private suspend fun WebView.evalJs(js: String): String? =
    // 单次超时：页面跳转/CF 重定向时回调可能迟迟不回，不能堵住 deadline 检查
    withTimeoutOrNull(2_000) {
        suspendCancellableCoroutine { cont ->
            evaluateJavascript(js) { value ->
                if (cont.isActive) cont.resume(value)
            }
        }
    }

/** evaluateJavascript 返回 JSON 字符串字面量，解包为 JSONObject。 */
private fun unwrapJsJson(raw: String?): JSONObject? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return try {
        val inner = JSONObject("{\"v\":$raw}").optString("v")
        if (inner.isBlank()) null else JSONObject(inner)
    } catch (e: Exception) {
        try { JSONObject(raw) } catch (e2: Exception) { null }
    }
}

/**
 * MissAV 收藏点按播放：收藏只存 missav_ws:番号，离屏 WebView 回详情页
 * 重新提取播放流（共享 Cookie 过验证），不再直接判播放失败。
 */
suspend fun resolveMissAvFavorite(context: Context, video: Video): FavoritePlayback? {
    val code = video.id.removePrefix("missav_ws:")
    if (code.isBlank()) return null
    val detailUrl = "$MISSAV_BASE/cn/$code"
    return withContext(Dispatchers.Main) {
        var intercepted: String? = null
        val wv = createMissAvWebView(context, onStream = { url ->
            if (!url.contains("preview", ignoreCase = true)) intercepted = url
        })
        try {
            wv.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(360, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(640, android.view.View.MeasureSpec.EXACTLY)
            )
            wv.layout(0, 0, 360, 640)
            AppLog.info("MissAV", "收藏解析开始 code=$code url=$detailUrl")
            wv.loadUrl(detailUrl)
            val deadline = System.currentTimeMillis() + 30_000
            var detail: JSONObject? = null
            var stream: String? = null
            while (System.currentTimeMillis() < deadline) {
                delay(900)
                val json = unwrapJsJson(wv.evalJs(DETAIL_JS))
                if (json != null) {
                    detail = json
                    val streams = json.optJSONArray("streams")
                    if (streams != null && streams.length() > 0) {
                        stream = streams.optString(0).takeIf { it.isNotBlank() }
                    }
                }
                if (stream.isNullOrBlank()) stream = intercepted
                if (!stream.isNullOrBlank()) break
            }
            runCatching { CookieManager.getInstance().flush() }
            val found = stream?.takeIf { it.isNotBlank() } ?: return@withContext null
            val genres = detail?.optJSONArray("genres")?.let { arr ->
                (0 until arr.length()).mapNotNull {
                    arr.optString(it).takeIf { s -> s.isNotBlank() }
                }
            } ?: emptyList()
            val actresses = detail?.optJSONArray("actresses")?.let { arr ->
                (0 until arr.length()).mapNotNull {
                    arr.optString(it).takeIf { s -> s.isNotBlank() }
                }
            } ?: emptyList()
            FavoritePlayback(
                stream = found,
                referer = detailUrl,
                details = VideoDetails(
                    code = code.uppercase(),
                    releaseDate = detail?.optString("releaseDate") ?: "",
                    duration = detail?.optString("duration") ?: video.duration,
                    performer = actresses.joinToString("、"),
                    maker = detail?.optString("maker") ?: "",
                    genres = genres
                )
            )
        } catch (e: Exception) {
            null
        } finally {
            runCatching { wv.stopLoading() }
            runCatching { wv.destroy() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MissAvNativeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showWebFallback by remember { mutableStateOf(false) }
    if (showWebFallback) {
        MissAvWebScreen()
        return
    }

    var interceptedStream by remember { mutableStateOf<String?>(null) }
    var category by remember {
        val pending = MissAvCategoryTrigger.consume()
        mutableStateOf(
            pending?.let { (name, path) ->
                MISSAV_CATEGORIES.firstOrNull { it.path == path }
                    ?: MissAvCategory(name, path)
            } ?: MISSAV_CATEGORIES[0]
        )
    }
    var page by remember { mutableIntStateOf(1) }
    var totalPages by remember { mutableIntStateOf(1) }
    var videos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("正在通过站点验证…") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchKeyword by remember { mutableStateOf<String?>(null) }
    var resolvingTitle by remember { mutableStateOf<String?>(null) }
    // v1.3.4：主框架 403/CF challenge 连接关闭时切全屏可见完成验证
    var verifyVisible by remember { mutableStateOf(false) }
    var verifyDismissed by remember { mutableStateOf(false) }
    var mainFrameBlocked by remember { mutableStateOf(false) }
    var loadJob by remember { mutableStateOf<Job?>(null) }
    var activeLoadKey by remember { mutableStateOf<String?>(null) }
    var preloadJob by remember { mutableStateOf<Job?>(null) }
    val gridState = rememberLazyGridState()
    // 全站统一翻页：已加载页缓存，翻回/跳页命中秒开；总页数不回退
    val pageCache = remember { mutableMapOf<String, Pair<List<Video>, Int>>() }
    // v1.3.5 单 WebView 复用：重组不再新建 WebView（真机日志曾反复创建，
    // 每次都打断正在进行的提取）。离开页面时销毁。
    val webView = remember {
        createMissAvWebView(
            context,
            onStream = { url ->
                if (interceptedStream == null) interceptedStream = url
            },
            onMainFrameBlocked = { mainFrameBlocked = true }
        )
    }
    DisposableEffect(webView) {
        onDispose {
            loadJob?.cancel()
            preloadJob?.cancel()
            runCatching { webView.stopLoading() }
            runCatching { webView.destroy() }
        }
    }

    fun listUrlFor(targetPage: Int): String {
        val base = if (searchKeyword != null) {
            "$MISSAV_BASE/cn/search/${URLEncoder.encode(searchKeyword, "UTF-8")}"
        } else {
            MISSAV_BASE + category.path
        }
        return if (targetPage > 1) "$base?page=$targetPage" else base
    }

    fun listUrl(): String = listUrlFor(page)

    fun parseMissAvItems(result: JSONObject): List<Video> {
        val items = result.optJSONArray("items") ?: return emptyList()
        val list = mutableListOf<Video>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val code = o.optString("code")
            if (code.isBlank()) continue
            list.add(
                Video(
                    id = "missav_ws:$code",
                    title = o.optString("title").ifBlank { code.uppercase() },
                    duration = o.optString("duration"),
                    thumbnailUrl = o.optString("thumb").takeIf { it.isNotBlank() }
                )
            )
        }
        return list
    }

    /** 下一页预加载：独立离屏 WebView 后台提取入缓存，翻页秒开；
     *  前台加载/点详情时取消，不与当前页抢 WebView。 */
    fun preloadNextPage() {
        // v1.2.9 回归修复：禁用第二 WebView 预加载，恢复 v1.2.5 单 WebView 秒加载路径
        return
        if (page >= totalPages) return
        val nextUrl = listUrlFor(page + 1)
        if (pageCache.containsKey(nextUrl)) return
        val currentIds = videos.map { it.id }
        preloadJob?.cancel()
        preloadJob = scope.launch {
            delay(600)
            val wv = createMissAvWebView(context, onStream = {})
            try {
                wv.loadUrl(nextUrl)
                val deadline = System.currentTimeMillis() + 25_000
                while (System.currentTimeMillis() < deadline) {
                    delay(300)
                    val json = unwrapJsJson(wv.evalJs(LIST_JS)) ?: continue
                    val items = json.optJSONArray("items")
                    if (items == null || items.length() < 4) continue
                    val list = parseMissAvItems(json)
                    if (list.isNotEmpty() && list.map { it.id } != currentIds) {
                        val mp = maxOf(totalPages, json.optInt("maxPage", 1), page + 1)
                        pageCache[nextUrl] = list to mp
                        prefetchMissAvCovers(context, list)
                    }
                    break
                }
            } catch (e: Exception) {
                // 预加载失败不影响当前页
            } finally {
                runCatching { wv.stopLoading() }
                runCatching { wv.destroy() }
            }
        }
    }

    fun loadList(force: Boolean = false) {
        // v1.3.5 防重复重启：真机日志 loadList 在 10 秒内被反复触发，
        // 每次都取消上一次提取，页面明明加载完成列表却始终出不来。
        // 同一 URL 加载中直接忽略（重试按钮传 force=true）。
        val key = listUrl()
        if (!force && loadJob?.isActive == true && activeLoadKey == key) {
            AppLog.info("MissAV", "loadList 已在加载同一 URL，忽略重复触发 url=$key")
            return
        }
        preloadJob?.cancel()
        val cacheHit = pageCache[listUrl()]
        if (cacheHit != null) {
            videos = cacheHit.first
            totalPages = maxOf(totalPages, cacheHit.second, page)
            isLoading = false
            errorText = null
            prefetchMissAvCovers(context, videos)
            scope.launch { runCatching { gridState.scrollToItem(0) } }
            preloadNextPage()
            return
        }
        val wv = webView
        loadJob?.cancel()
        activeLoadKey = key
        loadJob = scope.launch {
            runCatching { gridState.scrollToItem(0) }
            isLoading = true
            errorText = null
            statusText = "正在通过站点验证并加载…"
            interceptedStream = null
            verifyVisible = false
            verifyDismissed = false
            mainFrameBlocked = false
            val startedAt = System.currentTimeMillis()
            AppLog.info("MissAV", "loadList 开始 url=${listUrl()} category=${category.name} page=$page search=$searchKeyword")
            wv.loadUrl(listUrl())
            // 沿用 v1.2.5：900ms 轮询、40 秒超时；切可见验证时延长到 90 秒
            var deadline = System.currentTimeMillis() + 40_000
            var clearanceCleared = false
            var result: JSONObject? = null
            var poll = 0
            var lastJson: JSONObject? = null
            // v1.3.4：记录条数最多的一轮。页面已加载但条目凑不满 4 时
            // 不再等满 40 秒判失败，稳定后先出已提取到的列表。
            var bestJson: JSONObject? = null
            var bestCount = 0
            var stablePolls = 0
            while (System.currentTimeMillis() < deadline) {
                delay(450)
                poll++
                val raw = wv.evalJs(LIST_JS)
                val json = unwrapJsJson(raw)
                if (json == null) {
                    AppLog.warn("MissAV", "loadList 轮询#$poll eval无结果 raw=${raw?.take(120)} elapsed=${System.currentTimeMillis()-startedAt}ms wvUrl=${wv.url} wvTitle=${wv.title}")
                    if (mainFrameBlocked && !verifyDismissed &&
                        System.currentTimeMillis() - startedAt > 6_000
                    ) {
                        if (!verifyVisible) {
                            verifyVisible = true
                            deadline = startedAt + 90_000
                            AppLog.info("MissAV", "主框架被拦，切全屏可见完成验证")
                        }
                        statusText = "请在页面中完成验证，完成后自动加载…"
                    }
                    continue
                }
                lastJson = json
                val items = json.optJSONArray("items")
                AppLog.info("MissAV", "loadList 轮询#$poll items=${items?.length() ?: 0} challenge=${json.optBoolean("challenge")} title=${json.optString("title").take(80)} url=${json.optString("url")} anchors=${json.optInt("anchors")} bodyLen=${json.optInt("bodyLen")} htmlLen=${json.optInt("htmlLen")} ready=${json.optString("ready")} elapsed=${System.currentTimeMillis()-startedAt}ms")
                val count = items?.length() ?: 0
                if (count > bestCount) {
                    bestCount = count
                    bestJson = json
                    stablePolls = 0
                } else if (count == bestCount && count > 0) {
                    stablePolls++
                }
                if (count >= 4) {
                    result = json
                    break
                }
                // 触发懒加载：每 4 轮滚一下隐藏 WebView，让下方卡片进 DOM
                if (poll % 4 == 0) {
                    wv.evalJs("window.scrollBy(0,1200);'ok'")
                }
                // 已等 8 秒且条数稳定 3 轮：先出列表，不判失败
                if (bestCount in 1..3 && stablePolls >= 3 &&
                    System.currentTimeMillis() - startedAt > 8_000
                ) {
                    AppLog.info("MissAV", "loadList 条目较少先出列表 count=$bestCount")
                    result = bestJson
                    break
                }
                val title = json.optString("title")
                val challenged = title.contains("moment", ignoreCase = true) ||
                    json.optBoolean("challenge") || mainFrameBlocked
                if (challenged) {
                    val elapsed = System.currentTimeMillis() - startedAt
                    // 失效的 cf_clearance 会让 challenge 反复连接关闭：
                    // 先清掉该域 clearance 重载一次，再切可见手动验证。
                    if (!clearanceCleared && elapsed > 10_000 && !verifyVisible) {
                        clearanceCleared = true
                        AppLog.info("MissAV", "challenge 持续，清 cf_clearance 后重载")
                        runCatching {
                            CookieManager.getInstance().setCookie(
                                MISSAV_BASE,
                                "cf_clearance=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/; Domain=.missav.ws"
                            )
                            CookieManager.getInstance().flush()
                        }
                        mainFrameBlocked = false
                        wv.loadUrl(listUrl())
                    } else if (!verifyDismissed && elapsed > 6_000) {
                        if (!verifyVisible) {
                            verifyVisible = true
                            deadline = startedAt + 90_000
                            AppLog.info("MissAV", "CF challenge 未通过，切全屏可见完成验证")
                        }
                        statusText = "请在页面中完成验证，完成后自动加载…"
                    } else {
                        statusText = "正在通过站点验证，请稍候…"
                    }
                }
            }
            verifyVisible = false
            if (result == null && bestCount > 0) result = bestJson
            AppLog.info("MissAV", "loadList 结束 success=${result != null} bestCount=$bestCount polls=$poll elapsed=${System.currentTimeMillis()-startedAt}ms lastTitle=${lastJson?.optString("title")} lastUrl=${lastJson?.optString("url")} challenge=${lastJson?.optBoolean("challenge")}")
            if (result == null) {
                isLoading = false
                if (videos.isEmpty()) {
                    errorText = "原生列表加载失败（站点验证未通过或结构变化），可切换网页版浏览，或导出日志回传定位"
                } else {
                    Toast.makeText(context, "加载失败，请重试", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            val list = parseMissAvItems(result)
            videos = list
            totalPages = maxOf(totalPages, result.optInt("maxPage", 1), page)
            pageCache[listUrl()] = list to totalPages
            isLoading = false
            prefetchMissAvCovers(context, list)
            preloadNextPage()
        }
    }

    fun openDetail(video: Video) {
        val wv = webView
        if (resolvingTitle != null) return
        val code = video.id.removePrefix("missav_ws:")
        val detailUrl = "$MISSAV_BASE/cn/$code"
        preloadJob?.cancel()
        loadJob?.cancel()
        loadJob = scope.launch {
            resolvingTitle = video.title
            interceptedStream = null
            AppLog.info("MissAV", "openDetail 开始 code=$code url=$detailUrl")
            AppLog.info("MissAV", "收藏解析开始 code=$code url=$detailUrl")
            wv.loadUrl(detailUrl)
            val deadline = System.currentTimeMillis() + 30_000
            var detail: JSONObject? = null
            var stream: String? = null
            while (System.currentTimeMillis() < deadline) {
                delay(900)
                val json = unwrapJsJson(wv.evalJs(DETAIL_JS))
                if (json != null) {
                    detail = json
                    val streams = json.optJSONArray("streams")
                    if (streams != null && streams.length() > 0) {
                        stream = streams.optString(0).takeIf { it.isNotBlank() }
                    }
                }
                if (stream == null) stream = interceptedStream
                if (!stream.isNullOrBlank()) break
            }
            resolvingTitle = null
            AppLog.info("MissAV", "openDetail 结束 code=$code hasStream=${!stream.isNullOrBlank()} title=${detail?.optString("title")?.take(80)}")
            if (stream.isNullOrBlank()) {
                Toast.makeText(
                    context,
                    "未提取到播放流，已为你打开网页版",
                    Toast.LENGTH_LONG
                ).show()
                showWebFallback = true
                return@launch
            }
            val genres = detail?.optJSONArray("genres")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            } ?: emptyList()
            val actresses = detail?.optJSONArray("actresses")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            } ?: emptyList()
            setStreamReferer(detailUrl)
            val intent = Intent(context, VideoPlayerActivity::class.java)
            intent.putExtra(
                "video",
                video.copy(
                    title = detail?.optString("title")?.takeIf { it.isNotBlank() } ?: video.title,
                    duration = detail?.optString("duration")?.takeIf { it.isNotBlank() }
                        ?: video.duration,
                    thumbnailUrl = detail?.optString("cover")?.takeIf { it.isNotBlank() }
                        ?: video.thumbnailUrl,
                    videoUrl = stream,
                    details = VideoDetails(
                        code = code.uppercase(),
                        releaseDate = detail?.optString("releaseDate") ?: "",
                        duration = detail?.optString("duration") ?: video.duration,
                        performer = actresses.joinToString("、"),
                        maker = detail?.optString("maker") ?: "",
                        genres = genres
                    )
                )
            )
            context.startActivity(intent)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.app_logo),
                            contentDescription = "MissAV",
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column {
                            Row {
                                Text(
                                    text = "Miss",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "AV",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = GlassColors.Accent
                                )
                            }
                            Text(
                                text = if (searchKeyword != null) "搜索：$searchKeyword"
                                else category.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { searchOpen = !searchOpen },
                        modifier = Modifier
                            .size(44.dp)
                            .glassCircle(tint = GlassColors.Accent)
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "搜索",
                            tint = GlassColors.AccentDeep,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    IconButton(
                        onClick = { showWebFallback = true },
                        modifier = Modifier
                            .size(44.dp)
                            .glassCircle(tint = GlassColors.Accent)
                    ) {
                        Icon(
                            Icons.Default.Language,
                            contentDescription = "网页版",
                            tint = GlassColors.AccentDeep,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // 隐藏 WebView：过 Cloudflare 验证并供 JS 提取（共享 Cookie 会话）
            AndroidView(
                factory = { webView },
                // 沿用 v1.2.5：真实视口藏在内容下；CF 验证卡住时
                // 切全屏可见让用户完成验证，完成后自动隐藏继续提取
                modifier = if (verifyVisible) {
                    Modifier.fillMaxSize().zIndex(5f)
                } else {
                    Modifier
                        .size(width = 360.dp, height = 640.dp)
                        .alpha(0.01f)
                        .align(Alignment.TopStart)
                }
            )
            if (verifyVisible) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(6f)
                        .background(Color(0xE61F2937))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "请完成页面验证，完成后自动加载",
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "关闭",
                        color = Color(0xFF93C5FD),
                        modifier = Modifier.clickable {
                            verifyVisible = false
                            verifyDismissed = true
                        }
                    )
                }
            }

            LaunchedEffect(webView) {
                if (videos.isEmpty()) loadList()
            }
            DisposableEffect(Unit) {
                onDispose { preloadJob?.cancel() }
            }

            if (searchOpen) {
                SiteSearchDialog(
                    siteName = "MissAV",
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onSearch = { q ->
                        com.android123av.app.state.SearchHistoryManager.addSearchHistory(q)
                        searchQuery = q
                        searchKeyword = q
                        searchOpen = false
                        page = 1
                        loadList()
                    },
                    onDismiss = { searchOpen = false }
                )
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MISSAV_CATEGORIES.forEach { cat ->
                        GlassChip(
                            text = cat.name,
                            selected = searchKeyword == null && category == cat,
                            onClick = {
                                category = cat
                                searchKeyword = null
                                page = 1
                                loadList()
                            }
                        )
                    }
                }

                when {
                    isLoading && videos.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .glassCircle(tint = GlassColors.Accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(32.dp),
                                        color = Color.White,
                                        strokeWidth = 3.dp
                                    )
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "首次加载需通过站点验证，之后会快很多",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                    errorText != null && videos.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.padding(32.dp)
                            ) {
                                Text(
                                    text = errorText!!,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    GlassChip(
                                        text = "重试",
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        onClick = { loadList(force = true) }
                                    )
                                    GlassChip(
                                        text = "打开网页版",
                                        selected = true,
                                        onClick = { showWebFallback = true }
                                    )
                                    GlassChip(
                                        text = "导出日志",
                                        onClick = { AppLog.exportShare(context) }
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                state = gridState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(videos, key = { "$page:${it.id}" }) { video ->
                                    MissAvGridCard(video = video, onClick = { openDetail(video) })
                                }
                                item(span = { GridItemSpan(2) }) {
                                    PaginationComponent(
                                        currentPage = page,
                                        totalPages = totalPages,
                                        hasNextPage = page < totalPages,
                                        hasPrevPage = page > 1,
                                        isLoading = isLoading,
                                        onLoadNext = { page += 1; loadList() },
                                        onLoadPrevious = { page -= 1; loadList() },
                                        onPageSelected = { page = it; loadList() }
                                    )
                                }
                            }
                            if (isLoading) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.TopCenter),
                                    color = GlassColors.Accent
                                )
                            }
                        }
                    }
                }
            }

            if (resolvingTitle != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .glassCard(24.dp)
                            .padding(horizontal = 28.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(color = GlassColors.Accent)
                        Text(
                            text = "正在解析播放地址…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MissAvGridCard(video: Video, onClick: () -> Unit) {
    val favVersion = LocalFavoritesManager.version
    val isFavorite = remember(video.id, favVersion) {
        LocalFavoritesManager.isFavorite(video.id)
    }
    val coverCandidates = remember(video.thumbnailUrl) {
        missAvCoverCandidates(video.thumbnailUrl)
    }
    var coverAttempt by remember(video.id, video.thumbnailUrl) { mutableIntStateOf(0) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .glassCard(20.dp)
            .clickable { onClick() }
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                        .data(coverCandidates.getOrNull(coverAttempt))
                        .setHeader("Referer", "$MISSAV_BASE/")
                        .setHeader("User-Agent", MISSAV_UA)
                        .size(512, 288)
                        .crossfade(false).build(),
                    contentDescription = video.title,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                    contentScale = ContentScale.Crop,
                    placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                    error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                    onError = {
                        // 主封面域失败自动切备用域同路径封面
                        if (coverAttempt < coverCandidates.lastIndex) coverAttempt++
                    }
                )
                if (video.duration.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = video.duration,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(32.dp)
                        .glassCircle(tint = if (isFavorite) GlassColors.Accent else null)
                        .clickable { LocalFavoritesManager.toggle(video) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "收藏",
                        tint = if (isFavorite) Color.White else GlassColors.AccentDeep,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Text(
                text = video.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}
