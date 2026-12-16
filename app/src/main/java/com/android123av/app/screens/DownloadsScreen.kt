package com.android123av.app.screens

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.android123av.app.VideoPlayerActivity
import com.android123av.app.download.DownloadDatabase
import com.android123av.app.download.DownloadStatus
import com.android123av.app.download.DownloadTask
import com.android123av.app.download.M3U8DownloadManager
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassPressClickable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * 下载管理页（iOS 26 Liquid Glass 重做）：
 * 玻璃层用高不透明度染色（浅色 0.78 / 深色 0.62）+ 顶部镜面高光 +
 * 1dp 高光描边 + accent 柔和阴影，自定义背景透出但文字始终清晰；
 * 进度条为玻璃轨道 + accent 渐变填充 + 高光带。
 */
@Composable
private fun Modifier.downloadGlass(
    shape: Shape,
    selected: Boolean = false,
    elevation: androidx.compose.ui.unit.Dp = 6.dp
): Modifier {
    val dark = isSystemInDarkTheme()
    val base = when {
        selected -> GlassColors.Accent.copy(alpha = if (dark) 0.82f else 0.88f)
        dark -> Color(0xFF2A2230).copy(alpha = 0.62f)
        else -> Color.White.copy(alpha = 0.78f)
    }
    val sheen = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.20f else 0.45f),
            Color.White.copy(alpha = 0.06f),
            Color.White.copy(alpha = 0f)
        )
    )
    val highlight = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.55f else 0.95f),
            GlassColors.Accent.copy(alpha = 0.30f),
            Color.White.copy(alpha = if (dark) 0.28f else 0.55f)
        )
    )
    return this
        .shadow(
            elevation, shape,
            ambientColor = GlassColors.Accent.copy(alpha = 0.16f),
            spotColor = GlassColors.Accent.copy(alpha = 0.16f)
        )
        .clip(shape)
        .background(base, shape)
        .background(sheen, shape)
        .border(1.dp, highlight, shape)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val downloadManager = remember { M3U8DownloadManager(context) }
    val database = remember { DownloadDatabase.getInstance(context) }
    val downloadTaskDao = remember { database.downloadTaskDao() }

    var downloadTasks by remember { mutableStateOf<List<DownloadTask>>(emptyList()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var taskToDelete by remember { mutableStateOf<DownloadTask?>(null) }

    LaunchedEffect(Unit) {
        downloadTaskDao.getAllTasks().collectLatest { tasks ->
            downloadTasks = tasks
        }
    }

    val downloadingTasks = downloadTasks.filter {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PENDING
    }
    val completedTasks = downloadTasks.filter { it.status == DownloadStatus.COMPLETED }
    val pausedTasks = downloadTasks.filter { it.status == DownloadStatus.PAUSED }
    val failedTasks = downloadTasks.filter { it.status == DownloadStatus.FAILED }

    val tabs = listOf(
        DownloadTabInfo("下载中", Icons.Default.CloudDownload, downloadingTasks.size, downloadingTasks),
        DownloadTabInfo("已完成", Icons.Default.DownloadDone, completedTasks.size, completedTasks),
        DownloadTabInfo("已暂停", Icons.Default.Pause, pausedTasks.size, pausedTasks),
        DownloadTabInfo("失败", Icons.Default.Error, failedTasks.size, failedTasks)
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("下载管理", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    Box(
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .size(42.dp)
                            .downloadGlass(CircleShape, elevation = 4.dp)
                            .glassPressClickable(CircleShape) { onBack() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        containerColor = Color.Transparent
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            DownloadCategoryTabs(
                tabs = tabs,
                selectedIndex = selectedTab,
                onTabSelected = { selectedTab = it }
            )

            val currentTasks = tabs[selectedTab].tasks

            if (currentTasks.isEmpty()) {
                EmptyState(
                    icon = when (selectedTab) {
                        0 -> Icons.Default.CloudDownload
                        1 -> Icons.Default.DownloadDone
                        2 -> Icons.Default.Pause
                        else -> Icons.Default.Error
                    },
                    message = when (selectedTab) {
                        0 -> "暂无下载任务"
                        1 -> "暂无已下载视频"
                        2 -> "暂无暂停的下载"
                        else -> "暂无失败的下载"
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(
                        items = currentTasks,
                        key = { it.id }
                    ) { task ->
                        DownloadTaskCard(
                            task = task,
                            onPause = {
                                if (task.status == DownloadStatus.DOWNLOADING) {
                                    downloadManager.pauseDownload(task.id)
                                }
                            },
                            onResume = {
                                if (task.status == DownloadStatus.PAUSED || task.status == DownloadStatus.FAILED) {
                                    coroutineScope.launch {
                                        downloadManager.resumeDownload(task.id)
                                    }
                                }
                            },
                            onCancel = {
                                taskToDelete = task
                            },
                            onOpen = {
                                openDownloadedVideo(context, task)
                            }
                        )
                    }

                    item {
                        Spacer(modifier = Modifier.height(96.dp))
                    }
                }
            }
        }
    }

    if (taskToDelete != null) {
        AlertDialog(
            onDismissRequest = { taskToDelete = null },
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            shape = RoundedCornerShape(28.dp),
            title = { Text("确认删除", fontWeight = FontWeight.Bold) },
            text = {
                Text("确定要删除\"${taskToDelete?.title}\"吗？此操作不可恢复。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        taskToDelete?.let { task ->
                            downloadManager.deleteDownload(task.id)
                        }
                        taskToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { taskToDelete = null }) {
                    Text("取消")
                }
            }
        )
    }
}

private data class DownloadTabInfo(
    val title: String,
    val icon: ImageVector,
    val count: Int,
    val tasks: List<DownloadTask>
)

@Composable
private fun DownloadCategoryTabs(
    tabs: List<DownloadTabInfo>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        tabs.forEachIndexed { index, tab ->
            DownloadCategoryChip(
                tab = tab,
                isSelected = selectedIndex == index,
                onClick = { onTabSelected(index) }
            )
        }
    }
}

@Composable
private fun DownloadCategoryChip(
    tab: DownloadTabInfo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween<Color>(250),
        label = "chipContent"
    )
    Row(
        modifier = Modifier
            .downloadGlass(RoundedCornerShape(50), selected = isSelected, elevation = if (isSelected) 8.dp else 4.dp)
            .glassPressClickable(RoundedCornerShape(50)) { onClick() }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = contentColor
        )
        Text(
            text = "${tab.title} (${tab.count})",
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

/** 玻璃进度条：半透明轨道 + accent 渐变填充 + 顶部高光，进度变化平滑动画。 */
@Composable
private fun GlassProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween<Float>(400),
        label = "downloadProgress"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(50))
            .background(if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f))
            .border(
                0.5.dp,
                Color.White.copy(alpha = if (dark) 0.35f else 0.70f),
                RoundedCornerShape(50)
            )
    ) {
        if (animated > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                GlassColors.Accent.copy(alpha = 0.85f),
                                GlassColors.Accent
                            )
                        )
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.5f)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0f))
                            )
                        )
                )
            }
        }
    }
}

