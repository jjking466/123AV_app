package com.android123av.app.network

import android.app.Activity
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import com.android123av.app.models.*
import com.android123av.app.constants.AppConstants
import com.android123av.app.constants.NetworkConstants
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.io.IOException
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicBoolean
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 9 Build/AD1A.240411.003.A5; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/124.0.6367.54 Mobile Safari/537.36"

fun commonHeaders(): okhttp3.Headers {
    return okhttp3.Headers.Builder()
        .add("User-Agent", USER_AGENT)
        .add("Accept", "*/*")
        .add("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        .build()
}

fun apiHeaders(referer: String = ""): okhttp3.Headers {
    return okhttp3.Headers.Builder()
        .add("User-Agent", USER_AGENT)
        .add("Accept", "application/json, text/plain, */*")
        .add("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        .add("Referer", referer)
        .add("Origin", referer.removeSuffix("/"))
        .add("X-Requested-With", "XMLHttpRequest")
        .build()
}

/**
 * 最近一次直连解析成功时的 embed URL。实测 m3u8 与分片请求必须带
 * Referer（embed 域名）否则返回 403，播放器/下载请求需读取此值设置请求头。
 */
@Volatile
private var lastStreamReferer: String? = null

fun getStreamReferer(): String? = lastStreamReferer

fun setStreamReferer(referer: String?) { lastStreamReferer = referer }

/** 详情页 player(JSON.parse(...)) 中内嵌的分集 embed 信息。 */
data class PlayerEmbedPart(
    val number: Int,
    val name: String,
    val url: String
)

/**
 * 解析详情页 HTML 中 x-data="player(JSON.parse('[{...}]'), ...)" 内嵌的分集数组。
 * 数组是 JS 单引号字符串字面量，内含 \u0022、\\/ 等转义，先做 JS 反转义再按 JSON 解析。
 */
fun parsePlayerEmbeds(html: String): List<PlayerEmbedPart> {
    return try {
        val marker = "player(JSON.parse('"
        val markerDouble = "player(JSON.parse(\""
        val startQuote: Int
        val quote: Char
        val idx = html.indexOf(marker)
        if (idx >= 0) {
            startQuote = idx + marker.length
            quote = '\''
        } else {
            val idxDouble = html.indexOf(markerDouble)
            if (idxDouble < 0) return emptyList()
            startQuote = idxDouble + markerDouble.length
            quote = '"'
        }

        val raw = StringBuilder()
        var i = startQuote
        while (i < html.length) {
            val c = html[i]
            if (c == '\\' && i + 1 < html.length) {
                raw.append(c).append(html[i + 1])
                i += 2
                continue
            }
            if (c == quote) break
            raw.append(c)
            i++
        }

        val json = unescapeJsString(raw.toString())
        val array = JsonParser.parseString(json).asJsonArray
        array.mapNotNull { element ->
            val obj = element.asJsonObject
            val url = obj.get("url")?.takeIf { it.isJsonPrimitive }?.asString
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            PlayerEmbedPart(
                number = obj.get("number")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0,
                name = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString ?: "",
                url = url
            )
        }
    } catch (e: Exception) {
        emptyList()
    }
}

/** JS 字符串反转义：处理 \uXXXX、\\、\/、\'、\"、\n、\t、\r。 */
private fun unescapeJsString(s: String): String {
    val out = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length) {
            val next = s[i + 1]
            if (next == 'u' && i + 5 < s.length) {
                val code = s.substring(i + 2, i + 6).toIntOrNull(16)
                if (code != null) {
                    out.append(code.toChar())
                    i += 6
                    continue
                }
            }
            out.append(
                when (next) {
                    'n' -> '\n'
                    't' -> '\t'
                    'r' -> '\r'
                    else -> next
                }
            )
            i += 2
            continue
        }
        out.append(c)
        i++
    }
    return out.toString()
}

/**
 * 由分集 embed URL 直连解析 m3u8：GET {embed origin}/stream?id={/e/ 后的 hash}，
 * 返回 JSON {"status":"ok","media":{"stream":"...m3u8"}}。embed 域名可能轮换，
 * 一律从分集 URL 解析 origin，不硬编码。
 */
private fun resolveEmbedStreamUrl(embed: PlayerEmbedPart): String? {
    return try {
        val embedUrl = embed.url.toHttpUrlOrNull() ?: return null
        val hash = embedUrl.pathSegments.lastOrNull { it.isNotBlank() } ?: return null
        val streamApiUrl = embedUrl.newBuilder()
            .encodedPath("/stream")
            .query(null)
            .addQueryParameter("id", hash)
            .build()

        val request = Request.Builder()
            .url(streamApiUrl)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", embed.url)
            .build()

        getOkHttpClient().newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            val root = JsonParser.parseString(body).asJsonObject
            if (root.get("status")?.asString != "ok") return null
            val stream = root.getAsJsonObject("media")?.get("stream")?.asString
            if (stream.isNullOrBlank() || !stream.startsWith("http")) return null
            lastStreamReferer = embed.url
            stream
        }
    } catch (e: Exception) {
        null
    }
}

private fun fetchDetailHtml(videoId: String): String? {
    return try {
        val request = Request.Builder()
            .url(SiteManager.buildZhUrl("v/$videoId"))
            .headers(commonHeaders())
            .build()
        getOkHttpClient().newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    } catch (e: Exception) {
        null
    }
}

private fun selectEmbed(embeds: List<PlayerEmbedPart>, partIndex: Int): PlayerEmbedPart? =
    embeds.firstOrNull { it.number == partIndex + 1 }
        ?: embeds.getOrNull(partIndex)
        ?: embeds.firstOrNull()

/** 直连解析指定分集（0 起）的 m3u8，失败返回 null。阻塞调用，需在 IO 线程执行。 */
fun fetchDirectStreamUrlSync(videoId: String, partIndex: Int = 0): String? {
    if (videoId.isBlank() || videoId.startsWith("fav_")) return null
    val html = fetchDetailHtml(videoId) ?: return null
    val embed = selectEmbed(parsePlayerEmbeds(html), partIndex) ?: return null
    return resolveEmbedStreamUrl(embed)
}

