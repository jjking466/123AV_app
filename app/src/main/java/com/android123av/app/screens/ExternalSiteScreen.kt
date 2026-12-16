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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
import coil.compose.AsyncImage
import com.android123av.app.R
import com.android123av.app.VideoPlayerActivity
import com.android123av.app.models.Video
import com.android123av.app.models.VideoDetails
import com.android123av.app.network.getOkHttpClient
import com.android123av.app.network.setStreamReferer
import com.android123av.app.state.LocalFavoritesManager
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
import okhttp3.Request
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

enum class ExtSiteKind { JAVDB, APLOVESOON, HOHOJ, GENERIC_DIRECT, GENERIC_WEB }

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
    val loginUrl: String = ""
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
        ExtCategory("FC2", "/fc2")
    ),
    useWebViewExtract = true
)

val APLOVESOON_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.APLOVESOON,
    siteId = "aplovesoon_com",
    titleMain = "AV",
    titleAccent = "Porn",
    baseUrl = "https://aplovesoon.com",
    categories = listOf(
        ExtCategory("全部", "/"),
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
        ExtCategory("全部", "/"),
        ExtCategory("有码", "/search?type=censored&order=latest"),
        ExtCategory("无码", "/search?type=uncensored"),
        ExtCategory("中文", "/search?type=chinese"),
        ExtCategory("欧美", "/search?type=europe"),
        ExtCategory("丝袜美腿", "/main_ctg?id=1&name=x"),
        ExtCategory("巨乳美乳", "/main_ctg?id=9&name=x")
    ),
    useWebViewExtract = false
)


val MJV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "mjv001_com",
    titleMain = "MJV", titleAccent = "18AV", baseUrl = "https://mjv001.com",
    categories = listOf(
        ExtCategory("中文字幕", "/zh/chinese_IamOverEighteenYearsOld/19/index.html"),
        ExtCategory("有码", "/zh/censored_random/all/index.html"),
        ExtCategory("无码", "/zh/uncensored_random/all/index.html"),
        ExtCategory("薄码", "/zh/reducing-mosaic_random/all/index.html"),
        ExtCategory("素人", "/zh/amateurjav_random/all/index.html")
    ),
    useWebViewExtract = true,
    linkRegex = """/zh/([a-z\-]+_content/\d+/[^/]+\.html)""",
    detailPath = "/zh/{id}",
    searchPath = "/zh/chinese_random/all/index.html",
    pageStyle = "query_page"
)

