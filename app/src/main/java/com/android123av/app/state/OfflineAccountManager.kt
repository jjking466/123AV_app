package com.android123av.app.state

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 离线账号：纯本地注册/登录，不联网（站点云端接口带 Turnstile 不可用）。
 * 密码以 PBKDF2-HmacSHA256 + 随机盐哈希存储，绝不明文落盘。
 * 数据模型（SharedPreferences "offline_accounts"）：
 *  - accounts: JSON 数组 [{username, salt(Base64), hash(Base64), createdAt}]
 *  - current_user: 当前登录用户名（重启保持登录），空表示未登录
 */
object OfflineAccountManager {
    private const val PREFS_NAME = "offline_accounts"
    private const val KEY_ACCOUNTS = "accounts"
    private const val KEY_CURRENT_USER = "current_user"
    private const val ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    private var prefs: SharedPreferences? = null

    var currentUsername by mutableStateOf<String?>(null)
        private set

    val isLoggedIn: Boolean get() = currentUsername != null

    fun initialize(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs?.getString(KEY_CURRENT_USER, "") ?: ""
        currentUsername = saved.takeIf { it.isNotBlank() && accountExists(it) }
        if (currentUsername == null && saved.isNotBlank()) {
            prefs?.edit()?.remove(KEY_CURRENT_USER)?.apply()
        }
    }

    sealed class Result {
        data class Success(val username: String) : Result()
        data class Failure(val message: String) : Result()
    }

    /** 注册并自动登录。校验：用户名 2-20 位、密码至少 6 位、用户名不重名（忽略大小写）。 */
    fun register(username: String, password: String): Result {
        val name = username.trim()
        validate(name, password)?.let { return Result.Failure(it) }
        if (accountExists(name)) return Result.Failure("用户名已被注册，请换一个或直接登录")
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(password, salt)
        val accounts = loadAccounts()
        accounts.put(JSONObject().apply {
            put("username", name)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            put("createdAt", System.currentTimeMillis())
        })
        saveAccounts(accounts)
        // 访客收藏合并到新账号，不丢数据
        LocalFavoritesManager.mergeGuestInto(name)
        setCurrentUser(name)
        return Result.Success(name)
    }

    fun login(username: String, password: String): Result {
        val name = username.trim()
        if (name.isEmpty() || password.isEmpty()) return Result.Failure("请输入用户名和密码")
        val account = findAccount(name) ?: return Result.Failure("账号不存在，请先注册")
        val salt = Base64.decode(account.getString("salt"), Base64.NO_WRAP)
        val expected = Base64.decode(account.getString("hash"), Base64.NO_WRAP)
        val actual = pbkdf2(password, salt)
        if (!MessageDigest.isEqual(expected, actual)) return Result.Failure("密码不正确")
        val canonical = account.getString("username")
        LocalFavoritesManager.mergeGuestInto(canonical)
        setCurrentUser(canonical)
        return Result.Success(canonical)
    }

    fun logout() {
        currentUsername = null
        prefs?.edit()?.remove(KEY_CURRENT_USER)?.apply()
    }

    private fun validate(name: String, password: String): String? = when {
        name.length < 2 -> "用户名至少 2 位"
        name.length > 20 -> "用户名最多 20 位"
        password.length < 6 -> "密码至少 6 位"
        password.length > 30 -> "密码最多 30 位"
        else -> null
    }

    private fun setCurrentUser(name: String) {
        currentUsername = name
        prefs?.edit()?.putString(KEY_CURRENT_USER, name)?.apply()
    }

    private fun accountExists(name: String): Boolean = findAccount(name) != null

    private fun findAccount(name: String): JSONObject? {
        val accounts = loadAccounts()
        for (i in 0 until accounts.length()) {
            val item = accounts.optJSONObject(i) ?: continue
            if (item.optString("username").equals(name, ignoreCase = true)) return item
        }
        return null
    }

    private fun loadAccounts(): JSONArray =
        try { JSONArray(prefs?.getString(KEY_ACCOUNTS, "[]") ?: "[]") }
        catch (e: Exception) { JSONArray() }

    private fun saveAccounts(accounts: JSONArray) {
        prefs?.edit()?.putString(KEY_ACCOUNTS, accounts.toString())?.apply()
    }

    private fun pbkdf2(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
}
