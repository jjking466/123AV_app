package com.android123av.app.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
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
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.android123av.app.R
import com.android123av.app.VideoPlayerActivity
import com.android123av.app.models.Video
import com.android123av.app.models.VideoDetails
import com.android123av.app.network.setStreamReferer
import com.android123av.app.state.LocalFavoritesManager
import com.android123av.app.ui.GlassChip
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassCard
import com.android123av.app.ui.glassCapsule
import com.android123av.app.ui.glassCircle
import com.android123av.app.ui.glassSurface
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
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

private val LIST_JS = """
(function(){
  var skip={'new':1,'release':1,'today-hot':1,'weekly-hot':1,'monthly-hot':1,
    'uncensored-leak':1,'fc2':1,'actresses':1,'genres':1,'makers':1,'search':1,
    'login':1,'register':1,'dmca':1,'about':1,'contact':1};
  var seen={}, out=[];
  var anchors=document.querySelectorAll('a[href]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i];
    var m=(a.href||'').match(/missav\.ws\/cn\/([a-z0-9][a-z0-9\-_]*)\/?(\?.*)?$/i);
    if(!m) continue;
    var code=m[1].toLowerCase();
    if(skip[code]||seen[code]) continue;
    var img=a.querySelector('img');
    if(!img) continue;
    var thumb=img.getAttribute('data-src')||img.src||'';
    if(!thumb) continue;
    var title=(img.alt||a.getAttribute('title')||'').trim();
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
  var maxPage=1;
  var pageLinks=document.querySelectorAll('a[href*="page="]');
  for(var j=0;j<pageLinks.length;j++){
    var pm=(pageLinks[j].href||'').match(/[?&]page=(\d+)/);
    if(pm) maxPage=Math.max(maxPage,parseInt(pm[1],10));
  }
  return JSON.stringify({items:out,maxPage:maxPage,title:document.title||''});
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
    suspendCancellableCoroutine { cont ->
        evaluateJavascript(js) { value ->
            if (cont.isActive) cont.resume(value)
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

    var webView by remember { mutableStateOf<WebView?>(null) }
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
    var loadJob by remember { mutableStateOf<Job?>(null) }

    fun listUrl(): String {
        val base = if (searchKeyword != null) {
            "$MISSAV_BASE/cn/search/${URLEncoder.encode(searchKeyword, "UTF-8")}"
        } else {
            MISSAV_BASE + category.path
        }
        return if (page > 1) "$base?page=$page" else base
    }

    fun loadList() {
        val wv = webView ?: return
        loadJob?.cancel()
        loadJob = scope.launch {
            isLoading = true
            errorText = null
            statusText = "正在通过站点验证并加载…"
            interceptedStream = null
            wv.loadUrl(listUrl())
            val deadline = System.currentTimeMillis() + 40_000
            var result: JSONObject? = null
            while (System.currentTimeMillis() < deadline) {
                delay(900)
                val json = unwrapJsJson(wv.evalJs(LIST_JS)) ?: continue
                val items = json.optJSONArray("items")
                if (items != null && items.length() >= 4) {
                    result = json
                    break
                }
                val title = json.optString("title")
                if (title.contains("moment", ignoreCase = true)) {
                    statusText = "正在通过站点验证，请稍候…"
                }
            }
            if (result == null) {
                isLoading = false
                if (videos.isEmpty()) {
                    errorText = "原生列表加载失败（站点验证未通过或结构变化），可切换网页版浏览"
                } else {
                    Toast.makeText(context, "加载失败，请重试", Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            val items = result.optJSONArray("items")!!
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
            videos = list
            totalPages = result.optInt("maxPage", 1).coerceAtLeast(page)
            isLoading = false
        }
    }

    fun openDetail(video: Video) {
        val wv = webView ?: return
        if (resolvingTitle != null) return
        val code = video.id.removePrefix("missav_ws:")
        val detailUrl = "$MISSAV_BASE/cn/$code"
        loadJob?.cancel()
        loadJob = scope.launch {
            resolvingTitle = video.title
            interceptedStream = null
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
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                                "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val url = request?.url?.toString().orEmpty()
                                if (url.contains(".m3u8")) {
                                    view?.post {
                                        if (interceptedStream == null) interceptedStream = url
                                    }
                                }
                                return super.shouldInterceptRequest(view, request)
                            }
                        }
                        webView = this
                    }
                },
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0.01f)
                    .align(Alignment.TopStart)
            )

            LaunchedEffect(webView) {
                if (webView != null && videos.isEmpty()) loadList()
            }

            Column(modifier = Modifier.fillMaxSize()) {
                if (searchOpen) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .glassSurface(RoundedCornerShape(50))
                        ) {
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("搜索 MissAV…") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    if (searchQuery.isNotBlank()) {
                                        searchKeyword = searchQuery.trim()
                                        page = 1
                                        loadList()
                                    }
                                }),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        GlassChip(
                            text = "搜索",
                            selected = true,
                            onClick = {
                                if (searchQuery.isNotBlank()) {
                                    searchKeyword = searchQuery.trim()
                                    page = 1
                                    loadList()
                                }
                            }
                        )
                    }
                }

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
                                        onClick = { loadList() }
                                    )
                                    GlassChip(
                                        text = "打开网页版",
                                        selected = true,
                                        onClick = { showWebFallback = true }
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(videos, key = { it.id }) { video ->
                                    MissAvGridCard(video = video, onClick = { openDetail(video) })
                                }
                                item(span = { GridItemSpan(2) }) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .glassCapsule()
                                                .clickable(enabled = page > 1 && !isLoading) {
                                                    page -= 1
                                                    loadList()
                                                }
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                    contentDescription = "上一页",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text("上一页", style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Box(
                                            modifier = Modifier
                                                .glassCapsule(selected = true)
                                                .padding(horizontal = 14.dp, vertical = 9.dp)
                                        ) {
                                            Text(
                                                text = "第 $page / $totalPages 页",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = Color.White
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Box(
                                            modifier = Modifier
                                                .glassCapsule()
                                                .clickable(enabled = page < totalPages && !isLoading) {
                                                    page += 1
                                                    loadList()
                                                }
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text("下一页", style = MaterialTheme.typography.labelLarge)
                                                Icon(
                                                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                    contentDescription = "下一页",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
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
                    model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                        .data(video.thumbnailUrl)
                        .setHeader("Referer", "https://missav.ws/")
                        .setHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                        .crossfade(true).build(),
                    contentDescription = video.title,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                    contentScale = ContentScale.Crop,
                    placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                    error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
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
