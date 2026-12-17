package com.android123av.app.state

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.android123av.app.models.Video
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地收藏：与离线账号绑定，多账号数据隔离。
 * 存储（SharedPreferences "local_favorites"）：每个归属一个 JSON 数组
 *  - 登录账号：key = "fav_<用户名小写>"
 *  - 访客（未登录）：key = "fav_guest"，注册/登录时合并进账号
 * 条目：{id, title, duration, thumbnailUrl, addedAt}
 * 旧版收藏为云端数据、无本地存量，无需迁移。
 */
object LocalFavoritesManager {
    private const val PREFS_NAME = "local_favorites"
    private const val GUEST_KEY = "fav_guest"

    private var prefs: SharedPreferences? = null

    /** 收藏变更计数，Compose 读它即可感知刷新。 */
    var version by mutableIntStateOf(0)
        private set

    fun initialize(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun ownerKey(username: String?): String =
        if (username.isNullOrBlank()) GUEST_KEY else "fav_" + username.lowercase()

    private fun currentKey(): String = ownerKey(OfflineAccountManager.currentUsername)

    fun favorites(): List<Video> = load(currentKey())

    fun isFavorite(videoId: String): Boolean = load(currentKey()).any { it.id == videoId }

    private var lastToggleId: String? = null
    private var lastToggleAt = 0L

    /** 切换收藏，返回切换后是否已收藏。 */
    fun toggle(video: Video): Boolean {
        // 防重复触发：嵌套 clickable/连点在 400ms 内二次 toggle 会把
        // 刚切换的状态自动回退（真机反馈），直接返回当前状态
        val now = System.currentTimeMillis()
        if (video.id == lastToggleId && now - lastToggleAt < 400) {
            return isFavorite(video.id)
        }
        lastToggleId = video.id
        lastToggleAt = now
        val key = currentKey()
        val list = load(key).toMutableList()
        val existing = list.indexOfFirst { it.id == video.id }
        val nowFavorite: Boolean
        if (existing >= 0) {
            list.removeAt(existing)
            nowFavorite = false
        } else {
            list.add(0, Video(
                id = video.id,
                title = video.title,
                duration = video.duration,
                thumbnailUrl = video.thumbnailUrl
            ))
            nowFavorite = true
        }
        save(key, list)
        version++
        return nowFavorite
    }

    /** 批量合并收藏（JavDB 官方收藏同步），返回新增条数。 */
    fun addAll(videos: List<Video>): Int {
        val key = currentKey()
        val list = load(key).toMutableList()
        val known = list.map { it.id }.toHashSet()
        var added = 0
        videos.forEach { v ->
            if (v.id.isNotBlank() && known.add(v.id)) {
                list.add(Video(id = v.id, title = v.title, duration = v.duration, thumbnailUrl = v.thumbnailUrl))
                added++
            }
        }
        if (added > 0) { save(key, list); version++ }
        return added
    }

    /** 已收藏条目时长为空时回填（收藏时详情未加载完时长没存上）。 */
    fun updateDurationIfBlank(videoId: String, duration: String) {
        if (duration.isBlank()) return
        val key = currentKey()
        val list = load(key)
        val idx = list.indexOfFirst { it.id == videoId && it.duration.isBlank() }
        if (idx < 0) return
        save(key, list.mapIndexed { i, v -> if (i == idx) v.copy(duration = duration) else v })
        version++
    }

    fun remove(videoId: String) {
        val key = currentKey()
        save(key, load(key).filter { it.id != videoId })
        version++
    }

    /** 注册/登录时把访客收藏合并进账号（按 id 去重，账号已有优先），合并后清空访客。 */
    fun mergeGuestInto(username: String) {
        val guest = load(GUEST_KEY)
        if (guest.isEmpty()) return
        val key = ownerKey(username)
        val merged = load(key).toMutableList()
        val known = merged.map { it.id }.toHashSet()
        guest.forEach { if (known.add(it.id)) merged.add(it) }
        save(key, merged)
        prefs?.edit()?.remove(GUEST_KEY)?.apply()
        version++
    }

    private fun load(key: String): List<Video> {
        val raw = prefs?.getString(key, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                Video(
                    id = item.optString("id"),
                    title = item.optString("title"),
                    duration = item.optString("duration"),
                    thumbnailUrl = item.optString("thumbnailUrl").takeIf { it.isNotBlank() }
                )
            }.filter { it.id.isNotBlank() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(key: String, videos: List<Video>) {
        val array = JSONArray()
        videos.forEach { video ->
            array.put(JSONObject().apply {
                put("id", video.id)
                put("title", video.title)
                put("duration", video.duration)
                put("thumbnailUrl", video.thumbnailUrl ?: "")
                put("addedAt", System.currentTimeMillis())
            })
        }
        prefs?.edit()?.putString(key, array.toString())?.apply()
    }
}
