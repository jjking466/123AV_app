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
    val extConfig = when (selectedSite.id) {
        "javdb_com" -> JAVDB_CONFIG
        "aplovesoon_com" -> APLOVESOON_CONFIG
        "hohoj_tv" -> HOHOJ_CONFIG
        "mjv001_com" -> MJV_CONFIG
        "jable_tv" -> JABLE_CONFIG
        "jav_guru" -> JAVGURU_CONFIG
        "javdock_com" -> JAVDOCK_CONFIG
        "javmost_ws" -> JAVMOST_CONFIG
        "cosplaytele_com" -> COSPLAYTELE_CONFIG
        "rouvod_xyz" -> ROUVOD_CONFIG
        "supjav_com" -> SUPJAV_CONFIG
        "javchu_com" -> JAVCHU_CONFIG
        "coser_tv" -> COSER_CONFIG
        "wumaobi_com" -> WUMAOBI_CONFIG
        "cospuri_com" -> COSPURI_CONFIG
        "legsjapan_com" -> LEGSJAPAN_CONFIG
        "javbus_com" -> JAVBUS_CONFIG
        "kissjav_li" -> KISSJAV_CONFIG
        "kanav_ad" -> KANAV_CONFIG
        "pornbest_org" -> PORNBEST_CONFIG
        "hpjav_com" -> HPJAV_CONFIG
        "jav777_xyz" -> JAV777_CONFIG
        "helloavgirls_com" -> HELLOAVGIRLS_CONFIG
        "91porna_com" -> PORNA91_CONFIG
        "dfjav_com" -> DFJAV_CONFIG
        "someav_com" -> SOMEAV_CONFIG
        "porn87_tv" -> PORN87_CONFIG
        "playav_tv" -> PLAYAV_CONFIG
        "69vj_com" -> VJ69_CONFIG
        "airav_io" -> AIRAV_CONFIG
        "xmorex_com" -> XMOREX_CONFIG
        "javrate_com" -> JAVRATE_CONFIG
        "wuxiants_com" -> WUXIANTS_CONFIG
        "fangsung_com" -> FANGSUNG_CONFIG
        "ltxlib_dpdns" -> LTXLIB_CONFIG
        else -> null
    }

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

    // 纯悬浮底栏：不使用 Scaffold bottomBar 槽位（无背景条/贴图），
    // 内容全屏滚动从底栏后透出，底栏覆盖在内容之上；各列表自带底部 contentPadding 防遮挡。
    Box(modifier = Modifier.fillMaxSize().nestedScroll(navScrollConnection)) {
        Box(modifier = Modifier.fillMaxSize()) {
        when (appState.currentDestination.value) {
            AppDestinations.HOME -> if (isMissAv) MissAvNativeScreen()
            else if (extConfig != null) ExternalSiteScreen(extConfig) else HomeScreen(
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
            AppDestinations.SEARCH -> if (isMissAv) MissAvOtherScreen(
                onOpenCategory = { name, path ->
                    MissAvCategoryTrigger.request(name, path)
                    appState.navigateTo(AppDestinations.HOME)
                }
            )
            else if (extConfig != null) ExternalOtherScreen(
                config = extConfig,
                onOpenCategory = { path ->
                    ExtCategoryTrigger.request(extConfig.siteId, path)
                    appState.navigateTo(AppDestinations.HOME)
                }
            ) else AllVideo(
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
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.BottomCenter
        ) {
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
    }
}
