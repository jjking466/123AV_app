package com.android123av.app.state

import android.content.Context
import android.content.Intent
import android.os.Build
import android.webkit.WebView
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全局运行日志（安卓日志可导出版 v1.3.3）：
 * 内存保留尾部 + 持久化 filesDir/app-log.txt（2MB 轮转），
 * 设置页可查看/复制/导出分享。重点记录 MissAV WebView 加载全过程，
 * 便于真机回传定位 Cloudflare 验证卡在哪一步。
 * 不记录密码/Cookie 值/播放流 token。
 */
object AppLog {
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_LINES = 800
    private val lines = ArrayDeque<String>()
    private var logFile: File? = null
    private var appContext: Context? = null
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun initialize(context: Context) {
        if (logFile != null) return
        appContext = context.applicationContext
        logFile = File(context.filesDir, "app-log.txt")
        // 回读尾部，重启后仍能导出上次失败日志
        runCatching {
            logFile?.takeIf { it.exists() }?.readLines()?.takeLast(300)?.forEach { lines.addLast(it) }
        }
        val version = runCatching {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            "${pi.versionName} (${pi.longVersionCode})"
        }.getOrDefault("?")
        val webViewPkg = runCatching {
            WebView.getCurrentWebViewPackage()?.let { "${it.packageName} ${it.versionName}" }
        }.getOrNull() ?: "未知"
        info(
            "App",
            "启动 version=$version 设备=${Build.MANUFACTURER} ${Build.MODEL} " +
                "Android=${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) WebView=$webViewPkg"
        )
        // 未捕获异常写日志后再交给原处理器
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            error("Crash", "未捕获异常 thread=${thread.name}: ${e.stackTraceToString().take(4000)}")
            prev?.uncaughtException(thread, e)
        }
    }

    @Synchronized
    fun log(level: String, tag: String, message: String) {
        val line = "${fmt.format(Date())} [$level][$tag] $message"
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
        runCatching {
            val f = logFile ?: return
            if (f.exists() && f.length() > MAX_BYTES) {
                val tail = f.readText().takeLast(MAX_BYTES / 2)
                f.writeText(tail)
            }
            f.appendText(line + "\n")
        }
        android.util.Log.println(
            when (level) { "ERROR" -> android.util.Log.ERROR; "WARN" -> android.util.Log.WARN; else -> android.util.Log.INFO },
            "123AV-$tag", message
        )
    }

    fun debug(tag: String, message: String) = log("DEBUG", tag, message)
    fun info(tag: String, message: String) = log("INFO", tag, message)
    fun warn(tag: String, message: String) = log("WARN", tag, message)
    fun error(tag: String, message: String) = log("ERROR", tag, message)

    @Synchronized
    fun snapshot(onlyErrors: Boolean = false): String {
        val all = lines.toList()
        val picked = if (onlyErrors) all.filter { it.contains("[ERROR]") || it.contains("[WARN]") } else all
        return if (picked.isEmpty()) "（暂无日志）" else picked.joinToString("\n")
    }

    @Synchronized
    fun clear() {
        lines.clear()
        runCatching { logFile?.writeText("") }
        info("App", "日志已清空")
    }

    /** 导出为文件并调起系统分享（可发微信/文件/邮件回传）。 */
    fun exportShare(context: Context) {
        val ctx = appContext ?: context.applicationContext
        val dir = File(ctx.cacheDir, "logs").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val out = File(dir, "123AV-log-$stamp.txt")
        val header = buildString {
            appendLine("123AV 运行日志导出 $stamp")
            appendLine("设备=${Build.MANUFACTURER} ${Build.MODEL} Android=${Build.VERSION.RELEASE} SDK=${Build.VERSION.SDK_INT}")
            appendLine("----")
        }
        out.writeText(header + snapshot() + "\n")
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", out)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, out.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "导出运行日志"))
        info("App", "日志已导出分享 ${out.name} (${out.length()} bytes)")
    }
}
