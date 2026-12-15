package com.android123av.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import coil.ImageLoader
import com.android123av.app.components.AppNavigationBar
import com.android123av.app.screens.*
import com.android123av.app.state.ThemeStateManager
import com.android123av.app.state.UserStateManager
import com.android123av.app.state.rememberUserState
import com.android123av.app.state.WatchHistoryManager
import com.android123av.app.network.SiteManager
import com.android123av.app.state.SearchTrigger
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.geometry.Offset
import com.android123av.app.network.initializeNetworkService
import com.android123av.app.state.SearchHistoryManager
import com.android123av.app.state.rememberAppState
import com.android123av.app.ui.theme.MyApplicationTheme
import com.android123av.app.ui.GlassBackground
import androidx.compose.ui.graphics.Color
import com.android123av.app.utils.ActivityUtils
import java.io.File

class MainActivity : ComponentActivity() {
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val imageLoader = ImageLoader.Builder(this)
            .memoryCache {
                coil.memory.MemoryCache.Builder(this)
                    .maxSizePercent(0.3)
                    .build()
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(200 * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .respectCacheHeaders(false)
            .allowHardware(true)
            .build()
        
        coil.Coil.setImageLoader(imageLoader)
        
        initializeNetworkService(this)
        UserStateManager.initialize(this)
        ThemeStateManager.initialize(this)
        SearchHistoryManager.initialize(this)
        WatchHistoryManager.initialize(this)

        enableEdgeToEdge()
        ActivityUtils.updateStatusBarColor(this)
        
        setContent {
            val currentTheme by ThemeStateManager.currentTheme.collectAsState()
            
            LaunchedEffect(currentTheme) {
                ActivityUtils.updateStatusBarColor(this@MainActivity)
            }
            
            MyApplicationTheme {
                MyApplicationApp()
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
@Composable
fun MyApplicationApp() {
    var showSplash by remember { mutableStateOf(true) }
    if (showSplash) {
        SplashScreen(onFinished = { showSplash = false })
        return
    }
    val appState = rememberAppState()
    val userState = rememberUserState()
    val selectedSite by SiteManager.selectedSite.collectAsState()
    val isMissAv = selectedSite.id == "missav_ws"

    val context = androidx.compose.ui.platform.LocalContext.current

    // 向下滑动收缩底栏，向上滑动恢复。
    // 累计位移超过阈值才切换（防抖），避免滑动中反复跳变；切换后清零重新累计。
    var navCompact by remember { mutableStateOf(false) }
    val navScrollConnection = remember {
        object : NestedScrollConnection {
            private var accumulated = 0f
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                // 方向反转时重新累计，避免来回小幅滑动误触发
                if ((dy < 0 && accumulated > 0) || (dy > 0 && accumulated < 0)) {
                    accumulated = 0f
                }
                accumulated += dy
                when {
                    accumulated < -140f && !navCompact -> {
                        navCompact = true
                        accumulated = 0f
                    }
                    accumulated > 140f && navCompact -> {
                        navCompact = false
                        accumulated = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }
    // 切换页面时恢复展开
    LaunchedEffect(appState.currentDestination.value) { navCompact = false }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        // 各页面自带 Scaffold+TopAppBar 处理状态栏内边距；此处归零避免双重叠加造成顶部大留白。
        // 底栏高度仍由 bottomBar 槽位计入 innerPadding，内容不会被悬浮底栏遮挡。
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AppNavigationBar(
                currentDestination = appState.currentDestination.value,
                onNavigateTo = { appState.navigateTo(it) },
                onSearchClick = {
                    appState.navigateTo(AppDestinations.HOME)
                    SearchTrigger.request()
                },
                compact = navCompact
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).nestedScroll(navScrollConnection)) {
        when (appState.currentDestination.value) {
            AppDestinations.HOME -> if (isMissAv) MissAvNativeScreen() else HomeScreen(
                onVideoClick = { video ->
                    val intent = Intent(context, VideoPlayerActivity::class.java)
                    intent.putExtra("video", video)
                    context.startActivity(intent)
                }
            )
            AppDestinations.FAVORITES -> FavoritesScreen(
                onVideoClick = { video ->
                    val intent = Intent(context, VideoPlayerActivity::class.java)
                    intent.putExtra("video", video)
                    context.startActivity(intent)
                }
            )
            AppDestinations.SEARCH -> if (isMissAv) MissAvNativeScreen() else AllVideo(
                onNavigateToCategory = { title, href ->
                    val intent = Intent(context, CategoryActivity::class.java)
                    intent.putExtra("categoryTitle", title)
                    intent.putExtra("categoryHref", href)
                    context.startActivity(intent)
                }
            )
            AppDestinations.PROFILE -> ProfileScreen(
                context = context,
                isLoggedIn = userState.isLoggedIn,
                onLogout = {
                    userState.performLogout()
                },
                onNavigateToLogin = {
                    val intent = Intent(context, LoginActivity::class.java)
                    context.startActivity(intent)
                },
                onNavigateToNetworkTest = {
                    val intent = Intent(context, NetworkTestActivity::class.java)
                    context.startActivity(intent)
                },
                onNavigateToSettings = {
                    val intent = Intent(context, SettingsActivity::class.java)
                    context.startActivity(intent)
                },
                onNavigateToHelp = {
                    val intent = Intent(context, HelpActivity::class.java)
                    context.startActivity(intent)
                },
                onNavigateToDownloads = {
                    val intent = Intent(context, DownloadsActivity::class.java)
                    context.startActivity(intent)
                },
                onNavigateToWatchHistory = {
                    val intent = Intent(context, WatchHistoryActivity::class.java)
                    context.startActivity(intent)
                }
            )
            else -> {
                appState.navigateTo(AppDestinations.HOME)
            }
        }
        }
    }
}
