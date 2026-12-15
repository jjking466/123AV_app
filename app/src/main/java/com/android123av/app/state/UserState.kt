package com.android123av.app.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.android123av.app.models.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 离线账号状态（纯本地注册/登录，不联网）。 */
class UserState {
    val isLoggedIn: Boolean get() = UserStateManager.isLoggedIn
    val userId: String get() = UserStateManager.userId
    val userName: String get() = UserStateManager.userName
    val isLoggingIn: Boolean get() = UserStateManager.isLoggingIn
    val loginError: String get() = UserStateManager.loginError

    fun performLogin(username: String, password: String, coroutineScope: CoroutineScope) {
        coroutineScope.launch {
            UserStateManager.updateLoggingIn(true)
            UserStateManager.updateLoginError("")
            val error = withContext(Dispatchers.IO) {
                UserStateManager.login(username, password)
            }
            if (error != null) UserStateManager.updateLoginError(error)
            UserStateManager.updateLoggingIn(false)
        }
    }

    fun performRegister(username: String, password: String, coroutineScope: CoroutineScope) {
        coroutineScope.launch {
            UserStateManager.updateLoggingIn(true)
            UserStateManager.updateLoginError("")
            val error = withContext(Dispatchers.IO) {
                UserStateManager.register(username, password)
            }
            if (error != null) UserStateManager.updateLoginError(error)
            UserStateManager.updateLoggingIn(false)
        }
    }

    fun performLogout() {
        UserStateManager.onLogout()
    }

    fun getCurrentUser(): User? =
        UserStateManager.getCurrentUserInfo()?.let { (id, name, email) ->
            User(id = id, name = name, email = email)
        }
}

@Composable
fun rememberUserState(): UserState = remember { UserState() }
