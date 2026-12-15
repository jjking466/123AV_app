package com.android123av.app.screens

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.android123av.app.R
import com.android123av.app.network.SiteManager
import com.android123av.app.network.fetchVideosDataWithResponse
import com.android123av.app.network.parseVideosFromHtml
import com.android123av.app.ui.GlassColors
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 开屏页：黑色背景多列封面海报墙，整面 -8° 倾斜错落排布，
 * 列间竖排对应封面女优名/标题文字条，底部 Logo + 正在加载。
 *
 * 封面来源：站点周榜 /cn/all?sort=week，缓存池最多 48 张封面 URL，
 * 每次开屏随机抽 24 张打乱排布。缓存先行秒开，后台刷新更新缓存池。
 * 动画：封面依次浮现；结束时封面化作彩色粒子向上飘散（约 850ms），
 * 点击可跳过。最短展示约 1.2 秒，2.5 秒超时必进主页。
 */
private const val SPLASH_PREFS = "splash_covers"
private const val KEY_COVERS = "week_cover_urls"
private const val POOL_SIZE = 48
private const val DISPLAY_COUNT = 24

private enum class SplashPhase { SHOW, PARTICLE }

private data class SplashCover(val url: String, val label: String)

/** 从标题提取竖排文字：优先「—」后的人名/关键词，截断 6 字。 */
private fun coverLabel(title: String): String {
    val cleaned = title.substringAfter("—", title).substringAfter("-", title).trim()
    val cjk = cleaned.filter { it.code in 0x4E00..0x9FFF || it.code in 0x3040..0x30FF }
    val label = when {
        cjk.length >= 2 -> cjk.take(6)
        cleaned.isNotBlank() -> cleaned.take(8)
        else -> "精选"
    }
    return label
}

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    // 每次开屏从缓存池随机抽样打乱
    var covers by remember {
        mutableStateOf(loadCachedCovers(context).shuffled().take(DISPLAY_COUNT))
    }
    var phase by remember { mutableStateOf(SplashPhase.SHOW) }
    var finished by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun finish() {
        if (!finished) {
            finished = true
            onFinished()
        }
    }

    suspend fun playParticleAndFinish() {
        if (phase == SplashPhase.PARTICLE) return
        phase = SplashPhase.PARTICLE
        delay(850)
        finish()
    }

    LaunchedEffect(Unit) {
        val startedAt = System.currentTimeMillis()
        val refresh = launch {
            try {
                val urls = fetchWeekCoverPool()
                if (urls.isNotEmpty()) {
                    saveCachedCovers(context, urls)
                    if (covers.isEmpty()) {
                        covers = urls.shuffled().take(DISPLAY_COUNT)
                    }
                }
            } catch (e: Exception) {
                // 网络失败保留缓存/兜底背景
            }
        }
        withTimeoutOrNull(2500) {
            if (covers.isEmpty()) refresh.join()
        }
        val elapsed = System.currentTimeMillis() - startedAt
        if (elapsed < 1200) delay(1200 - elapsed)
        playParticleAndFinish()
    }

    val wallAlpha by animateFloatAsState(
        targetValue = if (phase == SplashPhase.PARTICLE) 0f else 1f,
        animationSpec = tween(700),
        label = "wallAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                // 点击跳过：展示中直接进入粒子过渡，粒子中直接进主页
                if (phase == SplashPhase.SHOW) {
                    scope.launch { playParticleAndFinish() }
                } else {
                    finish()
                }
            }
    ) {
        if (covers.isNotEmpty()) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = wallAlpha }) {
                PosterWall(covers)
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
            }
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

        if (phase == SplashPhase.PARTICLE) {
            // 一张封面放大突出后随粒子消散
            covers.firstOrNull()?.url?.let { hero ->
                val heroProgress = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    heroProgress.animateTo(1f, tween(850))
                }
                AsyncImage(
                    model = hero,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(150.dp)
                        .aspectRatio(0.72f)
                        .graphicsLayer {
                            val p = heroProgress.value
                            scaleX = 1f + 0.55f * p
                            scaleY = 1f + 0.55f * p
                            alpha = (1f - p * 1.4f).coerceIn(0f, 1f)
                        }
                        .clip(RoundedCornerShape(16.dp))
                )
            }
            ParticleDissolve()
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 56.dp)
                .graphicsLayer { alpha = wallAlpha },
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

