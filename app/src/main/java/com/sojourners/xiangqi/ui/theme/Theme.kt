package com.sojourners.xiangqi.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

// 统一 Card 样式
val AppCardShape = RoundedCornerShape(12.dp)
val AppCardElevation = 1.dp

// 象棋固定色（不受主题影响）
val ChessRed = Color(0xFFC0392B)
val ChessBlack = Color(0xFF2C2416)

// ─── 预设主题配色 ───

/** 主题风格枚举 */
object AppThemeStyle {
    const val CLASSIC = 0       // 经典木纹
    const val MODERN = 1        // 现代简约
    const val DARK_PRO = 2      // 暗夜专业
    const val FRESH = 3         // 清新绿意
    const val MIDNIGHT = 4      // 深夜护眼（纯黑）
    const val SUNNY_DAY = 5     // 晨光明亮（高亮）
    const val WARM_LIGHT = 6    // 暖阳舒适（温暖）
    const val NIGHT_READ = 7    // 夜间阅读（深灰）
    const val HIGH_CONTRAST = 8 // 高对比度（黑白）
    const val AMBER_EYE = 9     // 琥珀护眼（减少蓝光）
    const val CUSTOM = 10       // 自定义
}

/** 经典木纹主题 - 温暖棕色调 */
object ClassicTheme {
    val primary = Color(0xFF9B7653)
    val onPrimary = Color.White
    val primaryContainer = Color(0xFFF5EDE3)
    val onPrimaryContainer = Color(0xFF5C3D2E)
    val secondary = Color(0xFFC0392B)
    val onSecondary = Color.White
    val secondaryContainer = Color(0xFFFCE8E6)
    val onSecondaryContainer = Color(0xFF7F1D1D)
    val tertiary = Color(0xFFD4A853)
    val onTertiary = Color.White
    val tertiaryContainer = Color(0xFFFCF3E0)
    val onTertiaryContainer = Color(0xFF6B4F1A)
    val backgroundLight = Color(0xFFF8F4EF)
    val backgroundDark = Color(0xFF1B1814)
    val surfaceLight = Color(0xFFFFFDF8)
    val surfaceDark = Color(0xFF25221D)
    val surfaceVariantLight = Color(0xFFF5EDE3)
    val surfaceVariantDark = Color(0xFF3F3830)
    val onSurfaceVariantLight = Color(0xFF6B5E51)
    val onSurfaceVariantDark = Color(0xFFD0C8BC)
    val outlineLight = Color(0xFFD8CFC4)
    val outlineDark = Color(0xFF8B8070)
}

/** 现代简约主题 - 冷灰蓝色调 */
object ModernTheme {
    val primary = Color(0xFF5C6BC0)
    val onPrimary = Color.White
    val primaryContainer = Color(0xFFE8EAF6)
    val onPrimaryContainer = Color(0xFF1A237E)
    val secondary = Color(0xFF26A69A)
    val onSecondary = Color.White
    val secondaryContainer = Color(0xFFE0F2F1)
    val onSecondaryContainer = Color(0xFF00695C)
    val tertiary = Color(0xFF7E57C2)
    val onTertiary = Color.White
    val tertiaryContainer = Color(0xFFF3E5F5)
    val onTertiaryContainer = Color(0xFF4A148C)
    val backgroundLight = Color(0xFFF2F4F8)
    val backgroundDark = Color(0xFF121212)
    val surfaceLight = Color(0xFFF8FAFC)
    val surfaceDark = Color(0xFF1E1E1E)
    val surfaceVariantLight = Color(0xFFECEFF1)
    val surfaceVariantDark = Color(0xFF2C2C2C)
    val onSurfaceVariantLight = Color(0xFF607D8B)
    val onSurfaceVariantDark = Color(0xFFB0BEC5)
    val outlineLight = Color(0xFFCFD8DC)
    val outlineDark = Color(0xFF757575)
}