suspend fun fetchDirectVideoUrl(videoId: String, partIndex: Int = 0): String? =
    withContext(Dispatchers.IO) { fetchDirectStreamUrlSync(videoId, partIndex) }

/** 直连解析全部分集的 m3u8；任一分集成功才返回，否则空列表（由调用方回退 WebView）。 */
fun fetchDirectVideoPartsSync(videoId: String): List<VideoPart> {
    if (videoId.isBlank() || videoId.startsWith("fav_")) return emptyList()
    val html = fetchDetailHtml(videoId) ?: return emptyList()
    val embeds = parsePlayerEmbeds(html)
    if (embeds.isEmpty()) return emptyList()
    val parts = embeds.map { embed ->
        VideoPart(
            name = embed.name.ifBlank { embed.number.toString() },
            url = resolveEmbedStreamUrl(embed)
        )
    }
    return if (parts.any { !it.url.isNullOrBlank() }) parts else emptyList()
}

private val videoUrlCache = object : LinkedHashMap<String, CachedVideoUrl>(NetworkConstants.VIDEO_URL_CACHE_SIZE, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedVideoUrl>?): Boolean {
        return size > NetworkConstants.VIDEO_URL_CACHE_SIZE
    }
}

private val cacheLock = Any()

private const val CACHE_EXPIRATION_MS = NetworkConstants.CACHE_EXPIRATION_MS

data class CachedVideoUrl(
    val url: String?,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun isExpired(): Boolean = System.currentTimeMillis() - timestamp > CACHE_EXPIRATION_MS
}

fun getCachedVideoUrl(videoId: String): String? {
    synchronized(cacheLock) {
        val cached = videoUrlCache[videoId]
        return when {
            cached == null -> null
            cached.isExpired() -> {
                videoUrlCache.remove(videoId)
                null
            }
            else -> cached.url
        }
    }
}

fun cacheVideoUrl(videoId: String, url: String?) {
    synchronized(cacheLock) {
        videoUrlCache[videoId] = CachedVideoUrl(url)
    }
}

fun clearVideoUrlCache() {
    synchronized(cacheLock) {
        videoUrlCache.clear()
    }
}

fun warmupCache(context: android.content.Context, videoId: String) {
    if (videoId.isBlank() || videoId.startsWith("fav_")) return

    CoroutineScope(Dispatchers.IO).launch {
        try {
            val url = fetchVideoUrlSync(videoId)
            cacheVideoUrl(videoId, url)
        } catch (_: Exception) {
        }
    }
}

suspend fun fetchVideoUrlParallel(context: android.content.Context, videoId: String, timeoutMs: Long = AppConstants.DEFAULT_TIMEOUT_MS, partIndex: Int = 0): String? = withContext(Dispatchers.IO) {
    if (videoId.isBlank()) {
        return@withContext null
    }

    val cacheKey = "$videoId#$partIndex"
    val cachedUrl = getCachedVideoUrl(cacheKey)
    if (cachedUrl != null) {
        return@withContext cachedUrl
    }

    val isFavorite = videoId.startsWith("fav_")

    var finalResult: String? = null

    try {
        withTimeout(timeoutMs) {
            coroutineScope {
                val httpDeferred = async {
                    if (isFavorite) {
                        null
                    } else {
                        try {
                            fetchVideoUrlSync(videoId, partIndex)
                        } catch (e: Exception) {
                            null
                        }
                    }
                }

                // WebView 打开详情页默认播放第 1 集，仅 partIndex=0 时可用作回退
                val webViewDeferred = async {
                    if (partIndex != 0) {
                        null
                    } else {
                        try {
                            fetchM3u8UrlWithWebViewFast(context, videoId)
                        } catch (e: Exception) {
                            null
                        }
                    }
                }

                // 直连优先：等 HTTP 结果，失败再用 WebView，避免先返回 null 的一方抢占结果
                finalResult = httpDeferred.await() ?: webViewDeferred.await()
            }
        }
    } catch (e: TimeoutCancellationException) {
        finalResult = tryFetchWithFallback(context, videoId, isFavorite, partIndex)
    } catch (e: Exception) {
        finalResult = tryFetchWithFallback(context, videoId, isFavorite, partIndex)
    }

    finalResult?.let { url ->
        cacheVideoUrl(cacheKey, url)
    }

    finalResult
}

private suspend fun tryFetchWithFallback(context: android.content.Context, videoId: String, isFavorite: Boolean, partIndex: Int = 0): String? {
    return try {
        if (isFavorite) {
            fetchM3u8UrlWithWebView(context, videoId)
        } else {
            fetchVideoUrlSync(videoId, partIndex)
                ?: if (partIndex == 0) fetchM3u8UrlWithWebView(context, videoId) else null
        }
    } catch (e: Exception) {
        null
    }
}

/**
 * 同步获取播放地址：优先直连解析详情页内嵌分集 embed 并请求 /stream，
 * 失败再回退旧的 HTML 正则解析。阻塞调用，需在 IO 线程执行。
 */
fun fetchVideoUrlSync(videoId: String, partIndex: Int = 0): String? {
    if (videoId.isBlank() || videoId.startsWith("fav_")) {
        return null
    }

    val html = fetchDetailHtml(videoId) ?: return null

    val embed = selectEmbed(parsePlayerEmbeds(html), partIndex)
    if (embed != null) {
        resolveEmbedStreamUrl(embed)?.let { return it }
    }

    return try {
        val doc = Jsoup.parse(html)

        val videoElement = doc.selectFirst("video")
        if (videoElement != null) {
            val videoUrl = videoElement.attr("src")
            if (videoUrl.isNotBlank()) {
                return videoUrl
            }
        }

        val scriptElements = doc.select("script")
        for (script in scriptElements) {
            val scriptContent = script.data()
            if (scriptContent.contains(".m3u8") || scriptContent.contains("source")) {
                val urlPattern = """(https?:\/\/[^"]+\.m3u8[^"]*)"""
                val matchResult = Regex(urlPattern).find(scriptContent)
                if (matchResult != null) {
                    return matchResult.groups[1]?.value
                }
            }
        }

        null
    } catch (e: Exception) {
        null
    }
}

