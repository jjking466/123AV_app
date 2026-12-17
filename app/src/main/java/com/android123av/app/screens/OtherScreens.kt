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

private data class ActressRank(
    val name: String, val slug: String, val avatar: String, val meta: String = ""
)

private val ACTRESS_JS = """
(function(){
  var seen={}, out=[];
  var skip={'ranking':1,'censored':1,'uncensored':1,'new':1,'recommended':1,'':1};
  var anchors=document.querySelectorAll('a[href*="/actresses/"]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i];
    // 官网演员链接是姓名本身（/cn/actresses/葉月奈穗、/cn/actresses/Natsu%20awak），
    // 不是英文 slug；旧正则 [a-z0-9-]+ 匹配不上中文姓名链接（一直加载根因）
    var m=(a.href||'').match(/\/actresses\/([^?#\/]+)/);
    if(!m) continue;
    var slug=m[1];
    try{ slug=decodeURIComponent(slug); }catch(e){}
    if(skip[slug.toLowerCase()]||seen[slug]) continue;
    var img=a.querySelector('img');
    var node=a,text='';
    for(var d=0;d<4&&node;d++){
      node=node.parentElement;
      if(node){ text=node.innerText||''; if(!img) img=node.querySelector('img'); }
      if(text.trim().length>1) break;
    }
    var lines=text.split('\n').map(function(x){return x.trim();})
      .filter(function(x){return x.length>0&&x.length<40;});
    var name=(img&&img.alt&&img.alt.trim())?img.alt.trim():(lines.length?lines[0]:slug);
    // 官网卡片信息行：身高/三围/生日/作品数，取姓名后一行作副标题
    var meta='';
    for(var li=0;li<lines.length;li++){
      if(lines[li]!==name&&/(cm|\d{4}-\d{2}-\d{2}|部|视频|作品)/.test(lines[li])){
        meta=lines[li]; break;
      }
    }
    var avatar='';
    if(img){
      var cands=[img.getAttribute('data-src'),img.getAttribute('data-original'),
        (img.getAttribute('srcset')||'').split(',')[0].trim().split(' ')[0],img.src];
      for(var ci=0;ci<cands.length;ci++){
        var u=(cands[ci]||'').trim();
        if(u&&u.indexOf('data:')!==0&&!/placeholder|blank|loading/i.test(u)){ avatar=u; break; }
      }
    }
    seen[slug]=1;
    out.push({name:name,slug:slug,avatar:avatar,meta:meta});
    if(out.length>=60) break;
  }
  return JSON.stringify({items:out,title:document.title||''});
})()
""".trimIndent()

// 官网导航结构：女优一览 / 女优排行（旧推荐/有码/无码/新人/月排名为臆测路径）
private val MISSAV_ACTRESS_TABS: List<Pair<String, List<String>>> = listOf(
    "女优一览" to listOf(
        "https://missav.ws/cn/actresses"
    ),
    "女优排行" to listOf(
        "https://missav.ws/cn/actresses/ranking",
        "https://missav.ws/cn/ranking/actresses",
        "https://missav.ws/cn/actresses?sort=monthly_views"
    )
)

/**
 * MissAV 演员介绍（按官网结构）：女优一览/女优排行 tabs，头像网格+姓名+
 * 信息行（身高/生日/作品数），排行带名次徽标，点按进演员作品页。
 * 数据经隐藏 WebView 提取官网演员页。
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
                            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = WebViewClient()
                    webView = this
                }
            },
            // 1dp WebView 过不了 CF 验证（一直加载根因之一），给真实视口藏在内容下
            modifier = Modifier.size(width = 360.dp, height = 640.dp).alpha(0.01f).align(Alignment.TopStart)
        )
        LaunchedEffect(webView, selectedTab, retry) {
            val wv = webView ?: return@LaunchedEffect
            cache[selectedTab]?.let {
                actresses = it
                status = ""
                return@LaunchedEffect
            }
            actresses = emptyList()
            status = "正在加载${selectedTab}…"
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
                val startedAt = System.currentTimeMillis()
                val deadline = startedAt + 15_000
                while (System.currentTimeMillis() < deadline && actresses.isEmpty()) {
                    delay(350)
                    wv.evaluateJavascript(
                        "(function(){window.scrollBy(0,window.innerHeight);" +
                            "var imgs=document.querySelectorAll('img');" +
                            "for(var j=0;j<imgs.length;j++){imgs[j].loading='eager';" +
                            "var ds=imgs[j].getAttribute('data-src');" +
                            "if(ds&&(!imgs[j].src||imgs[j].src.indexOf('data:')===0))imgs[j].src=ds;}" +
                            "return 'ok';})()",
                        null
                    )
                    val json = eval(ACTRESS_JS) ?: continue
                    val items = json.optJSONArray("items") ?: continue
                    val elapsed = System.currentTimeMillis() - startedAt
                    val verifying = json.optString("title")
                        .contains("moment", ignoreCase = true)
                    // 页面已加载却无演员条目：路径不对，提前换下一候选，
                    // 不再每候选等满 20 秒（推荐一直加载根因）
                    if (!verifying && items.length() == 0 && elapsed > 5_000) break
                    if (items.length() >= 4 || (items.length() >= 1 && elapsed > 6_000)) {
                        val list = (0 until items.length()).mapNotNull { i ->
                            val o = items.optJSONObject(i) ?: return@mapNotNull null
                            ActressRank(
                                o.optString("name"), o.optString("slug"),
                                o.optString("avatar"), o.optString("meta")
                            )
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
                status = "${selectedTab}加载失败（站点验证未通过或路径变化），可重试"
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
                                    onOpenCategory(
                                        actress.name,
                                        "/cn/actresses/" + android.net.Uri.encode(actress.slug)
                                    )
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
                                    if (selectedTab == "女优排行") {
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
                                if (actress.meta.isNotBlank()) {
                                    Text(
                                        text = actress.meta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}
