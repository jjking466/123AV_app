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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android123av.app.VideoPlayerActivity
import com.android123av.app.models.Video
import com.android123av.app.network.setStreamReferer
import com.android123av.app.state.LocalFavoritesManager
import com.android123av.app.ui.GlassChip
import com.android123av.app.ui.glassCircle

/**
 * MissAV 站点页（WebView 兜底）。
 *
 * 实测 missav.ws / missav.ai / missav.live 均被 Cloudflare 挑战拦截（403），
 * OkHttp 直连抓取不可用；真机 WebView 是真实浏览器，可完成验证后浏览。
 * 页面内拦截 .m3u8 播放流，捕获后可一键转原生播放器（带 Referer）。
 * 收藏条目 ID 带 missav_ws: 前缀，与 123AV 收藏隔离不冲突。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MissAvWebScreen() {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageTitle by remember { mutableStateOf("MissAV") }
    var pageUrl by remember { mutableStateOf("https://missav.ws/cn") }
    var streamUrl by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    val favVersion = LocalFavoritesManager.version
    val favId = remember(pageUrl) {
        val code = pageUrl.substringAfter("missav.ws/").substringAfter("/")
            .substringBefore("?").substringBefore("#").trim('/')
        "missav_ws:$code"
    }
    val isFavorite = remember(favId, favVersion) {
        favId.length > "missav_ws:".length && LocalFavoritesManager.isFavorite(favId)
    }

    BackHandler(enabled = webView?.canGoBack() == true) {
        webView?.goBack()
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(pageTitle, maxLines = 1) },
                navigationIcon = {
                    IconButton(
                        onClick = { webView?.goBack() },
                        modifier = Modifier.glassCircle()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (favId.length <= "missav_ws:".length) {
                                Toast.makeText(context, "请先打开一个视频页面", Toast.LENGTH_SHORT).show()
                            } else {
                                val now = LocalFavoritesManager.toggle(
                                    Video(
                                        id = favId,
                                        title = pageTitle,
                                        duration = "",
                                        thumbnailUrl = null
                                    )
                                )
                                Toast.makeText(
                                    context,
                                    if (now) "已添加到收藏" else "已取消收藏",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        modifier = Modifier.glassCircle()
                    ) {
                        Icon(
                            if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "收藏"
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = { webView?.reload() },
                        modifier = Modifier.glassCircle()
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新")
                    }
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
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        // 沿用 v1.2.5 写死 UA（用户要求）
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(
                                view: WebView?, url: String?,
                                favicon: android.graphics.Bitmap?
                            ) {
                                isLoading = true
                                streamUrl = null
                                if (!url.isNullOrBlank()) pageUrl = url
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                isLoading = false
                                if (!url.isNullOrBlank()) pageUrl = url
                                view?.title?.takeIf { it.isNotBlank() }?.let { pageTitle = it }
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val url = request?.url?.toString().orEmpty()
                                if (url.contains(".m3u8")) {
                                    // 捕获播放流（不记录/不落盘 token，仅内存使用）
                                    view?.post { if (streamUrl == null) streamUrl = url }
                                }
                                return super.shouldInterceptRequest(view, request)
                            }
                        }
                        loadUrl("https://missav.ws/cn")
                        webView = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            val stream = streamUrl
            if (!stream.isNullOrBlank()) {
                GlassChip(
                    text = "原生播放",
                    selected = true,
                    leadingIcon = {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = Color.White
                        )
                    },
                    onClick = {
                        setStreamReferer(pageUrl)
                        val intent = Intent(context, VideoPlayerActivity::class.java)
                        intent.putExtra(
                            "video",
                            Video(
                                id = favId,
                                title = pageTitle,
                                duration = "",
                                thumbnailUrl = null,
                                videoUrl = stream
                            )
                        )
                        context.startActivity(intent)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 20.dp)
                )
            }
        }
    }
}
