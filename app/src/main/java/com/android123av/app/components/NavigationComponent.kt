package com.android123av.app.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android123av.app.AppDestinations
import com.android123av.app.ui.GlassColors

/**
 * iOS 26 液态玻璃悬浮底栏：
 * - 胶囊内部渲染模糊后的全局背景（自定义图片/流动颜色透出，模拟 backdrop blur 折射）
 * - 顶部镜面高光带 + 底部折射亮边 + 1dp 高光描边 + 柔和彩色阴影
 * - 选中胶囊以弹簧动画在选项间滑动（液态形变感），按压果冻缩放
 * - 向下滑动收缩为纯图标小胶囊，向上/切页恢复；单一 progress 驱动尺寸插值
 */
@Composable
fun AppNavigationBar(
    currentDestination: AppDestinations,
    onNavigateTo: (AppDestinations) -> Unit,
    onSearchClick: () -> Unit = {},
    compact: Boolean = false
) {
    val progress by animateFloatAsState(
        targetValue = if (compact) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "navCompactProgress"
    )
    fun lerpDp(from: Float, to: Float): Dp = (from + (to - from) * progress).dp

    val destinations = listOf(
        AppDestinations.HOME, AppDestinations.SEARCH,
        AppDestinations.FAVORITES, AppDestinations.PROFILE
    )
    val selectedIndex = destinations.indexOf(currentDestination).coerceAtLeast(0)
    // itemWidth 在 BoxWithConstraints 内按可用宽度计算，避免挤压搜索钮
    val capsuleHeight = lerpDp(64f, 52f)
    val iconSize = lerpDp(26f, 23f)
    val searchSize = lerpDp(64f, 52f)
    val labelAlpha = (1f - progress * 1.7f).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        // 纯悬浮：胶囊宽度 = 可用宽度 - 固定正圆搜索钮 - 间距，搜索钮永不被挤压变形
        val expandedCapsuleWidth = (maxWidth - searchSize - 10.dp).coerceAtLeast(52.dp)
        val capsuleWidth = expandedCapsuleWidth + (52.dp - expandedCapsuleWidth) * progress
        val itemWidth = ((expandedCapsuleWidth - 10.dp) / 4).coerceAtLeast(40.dp)
        val pillOffset by animateDpAsState(
            targetValue = itemWidth * selectedIndex,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
            label = "navPillOffset"
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 主胶囊
            LiquidGlassCapsule(
                modifier = Modifier
                    .height(capsuleHeight)
                    .width(capsuleWidth),
                shape = RoundedCornerShape(50)
            ) {
                Box(Modifier.padding(horizontal = 5.dp, vertical = 5.dp)) {
                    // 选中液态胶囊
                    Box(
                        modifier = Modifier
                            .offset(x = pillOffset)
                            .graphicsLayer { alpha = 1f - progress }
                            .width(itemWidth)
                            .fillMaxHeight()
                            .shadow(6.dp, RoundedCornerShape(50),
                                ambientColor = GlassColors.Accent.copy(alpha = 0.45f),
                                spotColor = GlassColors.Accent.copy(alpha = 0.45f))
                            .clip(RoundedCornerShape(50))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        GlassColors.Accent.copy(alpha = 0.95f),
                                        GlassColors.AccentDeep.copy(alpha = 0.90f)
                                    )
                                )
                            )
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0f))
                                )
                            )
                            .border(
                                1.dp,
                                Brush.linearGradient(
                                    listOf(Color.White.copy(alpha = 0.85f), Color.White.copy(alpha = 0.15f))
                                ),
                                RoundedCornerShape(50)
                            )
                    )
                    Row(Modifier.graphicsLayer { alpha = 1f - progress }) {
                        destinations.forEach { destination ->
                            val selected = destination == currentDestination
                            val interaction = remember { MutableInteractionSource() }
                            val pressed by interaction.collectIsPressedAsState()
                            val scale by animateFloatAsState(
                                if (pressed) 0.88f else 1f,
                                spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
                                label = "navItemScale"
                            )
                            Column(
                                modifier = Modifier
                                    .width(itemWidth)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .clickable(interactionSource = interaction, indication = null) {
                                        onNavigateTo(destination)
                                    }
                                    .graphicsLayer { scaleX = scale; scaleY = scale },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    destination.icon,
                                    contentDescription = destination.label,
                                    tint = if (selected) Color.White
                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                                    modifier = Modifier.size(iconSize)
                                )
                                if (labelAlpha > 0.01f) {
                                    Text(
                                        destination.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = (if (selected) Color.White
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f))
                                            .copy(alpha = labelAlpha),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    // 收缩态：只显示当前图标的小圆钮（参考视频效果）
                    if (progress > 0.01f) {
                        Box(
                            Modifier.matchParentSize().graphicsLayer { alpha = progress },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                destinations[selectedIndex].icon,
                                contentDescription = destinations[selectedIndex].label,
                                tint = GlassColors.AccentDeep,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }

            // 独立圆形液态玻璃搜索钮
            val searchInteraction = remember { MutableInteractionSource() }
            val searchPressed by searchInteraction.collectIsPressedAsState()
            val searchScale by animateFloatAsState(
                if (searchPressed) 0.86f else 1f,
                spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
                label = "searchScale"
            )
            LiquidGlassCapsule(
                modifier = Modifier
                    .requiredSize(searchSize)
                    .aspectRatio(1f)
                    .graphicsLayer { scaleX = searchScale; scaleY = searchScale }
                    .clickable(interactionSource = searchInteraction, indication = null) { onSearchClick() },
                shape = CircleShape
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "搜索",
                        tint = GlassColors.AccentDeep,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }
    }
}

/**
 * 液态玻璃容器：模糊全局背景透出 + 半透明染色 + 镜面高光 + 折射边。
 * 背景层放大 1.6 倍并模糊，模拟 iOS backdrop blur 的折射透光。
 */
@Composable
private fun LiquidGlassCapsule(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape,
    content: @Composable () -> Unit
) {
    val dark = isSystemInDarkTheme()
    Box(
        modifier = modifier
            .shadow(16.dp, shape,
                ambientColor = GlassColors.Accent.copy(alpha = 0.28f),
                spotColor = GlassColors.Accent.copy(alpha = 0.28f))
            .clip(shape)
    ) {
        // 纯悬浮玻璃：无贴图/背景层，半透明染色让下方滚动内容透出
        Box(
            Modifier.matchParentSize().background(
                Brush.linearGradient(
                    if (dark) listOf(
                        Color(0xFF4A2A44).copy(alpha = 0.46f),
                        Color(0xFF2E2447).copy(alpha = 0.42f),
                        Color(0xFF241E2E).copy(alpha = 0.50f)
                    ) else listOf(
                        Color.White.copy(alpha = 0.22f),
                        Color(0xFFFFE3EE).copy(alpha = 0.18f),
                        Color(0xFFDCE9FF).copy(alpha = 0.20f)
                    )
                )
            )
        )
        // 顶部镜面高光带
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.26f else 0.55f),
                        Color.White.copy(alpha = 0f),
                        Color.White.copy(alpha = 0f),
                        Color.White.copy(alpha = if (dark) 0.14f else 0.28f)
                    )
                )
            )
        )
        content()
        // 高光描边（折射边）
        Box(
            Modifier.matchParentSize().border(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.65f else 0.95f),
                        GlassColors.Accent.copy(alpha = 0.35f),
                        Color.White.copy(alpha = if (dark) 0.35f else 0.60f)
                    )
                ),
                shape
            )
        )
    }
}
