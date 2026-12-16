package com.android123av.app.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.android123av.app.ui.GlassChip
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassCard
import com.android123av.app.ui.glassCircle
import com.android123av.app.ui.glassPressClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume

/** 其他页点击分类后，首页原生列表消费待打开的分类路径。 */
object ExtCategoryTrigger {
    private var pending: Pair<String, String>? = null // siteId to path
    fun request(siteId: String, path: String) { pending = siteId to path }
    fun consume(siteId: String): String? {
        val p = pending
        pending = null
        return if (p?.first == siteId) p.second else null
    }
}

object MissAvCategoryTrigger {
    private var pending: Pair<String, String>? = null // name to path
    fun request(name: String, path: String) { pending = name to path }
    fun consume(): Pair<String, String>? {
        val p = pending
        pending = null
        return p
    }
}

data class CategoryGroup(val title: String, val items: List<Pair<String, String>>)

private val MISSAV_GROUPS = listOf(
    CategoryGroup("中文字幕", listOf("中文字幕" to "/cn/chinese-subtitle")),
    CategoryGroup(
        "观看日本AV", listOf(
            "全部" to "/cn", "新发布" to "/cn/new", "最近发行" to "/cn/release",
            "今日热门" to "/cn/today-hot", "本周热门" to "/cn/weekly-hot",
            "本月热门" to "/cn/monthly-hot"
        )
    ),
    CategoryGroup(
        "素人", listOf(
            "素人" to "/cn/amateur", "FC2" to "/cn/fc2"
        )
    ),
    CategoryGroup(
        "无码影片", listOf(
            "无码流出" to "/cn/uncensored-leak", "无码" to "/cn/uncensored"
        )
    ),
    CategoryGroup(
        "亚洲AV", listOf(
            "亚洲" to "/cn/asian", "国产" to "/cn/chinese", "韩国" to "/cn/korean"
        )
    )
)

