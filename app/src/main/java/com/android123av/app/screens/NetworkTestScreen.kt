package com.android123av.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.android123av.app.ui.GlassBackground
import com.android123av.app.ui.GlassChip
import com.android123av.app.ui.GlassColors
import com.android123av.app.ui.glassCapsule
import com.android123av.app.ui.glassCard
import com.android123av.app.ui.glassCircle
import com.android123av.app.network.SiteManager
import com.android123av.app.network.VideoSite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class NetworkEndpoint(
    val name: String,
    val url: String,
    val description: String
)

data class IPInfo(
    val ip: String,
    val countryCode: String,
    val country: String,
    val organization: String,
    val isp: String
)

data class TestResult(
    val endpoint: NetworkEndpoint,
    val status: TestStatus,
    val responseTime: Long,
    val errorMessage: String? = null
)

enum class TestStatus {
    PENDING,
    TESTING,
    SUCCESS,
    FAILED,
    TIMEOUT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkTestScreen(
    onNavigateBack: () -> Unit
) {
    var results by remember { mutableStateOf<List<TestResult>>(emptyList()) }
    var isTesting by remember { mutableStateOf(false) }
    var currentIPInfo by remember { mutableStateOf(IPInfo(ip = "-", countryCode = "-", country = "-", organization = "", isp = "-")) }
    var isRefreshingIP by remember { mutableStateOf(false) }
    var selectedSite by remember { mutableStateOf<VideoSite?>(SiteManager.getCurrentSite()) }
    var expanded by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var endpoints by remember { mutableStateOf<List<NetworkEndpoint>>(emptyList()) }

    LaunchedEffect(Unit) {
        selectedSite = SiteManager.getCurrentSite()
        endpoints = SiteManager.availableSites.map { site ->
            NetworkEndpoint(
                name = site.name,
                url = "${site.baseUrl}${site.testPath}",
                description = site.description
            )
        }
        
        coroutineScope.launch {
            currentIPInfo = fetchIPInfo()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("可用性检测") },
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
                .padding(16.dp)
        ) {
            SiteSelectionCard(
                selectedSite = selectedSite,
                expanded = expanded,
                onExpandedChange = { expanded = it },
                onSiteSelected = { site ->
                    SiteManager.selectSite(site)
                    selectedSite = site
                    results = emptyList()
                }
            )

            Spacer(modifier = Modifier.height(16.dp))

            IPAddressCard(
                ipInfo = currentIPInfo,
                isRefreshing = isRefreshingIP,
                onRefresh = {
                    if (!isRefreshingIP) {
                        isRefreshingIP = true
                        coroutineScope.launch {
                            currentIPInfo = fetchIPInfo()
                            isRefreshingIP = false
                        }
                    }
                }
            )
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Button(
                onClick = {
                    if (!isTesting) {
                        isTesting = true
                        results = emptyList()
                        endpoints = SiteManager.availableSites.map { site ->
                            NetworkEndpoint(
                                name = site.name,
                                url = "${site.baseUrl}${site.testPath}",
                                description = site.description
                            )
                        }
                        coroutineScope.launch {
                            testAllEndpoints(endpoints) { result ->
                                results = results + result
                            }
                            isTesting = false
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                enabled = !isTesting
            ) {
                if (isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("测试中...")
                } else {
                    Icon(
                        imageVector = Icons.Default.NetworkPing,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("开始测试")
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            TestSummary(results = results)
            
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                endpoints.forEach { endpoint ->
                    val result = results.find { it.endpoint == endpoint }
                    TestResultCard(
                        endpoint = endpoint,
                        result = result,
                        isTesting = isTesting && result == null
                    )
                }
            }
        }
    }
}

@Composable
private fun IPAddressCard(
    ipInfo: IPInfo?,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {}
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "当前 IP 信息",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (ipInfo != null && ipInfo.ip != "-" && ipInfo.country != "-") {
                    Text(
                        text = "${ipInfo.countryCode} - ${ipInfo.country}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "IP: ${ipInfo.ip}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Text(
                        text = "运营商: ${ipInfo.isp}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                } else {
                    Text(
                        text = "-:-:-",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            IconButton(
                onClick = onRefresh,
                enabled = !isRefreshing
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "刷新",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

private val ipInfoApis = listOf(
    "https://api.ip.sb/geoip",
    "https://ipapi.co/json/",
    "https://freeipapi.com/api/json"
)

private suspend fun fetchIPInfo(): IPInfo {
    return withContext(Dispatchers.IO) {
        var lastException: Exception? = null
        
        for ((index, apiUrl) in ipInfoApis.withIndex()) {
            try {
                val url = URL(apiUrl)
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
                
                val responseCode = connection.responseCode
                if (responseCode == 200) {
                    val reader = BufferedReader(InputStreamReader(connection.inputStream))
                    val response = reader.readText()
                    reader.close()
                    
                    val json = JSONObject(response)
                    val ipInfo = when (index) {
                        0 -> IPInfo(
                            ip = json.optString("ip", "-"),
                            countryCode = json.optString("country_code", "-"),
                            country = json.optString("country", "-"),
                            organization = json.optString("organization", ""),
                            isp = json.optString("isp", "-")
                        )
                        1 -> IPInfo(
                            ip = json.optString("ip", "-"),
                            countryCode = json.optString("country_code", "-"),
                            country = json.optString("country_name", "-"),
                            organization = json.optString("org", ""),
                            isp = json.optString("isp", "-")
                        )
                        2 -> IPInfo(
                            ip = json.optString("ipAddress", "-"),
                            countryCode = json.optString("countryCode", "-"),
                            country = json.optString("countryName", "-"),
                            organization = json.optString("organizationName", ""),
                            isp = json.optString("isp", "-")
                        )
                        else -> IPInfo(
                            ip = json.optString("query", "-"),
                            countryCode = json.optString("countryCode", "-"),
                            country = json.optString("country", "-"),
                            organization = json.optString("org", ""),
                            isp = json.optString("isp", "-")
                        )
                    }
                    
                    if (ipInfo.ip != "-" && ipInfo.country != "-") {
                        return@withContext ipInfo
                    }
                }
            } catch (e: Exception) {
                lastException = e
                continue
            }
        }
        
        IPInfo(ip = "-", countryCode = "-", country = "-", organization = "", isp = "-")
    }
}

@Composable
private fun TestSummary(results: List<TestResult>) {
}


@Composable
private fun TestResultCard(
    endpoint: NetworkEndpoint,
    result: TestResult?,
    isTesting: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = when (result?.status) {
                TestStatus.SUCCESS -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                TestStatus.FAILED, TestStatus.TIMEOUT -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
                else -> MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        when (result?.status) {
                            TestStatus.SUCCESS -> MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            TestStatus.FAILED, TestStatus.TIMEOUT -> MaterialTheme.colorScheme.error.copy(alpha = 0.2f)
                            TestStatus.TESTING -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when (result?.status) {
                    TestStatus.TESTING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    TestStatus.SUCCESS -> {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    TestStatus.FAILED, TestStatus.TIMEOUT -> {
                        Icon(
                            imageVector = Icons.Default.Error,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    text = endpoint.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = endpoint.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = endpoint.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            
            Column(horizontalAlignment = Alignment.End) {
                when (result?.status) {
                    TestStatus.SUCCESS -> {
                        val latencyColor = when {
                            result.responseTime < 400 -> Color(0xFF4CAF50)
                            result.responseTime < 800 -> Color(0xFFF0B100)
                            else -> Color(0xFFEC2A34)
                        }
                        Text(
                            text = "${result.responseTime}ms",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = latencyColor
                        )
                    }
                    TestStatus.FAILED -> {
                        Text(
                            text = "连接失败",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    TestStatus.TIMEOUT -> {
                        Text(
                            text = "超时",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    TestStatus.TESTING -> {
                        Text(
                            text = "测试中...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                    else -> {
                        Text(
                            text = "等待测试",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private suspend fun testAllEndpoints(
    endpoints: List<NetworkEndpoint>,
    onResult: (TestResult) -> Unit
) {
    endpoints.forEach { endpoint ->
        val result = testEndpoint(endpoint)
        onResult(result)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun SiteSelectionCard(
    selectedSite: VideoSite?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSiteSelected: (VideoSite) -> Unit
) {
    var version by remember { mutableIntStateOf(0) }
    var showHidden by remember { mutableStateOf(false) }
    var menuSite by remember { mutableStateOf<VideoSite?>(null) }
    val pinned = remember(version) { SiteManager.pinnedSiteIds() }
    val hidden = remember(version) { SiteManager.hiddenSiteIds() }
    val ordered = remember(version, showHidden) {
        val all = SiteManager.availableSites
        val visible = all.filter { showHidden || it.id !in hidden || it.id == selectedSite?.id }
        visible.sortedWith(compareByDescending<VideoSite> { it.id in pinned }
            .thenBy { all.indexOf(it) })
    }
    val pageSize = 9
    val pages = ordered.chunked(pageSize).ifEmpty { listOf(emptyList()) }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxWidth().glassCard(24.dp).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "切换站点",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "点击切换 · 长按置顶或隐藏",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier.glassCapsule(selected = true)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "${SiteManager.availableSites.size} 个站点",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }

        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth()) { pageIndex ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                pages[pageIndex].chunked(3).forEach { rowSites ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowSites.forEach { site ->
                            SiteGridCard(
                                site = site,
                                selected = site.id == selectedSite?.id,
                                pinned = site.id in pinned,
                                hiddenSite = site.id in hidden,
                                modifier = Modifier.weight(1f),
                                onClick = { onSiteSelected(site) },
                                onLongClick = { menuSite = site }
                            )
                        }
                        repeat(3 - rowSites.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (pages.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage(
                            (pagerState.currentPage - 1).coerceAtLeast(0)
                        )
                    }
                }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上一页")
                }
                pages.indices.forEach { i ->
                    Box(
                        modifier = Modifier.padding(horizontal = 3.dp)
                            .size(if (i == pagerState.currentPage) 9.dp else 7.dp)
                            .clip(CircleShape)
                            .background(
                                if (i == pagerState.currentPage) GlassColors.Accent
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            )
                    )
                }
                IconButton(onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage(
                            (pagerState.currentPage + 1).coerceAtMost(pages.size - 1)
                        )
                    }
                }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下一页")
                }
            }
        }

        if (hidden.isNotEmpty()) {
            GlassChip(
                text = if (showHidden) "收起隐藏站点" else "显示隐藏站点（${hidden.size}）",
                selected = showHidden,
                onClick = { showHidden = !showHidden }
            )
        }
    }

    menuSite?.let { site ->
        AlertDialog(
            onDismissRequest = { menuSite = null },
            title = { Text(site.name) },
            text = { Text("选择操作") },
            confirmButton = {
                TextButton(onClick = {
                    SiteManager.togglePinned(site.id); version++; menuSite = null
                }) {
                    Text(if (site.id in pinned) "取消置顶" else "置顶")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        SiteManager.toggleHidden(site.id); version++; menuSite = null
                    }) {
                        Text(if (site.id in hidden) "取消隐藏" else "隐藏")
                    }
                    TextButton(onClick = { menuSite = null }) { Text("取消") }
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteGridCard(
    site: VideoSite,
    selected: Boolean,
    pinned: Boolean,
    hiddenSite: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(104.dp)
            .clip(RoundedCornerShape(20.dp))
            .then(if (selected) Modifier.border(2.5.dp, GlassColors.Accent, RoundedCornerShape(20.dp))
                  else Modifier.glassCard(20.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        if (selected) {
            // 选中高亮背景 = 当前全局背景（自定义图片/流动颜色）+ 玻璃描边
            GlassBackground(modifier = Modifier.fillMaxSize()) {}
            Box(
                modifier = Modifier.fillMaxSize()
                    .background(GlassColors.Accent.copy(alpha = 0.42f))
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.38f))
                    )
                )
            )
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier.size(44.dp).glassCircle(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = site.name.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = GlassColors.AccentDeep
                )
                AsyncImage(
                    model = site.baseUrl + "/favicon.ico",
                    contentDescription = site.name,
                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Fit
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = site.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            if (pinned || hiddenSite || site.isDefault) {
                Text(
                    text = listOfNotNull(
                        if (pinned) "置顶" else null,
                        if (hiddenSite) "已隐藏" else null,
                        if (site.isDefault) "默认" else null
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Color.White.copy(alpha = 0.85f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        if (selected) {
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    .size(22.dp).clip(CircleShape)
                    .background(GlassColors.Accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Check, contentDescription = "当前站点",
                    tint = Color.White, modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

private suspend fun testEndpoint(endpoint: NetworkEndpoint): TestResult {
    return withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        var lastErrorMessage: String? = null
        var timedOut = false

        try {
            kotlinx.coroutines.withTimeout(5000L) {
                val url = URL(endpoint.url)
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "HEAD"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) NetworkTest/1.0")

                val responseCode = connection.responseCode
                val responseTime = System.currentTimeMillis() - startTime

                connection.disconnect()

                if (responseCode in 200..399) {
                    TestResult(
                        endpoint = endpoint,
                        status = TestStatus.SUCCESS,
                        responseTime = responseTime
                    )
                } else {
                    TestResult(
                        endpoint = endpoint,
                        status = TestStatus.FAILED,
                        responseTime = 0,
                        errorMessage = "HTTP $responseCode"
                    )
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            TestResult(
                endpoint = endpoint,
                status = TestStatus.TIMEOUT,
                responseTime = 0,
                errorMessage = "连接超时"
            )
        } catch (e: java.net.SocketTimeoutException) {
            TestResult(
                endpoint = endpoint,
                status = TestStatus.TIMEOUT,
                responseTime = 0,
                errorMessage = "连接超时"
            )
        } catch (e: Exception) {
            TestResult(
                endpoint = endpoint,
                status = TestStatus.FAILED,
                responseTime = 0,
                errorMessage = e.message ?: "未知错误"
            )
        }
    }
}
