package com.sojourners.xiangqi.ui.theme

/**
 * UI方案配置
 * @param id 方案ID（内置1-6，用户从100开始）
 * @param name 方案名称
 * @param isBuiltin 是否内置方案
 * @param appThemeStyle 主题风格（0=经典木纹，1=现代简约，2=暗夜专业，3=清新绿意，4=自定义）
 * @param customPrimaryColor 自定义主色调（仅当appThemeStyle=4时使用）
 * @param boardThemeId 棋盘主题ID
 * @param pieceThemeId 棋子主题ID
 * @param pieceScale 棋子缩放比例
 * @param pieceOffsetX 棋子X偏移（归一化值，相对于棋子尺寸）
 * @param pieceOffsetY 棋子Y偏移（归一化值，相对于棋子尺寸）
 * @param boardScale 棋盘缩放比例
 * @param boardOpacity 棋盘透明度
 * @param boardCornerRadius 棋盘圆角
 * @param backgroundId 背景图ID
 * @param backgroundOpacity 背景透明度
 * @param topBarOpacity 顶栏透明度
 * @param bottomBarOpacity 底栏透明度
 * @param infoPanelOpacity 面板透明度
 * @param panelFontColor 面板字体颜色
 */
data class UiScheme(
    val id: Int,
    val name: String,
    val isBuiltin: Boolean,
    val appThemeStyle: Int = 0,
    val customPrimaryColor: String = "#9B7653",
    val boardThemeId: Int = 1,
    val pieceThemeId: Int = 1,
    val pieceScale: Float = 0.9f,
    val pieceOffsetX: Float = 0f,  // 棋子X偏移（归一化值）
    val pieceOffsetY: Float = 0f,  // 棋子Y偏移（归一化值）
    val boardScale: Float = 1.0f,
    val boardOpacity: Float = 1.0f,
    val pieceOpacity: Float = 1.0f,
    val boardCornerRadius: Int = 16,
    val backgroundId: Int = 14,
    val backgroundOpacity: Float = 0.7f,
    val topBarOpacity: Float = 0f,
    val bottomBarOpacity: Float = 0f,
    val infoPanelOpacity: Float = 0f,
    val panelFontColor: Long = 0xFF000000L  // 面板字体颜色（默认黑色）
)

/**
 * 内置UI方案定义
 */
object BuiltInUiSchemes {
    val SCHEMES = listOf(
        // 1. 默认方案
        UiScheme(
            id = 1,
            name = "默认",
            isBuiltin = true,
            appThemeStyle = 0,           // 经典木纹
            boardThemeId = 1,            // 经典木纹棋盘
            pieceThemeId = 1,            // 经典木纹棋子
            pieceScale = 0.95f,          // 95%
            boardCornerRadius = 8,       // 圆角8
            backgroundId = 13,           // 青竹幽影
            backgroundOpacity = 0.7f,    // 70%
            topBarOpacity = 0f,          // 0%
            bottomBarOpacity = 0f,       // 0%
            infoPanelOpacity = 0f        // 0%
        ),
        // 2. 护眼方案
        UiScheme(
            id = 2,
            name = "护眼",
            isBuiltin = true,
            appThemeStyle = 7,           // 夜间阅读
            boardThemeId = 6,            // 自绘线条棋盘
            pieceThemeId = 6,            // 大理石子棋子
            pieceScale = 0.95f,          // 95%
            backgroundId = 6,            // 素布茶闲
            backgroundOpacity = 0.72f,   // 72%
            topBarOpacity = 0f,          // 0%
            bottomBarOpacity = 0f,       // 0%
            infoPanelOpacity = 0.21f     // 21%
        ),
        // 6. 一二方案
        UiScheme(
            id = 6,
            name = "一二",
            isBuiltin = true,
            appThemeStyle = 7,
            customPrimaryColor = "#9B7653",
            boardThemeId = 6,            // 自绘线条棋盘
            pieceThemeId = 10,           // 内置棋子 ID=10（一二极简）
            pieceScale = 0.95f,
            pieceOffsetX = 0f,
            pieceOffsetY = 0f,
            boardScale = 1.0f,
            boardOpacity = 1.0f,
            boardCornerRadius = 16,
            backgroundId = 15,           // 内置背景 ID=15（云江远岫）
            backgroundOpacity = 0.9309262f,
            topBarOpacity = 0.09878419f,
            bottomBarOpacity = 0.34952977f,
            infoPanelOpacity = 0f
        )
    )

    fun getById(id: Int): UiScheme? = SCHEMES.find { it.id == id }
}