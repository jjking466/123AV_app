package com.android123av.app.state

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

/** 背景模式：流动颜色 / 自定义图片 / 默认渐变。 */
enum class BackgroundMode { FLOW, IMAGE, SOLID }

/** 流动颜色预设配色（每组 3 个颜色，ARGB Long）。 */
data class FlowPreset(val id: String, val name: String, val colors: List<Long>)

data class BackgroundConfig(
    val mode: BackgroundMode = BackgroundMode.FLOW,
    val presetId: String = "sakura",
    val customColors: List<Long> = listOf(0xFFFF8FAB, 0xFFB388FF, 0xFF82B1FF),
    val imagePath: String? = null,
    /** 玻璃模糊强度 0-30dp。 */
    val blurDp: Float = 16f,
    /** 搜索页弹层玻璃不透明度 0.2-1.0（越大越不透明）。 */
    val searchOpacity: Float = 0.82f,
    /** 搜索页自定义背景图片路径；null 时跟随全局背景氛围。 */
    val searchImagePath: String? = null,
    /** 自定义背景图主色（ARGB Long），选图时提取并持久化；无图为 null。 */
    val imageDominantColor: Long? = null
) {
    /** 当前生效的流动颜色（自定义或预设）。 */
    fun flowColors(): List<Long> =
        if (presetId == BackgroundManager.CUSTOM_PRESET_ID) customColors
        else BackgroundManager.PRESETS.firstOrNull { it.id == presetId }?.colors
            ?: BackgroundManager.PRESETS.first().colors

    /**
     * 当前背景主色（ARGB Long）：按压高亮等强调色随背景走。
     * 自定义图片取图片主色；流动颜色取当前配色首色；默认渐变取品牌粉。
     */
    fun accentColor(): Long = when (mode) {
        BackgroundMode.IMAGE -> imageDominantColor ?: flowColors().first()
        BackgroundMode.FLOW -> flowColors().first()
        BackgroundMode.SOLID -> 0xFFE85A83
    }
}

/**
 * 自定义背景管理：模式、流动配色、自定义图片均持久化到 SharedPreferences，
 * 图片复制到应用私有目录（filesDir/background/custom_bg.jpg），重启保持。
 */
object BackgroundManager {
    const val CUSTOM_PRESET_ID = "custom"

    val PRESETS = listOf(
        FlowPreset("sakura", "粉樱", listOf(0xFFFF8FAB, 0xFFFFC2D4, 0xFFB388FF)),
        FlowPreset("violet", "紫梦", listOf(0xFF7C4DFF, 0xFFB388FF, 0xFFFF8A80)),
        FlowPreset("ocean", "海蓝", listOf(0xFF40C4FF, 0xFF18FFFF, 0xFF7C4DFF)),
        FlowPreset("peach", "蜜桃", listOf(0xFFFFAB91, 0xFFFFCC80, 0xFFFF8A80)),
        FlowPreset("mint", "薄荷", listOf(0xFF69F0AE, 0xFFB9F6CA, 0xFF40C4FF))
    )

    /** 自选颜色色板。 */
    val PALETTE = listOf(
        0xFFFF8FAB, 0xFFE85A83, 0xFFFF5252, 0xFFFFAB91, 0xFFFFCC80, 0xFFFFD740,
        0xFF69F0AE, 0xFF00BFA5, 0xFF40C4FF, 0xFF448AFF, 0xFF7C4DFF, 0xFFB388FF,
        0xFF8D6E63, 0xFF90A4AE
    )

    private const val PREFS = "background_prefs"
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null

    private val _config = MutableStateFlow(BackgroundConfig())
    val config: StateFlow<BackgroundConfig> = _config.asStateFlow()

    fun initialize(context: Context) {
        appContext = context.applicationContext
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val p = prefs ?: return
        val mode = runCatching {
            BackgroundMode.valueOf(p.getString("mode", BackgroundMode.FLOW.name)!!)
        }.getOrDefault(BackgroundMode.FLOW)
        val custom = p.getString("custom_colors", null)
            ?.split(",")?.mapNotNull { it.toLongOrNull() }
            ?.takeIf { it.size == 3 }
            ?: BackgroundConfig().customColors
        val imagePath = p.getString("image_path", null)
            ?.takeIf { File(it).exists() }
        val searchImagePath = p.getString("search_image_path", null)
            ?.takeIf { File(it).exists() }
        _config.value = BackgroundConfig(
            mode = if (mode == BackgroundMode.IMAGE && imagePath == null) BackgroundMode.FLOW else mode,
            presetId = p.getString("preset_id", "sakura") ?: "sakura",
            customColors = custom,
            imagePath = imagePath,
            blurDp = p.getFloat("blur_dp", 16f).coerceIn(0f, 30f),
            searchOpacity = p.getFloat("search_opacity", 0.82f).coerceIn(0.2f, 1f),
            searchImagePath = searchImagePath,
            imageDominantColor = p.getLong("image_dominant_color", 0L).takeIf { it != 0L }
        )
    }

    private fun persist() {
        val c = _config.value
        prefs?.edit()?.apply {
            putString("mode", c.mode.name)
            putString("preset_id", c.presetId)
            putString("custom_colors", c.customColors.joinToString(","))
            putString("image_path", c.imagePath)
            putFloat("blur_dp", c.blurDp)
            putFloat("search_opacity", c.searchOpacity)
            putString("search_image_path", c.searchImagePath)
            putLong("image_dominant_color", c.imageDominantColor ?: 0L)
            apply()
        }
    }

