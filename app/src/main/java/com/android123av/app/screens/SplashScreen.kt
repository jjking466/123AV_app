package com.android123av.app.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.android123av.app.R
import com.android123av.app.network.SiteManager
import com.android123av.app.network.fetchVideosDataWithResponse
import com.android123av.app.network.parseVideosFromHtml
import com.android123av.app.ui.GlassColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray

/**
 * 开屏页：黑色背景多列封面海报墙，整面 -8° 倾斜错落排布，
 * 列间竖排「123AV」重复文字条，底部 Logo + 正在加载。
 *
 * 封面来源：站点周榜 /cn/all?sort=week 前 24 个封面。
 * 缓存策略：封面 URL 列表存 SharedPreferences，下次开屏先用缓存秒开，
 * 后台刷新周榜并更新缓存；无缓存且网络失败用渐变+Logo 兜底。
 * 时长：最短展示约 1.2 秒，2.5 秒超时必进主页，不卡死开屏。
 */
private const val SPLASH_PREFS = "splash_covers"
private const val KEY_COVERS = "week_cover_urls"

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    var covers by remember { mutableStateOf(loadCachedCovers(context)) }

    LaunchedEffect(Unit) {
        val startedAt = System.currentTimeMillis()
        val refresh = launch {
            // 后台刷新周榜封面并更新缓存（不阻塞进入主页）
            try {
                val url = SiteManager.buildZhUrl("all?sort=week")
                val html = fetchVideosDataWithResponse(url, 1).second
                val urls = parseVideosFromHtml(html).first
                    .mapNotNull { it.thumbnailUrl }
                    .filter { it.isNotBlank() }
                    .take(24)
                if (urls.isNotEmpty()) {
                    covers = urls
                    saveCachedCovers(context, urls)
                }
            } catch (e: Exception) {
                // 网络失败保留缓存/兜底背景
            }
        }
        // 数据就绪（已有缓存或刷新完成）且最短展示后进入；2.5 秒超时必进
        withTimeoutOrNull(2500) {
            if (covers.isEmpty()) refresh.join()
        }
        val elapsed = System.currentTimeMillis() - startedAt
        if (elapsed < 1200) delay(1200 - elapsed)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (covers.isNotEmpty()) {
            PosterWall(covers)
            // 底部渐隐到黑色，衬托 Logo
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.25f),
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.92f)
                        )
                    )
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF2A1A22), Color.Black)
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.app_logo),
                contentDescription = "123AV",
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(18.dp))
            )
            Spacer(Modifier.height(14.dp))
            Row {
                Text(
                    "123",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    "AV",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = GlassColors.Accent
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = GlassColors.Accent
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "正在加载...",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** 倾斜海报墙：4 列封面 + 列间竖排文字条，整面 -8° 并放大铺满。 */
@Composable
private fun PosterWall(covers: List<String>) {
    val columns = 4
    val perColumn = 6
    Row(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                rotationZ = -8f
                scaleX = 1.35f
                scaleY = 1.35f
            }
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (col in 0 until columns) {
            if (col > 0) VerticalTextStrip()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .offset(y = if (col % 2 == 0) (-30).dp else 30.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (row in 0 until perColumn) {
                    val url = covers[(col * perColumn + row) % covers.size]
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.72f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.DarkGray)
                    )
                }
            }
        }
    }
}

/** 竖排重复文字条：「123AV」逐字竖排重复。 */
@Composable
private fun VerticalTextStrip() {
    Column(
        modifier = Modifier
            .width(18.dp)
            .fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(9) {
            "123AV".forEach { ch ->
                Text(
                    text = ch.toString(),
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 15.sp
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

private fun loadCachedCovers(context: Context): List<String> {
    val raw = context.getSharedPreferences(SPLASH_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_COVERS, null) ?: return emptyList()
    return try {
        val array = JSONArray(raw)
        (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
    } catch (e: Exception) {
        emptyList()
    }
}

private fun saveCachedCovers(context: Context, urls: List<String>) {
    val array = JSONArray()
    urls.forEach { array.put(it) }
    context.getSharedPreferences(SPLASH_PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_COVERS, array.toString()).apply()
}
