package com.android123av.app.screens

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.android123av.app.R
import com.android123av.app.VideoPlayerActivity
import com.android123av.app.models.Video
import com.android123av.app.models.VideoDetails
import com.android123av.app.network.getOkHttpClient
import com.android123av.app.network.setStreamReferer
import com.android123av.app.state.LocalFavoritesManager
import com.android123av.app.state.SearchHistoryManager
import com.android123av.app.components.PaginationComponent
import com.android123av.app.ui.GlassChip
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassCard
import com.android123av.app.ui.glassCapsule
import com.android123av.app.ui.glassCircle
import com.android123av.app.ui.glassSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import kotlin.coroutines.resume

/**
 * 外部站点原生页（JavDB / aplovesoon / hohoj）：与 123AV/MissAV 一致的液态玻璃
 * 列表/搜索/分页/详情/收藏，播放走原生播放器带 Referer。
 *
 * 实测（2026-12）：aplovesoon.com 与 hohoj.tv 可直连（OkHttp/Jsoup 解析，
 * 详情页可提取 m3u8）；javdb.com 直连 403（Cloudflare），复用 MissAV 的隐藏
 * WebView 提取方案。JavDB 本质是番号资料库，通常无在线播放流：详情以信息
 * 展示为主，无流时提供「网页版打开」，有预览流才进原生播放。提取失败回退网页版。
 * 收藏/历史 ID 按站点前缀隔离。
 */

enum class ExtSiteKind { JAVDB, APLOVESOON, HOHOJ, GENERIC_DIRECT, GENERIC_WEB, HELLOAV }

data class ExtCategory(val name: String, val path: String)

data class ExtSiteConfig(
    val kind: ExtSiteKind,
    val siteId: String,
    val titleMain: String,
    val titleAccent: String,
    val baseUrl: String,
    val categories: List<ExtCategory>,
    val useWebViewExtract: Boolean,
    // 通用站点（GENERIC_*）配置：链接正则捕获组1为 rawId，模板含 {id}/{q}
    val linkRegex: String = "",
    val detailPath: String = "",
    val searchPath: String = "",
    val pageStyle: String = "query_page", // query_page | path_page | query_p
    val loginUrl: String = "",
    // 列表可直连但详情有验证（如 PornBest 工作量验证）时详情走 WebView
    val detailWebView: Boolean = false,
    // 已知备用镜像域名（不编造未知域名）；主站失败自动切换
    val mirrors: List<String> = emptyList()
)

val JAVDB_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.JAVDB,
    siteId = "javdb_com",
    titleMain = "Jav",
    titleAccent = "DB",
    baseUrl = "https://javdb.com",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("有码", "/censored"),
        ExtCategory("无码", "/uncensored"),
        ExtCategory("欧美", "/western"),
        ExtCategory("FC2", "/fc2"),
    ),
    useWebViewExtract = true,
    loginUrl = "https://javdb.com/auth/signin"
)

val APLOVESOON_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.APLOVESOON,
    siteId = "aplovesoon_com",
    titleMain = "AV",
    titleAccent = "Porn",
    baseUrl = "https://aplovesoon.com",
    categories = listOf(
        ExtCategory("全部", "/riben-av/"),
        ExtCategory("日本AV", "/riben-av/"),
        ExtCategory("国产", "/guochan-av/"),
        ExtCategory("短视频", "/short-video/"),
        ExtCategory("短剧", "/short-drama/")
    ),
    useWebViewExtract = false
)

val HOHOJ_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.HOHOJ,
    siteId = "hohoj_tv",
    titleMain = "HoHo",
    titleAccent = "J",
    baseUrl = "https://hohoj.tv",
    categories = listOf(
        ExtCategory("全部", "/search?order=latest"),
        ExtCategory("有码", "/search?type=censored&order=latest"),
        ExtCategory("无码", "/search?type=uncensored"),
        ExtCategory("中文", "/search?type=chinese"),
        ExtCategory("欧美", "/search?type=europe"),
        ExtCategory("丝袜美腿", "/main_ctg?id=1&name=x"),
        ExtCategory("主奴调教", "/main_ctg?id=3&name=x"),
        ExtCategory("制服诱惑", "/main_ctg?id=4&name=x"),
        ExtCategory("多P群交", "/main_ctg?id=5&name=x"),
        ExtCategory("角色剧情", "/main_ctg?id=6&name=x"),
        ExtCategory("出轨", "/main_ctg?id=7&name=x"),
        ExtCategory("乱伦", "/main_ctg?id=8&name=x"),
        ExtCategory("巨乳美乳", "/main_ctg?id=9&name=x"),
        ExtCategory("潮吹放尿", "/main_ctg?id=10&name=x"),
        ExtCategory("走后门", "/main_ctg?id=11&name=x"),
        ExtCategory("内射受孕", "/main_ctg?id=12&name=x"),
    ),
    useWebViewExtract = false
)


val MJV_CONFIG = ExtSiteConfig(
    // 实测：mjv001.com 可直连（无 CF）；根路径 / 是年龄门页（同意按钮为
    // input[type=submit]，旧 WebView 自动点击选不到），故「全部」用 /zh/ 首页
    // 聚合列表，分类用原站 {cat}_list/all/{page}.html，详情需 YES_Eighteen cookie。
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "mjv001_com",
    titleMain = "MJV", titleAccent = "18AV", baseUrl = "https://mjv001.com",
    categories = listOf(
        ExtCategory("全部", "/zh/censored_list/all/1.html"),
        ExtCategory("中文字幕", "/zh/chinese_list/all/1.html"),
        ExtCategory("有码", "/zh/censored_list/all/1.html"),
        ExtCategory("无码破解", "/zh/reducing-mosaic_list/all/1.html"),
        ExtCategory("无码", "/zh/uncensored_list/all/1.html"),
        ExtCategory("素人", "/zh/amateurjav_list/all/1.html"),
        ExtCategory("国产自拍", "/zh/dt_list/all/1.html"),
        ExtCategory("H动画", "/zh/animation_list/all/1.html"),
        ExtCategory("同人", "/zh/doujin_list/all/1.html")
    ),
    useWebViewExtract = false,
    linkRegex = """/zh/([A-Za-z0-9\-]+_content/\d+/[^/]+\.html)""",
    detailPath = "/zh/{id}",
    searchPath = "/zh/fc_search/all/{q}/1.html",
    pageStyle = "mjv_list"
)

val JABLE_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "jable_tv",
    titleMain = "Jable", titleAccent = ".TV", baseUrl = "https://jable.tv",
    categories = listOf(
        ExtCategory("全部", "/latest-updates/"),
        ExtCategory("最新", "/new-release/"),
        ExtCategory("热门", "/hot/"),
        ExtCategory("最近更新", "/latest-updates/"),
        ExtCategory("中文字幕", "/categories/chinese-subtitle/"),
        ExtCategory("有码", "/categories/censored/"),
        ExtCategory("无码", "/categories/uncensored/")
    ),
    useWebViewExtract = true,
    linkRegex = """/videos/([a-z0-9\-]+)/""",
    detailPath = "/videos/{id}/",
    searchPath = "/search/{q}/",
    pageStyle = "kvs_page"
)

val JAVGURU_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "jav_guru",
    titleMain = "Jav", titleAccent = "Guru", baseUrl = "https://jav.guru",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("有码", "/category/censored/"),
        ExtCategory("无码", "/category/uncensored/"),
        ExtCategory("FC2", "/category/fc2/")
    ),
    useWebViewExtract = false,
    linkRegex = """jav\.guru/(\d+/[^/]+)/""",
    detailPath = "/{id}/",
    searchPath = "/?s={q}",
    pageStyle = "path_page"
)

val JAVDOCK_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "javdock_com",
    titleMain = "Jav", titleAccent = "Dock", baseUrl = "https://www.javdock.com",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("有码", "/category/censored/"),
        ExtCategory("无码", "/category/uncensored/")
    ),
    useWebViewExtract = true,
    linkRegex = """javdock\.com/([a-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/?s={q}",
    pageStyle = "path_page"
)

val JAVMOST_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "javmost_ws",
    titleMain = "Jav", titleAccent = "Most", baseUrl = "https://www.javmost.ws",
    categories = listOf(
        ExtCategory("全部", "/category/all/"),
        ExtCategory("有码", "/category/censor/"),
        ExtCategory("无码", "/category/uncensor/"),
        ExtCategory("薄码", "/category/mosaic/")
    ),
    useWebViewExtract = false,
    linkRegex = """javmost\.ws/([A-Za-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/search/{q}/",
    pageStyle = "path_page"
)

val COSPLAYTELE_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "cosplaytele_com",
    titleMain = "Cosplay", titleAccent = "Tele", baseUrl = "https://cosplaytele.com",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("视频", "/category/video-cosplayyy/"),
        ExtCategory("写真", "/category/cosplay/"),
        ExtCategory("Cosplay Nude", "/category/cosplay-nudee/"),
        ExtCategory("Cosplay Ero", "/category/cosplay-ero/"),
        ExtCategory("24小时", "/24-hours/"),
        ExtCategory("3天", "/3-day/"),
        ExtCategory("7天", "/7-day/")
    ),
    useWebViewExtract = false,
    linkRegex = """cosplaytele\.com/([a-z0-9\-]{3,})/""",
    detailPath = "/{id}/",
    searchPath = "/?s={q}",
    pageStyle = "path_page"
)

val ROUVOD_CONFIG = ExtSiteConfig(
    // 实测：rouvod.xyz 可直连 SSR，详情 /v/{id}（旧正则 /video|watch 不匹配
    // 导致提取为 0），分类为原站 /t/{标签}（24 条/页，?page=N），详情含 m3u8。
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "rouvod_xyz",
    titleMain = "肉", titleAccent = "视频", baseUrl = "https://rouvod.xyz",
    categories = listOf(
        ExtCategory("全部", "/t/國產AV"),
        ExtCategory("国产AV", "/t/國產AV"),
        ExtCategory("日本", "/t/日本"),
        ExtCategory("自拍流出", "/t/自拍流出"),
        ExtCategory("探花", "/t/探花"),
        ExtCategory("OnlyFans", "/t/OnlyFans"),
        ExtCategory("麻豆传媒", "/t/麻豆傳媒")
    ),
    useWebViewExtract = false,
    linkRegex = """/v/([A-Za-z0-9]+)""",
    detailPath = "/v/{id}",
    searchPath = "/search?q={q}",
    pageStyle = "query_page"
)

val SUPJAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "supjav_com",
    titleMain = "Sup", titleAccent = "Jav", baseUrl = "https://supjav.com",
    categories = listOf(
        ExtCategory("全部", "/zh"),
        ExtCategory("薄码", "/zh/category/reducing-mosaic"),
        ExtCategory("有码", "/zh/category/censored"),
        ExtCategory("无码", "/zh/category/uncensored"),
        ExtCategory("中文字幕", "/zh/category/chinese-subtitle")
    ),
    useWebViewExtract = true,
    linkRegex = """supjav\.com/zh/(\d+)\.html""",
    detailPath = "/zh/{id}.html",
    searchPath = "/zh/?s={q}",
    pageStyle = "path_page"
)

val JAVCHU_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "javchu_com",
    titleMain = "Jav", titleAccent = "Chu", baseUrl = "https://javchu.com",
    categories = listOf(
        ExtCategory("全部", "/search"),
        ExtCategory("日本AV", "/search?genre=%E6%97%A5%E6%9C%ACAV"),
        ExtCategory("中文字幕", "/search?tags%5B%5D=%E4%B8%AD%E6%96%87%E5%AD%97%E5%B9%95"),
        ExtCategory("素人业余", "/search?genre=%E7%B4%A0%E4%BA%BA%E6%A5%AD%E9%A4%98"),
        ExtCategory("高清无码", "/search?genre=%E9%AB%98%E6%B8%85%E7%84%A1%E7%A2%BC"),
        ExtCategory("AI解码", "/search?genre=AI%E8%A7%A3%E7%A2%BC"),
        ExtCategory("国产AV", "/search?genre=%E5%9C%8B%E7%94%A2AV"),
        ExtCategory("国产素人", "/search?genre=%E5%9C%8B%E7%94%A2%E7%B4%A0%E4%BA%BA"),
        ExtCategory("最新上市", "/search?sort=%E6%9C%80%E6%96%B0%E4%B8%8A%E5%B8%82"),
        ExtCategory("FC2", "/search?query=FC2")
    ),
    useWebViewExtract = false,
    linkRegex = """javchu\.com/watch\?v=(\d+)""",
    detailPath = "/watch?v={id}",
    searchPath = "/search?query={q}",
    pageStyle = "query_page"
)

val COSER_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "coser_tv",
    titleMain = "Coser", titleAccent = ".TV", baseUrl = "https://coser.tv",
    categories = listOf(
        ExtCategory("全部作品", "/zh-hans/latest/"),
        ExtCategory("本周热门", "/zh-hans/trending/"),
        ExtCategory("最多观看", "/zh-hans/most-viewed/"),
        ExtCategory("原神", "/zh-hans/series/genshin-impact/"),
        ExtCategory("崩坏：星穹铁道", "/zh-hans/series/honkai-star-rail/"),
        ExtCategory("hololive", "/zh-hans/series/hololive/"),
        ExtCategory("鸣潮", "/zh-hans/series/wuthering-waves/"),
        ExtCategory("胜利女神：妮姬", "/zh-hans/series/goddess-of-victory-nikke/"),
        ExtCategory("蔚蓝档案", "/zh-hans/series/blue-archive/"),
        ExtCategory("绝区零", "/zh-hans/series/zenless-zone-zero/"),
        ExtCategory("Re:从零开始", "/zh-hans/series/rezero/"),
        ExtCategory("彩虹社", "/zh-hans/series/nijisanji/"),
        ExtCategory("王者荣耀", "/zh-hans/series/honor-of-kings/"),
        ExtCategory("命运-冠位指定", "/zh-hans/series/fategrand-order/"),
        ExtCategory("赛马娘", "/zh-hans/series/uma-musume/")
    ),
    useWebViewExtract = false,
    linkRegex = """/zh-hans/post/([a-z0-9\\-]+)/""",
    detailPath = "/zh-hans/post/{id}/",
    searchPath = "/zh-hans/search/?q={q}",
    pageStyle = "query_page"
)


val WUMAOBI_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "wumaobi_com",
    titleMain = "无毛", titleAccent = "逼", baseUrl = "https://wumaobi.com",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("推荐", "/recommend"),
        ExtCategory("FC2", "/series/FC2"),
        ExtCategory("流出", "/series/Leak"),
        ExtCategory("cos", "/search/cos"),
        ExtCategory("乱交", "/search/%E4%B9%B1%E4%BA%A4"),
        ExtCategory("巨乳", "/search/%E5%B7%A8%E4%B9%B3"),
        ExtCategory("爆乳", "/search/%E7%88%86%E4%B9%B3"),
        ExtCategory("美乳", "/search/%E7%BE%8E%E4%B9%B3"),
        ExtCategory("素人", "/search/%E7%B4%A0%E4%BA%BA"),
        ExtCategory("潮吹", "/search/%E6%BD%AE%E5%90%B9%E3%81%8D"),
        ExtCategory("3P", "/search/3P"),
        ExtCategory("骑乘位", "/search/%E9%A8%8E%E4%B9%97%E4%BD%8D"),
        ExtCategory("野外", "/search/%E9%87%8E%E5%A4%96"),
        ExtCategory("泳装", "/search/%E6%B0%B4%E7%9D%80"),
        ExtCategory("按摩", "/search/%E3%83%9E%E3%83%83%E3%82%B5%E3%83%BC%E3%82%B8"),
        ExtCategory("女仆", "/search/%E3%83%A1%E3%83%89"),
        ExtCategory("白人", "/search/%E7%99%BD%E4%BA%BA"),
        ExtCategory("图集", "/gallery"),
    ),
    useWebViewExtract = false,
    linkRegex = """wumaobi\.com/(\d+-\d+-\d+\.html)""",
    detailPath = "/{id}",
    searchPath = "/search/{q}",
    pageStyle = "wmb_page"
)

val COSPURI_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "cospuri_com",
    titleMain = "Cos", titleAccent = "Puri", baseUrl = "https://www.cospuri.com",
    categories = listOf(
        ExtCategory("全部", "/samples"),
        ExtCategory("最新更新", "/updates"),
        ExtCategory("Cosplay", "/samples?channel=cosplay"),
        ExtCategory("Sex", "/samples?tag=Sex"),
        ExtCategory("Latex", "/samples?tag=Latex"),
        ExtCategory("POV", "/samples?tag=POV"),
        ExtCategory("Cat Ears", "/samples?tag=Cat-Ears"),
        ExtCategory("Creampie", "/samples?tag=Creampie"),
        ExtCategory("Blowjob", "/samples?tag=Blowjob"),
        ExtCategory("Massage", "/samples?tag=Massage")
    ),
    useWebViewExtract = false,
    linkRegex = """/sample\?id=([a-z0-9]+)""",
    detailPath = "/sample?id={id}",
    searchPath = "/samples?tag={q}",
    pageStyle = "query_page"
)

val LEGSJAPAN_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "legsjapan_com",
    titleMain = "Legs", titleAccent = "Japan", baseUrl = "https://www.legsjapan.com",
    categories = listOf(ExtCategory("全部", "/en/girls")),
    useWebViewExtract = false,
    linkRegex = """/en/girl/([A-Za-z0-9\-]+)""",
    detailPath = "/en/girl/{id}",
    searchPath = "/?s={q}",
    pageStyle = "query_page",
    loginUrl = "https://www.legsjapan.com/en/login"
)

val JAVBUS_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "javbus_com",
    titleMain = "Jav", titleAccent = "Bus", baseUrl = "https://www.javbus.com",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("有码", "/"),
        ExtCategory("无码", "/uncensored"),
        ExtCategory("欧美", "/western")
    ),
    useWebViewExtract = true,
    linkRegex = """javbus\.com/([A-Za-z0-9\-]{3,})""",
    detailPath = "/{id}",
    searchPath = "/search/{q}",
    pageStyle = "javbus_page"
)

val KISSJAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "kissjav_li",
    titleMain = "Kiss", titleAccent = "JAV", baseUrl = "https://kissjav.li",
    categories = listOf(
        ExtCategory("全部", "/latest-updates/"),
        ExtCategory("Videos", "/latest-updates/"),
        ExtCategory("KVIP", "/categories/vip/"),
        ExtCategory("JVIP", "/categories/jvip/"),
        ExtCategory("HOT", "/most-popular/"),
        ExtCategory("Korean", "/categories/korean-porn/"),
        ExtCategory("Korean BJ", "/categories/korean-bj/"),
        ExtCategory("JAV", "/categories/jav/"),
        ExtCategory("FC2PPV", "/categories/fc2ppv/"),
        ExtCategory("MyFans", "/categories/myfans/"),
        ExtCategory("Voyeur", "/categories/voyeur-jp/"),
    ),
    useWebViewExtract = false,
    // 详情必须带 slug：/video/{id}/{slug}/，只带 id 返回 404
    linkRegex = """/video/(\d+/[^/"]+)""",
    detailPath = "/video/{id}/",
    searchPath = "/search/?q={q}",
    pageStyle = "kvs_page"
)


val KANAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "kanav_ad",
    titleMain = "Kan", titleAccent = "AV", baseUrl = "https://kanav.ad",
    categories = listOf(
        ExtCategory("全部", "/index.php/vod/type/id/4.html"),
        ExtCategory("中文字幕", "/index.php/vod/type/id/1.html"),
        ExtCategory("自拍泄密", "/index.php/vod/type/id/30.html"),
        ExtCategory("探花约炮", "/index.php/vod/type/id/31.html"),
        ExtCategory("主播录制", "/index.php/vod/type/id/32.html"),
        ExtCategory("里番", "/index.php/vod/type/id/25.html"),
        ExtCategory("泡面番", "/index.php/vod/type/id/26.html"),
        ExtCategory("3D动画", "/index.php/vod/type/id/28.html"),
        ExtCategory("同人作品", "/index.php/vod/type/id/29.html"),
        ExtCategory("热门", "/index.php/label/hot.html")
    ),
    useWebViewExtract = false,
    linkRegex = """/index\.php/vod/play/id/(\d+)/""",
    detailPath = "/index.php/vod/play/id/{id}/sid/1/nid/1.html",
    searchPath = "/index.php/vod/search/wd/{q}.html",
    pageStyle = "kanav_page"
)


val PORNBEST_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "pornbest_org",
    titleMain = "Porn", titleAccent = "Best", baseUrl = "https://www.pornbest.org", mirrors = listOf("https://pornbest.org"),
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("热播", "/?sort=hits"),
        ExtCategory("日本无码", "/c/23"),
        ExtCategory("中文字幕", "/c/9"),
        ExtCategory("欧美精品", "/c/25"),
        ExtCategory("日韩无码", "/c/82"),
        ExtCategory("AV明星", "/c/78"),
        ExtCategory("无码专区", "/c/113"),
        ExtCategory("动漫精品", "/c/87"),
        ExtCategory("亚洲情色", "/c/134"),
        ExtCategory("巨乳美乳", "/c/64"),
        ExtCategory("SWAG", "/c/100"),
        ExtCategory("AV解说", "/c/32")
    ),
    useWebViewExtract = false,
    linkRegex = """pornbest\.org/(\d{4,})""",
    detailPath = "/{id}",
    searchPath = "/?q={q}",
    pageStyle = "query_page",
    detailWebView = true
)

val HPJAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "hpjav_com",
    titleMain = "HP", titleAccent = "JAV", baseUrl = "https://hpjav.com",
    categories = listOf(
        ExtCategory("全部", "/index.php?sort=latest"),
        ExtCategory("热门", "/popular.php"),
        ExtCategory("剧集", "/episodes.php"),
        ExtCategory("JVIP", "/category.php?slug=jvip"),
        ExtCategory("Voyeur JP", "/category.php?slug=voyeur-jp")
    ),
    useWebViewExtract = false,
    linkRegex = """video\.php\?slug=([a-z0-9\-]+)""",
    detailPath = "/video.php?slug={id}",
    searchPath = "/?s={q}",
    pageStyle = "query_page",
    detailWebView = true
)

val JAV777_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "jav777_xyz",
    titleMain = "JAV", titleAccent = "777", baseUrl = "https://www.jav777.xyz", mirrors = listOf("https://jav777.xyz"),
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("字幕あり", "/category/%e5%ad%97%e5%b9%95%e3%81%82%e3%82%8a")
    ),
    useWebViewExtract = false,
    // 详情为 /{slug}.html（旧正则要求尾斜杠导致 0 条）
    linkRegex = """jav777\.xyz/([^/"]+\.html)""",
    detailPath = "/{id}",
    searchPath = "/?s={q}",
    pageStyle = "path_page"
)

val HELLOAVGIRLS_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.HELLOAV, siteId = "helloavgirls_com",
    titleMain = "HelloAV", titleAccent = "Girls", baseUrl = "https://helloavgirls.com", mirrors = listOf("https://www.helloavgirls.com"),
    // 原站标签分组（有/无码、胸部、字幕、性爱标签、女优名）；API /api/label 实测
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("有码", "/label/8"),
        ExtCategory("无码", "/label/9"),
        ExtCategory("中文字幕", "/label/17"),
        ExtCategory("E罩杯", "/label/15"),
        ExtCategory("SM", "/label/14"),
        ExtCategory("大橋未久", "/label/5"),
        ExtCategory("上原亞衣", "/label/6"),
        ExtCategory("明日花", "/label/7"),
        ExtCategory("北川瞳", "/label/18")
    ),
    useWebViewExtract = false,
    linkRegex = "",
    detailPath = "/av/{id}",
    searchPath = "",
    pageStyle = "query_page"
)

val PORNA91_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "91porna_com",
    titleMain = "91", titleAccent = "Porna", baseUrl = "https://91porna.com",
    categories = listOf(
        ExtCategory("全部", "/comic/index/video?category=new_update"),
        ExtCategory("热门排行榜", "/comic/index/video?category=now_month_hot"),
        ExtCategory("国产原创", "/comic/index/video?category=original"),
        ExtCategory("多P群交", "/comic/av/relvideo?model=1&type=theme&order=week"),
        ExtCategory("无码解放", "/comic/av/relvideo?model=12&type=theme&order=week"),
        ExtCategory("中文字幕", "/comic/av/relvideo?model=5&type=theme&order=week"),
        ExtCategory("SM调教", "/comic/av/relvideo?model=7&type=theme&order=week"),
        ExtCategory("熟女", "/comic/index/search?keyword=%E7%86%9F%E5%A5%B3"),
        ExtCategory("成人动漫", "/comic/index/search?keyword=%E5%8A%A8%E6%BC%AB"),
        ExtCategory("内射中出", "/comic/index/search?keyword=%E5%86%85%E5%B0%84"),
        ExtCategory("会所按摩", "/comic/index/search?keyword=%E6%8C%89%E6%91%A9"),
        ExtCategory("91探花", "/comic/index/search?keyword=%E6%8E%A2%E8%8A%B1"),
        ExtCategory("三级片", "/comic/index/search?keyword=%E4%B8%89%E7%BA%A7%E7%89%87"),
        ExtCategory("巨乳", "/comic/index/search?keyword=%E5%B7%A8%E4%B9%B3")
    ),
    useWebViewExtract = false,
    linkRegex = """/comic/index/(?:av)?detail\?video_key=([A-Za-z0-9]+)""",
    detailPath = "/comic/index/detail?video_key={id}",
    searchPath = "/comic/index/search?keyword={q}",
    pageStyle = "query_page"
)

val DFJAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "dfjav_com",
    titleMain = "飞机", titleAccent = "AV", baseUrl = "https://dfjav.com",
    categories = listOf(ExtCategory("全部", "/"), ExtCategory("日韩影片", "/category/%e6%97%a5%e9%9f%93%e5%bd%b1%e7%89%87/"), ExtCategory("本土自拍", "/category/%e6%9c%ac%e5%9c%9f%e8%87%aa%e6%8b%8d/"), ExtCategory("卡通漫画", "/category/%e5%8d%a1%e9%80%9a%e6%bc%ab%e7%95%ab/"), ExtCategory("中文字幕", "/tag/%e4%b8%ad%e6%96%87%e5%ad%97%e5%b9%95/"), ExtCategory("无码", "/tag/%e7%84%a1%e7%a2%bc/")),
    useWebViewExtract = false,
    linkRegex = """dfjav\.com/((?:%[0-9a-f]{2}|[a-z0-9\-]){8,})/""",
    detailPath = "/{id}/",
    searchPath = "/?s={q}",
    pageStyle = "path_page"
)

val SOMEAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "someav_com",
    titleMain = "Some", titleAccent = "AV", baseUrl = "https://someav.com",
    categories = listOf(
        ExtCategory("全部", "/cn?list=1"),
        ExtCategory("国产AV", "/cn/guochan"),
        ExtCategory("日本AV", "/cn/riben"),
        ExtCategory("欧美", "/cn/oumei"),
        ExtCategory("动漫", "/cn/dongman"),
        ExtCategory("无码", "/cn/wuma"),
        ExtCategory("素人", "/cn/suren"),
        ExtCategory("国产探花", "/cn/guochantanhua"),
        ExtCategory("国产主播", "/cn/guochanzhubo"),
        ExtCategory("吃瓜黑料", "/cn/chiguaheiliao"),
        ExtCategory("国产自拍", "/cn/guochanzipai"),
        ExtCategory("国产网红", "/cn/guochanwanghong"),
        ExtCategory("国产户外", "/cn/guochanhuwai"),
        ExtCategory("NTR绿帽", "/cn/ntr"),
        ExtCategory("SM虐待", "/cn/sm"),
        ExtCategory("麻豆传媒", "/cn/madouchuanmei"),
        ExtCategory("糖心传媒", "/cn/tangxinchuanmei"),
        ExtCategory("蜜桃传媒", "/cn/mitaochuanmei"),
        ExtCategory("91传媒", "/cn/91chuanmei"),
        ExtCategory("巨乳美乳", "/cn/jurumeiru"),
        ExtCategory("人妻熟女", "/cn/renqishunv"),
        ExtCategory("日本精品", "/cn/ribenjingpin"),
        ExtCategory("日本有码", "/cn/ribenyouma"),
        ExtCategory("中文字幕", "/cn/zhongwenzimu"),
        ExtCategory("高清无码", "/cn/gaoqingwuma"),
        ExtCategory("里番中字", "/cn/lifanzhongzi"),
        ExtCategory("3D动漫", "/cn/3Ddongman"),
        ExtCategory("FC2", "/cn/FC2"),
        ExtCategory("HEYZO", "/cn/HEYZO"),
        ExtCategory("东京热", "/cn/tokyohot"),
        ExtCategory("一本道", "/cn/1pondo"),
        ExtCategory("无码流出", "/cn/uncensored-leak")
    ),
    useWebViewExtract = false,
    linkRegex = """/cn/video/(\d+)""",
    detailPath = "/cn/video/{id}",
    searchPath = "/cn?q={q}",
    pageStyle = "query_page"
)

val PORN87_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "porn87_tv",
    titleMain = "Porn", titleAccent = "87", baseUrl = "https://porn87.tv",
    categories = listOf(
        ExtCategory("全部", "/main/tag?lineup=create_time"),
        ExtCategory("中港台", "/main/tag?name=%E4%B8%AD%E6%B8%AF%E5%8F%B0"),
        ExtCategory("高清日本AV", "/main/tag?name=%E9%AB%98%E6%B8%85%E6%97%A5%E6%9C%ACAV"),
        ExtCategory("教師", "/main/tag?name=%E6%95%99%E5%B8%AB"),
        ExtCategory("人妻", "/main/tag?name=%E4%BA%BA%E5%A6%BB"),
        ExtCategory("做愛", "/main/tag?name=%E5%81%9A%E6%84%9B"),
        ExtCategory("口交", "/main/tag?name=%E5%8F%A3%E4%BA%A4"),
        ExtCategory("肛交", "/main/tag?name=%E8%82%9B%E4%BA%A4"),
        ExtCategory("足交", "/main/tag?name=%E8%B6%B3%E4%BA%A4"),
        ExtCategory("中出", "/main/tag?name=%E4%B8%AD%E5%87%BA"),
        ExtCategory("多P", "/main/tag?name=%E5%A4%9AP"),
        ExtCategory("白虎", "/main/tag?name=%E7%99%BD%E8%99%8E"),
        ExtCategory("名人明星", "/main/tag?name=%E5%90%8D%E4%BA%BA%E6%98%8E%E6%98%9F"),
        ExtCategory("辦公室", "/main/tag?name=%E8%BE%A6%E5%85%AC%E5%AE%A4"),
        ExtCategory("制服", "/main/tag?name=%E5%88%B6%E6%9C%8D"),
        ExtCategory("絲襪", "/main/tag?name=%E7%B5%B2%E8%A5%AA"),
        ExtCategory("素人", "/main/tag?name=%E7%B4%A0%E4%BA%BA"),
        ExtCategory("潮吹", "/main/tag?name=%E6%BD%AE%E5%90%B9"),
        ExtCategory("自慰", "/main/tag?name=%E8%87%AA%E6%85%B0"),
        ExtCategory("巨乳", "/main/tag?name=%E5%B7%A8%E4%B9%B3"),
        ExtCategory("顏射口爆", "/main/tag?name=%E9%A1%8F%E5%B0%84%E5%8F%A3%E7%88%86"),
        ExtCategory("新馬泰", "/main/tag?name=%E6%96%B0%E9%A6%AC%E6%B3%B0"),
        ExtCategory("日韓", "/main/tag?name=%E6%97%A5%E9%9F%93"),
        ExtCategory("歐美", "/main/tag?name=%E6%AD%90%E7%BE%8E"),
        ExtCategory("女優無碼片流出", "/main/tag?name=%E5%A5%B3%E5%84%AA%E7%84%A1%E7%A2%BC%E7%89%87%E6%B5%81%E5%87%BA"),
        ExtCategory("無碼JAV", "/main/tag?name=%E7%84%A1%E7%A2%BCJAV"),
        ExtCategory("戶外室外", "/main/tag?name=%E6%88%B6%E5%A4%96%E5%AE%A4%E5%A4%96"),
        ExtCategory("美尻", "/main/tag?name=%E7%BE%8E%E5%B0%BB"),
        ExtCategory("美腿", "/main/tag?name=%E7%BE%8E%E8%85%BF"),
        ExtCategory("乳交", "/main/tag?name=%E4%B9%B3%E4%BA%A4"),
        ExtCategory("可愛", "/main/tag?name=%E5%8F%AF%E6%84%9B")
    ),
    useWebViewExtract = false,
    linkRegex = """/main/html\?id=(\d+)""",
    detailPath = "/main/html?id={id}",
    searchPath = "/main/search?name={q}",
    pageStyle = "query_page"
)

val PLAYAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "playav_tv",
    titleMain = "Play", titleAccent = "AV", baseUrl = "https://playav.tv",
    categories = listOf(
        ExtCategory("全部", "/label/new/"),
        ExtCategory("欧美", "/t/23/"),
        ExtCategory("日本有码", "/t/21/"),
        ExtCategory("日本无码", "/t/22/"),
        ExtCategory("国产", "/t/20/"),
        ExtCategory("动漫", "/t/24/"),
        ExtCategory("热门视频", "/label/rank/by/hits_week/"),
        ExtCategory("最新", "/label/new/")
    ),
    useWebViewExtract = false,
    linkRegex = """/v/(\d+)/""",
    detailPath = "/v/{id}/sid/1/nid/1/",
    searchPath = "/s/wd/{q}/",
    pageStyle = "path_page"
)

val VJ69_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "69vj_com",
    titleMain = "69", titleAccent = "VJ", baseUrl = "https://69vj.com",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("凌辱调教", "/bdsm"),
        ExtCategory("AV女优", "/topic/av%E5%A5%B3%E5%84%AA"),
        ExtCategory("VR", "/topic/vr"),
        ExtCategory("日本", "/topic/%E6%97%A5%E6%9C%AC"),
        ExtCategory("无码JAV", "/topic/%E7%84%A1%E7%A2%BCjav"),
        ExtCategory("调教", "/topic/%E8%AA%BF%E6%95%99"),
        ExtCategory("按摩", "/topic/%E6%8C%89%E6%91%A9")
    ),
    useWebViewExtract = false,
    linkRegex = """/video/(\d+-[^/]+\.html)""",
    detailPath = "/video/{id}",
    searchPath = "/topic/{q}",
    pageStyle = "path_page"
)

val AIRAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "airav_io",
    titleMain = "Air", titleAccent = "AV", baseUrl = "https://airav.io",
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = true,
    linkRegex = """airav\.io/([a-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/search/{q}",
    pageStyle = "query_page"
)

val XMOREX_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "xmorex_com",
    titleMain = "X", titleAccent = "MoreX", baseUrl = "https://cn.xmorex.com", mirrors = listOf("https://xmorex.com"),
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = true,
    linkRegex = """xmorex\.com/video/([a-f0-9]{8,})""",
    detailPath = "/video/{id}",
    searchPath = "/search/{q}",
    pageStyle = "query_page"
)

val JAVRATE_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "javrate_com",
    titleMain = "Jav", titleAccent = "Rate", baseUrl = "https://www.javrate.com", mirrors = listOf("https://javrate.com"),
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = true,
    linkRegex = """javrate\.com/movie/detail/([a-f0-9\-]{8,})\.html""",
    detailPath = "/movie/detail/{id}.html",
    searchPath = "/?s={q}",
    pageStyle = "query_page"
)


/**
 * 无限臀山（wxts，苹果CMS，实测 2026-12-17）：页面为 document.write(atob(...))
 * 混淆，但直连可达且混淆只是 atob+decodeURIComponent 包装（fetchHtml 内解码），
 * 列表/分类/搜索/写真直连解析（原 WebView 提取要等 window load 才 document.write，
 * 且通用 JS 全锚点爬祖先，卡验证数十秒）；播放页直连返回「非法请求」，
 * 详情仍走隐藏 WebView 提取官网播放源/写真图集。
 * 分类按官网分区（国产/日本/传媒/特色/海外/写真）；偷拍、学生/少女、
 * AI 换脸、强奸类分类不做入口。视频源为官网播放页（vod/play）提取。
 */
val WUXIANTS_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "wuxiants_com",
    titleMain = "无限", titleAccent = "臀山", baseUrl = "https://wxts.wuxiants564.com",
    categories = listOf(
        // 全部=全站视频列表（type/id/1，实测 636525 条/26522 页；首页无分页）
        ExtCategory("全部", "/index.php/vod/type/id/1.html"),
        // 国产区
        ExtCategory("国产·国产精品", "/index.php/vod/type/id/3.html"),
        ExtCategory("国产·主播大秀", "/index.php/vod/type/id/5.html"),
        ExtCategory("国产·热门头条", "/index.php/vod/type/id/7.html"),
        ExtCategory("国产·抖音视频", "/index.php/vod/type/id/8.html"),
        ExtCategory("国产·探花系列", "/index.php/vod/type/id/12.html"),
        ExtCategory("国产·Cosplay", "/index.php/vod/type/id/14.html"),
        // 日本区
        ExtCategory("日本·亚洲无码", "/index.php/vod/type/id/20.html"),
        ExtCategory("日本·中文字幕", "/index.php/vod/type/id/21.html"),
        ExtCategory("日本·亚洲有码", "/index.php/vod/type/id/23.html"),
        ExtCategory("日本·东京热", "/index.php/vod/type/id/29.html"),
        ExtCategory("日本·一本道", "/index.php/vod/type/id/30.html"),
        ExtCategory("日本·女优明星", "/index.php/vod/type/id/18.html"),
        // 传媒区
        ExtCategory("传媒·国产传媒", "/index.php/vod/type/id/32.html"),
        ExtCategory("传媒·麻豆传媒", "/index.php/vod/type/id/33.html"),
        ExtCategory("传媒·杏吧传媒", "/index.php/vod/type/id/34.html"),
        ExtCategory("传媒·天美传媒", "/index.php/vod/type/id/36.html"),
        ExtCategory("传媒·性视界", "/index.php/vod/type/id/38.html"),
        ExtCategory("传媒·果冻传媒", "/index.php/vod/type/id/40.html"),
        ExtCategory("传媒·星空无限", "/index.php/vod/type/id/41.html"),
        ExtCategory("传媒·蜜桃传媒", "/index.php/vod/type/id/44.html"),
        ExtCategory("传媒·皇家华人", "/index.php/vod/type/id/46.html"),
        ExtCategory("传媒·JVID", "/index.php/vod/type/id/47.html"),
        ExtCategory("传媒·SWAG", "/index.php/vod/type/id/48.html"),
        ExtCategory("传媒·91传媒", "/index.php/vod/type/id/50.html"),
        ExtCategory("传媒·糖心传媒", "/index.php/vod/type/id/52.html"),
        // 特色区
        ExtCategory("特色·熟女人妻", "/index.php/vod/type/id/22.html"),
        ExtCategory("特色·巨乳美乳", "/index.php/vod/type/id/25.html"),
        ExtCategory("特色·制服丝袜", "/index.php/vod/type/id/26.html"),
        ExtCategory("特色·卡通动漫", "/index.php/vod/type/id/28.html"),
        ExtCategory("特色·VR视角", "/index.php/vod/type/id/60.html"),
        ExtCategory("特色·野外激情", "/index.php/vod/type/id/62.html"),
        // 海外区
        ExtCategory("海外·欧美精品", "/index.php/vod/type/id/65.html"),
        ExtCategory("海外·韩国主播", "/index.php/vod/type/id/66.html"),
        ExtCategory("海外·极品媚黑", "/index.php/vod/type/id/67.html"),
        // 写真区（art 图片分类，偷拍类排除）
        ExtCategory("写真·唯美写真", "/index.php/art/type/id/75.html"),
        ExtCategory("写真·露出激情", "/index.php/art/type/id/77.html"),
        ExtCategory("写真·丝袜美腿", "/index.php/art/type/id/79.html"),
        ExtCategory("写真·欧美风情", "/index.php/art/type/id/81.html")
    ),
    useWebViewExtract = false,
    linkRegex = """/index\.php/((?:vod/play/id/\d+/sid/\d+/nid/\d+)|(?:vod/detail/id/\d+)|(?:art/detail/id/\d+))""",
    detailPath = "/index.php/{id}.html",
    searchPath = "/index.php/vod/search/wd/{q}.html",
    pageStyle = "kanav_page",
    detailWebView = true
)

/**
 * Jasna-LTX 资源库（实测 2026-12-17）：全量约 9197 条，官网分页器每页 60 条共约 154 页
 * （分页为页面内状态、?page= 被忽略，驱动官网分页器跳页），
 * 列表 /movie/{番号}，分类 /?genre=cX=N（官网题材代码），女优 /?actor=，
 * 详情含封面+预览截图+资源链接；列表 API 直连被 CF 403，走 WebView 提取，
 * 无在线流时详情弹窗预览截图+跨源自动播放。备用地址：旧站
 * ltx.libray.workers.dev 已迁移只剩提示页、www 子域不解析，无真实镜像，
 * 不编造；站内提供自定义备用地址入口（持久化，用户填新镜像即可切换）。
 */
val LTXLIB_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "ltxlib_dpdns",
    titleMain = "Jasna-", titleAccent = "LTX", baseUrl = "https://ltxlib.dpdns.org",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("中出", "/?genre=c5%3D18"),
        ExtCategory("巨乳", "/?genre=c4%3D17"),
        ExtCategory("熟女", "/?genre=c4%3D15"),
        ExtCategory("素人", "/?genre=c7%3D330"),
        ExtCategory("制服", "/?genre=c3%3D58"),
        ExtCategory("OL", "/?genre=c3%3D114"),
        ExtCategory("潮吹", "/?genre=c5%3D68"),
        ExtCategory("口交", "/?genre=c5%3D72"),
        ExtCategory("肛交", "/?genre=c5%3D74"),
        ExtCategory("乱交", "/?genre=c5%3D110"),
        ExtCategory("女优·JULIA", "/?actor=JULIA"),
        ExtCategory("片单广场", "/playlist")
    ),
    useWebViewExtract = true,
    linkRegex = """/movie/([A-Za-z0-9\-]+)""",
    detailPath = "/movie/{id}",
    searchPath = "/?q={q}",
    pageStyle = "query_page"
)

private val ALL_EXT_CONFIGS = listOf(
    JAVDB_CONFIG, APLOVESOON_CONFIG, HOHOJ_CONFIG, MJV_CONFIG, JABLE_CONFIG,
    JAVGURU_CONFIG, JAVDOCK_CONFIG, JAVMOST_CONFIG, COSPLAYTELE_CONFIG,
    ROUVOD_CONFIG, SUPJAV_CONFIG, JAVCHU_CONFIG, COSER_CONFIG, WUMAOBI_CONFIG,
    COSPURI_CONFIG, LEGSJAPAN_CONFIG, JAVBUS_CONFIG, KISSJAV_CONFIG,
    KANAV_CONFIG, PORNBEST_CONFIG, HPJAV_CONFIG, JAV777_CONFIG,
    HELLOAVGIRLS_CONFIG, PORNA91_CONFIG, DFJAV_CONFIG, SOMEAV_CONFIG,
    PORN87_CONFIG, PLAYAV_CONFIG, VJ69_CONFIG, AIRAV_CONFIG, XMOREX_CONFIG,
    JAVRATE_CONFIG, WUXIANTS_CONFIG, LTXLIB_CONFIG
)

/** 收藏出处：按收藏 ID 的站点前缀还原站名（无前缀为 123AV 主站）。 */
fun favoriteSourceName(videoId: String): String {
    val prefix = videoId.substringBefore(":", "")
    if (prefix.isBlank() || prefix == videoId) return "123AV"
    if (prefix == "missav_ws") return "MissAV"
    return ALL_EXT_CONFIGS.firstOrNull { it.siteId == prefix }
        ?.let { it.titleMain + it.titleAccent } ?: prefix
}

/** 收藏条目重新解析出的播放信息（收藏只存 ID/标题/封面，流地址现取现播）。 */
data class FavoritePlayback(
    val stream: String,
    val referer: String,
    val details: VideoDetails? = null
)

/**
 * 收藏视频点按播放：按收藏 ID 的站点前缀回对应站点详情重新解析播放流。
 * 旧逻辑播放页见带冒号 ID 直接判失败（「请从对应站点页面打开」），
 * 外站/MissAV 收藏点进去必然播放失败（真机反馈，HoHoJ 收藏实锤）。
 * 直连站走详情解析，多源依次解析 embed，WebView 站走隐藏 WebView 提取，
 * 本站无流再跨源找同番号，最后才返回 null。
 */
suspend fun resolveFavoritePlayback(context: Context, video: Video): FavoritePlayback? {
    if (video.id.startsWith("missav_ws:")) return resolveMissAvFavorite(context, video)
    val prefix = video.id.substringBefore(":", "")
    val config = ALL_EXT_CONFIGS.firstOrNull { it.siteId == prefix } ?: return null
    val rawId = video.id.removePrefix("${config.siteId}:")
    if (rawId.isBlank()) return null
    val detailUrl = when (config.kind) {
        ExtSiteKind.APLOVESOON -> "${config.baseUrl}/videos/$rawId/"
        ExtSiteKind.HOHOJ -> "${config.baseUrl}/video?id=$rawId"
        ExtSiteKind.HELLOAV -> "${config.baseUrl}/av/$rawId"
        ExtSiteKind.JAVDB -> "${config.baseUrl}/v/$rawId"
        else -> extDetailUrl(config, rawId)
    }
    val detail: ExtDetail? = when {
        config.kind == ExtSiteKind.APLOVESOON -> withContext(Dispatchers.IO) {
            fetchHtml(detailUrl)?.let { parseAplovesoonDetail(it, video) }
        }
        config.kind == ExtSiteKind.HOHOJ -> withContext(Dispatchers.IO) {
            fetchHtml(detailUrl)?.let { parseHohojDetail(it, video, config.baseUrl) }
        }
        config.kind == ExtSiteKind.HELLOAV -> withContext(Dispatchers.IO) {
            fetchHtml("${config.baseUrl}/api/content/$rawId")?.let { json ->
                runCatching {
                    val o = JSONObject(json)
                    val base = o.optString("base_link")
                    val opts = runCatching {
                        JSONArray(o.optString("video_options"))
                    }.getOrNull()
                    val opt = opts?.optString(0)?.replace("\\/", "/")
                    // 官网拼法 base_link + id + video_options[0]（漏 id 黑屏）
                    val stream = if (base.isNotBlank() && !opt.isNullOrBlank()) {
                        base + rawId + opt
                    } else null
                    ExtDetail(
                        title = o.optString("title").ifBlank { video.title },
                        cover = o.optString("cover").takeIf { it.isNotBlank() }
                            ?: video.thumbnailUrl,
                        stream = stream, details = null,
                        infoText = o.optString("text")
                    )
                }.getOrNull()
            }
        }
        config.siteId == "wuxiants_com" &&
            (rawId.startsWith("vod/play/") || rawId.startsWith("vod/detail/")) -> {
            val playerUrl = config.baseUrl + "/index.php/" +
                rawId.replace("vod/play/", "vod/player/")
                    .replace(Regex("vod/detail/id/(\\d+)"), "vod/player/id/$1/sid/1/nid/1") +
                ".html"
            withContext(Dispatchers.IO) {
                fetchHtml(playerUrl, referer = config.baseUrl + "/")
                    ?.let { parseWuxiantsPlayer(it, video) }
            }?.also { return@also }?.let {
                if (!it.stream.isNullOrBlank()) {
                    return FavoritePlayback(it.stream, playerUrl, it.details)
                }
                it
            }
        }
        config.kind == ExtSiteKind.GENERIC_DIRECT && !config.detailWebView ->
            withContext(Dispatchers.IO) {
                fetchHtml(detailUrl)?.let { parseGenericDetail(it, video, config, detailUrl) }
            }
        else -> resolveFavoriteViaWebView(context, config, detailUrl, video)
    }
    if (detail != null) {
        if (!detail.stream.isNullOrBlank() && !isPreviewOrAdStream(detail.stream)) {
            return FavoritePlayback(detail.stream, detailUrl, detail.details)
        }
        for (source in detail.sources) {
            val found = withContext(Dispatchers.IO) {
                resolveEmbedStream(source.embedUrl, detailUrl)
            }
            if (found != null) {
                return FavoritePlayback(found.first, found.second, detail.details)
            }
        }
    }
    // 本站无流：跨源找同番号（与站点页无流自动跨源一致）
    val code = extractCode(detail?.title ?: video.title) ?: extractCode(video.title)
    if (code != null) {
        val found = withContext(Dispatchers.IO) { crossSourceStream(code, config.siteId) }
        if (found != null) {
            return FavoritePlayback(found.second, found.third, detail?.details)
        }
    }
    return null
}

/** WebView 站收藏：离屏 WebView 加载详情页提取流/播放源（共享站点 Cookie）。 */
private suspend fun resolveFavoriteViaWebView(
    context: Context,
    config: ExtSiteConfig,
    detailUrl: String,
    video: Video
): ExtDetail? = withContext(Dispatchers.Main) {
    val wv = WebView(context)
    try {
        configureExtWebView(wv)
        wv.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(360, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(640, android.view.View.MeasureSpec.EXACTLY)
        )
        wv.layout(0, 0, 360, 640)
        wv.loadUrl(detailUrl)
        val deadline = System.currentTimeMillis() + 25_000
        var best: ExtDetail? = null
        while (System.currentTimeMillis() < deadline) {
            delay(600)
            val json = unwrapJsJsonExt(wv.evalJsExt(JAVDB_DETAIL_JS)) ?: continue
            val title = json.optString("title")
            if (title.isBlank() || title.contains("moment", ignoreCase = true)) continue
            val streams = json.optJSONArray("streams")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it) }
                    .filter { it.startsWith("http") && !isPreviewOrAdStream(it) }
            } ?: emptyList()
            val sources = json.optJSONArray("sources")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val name = o.optString("name")
                    val embed = o.optString("embed")
                    if (name.isBlank() || !embed.startsWith("http")) null
                    else StreamSource(name, embed)
                }
            } ?: emptyList()
            val stream = streams.firstOrNull { it.contains(".m3u8") } ?: streams.firstOrNull()
            best = ExtDetail(
                title = cleanExtTitle(title.ifBlank { video.title }),
                cover = json.optString("cover").takeIf { it.isNotBlank() }
                    ?: video.thumbnailUrl,
                stream = stream,
                details = VideoDetails(
                    code = "", releaseDate = json.optString("releaseDate"),
                    duration = "", performer = "", maker = "", genres = emptyList()
                ),
                sources = sources
            )
            if (!stream.isNullOrBlank() || sources.isNotEmpty()) break
        }
        runCatching { CookieManager.getInstance().flush() }
        best
    } catch (e: Exception) {
        null
    } finally {
        runCatching { wv.stopLoading() }
        runCatching { wv.destroy() }
    }
}

private const val EXT_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

private fun extListUrl(config: ExtSiteConfig, category: ExtCategory, keyword: String?, page: Int): String {
    val enc = keyword?.let { URLEncoder.encode(it, "UTF-8") }
    val url = when (config.kind) {
        ExtSiteKind.APLOVESOON -> {
            val base = if (enc != null) "${config.baseUrl}/search/?q=$enc"
            else config.baseUrl + category.path
            if (page > 1) base + (if (base.contains("?")) "&" else "?") + "page=$page" else base
        }
        ExtSiteKind.HOHOJ -> {
            val base = if (enc != null) "${config.baseUrl}/search?text=$enc"
            else config.baseUrl + category.path
            if (page > 1) base + (if (base.contains("?")) "&" else "?") + "p=$page" else base
        }
        ExtSiteKind.JAVDB -> {
            val base = if (enc != null) "${config.baseUrl}/search?q=$enc&f=all"
            else config.baseUrl + category.path
            if (page > 1) base + (if (base.contains("?")) "&" else "?") + "page=$page" else base
        }
        ExtSiteKind.HELLOAV -> {
            val label = category.path.removePrefix("/label/").takeIf { it != category.path }
            val params = mutableListOf(
                "limit=30", "offset=${30 * (page - 1)}",
                "sort_by=id", "order_by=desc", "with_images=true"
            )
            if (label != null) params.add("labels=$label")
            if (enc != null) params.add("word=$enc")
            "${config.baseUrl}/api/content?" + params.joinToString("&")
        }
        ExtSiteKind.GENERIC_DIRECT, ExtSiteKind.GENERIC_WEB -> {
            val base = if (enc != null) {
                config.baseUrl + config.searchPath.replace("{q}", enc)
            } else config.baseUrl + category.path
            if (page <= 1) base else when (config.pageStyle) {
                // MJV：/zh/{cat}_list/all/1.html、/zh/fc_search/all/{q}/1.html
                "mjv_list" -> base.replace(Regex("""/\d+\.html$"""), "/$page.html")
                // 无毛逼：{path}/page-{n}.html（?page= 无效）
                "wmb_page" -> base.trimEnd('/') + "/page-$page.html"
                // JavBus：{path}/page/{n}
                "javbus_page" -> base.trimEnd('/') + "/page/$page"
                // KanAV 苹果CMS：/index.php/vod/type/id/1.html -> .../id/1/page/2.html
                "kanav_page" -> base.replace(Regex("""\.html$"""), "/page/$page.html")
                // WP 搜索 /?s={q} 分页为 /page/N/?s={q}，不能拼在 query 后
                "path_page" -> if (base.contains("?")) {
                    val root = base.substringBefore("?").trimEnd('/')
                    val query = base.substringAfter("?")
                    "$root/page/$page/?$query"
                } else base.trimEnd('/') + "/page/$page/"
                // KissJAV KVS：/latest-updates/2/
                "kvs_page" -> base.trimEnd('/') + "/$page/"
                // Porn87 分页 0 起：page=1 是第 2 页
                "zero_page" -> base + (if (base.contains("?")) "&" else "?") + "page=${page - 1}"
                "query_p" -> base + (if (base.contains("?")) "&" else "?") + "p=$page"
                else -> base + (if (base.contains("?")) "&" else "?") + "page=$page"
            }
        }
    }
    return applyMirror(config, encodeNonAscii(url))
}

/** 中文路径百分号编码（放松 /a片/search/台湾 等，WebView 直载中文易失败）。 */
private fun encodeNonAscii(url: String): String {
    val sb = StringBuilder()
    for (c in url) {
        if (c.code < 128) sb.append(c)
        else for (b in c.toString().toByteArray(Charsets.UTF_8)) {
            sb.append('%').append("%02X".format(b.toInt() and 0xFF))
        }
    }
    return sb.toString()
}

private fun extDetailUrl(config: ExtSiteConfig, rawId: String): String =
    applyMirror(config, encodeNonAscii(config.baseUrl + config.detailPath.replace("{id}", rawId)))

/** 手动选择的镜像域名（siteId -> baseUrl），列表/详情 URL 生成时替换主域名。 */
object MirrorOverride {
    val map = mutableMapOf<String, String>()
}

private fun applyMirror(config: ExtSiteConfig, url: String): String {
    val mirror = MirrorOverride.map[config.siteId] ?: return url
    return if (url.startsWith(config.baseUrl)) mirror + url.removePrefix(config.baseUrl) else url
}

private fun fetchHtmlRaw(url: String, referer: String? = null): String? = try {
    val builder = Request.Builder().url(url).header("User-Agent", EXT_UA)
        // MJV 无中文 Accept-Language 时服务端不下发 mvarr 播放源数据（实测）
        .header("Accept-Language", "zh-CN,zh;q=0.9")
    if (referer != null) builder.header("Referer", referer)
    // MJV 详情页无此 cookie 只返回年龄门页（实测）
    if (url.contains("mjv001.com")) {
        builder.header("Cookie", "YES_Eighteen=IamOverEighteenYearsOld")
    }
    getOkHttpClient().newCall(builder.build()).execute().use { resp ->
        if (resp.isSuccessful) resp.body?.string() else null
    }
} catch (e: Exception) {
    null
}

/**
 * 解 document.write(decodeURIComponent(atob("..."))) 整页混淆（无限臀山）：
 * Base64 解码后百分号解码即真实 HTML。无此包装时原样返回。
 */
private fun decodeDocumentWrite(html: String): String {
    if (!html.contains("document.write") || !html.contains("atob(")) return html
    val b64 = Regex("""atob\("([A-Za-z0-9+/=]+)"\)""").find(html)
        ?.groupValues?.get(1) ?: return html
    return try {
        val pct = String(
            android.util.Base64.decode(b64, android.util.Base64.DEFAULT),
            Charsets.UTF_8
        )
        val bytes = java.io.ByteArrayOutputStream(pct.length)
        var i = 0
        while (i < pct.length) {
            val c = pct[i]
            if (c == '%' && i + 2 < pct.length) {
                val hex = pct.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) { bytes.write(hex); i += 3; continue }
            }
            bytes.write(c.code); i++
        }
        String(bytes.toByteArray(), Charsets.UTF_8)
    } catch (e: Exception) {
        html
    }
}

/** 主站失败自动切换镜像域名重试（www/裸域/cn 互换）。 */
private fun fetchHtml(url: String, referer: String? = null): String? {
    fetchHtmlRaw(url, referer)?.let { return decodeDocumentWrite(it) }
    val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return null
    val altHosts = mutableListOf<String>()
    if (host.startsWith("www.")) altHosts.add(host.removePrefix("www."))
    else if (host.count { it == '.' } == 1) altHosts.add("www.$host")
    if (host.startsWith("cn.")) altHosts.add(host.removePrefix("cn."))
    for (alt in altHosts) {
        fetchHtmlRaw(url.replaceFirst("://$host", "://$alt"), referer)
            ?.let { return decodeDocumentWrite(it) }
    }
    return null
}

private fun formatDurationSeconds(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

// ---------- aplovesoon：Nuxt devalue payload 解析 ----------

/** 解析 __NUXT_DATA__ devalue 数组，扫描含 id/title/coverUrl 的视频对象。 */
private fun parseAplovesoonList(html: String, siteId: String): Pair<List<Video>, Int> {
    val videos = mutableListOf<Video>()
    val seen = mutableSetOf<String>()
    val payload = Regex("""id="__NUXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
        .find(html)?.groupValues?.get(1)
    if (payload != null) {
        try {
            val data = JSONArray(payload)
            fun resolve(index: Int, depth: Int): Any? {
                if (depth > 6 || index < 0 || index >= data.length()) return null
                return when (val v = data.opt(index)) {
                    is JSONObject -> {
                        val map = mutableMapOf<String, Any?>()
                        val keys = v.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val raw = v.opt(k)
                            map[k] = if (raw is Int) resolve(raw, depth + 1) else raw
                        }
                        map
                    }
                    is JSONArray -> {
                        // devalue 类型标记如 ["ShallowReactive", n] / ["Set"]
                        if (v.length() > 0 && v.opt(0) is String) {
                            val ref = v.opt(1)
                            if (ref is Int) resolve(ref, depth + 1) else null
                        } else {
                            (0 until v.length()).map { i ->
                                val raw = v.opt(i)
                                if (raw is Int) resolve(raw, depth + 1) else raw
                            }
                        }
                    }
                    else -> v
                }
            }
            for (i in 0 until data.length()) {
                val obj = data.opt(i) as? JSONObject ?: continue
                if (!obj.has("coverUrl") || !obj.has("title") || !obj.has("id")) continue
                val resolved = resolve(i, 0) as? Map<*, *> ?: continue
                val id = (resolved["id"] as? Number)?.toLong()?.toString() ?: continue
                val title = resolved["title"] as? String ?: continue
                if (title.isBlank() || !seen.add(id)) continue
                val code = resolved["code"] as? String ?: ""
                val durationSec = (resolved["durationSeconds"] as? Number)?.toLong() ?: 0L
                videos.add(
                    Video(
                        id = "$siteId:$id",
                        title = if (code.isNotBlank()) "$code $title" else title,
                        duration = formatDurationSeconds(durationSec),
                        thumbnailUrl = (resolved["coverUrl"] as? String)?.takeIf { it.isNotBlank() && !it.contains("xnmedias") && !it.contains("aifuliji") }
                    )
                )
                if (videos.size >= 60) break
            }
        } catch (e: Exception) {
            // payload 解析失败走下方 HTML 兜底
        }
    }
    if (videos.isEmpty()) {
        // HTML 兜底：vcard 链接 + alt 标题 + 时长（封面懒加载无 src，可能为空）
        val doc = Jsoup.parse(html)
        doc.select("a[href^=/videos/]").forEach { a ->
            val id = Regex("""/videos/(\d+)""").find(a.attr("href"))?.groupValues?.get(1)
                ?: return@forEach
            if (!seen.add(id)) return@forEach
            val img = a.selectFirst("img")
            val title = img?.attr("alt")?.takeIf { it.isNotBlank() }
                ?: a.text().takeIf { it.isNotBlank() } ?: return@forEach
            videos.add(
                Video(
                    id = "$siteId:$id",
                    title = title,
                    duration = a.selectFirst(".dur")?.text() ?: "",
                    thumbnailUrl = img?.attr("src")?.takeIf { it.isNotBlank() }
                )
            )
        }
    }
    var maxPage = Regex("""[?&]page=(\d+)""").findAll(html.replace("&amp;", "&"))
        .mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1
    Regex("""共\s*([\d,]+)\s*部""").find(html)?.groupValues?.get(1)
        ?.replace(",", "")?.toIntOrNull()?.let { total ->
            val pp = if (videos.isNotEmpty()) videos.size else 14
            maxPage = maxOf(maxPage, (total + pp - 1) / pp)
        }
    return videos to maxPage
}

