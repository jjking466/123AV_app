package com.android123av.app.screens

import android.content.Intent
import androidx.compose.foundation.border
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.android123av.app.LoginActivity
import com.android123av.app.components.VideoCardGridItem
import com.android123av.app.components.VideoItem
import com.android123av.app.models.Video
import com.android123av.app.models.ViewMode
import com.android123av.app.state.LocalFavoritesManager
import com.android123av.app.state.OfflineAccountManager
import com.android123av.app.ui.GlassButton
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassCard

/** 收藏出处徽标：显示该视频是从哪个站点收藏的。 */
@Composable
private fun FavoriteSourceBadge(video: Video, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = "来源：" + favoriteSourceName(video.id),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White
        )
    }
}

/** 收藏时长徽标：时长必须看得见，无时长显示 --:--。 */
@Composable
private fun FavoriteDurationBadge(video: Video, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = "时长 " + video.duration.ifBlank { "--:--" },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}

/** 红色呼吸灯边框：边框透明度与粗细周期脉动。 */
@Composable
private fun Modifier.breathingRedBorder(): Modifier {
    val transition = rememberInfiniteTransition(label = "favBreath")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "favBreathAlpha"
    )
    val width by transition.animateFloat(
        initialValue = 1.5f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "favBreathWidth"
    )
    return this.border(
        width.dp, Color(0xFFE53935).copy(alpha = alpha), RoundedCornerShape(20.dp)
    )
}

/**
 * 本地收藏页：收藏归属当前离线账号（多账号隔离）；
 * 未登录为访客收藏，注册/登录后自动合并进账号。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    modifier: Modifier = Modifier,
    onVideoClick: (Video) -> Unit
) {
    val context = LocalContext.current
    // 视图切换持久化：旧 remember 切走再回来/重组就回退列表（真机反馈）
    val viewPrefs = remember {
        context.getSharedPreferences("fav_view", android.content.Context.MODE_PRIVATE)
    }
    var viewMode by remember {
        mutableStateOf(
            if (viewPrefs.getString("mode", "list") == "grid") ViewMode.GRID else ViewMode.LIST
        )
    }
    val username = OfflineAccountManager.currentUsername
    // 读 version / username 感知收藏与账号变化
    val favoritesVersion = LocalFavoritesManager.version
    val favoriteVideos = remember(username, favoritesVersion) {
        LocalFavoritesManager.favorites()
    }

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("收藏")
                        Text(
                            if (username != null) "离线账号：$username" else "访客收藏（未登录）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        viewMode = if (viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
                        viewPrefs.edit()
                            .putString("mode", if (viewMode == ViewMode.GRID) "grid" else "list")
                            .apply()
                    }) {
                        Icon(
                            imageVector = if (viewMode == ViewMode.LIST)
                                Icons.Default.Menu else Icons.Default.Apps,
                            contentDescription = "切换视图"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (username == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .glassCard()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("登录离线账号", fontWeight = FontWeight.Bold)
                        Text(
                            "访客收藏会在注册/登录后自动合并到账号",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    GlassButton(
                        text = "登录/注册",
                        prominent = true,
                        onClick = {
                            context.startActivity(Intent(context, LoginActivity::class.java))
                        }
                    )
                }
            }

            if (favoriteVideos.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(32.dp).glassCard().padding(28.dp)
                    ) {
                        Icon(
                            Icons.Default.Favorite,
                            contentDescription = null,
                            tint = GlassColors.Accent.copy(alpha = 0.7f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "暂无收藏视频",
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            if (username != null) "在视频详情页点爱心即可收藏到本账号"
                            else "在视频详情页点爱心即可收藏，登录后自动合并",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            } else if (viewMode == ViewMode.LIST) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 110.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(favoriteVideos, key = { it.id }) { video ->
                        Box(modifier = Modifier.breathingRedBorder()) {
                            VideoItem(video = video, onClick = { onVideoClick(video) })
                            Column(
                                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FavoriteSourceBadge(video)
                                FavoriteDurationBadge(video)
                            }
                            IconButton(
                                onClick = { LocalFavoritesManager.remove(video.id) },
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "取消收藏",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 110.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(favoriteVideos, key = { it.id }) { video ->
                        Box(modifier = Modifier.breathingRedBorder()) {
                            VideoCardGridItem(video = video, onClick = { onVideoClick(video) })
                            Column(
                                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FavoriteSourceBadge(video)
                                FavoriteDurationBadge(video)
                            }
                            IconButton(
                                onClick = { LocalFavoritesManager.remove(video.id) },
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "取消收藏",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