val JABLE_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "jable_tv",
    titleMain = "Jable", titleAccent = ".TV", baseUrl = "https://jable.tv",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("最新", "/new-release/"),
        ExtCategory("热门", "/hot/"),
        ExtCategory("最近更新", "/latest-updates/")
    ),
    useWebViewExtract = true,
    linkRegex = """/videos/([a-z0-9\-]+)/""",
    detailPath = "/videos/{id}/",
    searchPath = "/search/{q}/",
    pageStyle = "query_page"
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
    linkRegex = """jav\.guru/(\d+-[a-z0-9\-]+)/""",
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
        ExtCategory("全部", "/"),
        ExtCategory("有码", "/censored/1/"),
        ExtCategory("无码", "/uncensored/1/"),
        ExtCategory("薄码", "/reducing-mosaic/1/")
    ),
    useWebViewExtract = false,
    linkRegex = """javmost\.ws/([A-Za-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/search/{q}/1/",
    pageStyle = "path_page"
)

val COSPLAYTELE_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "cosplaytele_com",
    titleMain = "Cosplay", titleAccent = "Tele", baseUrl = "https://cosplaytele.com",
    categories = listOf(
        ExtCategory("全部", "/"),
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
    kind = ExtSiteKind.GENERIC_WEB, siteId = "rouvod_xyz",
    titleMain = "肉", titleAccent = "视频", baseUrl = "https://rouvod.xyz",
    categories = listOf(
        ExtCategory("全部", "/home"),
        ExtCategory("热门", "/home?sort=hot"),
        ExtCategory("最新", "/home?sort=new")
    ),
    useWebViewExtract = true,
    linkRegex = """/(?:video|watch|detail|play)/([A-Za-z0-9\-_]+)""",
    detailPath = "/video/{id}",
    searchPath = "/search?keyword={q}",
    pageStyle = "query_page"
)

val SUPJAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "supjav_com",
    titleMain = "Sup", titleAccent = "Jav", baseUrl = "https://supjav.com",
    categories = listOf(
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
        ExtCategory("全部", "/"),
        ExtCategory("分类", "/2257")
    ),
    useWebViewExtract = false,
    linkRegex = """javchu\.com/(\d{3,})""",
    detailPath = "/{id}",
    searchPath = "/search?keyword={q}",
    pageStyle = "query_page"
)

val COSER_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "coser_tv",
    titleMain = "Coser", titleAccent = ".TV", baseUrl = "https://coser.tv",
    categories = listOf(
        ExtCategory("全部", "/zh-hans/"),
        ExtCategory("最新", "/zh-hans/latest/"),
        ExtCategory("热门", "/zh-hans/most-viewed/")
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
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = false,
    linkRegex = """wumaobi\.com/(\d+-\d+-\d+\.html)""",
    detailPath = "/{id}",
    searchPath = "/search/?keyword={q}",
    pageStyle = "query_page"
)

val COSPURI_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "cospuri_com",
    titleMain = "Cos", titleAccent = "Puri", baseUrl = "https://www.cospuri.com",
    categories = listOf(ExtCategory("全部", "/"), ExtCategory("模特", "/")),
    useWebViewExtract = false,
    linkRegex = """/model/([A-Za-z0-9\-]+)""",
    detailPath = "/model/{id}",
    searchPath = "/?s={q}",
    pageStyle = "query_page"
)

val LEGSJAPAN_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "legsjapan_com",
    titleMain = "Legs", titleAccent = "Japan", baseUrl = "https://www.legsjapan.com",
    categories = listOf(ExtCategory("全部", "/"), ExtCategory("Samples", "/")),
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
    pageStyle = "query_page"
)

val KISSJAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "kissjav_li",
    titleMain = "Kiss", titleAccent = "JAV", baseUrl = "https://kissjav.li",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("最新", "/latest-updates/"),
        ExtCategory("热门", "/most-popular/"),
        ExtCategory("JAV", "/categories/jav/"),
        ExtCategory("FC2", "/categories/fc2ppv/")
    ),
    useWebViewExtract = false,
    linkRegex = """/video/(\d+)/""",
    detailPath = "/video/{id}/",
    searchPath = "/search/?q={q}",
    pageStyle = "path_page"
)


val KANAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "kanav_ad",
    titleMain = "Kan", titleAccent = "AV", baseUrl = "https://kanav.ad",
    categories = listOf(
        ExtCategory("全部", "/"),
        ExtCategory("分类1", "/index.php/vod/type/id/1.html"),
        ExtCategory("热门", "/index.php/label/hot.html")
    ),
    useWebViewExtract = false,
    linkRegex = """/index\.php/vod/play/id/(\d+)/""",
    detailPath = "/index.php/vod/play/id/{id}/sid/1/nid/1.html",
    searchPath = "/index.php/vod/search/wd/{q}.html",
    pageStyle = "query_page"
)


val PORNBEST_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "pornbest_org",
    titleMain = "Porn", titleAccent = "Best", baseUrl = "https://pornbest.org",
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = false,
    linkRegex = """pornbest\.org/([a-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/?s={q}",
    pageStyle = "query_page"
)

val HPJAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "hpjav_com",
    titleMain = "HP", titleAccent = "JAV", baseUrl = "https://hpjav.com",
    categories = listOf(ExtCategory("全部", "/"), ExtCategory("分类", "/categories.php")),
    useWebViewExtract = false,
    linkRegex = """video\.php\?slug=([a-z0-9\-]+)""",
    detailPath = "/video.php?slug={id}",
    searchPath = "/?s={q}",
    pageStyle = "query_page"
)