private data class MagnetItem(val name: String, val uri: String, val meta: String)

private data class StreamSource(val name: String, val embedUrl: String)

private data class ExtComment(
    val user: String, val time: String, val content: String, val rating: String
)

private data class ExtDetail(
    val title: String,
    val cover: String?,
    val stream: String?,
    val details: VideoDetails?,
    val infoText: String = "",
    val magnets: List<MagnetItem> = emptyList(),
    val sources: List<StreamSource> = emptyList(),
    val images: List<String> = emptyList(),
    val related: List<Video> = emptyList(),
    val comments: List<ExtComment> = emptyList()
)

private fun parseAplovesoonDetail(html: String, fallback: Video): ExtDetail {
    // JSON-LD contentUrl 为签名 m3u8（相对路径）
    var stream = Regex(""""contentUrl"\s*:\s*"([^"]+\.m3u8[^"]*)"""")
        .find(html)?.groupValues?.get(1)?.replace("\\/", "/")
    if (stream != null && stream.startsWith("/")) stream = "https://aplovesoon.com$stream"
    if (stream == null) {
        stream = Regex("""https?://[^"'\\ ]+\.m3u8[^"'\\ ]*""").find(html)?.value
    }
    val doc = Jsoup.parse(html)
    val title = doc.selectFirst("meta[property=og:title]")?.attr("content")
        ?.substringBefore("｜")?.takeIf { it.isNotBlank() } ?: fallback.title
    val cover = doc.selectFirst("meta[property=og:image]")?.attr("content")
        ?.takeIf { it.isNotBlank() && !it.contains("og-share") } ?: fallback.thumbnailUrl
    return ExtDetail(title, cover, stream, null)
}

// ---------- hohoj：服务端 HTML 解析 ----------

private fun parseHohojList(html: String, siteId: String): Pair<List<Video>, Int> {
    val doc = Jsoup.parse(html)
    val videos = mutableListOf<Video>()
    val seen = mutableSetOf<String>()
    doc.select(".video-item").forEach { item ->
        val a = item.selectFirst("a[href*=/video?id=]") ?: return@forEach
        val id = Regex("""id=(\d+)""").find(a.attr("href"))?.groupValues?.get(1)
            ?: return@forEach
        if (!seen.add(id)) return@forEach
        val title = item.selectFirst(".video-item-title")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: a.attr("title").trim().takeIf { it.isNotBlank() }
            ?: item.text().trim().lines().firstOrNull { it.trim().length >= 3 }?.trim()
            ?: return@forEach
        videos.add(
            Video(
                id = "$siteId:$id",
                title = title,
                duration = "",
                thumbnailUrl = resolveThumb(item.selectFirst("img"), "https://hohoj.tv")
            )
        )
    }
    var maxPage = Regex("""(?:changePage\((\d+)\)|[?&]p=(\d+))""").findAll(html)
        .mapNotNull { (it.groupValues[1].ifBlank { it.groupValues[2] }).toIntOrNull() }
        .maxOrNull() ?: 1
    // 官网分页器「<b>1</b> / 2686」+ 页头「全部 64457」真实总页
    Regex("""</b>\s*/\s*(\d+)""").find(html)?.groupValues?.get(1)?.toIntOrNull()
        ?.let { maxPage = maxOf(maxPage, it) }
    return videos.take(40) to maxPage
}

private fun parseHohojDetail(html: String, fallback: Video, baseUrl: String): ExtDetail {
    val doc = Jsoup.parse(html)
    val title = doc.selectFirst("h1.hh-watch__title")?.text()?.trim()
        ?.takeIf { it.isNotBlank() } ?: fallback.title
    val cover = doc.selectFirst("img[hidden]")?.attr("src")?.takeIf { it.isNotBlank() }
        ?: fallback.thumbnailUrl
    val genres = doc.select("a[href*=/main_ctg]").map { it.text().trim() }
        .filter { it.isNotBlank() && it.length <= 12 }.distinct().take(10)
    val date = Regex("""20\d{2}-\d{2}-\d{2}""").find(html)?.value ?: ""
    val code = Regex("""^[A-Za-z0-9]+-[A-Za-z0-9]+""").find(title)?.value ?: ""
    // 播放流在 /embed?id= 页内
    var stream: String? = null
    val embedSrc = doc.selectFirst("iframe.player")?.attr("src")
    if (!embedSrc.isNullOrBlank()) {
        val embedUrl = if (embedSrc.startsWith("http")) embedSrc else baseUrl + embedSrc
        val embedHtml = fetchHtml(embedUrl, referer = baseUrl + "/")
        if (embedHtml != null) {
            stream = Regex("""https?://[^"'\\ ]+\.m3u8[^"'\\ ]*""").find(embedHtml)?.value
                ?: Regex("""https?://[^"'\\ ]+\.mp4[^"'\\ ]*""").find(embedHtml)?.value
        }
    }
    return ExtDetail(
        title, cover, stream,
        VideoDetails(code = code, releaseDate = date, duration = "", performer = "",
            maker = "", genres = genres)
    )
}

// ---------- 通用直连解析 ----------

private val SKIP_SLUGS = setOf(
    "page", "category", "tag", "search", "login", "register", "contact",
    "about", "dmca", "privacy", "terms", "feed", "author",
    "24-hours", "3-day", "7-day", "censored", "uncensored", "reducing-mosaic",
    "genre", "star", "actresses", "western", "doc", "driver-verify", "series",
    "director", "studio", "label", "models", "model", "actress", "actors",
    // JavMost 分类卡（All Category/NEW RELEASE 等混入列表）
    "allcategory", "allcode", "alldirector", "allmaker", "allactress",
    "new-release", "newrelease", "all-category", "maker", "code"
)


private val JUNK_TITLES = setOf(
    "中字可播放", "terms", "privacy", "support", "pornstars", "categories",
    "popular scenes", "node", "list", "色情網站大全", "色情网站大全",
    "影片標籤", "影片标签", "热门标签", "熱門標籤", "热门搜索", "熱門搜索",
    "影片主题", "影片主題", "真人视讯", "真人視訊", "item-collection-order",
    "免费和高级用户", "免費和高級用戶", "2257", "top-1", "sod", "2024",
    "一本道", "censored", "uncensored", "amateur", "premium", "login",
    "sign up", "home", "首页", "首頁", "全部", "更多", "查看更多",
    "all category", "new release", "all code", "all director", "all maker",
    "all actress", "all categories", "new releases"
)

private fun isJunkTitle(title: String): Boolean {
    val t = title.trim()
    if (t.length < 3) return true
    val lower = t.lowercase()
    if (lower in JUNK_TITLES) return true
    if (lower.startsWith("visit our other") || lower.startsWith("#")) return true
    if (lower.contains("censoreduncensored") || lower.contains("categoriesporn")) return true
    // 无空格超长串多为导航拼接（英文），但中文标题天然无空格（JAV777/91Porna
    // 长中文标题曾被全过滤导致未获取到内容），含中日韩文字时不适用此规则
    val hasCjk = t.any { it in '\u4e00'..'\u9fff' || it in '\u3040'..'\u30ff' }
    if (!hasCjk && t.length > 42 && !t.contains(" ") && !t.contains("【") &&
        !t.contains("-")) return true
    return false
}

private fun resolveThumb(img: org.jsoup.nodes.Element?, baseUrl: String): String? {
    if (img == null) return null
    val candidates = listOf(
        img.attr("data-original"), img.attr("data-src"), img.attr("data-lazy-src"),
        img.attr("data-webp"),
        img.attr("srcset").substringBefore(",").trim().substringBefore(" "),
        img.attr("data-srcset").substringBefore(",").trim().substringBefore(" "),
        img.absUrl("src"), img.attr("src")
    )
    for (raw in candidates) {
        var u = raw.trim()
        if (u.isBlank() || u.startsWith("data:")) continue
        if (u.startsWith("//")) u = "https:$u"
        else if (u.startsWith("/")) u = baseUrl.trimEnd('/') + u
        val lower = u.lowercase()
        if (lower.contains("logo") || lower.contains("icon") || lower.contains("avatar") ||
            lower.contains("no_image") || lower.contains("video-poster") ||
            lower.contains("placeholder") || lower.contains("sprite") ||
            lower.contains("/flags/") || lower.contains("blank.gif")
        ) continue
        return u
    }
    return null
}


/** HelloAVGirls 官方 API：/api/content（全站 1056 条）+ /api/content/count 总页数。 */
private fun parseHelloAvList(url: String, config: ExtSiteConfig): Pair<List<Video>, Int>? {
    val json = fetchHtml(url) ?: return null
    val arr = runCatching { org.json.JSONArray(json) }.getOrNull() ?: return null
    val videos = mutableListOf<Video>()
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optInt("id")
        if (id <= 0) continue
        videos.add(
            Video(
                id = "${config.siteId}:$id",
                title = o.optString("title").ifBlank { "视频 $id" },
                duration = "",
                thumbnailUrl = o.optString("cover").takeIf { it.isNotBlank() }
            )
        )
    }
    val countUrl = url.replace("/api/content?", "/api/content/count?")
        .replace(Regex("""&?(limit|offset|sort_by|order_by|with_images)=[^&]*"""), "")
    val total = fetchHtml(countUrl)?.let {
        runCatching { JSONObject(it).optInt("total") }.getOrNull()
    } ?: videos.size
    return videos to maxOf(1, (total + 29) / 30)
}


/** 详情标题清理：去站名后缀与「在线观看」前缀（无限臀山等）。 */
private fun cleanExtTitle(title: String): String = title.trim()
    .removePrefix("在线观看").removePrefix("在线播放")
    .replace(Regex("""[_\-—|]\s*(无限臀山|JavDB|MissAV)\s*$"""), "")
    .trim().ifBlank { title.trim() }

/**
 * 无限臀山官网正片源（实测 2026-12-17）：/index.php/vod/player/id/{id}/sid/1/nid/1.html
 * 内嵌 player_aaaa JSON，url 为完整正片 m3u8（from=slm3u8），
 * pre_vod_url 是 artplayer sample 14 秒预-roll，绝不能选。
 */
private fun parseWuxiantsPlayer(html: String, video: Video): ExtDetail? {
    val jsonText = Regex("""player_aaaa\s*=\s*(\{.*?\})\s*</script>""", RegexOption.DOT_MATCHES_ALL)
        .find(html)?.groupValues?.get(1) ?: return null
    val o = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
    val stream = o.optString("url").replace("\\/", "/")
        .takeIf { it.startsWith("http") && !isPreviewOrAdStream(it) } ?: return null
    val vodData = o.optJSONObject("vod_data")
    val name = vodData?.optString("vod_name").orEmpty()
    return ExtDetail(
        title = cleanExtTitle(name.ifBlank { video.title }),
        cover = o.optString("poster").replace("\\/", "/")
            .takeIf { it.startsWith("http") } ?: video.thumbnailUrl,
        stream = stream,
        details = VideoDetails(
            code = "", releaseDate = "", duration = "",
            performer = vodData?.optString("vod_actor").orEmpty(),
            maker = "", genres = listOfNotNull(
                vodData?.optString("vod_class")?.takeIf { it.isNotBlank() }
            )
        ),
        infoText = ""
    )
}

private fun parseGenericList(html: String, config: ExtSiteConfig): Pair<List<Video>, Int> {
    val doc = Jsoup.parse(html, config.baseUrl)
    val regex = Regex(config.linkRegex, RegexOption.IGNORE_CASE)
    val videos = mutableListOf<Video>()
    val seen = mutableSetOf<String>()
    val seenTitles = mutableSetOf<String>()
    doc.select("a[href]").forEach { a ->
        val href = a.absUrl("href").ifBlank { a.attr("href") }
        val rawId = regex.find(href)?.groupValues?.get(1) ?: return@forEach
        if (rawId.lowercase() in SKIP_SLUGS || rawId in seen) return@forEach
        // JavMost 视频 slug 必含数字（番号），无数字的是分类/导航卡
        if (config.siteId == "javmost_ws" && rawId.none { it.isDigit() }) return@forEach
        var node: org.jsoup.nodes.Element? = a
        var img: org.jsoup.nodes.Element? = a.selectFirst("img")
        var title = a.attr("title").trim().ifBlank { img?.attr("alt")?.trim().orEmpty() }
        var hops = 0
        while ((img == null || title.isBlank()) && node != null && hops < 4) {
            node = node.parent(); hops++
            if (node == null) break
            // 祖先若含多个不同详情链接，说明已爬到导航/列表容器，停止取图取题
            // 先廉价数锚点数再正则，避免大页面（JavChu 首页 140 条）O(n^2) 解析慢
            val anchorsInNode = node.select("a[href]")
            if (anchorsInNode.size > 6) break
            val distinct = anchorsInNode.mapNotNull {
                regex.find(it.absUrl("href").ifBlank { it.attr("href") })?.groupValues?.get(1)
            }.distinct()
            if (distinct.size > 1) break
            if (img == null) img = node.selectFirst("img")
            if (title.isBlank()) {
                title = node.selectFirst("h1,h2,h3,.title")?.text()?.trim().orEmpty()
            }
        }
        if (title.isBlank()) {
            title = a.text().trim().lines().map { it.trim() }
                .firstOrNull { it.length >= 3 } ?: ""
        }
        // CosPuri 等站封面是 CSS background（div.scene-thumb style），不是 img
        val bgThumb = if (resolveThumb(img, config.baseUrl) == null) {
            // LegsJapan 等封面在子元素 div 的 CSS background 里
            val childBg = a.select("[style*=background]").firstNotNullOfOrNull { el ->
                Regex("""url\(["']?([^"')]+)["']?\)""").find(el.attr("style"))
                    ?.groupValues?.get(1)
                    ?.takeIf { it.contains(".jpg") || it.contains(".png") || it.contains(".webp") }
            }
            if (childBg != null) {
                when {
                    childBg.startsWith("//") -> "https:$childBg"
                    childBg.startsWith("/") -> config.baseUrl.trimEnd('/') + childBg
                    else -> childBg
                }
            } else run {
            var n: org.jsoup.nodes.Element? = a
            var found: String? = null
            var h = 0
            while (n != null && h < 4 && found == null) {
                val style = n.attr("style")
                found = Regex("""url\(["']?([^"')]+)["']?\)""").find(style)
                    ?.groupValues?.get(1)
                    ?.takeIf { it.contains(".jpg") || it.contains(".png") || it.contains(".webp") }
                n = n.parent(); h++
            }
            found?.let {
                when {
                    it.startsWith("//") -> "https:$it"
                    it.startsWith("/") -> config.baseUrl.trimEnd('/') + it
                    else -> it
                }
            }
            }
        } else null
        val thumb = resolveThumb(img, config.baseUrl) ?: bgThumb
        if (config.siteId == "cospuri_com" && isJunkTitle(title)) {
            // 标题取卡片内模特名
            var n: org.jsoup.nodes.Element? = a
            var h = 0
            while (n != null && h < 4 && isJunkTitle(title)) {
                title = n.select(".model a[href*=/model/]")
                    .joinToString(" & ") { it.text().trim() }
                n = n.parent(); h++
            }
        }
        // 模特/女优型站点：标题垃圾时用 slug 人名
        if (isJunkTitle(title) && (config.siteId == "legsjapan_com" || config.siteId == "cospuri_com")) {
            title = rawId.replace("-", " ")
        }
        if (isJunkTitle(title)) return@forEach
        // 无封面且标题不像番号的，多为导航/标签垃圾卡
        val codeLike = Regex("""[A-Za-z]{2,}-?\d{2,}""").containsMatchIn(title)
        if (thumb == null && !codeLike && title.length < 10) return@forEach
        val titleKey = title.lowercase().replace(Regex("""\s+"""), "")
        if (!seenTitles.add(titleKey)) return@forEach
        seen.add(rawId)
        videos.add(
            Video(
                id = "${config.siteId}:$rawId",
                title = title,
                duration = node?.text()?.let {
                    Regex("""\b\d{1,2}:\d{2}(:\d{2})?\b""").find(it)?.value
                } ?: "",
                thumbnailUrl = thumb
            )
        )
    }
    val taken = videos.take(200)
    return taken to parseMaxPage(html, config, taken.size)
}


/** 运行时从原站导航提取的分类缓存，供栏目 chips 与「其他」页共用。 */
/**
 * 栏目展示列表：「全部」（原站全站列表）永远第一且为默认，
 * 运行时导航提取的真实分类与配置分类合并去重，点分类才筛选。
 */
fun extDisplayCategories(config: ExtSiteConfig): List<ExtCategory> {
    val all = config.categories.first()
    val merged = listOf(all) + ExtCategoryCache.get(config.siteId) + config.categories.drop(1)
    return merged.distinctBy { it.path }
}

/** 列表内存缓存（5 分钟）：切站/翻页回来秒开，JavDock 等 WebView 站尤其明显。 */
object ExtListCache {
    private data class Entry(
        val at: Long, val videos: List<Video>, val maxPage: Int, val totalCount: Int = 0
    )
    private val map = mutableMapOf<String, Entry>()
    fun get(key: String): Triple<List<Video>, Int, Int>? {
        val e = map[key] ?: return null
        if (System.currentTimeMillis() - e.at > 5 * 60_000) {
            map.remove(key); return null
        }
        return Triple(e.videos, e.maxPage, e.totalCount)
    }
    fun remove(key: String) { map.remove(key) }
    fun put(key: String, videos: List<Video>, maxPage: Int, totalCount: Int = 0) {
        if (videos.isNotEmpty()) {
            map[key] = Entry(System.currentTimeMillis(), videos, maxPage, totalCount)
        }
    }
}

object ExtCategoryCache {
    private val map = mutableMapOf<String, List<ExtCategory>>()
    fun put(siteId: String, cats: List<ExtCategory>) {
        if (cats.size >= 3) map[siteId] = cats
    }
    fun get(siteId: String): List<ExtCategory> = map[siteId] ?: emptyList()
}

private fun extractNavCategories(html: String, config: ExtSiteConfig): List<ExtCategory> {
    val doc = Jsoup.parse(html, config.baseUrl)
    val out = mutableListOf<ExtCategory>()
    val seen = mutableSetOf<String>()
    if (config.siteId == "wumaobi_com") {
        // 原站视频标签 /search/{tag} 与系列 /series/{x}；涉及未成年暗示的标签不做入口
        val blocked = listOf(
            "幼", "童", "ロリ", "loli", "学生", "少女", "萝莉", "蘿莉",
            "小柄", "制服", "美少女", "校生", "JD"
        )
        doc.select("a[href*=/search/], a[href*=/series/]").forEach { a ->
            val name = a.text().trim().replace(Regex("""^[^\p{L}\p{N}]+"""), "")
            val href = a.absUrl("href").ifBlank { a.attr("href") }
            val path = href.removePrefix(config.baseUrl)
            if (name.length !in 2..14 || blocked.any { name.contains(it, true) }) {
                return@forEach
            }
            if (!path.startsWith("/search/") && !path.startsWith("/series/")) return@forEach
            if (!seen.add(path)) return@forEach
            out.add(ExtCategory(name, path))
        }
        return out.take(40)
    }
    doc.select("nav a[href], header a[href], .menu a[href], .nav a[href], .categories a[href]")
        .forEach { a ->
            val name = a.text().trim()
            val href = a.absUrl("href").ifBlank { a.attr("href") }
            if (name.length !in 2..14 || isJunkTitle(name)) return@forEach
            if (!href.startsWith(config.baseUrl) && !href.startsWith("/")) return@forEach
            val path = href.removePrefix(config.baseUrl)
            if (path.isBlank() || path == "/" || path.contains("login") ||
                path.contains("register") || path.contains("search") && !path.contains("query")
            ) return@forEach
            val catLike = listOf("categor", "/tag", "/type", "/genre", "/topic",
                "main_ctg", "/channel", "sort=", "/series", "/actress", "/actors",
                "/gallery", "/recommend", "/latest", "/hot", "/new")
                .any { path.contains(it, ignoreCase = true) }
            if (!catLike || !seen.add(path)) return@forEach
            out.add(ExtCategory(name, path))
        }
    return out.take(24)
}