suspend fun fetchM3u8UrlWithWebViewFast(context: android.content.Context, videoId: String, timeoutMs: Long = AppConstants.FAST_TIMEOUT_MS): String? = withContext(Dispatchers.IO) {
    if (videoId.isBlank()) {
        return@withContext null
    }

    val videoDetailUrl = SiteManager.buildZhUrl("v/$videoId")
    val result = CompletableDeferred<String?>()

    // 使用共享的 WebView 避免每次创建/销毁导致的冷启动延迟
    try {
        val foundResult = AtomicBoolean(false)
        val timeoutHandlerRef = arrayOf<Handler?>(null)
        val timeoutRunnableRef = arrayOf<Runnable?>(null)

        ImprovedVideoUrlFetcher.useSharedWebView(context) { currentWebView ->
            if (context is Activity && context.isFinishing) {
                if (!result.isCompleted) result.complete(null)
                return@useSharedWebView
            }

            // 清理逻辑：停止加载但不销毁共享 WebView
            val cleanup = {
                try {
                    timeoutHandlerRef[0]?.removeCallbacks(timeoutRunnableRef[0]!!)
                    Handler(Looper.getMainLooper()).post {
                        try {
                            currentWebView.stopLoading()
                        } catch (e: Exception) {
                        }
                    }
                } catch (e: Exception) {
                }
            }

            currentWebView.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url.toString()

                    if (foundResult.get() || result.isCompleted) {
                        return super.shouldInterceptRequest(view, request)
                    }

                    val urlLower = url.lowercase()
                    val isVideoFile = urlLower.endsWith(".m3u8") ||
                                     urlLower.endsWith(".mp4") ||
                                     urlLower.endsWith(".mpd") ||
                                     urlLower.contains(".m3u8?") ||
                                     urlLower.contains(".mp4?") ||
                                     urlLower.contains(".mpd?")

                    if (isVideoFile) {
                        if (foundResult.compareAndSet(false, true)) {
                            if (!result.isCompleted) result.complete(url)
                            cleanup()
                        }
                    }

                    return super.shouldInterceptRequest(view, request)
                }
            }

            timeoutHandlerRef[0] = Handler(context.mainLooper)
            timeoutRunnableRef[0] = Runnable {
                if (!result.isCompleted) {
                    foundResult.set(true)
                    result.complete(null)
                    cleanup()
                }
            }
            timeoutRunnableRef[0]?.let { timeoutHandlerRef[0]?.postDelayed(it, timeoutMs) }

            currentWebView.loadUrl(videoDetailUrl)
        }
    } catch (e: Exception) {
        if (!result.isCompleted) result.complete(null)
    }

    result.await()
}

/**
 * 获取全部分集播放地址：优先直连解析（详情页内嵌 embed + /stream），
 * 失败回退原有 WebView 逐集点击拦截。
 */
suspend fun fetchAllVideoParts(context: android.content.Context, videoId: String): List<VideoPart> = withContext(Dispatchers.IO) {
    if (videoId.isBlank()) {
        return@withContext emptyList()
    }
    val directParts = fetchDirectVideoPartsSync(videoId)
    if (directParts.isNotEmpty()) {
        return@withContext directParts
    }
    fetchAllVideoPartsWithWebView(context, videoId)
}

private suspend fun fetchAllVideoPartsWithWebView(context: android.content.Context, videoId: String): List<VideoPart> = withContext(Dispatchers.IO) {
    if (videoId.isBlank()) {
        return@withContext emptyList()
    }

    val videoDetailUrl = SiteManager.buildZhUrl("v/$videoId")
    val result = CompletableDeferred<List<VideoPart>>()
    val partsList = mutableListOf<VideoPart>()

    withContext(Dispatchers.Main) {
        var webView: WebView? = null
        var timeoutHandler: Handler? = null
        var timeoutRunnable: Runnable? = null
        val foundResult = AtomicBoolean(false)
        var currentPartIndex = 0
        var totalParts = 0
        var isProcessing = false
        var isDestroyed = false

        fun cleanup() {
            if (isDestroyed) return
            isDestroyed = true
            timeoutHandler?.removeCallbacks(timeoutRunnable!!)
            webView?.let { wv ->
                Handler(Looper.getMainLooper()).post {
                    wv.stopLoading()
                    wv.destroy()
                }
            }
        }

        try {
            if (context is Activity && context.isFinishing) {
                result.complete(emptyList())
                return@withContext
            }

            webView = WebView(context)
            val currentWebView = webView ?: return@withContext

            configureWebView(currentWebView)

            currentWebView.webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)

                    if (isProcessing) return

                    Handler(Looper.getMainLooper()).postDelayed({
                        if (isProcessing || isDestroyed) return@postDelayed

                        val script = """
                            (function() {
                                const parts = [];
                                const scenes = document.querySelectorAll('.switch__items .switch__btn, #scenes a');
                                scenes.forEach((link, index) => {
                                    parts.push({
                                        index: index,
                                        name: link.textContent.trim() || (index + 1).toString()
                                    });
                                });
                                return JSON.stringify(parts);
                            })();
                        """.trimIndent()

                        currentWebView.evaluateJavascript(script) { value ->
                            if (isDestroyed) return@evaluateJavascript

                            if (value == null || value == "null") {
                                result.complete(emptyList())
                                cleanup()
                                return@evaluateJavascript
                            }

                            var partsJson = value.trim()
                            if (partsJson.startsWith("\"") && partsJson.endsWith("\"")) {
                                partsJson = partsJson.substring(1, partsJson.length - 1)
                            }

                            partsJson = partsJson.replace("\\\"", "\"")

                            try {
                                val gson = Gson()
                                val jsonArray = com.google.gson.JsonParser.parseString(partsJson).asJsonArray
                                totalParts = jsonArray.size()

                                if (totalParts > 0) {
                                    isProcessing = true

                                    jsonArray.forEach { element ->
                                        val jsonObj = element.asJsonObject
                                        val partName = jsonObj.get("name")?.asString ?: ""
                                        partsList.add(VideoPart(partName, null))
                                    }

                                    clickNextPartByIndex(currentWebView, 0, partsList, result, foundResult, ::cleanup)
                                } else {
                                    result.complete(emptyList())
                                    cleanup()
                                }
                            } catch (e: Exception) {
                                result.complete(emptyList())
                                cleanup()
                            }
                        }
                    }, AppConstants.SHORT_TIMEOUT_MS)
                }

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url.toString()

                    if (!isProcessing || foundResult.get() || result.isCompleted) {
                        return super.shouldInterceptRequest(view, request)
                    }

                    val urlLower = url.lowercase()
                    val isVideoFile = urlLower.endsWith(".m3u8") ||
                                     urlLower.endsWith(".mp4") ||
                                     urlLower.endsWith(".mpd") ||
                                     urlLower.contains(".m3u8?") ||
                                     urlLower.contains(".mp4?") ||
                                     urlLower.contains(".mpd?")

                    if (isVideoFile && currentPartIndex < totalParts) {
                        val partName = partsList[currentPartIndex].name

                        val isMainVideo = urlLower.contains("/video.m3u8") ||
                                        urlLower.contains("/video.mp4") ||
                                        (!urlLower.contains("/qa/") && !urlLower.contains("/hq/") && !urlLower.contains("/sq/"))

                        if (isMainVideo) {
                            partsList[currentPartIndex] = VideoPart(partName, url)

                            Handler(Looper.getMainLooper()).postDelayed({
                                currentPartIndex++
                                if (currentPartIndex >= totalParts) {
                                    foundResult.set(true)
                                    result.complete(partsList.toList())
                                    cleanup()
                                } else {
                                    clickNextPartByIndex(currentWebView, currentPartIndex, partsList, result, foundResult, ::cleanup)
                                }
                            }, AppConstants.VERY_SHORT_TIMEOUT_MS)
                        }
                    }

                    return super.shouldInterceptRequest(view, request)
                }
            }

            timeoutHandler = Handler(context.mainLooper)
            timeoutRunnable = Runnable {
                if (!result.isCompleted) {
                    foundResult.set(true)
                    result.complete(partsList.toList())
                    cleanup()
                }
            }

            timeoutHandler.postDelayed(timeoutRunnable, AppConstants.LONG_TIMEOUT_MS)

            currentWebView.loadUrl(videoDetailUrl)

        } catch (e: Exception) {
            if (!result.isCompleted) result.complete(emptyList())
        }
    }

    result.await()
}