val JAV777_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "jav777_xyz",
    titleMain = "JAV", titleAccent = "777", baseUrl = "https://jav777.xyz",
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = false,
    linkRegex = """jav777\.xyz/([a-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/?s={q}",
    pageStyle = "query_page"
)

val HELLOAVGIRLS_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "helloavgirls_com",
    titleMain = "HelloAV", titleAccent = "Girls", baseUrl = "https://helloavgirls.com",
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = true,
    linkRegex = """helloavgirls\.com/([a-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/?s={q}",
    pageStyle = "query_page"
)

val PORNA91_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "91porna_com",
    titleMain = "91", titleAccent = "Porna", baseUrl = "https://91porna.com",
    categories = listOf(ExtCategory("日本AV", "/comic/index/av"), ExtCategory("全部", "/")),
    useWebViewExtract = false,
    linkRegex = """/comic/([a-z0-9\-/]+)""",
    detailPath = "/comic/{id}",
    searchPath = "/search/?q={q}",
    pageStyle = "query_page"
)

val DFJAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "dfjav_com",
    titleMain = "飞机", titleAccent = "AV", baseUrl = "https://dfjav.com",
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = false,
    linkRegex = """dfjav\.com/([a-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/?s={q}",
    pageStyle = "query_page"
)

val SOMEAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "someav_com",
    titleMain = "Some", titleAccent = "AV", baseUrl = "https://someav.com",
    categories = listOf(ExtCategory("日本", "/cn/tag/日本"), ExtCategory("全部", "/cn")),
    useWebViewExtract = false,
    linkRegex = """/cn/video/(\d+)""",
    detailPath = "/cn/video/{id}",
    searchPath = "/cn/search/{q}",
    pageStyle = "query_page"
)

val PORN87_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "porn87_tv",
    titleMain = "Porn", titleAccent = "87", baseUrl = "https://porn87.tv",
    categories = listOf(ExtCategory("高清日本AV", "/main/tag?name=高清日本AV"), ExtCategory("全部", "/")),
    useWebViewExtract = false,
    linkRegex = """/main/html\?id=(\d+)""",
    detailPath = "/main/html?id={id}",
    searchPath = "/main/search?keyword={q}",
    pageStyle = "query_page"
)

val PLAYAV_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "playav_tv",
    titleMain = "Play", titleAccent = "AV", baseUrl = "https://playav.tv",
    categories = listOf(ExtCategory("周热门", "/show/32/by/hits_week/"), ExtCategory("全部", "/")),
    useWebViewExtract = false,
    linkRegex = """/v/(\d+)/""",
    detailPath = "/v/{id}/sid/1/nid/1/",
    searchPath = "/search/?q={q}",
    pageStyle = "query_page"
)

val VJ69_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_DIRECT, siteId = "69vj_com",
    titleMain = "69", titleAccent = "VJ", baseUrl = "https://69vj.com",
    categories = listOf(ExtCategory("重口味", "/topic/重口味"), ExtCategory("全部", "/")),
    useWebViewExtract = false,
    linkRegex = """/video/(\d+-[^/]+\.html)""",
    detailPath = "/video/{id}",
    searchPath = "/search/?q={q}",
    pageStyle = "query_page"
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
    titleMain = "X", titleAccent = "MoreX", baseUrl = "https://cn.xmorex.com",
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = true,
    linkRegex = """xmorex\.com/([a-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/search/{q}",
    pageStyle = "query_page"
)

val JAVRATE_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "javrate_com",
    titleMain = "Jav", titleAccent = "Rate", baseUrl = "https://javrate.com",
    categories = listOf(ExtCategory("全部", "/")),
    useWebViewExtract = true,
    linkRegex = """javrate\.com/([a-z0-9\-]{4,})/""",
    detailPath = "/{id}/",
    searchPath = "/?s={q}",
    pageStyle = "query_page"
)