private fun parseMaxPage(rawHtml: String, config: ExtSiteConfig? = null, perPage: Int = 0): Int {
    val html = rawHtml.replace("&amp;", "&")
    var max = Regex("""/page[-/](\d+)(?:\.html|/|\?|"|$)|[?&](?:page|p)=(\d+)""").findAll(html)
        .mapNotNull { (it.groupValues[1].ifBlank { it.groupValues[2] }).toIntOrNull() }
        .maxOrNull() ?: 1
    if (config?.siteId == "mjv001_com") {
        // 分类/搜索分页：_list/all/{N}.html、_search/all/{q}/{N}.html；
        // 首页聚合页无分页（导航里的 _list 链接会误报总页数），以 archive-title 区块数区分：
        // 分类页只有 1 个 archive-title，首页有多个。
        val sections = Regex("archive-title").findAll(html).count()
        if (sections <= 2) {
            Regex("""_(?:list|search)/all/(?:[^/"]+/)?(\d+)\.html""").findAll(html)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .maxOrNull()?.let { max = maxOf(max, it) }
        }
    }
    Regex("""当前\s*\d+\s*/\s*(\d+)\s*页""").find(html)
        ?.groupValues?.get(1)?.toIntOrNull()?.let { max = maxOf(max, it) }
    Regex("""(?:共|total)\s*(\d+)\s*(?:页|pages)""", RegexOption.IGNORE_CASE)
        .find(html)?.groupValues?.get(1)?.toIntOrNull()?.let { max = maxOf(max, it) }
    // 无毛逼分页为 JS page_go(n)
    Regex("""page_go\((\d+)\)""").findAll(html)
        .mapNotNull { it.groupValues[1].toIntOrNull() }
        .maxOrNull()?.let { max = maxOf(max, it) }
    // KanAV /page/{n}.html、尾页链接
    Regex("""/page/(\d+)\.html""").findAll(html)
        .mapNotNull { it.groupValues[1].toIntOrNull() }
        .maxOrNull()?.let { max = maxOf(max, it) }
    // 官网明示总量（共 X 部/条、X videos、Result X）时按本页条数换算真实总页数，
    // 不再硬编码 9999/1799 假总数；无总量时靠分页链接+翻页递增兜底
    val totalCount = listOf(
        Regex("""(?:共|總共|总共)\s*([\d,]{2,})\s*(?:部|条|條|个|個|videos?)""", RegexOption.IGNORE_CASE),
        Regex("""([\d,]{4,})\s*videos""", RegexOption.IGNORE_CASE),
        Regex("""Result\s*[:：]?\s*([\d,]{2,})""", RegexOption.IGNORE_CASE),
        Regex("""(?:当前|當前)\s*\d+\s*/\s*\d+\s*页[^<]{0,20}?共\s*([\d,]+)\s*条""")
    ).firstNotNullOfOrNull { it.find(html)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() }
    if (totalCount != null && totalCount > 0) {
        val pp = when {
            perPage > 0 -> perPage
            config?.siteId == "hpjav_com" -> 30
            else -> 24
        }
        max = maxOf(max, (totalCount + pp - 1) / pp)
    }
    // SomeAV 官网分页含「第 X/Y 页」文本
    Regex("""第\s*\d+\s*/\s*(\d+)\s*页""").find(html)
        ?.groupValues?.get(1)?.toIntOrNull()?.let { max = maxOf(max, it) }
    return max
}

private fun extractLinks(doc: org.jsoup.nodes.Document): List<MagnetItem> {
    val links = mutableListOf<MagnetItem>()
    val seen = mutableSetOf<String>()
    doc.select("a[href]").forEach { a ->
        val href = a.absUrl("href").ifBlank { a.attr("href") }
        val text = a.text().trim()
        val isMagnet = href.startsWith("magnet:")
        val isDownload = text.contains("download", true) || text.contains("下载") ||
            text.contains("下載") || text.equals("k2s", true) ||
            text.contains("rapidgator", true) || href.contains("keep2share", true) ||
            href.contains("rapidgator", true)
        if ((isMagnet || isDownload) && seen.add(href) && links.size < 50) {
            links.add(
                MagnetItem(
                    name = text.ifBlank { href.take(60) },
                    uri = href,
                    meta = if (isMagnet) "磁力链接" else "下载链接"
                )
            )
        }
    }
    return links
}

/**
 * MJV 详情播放源（与原站一致）：SERVER vfcz_1080p（mvarr['10_1']）/
 * vfcz_720p（mvarr['11_1']）。条目 [id, enc, html, urlPrefix, urlSuffix, html]，
 * 原站 JS（content_mv_protect.js）decrypto（chr(base+97) 切分、parseInt(base)
 * 后 xor）得到 Base64，再 AES-CBC/PKCS7 解密（key/iv 在页面内），明文是
 * play.php 的 id 参数，最终 iframe src = urlPrefix + 明文 + urlSuffix
 * （//mjv001.com/js/player/play.php?numresolution=1080|720&id=...），
 * 并非直链 m3u8——旧代码要求解密结果含 .m3u8/.mp4 故永远失败。
 * 点选源后由 resolveEmbedStream 打开 play.php 提取正片 m3u8。
 * 注意：详情请求必须带中文 Accept-Language，否则服务端不下发 mvarr。
 */
private fun parseMjvSources(html: String): List<StreamSource> = try {
    fun jsVar(name: String): String? =
        Regex("""$name\s*=\s*'?([^';]+)'?;""").find(html)?.groupValues?.get(1)?.trim()
    val key = jsVar("argdeqweqweqwe")
    val iv = jsVar("hdddedg252")
    val base = jsVar("hcdeedg252")?.toIntOrNull()
    val xor = jsVar("hadeedg252")?.toIntOrNull()
    if (key == null || iv == null || base == null || xor == null) {
        emptyList()
    } else {
        val sep = (base + 97).toChar().toString()
        listOf("10_1" to "vfcz_1080p", "11_1" to "vfcz_720p").mapNotNull { (tag, name) ->
            val block = Regex(
                """mvarr\[['"]$tag['"]]\s*=\s*(\[.*?]);""", RegexOption.DOT_MATCHES_ALL
            ).find(html)?.groupValues?.get(1) ?: return@mapNotNull null
            val entries = Regex(
                """\[\s*'([^']*)'\s*,\s*'([^']*)'\s*,\s*'[^']*'\s*,\s*'([^']*)'\s*,\s*'([^']*)'"""
            ).findAll(block)
            var source: StreamSource? = null
            for (e in entries) {
                val enc = e.groupValues[2]
                if (enc.isBlank()) continue
                val b64 = enc.split(sep).mapNotNull { part ->
                    part.toIntOrNull(base)?.let { (it xor xor).toChar() }
                }.joinToString("")
                val plain = try {
                    val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
                    cipher.init(
                        javax.crypto.Cipher.DECRYPT_MODE,
                        javax.crypto.spec.SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
                        javax.crypto.spec.IvParameterSpec(iv.toByteArray(Charsets.UTF_8))
                    )
                    String(
                        cipher.doFinal(
                            android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                        ),
                        Charsets.UTF_8
                    )
                } catch (ex: Exception) {
                    null
                } ?: continue
                // 明文为 play.php id token；字符集异常说明解密不可靠，跳过该源
                if (plain.length < 16 ||
                    !plain.all { it.isLetterOrDigit() || it in "+/=_-" }
                ) continue
                var url = e.groupValues[3] + plain + e.groupValues[4]
                if (url.startsWith("//")) url = "https:$url"
                if (url.startsWith("http") && !isPreviewOrAdStream(url)) {
                    source = StreamSource(name, url)
                    break
                }
            }
            source
        }
    }
} catch (e: Exception) {
    emptyList()
}

/** Dean Edwards packer 解包（FileMoon/LuluStream 等 embed 页把 m3u8 藏在 packed JS 里）。 */
private fun unpackPacker(html: String): String? {
    return try {
    val start = Regex("""eval\(function\(p,a,c,k,e,[rd]\)\{.*?\}\('""", RegexOption.DOT_MATCHES_ALL)
        .find(html) ?: return null
    var j = start.range.last + 1
    val sb = StringBuilder()
    while (j < html.length) {
        val c = html[j]
        if (c == '\\' && j + 1 < html.length) {
            sb.append(html.substring(j, j + 2)); j += 2; continue
        }
        if (c == '\'') break
        sb.append(c); j++
    }
    val packed = sb.toString().replace("\\'", "'").replace("\\\\", "\\")
    val m = Regex("""^',(\d+),(\d+),'""").find(html.substring(j)) ?: return null
    val radix = m.groupValues[1].toInt()
    val count = m.groupValues[2].toInt()
    val kwStart = j + m.value.length
    val kwEnd = html.indexOf("'.split('|')", kwStart)
    if (kwEnd < 0) return null
    val keywords = html.substring(kwStart, kwEnd).split("|")
    fun enc(n: Int): String {
        val digits = "0123456789abcdefghijklmnopqrstuvwxyz"
        return if (n < radix) {
            if (n < 36) digits[n].toString() else (n + 29).toChar().toString()
        } else enc(n / radix) + enc(n % radix)
    }
    val dict = mutableMapOf<String, String>()
    for (i in 0 until count) {
        val w = keywords.getOrNull(i)
        if (!w.isNullOrEmpty()) dict[enc(i)] = w
    }
        Regex("""\b\w+\b""").replace(packed) { dict[it.value] ?: it.value }
    } catch (e: Exception) {
        null
    }
}


/** 广告/预览流判定：MJV 详情页相关推荐的悬停预览 mp4 全在 gifb.imgstream 域名
 * （9smv_* 约 9 秒、CH/HH 编号 thumb），误选会只播约 10 秒；飞机AV/69VJ 的
 * thumb 预览同理。通用提取一律过滤，只留正片流。 */
private fun isPreviewOrAdStream(url: String): Boolean {
    val u = url.lowercase()
    return u.contains("preview") || u.contains("9smv") || u.contains("thumb") ||
        u.contains(".t.mp4") || u.contains("320x240") || u.contains("/assets/") ||
        u.contains("bigbuckbunny") || u.contains("gifb.") || u.contains("imgstream") ||
        u.contains("artplayer.org") || u.contains("/sample/") || u.contains("pre_vod") ||
        Regex("""/(?:ch|hh)\d+\.mp4""").containsMatchIn(u)
}

private fun findStreamIn(text: String): String? {
    val t = text.replace("\\/", "/")
    Regex("""https?://[^"'\\ ]+\.m3u8[^"'\\ ]*""").find(t)?.value?.let { return it }
    // KissJAV 等 KVS 站：video_url 为 base64 的 get_file mp4 地址
    Regex("""video_url(?:_hd)?\s*:\s*'([A-Za-z0-9+/=]{20,})'""").findAll(t)
        .mapNotNull { m ->
            runCatching {
                String(android.util.Base64.decode(m.groupValues[1], android.util.Base64.DEFAULT))
            }.getOrNull()
        }
        .firstOrNull { it.startsWith("http") && (it.contains(".mp4") || it.contains("get_file")) }
        ?.let { return it }
    return Regex("""https?://[^"'\\ ]+\.mp4[^"'\\ ]*""").findAll(t)
        .map { it.value }
        .firstOrNull { !isPreviewOrAdStream(it) }
}

/**
 * 解析 embed 页播放流：JavGuru searcho 网关（cfg+data-* token 反转拼真实地址，
 * 302 到各源 embed）→ embed 页直链/packed 解包；Vidara 走 /api/stream。
 * 返回 (stream, referer)。
 */