private fun clickNextPart(
    webView: WebView,
    partsArray: Array<Map<String, Any>>,
    partsList: MutableList<VideoPart>,
    result: CompletableDeferred<List<VideoPart>>,
    foundResult: AtomicBoolean,
    cleanup: () -> Unit
) {
    if (foundResult.get() || result.isCompleted) {
        cleanup()
        return
    }

    val currentIndex = partsList.size

    if (currentIndex >= partsArray.size) {
        return
    }

    val partInfo = partsArray[currentIndex]
    val partName = partInfo["name"]?.toString() ?: (currentIndex + 1).toString()
    partsList.add(VideoPart(partName, null))

    val script = """
        (function() {
            const scenes = document.querySelectorAll('.switch__items .switch__btn, #scenes a');
            if (scenes[$currentIndex]) {
                scenes[$currentIndex].click();
                return true;
            }
            return false;
        })();
    """.trimIndent()

    webView.evaluateJavascript(script) { value ->
        if (value == "false") {
            foundResult.set(true)
            result.complete(partsList.toList())
            cleanup()
        }
    }
}

private fun clickNextPartByIndex(
    webView: WebView,
    index: Int,
    partsList: MutableList<VideoPart>,
    result: CompletableDeferred<List<VideoPart>>,
    foundResult: AtomicBoolean,
    cleanup: () -> Unit
) {
    if (foundResult.get() || result.isCompleted) {
        cleanup()
        return
    }

    if (index >= partsList.size) {
        return
    }

    val script = """
        (function() {
            const scenes = document.querySelectorAll('.switch__items .switch__btn, #scenes a');
            if (scenes[$index]) {
                scenes[$index].click();
                return true;
            }
            return false;
        })();
    """.trimIndent()

    webView.evaluateJavascript(script) { value ->
        if (value == "false") {
            foundResult.set(true)
            result.complete(partsList.toList())
            cleanup()
        }
    }
}

fun initializeNetworkService(context: Context) {
    NetworkConfig.initialize(context)
}

/**
 * 同步 WebView 与 OkHttp 的 cookies（基于当前站点）。
 * 先把 WebView 的 cookies 写入 PersistentCookieJar，再把 OkHttp 的 cookies 写回 WebView，保证两端会话一致。
 */
fun syncCookiesForCurrentSite(context: Context) {
    try {
        val baseUrl = SiteManager.getCurrentBaseUrl()
        val httpUrl = baseUrl.toHttpUrlOrNull() ?: return

        val cookieManager = android.webkit.CookieManager.getInstance()

        // WebView -> OkHttp
        try {
            val cookieString = cookieManager.getCookie(baseUrl)
            if (!cookieString.isNullOrBlank()) {
                val parts = cookieString.split(";").mapNotNull { it.trim().takeIf { it.isNotEmpty() } }
                val cookies = parts.mapNotNull { part ->
                    val nv = part.split("=", limit = 2)
                    if (nv.size == 2) {
                        try {
                            okhttp3.Cookie.Builder()
                                .name(nv[0])
                                .value(nv[1])
                                .domain(httpUrl.host)
                                .path("/")
                                .build()
                        } catch (e: Exception) {
                            null
                        }
                    } else null
                }

                getPersistentCookieJar()?.let { jar ->
                    try {
                        jar.saveFromResponse(httpUrl, cookies)
                    } catch (e: Exception) {
                    }
                }
            }
        } catch (e: Exception) {
        }

        // OkHttp -> WebView
        try {
            val jar = getPersistentCookieJar()
            if (jar != null) {
                val okCookies = jar.loadForRequest(httpUrl)
                for (cookie in okCookies) {
                    try {
                        cookieManager.setCookie(baseUrl, cookie.toString())
                    } catch (e: Exception) {
                    }
                }
                // flush to persistent storage
                cookieManager.flush()
            }
        } catch (e: Exception) {
        }
    } catch (e: Exception) {
    }
}

fun getOkHttpClient(): OkHttpClient = NetworkConfig.getOkHttpClient()

fun getPersistentCookieJar(): PersistentCookieJar? = NetworkConfig.getPersistentCookieJar()

