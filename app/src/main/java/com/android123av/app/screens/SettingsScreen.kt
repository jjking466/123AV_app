package com.android123av.app.screens

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState as rememberHScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import com.android123av.app.state.BackgroundManager
import com.android123av.app.state.BackgroundMode
import com.android123av.app.ui.GlassCard
import com.android123av.app.ui.GlassChip
import com.android123av.app.ui.SearchGlassPanel
import com.android123av.app.ui.glassCapsule
import com.android123av.app.ui.glassSurface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.android123av.app.state.DownloadPathManager
import com.android123av.app.state.ThemeStateManager
import com.android123av.app.state.PipSettingsManager
import com.android123av.app.state.DisplaySettingsManager
import androidx.compose.material.icons.filled.Fullscreen
import com.android123av.app.constants.AppConstants
import kotlinx.coroutines.flow.collectLatest
import java.io.File
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Sync
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.android123av.app.models.Video
import com.android123av.app.state.AppLog
import com.android123av.app.state.SiteStatusChecker
import com.android123av.app.state.SiteStatusResult
import com.android123av.app.state.LocalFavoritesManager
import org.json.JSONObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import android.widget.Toast

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showThemeDialog by remember { mutableStateOf(false) }
    var showPathDialog by remember { mutableStateOf(false) }
    var showColorPickerDialog by remember { mutableStateOf(false) }
    var currentTheme by remember { mutableIntStateOf(ThemeStateManager.getTheme()) }
    var dynamicColorEnabled by remember { mutableStateOf(ThemeStateManager.isDynamicColorEnabled()) }
    var currentPathDisplay by remember { mutableStateOf(DownloadPathManager.getDisplayPath(context)) }
    var currentPath by remember { mutableStateOf(DownloadPathManager.getCurrentPath(context)) }
    var hasStoragePermission by remember { mutableStateOf(checkStoragePermission(context)) }
    var hasNotificationPermission by remember { mutableStateOf(checkNotificationPermission(context)) }
    
    // PiP设置
    var autoPopOnBack by remember { mutableStateOf(PipSettingsManager.isAutoPopOnBackEnabled()) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasNotificationPermission = isGranted
    }

    LaunchedEffect(ThemeStateManager.currentTheme) {
        ThemeStateManager.currentTheme.collectLatest { theme ->
            currentTheme = theme
        }
    }

    LaunchedEffect(ThemeStateManager.dynamicColor) {
        ThemeStateManager.dynamicColor.collectLatest { enabled ->
            dynamicColorEnabled = enabled
        }
    }

    LaunchedEffect(currentPath) {
        currentPathDisplay = if (currentPath == DownloadPathManager.getDefaultPath(context)) {
            "默认位置"
        } else {
            currentPath
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        containerColor = Color.Transparent
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "外观",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )

            SettingsItem(
                title = "主题模式",
                subtitle = when (currentTheme) {
                    AppConstants.THEME_LIGHT -> "亮色"
                    AppConstants.THEME_DARK -> "暗色"
                    else -> "跟随系统"
                },
                onClick = { showThemeDialog = true },
                icon = Icons.Default.Palette
            )

            DynamicColorSettingItem(
                enabled = dynamicColorEnabled,
                onToggle = { ThemeStateManager.setDynamicColor(it) },
                onCustomColorClick = { showColorPickerDialog = true }
            )

            // 全屏模式：隐藏状态栏（沉浸式），持久化，立即生效
            val fullscreenEnabled by DisplaySettingsManager.fullscreen.collectAsState()
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Fullscreen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "全屏模式",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "开启后隐藏状态栏沉浸式显示，从屏幕顶部下滑可临时唤出",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Switch(
                        checked = fullscreenEnabled,
                        onCheckedChange = { enabled ->
                            DisplaySettingsManager.setFullscreen(context, enabled)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "背景",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )

            BackgroundSettingsSection()

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "JavDB 官方账号",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )

            JavDbAccountSection()

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "运行日志",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )

            AppLogSection()

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "权限",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )

            SettingsItem(
                title = "通知权限",
                subtitle = when {
                    hasNotificationPermission -> "已授权"
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> "系统不支持"
                    else -> "未授权"
                },
                onClick = {
                    if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                showWarning = !hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                icon = Icons.Default.Notifications
            )

            SettingsItem(
                title = "存储权限",
                subtitle = if (hasStoragePermission) "已授权" else "未授权",
                onClick = {
                    if (!hasStoragePermission) {
                        openAppSettings(context)
                    }
                },
                showWarning = !hasStoragePermission,
                icon = Icons.Default.Security
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "下载",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )

            SettingsItem(
                title = "下载缓存位置",
                subtitle = currentPathDisplay,
                onClick = { showPathDialog = true },
                enabled = hasStoragePermission,
                icon = Icons.Default.Folder
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "播放器",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )

            // 返回自动小窗播放开关
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.MovieFilter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "返回自动小窗播放",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "返回上级时自动进入画中画(PiP)模式",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Switch(
                        checked = autoPopOnBack,
                        onCheckedChange = { enabled ->
                            autoPopOnBack = enabled
                            PipSettingsManager.setAutoPopOnBack(enabled)
                        }
                    )
                }
            }
        }
    }

    if (showThemeDialog) {
        ThemeSelectionDialog(
            currentTheme = currentTheme,
            onThemeSelected = { theme ->
                ThemeStateManager.setTheme(theme)
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showPathDialog) {
        DownloadPathDialog(
            onPathSelected = { path ->
                DownloadPathManager.setCustomPath(context, path)
                currentPath = path
                showPathDialog = false
            },
            onResetToDefault = {
                DownloadPathManager.resetToDefault(context)
                currentPath = DownloadPathManager.getCurrentPath(context)
                showPathDialog = false
            },
            onDismiss = { showPathDialog = false }
        )
    }

    if (showColorPickerDialog) {
        ColorPickerDialog(
            onColorSelected = { colorValue ->
                ThemeStateManager.setCustomColorSeed(colorValue)
                showColorPickerDialog = false
            },
            onDismiss = { showColorPickerDialog = false }
        )
    }
}

/** 背景设置：流动颜色（预设/自选）/ 自定义图片 / 默认渐变，含预览。 */
@Composable
fun BackgroundSettingsSection() {
    val config by BackgroundManager.config.collectAsState()
    val scope = rememberCoroutineScope()
    var selectedSlot by remember { mutableIntStateOf(0) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                withContext(Dispatchers.IO) { BackgroundManager.setImageFromUri(uri) }
            }
        }
    }

    val searchPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                withContext(Dispatchers.IO) { BackgroundManager.setSearchImageFromUri(uri) }
            }
        }
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 预览：当前背景透过玻璃卡的效果
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .glassCapsule(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when (config.mode) {
                        BackgroundMode.FLOW -> "流动颜色预览"
                        BackgroundMode.IMAGE -> "自定义图片预览"
                        BackgroundMode.SOLID -> "默认渐变预览"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "玻璃模糊",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${config.blurDp.toInt()}dp",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = config.blurDp,
                    onValueChange = { BackgroundManager.setBlurDp(it) },
                    valueRange = 0f..30f,
                    steps = 29
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(
                    text = "流动颜色",
                    selected = config.mode == BackgroundMode.FLOW,
                    onClick = { BackgroundManager.setMode(BackgroundMode.FLOW) }
                )
                GlassChip(
                    text = "自定义图片",
                    selected = config.mode == BackgroundMode.IMAGE,
                    onClick = {
                        if (config.imagePath != null) {
                            BackgroundManager.setMode(BackgroundMode.IMAGE)
                        } else {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    }
                )
                GlassChip(
                    text = "默认渐变",
                    selected = config.mode == BackgroundMode.SOLID,
                    onClick = { BackgroundManager.setMode(BackgroundMode.SOLID) }
                )
            }

            Text(
                text = "流动配色",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberHScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BackgroundManager.PRESETS.forEach { preset ->
                    val selected = config.mode == BackgroundMode.FLOW &&
                        config.presetId == preset.id
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(preset.colors.map { Color(it) })
                                )
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else Color.White.copy(alpha = 0.7f),
                                    shape = CircleShape
                                )
                                .clickable { BackgroundManager.setPreset(preset.id) }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(preset.name, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Text(
                text = "自选流动颜色（点选槽位后选色）",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                config.customColors.forEachIndexed { index, colorValue ->
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(colorValue))
                            .border(
                                width = if (selectedSlot == index &&
                                    config.presetId == BackgroundManager.CUSTOM_PRESET_ID
                                ) 3.dp else 1.dp,
                                color = if (selectedSlot == index)
                                    MaterialTheme.colorScheme.primary
                                else Color.White.copy(alpha = 0.7f),
                                shape = CircleShape
                            )
                            .clickable { selectedSlot = index },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberHScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BackgroundManager.PALETTE.forEach { colorValue ->
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(colorValue))
                            .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                            .clickable {
                                BackgroundManager.setCustomColor(selectedSlot, colorValue)
                            }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(
                    text = if (config.imagePath != null) "更换背景图片" else "从相册选择图片",
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
                if (config.imagePath != null) {
                    GlassChip(
                        text = "移除图片",
                        onClick = { BackgroundManager.clearImage() }
                    )
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
            )

            Text(
                text = "搜索页",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // 实时预览：与真实搜索弹层同一玻璃面板
            SearchGlassPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp),
                cornerRadius = 24.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "搜索视频",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            Icons.Default.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassSurface(RoundedCornerShape(50))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "输入关键词搜索...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "搜索页透明度",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${(config.searchOpacity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = config.searchOpacity,
                    onValueChange = { BackgroundManager.setSearchOpacity(it) },
                    valueRange = 0.2f..1f,
                    steps = 15
                )
                Text(
                    text = "数值越大搜索页越不透明、文字越清晰；越小越透出背景氛围",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(
                    text = if (config.searchImagePath != null) "更换搜索页背景图" else "选择搜索页背景图",
                    selected = config.searchImagePath != null,
                    onClick = {
                        searchPhotoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
                if (config.searchImagePath != null) {
                    GlassChip(
                        text = "移除",
                        onClick = { BackgroundManager.clearSearchImage() }
                    )
                }
            }
            Text(
                text = if (config.searchImagePath != null)
                    "已设置搜索页专属背景图，移除后回退默认玻璃"
                else
                    "未设置时搜索页跟随全局背景氛围",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            )
        }
    }
}

private fun checkStoragePermission(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
    }
}

private fun checkNotificationPermission(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun openAppSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
    }
    context.startActivity(intent)
}

@Composable
fun SettingsItem(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showWarning: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        onClick = if (enabled) onClick else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (showWarning) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = "警告",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun ThemeSelectionDialog(
    currentTheme: Int,
    onThemeSelected: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val themes = listOf(
        Triple(AppConstants.THEME_LIGHT, "亮色", "使用亮色主题"),
        Triple(AppConstants.THEME_DARK, "暗色", "使用暗色主题"),
        Triple(AppConstants.THEME_SYSTEM, "跟随系统", "跟随系统设置")
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "选择主题",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column {
                themes.forEach { (themeId, themeName, themeDesc) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onThemeSelected(themeId) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = themeName,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = themeDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (currentTheme == themeId) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "已选择",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
fun DownloadPathDialog(
    onPathSelected: (String) -> Unit,
    onResetToDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedPathIndex by remember { mutableIntStateOf(-1) }
    var customSelectedPath by remember { mutableStateOf<String?>(null) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { selectedUri ->
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(selectedUri, flags)
                customSelectedPath = selectedUri.toString()
                selectedPathIndex = -1
            } catch (e: SecurityException) {
                customSelectedPath = selectedUri.toString()
                selectedPathIndex = -1
            }
        }
    }

    val availablePaths = remember {
        listOf(
            Triple(0, "内部存储/电影", File(context.filesDir, Environment.DIRECTORY_MOVIES).absolutePath),
            Triple(1, "内部存储/下载", File(context.filesDir, Environment.DIRECTORY_DOWNLOADS).absolutePath),
            Triple(2, "外部存储/电影", context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.parentFile?.absolutePath ?: ""),
            Triple(3, "外部存储/下载", context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.parentFile?.absolutePath ?: "")
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "下载缓存位置",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "选择存储位置",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                availablePaths.forEach { (index, pathName, pathValue) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedPathIndex = index
                                customSelectedPath = null
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = pathName,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        if (selectedPathIndex == index && customSelectedPath == null) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "已选择",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            folderPickerLauncher.launch(null)
                        }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = if (customSelectedPath != null) "已选择自定义位置" else "选择自定义位置",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (customSelectedPath != null) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "已选择",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (customSelectedPath != null) {
                    Text(
                        text = customSelectedPath!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 40.dp, top = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                TextButton(
                    onClick = onResetToDefault,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("还原默认位置")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val path = when {
                        customSelectedPath != null -> {
                            val docFile = File(customSelectedPath!!)
                            docFile.absolutePath
                        }
                        selectedPathIndex in 0..3 -> availablePaths[selectedPathIndex].third
                        else -> ""
                    }
                    if (path.isNotEmpty()) {
                        onPathSelected(path)
                    }
                }
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
fun DynamicColorSettingItem(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onCustomColorClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ColorLens,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "主题色",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (enabled) "跟随系统主题色" else "使用自定义主题色",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle
                )
            }

            if (!enabled) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "自定义主题色",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "点击选择主题色",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Card(
                        modifier = Modifier
                            .clickable { onCustomColorClick() },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ColorPreviewSquare()
                            Spacer(modifier = Modifier.width(8.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ColorPreviewSquare() {
    Box(
        modifier = Modifier
            .size(48.dp)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.primary,
            shape = MaterialTheme.shapes.small
        ) {}
    }
}

@Composable
fun ColorPickerDialog(
    onColorSelected: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colorOptions = listOf(
        0xFFE85A83 to "粉樱色",
        0xFF6750A4 to "紫色",
        0xFF625B71 to "紫灰色",
        0xFF7D5260 to "粉红色",
        0xFFB00020 to "红色",
        0xFF006B3C to "绿色",
        0xFF006874 to "青色",
        0xFF0D7377 to "蓝绿色",
        0xFF1976D2 to "蓝色",
        0xFF00796B to "蓝绿色",
        0xFF5D4037 to "棕色"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "选择主题色",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "选择应用的主题色",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                colorOptions.forEach { (colorValue, colorName) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onColorSelected(colorValue) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(40.dp),
                            color = androidx.compose.ui.graphics.Color(colorValue),
                            shape = MaterialTheme.shapes.small
                        ) {}
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = colorName,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}


/**
 * JavDB 官方账号：WebView 真实登录（不收集密码，Cookie 持久化），
 * 登录后同步官方收藏到本地收藏（javdb_com: 前缀，与站点页一致）。
 */
@Composable
private fun JavDbAccountSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLogin by remember { mutableStateOf(false) }
    var showWebLogin by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    // 已登录账号名（官网登录后检测保存，设置页显示确认登录）
    var accountName by remember { mutableStateOf(JavDbAccountStore.name(context)) }
    var loginWebViewRef by remember { mutableStateOf<WebView?>(null) }
    // 同步用 WebView 离屏按需创建，绝不以 AndroidView 嵌进可滚动 Column：
    // v1.1.7 隐藏 WebView 在滚动容器里被测成整屏白块，盖住设置内容（白屏）。
    val syncWebViewRef = remember { arrayOfNulls<WebView>(1) }
    DisposableEffect(Unit) {
        onDispose {
            syncWebViewRef[0]?.destroy()
            syncWebViewRef[0] = null
        }
    }

    var detecting by remember { mutableStateOf(false) }

    /** JavDB 账号登录检测（v1.3.5 原生 API）：用保存的 token 调
     *  /api/v1/users 判断是否已登录，结果写入运行日志。
     *  旧版打官网 /auth/signin 实测 404（真机日志），已废弃该路径。 */
    fun detectLogin() {
        if (detecting) return
        detecting = true
        status = "正在检测 JavDB 登录状态…"
        AppLog.info("JavDB", "账号登录检测开始(API) savedName=${accountName.ifBlank { "(无)" }} hasToken=${JavDbApi.hasToken(context)}")
        scope.launch {
            try {
                val name = JavDbApi.checkLogin(context)
                if (name != null) {
                    accountName = name
                    status = "JavDB 已登录账号：$name"
                } else {
                    accountName = ""
                    status = "JavDB 未登录，请点「登录 JavDB」用原生 API 登录"
                }
            } catch (e: Exception) {
                status = "JavDB 登录检测失败：${e.message}（可导出日志回传）"
                AppLog.warn("JavDB", "账号登录检测异常 err=${e.message}")
            }
            detecting = false
            AppLog.info("JavDB", "账号登录检测结束 status=$status")
            Toast.makeText(context, status, Toast.LENGTH_LONG).show()
        }
    }

    fun syncFavorites() {
        if (syncing) return
        val wv = syncWebViewRef[0] ?: runCatching {
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = WebViewClient()
            }
        }.getOrElse {
            status = "WebView 不可用，无法同步 JavDB 收藏"
            Toast.makeText(context, status, Toast.LENGTH_LONG).show()
            return
        }.also { syncWebViewRef[0] = it }
        syncing = true
        status = "正在同步 JavDB 清单…"
        scope.launch {
            // v1.3.5：优先原生 API 同步想看/看过，失败再走网页兜底
            if (JavDbApi.hasToken(context)) {
                try {
                    val apiGroups = JavDbApi.syncFavorites(context)
                    val apiTotal = apiGroups.sumOf { it.second.size }
                    if (apiTotal > 0) {
                        var added = 0
                        apiGroups.forEach { (name, videos) ->
                            added += LocalFavoritesManager.addAll(videos, name)
                        }
                        syncing = false
                        status = "已同步 JavDB 清单 ${apiGroups.size} 个共 $apiTotal 条，新增 $added 条到清单"
                        Toast.makeText(context, status, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    AppLog.info("JavDB", "API 同步收藏为空，转网页兜底")
                } catch (e: Exception) {
                    AppLog.warn("JavDB", "API 同步收藏失败 err=${e.message}，转网页兜底")
                }
            }
            val candidates = listOf(
                "https://javdb.com/users/favorites",
                "https://javdb.com/users/collection",
                "https://javdb.com/users/want_watch",
                "https://javdb.com/users/watched",
                "https://javdb.com/favorites"
            )
            var found: List<Video> = emptyList()
            for (url in candidates) {
                wv.loadUrl(url)
                val deadline = System.currentTimeMillis() + 12_000
                while (System.currentTimeMillis() < deadline) {
                    delay(900)
                    val raw = suspendCancellableCoroutine<String?> { cont ->
                        wv.evaluateJavascript(JAVDB_FAV_JS) { v ->
                            if (cont.isActive) cont.resume(v)
                        }
                    }
                    val json = try {
                        val unquoted = JSONObject("{\"v\":$raw}").optString("v")
                        JSONObject(unquoted)
                    } catch (e: Exception) { null }
                    val items = json?.optJSONArray("items")
                    if (items != null && items.length() > 0) {
                        found = (0 until items.length()).mapNotNull { i ->
                            val o = items.optJSONObject(i) ?: return@mapNotNull null
                            val code = o.optString("code")
                            if (code.isBlank()) null else Video(
                                id = "javdb_com:$code",
                                title = o.optString("title").ifBlank { code },
                                duration = "",
                                thumbnailUrl = o.optString("thumb").takeIf { it.isNotBlank() }
                            )
                        }
                        if (found.isNotEmpty()) break
                    }
                    if (json?.optBoolean("login") == true) break
                }
                if (found.isNotEmpty()) break
            }
            syncing = false
            if (found.isEmpty()) {
                status = "未同步到清单：请先登录 JavDB 官方账号，或清单为空"
                Toast.makeText(context, status, Toast.LENGTH_LONG).show()
            } else {
                val added = LocalFavoritesManager.addAll(found)
                status = "已同步官方清单 ${found.size} 条，新增 $added 条到清单"
                Toast.makeText(context, status, Toast.LENGTH_LONG).show()
            }
        }
    }

    // 登录弹窗打开时轮询检测：登录成功保存账号名、自动关弹窗并同步收藏
    LaunchedEffect(showWebLogin) {
        if (!showWebLogin) return@LaunchedEffect
        repeat(240) {
            delay(700)
            val wv = loginWebViewRef ?: return@repeat
            wv.evaluateJavascript(FORCE_LIGHT_JS, null)
            val raw = suspendCancellableCoroutine<String?> { cont ->
                wv.evaluateJavascript(JAVDB_ACCOUNT_JS) { v ->
                    if (cont.isActive) cont.resume(v)
                }
            }
            val json = try {
                val unquoted = JSONObject("{\"v\":$raw}").optString("v")
                JSONObject(unquoted)
            } catch (e: Exception) { null }
            if (json?.optBoolean("logged") == true) {
                val name = json.optString("name")
                if (name.isNotBlank()) {
                    JavDbAccountStore.save(context, name)
                    accountName = name
                }
                CookieManager.getInstance().flush()
                status = if (accountName.isNotBlank())
                    "JavDB 已登录账号：$accountName" else "JavDB 已登录"
                Toast.makeText(context, status, Toast.LENGTH_LONG).show()
                showWebLogin = false
                syncFavorites()
                return@LaunchedEffect
            }
        }
    }
    GlassCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AccountCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "JavDB 官方账号登录", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (accountName.isNotBlank())
                            "JavDB 已登录账号：$accountName"
                        else "原生 API 登录（账号+密码+验证码直达 JavDB 官方 API，密码不保存），登录后同步官方收藏",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassChip(text = "登录 JavDB", selected = true, onClick = { showLogin = true })
                GlassChip(text = "网页登录", onClick = { showWebLogin = true })
                GlassChip(
                    text = if (detecting) "检测中…" else "检测登录状态",
                    onClick = { detectLogin() }
                )
                GlassChip(
                    text = if (syncing) "同步中…" else "同步官方收藏",
                    onClick = { syncFavorites() }
                )
                GlassChip(text = "退出登录", onClick = {
                    val cm = CookieManager.getInstance()
                    cm.getCookie("https://javdb.com")?.split(";")?.forEach { part ->
                        val name = part.trim().substringBefore("=")
                        if (name.isNotBlank()) {
                            cm.setCookie(
                                "https://javdb.com",
                                "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/; Domain=javdb.com"
                            )
                        }
                    }
                    cm.flush()
                    JavDbApi.logout(context)
                    accountName = ""
                    status = "已退出 JavDB 官方账号"
                })
            }
            if (status.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // v1.3.5 原生 API 登录弹窗：账号+密码+图形验证码直达 JavDB 官方 API
    if (showLogin) {
        var username by remember { mutableStateOf(accountName) }
        var password by remember { mutableStateOf("") }
        var captchaText by remember { mutableStateOf("") }
        var captchaKey by remember { mutableStateOf("") }
        var captchaImage by remember { mutableStateOf<ByteArray?>(null) }
        var loginBusy by remember { mutableStateOf(false) }
        var loginError by remember { mutableStateOf("") }
        fun refreshCaptcha() {
            scope.launch {
                try {
                    val cap = JavDbApi.fetchCaptcha(context)
                    captchaKey = cap.key
                    captchaImage = cap.image
                    captchaText = ""
                } catch (e: Exception) {
                    loginError = "验证码获取失败：${e.message}"
                    AppLog.warn("JavDB", "API 验证码获取失败 err=${e.message}")
                }
            }
        }
        LaunchedEffect(Unit) { refreshCaptcha() }
        AlertDialog(
            onDismissRequest = { if (!loginBusy) showLogin = false },
            title = { Text("登录 JavDB（原生 API）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "密码只经 HTTPS 发给 JavDB 官方 API，不保存、不写日志。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = username, onValueChange = { username = it },
                        label = { Text("账号 / 邮箱") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password, onValueChange = { password = it },
                        label = { Text("密码") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = captchaText, onValueChange = { captchaText = it },
                            label = { Text("验证码") }, singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        val bmp = captchaImage?.let {
                            remember(it) {
                                BitmapFactory.decodeByteArray(it, 0, it.size)
                            }
                        }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "验证码，点击刷新",
                                modifier = Modifier
                                    .size(width = 110.dp, height = 44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { refreshCaptcha() }
                            )
                        } else {
                            GlassChip(text = "获取验证码", onClick = { refreshCaptcha() })
                        }
                    }
                    if (loginError.isNotBlank()) {
                        Text(
                            loginError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                GlassChip(
                    text = if (loginBusy) "登录中…" else "登录",
                    selected = true,
                    onClick = {
                        if (!loginBusy) {
                            loginBusy = true
                            loginError = ""
                            scope.launch {
                                try {
                                    val result = JavDbApi.login(
                                        context, username.trim(), password,
                                        captchaKey, captchaText.trim()
                                    )
                                    accountName = result.name
                                    status = "JavDB 已登录账号：${result.name}"
                                    Toast.makeText(
                                        context, status, Toast.LENGTH_LONG
                                    ).show()
                                    showLogin = false
                                    syncFavorites()
                                } catch (e: Exception) {
                                    loginError = "登录失败：${e.message}"
                                    AppLog.warn(
                                        "JavDB", "API 登录失败 err=${e.message}"
                                    )
                                    refreshCaptcha()
                                }
                                loginBusy = false
                            }
                        }
                    }
                )
            },
            dismissButton = {
                GlassChip(text = "取消", onClick = { if (!loginBusy) showLogin = false })
            }
        )
    }

    if (showWebLogin) {
        Dialog(
            onDismissRequest = { showWebLogin = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("登录 JavDB 官方账号", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassChip(text = "完成并同步", selected = true, onClick = {
                            CookieManager.getInstance().flush()
                            showWebLogin = false
                            syncFavorites()
                        })
                        GlassChip(text = "关闭", onClick = { showWebLogin = false })
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx.lightModeContext()).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // UA 与真机 WebView 内核对齐，避免 CF 指纹核对卡登录。
                            // 网页登录为备用入口：打开官网首页，自动点导航里
                            // 的真实登录链接（/auth/signin 实测 404，不再猜路径）
                            settings.userAgentString = alignedWebViewUa(ctx)
                            // 深色模式 forceDark 把登录页压成黑屏：强制亮色
                            forceLightRendering()
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(
                                    view: WebView?, pageUrl: String?,
                                    favicon: android.graphics.Bitmap?
                                ) {
                                    AppLog.info("JavDB", "登录页开始加载 url=$pageUrl")
                                    view?.evaluateJavascript(FORCE_LIGHT_JS, null)
                                }
                                override fun onPageFinished(
                                    view: WebView?, pageUrl: String?
                                ) {
                                    AppLog.info("JavDB", "登录页加载完成 url=$pageUrl title=${view?.title}")
                                    view?.evaluateJavascript(FORCE_LIGHT_JS, null)
                                    // 首页导航发现真实登录链接并自动进入
                                    if (pageUrl != null &&
                                        (pageUrl == "https://javdb.com/" ||
                                            pageUrl == "https://javdb.com")
                                    ) {
                                        view?.evaluateJavascript(
                                            JAVDB_CLICK_LOGIN_JS
                                        ) { v ->
                                            AppLog.info("JavDB", "首页登录链接发现 result=$v")
                                        }
                                    }
                                }
                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                    errorResponse: android.webkit.WebResourceResponse?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        AppLog.warn(
                                            "JavDB",
                                            "登录主框架 HTTP ${errorResponse?.statusCode} url=${request.url}"
                                        )
                                    }
                                    super.onReceivedHttpError(view, request, errorResponse)
                                }
                            }
                            loginWebViewRef = this
                            loadUrl("https://javdb.com/")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }
        }
    }
}

/** 官网首页导航发现真实登录链接：找文字为登入/登录或 href 含 login/sign 的链接并点击。 */
private val JAVDB_CLICK_LOGIN_JS = """
(function(){
  if(document.querySelector('input[type=password]')) return 'already-login-page';
  var links=document.querySelectorAll('a[href]');
  for(var i=0;i<links.length;i++){
    var a=links[i], t=(a.innerText||'').trim(), href=a.href||'';
    if(/^(登入|登录|login|sign in)$/i.test(t)||/\/(login|sign_in|signin)(\/|\?|$)/i.test(href)){
      a.click(); return 'clicked:'+href;
    }
  }
  return 'not-found';
})()
""".trimIndent()

private val JAVDB_FAV_JS = """
(function(){
  var isLogin=/\/login/.test(location.pathname)||!!document.querySelector('input[type=password]');
  var seen={}, out=[];
  var anchors=document.querySelectorAll('a[href*="/v/"]');
  for(var i=0;i<anchors.length;i++){
    var a=anchors[i];
    var m=(a.href||'').match(/\/v\/([A-Za-z0-9]+)/);
    if(!m||seen[m[1]]) continue;
    var img=a.querySelector('img');
    var node=a, text='';
    for(var d=0;d<4&&node;d++){ node=node.parentElement; if(node) text=node.innerText||''; if(text.length>10) break; }
    var lines=text.split('\n').map(function(x){return x.trim();}).filter(function(x){return x.length>2;});
    var title=(img&&img.alt)?img.alt:(lines.length?lines[0]:m[1]);
    if(title.trim().length<3) continue;
    seen[m[1]]=1;
    out.push({code:m[1],title:title,thumb:img?(img.getAttribute('data-src')||img.src||''):''});
    if(out.length>=200) break;
  }
  return JSON.stringify({items:out,login:isLogin});
})()
""".trimIndent()


@Composable
private fun AppLogSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLog by remember { mutableStateOf(false) }
    var onlyErrors by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    // 全站运行状态检测（v1.3.4）：逐站结果显示并写入日志可导出
    var checking by remember { mutableStateOf(false) }
    var checkProgress by remember { mutableStateOf("") }
    var siteResults by remember { mutableStateOf<List<SiteStatusResult>>(emptyList()) }
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = "运行日志（可导出）", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "记录站点加载/验证过程（如验证站卡验证）。加载失败后导出日志发回，可定位卡在哪一步。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassChip(text = "查看日志", onClick = { showLog = true })
                GlassChip(text = "导出日志", selected = true, onClick = { AppLog.exportShare(context) })
                GlassChip(text = "清空", onClick = {
                    AppLog.clear(); refreshKey++
                    Toast.makeText(context, "日志已清空", Toast.LENGTH_SHORT).show()
                })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassChip(
                    text = if (checking) "检测中 $checkProgress" else "检测全部站点状态",
                    selected = true,
                    onClick = {
                        if (!checking) {
                            checking = true
                            siteResults = emptyList()
                            scope.launch {
                                val results = SiteStatusChecker.checkAll { done, total, latest ->
                                    checkProgress = "$done/$total"
                                    siteResults = siteResults + latest
                                }
                                siteResults = results
                                checking = false
                                checkProgress = ""
                                val ok = results.count { it.state == "正常" }
                                val cf = results.count { it.state == "验证拦截" }
                                Toast.makeText(
                                    context,
                                    "检测完成：正常 $ok，验证拦截 $cf，异常 ${results.size - ok - cf}（已写入日志）",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                )
            }
            if (siteResults.isNotEmpty()) {
                val ok = siteResults.count { it.state == "正常" }
                val cf = siteResults.count { it.state == "验证拦截" }
                Text(
                    text = "站点状态：正常 $ok · 验证拦截(CF，走WebView) $cf · " +
                        "异常 ${siteResults.size - ok - cf} · 共 ${siteResults.size} 站" +
                        "（JavDB 登录状态见上方账号区检测）",
                    style = MaterialTheme.typography.bodyMedium
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    siteResults.forEach { r ->
                        Text(
                            text = (if (r.state == "正常") "🟢 " else if (r.state == "验证拦截") "🟡 " else "🔴 ") + r.line(),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
    if (showLog) {
        val text = remember(onlyErrors, refreshKey) { AppLog.snapshot(onlyErrors) }
        Dialog(onDismissRequest = { showLog = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.86f),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = "运行日志", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassChip(text = "全部", selected = !onlyErrors, onClick = { onlyErrors = false })
                        GlassChip(text = "仅警告/错误", selected = onlyErrors, onClick = { onlyErrors = true })
                        GlassChip(text = "复制", onClick = {
                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("123AV日志", AppLog.snapshot(onlyErrors)))
                            Toast.makeText(context, "日志已复制", Toast.LENGTH_SHORT).show()
                        })
                        GlassChip(text = "导出", selected = true, onClick = { AppLog.exportShare(context) })
                    }
                    Box(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        Text(text = text, style = MaterialTheme.typography.bodySmall)
                    }
                    GlassChip(text = "关闭", onClick = { showLog = false })
                }
            }
        }
    }
}