private fun resolveEmbedStream(embedUrl: String, referer: String): Pair<String, String>? {
    // 官网接口直接返回 m3u8/mp4（如 JavMost 部分源）：直接播，不抓播放列表
    if ((embedUrl.contains(".m3u8") || embedUrl.contains(".mp4")) &&
        !isPreviewOrAdStream(embedUrl)
    ) return embedUrl to referer
    var url = embedUrl
    var html = fetchHtml(url, referer = referer) ?: return null
    // JavGuru searcho 网关页
    if (html.contains("window.cfg") && html.contains("activate_real_stream")) {
        val cid = Regex("""cid:\s*'([^']+)'""").find(html)?.groupValues?.get(1)
        val base = Regex("""base:\s*'([^']+)'""").find(html)?.groupValues?.get(1)
        val rtype = Regex("""rtype:\s*'([^']+)'""").find(html)?.groupValues?.get(1)
        val keys = Regex("""keys:\s*\[(.*?)]""").find(html)?.groupValues?.get(1)
            ?.let { Regex("""'(data-[^']+)'""").findAll(it).map { k -> k.groupValues[1] }.toList() }
        if (cid != null && base != null && rtype != null && !keys.isNullOrEmpty()) {
            val div = Regex("""id="$cid"[^>]*>""").find(html)?.value ?: ""
            val token = keys.joinToString("") { k ->
                Regex("""$k="([^"]+)"""").find(div)?.groupValues?.get(1) ?: ""
            }
            if (token.isNotBlank()) {
                url = base + "?" + rtype + "r=" + token.reversed()
                html = fetchHtml(url, referer = embedUrl) ?: return null
            }
        }
    }
    findStreamIn(html)?.let { return it to url }
    // JAV777 player777G：ajax get3G.php 返回移位混淆 JS（每字符 -5 后 URL 解码）
    Regex("""ajax\.open\s*\(\s*"GET",\s*"([^"]*get3G\.php[^"]*)"""").find(html)
        ?.groupValues?.get(1)?.let { ajaxPath ->
            val ajaxUrl = if (ajaxPath.startsWith("http")) ajaxPath
            else url.substringBeforeLast("/") + "/" + ajaxPath
            val resp = fetchHtml(ajaxUrl, referer = url)
            val enc = resp?.let {
                Regex("""ccsJsCmds = '([^']+)'""").find(it)?.groupValues?.get(1)
            }
            if (enc != null) {
                val decoded = try {
                    java.net.URLDecoder.decode(
                        enc.map { (it.code - 5).toChar() }.joinToString(""), "UTF-8"
                    )
                } catch (e: Exception) {
                    null
                }
                if (decoded != null) findStreamIn(decoded)?.let { return it to url }
            }
        }
    // Streamtape：#ideoolink 内 //streamtape.com/get_video?id=...&token=...
    Regex("""(//streamtape\.com/get_video\?[^"< ]+)""").find(html)
        ?.groupValues?.get(1)?.let { return "https:$it" to url }
    unpackPacker(html)?.let { unpacked ->
        findStreamIn(unpacked)?.let { return it to url }
    }
    // Vidara：POST /api/stream {filecode}
    if (url.contains("vidara")) {
        val filecode = Regex("""/e/([A-Za-z0-9]+)""").find(url)?.groupValues?.get(1)
        if (filecode != null) {
            try {
                val body = """{"filecode":"$filecode","device":"mobile","codecs":[]}"""
                    .toRequestBody("application/json".toMediaType())
                val req = Request.Builder()
                    .url("https://vidara.to/api/stream")
                    .header("User-Agent", EXT_UA)
                    .header("Referer", url)
                    .post(body)
                    .build()
                getOkHttpClient().newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    val stream = Regex(""""streaming_url"\s*:\s*"([^"]+)"""")
                        .find(text)?.groupValues?.get(1)?.replace("\\/", "/")
                    if (!stream.isNullOrBlank()) return stream to url
                }
            } catch (e: Exception) { /* 换下一个源 */ }
        }
    }
    // Cossora（CosplayTele 视频源）：videoURL 为 AES-256-CBC 加密的 m3u8
    val cossoraEnc = Regex("""const videoURL = '([^']+)'""").find(html)?.groupValues?.get(1)
    val cossoraKey = Regex("""decryptLink\(videoURL, '([^']+)'\)""")
        .find(html)?.groupValues?.get(1)
    if (cossoraEnc != null && cossoraKey != null && cossoraKey.length >= 32) {
        try {
            val cipher = javax.crypto.Cipher.getInstance("AES/CBC/NoPadding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(
                    cossoraKey.toByteArray(Charsets.UTF_8), "AES"
                ),
                javax.crypto.spec.IvParameterSpec(
                    cossoraKey.substring(0, 16).toByteArray(Charsets.UTF_8)
                )
            )
            val plain = String(
                cipher.doFinal(
                    android.util.Base64.decode(cossoraEnc, android.util.Base64.DEFAULT)
                ),
                Charsets.UTF_8
            )
            findStreamIn(plain)?.let { return it to url }
        } catch (e: Exception) { /* 继续其他解析 */ }
    }
    // iframe 一层跟随
    val doc = Jsoup.parse(html, url)
    val iframeSrc = doc.select("iframe[src]").map { it.absUrl("src") }
        .firstOrNull {
            it.isNotBlank() && !it.contains("ads", true) &&
                !it.contains("googletagmanager", true) && it != "about:blank"
        }
    if (iframeSrc != null && iframeSrc != url) {
        val inner = fetchHtml(iframeSrc, referer = url)
        if (inner != null) {
            findStreamIn(inner)?.let { return it to iframeSrc }
            unpackPacker(inner)?.let { unpacked ->
                findStreamIn(unpacked)?.let { return it to iframeSrc }
            }
        }
    }
    return null
}

/** JavGuru 全部 STREAM 源：按钮 data-localize token → var token={iframe_url:base64}。 */
private fun parseGuruSources(html: String, doc: org.jsoup.nodes.Document): List<StreamSource> {
    val out = mutableListOf<StreamSource>()
    doc.select("a[data-localize]").forEach { a ->
        val name = a.text().trim()
        val token = a.attr("data-localize")
        if (name.isBlank() || token.isBlank()) return@forEach
        val b64 = Regex("""var $token = \{.*?"iframe_url":"([^"]+)"""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(1) ?: return@forEach
        val url = try {
            String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        } ?: return@forEach
        if (url.startsWith("http") && out.none { it.embedUrl == url }) {
            out.add(StreamSource(name, url))
        }
    }
    return out
}


/** 91Porna 原站播放 API（详情页 dxPlayback 同款）：POST 返回 streams.main m3u8。 */
private fun fetch91Stream(detailUrl: String): String? = try {
    val id = Regex("""video_key=([A-Za-z0-9]+)""").find(detailUrl)?.groupValues?.get(1)
    if (id == null) null else {
        val body = "{}".toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("https://91porna.com/api/videos/$id/playback")
            .header("User-Agent", EXT_UA)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("Referer", detailUrl)
            .post(body)
            .build()
        getOkHttpClient().newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            Regex(""""main"\s*:\s*"([^"]+\.m3u8[^"]*)"""")
                .find(text)?.groupValues?.get(1)?.replace("\\u0026", "&")
                ?.replace("\\/", "/")
        }
    }
} catch (e: Exception) {
    null
}

/**
 * JavMost 官网播放源（实测 2026-12-17）：详情页 SERVER/分集按钮
 * onclick=select_part(part,group,this,parent|child,code,code2,code3)，
 * POST {YREdIr}ri3123o235r/（group/part/code/code2/code3/value=YWRzMQo/sound=av，
 * 需详情页会话 Cookie，OkHttp 持久 CookieJar 已带）返回
 * {"status":"success","data":[embed 或 m3u8 地址]}。
 */
private fun fetchJavMostSources(html: String, detailUrl: String): List<StreamSource> {
    val value = Regex("""YWRzMQo\s*=\s*'([^']+)'""").find(html)?.groupValues?.get(1)
        ?: return emptyList()
    val apiBase = Regex("""YREdIr\s*=\s*'([^']+)'""").find(html)?.groupValues?.get(1)
        ?: "https://www.javmost.ws/"
    val apiUrl = apiBase.trimEnd('/') + "/ri3123o235r/"
    val btnRegex = Regex(
        """select_part\('(\d+)','(\d+)',this,'(parent|child)','([^']+)','([^']+)','([^']+)'\)"[^>]*>([^<]*)<"""
    )
    data class Btn(val part: String, val group: String, val kind: String,
                   val code: String, val code2: String, val code3: String, val label: String)
    val btns = btnRegex.findAll(html).map { m ->
        Btn(m.groupValues[1], m.groupValues[2], m.groupValues[3],
            m.groupValues[4], m.groupValues[5], m.groupValues[6],
            m.groupValues[7].trim())
    }.distinctBy { it.group to it.part }.toList()
    // 优先 parent（SERVER）按钮；没有 parent 时用 child 分集按钮
    val chosen = btns.sortedBy { if (it.kind == "parent") 0 else 1 }
    val out = mutableListOf<StreamSource>()
    // 限时客户端：官网接口偶发慢，8 秒超时避免点按长时间无响应
    val client = getOkHttpClient().newBuilder()
        .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .build()
    for ((i, b) in chosen.take(6).withIndex()) {
        try {
            val body = okhttp3.FormBody.Builder()
                .add("group", b.group).add("part", b.part)
                .add("code", b.code).add("code2", b.code2).add("code3", b.code3)
                .add("value", value).add("sound", "av")
                .build()
            val req = Request.Builder().url(apiUrl)
                .header("User-Agent", EXT_UA)
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .header("Referer", detailUrl)
                .header("X-Requested-With", "XMLHttpRequest")
                .post(body).build()
            val text = client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
            val urls = Regex("""https?:\\?/\\?/[^"\\ ]+""").findAll(text)
                .map { it.value.replace("\\/", "/") }
                .filter { !isPreviewOrAdStream(it) }
                .distinct().toList()
            val name = b.label.takeIf { it.isNotBlank() && it.length <= 20 }
                ?: "官网播放源${i + 1}"
            urls.forEachIndexed { j, u ->
                val label = if (urls.size > 1) "$name-${j + 1}" else name
                if (out.none { it.embedUrl == u }) out.add(StreamSource(label, u))
            }
        } catch (e: Exception) { /* 单个源失败继续下一个 */ }
    }
    return out
}

private fun parseGenericDetail(
    html: String, fallback: Video, config: ExtSiteConfig, detailUrl: String
): ExtDetail {
    val doc = Jsoup.parse(html, config.baseUrl)
    val title = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotBlank() }
        ?: doc.selectFirst("meta[property=og:title]")?.attr("content")
            ?.takeIf { it.isNotBlank() } ?: fallback.title
    val cover = doc.selectFirst("meta[property=og:image]")?.attr("content")
        ?.takeIf { it.isNotBlank() }
        ?: doc.selectFirst("#player-wrap img")?.absUrl("src")?.takeIf { it.isNotBlank() }
        ?: Regex("""pic\s*:\s*['"](https?:[^'"]+)['"]""")
            .find(html.replace("\\/", "/"))?.groupValues?.get(1)
        ?: fallback.thumbnailUrl
    fun findStream(text: String): String? {
        // KissJAV base64 video_url 等解码在 findStreamIn 内，旧本地版漏接
        findStreamIn(text)?.let { return it }
        // Cospuri 唯一 sample.mp4 就是正片，旧逻辑被 /sample/ 过滤误杀
        if (config.siteId == "cospuri_com") {
            val t = text.replace("\\/", "/")
            return Regex("""https?://[^"'\\ ]+\.mp4[^"'\\ ]*""").find(t)?.value
        }
        return null
    }
    // MJV 正片源在 mvarr 加密条目里（vfcz_1080p/720p -> play.php），页面明文
    // mp4 全是相关推荐预览；源列表走下方 sources 选源播放，不拿预览流充数。
    // KanAV 苹果CMS player_aaaa encrypt=2：url=unescape(base64decode(url))；
    // encrypt=1：url=unescape(url)（官网 player.js 实测）
    val kanavStream = if (config.siteId == "kanav_ad") {
        val enc = Regex(""""encrypt"\s*:\s*(\d+)""").find(html)?.groupValues?.get(1)
        val rawUrl = Regex(""""url"\s*:\s*"([^"]+)""").find(html)?.groupValues?.get(1)
            ?.replace("\\/", "/")
        when {
            rawUrl.isNullOrBlank() -> null
            enc == "2" -> runCatching {
                java.net.URLDecoder.decode(
                    String(android.util.Base64.decode(rawUrl, android.util.Base64.DEFAULT), Charsets.UTF_8),
                    "UTF-8"
                )
            }.getOrNull()?.takeIf { it.startsWith("http") }
            enc == "1" -> runCatching {
                java.net.URLDecoder.decode(rawUrl, "UTF-8")
            }.getOrNull()?.takeIf { it.startsWith("http") }
            else -> rawUrl.takeIf { it.startsWith("http") }
        }
    } else null
    var stream = when (config.siteId) {
        "kanav_ad" -> kanavStream ?: findStream(html)
        // JavMost 正片在官网 select_part 接口里，页面明文流多为广告/预览
        "mjv001_com", "jav777_xyz", "javmost_ws" -> null
        // 91Porna 原站播放 API：POST /api/videos/{video_key}/playback -> streams.main
        "91porna_com" -> fetch91Stream(detailUrl)
        else -> findStream(html)
    }
    if (stream == null) {
        // 逐个跟随非广告 iframe（Porn87 旧逻辑只试第一个广告 iframe 取不到正片）
        val iframeCandidates = doc.select("iframe[src]").map { it.absUrl("src") }
            .filter {
                it.isNotBlank() && !it.contains("ads", true) &&
                    !it.contains("googletagmanager", true) &&
                    !it.contains("exoclick", true) && !it.contains("trafficjunky", true) &&
                    !it.contains("juicyads", true) && !it.contains("doubleclick", true) &&
                    !it.contains("greentrafsa", true) && !it.contains("magsrv", true) &&
                    !it.contains("exosrv", true)
            }.distinct()
            .sortedByDescending { it.contains("/main/embed") || it.contains("embed") }
            .take(4)
        for (iframeSrc in iframeCandidates) {
            val embedHtml = fetchHtml(iframeSrc, referer = detailUrl) ?: continue
            stream = findStream(embedHtml)
                ?: unpackPacker(embedHtml)?.let { findStream(it) }
            if (stream != null) break
        }
    }
    val genres = doc.select(
        "a[href*=/category/],a[href*=/tag/],a[href*=/genre]," +
            ".posts-message a[href*=_category/]"
    )
        .map { it.text().trim() }.filter { it.isNotBlank() && it.length <= 16 }
        .distinct().take(10)
    val sources = when (config.siteId) {
        "mjv001_com" -> parseMjvSources(html)
        // JAV777 原站播放源：详情 iframe player777G.php（get3G 混淆流）
        "jav777_xyz" -> doc.select("iframe[src]").map { it.absUrl("src") }
            .filter { it.contains("player777") || it.contains("520cc") }
            .distinct()
            .map { StreamSource("原站播放源", it) }
        "jav_guru" -> parseGuruSources(html, doc)
        // JavMost 官网播放源：select_part 接口返回 embed/m3u8
        "javmost_ws" -> fetchJavMostSources(html, detailUrl)
        // Coser.TV 镜像：页面 JSON mirrors[{provider,embed}]
        "coser_tv" -> Regex(
            """"provider"\s*:\s*"([^"]+)"\s*,\s*"embed"\s*:\s*"([^"]+)""""
        ).findAll(html).map {
            StreamSource(it.groupValues[1], it.groupValues[2].replace("\\/", "/"))
        }.distinctBy { it.embedUrl }.toList()
        "cosplaytele_com", "dfjav_com", "69vj_com" -> doc.select("iframe[src]").map { it.absUrl("src") }
            .filter {
                it.startsWith("http") && !it.contains("ads", true) &&
                    !it.contains("googletagmanager", true)
            }
            .distinct()
            .mapIndexed { i, embed -> StreamSource("播放源${i + 1}", embed) }
        else -> emptyList()
    }
    // 写真图集：正文图片（去缩略图尺寸后缀取原图，去重）
    val images = if (config.siteId == "cosplaytele_com") {
        val scope = doc.selectFirst(".entry-content") ?: doc.body()
        scope.select("img").mapNotNull { img ->
            val raw = listOf(
                img.attr("data-src"), img.attr("data-lazy-src"),
                img.absUrl("src"), img.attr("src")
            ).firstOrNull { it.isNotBlank() && !it.startsWith("data:") }
                ?: return@mapNotNull null
            var u = if (raw.startsWith("//")) "https:$raw" else raw
            if (!u.contains("/wp-content/uploads/")) return@mapNotNull null
            u = u.replace(Regex("""-\d+x\d+(\.(?:jpg|jpeg|png|webp))"""), "$1")
            u
        }.distinct().take(120)
    } else emptyList()
    return ExtDetail(
        title = title, cover = cover, stream = stream,
        details = VideoDetails(
            code = "", releaseDate = "", duration = fallback.duration,
            performer = "", maker = "", genres = genres
        ),
        infoText = doc.selectFirst("meta[name=description]")?.attr("content") ?: "",
        magnets = extractLinks(doc),
        sources = sources,
        images = images
    )
}

// ---------- JavDB：隐藏 WebView JS 提取 ----------

private val JAVDB_LIST_JS = """
(function(){
  var seen={}, out=[];
  var anchors=document.querySelectorAll('a[href*="/v/"]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i];
    var m=(a.href||'').match(/\/v\/([A-Za-z0-9]+)/);
    if(!m||seen[m[1]]) continue;
    var img=a.querySelector('img');
    var node=a, text='';
    for(var d=0;d<4&&node;d++){ node=node.parentElement; if(node) text=node.innerText||''; if(text.length>10) break; }
    var lines=text.split('\n').map(function(x){return x.trim();}).filter(function(x){return x.length>2;});
    var playable=/可播放|playable/i.test(text)||!!a.querySelector('.tag.is-success,.is-playable,[class*=playable]');
    var titleEl=a.querySelector('.video-title,.title')||(a.parentElement?a.parentElement.querySelector('.video-title,.title'):null);
    var cands=lines.filter(function(x){return x!=='中字可播放'&&x!=='可播放'&&!/^\d{4}-\d{2}-\d{2}$/.test(x);});
    cands.sort(function(x,y){return y.length-x.length;});
    var title=(titleEl?(titleEl.innerText||'').trim():'')||(img&&img.alt?img.alt:'')||(cands.length?cands[0]:m[1]);
    title=title.replace(/\s+/g,' ').trim();
    if(title.length<3) continue;
    seen[m[1]]=1;
    out.push({code:m[1],title:title,playable:playable,thumb:img?([img.getAttribute('data-original'),img.getAttribute('data-src'),img.getAttribute('data-lazy-src'),(img.getAttribute('srcset')||'').split(',')[0].trim().split(' ')[0],img.src].filter(function(u){return u&&u.indexOf('data:')!==0&&!/placeholder|blank|loading|no_image/i.test(u);})[0]||''):'',href:a.href});
    if(out.length>=60) break;
  }
  var maxPage=1;
  var pageLinks=document.querySelectorAll('a[href*="page"],.pagination a[href]');
  for(var j=0;j<pageLinks.length;j++){
    var pm=(pageLinks[j].href||'').match(/page[=\/-](\d+)/);
    if(pm) maxPage=Math.max(maxPage,parseInt(pm[1],10));
  }
  return JSON.stringify({items:out,maxPage:maxPage,title:document.title||''});
})()
""".trimIndent()

private val JAVDB_DETAIL_JS = """
(function(){
  function meta(p){var e=document.querySelector('meta[property="'+p+'"]');return e?e.content:'';}
  var h1=document.querySelector('h1')||document.querySelector('h2');
  var info='';
  var panel=document.querySelector('.movie-panel-info')||document.querySelector('.panel-block')||document.querySelector('.video-detail')||document.querySelector('main');
  if(panel) info=(panel.innerText||'').trim().slice(0,1200);
  var genres=[],actresses=[];
  var anchors=document.querySelectorAll('a[href]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i],href=a.href||'',text=(a.innerText||'').trim();
    if(!text||text.length>24) continue;
    if(/\/tags\//.test(href)&&genres.indexOf(text)<0) genres.push(text);
    else if(/\/actors\//.test(href)&&actresses.indexOf(text)<0) actresses.push(text);
  }
  var html=document.documentElement.innerHTML.replace(/\\\//g,'/');
  var adRe=/(stripchat|tsyndicate|exoclick|trafficjunky|juicyads|adnxs|doubleclick|vast|preroll|artplayer\.org|\/sample\/|pre_vod)/i;
  var streams=[];
  try{ if(window.player_aaaa&&player_aaaa.url) streams.push(player_aaaa.url); }catch(e){}
  var re=/https?:\/\/[^"'\\ ]+\.(m3u8|mp4)[^"'\\ ]*/g,mm;
  while((mm=re.exec(html))!==null){ if(!adRe.test(mm[0])&&streams.indexOf(mm[0])<0) streams.push(mm[0]); if(streams.length>=5) break; }
  var vids=document.querySelectorAll('video');
  for(var k=0;k<vids.length;k++){ var s=vids[k].currentSrc||vids[k].src||(vids[k].querySelector('source')||{}).src; if(s&&!adRe.test(s)&&streams.indexOf(s)<0) streams.push(s); }
  try{ var res=performance.getEntriesByType('resource');
    for(var r2=0;r2<res.length;r2++){ var ru=res[r2].name||'';
      if(/\.(m3u8|mp4)(\?|$)/.test(ru)&&!adRe.test(ru)&&streams.indexOf(ru)<0) streams.push(ru); }
  }catch(e){}
  if(streams.length===0){ var pb=document.querySelector('.fluid_initial_play_button,.vjs-big-play-button,video');
    if(pb){ try{pb.click();}catch(e){} } }
  var magnets=[],mseen={};
  // LTX 等站 ed2k/磁力经加密 API 下发后只挂在复制按钮闭包里，DOM 无明文：
  // 拦截 clipboard.writeText 并自动点复制按钮，把链接捕获到 window.__capLinks
  try{
    if(!window.__capHook){
      window.__capHook=1; window.__capLinks=[];
      if(navigator.clipboard&&navigator.clipboard.writeText){
        var _wt=navigator.clipboard.writeText.bind(navigator.clipboard);
        navigator.clipboard.writeText=function(t){ try{window.__capLinks.push(String(t));}catch(e){} return _wt(t).catch(function(){}); };
      }
      document.addEventListener('copy',function(e){
        try{ var t=e.clipboardData&&e.clipboardData.getData('text'); if(t) window.__capLinks.push(t); }catch(err){}
      },true);
    }
    var cbtns=document.querySelectorAll('button,a,[role=button]');
    for(var cb=0;cb<cbtns.length;cb++){
      var ct=(cbtns[cb].innerText||cbtns[cb].textContent||'').replace(/\s+/g,' ').trim();
      if(ct.length<=24&&/(复制|複製|copy).*(ed2k|磁力|magnet|链接|連結)/i.test(ct)&&!cbtns[cb].dataset.__capClicked){
        cbtns[cb].dataset.__capClicked='1'; try{cbtns[cb].click();}catch(e){}
      }
    }
  }catch(e){}
  var mlinks=document.querySelectorAll('a[href^="magnet:"],a[href^="ed2k:"]');
  for(var n=0;n<mlinks.length;n++){
    var ma=mlinks[n],uri=ma.href||'';
    if(!uri||mseen[uri]) continue;
    mseen[uri]=1;
    var item=ma.closest('.item')||ma.parentElement;
    var name=(ma.innerText||'').trim();
    var metaText='';
    if(item){
      var clone=item.cloneNode(true);
      var ca=clone.querySelectorAll('a');
      for(var q=0;q<ca.length;q++) ca[q].remove();
      metaText=(clone.innerText||'').replace(/\s+/g,' ').trim().slice(0,120);
      if(!name){ var nl=(item.innerText||'').split('\n').map(function(x){return x.trim();}).filter(function(x){return x.length>3;}); name=nl.length?nl[0]:uri.slice(0,60); }
    }
    magnets.push({name:name||uri.slice(0,60),uri:uri,meta:metaText});
    if(magnets.length>=50) break;
  }
  // ed2k/磁力常藏在内嵌 JSON/按钮 data 中而非 a[href]（LTX 复制 ed2k 按钮）：
  // 全页 HTML 正则兜底提取
  var rawHtml=html.replace(/&amp;/g,'&');
  var edRe=/ed2k:\/\/\|file\|[^"'<> ]+/g,em;
  while((em=edRe.exec(rawHtml))!==null){
    var eu=em[0];
    if(mseen[eu]) continue;
    mseen[eu]=1;
    var parts=eu.split('|');
    var ename=parts.length>2?decodeURIComponent(parts[2]):eu.slice(0,60);
    var esize=parts.length>3?(parseInt(parts[3],10)/1073741824).toFixed(1)+'G':'';
    magnets.push({name:ename,uri:eu,meta:esize});
    if(magnets.length>=50) break;
  }
  // 捕获的剪贴板链接 + localStorage/sessionStorage 全量扫描（LTX 资源缓存）
  var extraTexts=[];
  try{ if(window.__capLinks) extraTexts=extraTexts.concat(window.__capLinks); }catch(e){}
  try{
    [window.localStorage,window.sessionStorage].forEach(function(st){
      if(!st) return;
      for(var si=0;si<st.length&&si<80;si++){
        var sv=st.getItem(st.key(si))||'';
        if(sv.length>200000) sv=sv.slice(0,200000);
        if(/ed2k:|magnet:/.test(sv)) extraTexts.push(sv.replace(/\\u0026/g,'&').replace(/\\\//g,'/'));
      }
    });
  }catch(e){}
  if(extraTexts.length) rawHtml=rawHtml+'\n'+extraTexts.join('\n');
  var edRe2=/ed2k:\/\/\|file\|[^"'<> ]+/g;
  while((em=edRe2.exec(rawHtml))!==null){
    var eu2=em[0]; if(mseen[eu2]) continue; mseen[eu2]=1;
    var parts2=eu2.split('|');
    var ename2=parts2.length>2?decodeURIComponent(parts2[2]):eu2.slice(0,60);
    var esize2=parts2.length>3?(parseInt(parts2[3],10)/1073741824).toFixed(1)+'G':'';
    magnets.push({name:ename2,uri:eu2,meta:esize2});
    if(magnets.length>=50) break;
  }
  var mgRe=/magnet:\?xt=urn:btih:[^"'<> ]+/g;
  while((em=mgRe.exec(rawHtml))!==null){
    if(mseen[em[0]]) continue;
    mseen[em[0]]=1;
    magnets.push({name:em[0].slice(0,60),uri:em[0],meta:''});
    if(magnets.length>=50) break;
  }
  var sources=[],sseen={};
  // 原站源地址：iframe embed 优先列为播放源
  var iframes=document.querySelectorAll('iframe[src]');
  for(var fi=0;fi<iframes.length;fi++){
    var iu2=iframes[fi].src||'';
    if(!/^https?:\/\//.test(iu2)||sseen[iu2]) continue;
    if(/ads|doubleclick|googlesyndication|recaptcha|turnstile/i.test(iu2)) continue;
    sseen[iu2]=1; sources.push({name:'原站源地址'+(sources.length+1),embed:iu2});
    if(sources.length>=6) break;
  }
  var sels=document.querySelectorAll('a[href],button,[data-link],[data-src],[data-embed],[data-server]');
  for(var s2=0;s2<sels.length;s2++){
    var el=sels[s2],st=(el.innerText||el.textContent||'').replace(/\s+/g,' ').trim();
    var su=el.getAttribute('data-link')||el.getAttribute('data-src')||el.getAttribute('data-embed')||el.href||'';
    if(!st||st.length>28||!/^(stream|server|播放源|线路|線路|播放|在线播放|線上播放)/i.test(st)) continue;
    if(!/^https?:\/\//.test(su)||sseen[su]) continue;
    sseen[su]=1; sources.push({name:st,embed:su});
    if(sources.length>=10) break;
  }
  var images=[],iseen={};
  var imgEls=document.querySelectorAll('.preview-images img,.tile-images img,.video-images img,a[data-fancybox] img,.columns img,.art-content img,.detail-content img,article img,.content img');
  if(imgEls.length<2) imgEls=document.querySelectorAll('img');
  for(var im=0;im<imgEls.length;im++){
    var iu=imgEls[im].getAttribute('data-src')||imgEls[im].src||'';
    if(!iu||iseen[iu]||/logo|icon|avatar|placeholder|blank/.test(iu)) continue;
    iseen[iu]=1; images.push(iu);
    if(images.length>=24) break;
  }
  var related=[],rseen={};
  var relAnchors=document.querySelectorAll('a[href*="/v/"]');
  for(var ra=0;ra<relAnchors.length;ra++){
    var rm=(relAnchors[ra].href||'').match(/\/v\/([A-Za-z0-9]+)/);
    if(!rm||rseen[rm[1]]) continue;
    var rimg=relAnchors[ra].querySelector('img');
    if(!rimg) continue;
    rseen[rm[1]]=1;
    related.push({code:rm[1],title:(rimg.alt||rm[1]),thumb:rimg.getAttribute('data-src')||rimg.src||''});
    if(related.length>=12) break;
  }
  // 官方评论区：只提取当前视频详情页自身的评论（按详情页 DOM 提取，不缓存不串）；
  // JavDB 详情页短评/评论（Bulma media 结构，兼容多种类名）
  var comments=[],cseen={};
  var cNodes=document.querySelectorAll(
    '.review-item,.comment-item,#reviews .media,.reviews .media,' +
    '.review-list .media,article.media,.message.review');
  for(var ci=0;ci<cNodes.length;ci++){
    var cn=cNodes[ci];
    // 含其他视频链接的节点是相关推荐卡片，不是本视频评论，跳过防串
    if(cn.querySelector('a[href*="/v/"]')) continue;
    var ctext=(cn.innerText||'').replace(/\s+/g,' ').trim();
    if(ctext.length<4) continue;
    var userEl=cn.querySelector('a[href*="/users/"],.review-user,.comment-user,strong');
    var user=userEl?(userEl.innerText||'').replace(/\s+/g,' ').trim():'';
    var timeEl=cn.querySelector('time,.review-time,.comment-time,.date');
    var ctime=timeEl?((timeEl.getAttribute&&timeEl.getAttribute('datetime'))||timeEl.innerText||'').trim():'';
    if(!ctime){ var tm=ctext.match(/20\d{2}[-/]\d{1,2}[-/]\d{1,2}( \d{1,2}:\d{2})?/); ctime=tm?tm[0]:''; }
    var stars=(ctext.match(/★/g)||[]).length;
    var ratingEl=cn.querySelector('.rating,.score,[class*="star"]');
    var rating=stars>0?('★'.repeat(stars)):
      (ratingEl?(ratingEl.innerText||'').replace(/\s+/g,' ').trim().slice(0,12):'');
    var paras=cn.querySelectorAll('p,.content,.review-content,.comment-content');
    var content='';
    for(var pi=0;pi<paras.length;pi++){
      var pt=(paras[pi].innerText||'').replace(/\s+/g,' ').trim();
      if(pt.length>content.length) content=pt;
    }
    if(!content) content=ctext;
    if(user&&content.indexOf(user)===0) content=content.slice(user.length).trim();
    if(content.length<2||content.length>600) content=content.slice(0,600);
    var ckey=user+'|'+content.slice(0,40);
    if(cseen[ckey]) continue;
    cseen[ckey]=1;
    comments.push({user:user||'JavDB 用户',time:ctime,content:content,rating:rating});
    if(comments.length>=30) break;
  }
  var bodyText=document.body?document.body.innerText:'';
  var dateM=bodyText.match(/(20\d{2})[-/](\d{1,2})[-/](\d{1,2})/);
  return JSON.stringify({
    title:(h1?h1.innerText.trim():'')||meta('og:title')||document.title||'',
    cover:meta('og:image'),info:info,genres:genres.slice(0,12),
    actresses:actresses.slice(0,8),streams:streams.sort(function(x,y){return (y.indexOf('.m3u8')>=0?1:0)-(x.indexOf('.m3u8')>=0?1:0);}),magnets:magnets,sources:sources,images:images,related:related,
    comments:comments,
    releaseDate:dateM?dateM[0]:''
  });
})()
""".trimIndent()

/**
 * LTX 真实总页数（2026-12-17 实测官网 JS）：官网分页是页面内状态，
 * URL 的 ?page= 参数被忽略（旧逻辑每页都提取到第 1 页内容、总页数
 * 在邻近页链接间跳动 10/10、3/3、5/5）；官网分页器每页 60 条
 * （JS lI=60，SSR 只露 24 条 SEO 条目，此前 24 条/383 页为误算），
 * App 显示与官网底层一致：每页 60 条、总页数取官网分页器
 * 「第 X / Y 页」（全量约 9197 条 -> 154 页，总数随官网更新），
 * 并缓存沿用不再靠邻近页链接猜。返回 (maxPage, totalCount)。
 */
private fun ltxTotalPages(
    config: ExtSiteConfig, categoryPath: String, keyword: String?,
    json: JSONObject, fallbackMax: Int
): Pair<Int, Int> {
    if (config.siteId != "ltxlib_dpdns") return fallbackMax to json.optInt("totalFiltered", 0)
    val filtered = json.optInt("totalFiltered", 0)
    val all = json.optInt("totalAll", 0)
    val total = when {
        filtered > 0 -> filtered
        keyword == null && categoryPath == "/" -> all
        else -> 0
    }
    val pagerTotal = json.optInt("pagerTotal", 0)
    if (pagerTotal > 0) return pagerTotal to total
    if (total > 0) return (total + 59) / 60 to total
    return fallbackMax to 0
}

/**
 * LTX 跳页：驱动官网分页器（跳页表单/页码按钮/上一页下一页），
 * 不整页重载 SPA，翻页只走一次官网列表查询。返回状态字符串。
 */
private fun ltxJumpJs(target: Int): String = """
(function(){
  var pager=document.querySelector('.main-pager');
  if(!pager) return 'nopager';
  var curEl=pager.querySelector('[aria-current="page"]');
  var cur=curEl?parseInt((curEl.innerText||'').trim(),10):0;
  if(cur===$target) return 'same';
  var form=pager.querySelector('form.pager-jump');
  var input=form?form.querySelector('input'):null;
  if(form&&input){
    var setter=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;
    setter.call(input,'$target');
    input.dispatchEvent(new Event('input',{bubbles:true}));
    if(form.requestSubmit) form.requestSubmit();
    else form.dispatchEvent(new Event('submit',{bubbles:true,cancelable:true}));
    return 'jump';
  }
  var btns=pager.querySelectorAll('button');
  for(var i=0;i<btns.length;i++){
    if((btns[i].innerText||'').trim()==='$target'&&!btns[i].disabled){
      btns[i].click(); return 'click';
    }
  }
  var wantNext=$target>cur;
  for(var j=0;j<btns.length;j++){
    var label=btns[j].getAttribute('aria-label')||'';
    if(!btns[j].disabled&&((wantNext&&/下一页|next/i.test(label))||
      (!wantNext&&/上一页|prev/i.test(label)))){
      btns[j].click(); return wantNext?'next':'prev';
    }
  }
  return 'nobtn';
})()
""".trimIndent()

/** 封面预取：列表/下一页封面提前入 Coil 缓存，翻页封面秒出不空白。 */
private fun prefetchCovers(context: Context, videos: List<Video>, referer: String) {
    val loader = context.imageLoader
    videos.take(24).forEach { v ->
        val url = v.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return@forEach
        loader.enqueue(
            ImageRequest.Builder(context).data(url)
                .setHeader("Referer", referer)
                .setHeader("User-Agent", EXT_UA)
                .size(512, 336)
                .build()
        )
        // 无 Referer 变体（签名封面站带 Referer 反而 403）
        loader.enqueue(
            ImageRequest.Builder(context).data(url)
                .setHeader("User-Agent", EXT_UA)
                .size(512, 336)
                .build()
        )
    }
}

private fun genericListJs(config: ExtSiteConfig): String {
    // 必须先转义反斜杠：JS 字符串里 "\d" 会被吞成 "d"，放松/SupJav 等
    // linkRegex 含 \d 的站点详情链接全部匹配不上（放松列表为空根因）
    val pattern = config.linkRegex.replace("\\", "\\\\").replace("/", "\\/")
    return """
(function(){
  var seen={}, out=[];
  var re=new RegExp("$pattern","i");
  var junk=['中字可播放','terms','privacy','support','pornstars','categories','popular scenes','真人视讯','item-collection-order','免费和高级用户','sod','2024','一本道','censored','uncensored','amateur','premium','login','sign up','home','首页','首頁','全部','更多','查看更多','热门','熱門','最新','排行榜','女优','女優','类别','類別','制作商','片商'];
  function thumbOf(img,node){
    var cands=[];
    if(img){
      cands.push(img.getAttribute('data-original'),img.getAttribute('data-src'),
        img.getAttribute('data-lazy-src'),img.getAttribute('data-webp'),
        (img.getAttribute('srcset')||'').split(',')[0].trim().split(' ')[0],
        (img.getAttribute('data-srcset')||'').split(',')[0].trim().split(' ')[0],
        img.src);
    }
    if(node){
      var v=node.querySelector('video');
      if(v) cands.push(v.getAttribute('poster'),v.getAttribute('data-src'));
      var bg=node.querySelector('[style*="background-image"]');
      if(bg){ var bm=(bg.getAttribute('style')||'').match(/url\(["']?([^"')]+)/); if(bm) cands.push(bm[1]); }
    }
    for(var i=0;i<cands.length;i++){
      var u=(cands[i]||'').trim();
      if(!u||u.indexOf('data:')===0) continue;
      if(/logo|icon|avatar|no_image|placeholder|blank\.gif|sprite|loading|lazy|default-cover/.test(u)) continue;
      if(u.indexOf('//')===0) u='https:'+u;
      return u;
    }
    return '';
  }
  var anchors=document.querySelectorAll('a[href]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i];
    var m=(a.href||'').match(re);
    if(!m||seen[m[1]]) continue;
    // 爬到卡片容器：祖先内不同详情链接 >1 说明已到列表容器，停在上一层
    var node=a, card=a;
    for(var d=0;d<5&&node.parentElement;d++){
      node=node.parentElement;
      var links=node.querySelectorAll('a[href]'), ids={};
      for(var q=0;q<links.length;q++){ var mm=(links[q].href||'').match(re); if(mm) ids[mm[1]]=1; }
      if(Object.keys(ids).length>1) break;
      card=node;
    }
    var img=card.querySelector('img')||a.querySelector('img');
    var heading=card.querySelector('h1,h2,h3,h4,.title,.video-title');
    var title=(a.getAttribute('title')||'').trim()||(img&&img.alt?img.alt.trim():'')
      ||(heading?(heading.innerText||'').trim():'');
    if(!title){
      var lines=(card.innerText||'').split('\n').map(function(x){return x.trim();})
        .filter(function(x){
          return x.length>2&&!/^\d{1,2}:\d{2}(:\d{2})?$/.test(x)
            &&!/^\d{4}[-/]\d{1,2}[-/]\d{1,2}$/.test(x)
            &&!/^[\d,.]+[KkMm万萬]?$/.test(x)&&!/^(HD|4K|720P|1080P|中字|字幕)$/i.test(x);
        });
      lines.sort(function(x,y){return y.length-x.length;});
      title=lines.length?lines[0]:'';
    }
    title=title.replace(/\s+/g,' ').trim();
    var lt=title.toLowerCase();
    if(title.length<3||junk.indexOf(lt)>=0||lt.indexOf('visit our other')===0
      ||lt.indexOf('#')===0||lt.indexOf('censoreduncensored')>=0) continue;
    var thumb=thumbOf(img,card);
    // 懒加载未出图时不再整条丢弃（Jable 等条数过少的主因）：
    // 标题像真实条目就保留，封面用占位；无封面且标题短才视为导航垃圾
    var codeLike=/[A-Za-z]{2,}-?\d{2,}/.test(title);
    if(!thumb&&!codeLike&&title.length<10) continue;
    seen[m[1]]=1;
    var durM=(card.innerText||'').match(/\b\d{1,2}:\d{2}(:\d{2})?\b/);
    out.push({code:m[1],title:title,thumb:thumb,href:a.href,duration:durM?durM[0]:''});
    if(out.length>=120) break;
  }
  var maxPage=1;
  // 全量总数：LTX 首页「全部 9179 已确认…」/通用「共X条」/JSON total，
  // 分页链接只露邻近几页时靠总数算真实总页数（原显示第2/3页的根因）
  var bodyText=(document.body?document.body.innerText:'')||'';
  function numOf(x){return parseInt((x||'').replace(/,/g,''),10)||0;}
  var totalAll=0,totalFiltered=0;
  var mAll=bodyText.match(/全部\s*([\d,]{3,})/);
  if(mAll) totalAll=numOf(mAll[1]);
  var mF=bodyText.match(/共\s*([\d,]+)\s*(?:条|部|个|件)/)
    ||bodyText.match(/([\d,]+)\s*(?:条结果|部影片|个资源|条资源)/);
  if(mF) totalFiltered=numOf(mF[1]);
  if(!totalFiltered){
    var mJ=document.documentElement.innerHTML.match(/"total(?:Count)?"\s*:\s*(\d{2,})/);
    if(mJ) totalFiltered=parseInt(mJ[1],10)||0;
  }
  var thumbCount=0;
  for(var ti=0;ti<out.length;ti++){ if(out[ti].thumb) thumbCount++; }
  var pageLinks=document.querySelectorAll('a[href*="page"],.pagination a[href],nav a[href],a[rel="next"],a[rel="prev"]');
  var nextHref='',prevHref='';
  for(var j=0;j<pageLinks.length;j++){
    var pl=pageLinks[j], href=pl.href||'';
    var pm=href.match(/page[=\/](\d+)/)||href.match(/\/(\d+)\/?(?:\?[^/]*)?$/);
    if(pm) maxPage=Math.max(maxPage,parseInt(pm[1],10));
    var ptxt=(pl.innerText||pl.getAttribute('aria-label')||pl.title||'').replace(/\s+/g,' ').trim();
    var rel=(pl.getAttribute('rel')||'').toLowerCase();
    if(!nextHref&&(rel==='next'||/^(下一页|下一頁|下页|next|›|»|>|→)$/i.test(ptxt))) nextHref=href;
    if(!prevHref&&(rel==='prev'||/^(上一页|上一頁|上页|prev|previous|‹|«|<|←)$/i.test(ptxt))) prevHref=href;
    if(/^(尾页|尾頁|末页|末頁|last)$/i.test(ptxt)&&pm) maxPage=Math.max(maxPage,parseInt(pm[1],10));
  }
  // 原站导航分类（Jable 等 WebView 站运行时提取，供栏目 chips/其他页）
  var cats=[], catSeen={};
  var navLinks=document.querySelectorAll('a[href]');
  // JavRate 官网导航（最新更新/无码A片/日本A片/国产AV/AV女优/A片厂商/
  // 分类找片/最多人看/中文字幕/无码破解）：路径不一定含 category/tag，
  // 按官网导航名运行时提取真实路径，不编造 slug
  var javrateNav={'最新更新':1,'無碼A片':1,'无码A片':1,'日本A片':1,'國產AV':1,
    '国产AV':1,'AV女優':1,'AV女优':1,'A片廠商':1,'A片厂商':1,'分類找片':1,
    '分类找片':1,'最多人看':1,'中文字幕':1,'無碼破解':1,'无码破解':1,
    '有碼A片':1,'有码A片':1};
  var isJavRate=${if (config.siteId == "javrate_com") "true" else "false"};
  for(var k=0;k<navLinks.length;k++){
    var na=navLinks[k], nhref=na.href||'', nname=(na.innerText||'').replace(/\s+/g,' ').trim();
    if(nname.length<2||nname.length>16) continue;
    var javrateCat=isJavRate&&javrateNav[nname]&&nhref.indexOf(location.host)>=0;
    if(!javrateCat&&junk.indexOf(nname.toLowerCase())>=0) continue;
    if(!javrateCat&&!/\/(categories|category|tags?|genres?|models|actresses|star|series|channels?|makers?|latest-updates|most-popular|top-rated|uncensored|censored|chinese-subtitle)\//.test(nhref)) continue;
    var path=nhref.replace(/^https?:\/\/[^/]+/,'');
    if(!path||path==='/'||catSeen[path]) continue;
    catSeen[path]=1;
    cats.push({name:nname,path:path});
    if(cats.length>=40) break;
  }
  // 官网分页器状态（LTX .main-pager「第 X / Y 页」）：总页数以官网为准，
  // 不再靠邻近页链接猜（旧逻辑总页数在 10/10、3/3、5/5 间跳动）
  var pagerCurrent=0,pagerTotal=0;
  var pagerEl=document.querySelector('.main-pager');
  if(pagerEl){
    var curEl=pagerEl.querySelector('[aria-current="page"]');
    if(curEl) pagerCurrent=parseInt((curEl.innerText||'').trim(),10)||0;
    var sumM=(pagerEl.innerText||'').match(/(\d+)\s*\/\s*(\d+)/);
    if(sumM){ if(!pagerCurrent) pagerCurrent=parseInt(sumM[1],10)||0;
      pagerTotal=parseInt(sumM[2],10)||0; }
  }
  var challenge=!!document.querySelector('#challenge-form,.cf-turnstile,iframe[src*="challenges.cloudflare.com"],script[src*="challenge-platform"]')
    ||/just a moment|verify you are human|checking your browser/i.test((document.title||'')+' '+bodyText.slice(0,2000))
    ||bodyText.indexOf('确认您是真人')>=0||bodyText.indexOf('正在验证')>=0;
  return JSON.stringify({items:out,maxPage:maxPage,totalAll:totalAll,totalFiltered:totalFiltered,thumbCount:thumbCount,pagerCurrent:pagerCurrent,pagerTotal:pagerTotal,title:document.title||'',challenge:challenge,cats:cats,href:location.href,nextHref:nextHref,prevHref:prevHref});
})()
""".trimIndent()
}

private suspend fun WebView.evalJsExt(js: String): String? =
    // 单次超时：跳转/CF 重定向时回调迟迟不回，不能堵住轮询 deadline
    withTimeoutOrNull(2_000) {
        suspendCancellableCoroutine { cont ->
            evaluateJavascript(js) { value -> if (cont.isActive) cont.resume(value) }
        }
    }

/**
 * 隐藏提取 WebView 统一配置：恢复 v1.2.5 不拦截提取路径。
 * v1.2.8 关图片/拦截图片媒体/停载导致 CF 验证卡住（MissAV 真机确认，
 * JavDock/SupJav 同源失败），全部 WebView 提取站不再拦截任何资源。
 */
@SuppressLint("SetJavaScriptEnabled")
private fun configureExtWebView(wv: WebView) {
    wv.settings.javaScriptEnabled = true
    wv.settings.domStorageEnabled = true
    wv.settings.mediaPlaybackRequiresUserGesture = false
    wv.settings.loadsImagesAutomatically = true
    wv.settings.blockNetworkImage = false
    wv.settings.userAgentString = alignedWebViewUa(wv.context)
    CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
    wv.webChromeClient = WebChromeClient()
    wv.webViewClient = WebViewClient()
}

private fun unwrapJsJsonExt(raw: String?): JSONObject? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return try {
        val inner = JSONObject("{\"v\":$raw}").optString("v")
        if (inner.isBlank()) null else JSONObject(inner)
    } catch (e: Exception) {
        try { JSONObject(raw) } catch (e2: Exception) { null }
    }
}


