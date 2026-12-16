package com.android123av.app.ui

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.android123av.app.state.BackgroundConfig
import com.android123av.app.state.BackgroundManager
import com.android123av.app.state.BackgroundMode
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/**
 * iOS 26 Liquid Glass 液态玻璃风格封装（Compose 等效实现）。
 *
 * 单层半透明表面（更透）+ 1dp 白色高光渐变细描边 + 柔和阴影 + 大圆角，
 * 背景（流动颜色/自定义图片）能透过玻璃隐约可见。
 * 注意：不要再把 glass 修饰器套在 Material Card 外面，否则双层边框。
 */
/**
 * 全局强调色：由主题驱动（自定义主题色/系统动态色），默认品牌粉。
 * 用 Compose 状态承载，主题色变化时所有玻璃按钮/选中态/底栏同步刷新。
 */
object GlassColors {
    var Accent by mutableStateOf(Color(0xFFE85A83))
        private set
    var AccentDeep by mutableStateOf(Color(0xFFD6336C))
        private set

    fun update(accent: Color) {
        if (Accent == accent) return
        Accent = accent
        AccentDeep = Color(
            red = accent.red * 0.82f,
            green = accent.green * 0.82f,
            blue = accent.blue * 0.82f,
            alpha = 1f
        )
    }
}

/**
 * 当前背景主色：自定义壁纸取图片主色，流动颜色取当前配色首色。
 * 按压高亮等强调效果随壁纸/流动颜色变化。
 */
@Composable
fun backgroundAccentColor(): Color {
    val config by BackgroundManager.config.collectAsState()
    return Color(config.accentColor())
}

/**
 * 玻璃按压高亮点击：按下时叠一层当前背景主色的玻璃高亮（渐变淡入），
 * 不用默认灰色 ripple，避免二级菜单出现黑/灰条。
 */
@Composable
fun Modifier.glassPressClickable(
    shape: Shape = RoundedCornerShape(16.dp),
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val accent = backgroundAccentColor()
    val overlay by animateColorAsState(
        targetValue = if (pressed) accent.copy(alpha = 0.38f) else Color.Transparent,
        animationSpec = tween(120),
        label = "glassPress"
    )
    return this
        .clip(shape)
        .background(overlay, shape)
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled
        ) { onClick() }
}

/**
 * 全应用背景：按用户设置渲染流动颜色 / 自定义图片 / 默认渐变。
 * 开屏海报墙与播放器全屏自带黑底，不受影响。
 */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val config by BackgroundManager.config.collectAsState()
    Box(modifier = modifier.fillMaxSize()) {
        BackgroundLayer(config)
        content()
    }
}

@Composable
fun BackgroundLayer(config: BackgroundConfig) {
    val dark = isSystemInDarkTheme()
    when (config.mode) {
        BackgroundMode.IMAGE -> {
            val path = config.imagePath
            if (path != null && File(path).exists()) {
                var imageModifier = Modifier.fillMaxSize().scale(1.12f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    imageModifier = imageModifier.blur(config.blurDp.dp)
                }
                AsyncImage(
                    model = File(path),
                    contentDescription = null,
                    modifier = imageModifier,
                    contentScale = ContentScale.Crop
                )
                // 遮罩保证玻璃卡上文字可读
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            // 模糊越强遮罩越淡；低版本无 blur 时遮罩模拟
                            if (dark) listOf(
                                Color.Black.copy(alpha = 0.58f - config.blurDp / 30f * 0.25f),
                                Color.Black.copy(alpha = 0.72f - config.blurDp / 30f * 0.25f)
                            ) else listOf(
                                Color.White.copy(alpha = 0.42f - config.blurDp / 30f * 0.22f),
                                Color.White.copy(alpha = 0.56f - config.blurDp / 30f * 0.22f)
                            )
                        )
                    )
                )
            } else {
                FlowBackground(config.flowColors(), dark, config.blurDp)
            }
        }
        BackgroundMode.SOLID -> {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        if (dark) listOf(Color(0xFF1B1620), Color(0xFF241A26), Color(0xFF17141C))
                        else listOf(Color(0xFFFFF3F0), Color(0xFFFFE9EC), Color(0xFFF7F0EA))
                    )
                )
            )
        }
        BackgroundMode.FLOW -> FlowBackground(config.flowColors(), dark, config.blurDp)
    }
}

