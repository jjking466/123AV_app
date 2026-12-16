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
    val isDefault: Boolean = false,
    val testPath: String = "/cn"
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
            description = "MissAV（原生玻璃）"
        ),
        VideoSite(
            id = "javdb_com",
            name = "JavDB",
            baseUrl = "https://javdb.com",
            description = "JavDB 番号资料库（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "aplovesoon_com",
            name = "AVPorn",
            baseUrl = "https://aplovesoon.com",
            description = "aplovesoon（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "hohoj_tv",
            name = "HoHoJ",
            baseUrl = "https://hohoj.tv",
            description = "HoHoJ（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "mjv001_com",
            name = "MJV",
            baseUrl = "https://mjv001.com",
            description = "MJV（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "jable_tv",
            name = "Jable",
            baseUrl = "https://jable.tv",
            description = "Jable（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "jav_guru",
            name = "JavGuru",
            baseUrl = "https://jav.guru",
            description = "JavGuru（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "javdock_com",
            name = "JavDock",
            baseUrl = "https://www.javdock.com",
            description = "JavDock（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "javmost_ws",
            name = "JavMost",
            baseUrl = "https://www.javmost.ws",
            description = "JavMost（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "cosplaytele_com",
            name = "Cosplaytele",
            baseUrl = "https://cosplaytele.com",
            description = "Cosplaytele（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "rouvod_xyz",
            name = "肉视频",
            baseUrl = "https://rouvod.xyz",
            description = "肉视频（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "supjav_com",
            name = "SupJav",
            baseUrl = "https://supjav.com",
            description = "SupJav（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "javchu_com",
            name = "JavChu",
            baseUrl = "https://javchu.com",
            description = "JavChu（原生玻璃）",
            testPath = "/"
        ),
        VideoSite(
            id = "coser_tv",
            name = "Coser",
            baseUrl = "https://coser.tv",
            description = "Coser（原生玻璃）",
            testPath = "/zh-hans/"
        ),
        VideoSite(
            id = "wumaobi_com", name = "无毛逼", baseUrl = "https://wumaobi.com",
            description = "无毛逼（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "cospuri_com", name = "Cospuri", baseUrl = "https://www.cospuri.com",
            description = "Cospuri（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "legsjapan_com", name = "LegsJapan", baseUrl = "https://www.legsjapan.com",
            description = "LegsJapan（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "javbus_com", name = "JavBus", baseUrl = "https://www.javbus.com",
            description = "JavBus（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "kissjav_li", name = "KissJAV", baseUrl = "https://kissjav.li",
            description = "KissJAV（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "kanav_ad", name = "KanAV", baseUrl = "https://kanav.ad",
            description = "KanAV（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "pornbest_org", name = "PornBest", baseUrl = "https://pornbest.org",
            description = "PornBest（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "hpjav_com", name = "HPJAV", baseUrl = "https://hpjav.com",
            description = "HPJAV（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "jav777_xyz", name = "JAV777", baseUrl = "https://jav777.xyz",
            description = "JAV777（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "helloavgirls_com", name = "HelloAVGirls", baseUrl = "https://helloavgirls.com",
            description = "HelloAVGirls（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "91porna_com", name = "91Porna", baseUrl = "https://91porna.com",
            description = "91Porna（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "dfjav_com", name = "飞机AV", baseUrl = "https://dfjav.com",
            description = "飞机AV（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "someav_com", name = "SomeAV", baseUrl = "https://someav.com",
            description = "SomeAV（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "porn87_tv", name = "Porn87", baseUrl = "https://porn87.tv",
            description = "Porn87（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "playav_tv", name = "PlayAV", baseUrl = "https://playav.tv",
            description = "PlayAV（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "69vj_com", name = "69VJ", baseUrl = "https://69vj.com",
            description = "69VJ（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "airav_io", name = "AirAV", baseUrl = "https://airav.io",
            description = "AirAV（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "xmorex_com", name = "XMoreX", baseUrl = "https://cn.xmorex.com",
            description = "XMoreX（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "javrate_com", name = "JavRate", baseUrl = "https://javrate.com",
            description = "JavRate（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "wuxiants_com", name = "无限臀山", baseUrl = "https://wxts.wuxiants564.com",
            description = "无限臀山（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "fangsung_com", name = "放松 Fangsung", baseUrl = "https://www.fangsung.com",
            description = "放松 Fangsung（原生玻璃）", testPath = "/"
        ),
        VideoSite(
            id = "ltxlib_dpdns", name = "Jasna-LTX", baseUrl = "https://ltxlib.dpdns.org",
            description = "Jasna-LTX 资源库（原生玻璃）", testPath = "/"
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

    fun pinnedSiteIds(): Set<String> =
        sharedPreferences?.getString("site_pinned_ids", "")?.split(",")
            ?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    fun hiddenSiteIds(): Set<String> =
        sharedPreferences?.getString("site_hidden_ids", "")?.split(",")
            ?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    fun togglePinned(siteId: String) {
        val current = pinnedSiteIds().toMutableSet()
        if (!current.add(siteId)) current.remove(siteId)
        sharedPreferences?.edit()?.putString("site_pinned_ids", current.joinToString(","))?.apply()
    }

    fun toggleHidden(siteId: String) {
        val current = hiddenSiteIds().toMutableSet()
        if (!current.add(siteId)) current.remove(siteId)
        sharedPreferences?.edit()?.putString("site_hidden_ids", current.joinToString(","))?.apply()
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
