package com.android123av.app.screens

import android.util.Log

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.*
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.android123av.app.components.*
import com.android123av.app.models.Video
import com.android123av.app.models.ViewMode
import com.android123av.app.network.fetchVideosDataWithResponse
import com.android123av.app.network.fetchVideosPage20
import com.android123av.app.state.SearchTrigger
import com.android123av.app.ui.GlassChip
import com.android123av.app.ui.SearchGlassPanel
import com.android123av.app.ui.glassCapsule
import com.android123av.app.ui.glassCircle
import com.android123av.app.ui.glassSurface
import com.android123av.app.ui.GlassColors
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.android123av.app.R
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import com.android123av.app.network.parseVideosFromHtml
import com.android123av.app.network.searchVideos
import com.android123av.app.network.SiteManager
import com.android123av.app.state.SearchHistoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private const val TAG = "HomeScreen"

enum class SortOption(val displayName: String, val param: String) {
    RELEASE_DATE("发布日期", "release_date"),
    RECENT_UPDATE("最近更新", "recent"),
    TRENDING("热门", "hot"),
    MOST_FAVOURITE("最多关注", "follows"),
    MOST_VIEWED_TODAY("今日观看", "today"),
    MOST_VIEWED_WEEK("每周观看", "week"),
    MOST_VIEWED_MONTH("每月观看", "month"),
    MOST_VIEWED("最受欢迎", "views")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onVideoClick: (Video) -> Unit
) {
    var videos by remember { mutableStateOf<List<Video>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isCategoryChanging by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(1) }
    var hasNextPage by remember { mutableStateOf(true) }
    var hasPrevPage by remember { mutableStateOf(false) }
    var totalPages by remember { mutableIntStateOf(1) }
    var selectedCategory by remember { mutableStateOf("全部") }
    // 默认双列网格；rememberSaveable 保证切站/重组后不回退单列
    var viewMode by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(ViewMode.GRID)
    }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var selectedSortOption by remember { mutableStateOf(SortOption.RELEASE_DATE) }
    var showSearchDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<Video>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var hasSearched by remember { mutableStateOf(false) }
    var searchCurrentPage by remember { mutableIntStateOf(1) }
    var searchTotalPages by remember { mutableIntStateOf(1) }
    var searchTotalResults by remember { mutableIntStateOf(0) }
    var isEditingHistory by remember { mutableStateOf(false) }
    var isHistoryExpanded by remember { mutableStateOf(false) }

    val searchHistory by remember { derivedStateOf { SearchHistoryManager.searchHistory } }

    val searchTriggerCount = SearchTrigger.count
    LaunchedEffect(searchTriggerCount) {
        // 一次性消费：切 Tab 返回首页时计数残留不会再次弹出搜索
        if (SearchTrigger.consume()) showSearchDialog = true
    }

    val coroutineScope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    var isFocused by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    fun scrollToTop() {
        coroutineScope.launch {
            when (viewMode) {
                ViewMode.LIST -> listState.animateScrollToItem(0)
                ViewMode.GRID -> gridState.animateScrollToItem(0)
            }
        }
    }

    fun getCategoryUrl(category: String): String {
        return when (category) {
            "全部" -> SiteManager.buildZhUrl("all")
            "新发布" -> SiteManager.buildZhUrl("new")
            "最近更新" -> SiteManager.buildZhUrl("recent")
            "正在观看" -> SiteManager.buildZhUrl("hot")
            "未审查" -> SiteManager.buildZhUrl("uncensored?sort=${selectedSortOption.param}")
            else -> SiteManager.buildZhUrl("all")
        }
    }

    suspend fun performSearch(query: String, page: Int = 1) {
        if (query.isEmpty()) return

        try {
            withContext(Dispatchers.Main) {
                isSearching = true
                searchError = null
                hasSearched = true
            }

            val (results, paginationInfo) = searchVideos(query, page)

            withContext(Dispatchers.Main) {
                searchResults = results
                searchCurrentPage = paginationInfo.currentPage
                searchTotalPages = paginationInfo.totalPages
                searchTotalResults = paginationInfo.totalResults
                isSearching = false
                if (page == 1) {
                    SearchHistoryManager.addSearchHistory(query)
                }
            }
        } catch (e: IOException) {
            withContext(Dispatchers.Main) {
                searchError = "网络连接失败，请检查网络设置"
                isSearching = false
                searchResults = emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "搜索失败: ${e.message}")
            withContext(Dispatchers.Main) {
                searchError = "搜索失败，请稍后重试"
                isSearching = false
                searchResults = emptyList()
            }
        }
    }

    fun performManualSearch(query: String) {
        if (query.isEmpty()) {
            searchResults = emptyList()
            searchError = null
            hasSearched = false
            return
        }

        coroutineScope.launch {
            performSearch(query)
        }
    }

    LaunchedEffect(currentPage, selectedCategory, refreshTrigger, selectedSortOption) {
        if (selectedCategory != "未审查") {
            selectedSortOption = SortOption.RELEASE_DATE
        }
        isLoading = true
        isCategoryChanging = true
        scrollToTop()
        try {
            val categoryUrl = getCategoryUrl(selectedCategory)
            val (newVideos, paginationInfo) = fetchVideosPage20(categoryUrl, currentPage)
            videos = newVideos
            hasNextPage = paginationInfo.hasNextPage
            hasPrevPage = paginationInfo.hasPrevPage
            totalPages = paginationInfo.totalPages
        } catch (e: Exception) {
            Log.e(TAG, "加载视频失败: ${e.message}")
            videos = emptyList()
        } finally {
            isLoading = false
            isRefreshing = false
            isCategoryChanging = false
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.app_logo),
                            contentDescription = "123AV",
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column {
                            Row {
                                Text(
                                    text = "123",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "AV",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFE85A83)
                                )
                            }
                            HomeClock()
                        }
                    }
                },
                actions = {
                    // 与底部搜索圆钮一致：粉色半透明玻璃圆形按钮
                    IconButton(
                        onClick = { showSearchDialog = true },
                        modifier = Modifier
                            .size(44.dp)
                            .glassCircle(tint = GlassColors.Accent)
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "搜索",
                            tint = GlassColors.AccentDeep,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    IconButton(
                        onClick = {
                            viewMode = if (viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .glassCircle(tint = GlassColors.Accent)
                    ) {
                        Icon(
                            imageVector = if (viewMode == ViewMode.LIST) {
                                Icons.Default.Menu
                            } else {
                                Icons.Default.Apps
                            },
                            contentDescription = "切换视图",
                            tint = GlassColors.AccentDeep,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(it)
        ) {
            CategoryTabs(
                modifier = Modifier.fillMaxWidth(),
                onCategoryChange = { category ->
                    selectedCategory = category
                    currentPage = 1
                },
                onDoubleTapToTop = { scrollToTop() }
            )

            if (selectedCategory == "未审查") {
                SortOptionsBar(
                    selectedSortOption = selectedSortOption,
                    onSortOptionSelected = { sortOption ->
                        selectedSortOption = sortOption
                        currentPage = 1
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    refreshTrigger++
                    isRefreshing = true
                },
                modifier = Modifier.fillMaxSize()
            ) {
                Crossfade(
                    targetState = when {
                        isCategoryChanging -> ContentState.CATEGORY_LOADING
                        isLoading && videos.isEmpty() -> ContentState.LOADING
                        videos.isEmpty() -> ContentState.EMPTY
                        else -> ContentState.CONTENT
                    },
                    animationSpec = tween(300),
                    label = "contentCrossfade"
                ) { state ->
                    when (state) {
                        ContentState.CATEGORY_LOADING -> {
                            CategoryChangeLoading()
                        }
                        ContentState.LOADING -> {
                            LoadingSkeleton()
                        }
                        ContentState.EMPTY -> {
                            EmptyStateContent()
                        }
                        ContentState.CONTENT -> {
                            when (viewMode) {
                                ViewMode.LIST -> {
                                    VideoListContent(
                                        videos = videos,
                                        currentPage = currentPage,
                                        totalPages = totalPages,
                                        hasNextPage = hasNextPage,
                                        hasPrevPage = hasPrevPage,
                                        isLoading = isLoading,
                                        isCategoryChanging = isCategoryChanging,
                                        onVideoClick = onVideoClick,
                                        onLoadNext = { if (hasNextPage) currentPage++ },
                                        onLoadPrevious = { if (hasPrevPage) currentPage-- },
                                        onPageSelected = { page -> currentPage = page },
                                        listState = listState
                                    )
                                }
                                ViewMode.GRID -> {
                                    VideoGridContent(
                                        videos = videos,
                                        currentPage = currentPage,
                                        totalPages = totalPages,
                                        hasNextPage = hasNextPage,
                                        hasPrevPage = hasPrevPage,
                                        isLoading = isLoading,
                                        isCategoryChanging = isCategoryChanging,
                                        onVideoClick = onVideoClick,
                                        onLoadNext = { if (hasNextPage) currentPage++ },
                                        onLoadPrevious = { if (hasPrevPage) currentPage-- },
                                        onPageSelected = { page -> currentPage = page },
                                        gridState = gridState
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSearchDialog) {
        SearchDialog(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            onSearch = { 
                performManualSearch(searchQuery)
            },
            onDismiss = { 
                showSearchDialog = false
                searchQuery = ""
                searchResults = emptyList()
                searchError = null
                hasSearched = false
                searchTotalResults = 0
                isEditingHistory = false
            },
            searchResults = searchResults,
            isSearching = isSearching,
            searchError = searchError,
            hasSearched = hasSearched,
            onVideoClick = onVideoClick,
            searchHistory = searchHistory,
            onHistoryClick = { query ->
                searchQuery = query
                performManualSearch(query)
            },
            focusRequester = focusRequester,
            isFocused = isFocused,
            onFocusChanged = { isFocused = it },
            onClear = {
                searchQuery = ""
                searchResults = emptyList()
                searchError = null
                hasSearched = false
                searchTotalResults = 0
            },
            currentPage = searchCurrentPage,
            totalPages = searchTotalPages,
            totalResults = searchTotalResults,
            onPageChange = { page ->
                coroutineScope.launch {
                    performSearch(searchQuery, page)
                }
            },
            isEditingHistory = isEditingHistory,
            onToggleEditMode = { isEditingHistory = !isEditingHistory },
            onDeleteHistory = { SearchHistoryManager.removeSearchHistory(it) },
            onClearAllHistory = { 
                SearchHistoryManager.clearSearchHistory()
                isEditingHistory = false
            },
            isHistoryExpanded = isHistoryExpanded,
            onToggleHistoryExpanded = { isHistoryExpanded = !isHistoryExpanded }
        )
    }
}

@Composable
private fun LoadingOverlay(isLoading: Boolean) {
    if (isLoading) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(48.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 4.dp
            )
        }
    }
}

@Composable
internal fun VideoListContent(
    videos: List<Video>,
    currentPage: Int,
    totalPages: Int,
    hasNextPage: Boolean,
    hasPrevPage: Boolean,
    isLoading: Boolean,
    isCategoryChanging: Boolean,
    onVideoClick: (Video) -> Unit,
    onLoadNext: () -> Unit,
    onLoadPrevious: () -> Unit,
    onPageSelected: (Int) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    bottomPadding: Dp = 80.dp
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = bottomPadding
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(videos, key = { it.id }) { video ->
                VideoItem(
                    video = video,
                    onClick = { onVideoClick(video) }
                )
            }
            item {
                PaginationComponent(
                    currentPage = currentPage,
                    totalPages = totalPages,
                    hasNextPage = hasNextPage,
                    hasPrevPage = hasPrevPage,
                    isLoading = isLoading,
                    onLoadNext = onLoadNext,
                    onLoadPrevious = onLoadPrevious,
                    onPageSelected = onPageSelected
                )
            }
        }

        LoadingOverlay(isLoading = isCategoryChanging)
    }
}

@Composable
internal fun VideoGridContent(
    videos: List<Video>,
    currentPage: Int,
    totalPages: Int,
    hasNextPage: Boolean,
    hasPrevPage: Boolean,
    isLoading: Boolean,
    isCategoryChanging: Boolean,
    onVideoClick: (Video) -> Unit,
    onLoadNext: () -> Unit,
    onLoadPrevious: () -> Unit,
    onPageSelected: (Int) -> Unit,
    gridState: LazyGridState,
    bottomPadding: Dp = 80.dp
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            state = gridState,
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = bottomPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(videos, key = { it.id }) { video ->
                VideoCardGridItem(
                    video = video,
                    onClick = { onVideoClick(video) }
                )
            }
            item(span = { GridItemSpan(2) }) {
                PaginationComponent(
                    currentPage = currentPage,
                    totalPages = totalPages,
                    hasNextPage = hasNextPage,
                    hasPrevPage = hasPrevPage,
                    isLoading = isLoading,
                    onLoadNext = onLoadNext,
                    onLoadPrevious = onLoadPrevious,
                    onPageSelected = onPageSelected
                )
            }
        }

        LoadingOverlay(isLoading = isCategoryChanging)
    }
}

@Composable
private fun EmptyStateContent() {
    val scrollState = rememberScrollState()
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(80.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
            Text(
                text = "暂无视频数据",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "下拉刷新重新加载",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun LoadingSkeleton() {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        repeat(5) {
            item {
                ShimmerVideoCard()
            }
        }
    }
}

@Composable
private fun CategoryChangeLoading() {
    val infiniteTransition = rememberInfiniteTransition(label = "loadingAnimation")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(48.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = alpha),
            strokeWidth = 4.dp
        )
    }
}

internal enum class ContentState {
    LOADING, EMPTY, CONTENT, CATEGORY_LOADING
}

@Composable
private fun SortOptionsBar(
    selectedSortOption: SortOption,
    onSortOptionSelected: (SortOption) -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "排序方式",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            ) {}
            IconButton(
                onClick = { isExpanded = !isExpanded },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (isExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SortOption.entries.forEach { sortOption ->
                    val isSelected = sortOption == selectedSortOption
GlassChip(
                        text = sortOption.displayName,
                        selected = isSelected,
                        onClick = { onSortOptionSelected(sortOption) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchDialog(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onDismiss: () -> Unit,
    searchResults: List<Video>,
    isSearching: Boolean,
    searchError: String?,
    hasSearched: Boolean,
    onVideoClick: (Video) -> Unit,
    searchHistory: List<String>,
    onHistoryClick: (String) -> Unit,
    focusRequester: FocusRequester,
    isFocused: Boolean,
    onFocusChanged: (Boolean) -> Unit,
    onClear: () -> Unit,
    currentPage: Int,
    totalPages: Int,
    totalResults: Int,
    onPageChange: (Int) -> Unit,
    isEditingHistory: Boolean,
    onToggleEditMode: () -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    isHistoryExpanded: Boolean,
    onToggleHistoryExpanded: () -> Unit
) {
    val keyboardController = LocalSoftwareKeyboardController.current

    BasicAlertDialog(
        onDismissRequest = onDismiss, modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp), properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        ), content = {
            SearchGlassPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 850.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "搜索视频",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(40.dp)
                                .glassCircle()
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "关闭",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    val searchIconModifier = Modifier
                        .size(40.dp)
                        .glassCircle(tint = if (isFocused) GlassColors.Accent else null)
                    val clearIconModifier = Modifier
                        .size(36.dp)
                        .glassCircle()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassSurface(RoundedCornerShape(28.dp))
                    ) {
                        TextField(
                            value = query,
                            onValueChange = { newValue ->
                                if (newValue.length <= 15) {
                                    onQueryChange(newValue)
                                }
                            },
                            placeholder = {
                                Text(
                                    "输入关键词搜索...",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .onFocusChanged { onFocusChanged(it.isFocused) },
                            leadingIcon = {
                                Box(
                                    modifier = searchIconModifier,
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = "搜索",
                                        tint = if (isFocused) {
                                            Color.White
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(
                                        onClick = onClear,
                                        modifier = clearIconModifier
                                    ) {
                                        Icon(
                                            Icons.Default.Clear,
                                            contentDescription = "清除",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else if (isFocused) {
                                    Spacer(modifier = Modifier.width(48.dp))
                                }
                            },
                            keyboardOptions = KeyboardOptions.Default.copy(
                                imeAction = ImeAction.Search
                            ),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    keyboardController?.hide()
                                    onSearch()
                                }
                            ),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                                cursorColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    if (searchHistory.isNotEmpty() && !hasSearched && query.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "搜索历史",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Box(
                                    modifier = Modifier
                                        .glassCapsule(selected = true)
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "${searchHistory.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AnimatedVisibility(visible = isEditingHistory) {
                                    Row(
                                        modifier = Modifier
                                            .height(32.dp)
                                            .glassCapsule()
                                            .clickable { onClearAllHistory() }
                                            .padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteSweep,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "清空",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = !isEditingHistory && searchHistory.size > 6) {
                                    Box(
                                        modifier = Modifier
                                            .glassCapsule()
                                            .clickable { onToggleHistoryExpanded() }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = if (isHistoryExpanded) "收起" else "更多",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Icon(
                                                imageVector = if (isHistoryExpanded) {
                                                    Icons.Default.KeyboardArrowUp
                                                } else {
                                                    Icons.Default.KeyboardArrowDown
                                                },
                                                contentDescription = if (isHistoryExpanded) "收起" else "展开",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .glassCapsule(selected = isEditingHistory)
                                        .clickable { onToggleEditMode() }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isEditingHistory) {
                                                Icons.Default.Done
                                            } else {
                                                Icons.Default.Edit
                                            },
                                            contentDescription = if (isEditingHistory) "完成" else "编辑",
                                            tint = if (isEditingHistory) {
                                                Color.White
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isEditingHistory) "完成" else "管理",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isEditingHistory) {
                                                Color.White
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val displayHistory = when {
                            isEditingHistory -> searchHistory
                            isHistoryExpanded || searchHistory.size <= 8 -> searchHistory
                            else -> searchHistory.take(8)
                        }

                        val itemsPerRow = 3
                        val maxRows = if (isEditingHistory || isHistoryExpanded) Int.MAX_VALUE else 2
                        val maxItems = maxRows * itemsPerRow
                        val actualDisplayHistory = if (isEditingHistory || isHistoryExpanded || searchHistory.size <= maxItems) {
                            displayHistory
                        } else {
                            displayHistory.take(maxItems)
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(itemsPerRow),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.heightIn(max = if (isEditingHistory || isHistoryExpanded) 320.dp else 72.dp)
                        ) {
                            items(actualDisplayHistory, key = { it }) { historyItem ->
                                var isDeleting by remember { mutableStateOf(false) }
                                val scale by animateFloatAsState(
                                    targetValue = if (isDeleting) 0.8f else 1f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessLow
                                    ),
                                    label = "itemScale"
                                )
                                val itemAlpha by animateFloatAsState(
                                    targetValue = if (isDeleting) 0f else 1f,
                                    animationSpec = tween(200),
                                    label = "itemAlpha"
                                )
                                val itemRotationZ by animateFloatAsState(
                                    targetValue = if (isDeleting) 5f else 0f,
                                    animationSpec = tween(200),
                                    label = "itemRotation"
                                )
                                
                                LaunchedEffect(isDeleting) {
                                    if (isDeleting) {
                                        delay(300)
                                        onDeleteHistory(historyItem)
                                    }
                                }
                                
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                            this.alpha = itemAlpha
                                            rotationZ = itemRotationZ
                                        }
                                        .glassCapsule()
                                        .clickable { onHistoryClick(historyItem) }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(
                                                Icons.Default.History,
                                                contentDescription = null,
                                                tint = GlassColors.Accent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = historyItem,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )

                                            if (isEditingHistory) {
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(20.dp)
                                                        .glassCircle(tint = MaterialTheme.colorScheme.error)
                                                        .clickable { isDeleting = true },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        Icons.Default.Close,
                                                        contentDescription = "删除",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        when {
                            isSearching -> {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(64.dp)
                                                .glassCircle(tint = GlassColors.Accent),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(32.dp),
                                                color = Color.White,
                                                strokeWidth = 3.dp
                                            )
                                        }
                                        Text(
                                            text = "正在搜索...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            searchError != null -> {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(72.dp)
                                                .glassCircle(tint = MaterialTheme.colorScheme.error)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                Icon(
                                                    Icons.Default.CloudOff,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(36.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "搜索失败",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = searchError,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 32.dp)
                                        )
                                    }
                                }
                            }

                            searchResults.isNotEmpty() -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .glassCapsule()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    Icons.Default.Search,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "找到 $totalResults 个相关视频",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(searchResults, key = { it.id }) { video ->
                                            VideoItem(
                                                video = video,
                                                onClick = { onVideoClick(video) }
                                            )
                                        }
                                    }

                                    if (totalPages > 1) {
                                        SearchPagination(
                                            currentPage = currentPage,
                                            totalPages = totalPages,
                                            onPageChange = onPageChange,
                                            isLoading = isSearching
                                        )
                                    }
                                }
                            }

                            hasSearched && query.isNotEmpty() -> {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(80.dp)
                                                .glassCircle()
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                Icon(
                                                    Icons.Default.SearchOff,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(40.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "未找到相关结果",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "试试其他关键词",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        })
}

@Composable
private fun SearchPagination(
    currentPage: Int,
    totalPages: Int,
    onPageChange: (Int) -> Unit,
    isLoading: Boolean
) {
    var showPageSelector by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .glassCapsule()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { if (currentPage > 1) onPageChange(currentPage - 1) },
                    enabled = currentPage > 1 && !isLoading,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "上一页",
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .padding(vertical = 4.dp)
                        .glassCapsule(selected = true)
                        .clickable { showPageSelector = true }
                ) {
                    Text(
                        text = "第 $currentPage / $totalPages 页",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                IconButton(
                    onClick = { if (currentPage < totalPages) onPageChange(currentPage + 1) },
                    enabled = currentPage < totalPages && !isLoading,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "下一页",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    if (showPageSelector) {
        PageSelectorDialog(
            currentPage = currentPage,
            totalPages = totalPages,
            onDismiss = { showPageSelector = false },
            onPageSelected = { page ->
                onPageChange(page)
                showPageSelector = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageSelectorDialog(
    currentPage: Int,
    totalPages: Int,
    onDismiss: () -> Unit,
    onPageSelected: (Int) -> Unit
) {
    var selectedPage by remember { mutableIntStateOf(currentPage) }

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SearchGlassPanel(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "选择页码",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(totalPages) { page ->
                        val pageNumber = page + 1
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .glassSurface(
                                    RoundedCornerShape(14.dp),
                                    tint = if (selectedPage == pageNumber) GlassColors.Accent else null
                                )
                                .clickable {
                                    selectedPage = pageNumber
                                    onPageSelected(pageNumber)
                                }
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = pageNumber.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selectedPage == pageNumber) {
                                        Color.White
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    fontWeight = if (selectedPage == pageNumber) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    }
                                )
                            }
                        }
                    }
                }
            }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .glassCapsule()
                            .clickable { onDismiss() }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text("取消", style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .glassCapsule(selected = true)
                            .clickable { onPageSelected(selectedPage) }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(
                            "确定",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

/** 首页标题区实时时钟：HH:mm，每分钟更新，小时粉色、分钟深色。 */
@Composable
private fun HomeClock() {
    var time by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            time = LocalTime.now()
            val millisToNextMinute = (60 - time.second) * 1000L - time.nano / 1_000_000
            delay(millisToNextMinute.coerceAtLeast(1000L))
        }
    }
    val hour = time.format(DateTimeFormatter.ofPattern("HH"))
    val minute = time.format(DateTimeFormatter.ofPattern("mm"))
    Row {
        Text(
            text = "$hour:",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = GlassColors.Accent
        )
        Text(
            text = minute,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