/**
 * DMM 预览截图长图（LTX 官网 ShotGallery 同源拼法）：番号 -> pics.dmm.co.jp
 * {prefix}{番号小写}{数字补5位}pl.jpg，逐候选 HEAD 验证 200 后取首个。
 */
private fun dmmSheetUrl(code: String): String? {
    val m = Regex("""^([A-Za-z]+)-?(\d+)$""").find(code.trim()) ?: return null
    val letters = m.groupValues[1].lowercase()
    val digits = m.groupValues[2].padStart(5, '0')
    for (prefix in listOf("", "1", "118")) {
        val id = "$prefix$letters$digits"
        val url = "https://pics.dmm.co.jp/digital/video/$id/${id}pl.jpg"
        try {
            val req = Request.Builder().url(url).head()
                .header("User-Agent", EXT_UA).build()
            getOkHttpClient().newCall(req).execute().use { resp ->
                if (resp.isSuccessful) return url
            }
        } catch (e: Exception) { /* 试下一候选 */ }
    }
    return null
}

/** 跨源自动播放：无流站源按番号到可播站源搜索匹配。返回 (来源站名, stream, referer)。 */
private fun crossSourceStream(code: String, excludeSiteId: String): Triple<String, String, String>? {
    val norm = code.lowercase().replace("-", "").replace("_", "")
    fun matches(title: String): Boolean =
        title.lowercase().replace("-", "").replace("_", "").replace(" ", "").contains(norm)
    // 1) 123AV 直连搜索 + embed 解析
    if (excludeSiteId != "123av") {
        try {
            val enc = URLEncoder.encode(code, "UTF-8")
            val html = fetchHtml("https://123av.com/cn/search?keyword=$enc")
            if (html != null) {
                val doc = Jsoup.parse(html, "https://123av.com")
                for (card in doc.select("div.card")) {
                    val a = card.selectFirst("a[href*=/v/]") ?: continue
                    val title = card.selectFirst(".card__title")?.text() ?: a.text()
                    if (!matches(title)) continue
                    val vid = Regex("""/v/([^/?#]+)""").find(a.absUrl("href"))?.groupValues?.get(1)
                        ?: continue
                    val detailHtml = fetchHtml("https://123av.com/cn/v/$vid") ?: continue
                    val embed = Regex("""https?://[^"'\\ ]+/e/[A-Za-z0-9]+[^"'\\ ]*""")
                        .find(detailHtml.replace("\\/", "/"))?.value ?: continue
                    val origin = Regex("""(https?://[^/]+)""").find(embed)?.groupValues?.get(1)
                        ?: continue
                    val hash = Regex("""/e/([A-Za-z0-9]+)""").find(embed)?.groupValues?.get(1)
                        ?: continue
                    val streamJson = fetchHtml("$origin/stream?id=$hash", referer = embed)
                        ?: continue
                    val stream = Regex(""""stream"\s*:\s*"([^"]+)"""")
                        .find(streamJson)?.groupValues?.get(1)?.replace("\\/", "/")
                    if (!stream.isNullOrBlank()) return Triple("123AV", stream, embed)
                }
            }
        } catch (e: Exception) { /* 继续下一站源 */ }
    }
    // 2) aplovesoon / hohoj 直连搜索
    for (cfg in listOf(APLOVESOON_CONFIG, HOHOJ_CONFIG)) {
        if (cfg.siteId == excludeSiteId) continue
        try {
            val url = extListUrl(cfg, cfg.categories[0], code, 1)
            val html = fetchHtml(url) ?: continue
            val (list, _) = if (cfg.kind == ExtSiteKind.APLOVESOON) {
                parseAplovesoonList(html, cfg.siteId)
            } else parseHohojList(html, cfg.siteId)
            val hit = list.firstOrNull { matches(it.title) } ?: continue
            val rawId = hit.id.removePrefix("${cfg.siteId}:")
            val detailUrl = if (cfg.kind == ExtSiteKind.APLOVESOON) {
                "${cfg.baseUrl}/videos/$rawId/"
            } else "${cfg.baseUrl}/video?id=$rawId"
            val detailHtml = fetchHtml(detailUrl) ?: continue
            val detail = if (cfg.kind == ExtSiteKind.APLOVESOON) {
                parseAplovesoonDetail(detailHtml, hit)
            } else parseHohojDetail(detailHtml, hit, cfg.baseUrl)
            if (!detail.stream.isNullOrBlank()) {
                return Triple(cfg.titleMain + cfg.titleAccent, detail.stream, detailUrl)
            }
        } catch (e: Exception) { /* 继续 */ }
    }
    // 3) 其余可直连站点逐站搜索（全站找寻，无需用户切换）
    val genericConfigs = listOf(
        MJV_CONFIG, JAVCHU_CONFIG, KISSJAV_CONFIG, KANAV_CONFIG,
        JAV777_CONFIG, PLAYAV_CONFIG, PORN87_CONFIG, SOMEAV_CONFIG,
        DFJAV_CONFIG, VJ69_CONFIG, ROUVOD_CONFIG, JAVMOST_CONFIG,
        JAVGURU_CONFIG, COSPLAYTELE_CONFIG, COSER_CONFIG
    )
    for (cfg in genericConfigs) {
        if (cfg.siteId == excludeSiteId || cfg.searchPath.isBlank()) continue
        try {
            val url = extListUrl(cfg, cfg.categories[0], code, 1)
            val html = fetchHtml(url) ?: continue
            val (list, _) = parseGenericList(html, cfg)
            val hit = list.firstOrNull { matches(it.title) } ?: continue
            val rawId = hit.id.removePrefix("${cfg.siteId}:")
            val detailUrl = extDetailUrl(cfg, rawId)
            val detailHtml = fetchHtml(detailUrl) ?: continue
            val detail = parseGenericDetail(detailHtml, hit, cfg, detailUrl)
            if (!detail.stream.isNullOrBlank()) {
                return Triple(cfg.titleMain + cfg.titleAccent, detail.stream, detailUrl)
            }
            for (source in detail.sources) {
                val found = resolveEmbedStream(source.embedUrl, detailUrl)
                if (found != null) {
                    return Triple(cfg.titleMain + cfg.titleAccent, found.first, found.second)
                }
            }
        } catch (e: Exception) { /* 继续下一站 */ }
    }
    return null
}

private fun extractCode(title: String): String? =
    Regex("""(?i)\b([A-Z]{2,6}-?\d{2,5})\b""").find(title)?.groupValues?.get(1)
        ?: Regex("""(?i)\b(FC2-?PPV-?\d+)\b""").find(title)?.groupValues?.get(1)


/**
 * 全站统一搜索弹窗（与 123AV 主站截图格式一致）：「搜索视频」标题+关闭钮、
 * 玻璃搜索框、搜索历史（计数/清空/历史 chips 点按搜索）。所有外部站点共用。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SiteSearchDialog(
    siteName: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val history = SearchHistoryManager.searchHistory
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .glassCard(28.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "搜索视频",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp).glassCircle()
                ) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth()
                    .glassSurface(RoundedCornerShape(28.dp))
            ) {
                TextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            "输入关键词搜索 $siteName…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    },
                    leadingIcon = {
                        Box(
                            modifier = Modifier.size(40.dp).glassCircle(tint = GlassColors.Accent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Search, contentDescription = "搜索",
                                tint = Color.White, modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { onQueryChange("") },
                                modifier = Modifier.size(36.dp).glassCircle()
                            ) {
                                Icon(
                                    Icons.Default.Clear, contentDescription = "清除",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onSearch = { if (query.isNotBlank()) onSearch(query.trim()) }
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (history.isNotEmpty() && query.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.History, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "搜索历史",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Box(
                            modifier = Modifier.glassCapsule(selected = true)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${history.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.height(32.dp).glassCapsule()
                            .clickable { SearchHistoryManager.clearSearchHistory() }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.DeleteSweep, contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "清空",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 3
                ) {
                    history.take(12).forEach { item ->
                        Row(
                            modifier = Modifier.height(34.dp).glassCapsule()
                                .clickable { onSearch(item) }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.History, contentDescription = null,
                                tint = GlassColors.Accent, modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            GlassChip(
                text = "搜索", selected = true,
                onClick = { if (query.isNotBlank()) onSearch(query.trim()) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ExternalSiteScreen(config: ExtSiteConfig) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showWebFallback by remember(config.siteId) { mutableStateOf(false) }
    var webFallbackUrl by remember(config.siteId) { mutableStateOf(config.baseUrl) }
    if (showWebFallback) {
        ExternalWebScreen(
            title = config.titleMain + config.titleAccent,
            url = webFallbackUrl,
            onBack = { showWebFallback = false }
        )
        return
    }

    var webView by remember(config.siteId) { mutableStateOf<WebView?>(null) }
    var category by remember(config.siteId) {
        val pendingPath = ExtCategoryTrigger.consume(config.siteId)
        mutableStateOf(
            config.categories.firstOrNull { it.path == pendingPath }
                ?: pendingPath?.let { ExtCategory(it, it) }
                ?: config.categories[0]
        )
    }
    var page by remember(config.siteId) { mutableIntStateOf(1) }
    var totalPages by remember(config.siteId) { mutableIntStateOf(1) }
    var totalCount by remember(config.siteId) { mutableIntStateOf(0) }
    // 已知总页数（按分类/搜索记）：某页没解析到总数时沿用，不回退成
    // 第 X/X 页（LTX 真机总页数跳动根因之一）
    var knownTotalKey by remember(config.siteId) { mutableStateOf("") }
    var knownTotalPages by remember(config.siteId) { mutableIntStateOf(0) }
    var knownTotalCount by remember(config.siteId) { mutableIntStateOf(0) }
    // 翻页/切分类滚回顶部：旧逻辑保留滚动位置，翻页后最上面仍是旧资源
    val gridState = rememberLazyGridState()
    // 自定义备用地址（LTX 无真实镜像时用户自填新镜像，持久化）
    var customMirror by remember(config.siteId) {
        val saved = context.getSharedPreferences("ext_mirrors", Context.MODE_PRIVATE)
            .getString(config.siteId, null)
        if (!saved.isNullOrBlank()) MirrorOverride.map[config.siteId] = saved
        mutableStateOf(saved ?: "")
    }
    var mirrorDialogOpen by remember(config.siteId) { mutableStateOf(false) }
    // CF 验证卡住时把隐藏提取 WebView 切可见，用户完成验证后自动继续提取
    var verifyVisible by remember(config.siteId) { mutableStateOf(false) }
    var verifyDismissed by remember(config.siteId) { mutableStateOf(false) }
    // 官网下一页真实 href（XMoreX/JavRate 首页 ?page= 可能被忽略，
    // 翻页按官网分页链接走，不猜参数）；key=分类|搜索|页码
    val nextHrefByPage = remember(config.siteId) { mutableMapOf<String, String>() }
    var videos by remember(config.siteId) { mutableStateOf<List<Video>>(emptyList()) }
    var isLoading by remember(config.siteId) { mutableStateOf(true) }
    var statusText by remember(config.siteId) { mutableStateOf("正在加载…") }
    var errorText by remember(config.siteId) { mutableStateOf<String?>(null) }
    var searchOpen by remember(config.siteId) { mutableStateOf(false) }
    var searchQuery by remember(config.siteId) { mutableStateOf("") }
    var searchKeyword by remember(config.siteId) { mutableStateOf<String?>(null) }
    LaunchedEffect(page, category, searchKeyword) {
        runCatching { gridState.scrollToItem(0) }
    }
    var resolving by remember(config.siteId) { mutableStateOf(false) }
    var javdbDetail by remember(config.siteId) { mutableStateOf<Pair<Video, ExtDetail>?>(null) }
    var gallery by remember(config.siteId) { mutableStateOf<Pair<List<String>, Int>?>(null) }
    var loadJob by remember(config.siteId) { mutableStateOf<Job?>(null) }
    // JavDB 已登录账号名（官网登录后检测保存，主页显示确认登录）
    var javdbAccount by remember(config.siteId) {
        mutableStateOf(JavDbAccountStore.name(context))
    }
    LaunchedEffect(showWebFallback) {
        if (!showWebFallback) javdbAccount = JavDbAccountStore.name(context)
    }

    var preloadJob by remember(config.siteId) { mutableStateOf<Job?>(null) }

    fun parseExtItems(json: JSONObject): List<Video> {
        val items = json.optJSONArray("items") ?: return emptyList()
        val list = mutableListOf<Video>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val code = o.optString("code")
            if (code.isBlank()) continue
            list.add(
                Video(
                    id = "${config.siteId}:$code",
                    title = o.optString("title").ifBlank { code },
                    duration = o.optString("duration"),
                    thumbnailUrl = o.optString("thumb").takeIf { it.isNotBlank() },
                    playable = o.optBoolean("playable")
                )
            )
        }
        return list
    }

    /**
     * LTX 按官网分页提取：官网默认瀑布流无分页器，先切分页模式；
     * 已在同一分类/搜索页时只点分页器跳页（一次官网查询，不整页重载），
     * 只接受分页器当前页==目标页且首条稳定的结果，杜绝翻页仍是第 1 页。
     */
    suspend fun extractLtxPage(wv: WebView, base: String, target: Int): JSONObject? {
        fun sameBase(url: String): Boolean {
            if (url.isBlank()) return false
            val a = android.net.Uri.parse(url)
            val b = android.net.Uri.parse(base)
            if (a.host != b.host || (a.path ?: "/") != (b.path ?: "/")) return false
            val names = (a.queryParameterNames + b.queryParameterNames)
            return names.all { a.getQueryParameter(it) == b.getQueryParameter(it) }
        }
        if (!sameBase(wv.url ?: "")) {
            wv.loadUrl(base)
            // 压缩包修复合并：loadUrl() 是异步的，过早读取 DOM 会拿到
            // 上一页仍留在 WebView 中的列表，出现页码变化但资源不变。
            // 给新页面留出导航/首屏渲染时间，再进入分页器轮询。
            delay(1_200)
        }
        val deadline = System.currentTimeMillis() + 30_000
        var lastJumpAt = 0L
        var prefSet = false
        var best: JSONObject? = null
        var lastFirstCode = ""
        var stableFirst = 0
        while (System.currentTimeMillis() < deadline) {
            delay(250)
            wv.evalJsExt(
                "(function(){var imgs=document.querySelectorAll('img');" +
                    "for(var j=0;j<imgs.length;j++){imgs[j].loading='eager';" +
                    "var ds=imgs[j].getAttribute('data-src')||imgs[j].getAttribute('data-original');" +
                    "if(ds&&(!imgs[j].src||imgs[j].src.indexOf('data:')===0))imgs[j].src=ds;}" +
                    "return 'ok';})()"
            )
            val json = unwrapJsJsonExt(wv.evalJsExt(genericListJs(config))) ?: continue
            val items = json.optJSONArray("items")
            val count = items?.length() ?: 0
            if (count > (best?.optJSONArray("items")?.length() ?: 0)) best = json
            val pagerCurrent = json.optInt("pagerCurrent", 0)
            val pagerTotal = json.optInt("pagerTotal", 0)
            if (pagerTotal == 0 && count >= 12 && !prefSet) {
                // 官网默认瀑布流：切分页模式后重载，分页器才出现
                prefSet = true
                wv.evalJsExt(
                    "(function(){try{var p=JSON.parse(localStorage.getItem('ltx.prefs')||'{}');" +
                        "if(p.browseMode!=='pagination'){p.browseMode='pagination';" +
                        "localStorage.setItem('ltx.prefs',JSON.stringify(p));location.reload();" +
                        "return 'set';}return 'ok';}catch(e){return 'err';}})()"
                )
                continue
            }
            val firstCode = items?.optJSONObject(0)?.optString("code") ?: ""
            if (pagerCurrent == target && count >= 12 && firstCode.isNotBlank()) {
                if (firstCode == lastFirstCode) stableFirst++ else stableFirst = 0
                lastFirstCode = firstCode
                if (stableFirst >= 1) return json
            } else {
                stableFirst = 0
                lastFirstCode = ""
                if (pagerCurrent in 1..Int.MAX_VALUE && pagerCurrent != target &&
                    System.currentTimeMillis() - lastJumpAt > 1_500
                ) {
                    lastJumpAt = System.currentTimeMillis()
                    wv.evalJsExt(ltxJumpJs(target))
                }
            }
        }
        return best?.takeIf { it.optInt("pagerCurrent", 0) == target }
    }

    fun preloadNextPage() {
        // JavDB + WebView 站（JavDock 等卡验证慢）+ 无限臀山直连：
        // 后台预加载下一页入缓存，翻页秒开
        if ((config.kind != ExtSiteKind.JAVDB && !config.useWebViewExtract &&
                config.siteId != "wuxiants_com") ||
            (searchKeyword != null && config.siteId != "ltxlib_dpdns")
        ) return
        if (page >= totalPages) return
        val nextUrl = extListUrl(config, category, searchKeyword, page + 1)
        if (ExtListCache.get(nextUrl) != null) return
        preloadJob?.cancel()
        if (config.siteId == "ltxlib_dpdns") {
            // LTX 下一页预加载：后台 WebView 点官网分页器跳到下一页入缓存
            // （旧逻辑 loadUrl ?page=N 被官网忽略，缓存里全是第 1 页内容）
            val targetPage = page + 1
            val cat = category
            val kw = searchKeyword
            preloadJob = scope.launch {
                delay(600)
                val wv = WebView(context)
                try {
                    configureExtWebView(wv)
                    val base = extListUrl(config, cat, kw, 1)
                    val json = extractLtxPage(wv, base, targetPage)
                    if (json != null) {
                        val list = parseExtItems(json)
                        if (list.isNotEmpty()) {
                            val (mp, tc) = ltxTotalPages(
                                config, cat.path, kw, json, targetPage
                            )
                            ExtListCache.put(nextUrl, list, mp, tc)
                            prefetchCovers(context, list, config.baseUrl + "/")
                        }
                    }
                } catch (e: Exception) {
                    // 预加载失败不影响当前页
                } finally {
                    runCatching { wv.destroy() }
                }
            }
            return
        }
        if (!config.useWebViewExtract && config.kind != ExtSiteKind.JAVDB) {
            // 直连站（无限臀山）：后台抓下一页解析入缓存，不占 WebView
            preloadJob = scope.launch {
                try {
                    val parsed = withContext(Dispatchers.IO) {
                        fetchHtml(nextUrl)?.let { parseGenericList(it, config) }
                    }
                    if (parsed != null && parsed.first.isNotEmpty()) {
                        ExtListCache.put(nextUrl, parsed.first, parsed.second)
                    }
                } catch (e: Exception) {
                    // 预加载失败不影响当前页
                }
            }
            return
        }
        // WebView 提取站禁用第二 WebView 预加载：共享 Cookie 干扰 CF
        // clearance 是 v1.2.8 回归次因，恢复单 WebView 串行提取
        if (config.useWebViewExtract) return
        preloadJob = scope.launch {
            delay(600)
            val wv = WebView(context)
            try {
                configureExtWebView(wv)
                wv.loadUrl(nextUrl)
                val deadline = System.currentTimeMillis() + 20_000
                while (System.currentTimeMillis() < deadline) {
                    delay(350)
                    val json = unwrapJsJsonExt(
                        wv.evalJsExt(
                            if (config.kind == ExtSiteKind.JAVDB) JAVDB_LIST_JS
                            else genericListJs(config)
                        )
                    ) ?: continue
                    val items = json.optJSONArray("items") ?: continue
                    if (items.length() < 8) continue
                    val list = mutableListOf<Video>()
                    for (i in 0 until items.length()) {
                        val o = items.optJSONObject(i) ?: continue
                        val code = o.optString("code")
                        if (code.isBlank()) continue
                        list.add(Video(
                            id = "${config.siteId}:$code",
                            title = o.optString("title").ifBlank { code },
                            duration = o.optString("duration"),
                            thumbnailUrl = o.optString("thumb").takeIf { it.isNotBlank() },
                            playable = o.optBoolean("playable")
                        ))
                    }
                    if (list.isNotEmpty() &&
                        list.map { it.id } != videos.map { it.id }
                    ) {
                        val (mp, tc) = ltxTotalPages(
                            config, category.path, searchKeyword, json,
                            json.optInt("maxPage", page + 1)
                        )
                        ExtListCache.put(nextUrl, list, mp, tc)
                        prefetchCovers(context, list, config.baseUrl + "/")
                    }
                    break
                }
            } catch (e: Exception) {
                // 预加载失败不影响当前页
            } finally {
                runCatching { wv.destroy() }
            }
        }
    }

    fun applyList(list: List<Video>, maxPage: Int, count: Int = 0) {
        // 总页数稳定：同一分类/搜索内已知总页数不回退（LTX 旧逻辑
        // 某页没解析到总数就显示第 X/X 页）；切分类/搜索才重置
        val totalKey = category.path + "|" + (searchKeyword ?: "")
        if (totalKey != knownTotalKey) {
            knownTotalKey = totalKey
            knownTotalPages = 0
            knownTotalCount = 0
        }
        var resolvedMax = maxPage
        var resolvedCount = count
        run {
            if (resolvedMax <= page && knownTotalPages > page) {
                resolvedMax = knownTotalPages
            }
            if (resolvedCount <= 0 && knownTotalCount > 0) {
                resolvedCount = knownTotalCount
            }
            if (resolvedMax > knownTotalPages) knownTotalPages = resolvedMax
        // 全站全量：官网给出总条数时按本页条数算真实总页数（第 X / XXX 页），
        // 分页链接只露邻近页的站也不再显示假总页数
        if (resolvedCount > 0 && list.isNotEmpty() && page == 1) {
            val byCount = (resolvedCount + list.size - 1) / list.size
            if (byCount > resolvedMax) { resolvedMax = byCount; knownTotalPages = byCount }
        }
            if (resolvedCount > 0) knownTotalCount = resolvedCount
        }
        // 全站排查：官网忽略分页参数时翻页返回与上一页完全相同的内容，
        // 不再把旧资源当新页显示/缓存，停在当前页并提示
        if (page > 1 && list.isNotEmpty() && videos.isNotEmpty() &&
            list.map { it.id } == videos.map { it.id }
        ) {
            ExtListCache.remove(
                extListUrl(config, category, searchKeyword, page)
            )
            page -= 1
            totalPages = page
            isLoading = false
            Toast.makeText(
                context, "该站此栏目无更多分页内容", Toast.LENGTH_SHORT
            ).show()
            return
        }
        ExtListCache.put(
            extListUrl(config, category, searchKeyword, page),
            list, resolvedMax, resolvedCount
        )
        videos = list
        if (resolvedCount > 0) totalCount = resolvedCount
        prefetchCovers(context, list, config.baseUrl + "/")
        // 总页数解析不到但本页条数充足时，允许继续翻页走完全部
        totalPages = if (resolvedMax <= page && list.size >= 12) page + 1
            else resolvedMax.coerceAtLeast(page)
        // 聚合首页无分页（分页参数被官网忽略/404，实测）：封顶 1 页，
        // 分类页分页正常；避免翻页重复显示首页资源
        // LegsJapan /en/girls 单页全量 83 位，无分页
        if (searchKeyword == null && config.siteId == "legsjapan_com") totalPages = 1
        isLoading = false
        errorText = if (list.isEmpty()) "未获取到内容，可切换网页版浏览" else null
        if (list.isNotEmpty()) preloadNextPage()
    }

    fun loadList(force: Boolean = false) {
        preloadJob?.cancel()
        loadJob?.cancel()
        val url = extListUrl(config, category, searchKeyword, page)
        if (!force) {
            ExtListCache.get(url)?.let { (cached, maxPage, count) ->
                applyList(cached, maxPage, count)
                return
            }
        }
        loadJob = scope.launch {
            isLoading = true
            errorText = null
            statusText = if (config.useWebViewExtract) "正在通过站点验证并加载…" else "正在加载…"
            if (config.useWebViewExtract) {
                val wv = webView
                if (wv == null) { isLoading = false; return@launch }
                if (config.siteId == "ltxlib_dpdns") {
                    // LTX 官网分页是页面内状态、?page= 被忽略：复用会话
                    // 点分页器跳页，只接受目标页内容（翻页不再是第 1 页）
                    val base = extListUrl(config, category, searchKeyword, 1)
                    val json = extractLtxPage(wv, base, page)
                    if (json == null) {
                        isLoading = false
                        if (videos.isEmpty()) {
                            errorText = "原生列表加载失败（站点验证未通过或结构变化），可切换网页版浏览"
                        } else {
                            Toast.makeText(
                                context, "加载失败，请重试", Toast.LENGTH_SHORT
                            ).show()
                        }
                        return@launch
                    }
                    json.optJSONArray("cats")?.let { arr ->
                        val cats = (0 until arr.length()).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            val name = o.optString("name")
                            val path = o.optString("path")
                            if (name.isBlank() || path.isBlank()) null
                            else ExtCategory(name, path)
                        }
                        if (cats.isNotEmpty()) {
                            ExtCategoryCache.put(config.siteId, cats)
                        }
                    }
                    val (mp, tc) = ltxTotalPages(
                        config, category.path, searchKeyword, json, page
                    )
                    applyList(parseExtItems(json), mp, tc)
                    return@launch
                }
                // 翻页优先走官网上一页提取到的下一页真实链接
                val navKey = category.path + "|" + (searchKeyword ?: "") + "|" + (page - 1)
                val targetUrl = if (page > 1) {
                    nextHrefByPage[navKey]?.takeIf { it.isNotBlank() } ?: url
                } else url
                val prevIds = videos.map { it.id }
                val prevFirstCode = videos.firstOrNull()?.id
                    ?.substringAfter(":", "")?.lowercase()
                verifyDismissed = false
                verifyVisible = false
                wv.loadUrl(targetUrl)
                val startAt = System.currentTimeMillis()
                var deadline = startAt + 30_000
                var result: JSONObject? = null
                var best: JSONObject? = null
                var stablePolls = 0
                var lastCount = -1
                var retriedSamePage = false
                fun normUrl(u: String) = u.trimEnd('/').lowercase()
                fun navigated(json: JSONObject): Boolean {
                    if (page <= 1 || prevIds.isEmpty()) return true
                    val href = json.optString("href")
                    val cur = wv.url ?: href
                    // 已到达目标页，或 URL 已变化且首条不同（官网重定向改写参数）
                    if (normUrl(cur) == normUrl(targetUrl) ||
                        normUrl(href) == normUrl(targetUrl)) return true
                    val first = json.optJSONArray("items")?.optJSONObject(0)
                        ?.optString("code")?.lowercase()
                    return first != null && first != prevFirstCode &&
                        normUrl(cur) != normUrl(extListUrl(config, category, searchKeyword, page - 1))
                }
                while (System.currentTimeMillis() < deadline) {
                    // 轮询 350ms（原 WebView 站 700ms）：JavDock 等卡验证站提速
                    delay(350)
                    // 年龄门/进入按钮自动点击（MJV 年龄门是 input[type=submit]
                    // value=同意(enter)，旧选择器 button,a 选不到）+ 分步滚动触发懒加载
                    wv.evalJsExt(
                        "(function(){var bs=document.querySelectorAll(" +
                        "'input[type=submit],input[type=button],button,a');" +
                        "for(var i=0;i<bs.length;i++){var t=((bs[i].innerText||bs[i].value||'')+'').trim();" +
                        "if(t.length<=30&&/^(我已满18|已满18|进入网站|進入網站|进入|進入|同意|enter|i am over|yes|agree)/i.test(t)){bs[i].click();break;}}" +
                        "window.scrollBy(0,window.innerHeight);" +
                        "return 'ok';})()"
                    )
                    val json = unwrapJsJsonExt(wv.evalJsExt(if (config.kind == ExtSiteKind.JAVDB) JAVDB_LIST_JS else genericListJs(config)))
                    if (json == null) {
                        // v1.3.4：JS 返回空多为页面慢/跳转中，不等于验证。
                        // 旧逻辑超 8 秒无条件切可见，XMoreX 正常加载也被
                        // 误弹验证页。只在标题确为 CF 验证时才切可见。
                        val t = wv.title.orEmpty()
                        if ((t.contains("moment", ignoreCase = true) ||
                                t.contains("验证")) &&
                            System.currentTimeMillis() - startAt > 8_000 && !verifyDismissed
                        ) {
                            if (!verifyVisible) {
                                verifyVisible = true
                                deadline = maxOf(deadline, System.currentTimeMillis() + 60_000)
                            }
                            statusText = "请在页面中完成验证，完成后自动加载…"
                        } else if (System.currentTimeMillis() - startAt > 15_000) {
                            statusText = "加载较慢，可继续等待或打开网页版"
                        }
                        continue
                    }
                    val items = json.optJSONArray("items")
                    val count = items?.length() ?: 0
                    // 导航校验：page>1 时旧 DOM（上一页）不进 best、不接受。
                    // 旧逻辑只看条数稳定，第2页未加载完就把第1页当第2页，
                    // 触发相同页误判「无更多分页」（XMoreX/JavRate/SupJav 真机）
                    val navOk = navigated(json)
                    if (!navOk) {
                        // 翻页未到达目标页是加载慢，不是验证，不误弹验证页
                        stablePolls = 0; lastCount = -1
                        continue
                    }
                    if (count > (best?.optJSONArray("items")?.length() ?: 0)) best = json
                    val elapsed = System.currentTimeMillis() - startAt
                    // 条数稳定才接受：旧逻辑 count>=12 立即接受，Jable 等站
                    // 懒加载未完成就截断，显示资源非常少
                    if (count == lastCount && count > 0) stablePolls++ else stablePolls = 0
                    lastCount = count
                    val accept = when {
                        // CF 站每页约 20 条：满页稳定即接受，不等凑 24
                        config.kind == ExtSiteKind.JAVDB && count >= 20 && elapsed >= 500 -> true
                        config.kind == ExtSiteKind.JAVDB && count >= 12 && stablePolls >= 1 && elapsed >= 900 -> true
                        // JavDock 每页约 12 条：满页即接受，不等稳定轮次（卡验证提速）
                        config.siteId == "javdock_com" && count >= 12 -> true
                        config.siteId == "javdock_com" && count >= 8 &&
                            stablePolls >= 1 -> true
                        // LTX 封面懒加载：封面率够才接受，避免整页空白封面
                        // （真机第 3 页全空白）；等不到封面 4 秒后先出列表，
                        // 封面靠 DMM 候选兜底
                        config.siteId == "ltxlib_dpdns" && count >= 20 &&
                            json.optInt("thumbCount", 0) >= count * 4 / 5 &&
                            elapsed >= 800 -> true
                        config.siteId == "ltxlib_dpdns" && count >= 12 &&
                            stablePolls >= 2 && elapsed >= 4_000 -> true
                        count >= 20 && stablePolls >= 1 && elapsed >= 1_200 -> true
                        count >= 24 && stablePolls >= 1 && elapsed >= 1_400 -> true
                        count >= 12 && stablePolls >= 2 && elapsed >= 2_500 -> true
                        count >= 4 && stablePolls >= 2 && elapsed > 12_000 -> true
                        else -> false
                    }
                    if (accept) {
                        val cand = best ?: json
                        val candIds = (0 until (cand.optJSONArray("items")?.length() ?: 0))
                            .mapNotNull { i ->
                                cand.optJSONArray("items")?.optJSONObject(i)
                                    ?.optString("code")?.takeIf { it.isNotBlank() }
                                    ?.let { "${config.siteId}:$it" }
                            }
                        if (page > 1 && prevIds.isNotEmpty() && candIds == prevIds &&
                            !retriedSamePage
                        ) {
                            // 相同页先强制重载重试一次，不直接判定无更多分页
                            retriedSamePage = true
                            best = null; stablePolls = 0; lastCount = -1
                            deadline = System.currentTimeMillis() + 25_000
                            statusText = "正在加载下一页…"
                            wv.loadUrl(targetUrl)
                            continue
                        }
                        result = cand; break
                    }
                    if (count > 0 && verifyVisible) verifyVisible = false
                    val challenged = json.optBoolean("challenge") ||
                        json.optString("title").contains("moment", ignoreCase = true)
                    if (count == 0 && challenged && elapsed > 8_000 && !verifyDismissed) {
                        // v1.3.4：只有确有 CF 验证证据才切可见；
                        // 无条目但页面正常（XMoreX 提取慢）不再误弹
                        if (!verifyVisible) {
                            verifyVisible = true
                            deadline = maxOf(deadline, System.currentTimeMillis() + 60_000)
                        }
                        statusText = "请在页面中完成验证，完成后自动加载…"
                    } else if (challenged) {
                        statusText = "正在通过站点验证，请稍候…"
                    } else if (elapsed > 15_000) {
                        statusText = "加载较慢，可继续等待或打开网页版"
                    }
                }
                if (result == null && (best?.optJSONArray("items")?.length() ?: 0) >= 1) {
                    result = best
                }
                // 提取完成立即停载：页面后台广告/脚本不再抢带宽与 CPU
                verifyVisible = false
                if (result == null) {
                    isLoading = false
                    if (videos.isEmpty()) {
                        errorText =
                            "原生列表加载失败（站点验证未通过或结构变化），可切换网页版浏览"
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
                            id = "${config.siteId}:$code",
                            title = o.optString("title").ifBlank { code },
                            duration = o.optString("duration"),
                            thumbnailUrl = o.optString("thumb").takeIf { it.isNotBlank() },
                            playable = o.optBoolean("playable")
                        )
                    )
                }
                // 原站导航分类缓存（WebView 站）
                result.optJSONArray("cats")?.let { arr ->
                    val cats = (0 until arr.length()).mapNotNull { i ->
                        val o = arr.optJSONObject(i) ?: return@mapNotNull null
                        val name = o.optString("name"); val path = o.optString("path")
                        if (name.isBlank() || path.isBlank()) null else ExtCategory(name, path)
                    }
                    if (cats.isNotEmpty()) ExtCategoryCache.put(config.siteId, cats)
                }
                result.optString("nextHref").takeIf { it.isNotBlank() }?.let { nh ->
                    nextHrefByPage[category.path + "|" + (searchKeyword ?: "") + "|" + page] = nh
                }
                val (mp, tc) = ltxTotalPages(
                    config, category.path, searchKeyword, result,
                    result.optInt("maxPage", 1)
                )
                applyList(list, mp, tc)
            } else {
                val parsed = withContext(Dispatchers.IO) {
                    if (config.kind == ExtSiteKind.HELLOAV) {
                        return@withContext parseHelloAvList(url, config)
                    }
                    var html = fetchHtml(url, referer = config.baseUrl + "/")
                    if (html == null) {
                        kotlinx.coroutines.delay(600)
                        html = fetchHtml(url, referer = config.baseUrl + "/")
                    }
                    if (html == null) return@withContext null
                    ExtCategoryCache.put(config.siteId, extractNavCategories(html, config))
                    when (config.kind) {
                        ExtSiteKind.APLOVESOON -> parseAplovesoonList(html, config.siteId)
                        ExtSiteKind.HOHOJ -> parseHohojList(html, config.siteId)
                        ExtSiteKind.GENERIC_DIRECT -> parseGenericList(html, config)
                        else -> null
                    }
                }
                if (parsed == null) {
                    isLoading = false
                    if (videos.isEmpty()) {
                        errorText = "列表加载失败，可切换网页版浏览"
                    } else {
                        Toast.makeText(context, "加载失败，请重试", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    applyList(parsed.first, parsed.second)
                }
            }
        }
    }

    fun openPlayer(video: Video, detail: ExtDetail, detailUrl: String) {
        setStreamReferer(detailUrl)
        val intent = Intent(context, VideoPlayerActivity::class.java)
        intent.putExtra(
            "video",
            video.copy(
                title = detail.title,
                thumbnailUrl = detail.cover ?: video.thumbnailUrl,
                videoUrl = detail.stream,
                details = detail.details
            )
        )
        context.startActivity(intent)
    }

    suspend fun tryCrossPlay(video: Video, detail: ExtDetail): Boolean {
        val code = extractCode(detail.title) ?: extractCode(video.title) ?: return false
        val found = withContext(Dispatchers.IO) { crossSourceStream(code, config.siteId) }
            ?: return false
        Toast.makeText(
            context, "本站无在线播放，已自动使用 ${found.first} 站源播放",
            Toast.LENGTH_LONG
        ).show()
        openPlayer(video, detail.copy(stream = found.second), found.third)
        return true
    }

    /** 点选播放源：解析该源 embed 流，失败自动依次换下一个源，最后跨源兜底。 */
    fun playSource(video: Video, detail: ExtDetail, startIndex: Int) {
        if (resolving) return
        val rawId = video.id.removePrefix("${config.siteId}:")
        val detailUrl = if (config.kind == ExtSiteKind.JAVDB) {
            "${config.baseUrl}/v/$rawId"
        } else extDetailUrl(config, rawId)
        scope.launch {
            resolving = true
            val order = (startIndex until detail.sources.size) +
                (0 until startIndex.coerceAtMost(detail.sources.size))
            var played = false
            for (idx in order) {
                val source = detail.sources[idx]
                Toast.makeText(context, "正在解析 ${source.name}…", Toast.LENGTH_SHORT).show()
                var found = withContext(Dispatchers.IO) {
                    resolveEmbedStream(source.embedUrl, detailUrl)
                }
                // 直连解析不到（如 JavMost dooplayer embed 直连 204）：隐藏 WebView
                // 真实加载 embed 页提取正片流（性能条目/DOM），再失败才换源/跨源
                if (found == null && webView != null && source.embedUrl.startsWith("http")) {
                    val wv = webView!!
                    // dooplayer 等 embed 顶层直连返回 204（实测：须 Sec-Fetch-Dest=iframe），
                    // 用详情页为 base 的 iframe 包裹加载，播放器 JS 才会请求正片 m3u8
                    val wrapper = "<html><body style='margin:0'>" +
                        "<iframe src=\"" + source.embedUrl + "\" " +
                        "style='width:100%;height:100%;border:0' " +
                        "allow='autoplay;fullscreen'></iframe></body></html>"
                    wv.loadDataWithBaseURL(detailUrl, wrapper, "text/html", "utf-8", null)
                    val deadline = System.currentTimeMillis() + 15_000
                    while (System.currentTimeMillis() < deadline && found == null) {
                        delay(800)
                        // 点 iframe 内播放按钮触发正片请求（同源策略下跨域 iframe
                        // 只能靠性能条目/DOM 扫描，JAVDB_DETAIL_JS 已含）
                        wv.evaluateJavascript(
                            "(function(){var f=document.querySelector('iframe');" +
                                "try{var d=f.contentDocument;" +
                                "var b=d.querySelector('video,.plyr__control--overlaid');" +
                                "if(b)b.click();}catch(e){}return 'ok';})()",
                            null
                        )
                        val json = unwrapJsJsonExt(wv.evalJsExt(JAVDB_DETAIL_JS))
                        val streams = json?.optJSONArray("streams")
                        if (streams != null && streams.length() > 0) {
                            val list = (0 until streams.length())
                                .map { streams.optString(it) }
                                .filter { it.startsWith("http") && !isPreviewOrAdStream(it) }
                            val pick = list.firstOrNull { it.contains(".m3u8") }
                                ?: list.firstOrNull()
                            if (pick != null) found = pick to source.embedUrl
                        }
                    }
                }
                if (found != null) {
                    resolving = false
                    javdbDetail = null
                    openPlayer(video, detail.copy(stream = found.first), found.second)
                    played = true
                    break
                }
            }
            if (!played) {
                resolving = false
                Toast.makeText(
                    context, "全部播放源解析失败，尝试跨源自动播放…", Toast.LENGTH_LONG
                ).show()
                if (!tryCrossPlay(video, detail)) {
                    Toast.makeText(
                        context, "跨源也未命中，可用下载链接或网页版打开", Toast.LENGTH_LONG
                    ).show()
                } else {
                    javdbDetail = null
                }
            }
        }
    }

    suspend fun openWebDetail(video: Video, rawId: String) {
                val wv = webView
                val detailUrl = if (config.kind == ExtSiteKind.JAVDB) "${config.baseUrl}/v/$rawId" else extDetailUrl(config, rawId)
                if (wv == null) { resolving = false; return }
                // LTX：弹窗先出（封面+标题+截图占位），后台解析刷新，
                // 不再卡「正在解析详情」等满 20 秒
                if (config.siteId == "ltxlib_dpdns") {
                    javdbDetail = video to ExtDetail(
                        title = video.title,
                        cover = video.thumbnailUrl,
                        stream = null,
                        details = VideoDetails(
                            code = rawId, releaseDate = "", duration = "",
                            performer = "", maker = "", genres = emptyList()
                        ),
                        infoText = "正在加载详情…",
                        images = listOfNotNull(video.thumbnailUrl)
                    )
                    resolving = false
                }
                wv.loadUrl(detailUrl)
                val startedAt = System.currentTimeMillis()
                val deadline = startedAt + 30_000
                var json: JSONObject? = null
                while (System.currentTimeMillis() < deadline) {
                    // 无限臀山播放页 document.write 后即有源，轮询减半提速
                    delay(350)
                    val j = unwrapJsJsonExt(wv.evalJsExt(JAVDB_DETAIL_JS))
                    if (j != null && j.optString("title").isNotBlank() &&
                        !j.optString("title").contains("moment", ignoreCase = true)
                    ) {
                        json = j
                        val hasStream = (j.optJSONArray("streams")?.length() ?: 0) > 0
                        val hasSources = (j.optJSONArray("sources")?.length() ?: 0) > 0
                        val hasMagnets = (j.optJSONArray("magnets")?.length() ?: 0) > 0
                        // 写真详情无流：图片够多即接受，不等满 15 秒
                        val hasImages = (j.optJSONArray("images")?.length() ?: 0) > 1
                        // 等正片流出现（跳过广告预-roll），最多等 15 秒；
                        // LTX详情 API 慢，图片先到不提前接受（ed2k/源后到），等满 20 秒
                        val slowDetail = config.siteId == "ltxlib_dpdns"
                        // LTX弹窗已先出：拿到链接/源即刷新收尾；
                        // 无链接最多等 7 秒（原 20 秒解析过慢真机反馈）
                        if (hasStream || hasSources || hasMagnets ||
                            (!slowDetail && hasImages) ||
                            System.currentTimeMillis() - startedAt >
                            (if (slowDetail) 7_000 else 15_000)
                        ) break
                    }
                }
                resolving = false
                if (json == null) {
                    Toast.makeText(context, "详情加载失败，已为你打开网页版", Toast.LENGTH_LONG).show()
                    webFallbackUrl = detailUrl
                    showWebFallback = true
                    return
                }
                val streams = json.optJSONArray("streams")
                val streamList = if (streams != null) {
                    (0 until streams.length()).map { streams.optString(it) }
                        .filter { it.startsWith("http") && !isPreviewOrAdStream(it) }
                } else emptyList()
                val stream = streamList.firstOrNull { it.contains(".m3u8") }
                    ?: streamList.firstOrNull()
                val genres = json.optJSONArray("genres")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                } ?: emptyList()
                val actresses = json.optJSONArray("actresses")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                } ?: emptyList()
                val detail = ExtDetail(
                    title = cleanExtTitle(json.optString("title").ifBlank { video.title }),
                    cover = json.optString("cover").takeIf { it.isNotBlank() } ?: video.thumbnailUrl,
                    stream = stream,
                    details = VideoDetails(
                        code = "", releaseDate = json.optString("releaseDate"),
                        duration = "", performer = actresses.joinToString("、"),
                        maker = "", genres = genres
                    ),
                    infoText = json.optString("info"),
                    sources = json.optJSONArray("sources")?.let { arr ->
                        (0 until arr.length()).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            val name = o.optString("name")
                            val embed = o.optString("embed")
                            if (name.isBlank() || !embed.startsWith("http")) null
                            else StreamSource(name, embed)
                        }
                    } ?: emptyList(),
                    related = json.optJSONArray("related")?.let { arr ->
                        (0 until arr.length()).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            val code = o.optString("code")
                            if (code.isBlank()) null else Video(
                                id = "javdb_com:$code",
                                title = o.optString("title").ifBlank { code },
                                duration = "",
                                thumbnailUrl = o.optString("thumb").takeIf { it.isNotBlank() }
                            )
                        }
                    } ?: emptyList(),
                    images = run {
                        val extracted = json.optJSONArray("images")?.let { arr ->
                            (0 until arr.length()).mapNotNull {
                                arr.optString(it).takeIf { u -> u.startsWith("http") }
                            }
                        } ?: emptyList()
                        if (config.siteId == "ltxlib_dpdns") {
                            // LTX 预览截图为 DMM 截图长图（官网 ShotGallery 同源）：
                            // 按番号拼候选并验证可达，网格图即长图全幅显示；
                            // 无长图时用封面占位，截图区必须可见
                            val sheet = withContext(Dispatchers.IO) {
                                dmmSheetUrl(rawId)
                            }
                            listOfNotNull(sheet ?: video.thumbnailUrl)
                        } else extracted
                    },
                    magnets = json.optJSONArray("magnets")?.let { arr ->
                        (0 until arr.length()).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            val uri = o.optString("uri")
                            if (!uri.startsWith("magnet:") && !uri.startsWith("ed2k:")) null
                            else MagnetItem(
                                name = o.optString("name").ifBlank { uri.take(60) },
                                uri = uri,
                                meta = o.optString("meta")
                            )
                        }
                    } ?: emptyList(),
                    comments = json.optJSONArray("comments")?.let { arr ->
                        (0 until arr.length()).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            val content = o.optString("content")
                            if (content.isBlank()) null else ExtComment(
                                user = o.optString("user").ifBlank { "JavDB 用户" },
                                time = o.optString("time"),
                                content = content,
                                rating = o.optString("rating")
                            )
                        }
                    } ?: emptyList()
                )
                if (config.kind == ExtSiteKind.JAVDB) {
                    // JavDB 点按弹出详情（官方截图+磁力），在线播放在弹窗内：
                    // 有流直接播，无流自动全站跨源找寻播放（无需切换站点）
                    javdbDetail = video to detail
                } else if (config.siteId == "ltxlib_dpdns" ||
                    detail.sources.isNotEmpty() || detail.images.size > 1) {
                    // 新站/写真详情直接弹详情（预览截图+播放），不跨源找视频
                    javdbDetail = video to detail
                } else if (stream.isNullOrBlank()) {
                    if (!tryCrossPlay(video, detail)) javdbDetail = video to detail
                } else {
                    openPlayer(video, detail, detailUrl)
                }
    }

    fun openDetail(video: Video) {
        if (resolving) return
        val rawId = video.id.removePrefix("${config.siteId}:")
        loadJob?.cancel()
        loadJob = scope.launch {
            resolving = true
            when (config.kind) {
                ExtSiteKind.APLOVESOON -> {
                    val detailUrl = "${config.baseUrl}/videos/$rawId/"
                    val detail = withContext(Dispatchers.IO) {
                        fetchHtml(detailUrl)?.let { parseAplovesoonDetail(it, video) }
                    }
                    resolving = false
                    if (detail?.stream.isNullOrBlank()) {
                        Toast.makeText(context, "未提取到播放流，已为你打开网页版", Toast.LENGTH_LONG).show()
                        webFallbackUrl = detailUrl
                        showWebFallback = true
                    } else {
                        openPlayer(video, detail!!, detailUrl)
                    }
                }
                ExtSiteKind.HOHOJ -> {
                    val detailUrl = "${config.baseUrl}/video?id=$rawId"
                    val detail = withContext(Dispatchers.IO) {
                        fetchHtml(detailUrl)?.let { parseHohojDetail(it, video, config.baseUrl) }
                    }
                    resolving = false
                    if (detail?.stream.isNullOrBlank()) {
                        Toast.makeText(context, "未提取到播放流，已为你打开网页版", Toast.LENGTH_LONG).show()
                        webFallbackUrl = detailUrl
                        showWebFallback = true
                    } else {
                        openPlayer(video, detail!!, detailUrl)
                    }
                }
                ExtSiteKind.HELLOAV -> {
                    val detailUrl = "${config.baseUrl}/av/$rawId"
                    val detail = withContext(Dispatchers.IO) {
                        fetchHtml("${config.baseUrl}/api/content/$rawId")?.let { json ->
                            runCatching {
                                val o = JSONObject(json)
                                val base = o.optString("base_link")
                                val opts = runCatching {
                                    org.json.JSONArray(o.optString("video_options"))
                                }.getOrNull()
                                val opt = opts?.optString(0)?.replace("\\/", "/")
                                // 官网播放器拼法（Detail JS 实测）：
                                // base_link + id + video_options[0]，漏 id 时
                                // 流地址 404 黑屏转圈（FC2 条目实测）
                                var stream = if (base.isNotBlank() && !opt.isNullOrBlank()) {
                                    base + rawId + opt
                                } else null
                                // 源站故障（如 v5 源 522，官网自身播不了）时不黑屏：
                                // 校验流可达性，5xx/404 则置空走跨源/提示
                                if (stream != null) {
                                    val ok = runCatching {
                                        val req = Request.Builder().url(stream)
                                            .header("User-Agent", EXT_UA)
                                            .header("Referer", detailUrl)
                                            .head().build()
                                        getOkHttpClient().newCall(req).execute().use {
                                            it.code < 400
                                        }
                                    }.getOrDefault(true)
                                    if (!ok) stream = null
                                }
                                ExtDetail(
                                    title = o.optString("title").ifBlank { video.title },
                                    cover = o.optString("cover").takeIf { it.isNotBlank() }
                                        ?: video.thumbnailUrl,
                                    stream = stream,
                                    details = VideoDetails(
                                        code = "", releaseDate = "", duration = "",
                                        performer = "", maker = "", genres = emptyList()
                                    ),
                                    infoText = o.optString("text")
                                )
                            }.getOrNull()
                        }
                    }
                    resolving = false
                    when {
                        detail == null -> {
                            Toast.makeText(context, "详情加载失败，已为你打开网页版", Toast.LENGTH_LONG).show()
                            webFallbackUrl = detailUrl; showWebFallback = true
                        }
                        !detail.stream.isNullOrBlank() -> openPlayer(video, detail, detailUrl)
                        else -> if (!tryCrossPlay(video, detail)) javdbDetail = video to detail
                    }
                }
                ExtSiteKind.GENERIC_DIRECT -> if (config.siteId == "wuxiants_com" &&
                    (rawId.startsWith("vod/play/") || rawId.startsWith("vod/detail/"))
                ) {
                    // 官网正片源：vod/player 页 player_aaaa.url 为完整 m3u8
                    // （vod/play 直连跳 trysee 非法请求，WebView 提取误选
                    // pre_vod_url 的 artplayer 14 秒 sample 预-roll）
                    val playerUrl = config.baseUrl + "/index.php/" +
                        rawId.replace("vod/play/", "vod/player/")
                            .replace(Regex("vod/detail/id/(\\d+)"), "vod/player/id/$1/sid/1/nid/1") + ".html"
                    val detail = withContext(Dispatchers.IO) {
                        fetchHtml(playerUrl, referer = config.baseUrl + "/")
                            ?.let { parseWuxiantsPlayer(it, video) }
                    }
                    resolving = false
                    if (!detail?.stream.isNullOrBlank()) {
                        openPlayer(video, detail!!, playerUrl)
                    } else {
                        openWebDetail(video, rawId)
                    }
                } else if (config.detailWebView) {
                    openWebDetail(video, rawId)
                } else {
                    val detailUrl = extDetailUrl(config, rawId)
                    // JavMost 点按立即响应：先弹详情占位，后台加载官网播放源再刷新弹窗
                    if (config.siteId == "javmost_ws") {
                        javdbDetail = video to ExtDetail(
                            title = video.title, cover = video.thumbnailUrl,
                            stream = null, details = null,
                            infoText = "正在加载 JavMost 官网播放源…"
                        )
                    }
                    val detail = withContext(Dispatchers.IO) {
                        fetchHtml(detailUrl)?.let { parseGenericDetail(it, video, config, detailUrl) }
                    }
                    resolving = false
                    when {
                        detail == null -> {
                            javdbDetail = null
                            Toast.makeText(context, "详情加载失败，已为你打开网页版", Toast.LENGTH_LONG).show()
                            webFallbackUrl = detailUrl; showWebFallback = true
                        }
                        detail.sources.isNotEmpty() || detail.images.size > 1 ->
                            javdbDetail = video to detail
                        !detail.stream.isNullOrBlank() -> {
                            javdbDetail = null
                            openPlayer(video, detail, detailUrl)
                        }
                        else -> if (!tryCrossPlay(video, detail)) javdbDetail = video to detail
                    }
                }
                ExtSiteKind.GENERIC_WEB, ExtSiteKind.JAVDB -> openWebDetail(video, rawId)
            }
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
                            contentDescription = config.titleMain + config.titleAccent,
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                        )
                        Column {
                            Row {
                                Text(
                                    text = config.titleMain,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = config.titleAccent,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = GlassColors.Accent
                                )
                            }
                            Text(
                                text = if (searchKeyword != null) "搜索：$searchKeyword" else category.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { searchOpen = !searchOpen },
                        modifier = Modifier.size(44.dp).glassCircle(tint = GlassColors.Accent)
                    ) {
                        Icon(
                            Icons.Default.Search, contentDescription = "搜索",
                            tint = GlassColors.AccentDeep, modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    IconButton(
                        onClick = {
                            webFallbackUrl = extListUrl(config, category, searchKeyword, page)
                            showWebFallback = true
                        },
                        modifier = Modifier.size(44.dp).glassCircle(tint = GlassColors.Accent)
                    ) {
                        Icon(
                            Icons.Default.Language, contentDescription = "网页版",
                            tint = GlassColors.AccentDeep, modifier = Modifier.size(22.dp)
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
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            // JavMost 官网 embed 直连可能 204，需隐藏 WebView 提取兜底
            if (config.useWebViewExtract || config.detailWebView ||
                config.siteId == "javmost_ws"
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            configureExtWebView(this)
                            webView = this
                        }
                    },
                    // 尺寸太小 Cloudflare 验证易失败（SupJav/Jable），给真实视口藏在内容下；
                    // 验证卡住时切全屏可见让用户手动完成验证
                    modifier = if (verifyVisible) {
                        Modifier.fillMaxSize().alpha(1f)
                            .zIndex(2f)
                    } else {
                        Modifier.size(width = 360.dp, height = 640.dp)
                            .alpha(0.01f).align(Alignment.TopStart)
                    }
                )
            }

            if (verifyVisible) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .zIndex(3f)
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                        .glassSurface(RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "请完成页面验证，完成后自动加载",
                        style = MaterialTheme.typography.labelLarge
                    )
                    GlassChip(text = "关闭", onClick = { verifyVisible = false; verifyDismissed = true })
                }
            }

            LaunchedEffect(config.siteId, webView) {
                if (videos.isEmpty() && (!config.useWebViewExtract || webView != null)) loadList()
            }

            if (searchOpen) {
                SiteSearchDialog(
                    siteName = config.titleMain + config.titleAccent,
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onSearch = { q ->
                        SearchHistoryManager.addSearchHistory(q)
                        searchQuery = q
                        searchKeyword = q
                        searchOpen = false
                        page = 1; totalPages = 1; totalCount = 0; loadList()
                    },
                    onDismiss = { searchOpen = false }
                )
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    extDisplayCategories(config).forEach { cat ->
                        GlassChip(
                            text = cat.name,
                            selected = searchKeyword == null && category == cat,
                            onClick = {
                                category = cat; searchKeyword = null; page = 1
                                totalPages = 1; totalCount = 0; loadList()
                            }
                        )
                    }
                }

                if (config.mirrors.isNotEmpty() ||
                    config.siteId == "ltxlib_dpdns"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassChip(
                            text = "镜像：主站",
                            selected = MirrorOverride.map[config.siteId] == null,
                            onClick = {
                                MirrorOverride.map.remove(config.siteId)
                                page = 1; loadList(force = true)
                            }
                        )
                        if (config.siteId == "ltxlib_dpdns") {
                            // 无真实镜像：自定义备用地址
                            GlassChip(
                                text = if (customMirror.isBlank()) {
                                    "备用地址：自定义"
                                } else {
                                    "备用：" + customMirror.removePrefix("https://")
                                },
                                selected = customMirror.isNotBlank() &&
                                    MirrorOverride.map[config.siteId] == customMirror,
                                onClick = { mirrorDialogOpen = true }
                            )
                        }
                        config.mirrors.forEach { mirror ->
                            GlassChip(
                                text = "镜像：" + mirror.removePrefix("https://"),
                                selected = MirrorOverride.map[config.siteId] == mirror,
                                onClick = {
                                    MirrorOverride.map[config.siteId] = mirror
                                    page = 1; loadList(force = true)
                                }
                            )
                        }
                    }
                }

                if (mirrorDialogOpen) {
                    var mirrorInput by remember(config.siteId, mirrorDialogOpen) {
                        mutableStateOf(customMirror)
                    }
                    AlertDialog(
                        onDismissRequest = { mirrorDialogOpen = false },
                        title = { Text("自定义备用地址") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "官网暂无公开镜像（旧地址已迁移只剩提示页）。" +
                                        "填入新镜像域名即可切换，留空恢复主站。",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedTextField(
                                    value = mirrorInput,
                                    onValueChange = { mirrorInput = it },
                                    placeholder = { Text("https://example.com") },
                                    singleLine = true
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                val raw = mirrorInput.trim().trimEnd('/')
                                val normalized = when {
                                    raw.isBlank() -> ""
                                    raw.startsWith("http://") || raw.startsWith("https://") -> raw
                                    else -> "https://$raw"
                                }
                                customMirror = normalized
                                context.getSharedPreferences(
                                    "ext_mirrors", Context.MODE_PRIVATE
                                ).edit().apply {
                                    if (normalized.isBlank()) remove(config.siteId)
                                    else putString(config.siteId, normalized)
                                }.apply()
                                if (normalized.isBlank()) {
                                    MirrorOverride.map.remove(config.siteId)
                                } else {
                                    MirrorOverride.map[config.siteId] = normalized
                                }
                                mirrorDialogOpen = false
                                page = 1; loadList(force = true)
                            }) { Text("保存并切换") }
                        },
                        dismissButton = {
                            TextButton(onClick = { mirrorDialogOpen = false }) {
                                Text("取消")
                            }
                        }
                    )
                }

                if (config.loginUrl.isNotBlank()) {
                    if (config.siteId == "javdb_com") {
                        Text(
                            text = if (javdbAccount.isNotBlank())
                                "JavDB 已登录账号：$javdbAccount"
                            else "JavDB 未登录（登录后此处显示账号名）",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (javdbAccount.isNotBlank())
                                Color(0xFF22C55E)
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassChip(
                            text = "登录官网账号", selected = true,
                            onClick = {
                                webFallbackUrl = config.loginUrl
                                showWebFallback = true
                            }
                        )
                        GlassChip(
                            text = "退出登录",
                            onClick = {
                                val cm = CookieManager.getInstance()
                                val host = android.net.Uri.parse(config.baseUrl).host ?: ""
                                cm.getCookie(config.baseUrl)?.split(";")?.forEach { part ->
                                    val name = part.trim().substringBefore("=")
                                    if (name.isNotBlank()) {
                                        cm.setCookie(
                                            config.baseUrl,
                                            "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/; Domain=$host"
                                        )
                                    }
                                }
                                cm.flush()
                                if (config.siteId == "javdb_com") {
                                    JavDbAccountStore.clear(context)
                                    javdbAccount = ""
                                }
                                Toast.makeText(context, "已退出官网账号", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }

                when {
                    isLoading && videos.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(64.dp).glassCircle(tint = GlassColors.Accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(32.dp),
                                        color = Color.White, strokeWidth = 3.dp
                                    )
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (config.useWebViewExtract) {
                                    Text(
                                        text = "首次加载需通过站点验证，之后会快很多",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        GlassChip(text = "重试", onClick = { loadList(force = true) })
                                        GlassChip(
                                            text = "打开网页版", selected = true,
                                            onClick = {
                                                webFallbackUrl = extListUrl(config, category, searchKeyword, page)
                                                showWebFallback = true
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    errorText != null && videos.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
                                                Icons.Default.Refresh, contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        },
                                        onClick = { loadList() }
                                    )
                                    GlassChip(
                                        text = "打开网页版", selected = true,
                                        onClick = {
                                            webFallbackUrl = extListUrl(config, category, searchKeyword, page)
                                            showWebFallback = true
                                        }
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
                                items(
                                    videos,
                                    // 全站翻页强制卡片按页刷新，最上面资源随页更新
                                    key = { "$page:${it.id}" }
                                ) { video ->
                                    ExtGridCard(video = video, referer = config.baseUrl + "/", onClick = { openDetail(video) })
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
                                        onPageSelected = { page = it; loadList() },
                                        totalCount = totalCount
                                    )
                                }
                            }
                            if (isLoading) {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                                    color = GlassColors.Accent
                                )
                            }
                        }
                    }
                }
            }

            if (resolving) {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier.glassCard(24.dp)
                            .padding(horizontal = 28.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(color = GlassColors.Accent)
                        Text(
                            text = "正在解析详情…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            javdbDetail?.let { (video, detail) ->
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f))
                        .clickable { javdbDetail = null },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(0.88f).fillMaxHeight(0.86f)
                            // 液态玻璃详情：全局背景透出 + 玻璃染色保证可读
                            // （LTX 真机反馈详情不是液态玻璃；原 96% 实色太闷）
                            .clip(RoundedCornerShape(28.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                                        MaterialTheme.colorScheme.surface.copy(alpha = 0.68f)
                                    )
                                ),
                                RoundedCornerShape(28.dp)
                            )
                            .glassCard(28.dp)
                            .clickable { }
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(detail.cover)
                                .setHeader("Referer", config.baseUrl + "/")
                                .setHeader("User-Agent", EXT_UA)
                                .crossfade(true)
                                .build(),
                            contentDescription = detail.title,
                            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop,
                            placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                            error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
                        )
                        Text(
                            text = detail.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (detail.infoText.isNotBlank()) {
                            Text(
                                text = detail.infoText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 10,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (detail.sources.isNotEmpty()) {
                            Text(
                                text = "选择播放器（${detail.sources.size} 个源）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                detail.sources.forEachIndexed { idx, source ->
                                    GlassChip(
                                        text = source.name,
                                        selected = idx == 0,
                                        onClick = { playSource(video, detail, idx) }
                                    )
                                }
                            }
                            Text(
                                text = "点选后原生播放，解析失败自动换下一个源",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (detail.images.isNotEmpty() ||
                            config.siteId == "ltxlib_dpdns"
                        ) {
                            Text(
                                text = if (config.kind == ExtSiteKind.JAVDB) "官方截图（${detail.images.size} 张）" else "预览截图（${detail.images.size} 张）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (detail.images.isEmpty()) {
                                Text(
                                    text = "暂无预览截图，可网页版打开查看",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (detail.images.size == 1) {
                                // 单张截图长图（LTX DMM sheet）全幅显示
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(detail.images[0])
                                        .setHeader("User-Agent", EXT_UA)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = detail.title,
                                    modifier = Modifier.fillMaxWidth()
                                        .aspectRatio(800f / 538f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { gallery = detail.images to 0 },
                                    contentScale = ContentScale.Crop,
                                    placeholder = ColorPainter(
                                        MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                    error = ColorPainter(
                                        MaterialTheme.colorScheme.surfaceVariant
                                    )
                                )
                            }
                            detail.images.drop(if (detail.images.size == 1) 1 else 0)
                                .chunked(3).forEach { rowImages ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rowImages.forEach { imgUrl ->
                                        AsyncImage(
                                            model = ImageRequest.Builder(LocalContext.current)
                                                .data(imgUrl)
                                                .setHeader("Referer", config.baseUrl + "/")
                                                .setHeader("User-Agent", EXT_UA)
                                                .crossfade(true)
                                                .build(),
                                            contentDescription = detail.title,
                                            modifier = Modifier.weight(1f)
                                                .aspectRatio(3f / 4f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    gallery = detail.images to
                                                        detail.images.indexOf(imgUrl)
                                                },
                                            contentScale = ContentScale.Crop,
                                            placeholder = ColorPainter(
                                                MaterialTheme.colorScheme.surfaceVariant
                                            ),
                                            error = ColorPainter(
                                                MaterialTheme.colorScheme.surfaceVariant
                                            )
                                        )
                                    }
                                    repeat(3 - rowImages.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                        if (detail.related.isNotEmpty()) {
                            Text(
                                text = "TA 还出演过",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                detail.related.forEach { rel ->
                                    Column(
                                        modifier = Modifier.width(120.dp).glassCard(16.dp)
                                            .clickable {
                                                javdbDetail = null
                                                openDetail(rel)
                                            }
                                            .padding(8.dp)
                                    ) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(LocalContext.current)
                                                .data(rel.thumbnailUrl)
                                                .setHeader("Referer", config.baseUrl + "/")
                                                .setHeader("User-Agent", EXT_UA)
                                                .crossfade(true)
                                                .build(),
                                            contentDescription = rel.title,
                                            modifier = Modifier.fillMaxWidth().height(76.dp)
                                                .clip(RoundedCornerShape(10.dp)),
                                            contentScale = ContentScale.Crop,
                                            placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                                            error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = rel.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        val clipboard = LocalClipboardManager.current
                        Text(
                            text = "磁力/下载链接（${detail.magnets.size}）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (detail.magnets.isEmpty()) {
                            Text(
                                text = "未提取到磁力/下载链接（部分站点需登录后才完整显示），可网页版打开查看",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            detail.magnets.forEach { magnet ->
                                Column(
                                    modifier = Modifier.fillMaxWidth().glassCard(16.dp)
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = magnet.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (magnet.meta.isNotBlank()) {
                                        Text(
                                            text = magnet.meta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        GlassChip(
                                            text = if (magnet.uri.startsWith("ed2k:")) "复制 ED2K" else "复制磁力",
                                            onClick = {
                                                clipboard.setText(AnnotatedString(magnet.uri))
                                                Toast.makeText(context, "链接已复制", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                        GlassChip(
                                            text = "外部应用打开", selected = true,
                                            onClick = {
                                                try {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse(magnet.uri))
                                                    )
                                                } catch (e: Exception) {
                                                    Toast.makeText(
                                                        context,
                                                        "未找到可打开磁力链接的应用",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        if (config.kind == ExtSiteKind.JAVDB) {
                            Text(
                                text = "官方评论区（${detail.comments.size}）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (detail.comments.isEmpty()) {
                                Text(
                                    text = "未提取到官方评论（可能暂无评论或需登录后查看），可网页版打开查看",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                detail.comments.forEach { comment ->
                                    Column(
                                        modifier = Modifier.fillMaxWidth().glassCard(16.dp)
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = comment.user,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (comment.rating.isNotBlank()) {
                                                Text(
                                                    text = comment.rating,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Color(0xFFF2B705)
                                                )
                                            }
                                            if (comment.time.isNotBlank()) {
                                                Text(
                                                    text = comment.time,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            text = comment.content,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = if (config.kind == ExtSiteKind.JAVDB) "JavDB 为番号资料库，通常无在线播放流" else "未提取到在线播放流，可复制链接或网页版打开",
                            style = MaterialTheme.typography.bodySmall,
                            color = GlassColors.AccentDeep
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassChip(
                                text = "在线播放", selected = true,
                                onClick = {
                                    if (!resolving) {
                                        val rawId2 = video.id.removePrefix("${config.siteId}:")
                                        val dUrl = if (config.kind == ExtSiteKind.JAVDB) {
                                            "${config.baseUrl}/v/$rawId2"
                                        } else extDetailUrl(config, rawId2)
                                        if (!detail.stream.isNullOrBlank()) {
                                            javdbDetail = null
                                            openPlayer(video, detail, dUrl)
                                        } else if (detail.sources.isNotEmpty()) {
                                            playSource(video, detail, 0)
                                        } else {
                                            scope.launch {
                                                resolving = true
                                                Toast.makeText(context, "本站不可播放，正在所有站点内找寻…", Toast.LENGTH_LONG).show()
                                                val ok = tryCrossPlay(video, detail)
                                                resolving = false
                                                if (ok) javdbDetail = null else Toast.makeText(
                                                    context, "所有站点均未找到可播放源，可用磁力或网页版", Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
                                }
                            )
                            // 读 version 感知切换，否则 chip 状态不刷新/回退
                            val detailFav = remember(video.id, LocalFavoritesManager.version) {
                                LocalFavoritesManager.isFavorite(video.id)
                            }
                            GlassChip(
                                text = if (detailFav) "已收藏" else "收藏",
                                selected = detailFav,
                                onClick = { LocalFavoritesManager.toggle(video) }
                            )
                            GlassChip(
                                text = "网页版打开", selected = true,
                                onClick = {
                                    val rawId = video.id.removePrefix("${config.siteId}:")
                                    webFallbackUrl = if (config.kind == ExtSiteKind.JAVDB) {
                                        "${config.baseUrl}/v/$rawId"
                                    } else extDetailUrl(config, rawId)
                                    javdbDetail = null
                                    showWebFallback = true
                                }
                            )
                            GlassChip(text = "关闭", onClick = { javdbDetail = null })
                        }
                    }
                }
            }
            gallery?.let { (images, startIndex) ->
                val pagerState = rememberPagerState(
                    initialPage = startIndex.coerceIn(0, images.lastIndex),
                    pageCount = { images.size }
                )
                Box(
                    modifier = Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.94f))
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { pageIndex ->
                        var scale by remember(pageIndex) { mutableFloatStateOf(1f) }
                        var offsetX by remember(pageIndex) { mutableFloatStateOf(0f) }
                        var offsetY by remember(pageIndex) { mutableFloatStateOf(0f) }
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(images[pageIndex])
                                .setHeader("Referer", config.baseUrl + "/")
                                .setHeader("User-Agent", EXT_UA)
                                .crossfade(true)
                                .build(),
                            contentDescription = "写真 ${pageIndex + 1}",
                            modifier = Modifier.fillMaxSize()
                                .pointerInput(pageIndex) {
                                    detectTransformGestures {
                                            _, pan, zoom, _ ->
                                        scale = (scale * zoom).coerceIn(1f, 5f)
                                        if (scale > 1f) {
                                            offsetX += pan.x
                                            offsetY += pan.y
                                        } else {
                                            offsetX = 0f; offsetY = 0f
                                        }
                                    }
                                }
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offsetX
                                    translationY = offsetY
                                },
                            contentScale = ContentScale.Fit
                        )
                    }
                    Row(
                        modifier = Modifier.align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${images.size}",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        GlassChip(text = "关闭", selected = true, onClick = { gallery = null })
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtGridCard(video: Video, referer: String, onClick: () -> Unit) {
    val favVersion = LocalFavoritesManager.version
    val isFavorite = remember(video.id, favVersion) { LocalFavoritesManager.isFavorite(video.id) }
    Box(
        modifier = Modifier.fillMaxWidth().glassCard(20.dp)
            .then(
                if (video.playable) Modifier.border(
                    2.5.dp, Color(0xFF22C55E), RoundedCornerShape(20.dp)
                ) else Modifier
            )
            .clickable { onClick() }
    ) {
        Column {
            Box(
                modifier = Modifier.fillMaxWidth().height(112.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(GlassColors.Accent.copy(alpha = 0.45f), Color(0xFFB388FF).copy(alpha = 0.45f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.PlayArrow, contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(34.dp)
                )
                // 封面候选链：原站封面（带 Referer）-> 无 Referer -> DMM 长图
                // 候选（按番号拼，LTX/JavDB 封面空白或防盗链时兜底）；
                // 固定请求尺寸减小下载量、关 crossfade，封面出图更快
                val coverCandidates = remember(video.id, video.thumbnailUrl) {
                    buildList {
                        // 同一封面先带 Referer、失败再无 Referer 重试（JavChu 签名封面
                        // 带 Referer 403、无 Referer 200，旧候选链 distinct 后从未重试）
                        video.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { add(it); add(it) }
                        val code = video.id.substringAfter(':')
                        val m = Regex("""^([A-Za-z]+)-?(\d+)$""").find(code.trim())
                            ?: Regex("""([A-Za-z]{2,})-?(\d{3,})""").find(video.title)
                        if (m != null) {
                            val letters = m.groupValues[1].lowercase()
                            val digits = m.groupValues[2].padStart(5, '0')
                            for (prefix in listOf("", "1", "118")) {
                                val did = "$prefix$letters$digits"
                                add("https://pics.dmm.co.jp/digital/video/$did/${did}pl.jpg")
                            }
                        }
                    }
                }
                var coverIdx by remember(video.id, video.thumbnailUrl) {
                    mutableIntStateOf(0)
                }
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(coverCandidates.getOrNull(coverIdx))
                        .apply {
                            if (coverIdx == 0) setHeader("Referer", referer)
                        }
                        .setHeader("User-Agent", EXT_UA)
                        .size(512, 336)
                        .crossfade(false)
                        .build(),
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                    contentScale = ContentScale.Crop,
                    placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                    error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                    onError = {
                        if (coverIdx < coverCandidates.lastIndex) coverIdx++
                    }
                )
                if (video.playable) {
                    Box(
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF22C55E).copy(alpha = 0.92f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "可播放",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
                if (video.duration.isNotBlank()) {
                    Box(
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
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
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(32.dp)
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
                // JavDB 显示全名称，不截断
                maxLines = if (video.id.startsWith("javdb_com:")) 6 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ExternalWebScreen(title: String, url: String, onBack: () -> Unit) {
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    // JavDB 网页版：轮询检测登录态，登录成功保存账号名供主页/设置显示
    LaunchedEffect(url) {
        if (!url.contains("javdb.com")) return@LaunchedEffect
        repeat(120) {
            delay(1500)
            val wv = webViewRef ?: return@repeat
            wv.evaluateJavascript(FORCE_LIGHT_JS, null)
            val raw = suspendCancellableCoroutine<String?> { cont ->
                wv.evaluateJavascript(JAVDB_ACCOUNT_JS) { v ->
                    if (cont.isActive) cont.resume(v)
                }
            }
            val json = unwrapJsJsonExt(raw)
            if (json?.optBoolean("logged") == true) {
                val name = json.optString("name")
                if (name.isNotBlank() &&
                    JavDbAccountStore.name(context) != name
                ) {
                    JavDbAccountStore.save(context, name)
                    Toast.makeText(
                        context, "JavDB 已登录账号：$name", Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("$title 网页版", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(44.dp).glassCircle(tint = GlassColors.Accent)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回",
                            tint = GlassColors.AccentDeep
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { paddingValues ->
        AndroidView(
            factory = { ctx ->
                WebView(ctx.lightModeContext()).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.userAgentString = EXT_UA
                    // 深色模式 forceDark 把 JavDB 登录页压成黑屏：强制亮色
                    forceLightRendering()
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(
                            view: WebView?, pageUrl: String?,
                            favicon: android.graphics.Bitmap?
                        ) {
                            view?.evaluateJavascript(FORCE_LIGHT_JS, null)
                        }
                        override fun onPageFinished(view: WebView?, pageUrl: String?) {
                            view?.evaluateJavascript(FORCE_LIGHT_JS, null)
                        }
                    }
                    webViewRef = this
                    loadUrl(url)
                }
            },
            modifier = Modifier.fillMaxSize().padding(paddingValues)
        )
    }
}
