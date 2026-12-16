package com.android123av.app.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
                    modifier = Modifier.fillMaxWidth().clickable {
                        expanded = if (expanded == group.title) null else group.title
                    },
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
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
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
                    config.categories.map { it.name to it.path }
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

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MissAvOtherScreen(onOpenCategory: (String, String) -> Unit) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var actresses by remember { mutableStateOf<List<ActressRank>>(emptyList()) }
    var rankStatus by remember { mutableStateOf("正在加载女优排行…") }
    val scope = rememberCoroutineScope()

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
        LaunchedEffect(webView) {
            val wv = webView ?: return@LaunchedEffect
            wv.loadUrl("https://missav.ws/cn/actresses")
            val deadline = System.currentTimeMillis() + 40_000
            while (System.currentTimeMillis() < deadline && actresses.isEmpty()) {
                delay(900)
                val raw = suspendCancellableCoroutine<String?> { cont ->
                    wv.evaluateJavascript(ACTRESS_JS) { v ->
                        if (cont.isActive) cont.resume(v)
                    }
                }
                val json = try {
                    val inner = JSONObject("{\"v\":$raw}").optString("v")
                    if (inner.isBlank()) null else JSONObject(inner)
                } catch (e: Exception) { null } ?: continue
                val items = json.optJSONArray("items") ?: continue
                if (items.length() >= 4) {
                    actresses = (0 until items.length()).mapNotNull { i ->
                        val o = items.optJSONObject(i) ?: return@mapNotNull null
                        ActressRank(o.optString("name"), o.optString("slug"), o.optString("avatar"))
                    }
                    rankStatus = ""
                }
            }
            if (actresses.isEmpty()) rankStatus = "女优排行加载失败（站点验证未通过），可稍后重试"
        }

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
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
                text = "女优排行",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (actresses.isEmpty()) {
                Text(
                    text = rankStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.height(560.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    itemsIndexed(actresses, key = { _, a -> a.slug }) { index, actress ->
                        val rank = index + 1
                        val badgeColor = when (rank) {
                            1 -> Color(0xFFF2B705)
                            2 -> Color(0xFFB8C0CC)
                            3 -> Color(0xFFCD7F32)
                            else -> GlassColors.Accent
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth().glassCard(20.dp)
                                .clickable {
                                    onOpenCategory(actress.name, "/cn/actresses/${actress.slug}")
                                }
                                .padding(14.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(contentAlignment = Alignment.TopEnd) {
                                    AsyncImage(
                                        model = actress.avatar,
                                        contentDescription = actress.name,
                                        modifier = Modifier.size(72.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop
                                    )
                                    Box(
                                        modifier = Modifier.size(26.dp).clip(CircleShape)
                                            .background(badgeColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = rank.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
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