val gson = Gson()

private fun configureWebView(webView: WebView) {
    val settings = webView.settings
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = false
    settings.userAgentString = USER_AGENT
    settings.cacheMode = WebSettings.LOAD_NO_CACHE
    webView.setLayerType(View.LAYER_TYPE_NONE, null)
}

private fun buildPaginatedUrl(baseUrl: String, page: Int): String {
    return if (page > 1) {
        if (baseUrl.contains("?")) "$baseUrl&page=$page" else "$baseUrl?page=$page"
    } else {
        baseUrl
    }
}

suspend fun login(username: String, password: String): LoginResponse = withContext(Dispatchers.IO) {
    val loginUrl = SiteManager.buildZhUrl("ajax/user/signin")
    val currentBaseUrl = SiteManager.getCurrentBaseUrl()

    val requestBody = FormBody.Builder()
        .add("username", username)
        .add("password", password)
        .add("remember_me", "1")
        .build()

    val request = Request.Builder()
        .url(loginUrl)
        .post(requestBody)
        .header("Content-Type", "application/x-www-form-urlencoded")
        .headers(apiHeaders("$currentBaseUrl/"))
        .build()

    try {
        val response = getOkHttpClient().newCall(request).execute()
        if (response.isSuccessful) {
            val responseBody = response.body?.string() ?: ""
            gson.fromJson(responseBody, LoginResponse::class.java)
        } else {
            LoginResponse(
                status = response.code,
                result = null,
                messages = Messages(
                    all = listOf("登录失败: ${response.code}"),
                    keyed = listOf("登录失败: ${response.code}")
                )
            )
        }
    } catch (e: IOException) {
        LoginResponse(
            status = AppConstants.HTTP_STATUS_INTERNAL_ERROR,
            result = null,
            messages = Messages(
                all = listOf("网络错误: ${e.message}"),
                keyed = listOf("网络错误: ${e.message}")
            )
        )
    }
}

suspend fun resetPassword(
    username: String,
    email: String,
    newPassword: String,
    confirmPassword: String
): ResetPasswordResponse = withContext(Dispatchers.IO) {
    val resetUrl = SiteManager.buildZhUrl("ajax/user/reset")
    val currentBaseUrl = SiteManager.getCurrentBaseUrl()

    val requestJson = gson.toJson(mapOf(
        "username" to username,
        "email" to email,
        "password" to newPassword,
        "password_confirmation" to confirmPassword
    ))

    val requestBody = requestJson.toRequestBody("application/json".toMediaType())

    val request = Request.Builder()
        .url(resetUrl)
        .post(requestBody)
        .headers(apiHeaders("$currentBaseUrl/"))
        .build()

    try {
        val response = getOkHttpClient().newCall(request).execute()
        val responseBody = response.body?.string() ?: ""
        val apiResponse = gson.fromJson(responseBody, ResetPasswordResponse::class.java)
        apiResponse
    } catch (e: Exception) {
        ResetPasswordResponse(
            status = AppConstants.HTTP_STATUS_INTERNAL_ERROR,
            result = null,
            messages = Messages(
                all = listOf("网络错误: ${e.message}"),
                keyed = listOf("网络错误: ${e.message}")
            )
        )
    }
}

suspend fun fetchUserInfo(): UserInfoResponse = withContext(Dispatchers.IO) {
    val userInfoUrl = SiteManager.buildZhUrl("ajax/user/info")
    val currentBaseUrl = SiteManager.getCurrentBaseUrl()

    val request = Request.Builder()
        .url(userInfoUrl)
        .headers(apiHeaders("$currentBaseUrl/"))
        .build()

    try {
        val response = getOkHttpClient().newCall(request).execute()
        if (response.isSuccessful) {
            val responseBody = response.body?.string() ?: ""
            gson.fromJson(responseBody, UserInfoResponse::class.java)
        } else {
            UserInfoResponse(
                status = response.code,
                result = null
            )
        }
    } catch (e: IOException) {
        UserInfoResponse(
            status = AppConstants.HTTP_STATUS_INTERNAL_ERROR,
            result = null
        )
    }
}

data class EditProfileResponse(
    val status: Int,
    val result: Boolean?,
    val messages: Messages?
)

suspend fun editUserProfile(username: String, email: String): EditProfileResponse = withContext(Dispatchers.IO) {
    val editUrl = SiteManager.buildZhUrl("ajax/user/edit")
    val currentBaseUrl = SiteManager.getCurrentBaseUrl()

    val jsonBody = gson.toJson(mapOf("username" to username, "email" to email))
    val requestBody = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())

    val request = Request.Builder()
        .url(editUrl)
        .post(requestBody)
        .headers(apiHeaders("$currentBaseUrl/"))
        .build()

    try {
        val response = getOkHttpClient().newCall(request).execute()
        if (response.isSuccessful) {
            val responseBody = response.body?.string() ?: ""
            gson.fromJson(responseBody, EditProfileResponse::class.java)
        } else {
            EditProfileResponse(
                status = response.code,
                result = null,
                messages = Messages(
                    all = listOf("修改失败: ${response.code}"),
                    keyed = listOf("修改失败: ${response.code}")
                )
            )
        }
    } catch (e: IOException) {
        EditProfileResponse(
            status = AppConstants.HTTP_STATUS_INTERNAL_ERROR,
            result = null,
            messages = Messages(
                all = listOf("网络错误: ${e.message}"),
                keyed = listOf("网络错误: ${e.message}")
            )
        )
    }
}

suspend fun fetchVideosDataWithResponse(url: String, page: Int = 1): Pair<List<Video>, String> = withContext(Dispatchers.IO) {
    val fullUrl = buildPaginatedUrl(url, page)

    val currentBaseUrl = SiteManager.getCurrentBaseUrl()

    val request = Request.Builder()
        .url(fullUrl)
        .headers(commonHeaders())
        .header("Origin", "$currentBaseUrl/")
        .header("Referer", "$currentBaseUrl/")
        .cacheControl(okhttp3.CacheControl.Builder().maxStale(1, TimeUnit.HOURS).build())
        .build()

    try {
        val response = getOkHttpClient().newCall(request).execute()

        if (response.isSuccessful) {
            val html = response.body?.string() ?: ""
            val (videos, _) = parseVideosFromHtml(html)
            Pair(videos, html)
        } else {
            Pair(emptyList(), "")
        }
    } catch (e: IOException) {
        Pair(emptyList(), "")
    }
}