val MELONSTUBE_CONFIG = ExtSiteConfig(
    kind = ExtSiteKind.GENERIC_WEB, siteId = "melonstube_com",
    titleMain = "Melons", titleAccent = "Tube", baseUrl = "https://melonstube.com",
    categories = listOf(ExtCategory("日本极端", "/zh/category/japanese-extreme"), ExtCategory("全部", "/zh")),
    useWebViewExtract = true,
    linkRegex = """/zh/([a-z0-9\-]{4,})/""",
    detailPath = "/zh/{id}/",
    searchPath = "/zh/search/{q}",
    pageStyle = "query_page"
)

private const val EXT_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

private fun extListUrl(config: ExtSiteConfig, category: ExtCategory, keyword: String?, page: Int): String {
    val enc = keyword?.let { URLEncoder.encode(it, "UTF-8") }
    return when (config.kind) {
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
        ExtSiteKind.GENERIC_DIRECT, ExtSiteKind.GENERIC_WEB -> {
            val base = if (enc != null) {
                config.baseUrl + config.searchPath.replace("{q}", enc)
            } else config.baseUrl + category.path
            if (page <= 1) base else when (config.pageStyle) {
                "path_page" -> base.trimEnd('/') + "/page/$page/"
                "query_p" -> base + (if (base.contains("?")) "&" else "?") + "p=$page"
                else -> base + (if (base.contains("?")) "&" else "?") + "page=$page"
            }
        }
    }
}

private fun extDetailUrl(config: ExtSiteConfig, rawId: String): String =
    config.baseUrl + config.detailPath.replace("{id}", rawId)

private fun fetchHtml(url: String, referer: String? = null): String? = try {
    val builder = Request.Builder().url(url).header("User-Agent", EXT_UA)
    if (referer != null) builder.header("Referer", referer)
    getOkHttpClient().newCall(builder.build()).execute().use { resp ->
        if (resp.isSuccessful) resp.body?.string() else null
    }
} catch (e: Exception) {
    null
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
                        thumbnailUrl = (resolved["coverUrl"] as? String)?.takeIf { it.isNotBlank() }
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
    val maxPage = Regex("""[?&]page=(\d+)""").findAll(html)
        .mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1
    return videos to maxPage
}

private data class MagnetItem(val name: String, val uri: String, val meta: String)

private data class ExtDetail(
    val title: String,
    val cover: String?,
    val stream: String?,
    val details: VideoDetails?,
    val infoText: String = "",
    val magnets: List<MagnetItem> = emptyList()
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
            ?.takeIf { it.isNotBlank() } ?: return@forEach
        videos.add(
            Video(
                id = "$siteId:$id",
                title = title,
                duration = "",
                thumbnailUrl = item.selectFirst("img")?.attr("src")?.takeIf { it.isNotBlank() }
            )
        )
    }
    val maxPage = Regex("""changePage\((\d+)\)""").findAll(html)
        .mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1
    return videos to maxPage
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
    "24-hours", "3-day", "7-day", "censored", "uncensored", "reducing-mosaic"
)