@Composable
private fun CategoryGroups(
    groups: List<CategoryGroup>,
    onOpen: (String, String) -> Unit
) {
    var expanded by remember { mutableStateOf(groups.firstOrNull()?.title) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        groups.forEach { group ->
            Column(
                modifier = Modifier.fillMaxWidth().glassCard(20.dp).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .glassPressClickable(RoundedCornerShape(14.dp)) {
                            expanded = if (expanded == group.title) null else group.title
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        if (expanded == group.title) Icons.Default.ExpandLess
                        else Icons.Default.ExpandMore,
                        contentDescription = if (expanded == group.title) "收起" else "展开",
                        tint = GlassColors.AccentDeep
                    )
                }
                if (expanded == group.title) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        group.items.forEach { (name, path) ->
                            GlassChip(text = name, onClick = { onOpen(name, path) })
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExternalOtherScreen(config: ExtSiteConfig, onOpenCategory: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "${config.titleMain}${config.titleAccent} 分类",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        CategoryGroups(
            groups = listOf(
                CategoryGroup(
                    "全部分类",
                    extDisplayCategories(config).map { it.name to it.path }
                )
            ),
            onOpen = { _, path -> onOpenCategory(path) }
        )
        Spacer(modifier = Modifier.height(72.dp))
    }
}

private data class ActressRank(val name: String, val slug: String, val avatar: String)

private val ACTRESS_JS = """
(function(){
  var seen={}, out=[];
  var anchors=document.querySelectorAll('a[href*="/actresses/"]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i];
    var m=(a.href||'').match(/\/actresses\/([a-z0-9\-]+)/i);
    if(!m||seen[m[1]]) continue;
    var img=a.querySelector('img');
    var node=a,text='';
    for(var d=0;d<3&&node;d++){ node=node.parentElement; if(node) text=node.innerText||''; if(text.trim().length>1) break; }
    if(!img&&node) img=node.querySelector('img');
    var lines=text.split('\n').map(function(x){return x.trim();}).filter(function(x){return x.length>0&&x.length<30;});
    var name=(img&&img.alt)?img.alt:(lines.length?lines[0]:m[1]);
    seen[m[1]]=1;
    out.push({name:name,slug:m[1],avatar:img?(img.getAttribute('data-src')||img.src||''):''});
    if(out.length>=60) break;
  }
  return JSON.stringify({items:out,title:document.title||''});
})()
""".trimIndent()

private val MISSAV_ACTRESS_TABS: List<Pair<String, List<String>>> = listOf(
    "推荐" to listOf(
        "https://missav.ws/cn/actresses",
        "https://missav.ws/cn/actresses/recommended"
    ),
    "有码" to listOf(
        "https://missav.ws/cn/actresses/censored",
        "https://missav.ws/cn/actresses?type=censored",
        "https://missav.ws/cn/censored/actresses"
    ),
    "无码" to listOf(
        "https://missav.ws/cn/actresses/uncensored",
        "https://missav.ws/cn/actresses?type=uncensored",
        "https://missav.ws/cn/uncensored/actresses"
    ),
    "新人" to listOf(
        "https://missav.ws/cn/actresses/new",
        "https://missav.ws/cn/new-actresses",
        "https://missav.ws/cn/actresses?sort=new"
    ),
    "月排名" to listOf(
        "https://missav.ws/cn/actresses/ranking?period=month",
        "https://missav.ws/cn/actresses/monthly-ranking",
        "https://missav.ws/cn/actresses/ranking"
    )
)

/**
 * MissAV 演员介绍（JavDB 同款）：推荐/有码/无码/新人/月排名 tabs，
 * 头像网格+姓名，点按进演员作品页。数据经隐藏 WebView 提取 MissAV 演员页。
 */
@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MissAvOtherScreen(onOpenCategory: (String, String) -> Unit) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var selectedTab by remember { mutableStateOf(MISSAV_ACTRESS_TABS.first().first) }
    var actresses by remember { mutableStateOf<List<ActressRank>>(emptyList()) }
    var status by remember { mutableStateOf("正在加载演员介绍…") }
    var retry by remember { mutableIntStateOf(0) }
    val cache = remember { mutableMapOf<String, List<ActressRank>>() }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.userAgentString =
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = WebViewClient()
                    webView = this
                }
            },
            modifier = Modifier.size(1.dp).alpha(0.01f).align(Alignment.TopStart)
        )
        LaunchedEffect(webView, selectedTab, retry) {
            val wv = webView ?: return@LaunchedEffect
            cache[selectedTab]?.let {
                actresses = it
                status = ""
                return@LaunchedEffect
            }
            actresses = emptyList()
            status = "正在加载${selectedTab}演员…"
            suspend fun eval(js: String): JSONObject? {
                val raw = suspendCancellableCoroutine<String?> { cont ->
                    wv.evaluateJavascript(js) { v -> if (cont.isActive) cont.resume(v) }
                }
                return try {
                    val inner = JSONObject("{\"v\":$raw}").optString("v")
                    if (inner.isBlank()) null else JSONObject(inner)
                } catch (e: Exception) { null }
            }
            val candidates = MISSAV_ACTRESS_TABS.first { it.first == selectedTab }.second
            for (url in candidates) {
                if (actresses.isNotEmpty()) break
                wv.loadUrl(url)
                val deadline = System.currentTimeMillis() + 20_000
                while (System.currentTimeMillis() < deadline && actresses.isEmpty()) {
                    delay(700)
                    wv.evaluateJavascript(
                        "(function(){window.scrollTo(0,document.body.scrollHeight);return 'ok';})()",
                        null
                    )
                    val json = eval(ACTRESS_JS) ?: continue
                    val items = json.optJSONArray("items") ?: continue
                    if (items.length() >= 4) {
                        val list = (0 until items.length()).mapNotNull { i ->
                            val o = items.optJSONObject(i) ?: return@mapNotNull null
                            ActressRank(o.optString("name"), o.optString("slug"), o.optString("avatar"))
                        }.filter { it.name.isNotBlank() && it.slug.isNotBlank() }
                        if (list.isNotEmpty()) {
                            actresses = list
                            cache[selectedTab] = list
                            status = ""
                        }
                    }
                }
            }
            if (actresses.isEmpty()) {
                status = "${selectedTab}演员加载失败（站点验证未通过或路径变化），可重试"
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "MissAV 分类",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            CategoryGroups(groups = MISSAV_GROUPS, onOpen = onOpenCategory)

            Text(
                text = "演员介绍",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MISSAV_ACTRESS_TABS.forEach { (name, _) ->
                    GlassChip(
                        text = name,
                        selected = selectedTab == name,
                        onClick = { selectedTab = name }
                    )
                }
            }
            if (actresses.isEmpty()) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (status.contains("失败")) {
                    GlassChip(text = "重试加载", selected = true, onClick = {
                        cache.remove(selectedTab)
                        retry++
                    })
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.height(560.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    itemsIndexed(actresses, key = { _, a -> a.slug }) { index, actress ->
                        Box(
                            modifier = Modifier.fillMaxWidth().glassCard(20.dp)
                                .clickable {
                                    onOpenCategory(actress.name, "/cn/actresses/${actress.slug}")
                                }
                                .padding(12.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(contentAlignment = Alignment.TopEnd) {
                                    AsyncImage(
                                        model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                                            .data(actress.avatar)
                                            .setHeader("Referer", "https://missav.ws/")
                                            .crossfade(true).build(),
                                        contentDescription = actress.name,
                                        modifier = Modifier.size(64.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop
                                    )
                                    if (selectedTab == "月排名") {
                                        Box(
                                            modifier = Modifier.size(24.dp).clip(CircleShape)
                                                .background(GlassColors.Accent),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = (index + 1).toString(),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = actress.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}