suspend fun fetchVideosData(url: String, page: Int = 1): List<Video> {
    val (videos, _) = fetchVideosDataWithResponse(url, page)
    return videos
}

/**
 * 每页 20 条：站点固定每页 12 条（per_page/limit 参数无效，实测），
 * 按 UI 页偏移合并请求 2-3 个站点页凑满 20 条，分页信息换算为 UI 页。
 */
suspend fun fetchVideosPage20(url: String, uiPage: Int): Pair<List<Video>, PaginationInfo> {
    val pageSize = 20
    val sitePageSize = 12
    val offset = (uiPage - 1) * pageSize
    var sitePage = offset / sitePageSize + 1
    var skip = offset % sitePageSize
    val result = mutableListOf<Video>()
    var siteInfo: PaginationInfo? = null
    while (result.size < pageSize) {
        val (videos, html) = fetchVideosDataWithResponse(url, sitePage)
        if (html.isNotEmpty() && siteInfo == null) {
            siteInfo = parsePaginationInfo(Jsoup.parse(html))
        }
        if (videos.isEmpty()) break
        result += videos.drop(skip)
        skip = 0
        if (siteInfo != null && sitePage >= siteInfo.totalPages) break
        sitePage++
    }
    val totalSitePages = siteInfo?.totalPages ?: 1
    val totalUiPages = maxOf(1, (totalSitePages * sitePageSize + pageSize - 1) / pageSize)
    val info = PaginationInfo(
        currentPage = uiPage,
        totalPages = totalUiPages,
        hasNextPage = uiPage < totalUiPages,
        hasPrevPage = uiPage > 1,
        totalResults = siteInfo?.totalResults ?: 0,
        categoryTitle = siteInfo?.categoryTitle ?: "",
        videoCount = siteInfo?.videoCount ?: "",
        currentSort = siteInfo?.currentSort ?: "",
        sortOptions = siteInfo?.sortOptions ?: emptyList(),
        actressDetail = siteInfo?.actressDetail
    )
    return Pair(result.distinctBy { it.id }.take(pageSize), info)
}

suspend fun fetchVideoUrl(videoId: String, partIndex: Int = 0): String? = withContext(Dispatchers.IO) {
    fetchVideoUrlSync(videoId, partIndex)
}

suspend fun fetchM3u8UrlWithWebView(context: android.content.Context, videoId: String): String? =
    fetchM3u8UrlWithWebViewFast(context, videoId, AppConstants.FAST_TIMEOUT_MS)

fun parseVideosFromHtml(html: String): Pair<List<Video>, PaginationInfo> {
    val videos = mutableListOf<Video>()
    val doc: Document = Jsoup.parse(html)

    // 新站列表卡片：div.card（旧站为 div.box-item，保留兜底）
    val videoElements = doc.select("div.card").ifEmpty { doc.select("div.box-item") }

    videoElements.forEachIndexed { index, element ->
        val linkElement = element.selectFirst("a.card__link")
            ?: element.selectFirst("a.card__cover")
            ?: element.selectFirst("div.detail a")
        val href = linkElement?.attr("href") ?: ""
        // 推荐区模板卡片的 href 是 Alpine 绑定（:href），无真实链接，跳过
        if (href.isBlank() || !href.contains("/v/")) return@forEachIndexed

        val thumbnailUrl = element.selectFirst("img.card__img")?.attr("src")
            ?: element.select("div.thumb img.lazyload").attr("data-src")

        val title = element.selectFirst("h3.card__title a")?.text()
            ?: element.select("div.detail a").text()
            ?: "未知标题"

        val duration = element.selectFirst("span.card__dur")?.text()
            ?: element.select("div.duration").text()
            ?: ""

        val rawId = href.substringAfterLast("/").substringBefore("?")
        val id = rawId.ifEmpty { "video_${System.currentTimeMillis()}_$index" }

        // 新站卡片 x-data="save({ type: 'title', id: 123, ... })" 中的数字 ID
        val xData = element.attr("x-data") ?: ""
        val favouriteCount = Regex("id:\\s*(\\d+)").find(xData)?.groupValues?.get(1)?.toIntOrNull()
            ?: element.select("div.favourite").firstOrNull()?.let { el ->
                Regex("Favourite\\('movie',\\s*(\\d+),").find(el.attr("v-scope") ?: "")
                    ?.groupValues?.get(1)?.toIntOrNull() ?: 0
            } ?: 0

        videos.add(Video(id, title, duration, thumbnailUrl, favouriteCount = favouriteCount))
    }

    if (videos.isEmpty()) {
        return Pair(emptyList(), PaginationInfo(1, 1, false, false))
    }

    val paginationInfo = parsePaginationInfo(doc)

    return Pair(videos, paginationInfo)
}

 suspend fun searchVideos(query: String, page: Int = 1): Pair<List<Video>, PaginationInfo> = withContext(Dispatchers.IO) {
    if (query.isBlank()) return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))

    val encodedQuery = java.net.URLEncoder.encode(query, "UTF-8")
    val searchUrl = SiteManager.buildZhUrl("search?keyword=$encodedQuery")

    fetchVideosPage20(searchUrl, page)
}

suspend fun fetchUserFavorites(page: Int = 1): Pair<List<Video>, PaginationInfo> = withContext(Dispatchers.IO) {
    val currentBaseUrl = SiteManager.getCurrentBaseUrl()
    val favoritesUrl = SiteManager.buildZhUrl("me/collection?page=$page")

    val request = Request.Builder()
        .url(favoritesUrl)
        .headers(commonHeaders())
        .header("Referer", "$currentBaseUrl/")
        .header("Origin", currentBaseUrl)
        .build()

    try {
        val response = getOkHttpClient().newCall(request).execute()

        if (response.isSuccessful) {
            val html = response.body?.string() ?: ""
            val (videos, pagination) = parseFavoritesFromHtml(html)
            return@withContext Pair(videos, pagination)
        } else {
            return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
        }
    } catch (e: Exception) {
        return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
    }
}

