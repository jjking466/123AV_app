package com.android123av.app.state

import com.android123av.app.network.SiteManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * 全站运行状态检测（v1.3.4 日志版）：逐站请求官网测试路径，
 * 记录状态码/耗时/最终域名/是否 CF 验证拦截，结果全部写入运行日志，
 * 导出日志即可回传定位每个站卡在哪（正常/验证拦截/HTTP 错误/连接失败/超时）。
 * 注意：CF 站直连 403 属预期（App 内走 WebView 过验证），不等于站坏。
 */
data class SiteStatusResult(
    val siteId: String,
    val name: String,
    val state: String,
    val httpCode: Int,
    val elapsedMs: Long,
    val detail: String
) {
    fun line(): String =
        "$name：$state" +
            (if (httpCode > 0) " HTTP $httpCode" else "") +
            " ${elapsedMs}ms" +
            (if (detail.isNotBlank()) "（$detail）" else "")
}

object SiteStatusChecker {

    suspend fun checkAll(
        onProgress: (done: Int, total: Int, latest: SiteStatusResult) -> Unit = { _, _, _ -> }
    ): List<SiteStatusResult> = withContext(Dispatchers.IO) {
        val sites = SiteManager.availableSites
        AppLog.info("SiteStatus", "全站状态检测开始 共 ${sites.size} 站")
        val semaphore = Semaphore(6)
        var done = 0
        val results = coroutineScope {
            sites.map { site ->
                async {
                    val r = semaphore.withPermit { checkOne(site.id, site.name, site.baseUrl + site.testPath) }
                    synchronized(this@SiteStatusChecker) {
                        done++
                        AppLog.info("SiteStatus", "[$done/${sites.size}] ${r.line()} id=${r.siteId}")
                        onProgress(done, sites.size, r)
                    }
                    r
                }
            }.awaitAll()
        }
        val ok = results.count { it.state == "正常" }
        val cf = results.count { it.state == "验证拦截" }
        val bad = results.size - ok - cf
        AppLog.info(
            "SiteStatus",
            "全站状态检测结束 正常=$ok 验证拦截(CF,走WebView)=$cf 异常=$bad 共${results.size}站"
        )
        results
    }

    private fun checkOne(id: String, name: String, url: String): SiteStatusResult {
        val started = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
                setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
            }
            val code = conn.responseCode
            val elapsed = System.currentTimeMillis() - started
            val finalHost = conn.url?.host.orEmpty()
            // 只读一小段判断 CF 验证页，不下载整页
            val head = runCatching {
                val stream = if (code in 200..399) conn.inputStream else conn.errorStream
                stream?.use { String(it.readNBytes(4096), Charsets.UTF_8) }.orEmpty()
            }.getOrDefault("")
            val challenge = code == 403 || code == 503 ||
                head.contains("Just a moment", ignoreCase = true) ||
                head.contains("challenge-platform", ignoreCase = true)
            when {
                challenge -> SiteStatusResult(
                    id, name, "验证拦截", code, elapsed,
                    "CF 验证，App 内走 WebView" +
                        if (finalHost.isNotBlank()) "，最终域名 $finalHost" else ""
                )
                code in 200..399 -> SiteStatusResult(
                    id, name, "正常", code, elapsed,
                    if (finalHost.isNotBlank() && !url.contains(finalHost)) "跳转 $finalHost" else ""
                )
                else -> SiteStatusResult(id, name, "HTTP 错误", code, elapsed, finalHost)
            }
        } catch (e: SocketTimeoutException) {
            SiteStatusResult(
                id, name, "超时", 0, System.currentTimeMillis() - started,
                e.message.orEmpty().take(80)
            )
        } catch (e: Exception) {
            SiteStatusResult(
                id, name, "连接失败", 0, System.currentTimeMillis() - started,
                "${e.javaClass.simpleName}: ${e.message.orEmpty().take(80)}"
            )
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
