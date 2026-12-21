package com.android123av.app.screens

import android.content.Context
import android.os.Build
import android.util.Base64
import com.android123av.app.models.Video
import com.android123av.app.network.getOkHttpClient
import com.android123av.app.state.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * JavDB 原生 API 登录（v1.3.5，用户要求改用原生 API，不再走网页登录）。
 *
 * 协议为 JavDB 官方 App 的 JSON API（设备登记 + X-JD v2 请求签名 +
 * 图形验证码登录），协议细节参照公开 MIT 项目 FlanChanXwO/javdb-cli
 * 的文档与实现说明（Copyright (c) 2026 FlanChanXwO, MIT License），
 * 本文件为 Kotlin 独立实现，未复制 AvPlay 的任何代码。
 * 2026-12-17 实测：设备登记与验证码获取均成功返回。
 *
 * 密码只在登录瞬间经 HTTPS 表单发给 JavDB 官方 API，不保存、不写日志；
 * 本地只保存登录 token 与设备凭据（应用私有 SharedPreferences）。
 */
object JavDbApi {
    private const val PREF = "javdb_api"
    private const val APP_KEY_ID = "zgderkluz0"
    private const val APP_KEY =
        "e1184d85e8e82e466ecc6d6932462eeae0ef6856f15288222234d107b1f812b6"
    private val HOSTS = listOf("https://jdforrepam.com", "https://javdb.com")

    data class Captcha(val key: String, val image: ByteArray)
    data class LoginResult(val name: String)

    class ApiException(val action: String, message: String) : Exception(message)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun hasToken(context: Context): Boolean =
        !prefs(context).getString("token", "").isNullOrBlank()

    fun clearToken(context: Context) {
        prefs(context).edit().remove("token").apply()
    }

    private fun deviceUuid(context: Context): String {
        val p = prefs(context)
        var uuid = p.getString("device_uuid", "").orEmpty()
        if (uuid.isBlank()) {
            uuid = UUID.randomUUID().toString()
            p.edit().putString("device_uuid", uuid).apply()
        }
        return uuid
    }

    private fun publicParams(context: Context): Map<String, String> = mapOf(
        "app_channel" to "official",
        "app_version" to "1.9.44",
        "app_version_number" to "10944",
        "platform" to "android",
        "system_version" to Build.VERSION.RELEASE.orEmpty().ifBlank { "13" },
        "device_model" to Build.MODEL.orEmpty().ifBlank { "Pixel 6" },
        "device_name" to Build.DEVICE.orEmpty().ifBlank { "Pixel" },
        "device_uuid" to deviceUuid(context)
    )

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun sign(
        id: String, secret: String, method: String, path: String,
        query: String, body: ByteArray, ts: Long, nonce: String
    ): String {
        val bodyHash = hex(MessageDigest.getInstance("SHA-256").digest(body))
        val message = listOf(
            "JD2", method, path, query, bodyHash, ts.toString(), nonce, id
        ).joinToString("\n")
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return hex(mac.doFinal(message.toByteArray(Charsets.UTF_8)))
    }

    /** Go url.Values.Encode 同款：按 key 排序、空格为 +。签名与实际发送共用同一串。 */
    private fun encodeParams(params: Map<String, String>): String =
        params.entries.sortedBy { it.key }.joinToString("&") { (k, v) ->
            URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
        }

    private data class RawResult(val data: JSONObject, val host: String)