fun parseFavoritesFromHtml(html: String): Pair<List<Video>, PaginationInfo> {
    return try {
        parseVideosFromHtml(html)
    } catch (e: Exception) {
        Pair(emptyList(), PaginationInfo(1, 1, false, false))
    }
}

fun parsePaginationInfo(doc: Document): PaginationInfo {
    // 新站分页：.pager__pages a.is-on 为当前页，a[rel=last] 指向末页，
    // .pager__total 形如 "/ 5000"；旧站为 li.page-item，保留兜底。
    val currentPage = doc.selectFirst(".pager__pages a.is-on")?.text()?.toIntOrNull()
        ?: doc.selectFirst("li.page-item.active span.page-link")?.text()?.toIntOrNull()
        ?: 1

    var totalPages = currentPage
    doc.select(".pager__pages a[href]").forEach { link ->
        val pageNum = Regex("[?&]page=(\\d+)").find(link.attr("href"))
            ?.groupValues?.get(1)?.toIntOrNull()
        if (pageNum != null && pageNum > totalPages) totalPages = pageNum
    }
    doc.selectFirst(".pager__total")?.text()
        ?.replace("[^0-9]".toRegex(), "")?.toIntOrNull()
        ?.let { if (it > totalPages) totalPages = it }
    doc.select("li.page-item a.page-link").forEach { link ->
        val pageNum = link.text()?.toIntOrNull()
        if (pageNum != null && pageNum > totalPages) totalPages = pageNum
    }

    val hasNextPage = doc.select("a.pager__nav[rel*=next]").isNotEmpty() ||
        doc.select("li.page-item a.page-link[rel*=next]").isNotEmpty()
    val hasPrevPage = doc.select("a.pager__nav[rel*=prev]").isNotEmpty() ||
        doc.select("li.page-item a.page-link[rel*=prev]").isNotEmpty()

    val categoryTitle = doc.selectFirst("h1.pagehead__title")?.text()
        ?: doc.selectFirst("div.title h2")?.text()
        ?: doc.selectFirst("h1")?.text()
        ?: ""

    val videoCount = doc.selectFirst(".pagehead__count")?.text()
        ?: doc.selectFirst("div.title div.text-muted")?.text()
        ?: ""

    val totalResults = videoCount.replace("[^0-9]".toRegex(), "").toIntOrNull() ?: 0

    // 新站排序：filters 表单中 name=sort 的隐藏域为当前值，
    // 同组 .sel__opt 按钮的 @click 里带候选值与文案。
    var currentSort = ""
    val sortOptions = mutableListOf<com.android123av.app.models.SortOption>()
    val sortInput = doc.selectFirst("input[name=sort]")
    if (sortInput != null) {
        currentSort = sortInput.attr("value") ?: ""
        val container = sortInput.parent()
        container?.select("button.sel__opt")?.forEach { item ->
            val value = Regex("input\\.value='([^']*)'").find(item.attr("@click") ?: "")
                ?.groupValues?.get(1) ?: ""
            val title = item.text()?.trim() ?: ""
            if (title.isNotEmpty() && value.isNotEmpty()) {
                sortOptions.add(
                    com.android123av.app.models.SortOption(title, value, value == currentSort)
                )
            }
        }
    }
    if (currentSort.isEmpty()) {
        currentSort = doc.selectFirst("div.dropdown.show span.text-muted + span")?.text() ?: ""
    }

    // 女演员详情页头部：.ahero（旧站 div.detail.ml-4，保留兜底）
    val actressDetail = try {
        val hero = doc.selectFirst(".ahero")
        if (hero != null) {
            val name = hero.selectFirst(".ahero__name")?.text()?.trim()
                ?: hero.selectFirst("h1")?.text()?.trim() ?: ""
            val avatarStyle = hero.selectFirst(".ahero__avatar")?.attr("style") ?: ""
            val avatarUrl = Regex("url\\('?([^')]+)'?\\)").find(avatarStyle)
                ?.groupValues?.get(1) ?: ""
            val metaText = hero.selectFirst(".ahero__meta")?.text() ?: ""
            val statsText = hero.selectFirst(".ahero__stats")?.text() ?: ""
            val videoCountActress = Regex("([0-9,]+)\\s*(?:个)?视频").find(statsText + " " + metaText)
                ?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: 0
            if (name.isNotEmpty()) {
                com.android123av.app.models.ActressDetail(
                    name, avatarUrl, "", "", "", videoCountActress
                )
            } else null
        } else {
            val actressDetailElement = doc.selectFirst("div.detail.ml-4.text-left.title")
            val avatarUrl = doc.selectFirst("div.avatar img")?.attr("src")?.trim() ?: ""
            val name = actressDetailElement?.selectFirst("h3")?.text()?.trim() ?: ""
            if (actressDetailElement != null && name.isNotEmpty()) {
                com.android123av.app.models.ActressDetail(name, avatarUrl, "", "", "", 0)
            } else null
        }
    } catch (e: Exception) {
        null
    }

    return PaginationInfo(
        currentPage = currentPage,
        totalPages = totalPages,
        hasNextPage = hasNextPage || currentPage < totalPages,
        hasPrevPage = hasPrevPage || currentPage > 1,
        totalResults = totalResults,
        categoryTitle = categoryTitle,
        videoCount = videoCount,
        currentSort = currentSort,
        sortOptions = sortOptions,
        actressDetail = actressDetail
    )
}

suspend fun fetchVideoDetails(videoId: String): VideoDetails? = withContext(Dispatchers.IO) {
    try {
        val currentBaseUrl = SiteManager.getCurrentBaseUrl()
        val videoDetailUrl = SiteManager.buildZhUrl("v/$videoId")

        Log.d("VideoDetails", "🔗 访问视频详情页: $videoDetailUrl")

        val request = Request.Builder()
            .url(videoDetailUrl)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("Referer", "$currentBaseUrl/")
            .header("Origin", currentBaseUrl)
            .build()

        val response = getOkHttpClient().newCall(request).execute()

        if (response.isSuccessful) {
            val html = response.body?.string() ?: ""
            return@withContext parseVideoDetails(html)
        } else {
            return@withContext null
        }
    } catch (e: Exception) {
        return@withContext null
    }
}

