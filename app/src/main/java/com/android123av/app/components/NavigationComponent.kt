package com.android123av.app.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android123av.app.AppDestinations
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassCircle
import com.android123av.app.ui.glassNav

/**
 * 悬浮大胶囊玻璃底栏 + 右侧独立圆形玻璃搜索按钮。
 * 图标放大、留白收紧；向下滑动时以单一进度缓动收缩为紧凑小胶囊（只留图标），
 * 向上/顶部恢复。所有尺寸由同一 progress 插值，避免多动画不同步的跳变感。
 */
@Composable
fun AppNavigationBar(
    currentDestination: AppDestinations,
    onNavigateTo: (AppDestinations) -> Unit,
    onSearchClick: () -> Unit = {},
    compact: Boolean = false
) {
    val dark = isSystemInDarkTheme()
    // 0 = 展开，1 = 收缩；统一缓动曲线驱动全部尺寸/透明度
    val progress by animateFloatAsState(
        targetValue = if (compact) 1f else 0f,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "navCompactProgress"
    )
    fun lerpDp(from: Float, to: Float) = (from + (to - from) * progress).dp

    val itemPaddingH = lerpDp(17f, 15f)
    val itemPaddingV = lerpDp(5f, 8f)
    val iconSize = lerpDp(27f, 23f)
    val searchSize = lerpDp(60f, 50f)
    val capsulePaddingH = lerpDp(6f, 5f)
    val capsulePaddingV = lerpDp(4f, 4f)
    val labelHeight = lerpDp(15f, 0f)
    val labelAlpha = (1f - progress * 1.6f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Transparent,
                        if (dark) Color.Black.copy(alpha = 0.40f)
                        else Color.White.copy(alpha = 0.40f)
                    )
                )
            )
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .glassNav()
                    .padding(horizontal = capsulePaddingH, vertical = capsulePaddingV),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    AppDestinations.HOME,
                    AppDestinations.SEARCH,
                    AppDestinations.FAVORITES,
                    AppDestinations.PROFILE
                ).forEach { destination ->
                    val selected = destination == currentDestination
                    Column(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (selected) Brush.linearGradient(
                                    listOf(
                                        GlassColors.Accent.copy(alpha = 0.92f),
                                        GlassColors.AccentDeep.copy(alpha = 0.88f)
                                    )
                                ) else Brush.linearGradient(
                                    listOf(Color.Transparent, Color.Transparent)
                                ),
                                CircleShape
                            )
                            .clickable { onNavigateTo(destination) }
                            .padding(horizontal = itemPaddingH, vertical = itemPaddingV),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            destination.icon,
                            contentDescription = destination.label,
                            tint = if (selected) Color.White
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(iconSize)
                        )
                        Box(
                            modifier = Modifier.height(labelHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                destination.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.graphicsLayer { alpha = labelAlpha }
                            )
                        }
                    }
                }
            }

            // 独立圆形玻璃搜索按钮
            Box(
                modifier = Modifier
                    .size(searchSize)
                    .glassCircle(tint = GlassColors.Accent)
                    .clickable { onSearchClick() },
                contentAlignment = Alignment.Center
            ) {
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
