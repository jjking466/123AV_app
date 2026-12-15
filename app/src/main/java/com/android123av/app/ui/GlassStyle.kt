package com.android123av.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * iOS 26 Liquid Glass 液态玻璃风格封装（Compose 等效实现）。
 *
 * Android 无 backdrop blur 现成 API（minSdk 30），用半透明表面 +
 * 白色高光渐变描边 + 柔和阴影 + 大圆角模拟玻璃质感，
 * 衬在柔和渐变背景上呈现液态玻璃效果。设计语言与 iOS 版
 * GlassStyle.swift 呼应：粉色 accent、玻璃卡、玻璃胶囊。
 */
object GlassColors {
    val Accent = Color(0xFFE85A83)
    val AccentDeep = Color(0xFFD6336C)
}

/** 页面渐变背景：浅粉/米色（浅色）或深紫灰（深色），衬托玻璃层。 */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val brush = if (dark) {
        Brush.verticalGradient(
            listOf(Color(0xFF1B1620), Color(0xFF241A26), Color(0xFF17141C))
        )
    } else {
        Brush.verticalGradient(
            listOf(Color(0xFFFFF3F0), Color(0xFFFFE9EC), Color(0xFFF7F0EA))
        )
    }
    Box(modifier = modifier.fillMaxSize().background(brush)) { content() }
}

/** 玻璃表面修饰器：半透明填充 + 高光描边 + 柔和阴影。 */
@Composable
fun Modifier.glassSurface(
    shape: Shape = RoundedCornerShape(20.dp),
    tint: Color? = null,
    elevation: Dp = 6.dp
): Modifier {
    val dark = isSystemInDarkTheme()
    val base = when {
        tint != null -> tint.copy(alpha = if (dark) 0.32f else 0.22f)
        dark -> Color.White.copy(alpha = 0.10f)
        else -> Color.White.copy(alpha = 0.55f)
    }
    val highlight = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.45f else 0.85f),
            Color.White.copy(alpha = 0.12f),
            Color.White.copy(alpha = if (dark) 0.25f else 0.45f)
        )
    )
    return this
        .shadow(elevation, shape, ambientColor = GlassColors.Accent.copy(alpha = 0.18f),
            spotColor = GlassColors.Accent.copy(alpha = 0.18f))
        .clip(shape)
        .background(base, shape)
        .border(1.dp, highlight, shape)
}

/** 玻璃卡片修饰器（圆角 20）。 */
@Composable
fun Modifier.glassCard(cornerRadius: Dp = 20.dp, tint: Color? = null): Modifier =
    glassSurface(RoundedCornerShape(cornerRadius), tint)

/** 玻璃胶囊修饰器（chips / 分集按钮 / 角标）；selected 时 accent tint。 */
@Composable
fun Modifier.glassCapsule(selected: Boolean = false): Modifier =
    glassSurface(
        RoundedCornerShape(50),
        tint = if (selected) GlassColors.Accent else null,
        elevation = if (selected) 8.dp else 3.dp
    )

/** 玻璃圆形修饰器（图标按钮）。 */
@Composable
fun Modifier.glassCircle(tint: Color? = null): Modifier =
    glassSurface(CircleShape, tint, elevation = 4.dp)

/** 玻璃按钮：prominent 为 accent 实色玻璃，次要为半透明玻璃描边。 */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    enabled: Boolean = true
) {
    if (prominent) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.shadow(8.dp, RoundedCornerShape(50),
                ambientColor = GlassColors.Accent.copy(alpha = 0.35f),
                spotColor = GlassColors.Accent.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = GlassColors.Accent.copy(alpha = 0.92f),
                contentColor = Color.White
            )
        ) { Text(text) }
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.glassCapsule(),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = null
        ) { Text(text) }
    }
}
