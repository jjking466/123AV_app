package com.android123av.app.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * 底栏独立搜索按钮 → 首页打开搜索对话框的一次性触发。
 * request 后由首页 consume 消费；未消费的触发只打开一次，
 * 切换 Tab 返回首页不会因计数残留再次弹出搜索。
 */
object SearchTrigger {
    var count by mutableIntStateOf(0)
        private set

    private var pending = false

    fun request() {
        pending = true
        count++
    }

    /** 消费一次触发：有待处理触发时返回 true 并清除。 */
    fun consume(): Boolean {
        val result = pending
        pending = false
        return result
    }
}