@Composable
private fun GlassIconButton(
    icon: ImageVector,
    description: String,
    tint: Color,
    size: androidx.compose.ui.unit.Dp = 42.dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .downloadGlass(CircleShape, elevation = 4.dp)
            .glassPressClickable(CircleShape) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(20.dp),
            tint = tint
        )
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onOpen: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .downloadGlass(RoundedCornerShape(26.dp), elevation = 7.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .shadow(4.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = task.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )

                when (task.status) {
                    DownloadStatus.DOWNLOADING -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.28f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                progress = { task.progress / 100f },
                                modifier = Modifier.size(44.dp),
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.30f),
                                strokeWidth = 4.dp,
                                strokeCap = StrokeCap.Round
                            )
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(34.dp),
                                tint = Color.White
                            )
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(34.dp),
                                tint = Color.White
                            )
                        }
                    }
                    DownloadStatus.FAILED -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Error,
                                contentDescription = null,
                                modifier = Modifier.size(34.dp),
                                tint = Color(0xFFFF6B6B)
                            )
                        }
                    }
                    else -> {}
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                when (task.status) {
                    DownloadStatus.DOWNLOADING -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusBadge(status = task.status)
                            Text(
                                text = task.progressDisplay,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = GlassColors.Accent
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        GlassProgressBar(progress = task.progress / 100f)
                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = task.speedDisplay,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = "${DownloadTask.formatBytes(task.downloadedBytes)} / ${DownloadTask.formatBytes(task.totalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusBadge(status = task.status)
                            if (task.duration > 0) {
                                Text(
                                    text = DownloadTask.formatDuration(task.duration),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            Text(
                                text = DownloadTask.formatBytes(task.totalBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusBadge(status = task.status)
                            Text(
                                text = task.progressDisplay,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        GlassProgressBar(progress = task.progress / 100f)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${DownloadTask.formatBytes(task.downloadedBytes)} / ${DownloadTask.formatBytes(task.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    DownloadStatus.FAILED -> {
                        StatusBadge(status = task.status)
                        task.errorMessage?.let { error ->
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    DownloadStatus.PENDING -> {
                        StatusBadge(status = task.status)
                        Spacer(modifier = Modifier.height(8.dp))
                        GlassProgressBar(progress = 0f)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = formatDate(task.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (task.status) {
                    DownloadStatus.DOWNLOADING -> {
                        GlassIconButton(
                            icon = Icons.Default.Pause,
                            description = "暂停",
                            tint = MaterialTheme.colorScheme.onSurface,
                            onClick = onPause
                        )
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        GlassIconButton(
                            icon = Icons.Default.PlayArrow,
                            description = "继续",
                            tint = GlassColors.Accent,
                            onClick = onResume
                        )
                    }
                    DownloadStatus.COMPLETED -> {
                        GlassIconButton(
                            icon = Icons.Default.PlayCircle,
                            description = "播放",
                            tint = GlassColors.Accent,
                            onClick = onOpen
                        )
                    }
                    else -> {}
                }

                GlassIconButton(
                    icon = Icons.Default.DeleteOutline,
                    description = "删除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 38.dp,
                    onClick = onCancel
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(status: DownloadStatus) {
    val (icon, color, text) = when (status) {
        DownloadStatus.PENDING -> Triple(
            Icons.Default.Schedule,
            MaterialTheme.colorScheme.tertiary,
            "等待中"
        )
        DownloadStatus.DOWNLOADING -> Triple(
            Icons.Default.Download,
            GlassColors.Accent,
            "下载中"
        )
        DownloadStatus.PAUSED -> Triple(
            Icons.Default.Pause,
            MaterialTheme.colorScheme.secondary,
            "已暂停"
        )
        DownloadStatus.COMPLETED -> Triple(
            Icons.Default.CheckCircle,
            MaterialTheme.colorScheme.tertiary,
            "已完成"
        )
        DownloadStatus.FAILED -> Triple(
            Icons.Default.Error,
            MaterialTheme.colorScheme.error,
            "失败"
        )
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.20f))
            .border(0.5.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = color
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
private fun EmptyState(
    icon: ImageVector,
    message: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .downloadGlass(RoundedCornerShape(32.dp), elevation = 7.dp)
                .padding(horizontal = 40.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .downloadGlass(CircleShape, elevation = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = GlassColors.Accent
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun formatDate(timestamp: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

private fun openDownloadedVideo(context: android.content.Context, task: DownloadTask) {
    try {
        val videoFile = File(task.savePath, "video.mp4")
        if (videoFile.exists()) {
            android.util.Log.d("DownloadsScreen", "打开已下载视频: task.videoId=${task.videoId}, path=${videoFile.absolutePath}")
            val intent = Intent(context, VideoPlayerActivity::class.java).apply {
                putExtra("localVideoPath", videoFile.absolutePath)
                putExtra("videoTitle", task.title)
                putExtra("videoId", task.videoId)
            }
            context.startActivity(intent)
        } else {
            android.widget.Toast.makeText(
                context,
                "视频文件不存在",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    } catch (e: Exception) {
        android.widget.Toast.makeText(
            context,
            "无法打开视频: ${e.message}",
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }
}