/** 拉取周榜前几页封面组成缓存池（最多 48 张）。 */
private suspend fun fetchWeekCoverPool(): List<SplashCover> = coroutineScope {
    val pages = (1..4).map { page ->
        async {
            runCatching {
                val url = SiteManager.buildZhUrl("all?sort=week")
                val html = fetchVideosDataWithResponse(url, page).second
                parseVideosFromHtml(html).first
                    .mapNotNull { video ->
                        video.thumbnailUrl?.takeIf { it.isNotBlank() }
                            ?.let { SplashCover(it, coverLabel(video.title)) }
                    }
            }.getOrDefault(emptyList())
        }
    }
    pages.flatMap { it.await() }.distinctBy { it.url }.take(POOL_SIZE)
}

private data class Particle(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val size: Float,
    val color: Color,
    val delay: Float
)

/** 粒子消散：彩色粒子自海报墙位置向上飘散淡出（约 850ms）。 */
@Composable
private fun ParticleDissolve() {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(850))
    }
    val palette = listOf(
        Color(0xFFFF8FAB), Color(0xFFE85A83), Color(0xFFFFC2D4),
        Color(0xFFB388FF), Color(0xFFFFCC80), Color.White
    )
    val particles = remember {
        val random = Random(System.nanoTime())
        List(420) {
            // 起点按 4 列海报墙分布，突出封面列感
            val col = random.nextInt(4)
            Particle(
                x = (col + random.nextFloat()) / 4f,
                y = random.nextFloat(),
                vx = (random.nextFloat() - 0.5f) * 0.10f,
                vy = -(0.18f + random.nextFloat() * 0.30f),
                size = 2f + random.nextFloat() * 5f,
                color = palette[random.nextInt(palette.size)],
                delay = random.nextFloat() * 0.35f
            )
        }
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        val p = progress.value
        particles.forEach { particle ->
            val local = ((p - particle.delay) / (1f - particle.delay)).coerceIn(0f, 1f)
            if (local <= 0f) return@forEach
            val sway = sin((local * PI * 2 + particle.x * 10).toFloat()) * 0.012f
            val cx = (particle.x + particle.vx * local + sway) * size.width
            val cy = (particle.y + particle.vy * local) * size.height
            val alpha = (1f - local) * 0.95f
            drawCircle(
                color = particle.color.copy(alpha = alpha),
                radius = particle.size * (1f - local * 0.5f),
                center = Offset(cx, cy)
            )
        }
    }
}

/** 倾斜海报墙：4 列封面 + 列间竖排文字条，整面 -8° 并放大铺满，封面依次浮现。 */
@Composable
private fun PosterWall(covers: List<SplashCover>) {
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
            if (col > 0) VerticalTextStrip(covers[(col * perColumn) % covers.size].label)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .offset(y = if (col % 2 == 0) (-30).dp else 30.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (row in 0 until perColumn) {
                    val index = col * perColumn + row
                    val url = covers[index % covers.size].url
                    var visible by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        delay(index * 35L)
                        visible = true
                    }
                    val alpha by animateFloatAsState(
                        targetValue = if (visible) 1f else 0f,
                        animationSpec = tween(450),
                        label = "coverIn"
                    )
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.72f)
                            .graphicsLayer {
                                this.alpha = alpha
                                translationY = (1f - alpha) * 24f
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.DarkGray)
                    )
                }
            }
        }
    }
}

/** 竖排重复文字条：对应列封面的女优名/标题关键词逐字竖排重复。 */
@Composable
private fun VerticalTextStrip(label: String) {
    Column(
        modifier = Modifier
            .width(18.dp)
            .fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(9) {
            label.forEach { ch ->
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

private fun loadCachedCovers(context: Context): List<SplashCover> {
    val raw = context.getSharedPreferences(SPLASH_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_COVERS, null) ?: return emptyList()
    return try {
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i)
            if (obj != null) {
                obj.optString("url").takeIf { it.isNotBlank() }
                    ?.let { SplashCover(it, obj.optString("label").ifBlank { "精选" }) }
            } else {
                // 旧缓存只有 URL 字符串
                array.optString(i).takeIf { it.isNotBlank() }
                    ?.let { SplashCover(it, "精选") }
            }
        }
    } catch (e: Exception) {
        emptyList()
    }
}

private fun saveCachedCovers(context: Context, covers: List<SplashCover>) {
    val array = JSONArray()
    covers.forEach {
        array.put(JSONObject().put("url", it.url).put("label", it.label))
    }
    context.getSharedPreferences(SPLASH_PREFS, Context.MODE_PRIVATE)
        .edit().putString(KEY_COVERS, array.toString()).apply()
}