/** 暗夜专业主题 - 深色专业感 */
object DarkProTheme {
    val primary = Color(0xFFBB86FC)
    val onPrimary = Color(0xFF3700B3)
    val primaryContainer = Color(0xFF3700B3)
    val onPrimaryContainer = Color(0xFFE1BEE7)
    val secondary = Color(0xFF03DAC6)
    val onSecondary = Color(0xFF003731)
    val secondaryContainer = Color(0xFF003731)
    val onSecondaryContainer = Color(0xFFCEF7F0)
    val tertiary = Color(0xFFCFD8DC)
    val onTertiary = Color(0xFF1C1B1F)
    val tertiaryContainer = Color(0xFF3E3E3E)
    val onTertiaryContainer = Color(0xFFF2F2F2)
    val backgroundLight = Color(0xFFF6F6F6)
    val backgroundDark = Color(0xFF0A0A0A)
    val surfaceLight = Color(0xFFFFFFFF)
    val surfaceDark = Color(0xFF141414)
    val surfaceVariantLight = Color(0xFFE6E6E6)
    val surfaceVariantDark = Color(0xFF1F1F1F)
    val onSurfaceVariantLight = Color(0xFF666666)
    val onSurfaceVariantDark = Color(0xFFAAAAAA)
    val outlineLight = Color(0xFFCCCCCC)
    val outlineDark = Color(0xFF444444)
}

/** 清新绿意主题 - 自然绿色调 */
object FreshTheme {
    val primary = Color(0xFF4CAF50)
    val onPrimary = Color.White
    val primaryContainer = Color(0xFFE8F5E9)
    val onPrimaryContainer = Color(0xFF1B5E20)
    val secondary = Color(0xFF8BC34A)
    val onSecondary = Color(0xFF1B5E20)
    val secondaryContainer = Color(0xFFF1F8E9)
    val onSecondaryContainer = Color(0xFF33691E)
    val tertiary = Color(0xFFCDDC39)
    val onTertiary = Color(0xFF33691E)
    val tertiaryContainer = Color(0xFFF9FBE7)
    val onTertiaryContainer = Color(0xFF558B2F)
    val backgroundLight = Color(0xFFF5F8F5)
    val backgroundDark = Color(0xFF0D1F12)
    val surfaceLight = Color(0xFFFAFCF8)
    val surfaceDark = Color(0xFF1A2E1E)
    val surfaceVariantLight = Color(0xFFE8F0E9)
    val surfaceVariantDark = Color(0xFF2A3E2E)
    val onSurfaceVariantLight = Color(0xFF4E6E50)
    val onSurfaceVariantDark = Color(0xFFB8D8BA)
    val outlineLight = Color(0xFFC8DCC9)
    val outlineDark = Color(0xFF5E7E60)
}

/** 深夜护眼主题 - 纯黑背景，适合夜间使用 */
object MidnightTheme {
    val primary = Color(0xFF6B8E23)
    val onPrimary = Color(0xFF1A1A1A)
    val primaryContainer = Color(0xFF2D4A1A)
    val onPrimaryContainer = Color(0xFFB8D4A0)
    val secondary = Color(0xFF7B68EE)
    val onSecondary = Color(0xFF1A1A1A)
    val secondaryContainer = Color(0xFF2A2055)
    val onSecondaryContainer = Color(0xFFD0C0F0)
    val tertiary = Color(0xFFCD853F)
    val onTertiary = Color(0xFF1A1A1A)
    val tertiaryContainer = Color(0xFF3A2810)
    val onTertiaryContainer = Color(0xFFE8D0A0)
    val backgroundLight = Color(0xFFFFFFFF)
    val backgroundDark = Color(0xFF000000)
    val surfaceLight = Color(0xFFF8F8F8)
    val surfaceDark = Color(0xFF0A0A0A)
    val surfaceVariantLight = Color(0xFFE8E8E8)
    val surfaceVariantDark = Color(0xFF1A1A1A)
    val onSurfaceVariantLight = Color(0xFF555555)
    val onSurfaceVariantDark = Color(0xFF888888)
    val outlineLight = Color(0xFFCCCCCC)
    val outlineDark = Color(0xFF333333)
}

