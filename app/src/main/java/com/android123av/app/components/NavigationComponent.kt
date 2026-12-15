package com.android123av.app.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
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
 * 向下滑动时 compact=true 收缩为紧凑小胶囊（只留图标），向上/顶部恢复。
 */
@Composable
fun AppNavigationBar(
    currentDestination: AppDestinations,
    onNavigateTo: (AppDestinations) -> Unit,
    onSearchClick: () -> Unit = {},
    compact: Boolean = false
) {
    val dark = isSystemInDarkTheme()
    val itemPaddingH by animateDpAsState(
        if (compact) 12.dp else 18.dp, tween(280), label = "navPadH"
    )
    val itemPaddingV by animateDpAsState(
        if (compact) 6.dp else 8.dp, tween(280), label = "navPadV"
    )
    val iconSize by animateDpAsState(
        if (compact) 20.dp else 23.dp, tween(280), label = "navIcon"
    )
    val searchSize by animateDpAsState(
        if (compact) 46.dp else 58.dp, tween(280), label = "navSearch"
    )
    val labelAlpha by animateFloatAsState(
        if (compact) 0f else 1f, tween(220), label = "navLabel"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.Transparent,
                        if (dark) Color.Black.copy(alpha = 0.45f)
                        else Color.White.copy(alpha = 0.45f)
                    )
                )
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .glassNav()
                    .animateContentSize(tween(280))
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                        if (!compact) {
                            Text(
                                destination.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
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
