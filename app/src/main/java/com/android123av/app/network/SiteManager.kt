package com.android123av.app.network

import android.content.Context
import android.content.SharedPreferences
import com.android123av.app.constants.AppConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VideoSite(
    val id: String,
    val name: String,
    val baseUrl: String,
    val description: String,
    val isDefault: Boolean = false
)

object SiteManager {
    private var sharedPreferences: SharedPreferences? = null

    private val defaultSite = VideoSite(
        id = AppConstants.DEFAULT_SITE_ID,
        name = "123AV 主站",
        baseUrl = "https://123av.com",
        description = "主站点",
        isDefault = true
    )

    private val availableSitesList = listOf(
        VideoSite(
            id = "123av_com",
            name = "123AV 主站",
            baseUrl = "https://123av.com",
            description = "主站点",
            isDefault = true
        ),
        VideoSite(
            id = "missav_ws",
            name = "MissAV",
            baseUrl = "https://missav.ws",
            description = "MissAV（网页版）"
        )
        // 1av.to 已变为迁移公告页（无视频列表），2026-12 移除；
        // 已保存旧站点 ID 的用户经 loadSelectedSite 回退到默认站。
    )

    private val _selectedSite = MutableStateFlow(defaultSite)
    val selectedSite: StateFlow<VideoSite> = _selectedSite.asStateFlow()

    private val _sites = MutableStateFlow<List<VideoSite>>(availableSitesList)
    val sites: StateFlow<List<VideoSite>> = _sites.asStateFlow()

    private var siteChangeListener: ((VideoSite) -> Unit)? = null

    val availableSites: List<VideoSite>
        get() = availableSitesList

    private fun getDefaultSite(): VideoSite {
        return defaultSite
    }

    fun initialize(context: Context) {
        sharedPreferences = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE)
        loadSelectedSite()
    }

    private fun loadSelectedSite() {
        sharedPreferences?.let { prefs ->
            val savedSiteId = prefs.getString(AppConstants.KEY_SELECTED_SITE_ID, AppConstants.DEFAULT_SITE_ID)
            val site = availableSites.find { it.id == savedSiteId } ?: getDefaultSite()
            _selectedSite.value = site
        }
    }

    fun selectSite(siteId: String) {
        val site = availableSites.find { it.id == siteId } ?: getDefaultSite()
        
        sharedPreferences?.edit()?.apply {
            putString(AppConstants.KEY_SELECTED_SITE_ID, siteId)
            apply()
        }

        val previousSite = _selectedSite.value
        _selectedSite.value = site

        if (previousSite.id != site.id) {
            // 离线账号与站点无关，切站不登出
            siteChangeListener?.invoke(site)
        }
    }

    fun selectSite(site: VideoSite) {
        selectSite(site.id)
    }

    fun getCurrentSite(): VideoSite {
        return _selectedSite.value
    }

    fun getCurrentBaseUrl(): String {
        return _selectedSite.value.baseUrl
    }

    fun getCurrentSiteId(): String {
        return _selectedSite.value.id
    }

    fun isMissAv(): Boolean = _selectedSite.value.id == "missav_ws"

    fun getCurrentSiteName(): String {
        return _selectedSite.value.name
    }

    fun setSiteChangeListener(listener: (VideoSite) -> Unit) {
        siteChangeListener = listener
    }

    fun removeSiteChangeListener() {
        siteChangeListener = null
    }

    fun isSiteAvailable(siteId: String): Boolean {
        return availableSites.any { it.id == siteId }
    }

    fun buildUrl(path: String): String {
        val baseUrl = getCurrentBaseUrl().removeSuffix("/")
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "$baseUrl$cleanPath"
    }

    /**
     * 站点中文路径已由 /zh 改为 /cn（2026-12 改版）。
     * 入参可能是相对路径（"v/xxx"、"genres"）、带语言前缀的站内 href
     * （"/cn/genres/xxx"、旧的 "/zh/..."）或完整 URL，统一归一化后拼 /cn/ 前缀，
     * 避免出现 /cn/cn/ 这类重复前缀。
     */
    fun buildZhUrl(path: String): String {
        var clean = path.trim()
        val baseUrl = getCurrentBaseUrl().removeSuffix("/")
        if (clean.startsWith(baseUrl)) {
            clean = clean.removePrefix(baseUrl)
        }
        clean = clean.removePrefix("/")
        for (prefix in listOf("cn/", "zh/", "tw/")) {
            if (clean.startsWith(prefix)) {
                clean = clean.removePrefix(prefix)
                break
            }
        }
        return buildUrl("/cn/$clean")
    }
}