/** 晨光明亮主题 - 高亮度浅色，适合白天户外 */
object SunnyDayTheme {
    val primary = Color(0xFF1976D2)
    val onPrimary = Color.White
    val primaryContainer = Color(0xFFBBDEFB)
    val onPrimaryContainer = Color(0xFF0D47A1)
    val secondary = Color(0xFFFF5722)
    val onSecondary = Color.White
    val secondaryContainer = Color(0xFFFFCCBC)
    val onSecondaryContainer = Color(0xFFBF360C)
    val tertiary = Color(0xFFFFEB3B)
    val onTertiary = Color(0xFF3E2723)
    val tertiaryContainer = Color(0xFFFFF9C4)
    val onTertiaryContainer = Color(0xFFF57F17)
    val backgroundLight = Color(0xFFFFFFFF)
    val backgroundDark = Color(0xFF1A1A1A)
    val surfaceLight = Color(0xFFFFFFFF)
    val surfaceDark = Color(0xFF2A2A2A)
    val surfaceVariantLight = Color(0xFFFFF8E1)
    val surfaceVariantDark = Color(0xFF3A3A3A)
    val onSurfaceVariantLight = Color(0xFF424242)
    val onSurfaceVariantDark = Color(0xFFCCCCCC)
    val outlineLight = Color(0xFFBDBDBD)
    val outlineDark = Color(0xFF555555)
}

/** 暖阳舒适主题 - 温暖浅色，适合室内白天 */
object WarmLightTheme {
    val primary = Color(0xFFD4A373)
    val onPrimary = Color(0xFF3E2723)
    val primaryContainer = Color(0xFFFFE4C4)
    val onPrimaryContainer = Color(0xFF5D4037)
    val secondary = Color(0xFFE07A5F)
    val onSecondary = Color.White
    val secondaryContainer = Color(0xFFFFE0D0)
    val onSecondaryContainer = Color(0xFFBF360C)
    val tertiary = Color(0xFF81B29A)
    val onTertiary = Color(0xFF1B5E20)
    val tertiaryContainer = Color(0xFFE8F5E9)
    val onTertiaryContainer = Color(0xFF2E7D32)
    val backgroundLight = Color(0xFFFFFBF5)
    val backgroundDark = Color(0xFF2D2520)
    val surfaceLight = Color(0xFFFFFAF0)
    val surfaceDark = Color(0xFF3A3228)
    val surfaceVariantLight = Color(0xFFF5E6D3)
    val surfaceVariantDark = Color(0xFF4A4035)
    val onSurfaceVariantLight = Color(0xFF5D4E37)
    val onSurfaceVariantDark = Color(0xFFD0C0B0)
    val outlineLight = Color(0xFFD4C4B0)
    val outlineDark = Color(0xFF7A6A5A)
}

/** 夜间阅读主题 - 深灰背景，适合长时间阅读 */
object NightReadTheme {
    val primary = Color(0xFF90A4AE)
    val onPrimary = Color(0xFF263238)
    val primaryContainer = Color(0xFF455A64)
    val onPrimaryContainer = Color(0xFFCFD8DC)
    val secondary = Color(0xFF78909C)
    val onSecondary = Color(0xFF263238)
    val secondaryContainer = Color(0xFF37474F)
    val onSecondaryContainer = Color(0xFFB0BEC5)
    val tertiary = Color(0xFFBCAAA4)
    val onTertiary = Color(0xFF3E2723)
    val tertiaryContainer = Color(0xFF4E342E)
    val onTertiaryContainer = Color(0xFFD7CCC8)
    val backgroundLight = Color(0xFFF5F5F5)
    val backgroundDark = Color(0xFF1E1E1E)
    val surfaceLight = Color(0xFFFAFAFA)
    val surfaceDark = Color(0xFF282828)
    val surfaceVariantLight = Color(0xFFE0E0E0)
    val surfaceVariantDark = Color(0xFF383838)
    val onSurfaceVariantLight = Color(0xFF757575)
    val onSurfaceVariantDark = Color(0xFFAAAAAA)
    val outlineLight = Color(0xFFBDBDBD)
    val outlineDark = Color(0xFF555555)
}

/** 高对比度主题 - 黑白分明，适合视力不佳 */
object HighContrastTheme {
    val primary = Color(0xFF000000)
    val onPrimary = Color.White
    val primaryContainer = Color(0xFFFFFFFF)
    val onPrimaryContainer = Color.Black
    val secondary = Color(0xFFD32F2F)
    val onSecondary = Color.White
    val secondaryContainer = Color(0xFFFFCDD2)
    val onSecondaryContainer = Color(0xFFB71C1C)
    val tertiary = Color(0xFF388E3C)
    val onTertiary = Color.White
    val tertiaryContainer = Color(0xFFC8E6C9)
    val onTertiaryContainer = Color(0xFF1B5E20)
    val backgroundLight = Color(0xFFFFFFFF)
    val backgroundDark = Color(0xFF000000)
    val surfaceLight = Color(0xFFFFFFFF)
    val surfaceDark = Color(0xFF000000)
    val surfaceVariantLight = Color(0xFFF5F5F5)
    val surfaceVariantDark = Color(0xFF1A1A1A)
    val onSurfaceVariantLight = Color(0xFF000000)
    val onSurfaceVariantDark = Color(0xFFFFFFFF)
    val outlineLight = Color(0xFF000000)
    val outlineDark = Color(0xFFFFFFFF)
}