suspend fun fetchFavouriteStatus(videoId: String): Boolean = withContext(Dispatchers.IO) {
    try {
        val favouriteStatusUrl = SiteManager.buildZhUrl("ajax/user/favourite/status?type=movie&id=$videoId")

        val request = Request.Builder()
            .url(favouriteStatusUrl)
            .headers(apiHeaders(SiteManager.buildZhUrl("v/$videoId")))
            .build()

        val response = getOkHttpClient().newCall(request).execute()

        if (response.isSuccessful) {
            val responseBody = response.body?.string() ?: ""
            val gson = Gson()
            val jsonElement = gson.fromJson(responseBody, com.google.gson.JsonElement::class.java)
            val result = jsonElement.asJsonObject.get("result")?.asBoolean ?: false
            return@withContext result
        } else {
            return@withContext false
        }
    } catch (e: Exception) {
        return@withContext false
    }
}

suspend fun toggleFavourite(videoId: String, isAdd: Boolean): Boolean = withContext(Dispatchers.IO) {
    try {
        val favouriteUrl = SiteManager.buildZhUrl("ajax/user/favourite")
        val action = if (isAdd) "add" else "remove"

        val formBody = FormBody.Builder()
            .add("action", action)
            .add("type", "movie")
            .add("id", videoId)
            .build()

        val request = Request.Builder()
            .url(favouriteUrl)
            .headers(apiHeaders(SiteManager.buildZhUrl("v/$videoId")))
            .post(formBody)
            .build()

        val response = getOkHttpClient().newCall(request).execute()
        return@withContext response.isSuccessful
    } catch (e: Exception) {
        return@withContext false
    }
}

suspend fun fetchNavigationMenu(): Pair<List<com.android123av.app.models.MenuSection>, String?> {
    return withContext(Dispatchers.IO) {
        try {
            val url = SiteManager.buildZhUrl("")
            val request = Request.Builder()
                .url(url)
                .headers(commonHeaders())
                .build()

            val response = getOkHttpClient().newCall(request).execute()
            if (response.isSuccessful) {
                val html = response.body?.string() ?: ""
                val menuSections = parseNavigationMenu(html)
                Pair(menuSections, null)
            } else {
                val errorMessage = when (response.code) {
                    500, 502, 503, 504 -> "服务器暂时无法响应，请稍后重试"
                    403, 407 -> "网络访问受限，请检查网络设置"
                    404 -> "服务暂时不可用"
                    in 400..499 -> "请求失败，请稍后重试"
                    in 500..599 -> "服务器错误，请稍后重试"
                    else -> "网络连接失败，请检查网络状态"
                }
                Pair(emptyList(), errorMessage)
            }
        } catch (e: Exception) {
            val errorMessage = when {
                e.message?.contains("Connection reset", ignoreCase = true) == true -> "网络连接被重置，请检查网络状态"
                e.message?.contains("Connection refused", ignoreCase = true) == true -> "无法连接到服务器，请检查网络"
                e.message?.contains("timeout", ignoreCase = true) == true -> "连接超时，请检查网络后重试"
                e.message?.contains("No address associated", ignoreCase = true) == true -> "网络不可用，请检查网络连接"
                e.message?.contains("Network is unreachable", ignoreCase = true) == true -> "网络不可达，请检查网络设置"
                e.message?.contains("socket", ignoreCase = true) == true -> "网络连接异常，请检查网络状态"
                else -> "网络连接失败，请检查网络设置后重试"
            }
            Pair(emptyList(), errorMessage)
        }
    }
}

suspend fun fetchActresses(url: String, page: Int = 1): Pair<List<com.android123av.app.models.Actress>, PaginationInfo> {
    return withContext(Dispatchers.IO) {
        try {
            val fullUrl = buildPaginatedUrl(url, page)

            val request = Request.Builder()
                .url(fullUrl)
                .headers(commonHeaders())
                .build()

            val response = getOkHttpClient().newCall(request).execute()

            if (response.isSuccessful) {
                val html = response.body?.string() ?: ""
                return@withContext parseActressesFromHtml(html)
            } else {
                return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
            }
        } catch (e: Exception) {
            return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
        }
    }
}

suspend fun fetchSeries(url: String, page: Int = 1): Pair<List<com.android123av.app.models.Series>, PaginationInfo> {
    return withContext(Dispatchers.IO) {
        try {
            val fullUrl = buildPaginatedUrl(url, page)

            val request = Request.Builder()
                .url(fullUrl)
                .headers(commonHeaders())
                .build()

            val response = getOkHttpClient().newCall(request).execute()

            if (response.isSuccessful) {
                val html = response.body?.string() ?: ""
                return@withContext parseSeriesFromHtml(html, fullUrl)
            } else {
                return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
            }
        } catch (e: Exception) {
            return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
        }
    }
}

suspend fun fetchGenres(url: String, page: Int = 1): Pair<List<com.android123av.app.models.Genre>, PaginationInfo> {
    return withContext(Dispatchers.IO) {
        try {
            val fullUrl = buildPaginatedUrl(url, page)

            val request = Request.Builder()
                .url(fullUrl)
                .headers(commonHeaders())
                .build()

            val response = getOkHttpClient().newCall(request).execute()

            if (response.isSuccessful) {
                val html = response.body?.string() ?: ""
                return@withContext parseGenresFromHtml(html, fullUrl)
            } else {
                return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
            }
        } catch (e: Exception) {
            return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
        }
    }
}

suspend fun fetchStudios(url: String, page: Int = 1): Pair<List<com.android123av.app.models.Studio>, PaginationInfo> {
    return withContext(Dispatchers.IO) {
        try {
            val fullUrl = buildPaginatedUrl(url, page)

            val request = Request.Builder()
                .url(fullUrl)
                .headers(commonHeaders())
                .build()

            val response = getOkHttpClient().newCall(request).execute()

            if (response.isSuccessful) {
                val html = response.body?.string() ?: ""
                return@withContext parseStudiosFromHtml(html, fullUrl)
            } else {
                return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
            }
        } catch (e: Exception) {
            return@withContext Pair(emptyList(), PaginationInfo(1, 1, false, false))
        }
    }
}