    /**
     * 一次签名请求。deviceId 为空表示登记新设备（用应用标识签名）。
     * 返回信封 data；success 非真抛 ApiException(action, message)。
     */
    private fun requestOnce(
        context: Context, host: String, method: String, path: String,
        extra: Map<String, String>, deviceId: String, secret: String,
        withToken: Boolean
    ): JSONObject {
        val params = publicParams(context) + extra
        val encoded = encodeParams(params)
        val isPost = method == "POST"
        val body = if (isPost) encoded.toByteArray(Charsets.UTF_8) else ByteArray(0)
        val query = if (isPost) "" else encoded
        val ts = System.currentTimeMillis() / 1000
        val nonceBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val nonce = hex(nonceBytes)
        val signId = deviceId.ifBlank { APP_KEY_ID }
        val builder = Request.Builder()
            .url(if (isPost) host + path else "$host$path?$query")
            .header("x-jd-ts", ts.toString())
            .header("x-jd-nonce", nonce)
            .header("x-jd-sign", sign(signId, secret, method, path, query, body, ts, nonce))
            .header("accept-language", "zh-CN")
            .header("user-agent", "Dart/3.14 (dart:io)")
        if (deviceId.isBlank()) {
            builder.header("x-jd-key", APP_KEY_ID)
        } else {
            builder.header("x-jd-device", deviceId)
            if (withToken) {
                prefs(context).getString("token", "").orEmpty()
                    .takeIf { it.isNotBlank() }
                    ?.let { builder.header("authorization", "Bearer $it") }
            }
        }
        if (isPost) {
            // 实际发送字节必须与签名输入完全一致，用同一份编码串作 body
            builder.post(
                body.toRequestBody("application/x-www-form-urlencoded".toMediaType())
            )
        }
        getOkHttpClient().newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            val env = try {
                JSONObject(text)
            } catch (e: Exception) {
                throw ApiException("Http${resp.code}", "HTTP ${resp.code}")
            }
            val success = env.opt("success")?.let {
                it == true || it == 1 || it == "1" ||
                    (it is String && it.equals("true", ignoreCase = true))
            } ?: false
            if (!success) {
                throw ApiException(
                    env.optString("action").ifBlank { "Http${resp.code}" },
                    env.optString("message").ifBlank { "HTTP ${resp.code}" }
                )
            }
            return env.optJSONObject("data") ?: JSONObject()
        }
    }

    /** 设备凭据：本地有则复用，没有或过期则向任一线路登记。 */
    private fun deviceCredentials(context: Context): Pair<String, String> {
        val p = prefs(context)
        val id = p.getString("device_id", "").orEmpty()
        val secret = p.getString("device_secret", "").orEmpty()
        if (id.isNotBlank() && secret.isNotBlank()) return id to secret
        return registerDevice(context)
    }

    private fun registerDevice(context: Context): Pair<String, String> {
        var lastError: Exception? = null
        for (host in HOSTS) {
            try {
                val data = requestOnce(
                    context, host, "POST", "/api/v2/devices",
                    emptyMap(), "", APP_KEY, withToken = false
                )
                val id = data.optString("device_id")
                val secret = data.optString("device_secret")
                if (id.isBlank() || secret.isBlank()) {
                    throw ApiException("NoDevice", "设备登记返回不完整")
                }
                prefs(context).edit()
                    .putString("device_id", id)
                    .putString("device_secret", secret)
                    .putString("host", host)
                    .apply()
                AppLog.info("JavDB", "API 设备登记成功 host=$host")
                return id to secret
            } catch (e: Exception) {
                lastError = e
                AppLog.warn("JavDB", "API 设备登记失败 host=$host err=${e.message}")
            }
        }
        throw lastError ?: ApiException("NoDevice", "设备登记失败")
    }

    /** 业务请求：优先上次成功线路，失败换线路；DeviceExpired 重新登记一次。 */
    private fun request(
        context: Context, method: String, path: String,
        extra: Map<String, String> = emptyMap(), withToken: Boolean = true
    ): JSONObject {
        var (deviceId, secret) = deviceCredentials(context)
        val preferred = prefs(context).getString("host", "").orEmpty()
        val hosts = (listOf(preferred) + HOSTS).filter { it.isNotBlank() }.distinct()
        var lastError: Exception? = null
        var deviceRetried = false
        for (host in hosts) {
            try {
                val data = requestOnce(
                    context, host, method, path, extra, deviceId, secret, withToken
                )
                prefs(context).edit().putString("host", host).apply()
                return data
            } catch (e: ApiException) {
                if (e.action == "DeviceExpired" && !deviceRetried) {
                    deviceRetried = true
                    prefs(context).edit()
                        .remove("device_id").remove("device_secret").apply()
                    val fresh = registerDevice(context)
                    deviceId = fresh.first
                    secret = fresh.second
                    // 用新设备在同一线路重试一次
                    return requestOnce(
                        context, host, method, path, extra, deviceId, secret, withToken
                    )
                }
                lastError = e
                // 业务错误（如验证码错误）换线路也没用，直接抛出
                if (!e.action.startsWith("Http")) throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: ApiException("Network", "网络请求失败")
    }

    suspend fun fetchCaptcha(context: Context): Captcha = withContext(Dispatchers.IO) {
        val data = request(context, "POST", "/api/v1/auth/captcha", withToken = false)
        val key = data.optString("captcha_key")
        val imageB64 = data.optString("image")
        if (key.isBlank() || imageB64.isBlank()) {
            throw ApiException("NoCaptcha", "验证码获取失败，请重试")
        }
        AppLog.info("JavDB", "API 验证码获取成功 type=${data.optString("captcha_type")}")
        Captcha(key, Base64.decode(imageB64, Base64.DEFAULT))
    }

    suspend fun login(
        context: Context, username: String, password: String,
        captchaKey: String, captcha: String
    ): LoginResult = withContext(Dispatchers.IO) {
        AppLog.info("JavDB", "API 登录开始 user=$username")
        val data = request(
            context, "POST", "/api/v1/sessions",
            mapOf(
                "username" to username,
                "password" to password,
                "captcha_key" to captchaKey,
                "captcha" to captcha
            ),
            withToken = false
        )
        var token = data.optString("token")
        if (token.isBlank()) token = data.optJSONObject("user")?.optString("token").orEmpty()
        if (token.isBlank()) throw ApiException("NoToken", "登录响应没有 token")
        prefs(context).edit().putString("token", token).apply()
        val name = resolveName(context, data, token).ifBlank { username }
        JavDbAccountStore.save(context, name)
        AppLog.info("JavDB", "API 登录成功 name=$name")
        LoginResult(name)
    }

    private fun nameFromMap(obj: JSONObject?): String {
        if (obj == null) return ""
        for (key in listOf("username", "email", "name")) {
            val v = obj.optString(key)
            if (v.isNotBlank()) return v
        }
        return ""
    }

    private fun resolveName(context: Context, loginData: JSONObject, token: String): String {
        nameFromMap(loginData).takeIf { it.isNotBlank() }?.let { return it }
        nameFromMap(loginData.optJSONObject("user"))
            .takeIf { it.isNotBlank() }?.let { return it }
        // JWT payload 里的 username（不验签，只取显示名）
        runCatching {
            val payload = token.split(".").getOrNull(1) ?: return@runCatching
            val padded = payload.padEnd((payload.length + 3) / 4 * 4, '=')
            val json = JSONObject(
                String(Base64.decode(padded, Base64.URL_SAFE), Charsets.UTF_8)
            )
            nameFromMap(json).takeIf { it.isNotBlank() }?.let { return it }
            nameFromMap(json.optJSONObject("user"))
                .takeIf { it.isNotBlank() }?.let { return it }
        }
        runCatching {
            val users = request(context, "GET", "/api/v1/users")
            nameFromMap(users).takeIf { it.isNotBlank() }?.let { return it }
            nameFromMap(users.optJSONObject("user"))
                .takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    /** 登录检测：有 token 且 /api/v1/users 通过 = 已登录。返回账号名，未登录返回 null。 */
    suspend fun checkLogin(context: Context): String? = withContext(Dispatchers.IO) {
        if (!hasToken(context)) return@withContext null
        try {
            val users = request(context, "GET", "/api/v1/users")
            val name = nameFromMap(users)
                .ifBlank { nameFromMap(users.optJSONObject("user")) }
                .ifBlank { JavDbAccountStore.name(context) }
            if (name.isNotBlank()) JavDbAccountStore.save(context, name)
            AppLog.info("JavDB", "API 登录检测 已登录 name=$name")
            name.ifBlank { "JavDB 用户" }
        } catch (e: ApiException) {
            AppLog.warn("JavDB", "API 登录检测未通过 action=${e.action} msg=${e.message}")
            if (e.action in setOf(
                    "JWTVerificationError", "Unauthorized", "LoginRequired",
                    "TokenInvalid", "TokenExpired"
                )
            ) {
                clearToken(context)
                null
            } else {
                throw e
            }
        }
    }

    /** 解析单个影片对象（兼容嵌套 movie 对象与多种封面字段名）。 */
    private fun parseMovie(raw: org.json.JSONObject): Video? {
        val m = raw.optJSONObject("movie") ?: raw
        val code = m.optString("number").ifBlank { m.optString("code") }
            .ifBlank { raw.optString("number") }.ifBlank { m.optString("id") }
        if (code.isBlank()) return null
        val rawDuration = m.optString("duration").trim()
        val minutes = rawDuration.toIntOrNull()
        val duration = when {
            minutes == null -> rawDuration
            minutes <= 0 -> ""
            minutes >= 60 -> "%d:%02d:00".format(minutes / 60, minutes % 60)
            else -> "%d:00".format(minutes)
        }
        val cover = listOf(
            "cover_url", "cover", "cover_image_url", "small_cover_url",
            "thumb_url", "thumbnail_url", "image_url", "poster_url",
            "thumb", "image", "poster", "cover_image", "thumbnail"
        ).firstNotNullOfOrNull { key ->
            m.optString(key).takeIf { it.isNotBlank() }
                ?: raw.optString(key).takeIf { it.isNotBlank() }
        }?.let { url ->
            when {
                url.startsWith("//") -> "https:$url"
                url.startsWith("/") -> "https://javdb.com$url"
                else -> url
            }
        }
        return Video(
            id = "javdb_com:$code",
            title = m.optString("title").ifBlank { code },
            duration = duration,
            thumbnailUrl = cover
        )
    }

    private fun moviesOf(data: org.json.JSONObject): org.json.JSONArray =
        data.optJSONArray("movies") ?: data.optJSONArray("list_movies")
            ?: data.optJSONArray("items") ?: data.optJSONObject("list")
                ?.optJSONArray("movies") ?: org.json.JSONArray()

    /**
     * 同步官方清单：想看 + 看过（review_movies）+ 用户清单（/api/v1/lists，
     * 如 Love爱），按清单名分组返回，清单页每组一个文件夹。
     */
    suspend fun syncFavorites(context: Context): List<Pair<String, List<Video>>> =
        withContext(Dispatchers.IO) {
            val groups = mutableListOf<Pair<String, List<Video>>>()
            for ((status, label) in listOf("want_watch" to "想看", "watched" to "看过")) {
                val out = mutableListOf<Video>(); val seen = mutableSetOf<String>()
                var page = 1
                while (page <= 50) {
                    val data = request(context, "GET", "/api/v2/users/review_movies",
                        mapOf("status" to status, "page" to page.toString()))
                    val movies = moviesOf(data)
                    if (movies.length() == 0) break
                    for (i in 0 until movies.length()) {
                        val v = movies.optJSONObject(i)?.let { parseMovie(it) } ?: continue
                        if (seen.add(v.id)) out.add(v)
                    }
                    page++
                }
                if (out.isNotEmpty()) groups.add(label to out)
            }
            // 用户清单
            try {
                var page = 1
                while (page <= 20) {
                    val data = request(context, "GET", "/api/v1/lists",
                        mapOf("page" to page.toString(), "limit" to "50",
                            "sort_by" to "creation_time"))
                    val lists = data.optJSONArray("lists") ?: data.optJSONArray("items")
                        ?: org.json.JSONArray()
                    if (lists.length() == 0) break
                    for (i in 0 until lists.length()) {
                        val l = lists.optJSONObject(i) ?: continue
                        val listId = l.optString("id")
                        if (listId.isBlank()) continue
                        val name = l.optString("name").ifBlank { "JavDB 清单" }
                        val out = mutableListOf<Video>(); val seen = mutableSetOf<String>()
                        var lp = 1
                        while (lp <= 50) {
                            val detail = request(context, "GET", "/api/v1/lists/$listId",
                                mapOf("page" to lp.toString(), "limit" to "50"))
                            val movies = moviesOf(detail)
                            if (movies.length() == 0) break
                            var addedPage = 0
                            for (j in 0 until movies.length()) {
                                val v = movies.optJSONObject(j)?.let { parseMovie(it) } ?: continue
                                if (seen.add(v.id)) { out.add(v); addedPage++ }
                            }
                            if (addedPage == 0) break
                            lp++
                        }
                        AppLog.info("JavDB", "清单同步 $name ${out.size} 条")
                        if (out.isNotEmpty()) groups.add(name to out)
                    }
                    page++
                }
            } catch (e: Exception) {
                AppLog.warn("JavDB", "用户清单同步失败 err=${e.message}")
            }
            AppLog.info("JavDB", "API 同步清单 " +
                groups.joinToString { "${it.first}=${it.second.size}" })
            groups
        }

    fun logout(context: Context) {
        clearToken(context)
        JavDbAccountStore.clear(context)
        AppLog.info("JavDB", "API 已退出登录")
    }
}
