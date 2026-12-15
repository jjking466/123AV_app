package com.android123av.app.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** 底栏独立搜索按钮 → 首页打开搜索对话框的触发计数。 */
object SearchTrigger {
    var count by mutableIntStateOf(0)
        private set

    fun request() {
        count++
    }
}
