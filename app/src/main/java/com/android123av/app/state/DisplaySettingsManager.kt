package com.android123av.app.state

import android.app.Activity
import android.content.Context
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 全屏模式（沉浸式隐藏状态栏）开关：持久化，切换立即生效。
 * 仅隐藏状态栏，保留导航栏；从屏幕边缘下滑可临时唤出。
 * 播放器全屏有自己的沉浸逻辑，不受此开关影响（MainApplication 跳过播放器）。
 */
object DisplaySettingsManager {
    private const val PREFS = "display_prefs"
    private const val KEY_FULLSCREEN = "fullscreen_mode"

    private val _fullscreen = MutableStateFlow(false)
    val fullscreen: StateFlow<Boolean> = _fullscreen.asStateFlow()

    fun initialize(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _fullscreen.value = prefs.getBoolean(KEY_FULLSCREEN, false)
    }

    fun isFullscreen(): Boolean = _fullscreen.value

    fun setFullscreen(context: Context, enabled: Boolean) {
        _fullscreen.value = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_FULLSCREEN, enabled).apply()
        (context as? Activity)?.let { applyTo(it) }
    }

    /** 把当前全屏设置应用到某个 Activity 的窗口。 */
    fun applyTo(activity: Activity) {
        val window = activity.window ?: return
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (_fullscreen.value) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }
}