private fun parseGenericList(html: String, config: ExtSiteConfig): Pair<List<Video>, Int> {
    val doc = Jsoup.parse(html, config.baseUrl)
    val regex = Regex(config.linkRegex, RegexOption.IGNORE_CASE)
    val videos = mutableListOf<Video>()
    val seen = mutableSetOf<String>()
    doc.select("a[href]").forEach { a ->
        val href = a.absUrl("href").ifBlank { a.attr("href") }
        val rawId = regex.find(href)?.groupValues?.get(1) ?: return@forEach
        if (rawId.lowercase() in SKIP_SLUGS || !seen.add(rawId)) return@forEach
        var node: org.jsoup.nodes.Element? = a
        var img: org.jsoup.nodes.Element? = a.selectFirst("img")
        var title = img?.attr("alt")?.trim().orEmpty()
        var hops = 0
        while ((img == null || title.isBlank()) && node != null && hops < 4) {
            node = node.parent(); hops++
            if (node == null) break
            if (img == null) img = node.selectFirst("img")
            if (title.isBlank()) {
                title = node.selectFirst("h1,h2,h3,.title")?.text()?.trim().orEmpty()
            }
        }
        if (title.isBlank()) title = a.text().trim()
        if (title.isBlank() || title.length < 3) title = rawId
        val thumb = img?.let {
            it.attr("data-src").ifBlank { it.attr("data-lazy-src") }
                .ifBlank { it.absUrl("src") }
        }?.takeIf { it.isNotBlank() && !it.startsWith("data:") }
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
    val maxPage = Regex("""/page/(\d+)/|[?&]page=(\d+)""").findAll(html)
        .mapNotNull { (it.groupValues[1].ifBlank { it.groupValues[2] }).toIntOrNull() }
        .maxOrNull() ?: 1
    return videos.take(60) to maxPage
}

private fun extractLinks(doc: org.jsoup.nodes.Document): List<MagnetItem> {
    val links = mutableListOf<MagnetItem>()
    val seen = mutableSetOf<String>()
    doc.select("a[href]").forEach { a ->
        val href = a.absUrl("href").ifBlank { a.attr("href") }
        val text = a.text().trim()
        val isMagnet = href.startsWith("magnet:")
        val isDownload = text.contains("download", true) || text.contains("下载") ||
            text.contains("下載")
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

private fun parseGenericDetail(
    html: String, fallback: Video, config: ExtSiteConfig, detailUrl: String
): ExtDetail {
    val doc = Jsoup.parse(html, config.baseUrl)
    val title = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotBlank() }
        ?: doc.selectFirst("meta[property=og:title]")?.attr("content")
            ?.takeIf { it.isNotBlank() } ?: fallback.title
    val cover = doc.selectFirst("meta[property=og:image]")?.attr("content")
        ?.takeIf { it.isNotBlank() } ?: fallback.thumbnailUrl
    fun findStream(text: String): String? =
        Regex("""https?://[^"'\\ ]+\.m3u8[^"'\\ ]*""").find(text)?.value
            ?: Regex("""https?://[^"'\\ ]+\.mp4[^"'\\ ]*""").findAll(text)
                .map { it.value }
                .firstOrNull { !it.contains("preview", true) && !it.contains("9smv", true) }
    var stream = findStream(html)
    if (stream == null) {
        val iframeSrc = doc.select("iframe[src]").map { it.absUrl("src") }
            .firstOrNull {
                it.isNotBlank() && !it.contains("ads", true) &&
                    !it.contains("googletagmanager", true)
            }
        if (iframeSrc != null) {
            val embedHtml = fetchHtml(iframeSrc, referer = detailUrl)
            if (embedHtml != null) stream = findStream(embedHtml)
        }
    }
    val genres = doc.select("a[href*=/category/],a[href*=/tag/],a[href*=/genre]")
        .map { it.text().trim() }.filter { it.isNotBlank() && it.length <= 16 }
        .distinct().take(10)
    return ExtDetail(
        title = title, cover = cover, stream = stream,
        details = VideoDetails(
            code = "", releaseDate = "", duration = fallback.duration,
            performer = "", maker = "", genres = genres
        ),
        infoText = doc.selectFirst("meta[name=description]")?.attr("content") ?: "",
        magnets = extractLinks(doc)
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
    var title=(img&&img.alt)?img.alt:(lines.length?lines[0]:m[1]);
    seen[m[1]]=1;
    out.push({code:m[1],title:title,thumb:img?(img.getAttribute('data-src')||img.src||''):'',href:a.href});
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

private val JAVDB_DETAIL_JS = """
(function(){
  function meta(p){var e=document.querySelector('meta[property="'+p+'"]');return e?e.content:'';}
  var h1=document.querySelector('h1')||document.querySelector('h2');
  var info='';
  var panel=document.querySelector('.movie-panel-info')||document.querySelector('.panel-block')||document.querySelector('.video-detail');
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
  var streams=[],re=/https?:\/\/[^"'\\ ]+\.(m3u8|mp4)[^"'\\ ]*/g,mm;
  while((mm=re.exec(html))!==null){ if(streams.indexOf(mm[0])<0) streams.push(mm[0]); if(streams.length>=5) break; }
  var vids=document.querySelectorAll('video');
  for(var k=0;k<vids.length;k++){ var s=vids[k].src||(vids[k].querySelector('source')||{}).src; if(s&&streams.indexOf(s)<0) streams.push(s); }
  var magnets=[],mseen={};
  var mlinks=document.querySelectorAll('a[href^="magnet:"]');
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
  var bodyText=document.body?document.body.innerText:'';
  var dateM=bodyText.match(/(20\d{2})[-/](\d{1,2})[-/](\d{1,2})/);
  return JSON.stringify({
    title:(h1?h1.innerText.trim():'')||meta('og:title')||document.title||'',
    cover:meta('og:image'),info:info,genres:genres.slice(0,12),
    actresses:actresses.slice(0,8),streams:streams,magnets:magnets,
    releaseDate:dateM?dateM[0]:''
  });
})()
""".trimIndent()

private fun genericListJs(config: ExtSiteConfig): String {
    val pattern = config.linkRegex.replace("/", "\\/")
    return """
(function(){
  var seen={}, out=[];
  var re=new RegExp("$pattern","i");
  var anchors=document.querySelectorAll('a[href]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i];
    var m=(a.href||'').match(re);
    if(!m||seen[m[1]]) continue;
    var img=a.querySelector('img');
    var node=a, text='';
    for(var d=0;d<4&&node;d++){ node=node.parentElement; if(node) text=node.innerText||''; if(text.length>10) break; }
    if(!img&&node) img=node.querySelector('img');
    var lines=text.split('\n').map(function(x){return x.trim();}).filter(function(x){return x.length>2;});
    var title=(img&&img.alt)?img.alt:(lines.length?lines[0]:m[1]);
    seen[m[1]]=1;
    out.push({code:m[1],title:title,thumb:img?(img.getAttribute('data-src')||img.src||''):'',href:a.href});
    if(out.length>=60) break;
  }
  var maxPage=1;
  var pageLinks=document.querySelectorAll('a[href*="page"]');
  for(var j=0;j<pageLinks.length;j++){
    var pm=(pageLinks[j].href||'').match(/page[=\/](\d+)/);
    if(pm) maxPage=Math.max(maxPage,parseInt(pm[1],10));
  }
  return JSON.stringify({items:out,maxPage:maxPage,title:document.title||''});
})()
""".trimIndent()
}

private suspend fun WebView.evalJsExt(js: String): String? =
    suspendCancellableCoroutine { cont ->
        evaluateJavascript(js) { value -> if (cont.isActive) cont.resume(value) }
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
    var videos by remember(config.siteId) { mutableStateOf<List<Video>>(emptyList()) }
    var isLoading by remember(config.siteId) { mutableStateOf(true) }
    var statusText by remember(config.siteId) { mutableStateOf("正在加载…") }
    var errorText by remember(config.siteId) { mutableStateOf<String?>(null) }
    var searchOpen by remember(config.siteId) { mutableStateOf(false) }
    var searchQuery by remember(config.siteId) { mutableStateOf("") }
    var searchKeyword by remember(config.siteId) { mutableStateOf<String?>(null) }
    var resolving by remember(config.siteId) { mutableStateOf(false) }
    var javdbDetail by remember(config.siteId) { mutableStateOf<Pair<Video, ExtDetail>?>(null) }
    var loadJob by remember(config.siteId) { mutableStateOf<Job?>(null) }

    fun applyList(list: List<Video>, maxPage: Int) {
        videos = list
        totalPages = maxPage.coerceAtLeast(page)
        isLoading = false
        errorText = if (list.isEmpty()) "未获取到内容，可切换网页版浏览" else null
    }

    fun loadList() {
        loadJob?.cancel()
        val url = extListUrl(config, category, searchKeyword, page)
        loadJob = scope.launch {
            isLoading = true
            errorText = null
            statusText = if (config.useWebViewExtract) "正在通过站点验证并加载…" else "正在加载…"
            if (config.useWebViewExtract) {
                val wv = webView
                if (wv == null) { isLoading = false; return@launch }
                wv.loadUrl(url)
                val deadline = System.currentTimeMillis() + 40_000
                var result: JSONObject? = null
                while (System.currentTimeMillis() < deadline) {
                    delay(900)
                    val json = unwrapJsJsonExt(wv.evalJsExt(if (config.kind == ExtSiteKind.JAVDB) JAVDB_LIST_JS else genericListJs(config))) ?: continue
                    val items = json.optJSONArray("items")
                    if (items != null && items.length() >= 4) { result = json; break }
                    if (json.optString("title").contains("moment", ignoreCase = true)) {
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
                            id = "${config.siteId}:$code",
                            title = o.optString("title").ifBlank { code },
                            duration = "",
                            thumbnailUrl = o.optString("thumb").takeIf { it.isNotBlank() }
                        )
                    )
                }
                applyList(list, result.optInt("maxPage", 1))
            } else {
                val parsed = withContext(Dispatchers.IO) {
                    val html = fetchHtml(url) ?: return@withContext null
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
                ExtSiteKind.GENERIC_DIRECT -> {
                    val detailUrl = extDetailUrl(config, rawId)
                    val detail = withContext(Dispatchers.IO) {
                        fetchHtml(detailUrl)?.let { parseGenericDetail(it, video, config, detailUrl) }
                    }
                    resolving = false
                    when {
                        detail == null -> {
                            Toast.makeText(context, "详情加载失败，已为你打开网页版", Toast.LENGTH_LONG).show()
                            webFallbackUrl = detailUrl; showWebFallback = true
                        }
                        !detail.stream.isNullOrBlank() -> openPlayer(video, detail, detailUrl)
                        else -> javdbDetail = video to detail
                    }
                }
                ExtSiteKind.GENERIC_WEB, ExtSiteKind.JAVDB -> {
                    val wv = webView
                    val detailUrl = if (config.kind == ExtSiteKind.JAVDB) "${config.baseUrl}/v/$rawId" else extDetailUrl(config, rawId)
                    if (wv == null) { resolving = false; return@launch }
                    wv.loadUrl(detailUrl)
                    val deadline = System.currentTimeMillis() + 30_000
                    var json: JSONObject? = null
                    while (System.currentTimeMillis() < deadline) {
                        delay(900)
                        val j = unwrapJsJsonExt(wv.evalJsExt(JAVDB_DETAIL_JS))
                        if (j != null && j.optString("title").isNotBlank() &&
                            !j.optString("title").contains("moment", ignoreCase = true)
                        ) { json = j; break }
                    }
                    resolving = false
                    if (json == null) {
                        Toast.makeText(context, "详情加载失败，已为你打开网页版", Toast.LENGTH_LONG).show()
                        webFallbackUrl = detailUrl
                        showWebFallback = true
                        return@launch
                    }
                    val streams = json.optJSONArray("streams")
                    val stream = if (streams != null && streams.length() > 0) {
                        streams.optString(0).takeIf { it.isNotBlank() }
                    } else null
                    val genres = json.optJSONArray("genres")?.let { arr ->
                        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                    } ?: emptyList()
                    val actresses = json.optJSONArray("actresses")?.let { arr ->
                        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                    } ?: emptyList()
                    val detail = ExtDetail(
                        title = json.optString("title").ifBlank { video.title },
                        cover = json.optString("cover").takeIf { it.isNotBlank() } ?: video.thumbnailUrl,
                        stream = stream,
                        details = VideoDetails(
                            code = "", releaseDate = json.optString("releaseDate"),
                            duration = "", performer = actresses.joinToString("、"),
                            maker = "", genres = genres
                        ),
                        infoText = json.optString("info"),
                        magnets = json.optJSONArray("magnets")?.let { arr ->
                            (0 until arr.length()).mapNotNull { i ->
                                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                                val uri = o.optString("uri")
                                if (!uri.startsWith("magnet:")) null
                                else MagnetItem(
                                    name = o.optString("name").ifBlank { uri.take(60) },
                                    uri = uri,
                                    meta = o.optString("meta")
                                )
                            }
                        } ?: emptyList()
                    )
                    if (stream.isNullOrBlank()) {
                        // JavDB 通常无在线播放流：原生信息展示，不假装可播
                        javdbDetail = video to detail
                    } else {
                        openPlayer(video, detail, detailUrl)
                    }
                }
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
            if (config.useWebViewExtract) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.userAgentString = EXT_UA
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? = super.shouldInterceptRequest(view, request)
                            }
                            webView = this
                        }
                    },
                    modifier = Modifier.size(1.dp).alpha(0.01f).align(Alignment.TopStart)
                )
            }

            LaunchedEffect(config.siteId, webView) {
                if (videos.isEmpty() && (!config.useWebViewExtract || webView != null)) loadList()
            }

            Column(modifier = Modifier.fillMaxSize()) {
                if (searchOpen) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier.weight(1f).glassSurface(RoundedCornerShape(50))
                        ) {
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("搜索 ${config.titleMain}${config.titleAccent}…") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    if (searchQuery.isNotBlank()) {
                                        searchKeyword = searchQuery.trim(); page = 1; loadList()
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
                            text = "搜索", selected = true,
                            onClick = {
                                if (searchQuery.isNotBlank()) {
                                    searchKeyword = searchQuery.trim(); page = 1; loadList()
                                }
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    config.categories.forEach { cat ->
                        GlassChip(
                            text = cat.name,
                            selected = searchKeyword == null && category == cat,
                            onClick = {
                                category = cat; searchKeyword = null; page = 1; loadList()
                            }
                        )
                    }
                }

                if (config.loginUrl.isNotBlank()) {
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
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(videos, key = { it.id }) { video ->
                                    ExtGridCard(video = video, onClick = { openDetail(video) })
                                }
                                item(span = { GridItemSpan(2) }) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier.glassCapsule()
                                                .clickable(enabled = page > 1 && !isLoading) {
                                                    page -= 1; loadList()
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
                                            modifier = Modifier.glassCapsule(selected = true)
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
                                            modifier = Modifier.glassCapsule()
                                                .clickable(enabled = page < totalPages && !isLoading) {
                                                    page += 1; loadList()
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
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
                        .clickable { javdbDetail = null },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(0.88f).fillMaxHeight(0.86f)
                            .glassCard(24.dp)
                            .clickable { }
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = detail.cover,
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
                                            text = "复制磁力",
                                            onClick = {
                                                clipboard.setText(AnnotatedString(magnet.uri))
                                                Toast.makeText(context, "磁力链接已复制", Toast.LENGTH_SHORT).show()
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
                        Text(
                            text = if (config.kind == ExtSiteKind.JAVDB) "JavDB 为番号资料库，通常无在线播放流" else "未提取到在线播放流，可复制链接或网页版打开",
                            style = MaterialTheme.typography.bodySmall,
                            color = GlassColors.AccentDeep
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassChip(
                                text = if (LocalFavoritesManager.isFavorite(video.id)) "已收藏" else "收藏",
                                selected = LocalFavoritesManager.isFavorite(video.id),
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
        }
    }
}

@Composable
private fun ExtGridCard(video: Video, onClick: () -> Unit) {
    val favVersion = LocalFavoritesManager.version
    val isFavorite = remember(video.id, favVersion) { LocalFavoritesManager.isFavorite(video.id) }
    Box(
        modifier = Modifier.fillMaxWidth().glassCard(20.dp).clickable { onClick() }
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                    contentScale = ContentScale.Crop,
                    placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
                    error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
                )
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
                maxLines = 2,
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
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.userAgentString = EXT_UA
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = WebViewClient()
                    loadUrl(url)
                }
            },
            modifier = Modifier.fillMaxSize().padding(paddingValues)
        )
    }
}