/** 琥珀护眼主题 - 黄色调减少蓝光 */
object AmberEyeTheme {
    val primary = Color(0xFFB8860B)
    val onPrimary = Color.White
    val primaryContainer = Color(0xFFF0E68C)
    val onPrimaryContainer = Color(0xFF5D4037)
    val secondary = Color(0xFFCD853F)
    val onSecondary = Color.White
    val secondaryContainer = Color(0xFFDEB887)
    val onSecondaryContainer = Color(0xFF5D4037)
    val tertiary = Color(0xFFDAA520)
    val onTertiary = Color(0xFF3E2723)
    val tertiaryContainer = Color(0xFFFFE4B5)
    val onTertiaryContainer = Color(0xFF6D4C41)
    val backgroundLight = Color(0xFFFFF8DC)
    val backgroundDark = Color(0xFF2D2818)
    val surfaceLight = Color(0xFFFFFACD)
    val surfaceDark = Color(0xFF3A3018)
    val surfaceVariantLight = Color(0xFFF5DEB3)
    val surfaceVariantDark = Color(0xFF4A3A20)
    val onSurfaceVariantLight = Color(0xFF5D4037)
    val onSurfaceVariantDark = Color(0xFFD0B890)
    val outlineLight = Color(0xFFD4A574)
    val outlineDark = Color(0xFF8A7050)
}

/** 自定义主题数据类 */
data class CustomThemeColors(
    val primary: Color,
    val onPrimary: Color = Color.White,
    val primaryContainer: Color,
    val onPrimaryContainer: Color
)

/** 根据自定义主色调生成主题配色 */
fun generateCustomTheme(primaryColor: Color): CustomThemeColors {
    return CustomThemeColors(
        primary = primaryColor,
        primaryContainer = lightenColor(primaryColor, 0.85f),
        onPrimaryContainer = darkenColor(primaryColor, 0.4f)
    )
}

/** 颜色加亮 */
private fun lightenColor(color: Color, factor: Float): Color {
    return Color(
        red = (color.red + (1f - color.red) * factor).coerceIn(0f, 1f),
        green = (color.green + (1f - color.green) * factor).coerceIn(0f, 1f),
        blue = (color.blue + (1f - color.blue) * factor).coerceIn(0f, 1f),
        alpha = color.alpha
    )
}

/** 颜色加深 */
private fun darkenColor(color: Color, factor: Float): Color {
    return Color(
        red = color.red * (1f - factor).coerceIn(0f, 1f),
        green = color.green * (1f - factor).coerceIn(0f, 1f),
        blue = color.blue * (1f - factor).coerceIn(0f, 1f),
        alpha = color.alpha
    )
}