/** 流动颜色背景：3 个径向渐变色块缓慢漂移（18 秒往返，性能友好）。 */
@Composable
private fun FlowBackground(colorValues: List<Long>, dark: Boolean, blurDp: Float = 16f) {
    val colors = colorValues.map { Color(it) }
    val transition = rememberInfiniteTransition(label = "flowBg")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "flowPhase"
    )
    val base = if (dark) Color(0xFF17121C) else Color(0xFFFFF6F3)
    Canvas(modifier = Modifier.fillMaxSize().background(base)) {
        val w = size.width
        val h = size.height
        // 三个色块沿不同轨迹缓慢流动
        val centers = listOf(
            Offset(w * (0.22f + 0.16f * cos(t)), h * (0.18f + 0.10f * sin(t))),
            Offset(w * (0.82f + 0.14f * cos(t + 2.1f)), h * (0.42f + 0.14f * sin(t + 2.1f))),
            Offset(w * (0.45f + 0.20f * cos(t + 4.2f)), h * (0.85f + 0.08f * sin(t + 4.2f)))
        )
        val radius = maxOf(w, h) * (0.42f + blurDp / 30f * 0.55f)
        centers.forEachIndexed { i, center ->
            val color = colors.getOrElse(i) { colors.last() }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = (if (dark) 0.34f else 0.44f) + blurDp / 30f * 0.20f),
                        color.copy(alpha = 0f)
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
    }
    // 轻微提亮/压暗，保证前景可读
    Box(
        Modifier.fillMaxSize().background(
            if (dark) Color.Black.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.22f)
        )
    )
}

/** 玻璃表面修饰器：单层半透明填充 + 顶部高光 + 1dp 高光描边 + 柔和阴影。 */
@Composable
fun Modifier.glassSurface(
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color? = null,
    elevation: Dp = 5.dp
): Modifier {
    val dark = isSystemInDarkTheme()
    val blur by BackgroundManager.config.collectAsState()
    val blurRatio = blur.blurDp / 30f
    val base = when {
        tint != null -> tint.copy(alpha = (if (dark) 0.40f else 0.38f) - blurRatio * 0.14f)
        dark -> Color.White.copy(alpha = 0.15f - blurRatio * 0.08f)
        else -> Color.White.copy(alpha = 0.46f - blurRatio * 0.24f)
    }
    val sheen = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.16f else 0.28f),
            Color.White.copy(alpha = 0f)
        )
    )
    val highlight = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.50f else 0.90f),
            Color.White.copy(alpha = 0.15f),
            Color.White.copy(alpha = if (dark) 0.28f else 0.50f)
        )
    )
    return this
        .shadow(
            elevation, shape,
            ambientColor = GlassColors.Accent.copy(alpha = 0.12f),
            spotColor = GlassColors.Accent.copy(alpha = 0.12f)
        )
        .clip(shape)
        .background(base, shape)
        .background(sheen, shape)
        .border(1.dp, highlight, shape)
}

/** 玻璃卡片修饰器（圆角 24）。 */
@Composable
fun Modifier.glassCard(cornerRadius: Dp = 24.dp, tint: Color? = null): Modifier =
    glassSurface(RoundedCornerShape(cornerRadius), tint)

/** 玻璃胶囊修饰器（chips / 分集按钮 / 角标）；selected 时 accent tint。 */
@Composable
fun Modifier.glassCapsule(selected: Boolean = false): Modifier =
    glassSurface(
        RoundedCornerShape(50),
        tint = if (selected) GlassColors.Accent else null,
        elevation = if (selected) 7.dp else 3.dp
    )

/** 玻璃圆形修饰器（图标按钮）。 */
@Composable
fun Modifier.glassCircle(tint: Color? = null): Modifier =
    glassSurface(CircleShape, tint, elevation = 4.dp)

/**
 * 底部导航渐变玻璃：粉紫渐变半透明（非实色块），与全局流动/自定义背景
 * 渐变融合，高光描边；透明度足够保证图标文字清晰。
 */
@Composable
fun Modifier.glassNav(): Modifier = glassNavGradient(RoundedCornerShape(50))

/** 底栏独立搜索圆钮：与胶囊一致的粉紫渐变玻璃。 */
@Composable
fun Modifier.glassNavCircle(): Modifier = glassNavGradient(CircleShape)

@Composable
private fun Modifier.glassNavGradient(shape: Shape): Modifier {
    val dark = isSystemInDarkTheme()
    val gradient = if (dark) {
        Brush.linearGradient(
            listOf(
                Color(0xFF5B2A4A).copy(alpha = 0.62f),
                Color(0xFF3A2A5E).copy(alpha = 0.58f),
                Color(0xFF2A2230).copy(alpha = 0.66f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color(0xFFFFD6E4).copy(alpha = 0.58f),
                Color(0xFFE3D7FF).copy(alpha = 0.52f),
                Color(0xFFCFE4FF).copy(alpha = 0.55f)
            )
        )
    }
    val sheen = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = if (dark) 0.18f else 0.42f), Color.White.copy(alpha = 0f))
    )
    val highlight = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.55f else 0.95f),
            GlassColors.Accent.copy(alpha = 0.35f),
            Color.White.copy(alpha = if (dark) 0.30f else 0.55f)
        )
    )
    return this
        .shadow(10.dp, shape, ambientColor = GlassColors.Accent.copy(alpha = 0.22f),
            spotColor = GlassColors.Accent.copy(alpha = 0.22f))
        .clip(shape)
        .background(gradient, shape)
        .background(sheen, shape)
        .border(1.dp, highlight, shape)
}

