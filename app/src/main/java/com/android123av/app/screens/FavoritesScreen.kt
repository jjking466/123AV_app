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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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

/**
 * RPG 风格红色呼吸灯边框：慢呼吸（2.4 秒一程，不用那么快），
 * 边框在深红与橙金辉光之间渐变，带外发光，像 RPG 稀有装备描边。
 */
@Composable
private fun Modifier.breathingRedBorder(): Modifier {
    val transition = rememberInfiniteTransition(label = "favBreath")
    val spec = infiniteRepeatable<Float>(
        animation = tween(durationMillis = 2400),
        repeatMode = RepeatMode.Reverse
    )
    val glow by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = spec,
        label = "favBreathGlow"
    )
    val color = androidx.compose.ui.graphics.lerp(
        Color(0xFF8E1414), Color(0xFFFF5722), glow
    )
    return this
        .shadow(
            elevation = (4 + 8 * glow).dp,
            shape = RoundedCornerShape(20.dp),
            clip = false,
            ambientColor = color,
            spotColor = color
        )
        .border(
            (2f + 1.5f * glow).dp,
            color.copy(alpha = 0.55f + 0.45f * glow),
            RoundedCornerShape(20.dp)
        )
}


/**
 * JavDB 同步收藏文件夹卡：与收藏卡同款液态玻璃 + 红色呼吸灯边框，
 * 显示同步数量，点进文件夹看已收藏视频。
 */
@Composable
private fun JavDbFolderCard(folderTitle: String, count: Int, onClick: () -> Unit) {
    val context = LocalContext.current
    Box(modifier = Modifier.breathingRedBorder()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassCard(20.dp)
                .clickable {
                    com.android123av.app.utils.HapticUtils.vibrateClick(context)
                    onClick()
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF2E4A7A), Color(0xFF4A6FA5), Color(0xFF7A4A6B))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Folder,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(64.dp)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "$count 部",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = folderTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = "同步于 JavDB · 点按查看",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** 单张收藏卡（来源徽标 + 删除钮 + 红色呼吸灯边框），列表/网格共用。 */
@Composable
private fun FavoriteCard(video: Video, grid: Boolean, onVideoClick: (Video) -> Unit) {
    Box(modifier = Modifier.breathingRedBorder()) {
        if (grid) {
            VideoCardGridItem(video = video, onClick = { onVideoClick(video) })
        } else {
            VideoItem(video = video, onClick = { onVideoClick(video) })
        }
        Column(
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FavoriteSourceBadge(video)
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
    // 同步于 JavDB 的收藏收进文件夹，本地收藏直接显示
    val javDbSyncedIds = remember(username, favoritesVersion) {
        LocalFavoritesManager.javDbSyncedIds()
    }
    val javDbGroups = remember(username, favoritesVersion) {
        LocalFavoritesManager.javDbGrouped()
    }
    val javDbVideos = favoriteVideos.filter { it.id in javDbSyncedIds }
    val localVideos = favoriteVideos.filter { it.id !in javDbSyncedIds }
    var openFolder by remember { mutableStateOf<String?>(null) }
    val showJavDbFolder = openFolder != null
    LaunchedEffect(openFolder, javDbGroups) {
        if (openFolder != null && javDbGroups[openFolder].isNullOrEmpty()) openFolder = null
    }
    BackHandler(enabled = showJavDbFolder) { openFolder = null }

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (showJavDbFolder) {
                        IconButton(onClick = { openFolder = null }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "返回清单")
                        }
                    }
                },
                title = {
                    Column {
                        Text(if (showJavDbFolder) openFolder ?: "JavDB 清单" else "清单")
                        Text(
                            if (showJavDbFolder) "同步于 JavDB · ${javDbGroups[openFolder]?.size ?: 0} 部"
                            else if (username != null) "离线账号：$username"
                            else "访客清单（未登录）",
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
            if (username == null && !showJavDbFolder) {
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
                            "访客清单会在注册/登录后自动合并到账号",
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
                            "暂无清单视频",
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            if (username != null) "在视频详情页点爱心即可加入本账号清单"
                            else "在视频详情页点爱心即可加入清单，登录后自动合并",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            } else {
                val shownVideos = if (showJavDbFolder)
                    javDbGroups[openFolder] ?: emptyList() else localVideos
                val showFolderCard = !showJavDbFolder && javDbGroups.isNotEmpty()
                if (viewMode == ViewMode.LIST) {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 110.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (showFolderCard) {
                            javDbGroups.forEach { (name, videos) ->
                                item(key = "javdb_folder_$name") {
                                    JavDbFolderCard(name, videos.size) { openFolder = name }
                                }
                            }
                        }
                        items(shownVideos, key = { it.id }) { video ->
                            FavoriteCard(video, grid = false, onVideoClick = onVideoClick)
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 110.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (showFolderCard) {
                            javDbGroups.forEach { (name, videos) ->
                                item(key = "javdb_folder_$name") {
                                    JavDbFolderCard(name, videos.size) { openFolder = name }
                                }
                            }
                        }
                        items(shownVideos, key = { it.id }) { video ->
                            FavoriteCard(video, grid = true, onVideoClick = onVideoClick)
                        }
                    }
                }
            }
        }
    }
}