/** 根据主题风格生成 ColorScheme */
fun getColorScheme(themeStyle: Int, customPrimary: Color, darkTheme: Boolean): ColorScheme {
    val baseErrorLight = Color(0xFFBA1A1A)
    val baseErrorDark = Color(0xFFFFB4AB)
    val baseErrorContainerLight = Color(0xFFFFDAD6)
    val baseErrorContainerDark = Color(0xFF93000A)

    return when (themeStyle) {
        AppThemeStyle.CLASSIC -> {
            val t = ClassicTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.MODERN -> {
            val t = ModernTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.DARK_PRO -> {
            val t = DarkProTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.FRESH -> {
            val t = FreshTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.MIDNIGHT -> {
            val t = MidnightTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.SUNNY_DAY -> {
            val t = SunnyDayTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.WARM_LIGHT -> {
            val t = WarmLightTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.NIGHT_READ -> {
            val t = NightReadTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.HIGH_CONTRAST -> {
            val t = HighContrastTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.AMBER_EYE -> {
            val t = AmberEyeTheme
            if (darkTheme) darkColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundDark, onBackground = t.onSurfaceVariantDark,
                surface = t.surfaceDark, onSurface = t.onSurfaceVariantDark,
                surfaceVariant = t.surfaceVariantDark, onSurfaceVariant = t.onSurfaceVariantDark,
                outline = t.outlineDark, outlineVariant = t.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = t.primary, onPrimary = t.onPrimary,
                primaryContainer = t.primaryContainer, onPrimaryContainer = t.onPrimaryContainer,
                secondary = t.secondary, onSecondary = t.onSecondary,
                secondaryContainer = t.secondaryContainer, onSecondaryContainer = t.onSecondaryContainer,
                tertiary = t.tertiary, onTertiary = t.onTertiary,
                tertiaryContainer = t.tertiaryContainer, onTertiaryContainer = t.onTertiaryContainer,
                background = t.backgroundLight, onBackground = t.onSurfaceVariantLight,
                surface = t.surfaceLight, onSurface = t.onSurfaceVariantLight,
                surfaceVariant = t.surfaceVariantLight, onSurfaceVariant = t.onSurfaceVariantLight,
                outline = t.outlineLight, outlineVariant = t.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        AppThemeStyle.CUSTOM -> {
            val custom = generateCustomTheme(customPrimary)
            if (darkTheme) darkColorScheme(
                primary = custom.primary, onPrimary = custom.onPrimary,
                primaryContainer = custom.primaryContainer, onPrimaryContainer = custom.onPrimaryContainer,
                secondary = ClassicTheme.secondary, onSecondary = ClassicTheme.onSecondary,
                secondaryContainer = ClassicTheme.secondaryContainer, onSecondaryContainer = ClassicTheme.onSecondaryContainer,
                tertiary = ClassicTheme.tertiary, onTertiary = ClassicTheme.onTertiary,
                tertiaryContainer = ClassicTheme.tertiaryContainer, onTertiaryContainer = ClassicTheme.onTertiaryContainer,
                background = ClassicTheme.backgroundDark, onBackground = ClassicTheme.onSurfaceVariantDark,
                surface = ClassicTheme.surfaceDark, onSurface = ClassicTheme.onSurfaceVariantDark,
                surfaceVariant = ClassicTheme.surfaceVariantDark, onSurfaceVariant = ClassicTheme.onSurfaceVariantDark,
                outline = ClassicTheme.outlineDark, outlineVariant = ClassicTheme.surfaceVariantDark,
                error = baseErrorDark, errorContainer = baseErrorContainerDark,
                onErrorContainer = Color(0xFFFFDAD6)
            ) else lightColorScheme(
                primary = custom.primary, onPrimary = custom.onPrimary,
                primaryContainer = custom.primaryContainer, onPrimaryContainer = custom.onPrimaryContainer,
                secondary = ClassicTheme.secondary, onSecondary = ClassicTheme.onSecondary,
                secondaryContainer = ClassicTheme.secondaryContainer, onSecondaryContainer = ClassicTheme.onSecondaryContainer,
                tertiary = ClassicTheme.tertiary, onTertiary = ClassicTheme.onTertiary,
                tertiaryContainer = ClassicTheme.tertiaryContainer, onTertiaryContainer = ClassicTheme.onTertiaryContainer,
                background = ClassicTheme.backgroundLight, onBackground = ClassicTheme.onSurfaceVariantLight,
                surface = ClassicTheme.surfaceLight, onSurface = ClassicTheme.onSurfaceVariantLight,
                surfaceVariant = ClassicTheme.surfaceVariantLight, onSurfaceVariant = ClassicTheme.onSurfaceVariantLight,
                outline = ClassicTheme.outlineLight, outlineVariant = ClassicTheme.surfaceVariantLight,
                error = baseErrorLight, errorContainer = baseErrorContainerLight,
                onErrorContainer = Color(0xFF410002)
            )
        }
        else -> getColorScheme(AppThemeStyle.CLASSIC, customPrimary, darkTheme)
    }
}

// 保留原有配色作为默认值（兼容旧代码）
val ChessBrown = ClassicTheme.primary
val ChessLightWood = Color(0xFFC4A882)
val ChessDarkWood = ClassicTheme.onPrimaryContainer
val ChessBoardBg = Color(0xFFEACC99)
val ChessAccent = ClassicTheme.tertiary

@Composable
fun XiangqiTheme(
    themeStyle: Int = 0,
    customPrimaryColor: Color = Color(0xFF9B7653),
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = getColorScheme(themeStyle, customPrimaryColor, darkTheme)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        content = content
    )
}