/** 玻璃卡片容器（替代 Card + glassCard 的双层写法）。 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    tint: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    var m = modifier.glassCard(cornerRadius, tint)
    if (onClick != null) m = m.glassPressClickable(RoundedCornerShape(cornerRadius)) { onClick() }
    Box(modifier = m, content = content)
}

/** 玻璃胶囊 chip（替代 SuggestionChip/FilterChip 的实色质感）。 */
@Composable
fun GlassChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    var m = modifier.glassCapsule(selected = selected)
    if (onClick != null) m = m.glassPressClickable(RoundedCornerShape(50)) { onClick() }
    Row(
        modifier = m.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** 玻璃按钮：prominent 为 accent 玻璃，次要为半透明玻璃。 */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    enabled: Boolean = true
) {
    if (prominent) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.shadow(
                8.dp, RoundedCornerShape(50),
                ambientColor = GlassColors.Accent.copy(alpha = 0.35f),
                spotColor = GlassColors.Accent.copy(alpha = 0.35f)
            ),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = GlassColors.Accent.copy(alpha = 0.88f),
                contentColor = Color.White
            )
        ) { Text(text) }
    } else {
        Box(
            modifier = modifier
                .glassCapsule()
                .glassPressClickable(RoundedCornerShape(50), enabled = enabled) { onClick() }
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
            )
        }
    }
}

/**
 * 搜索页玻璃弹层：半透明玻璃面板，透出下层氛围。
 * - 设置了搜索页背景图片时：图片铺满（模糊强度随全局玻璃模糊设置）+ 遮罩；
 * - 未设置时：渲染全局背景（流动颜色/图片/渐变）作为氛围层；
 * - 搜索页透明度设置控制遮罩浓度（越大越不透明、文字越清晰）。
 */
@Composable
fun SearchGlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val config by BackgroundManager.config.collectAsState()
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(cornerRadius)
    val opacity = config.searchOpacity.coerceIn(0.2f, 1f)
    val highlight = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.55f else 0.95f),
            Color.White.copy(alpha = 0.18f),
            Color.White.copy(alpha = if (dark) 0.32f else 0.55f)
        )
    )
    Box(
        modifier = modifier
            .shadow(
                14.dp, shape,
                ambientColor = GlassColors.Accent.copy(alpha = 0.18f),
                spotColor = GlassColors.Accent.copy(alpha = 0.18f)
            )
            .clip(shape)
    ) {
        val searchImage = config.searchImagePath?.takeIf { File(it).exists() }
        if (searchImage != null) {
            var imageModifier = Modifier.fillMaxSize().scale(1.12f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                imageModifier = imageModifier.blur(config.blurDp.dp)
            }
            AsyncImage(
                model = File(searchImage),
                contentDescription = null,
                modifier = imageModifier,
                contentScale = ContentScale.Crop
            )
            // 遮罩浓度随透明度设置：低透明度时图片更鲜明，高时更易读
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        if (dark) listOf(
                            Color.Black.copy(alpha = 0.18f + opacity * 0.52f),
                            Color.Black.copy(alpha = 0.28f + opacity * 0.52f)
                        ) else listOf(
                            Color.White.copy(alpha = 0.10f + opacity * 0.58f),
                            Color.White.copy(alpha = 0.20f + opacity * 0.58f)
                        )
                    )
                )
            )
        } else {
            // 跟随全局背景氛围
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.92f }) {
                BackgroundLayer(config)
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        if (dark) listOf(
                            Color(0xFF241C2A).copy(alpha = opacity * 0.78f),
                            Color(0xFF1B1620).copy(alpha = opacity * 0.86f)
                        ) else listOf(
                            Color.White.copy(alpha = opacity * 0.72f),
                            Color(0xFFFFF3F0).copy(alpha = opacity * 0.80f)
                        )
                    )
                )
            )
        }
        // 顶部高光
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.14f else 0.30f),
                        Color.White.copy(alpha = 0f)
                    )
                )
            )
        )
        Box(Modifier.fillMaxSize().border(1.dp, highlight, shape))
        content()
    }
}
