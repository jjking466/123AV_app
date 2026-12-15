package com.android123av.app.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 用户状态门面：底层为离线账号（OfflineAccountManager，纯本地不联网）。
 * 保留原有 API 供各页面使用；登录状态重启保持，不再做云端校验
 * （站点云端接口带 Turnstile 不可用）。
 */
object UserStateManager {
    var isLoggedIn by mutableStateOf(false)
        private set
    var userId by mutableStateOf("")
        private set
    var userName by mutableStateOf("")
        private set
    var userEmail by mutableStateOf("")
        private set
    var isLoggingIn by mutableStateOf(false)
    var loginError by mutableStateOf("")

    // 旧版「记住密码」已废弃（离线账号本身保持登录），保留字段兼容旧引用
    var rememberMe by mutableStateOf(false)
    var savedUsername by mutableStateOf("")
    var savedPassword by mutableStateOf("")

    private var loginSuccessListener: (() -> Unit)? = null

    fun initialize(context: Context) {
        OfflineAccountManager.initialize(context)
        LocalFavoritesManager.initialize(context)
        syncFromOfflineAccount()
    }

    private fun syncFromOfflineAccount() {
        val name = OfflineAccountManager.currentUsername
        isLoggedIn = name != null
        userName = name ?: ""
        userId = name ?: ""
        userEmail = ""
    }

    /** 离线注册，成功后自动登录。返回错误信息，成功为 null。 */
    fun register(username: String, password: String): String? =
        when (val result = OfflineAccountManager.register(username, password)) {
            is OfflineAccountManager.Result.Success -> {
                syncFromOfflineAccount()
                loginError = ""
                loginSuccessListener?.invoke()
                null
            }
            is OfflineAccountManager.Result.Failure -> result.message
        }

    /** 离线登录。返回错误信息，成功为 null。 */
    fun login(username: String, password: String): String? =
        when (val result = OfflineAccountManager.login(username, password)) {
            is OfflineAccountManager.Result.Success -> {
                syncFromOfflineAccount()
                loginError = ""
                loginSuccessListener?.invoke()
                null
            }
            is OfflineAccountManager.Result.Failure -> result.message
        }

    fun onLoginSuccess(username: String, userId: String = "", email: String = "") {
        syncFromOfflineAccount()
        isLoggingIn = false
        loginError = ""
        loginSuccessListener?.invoke()
    }

    fun onLogout() {
        OfflineAccountManager.logout()
        syncFromOfflineAccount()
        loginError = ""
    }

    fun setLoginSuccessListener(listener: () -> Unit) {
        loginSuccessListener = listener
    }

    fun clearLoginSuccessListener() {
        loginSuccessListener = null
    }

    fun updateLoginError(error: String) {
        loginError = error
        isLoggingIn = false
    }

    fun updateLoggingIn(loggingIn: Boolean) {
        isLoggingIn = loggingIn
    }

    fun updateRememberMe(enabled: Boolean, username: String = "", password: String = "") {
        // 离线账号默认保持登录，不再保存明文密码
        rememberMe = false
        savedUsername = ""
        savedPassword = ""
    }

    fun clearSavedCredentials() {
        rememberMe = false
        savedUsername = ""
        savedPassword = ""
    }

    suspend fun validateLoginStatus(): Boolean = OfflineAccountManager.isLoggedIn

    suspend fun fetchAndUpdateUserInfo() {
        syncFromOfflineAccount()
    }

    fun getCurrentUserInfo(): Triple<String, String, String>? =
        if (isLoggedIn && userName.isNotEmpty()) Triple(userId, userName, userEmail) else null
}