    fun setBlurDp(value: Float) {
        _config.value = _config.value.copy(blurDp = value.coerceIn(0f, 30f))
        persist()
    }

    /** 搜索页弹层不透明度 0.2-1.0。 */
    fun setSearchOpacity(value: Float) {
        _config.value = _config.value.copy(searchOpacity = value.coerceIn(0.2f, 1f))
        persist()
    }

    fun setMode(mode: BackgroundMode) {
        _config.value = _config.value.copy(mode = mode)
        persist()
    }

    fun setPreset(presetId: String) {
        _config.value = _config.value.copy(mode = BackgroundMode.FLOW, presetId = presetId)
        persist()
    }

    /** 设置自选流动颜色的第 index 个（0..2）。 */
    fun setCustomColor(index: Int, color: Long) {
        val colors = _config.value.customColors.toMutableList()
        if (index in colors.indices) colors[index] = color
        _config.value = _config.value.copy(
            mode = BackgroundMode.FLOW,
            presetId = CUSTOM_PRESET_ID,
            customColors = colors
        )
        persist()
    }

    /**
     * 把相册选中的图片复制到应用私有目录（缩放至最长边 1440 并转 JPEG），
     * 成功后切换为图片背景。应在 IO 线程调用。
     */
    fun setImageFromUri(uri: Uri): Boolean {
        val dest = saveImageFromUri(uri, "custom_bg.jpg") ?: return false
        _config.value = _config.value.copy(
            mode = BackgroundMode.IMAGE,
            imagePath = dest.absolutePath,
            imageDominantColor = extractDominantColor(dest)
        )
        persist()
        return true
    }

    /** 设置搜索页自定义背景图片（不影响全局背景模式）。应在 IO 线程调用。 */
    fun setSearchImageFromUri(uri: Uri): Boolean {
        val dest = saveImageFromUri(uri, "search_bg.jpg") ?: return false
        _config.value = _config.value.copy(searchImagePath = dest.absolutePath)
        persist()
        return true
    }

    /** 移除搜索页背景图片，回退跟随全局背景氛围的默认玻璃。 */
    fun clearSearchImage() {
        _config.value.searchImagePath?.let { runCatching { File(it).delete() } }
        _config.value = _config.value.copy(searchImagePath = null)
        persist()
    }

    private fun saveImageFromUri(uri: Uri, fileName: String): File? {
        val ctx = appContext ?: return null
        return try {
            val bitmap = ctx.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            } ?: return null
            val maxSide = 1440
            val scale = maxOf(bitmap.width, bitmap.height).let {
                if (it > maxSide) maxSide.toFloat() / it else 1f
            }
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else bitmap
            val dir = File(ctx.filesDir, "background").apply { mkdirs() }
            val dest = File(dir, fileName)
            FileOutputStream(dest).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            dest
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 提取图片主色：缩到 48x48 后按饱和度加权平均，避开大面积灰白/纯黑底，
     * 得到能代表壁纸氛围的颜色；亮度钳制到中段，保证高亮可见。
     */
    private fun extractDominantColor(file: File): Long? {
        return try {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val small = Bitmap.createScaledBitmap(bitmap, 48, 48, true)
            var rSum = 0.0; var gSum = 0.0; var bSum = 0.0; var wSum = 0.0
            for (y in 0 until 48) for (x in 0 until 48) {
                val px = small.getPixel(x, y)
                val r = android.graphics.Color.red(px)
                val g = android.graphics.Color.green(px)
                val b = android.graphics.Color.blue(px)
                val max = maxOf(r, g, b); val min = minOf(r, g, b)
                val sat = if (max == 0) 0f else (max - min).toFloat() / max
                val lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
                // 饱和且亮度适中的像素权重高；近白/近黑/灰像素权重低
                val w = (0.15 + sat * sat * 2.0) * (1.0 - kotlin.math.abs(lum - 0.5) * 1.2)
                if (w <= 0) continue
                rSum += r * w; gSum += g * w; bSum += b * w; wSum += w
            }
            if (small !== bitmap) small.recycle()
            bitmap.recycle()
            if (wSum == 0.0) return null
            var r = (rSum / wSum).toInt(); var g = (gSum / wSum).toInt(); var b = (bSum / wSum).toInt()
            // 亮度钳制：太亮压暗、太暗提亮，保证按压高亮有存在感
            val lum = 0.299 * r + 0.587 * g + 0.114 * b
            val factor = when {
                lum > 190 -> 190.0 / lum
                lum < 70 && lum > 0 -> 70.0 / lum
                else -> 1.0
            }
            r = (r * factor).toInt().coerceIn(0, 255)
            g = (g * factor).toInt().coerceIn(0, 255)
            b = (b * factor).toInt().coerceIn(0, 255)
            (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
        } catch (e: Exception) {
            null
        }
    }

    /** 移除自定义图片，回退流动颜色。 */
    fun clearImage() {
        _config.value.imagePath?.let { runCatching { File(it).delete() } }
        _config.value = _config.value.copy(
            mode = BackgroundMode.FLOW, imagePath = null, imageDominantColor = null
        )
        persist()
    }
}
