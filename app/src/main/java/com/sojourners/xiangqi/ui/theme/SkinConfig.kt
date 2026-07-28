package com.sojourners.xiangqi.ui.theme

/**
 * 皮肤配置
 * @param id 皮肤ID（内置1-5，用户从100开始）
 * @param name 显示名称
 * @param boardWidth 棋盘宽度（像素）
 * @param boardHeight 棋盘高度（像素）
 * @param pieceSize 棋子尺寸（像素，SVG原始尺寸）
 * @param isUserSkin 是否为用户导入的皮肤
 * @param path 用户皮肤的存储路径（内部存储目录）
 * @param calibX1 左上角交叉点X（归一化0~1，默认0.06）
 * @param calibY1 左上角交叉点Y（归一化0~1，默认0.05）
 * @param calibX2 右下角交叉点X（归一化0~1，默认0.94）
 * @param calibY2 右下角交叉点Y（归一化0~1，默认0.95）
 */
data class SkinConfig(
    val id: Int,
    val name: String,
    val boardWidth: Int,
    val boardHeight: Int,
    val pieceSize: Int = 80,
    val isUserSkin: Boolean = false,
    val path: String = "",
    val calibX1: Float = 0.06f,
    val calibY1: Float = 0.05f,
    val calibX2: Float = 0.94f,
    val calibY2: Float = 0.95f,
    val pieceOffsetX: Float = 0f,  // 棋子X偏移（归一化值，相对于棋子尺寸）
    val pieceOffsetY: Float = 0f   // 棋子Y偏移（归一化值，相对于棋子尺寸）
)

/**
 * 内置皮肤配置
 */
object BuiltInSkins {
    // 棋盘皮肤（6套，第6套为自绘线条）
    // 校准数据已根据实际测量值设置，用户安装后无需再校准
    val BOARDS = listOf(
        SkinConfig(1, "经典木纹", 620, 674,
            calibX1 = 0.067806646f, calibY1 = 0.061192628f,
            calibX2 = 0.9362963f, calibY2 = 0.9359462f),
        SkinConfig(2, "青石弈痕", 614, 682,
            calibX1 = 0.0637037f, calibY1 = 0.060859274f,
            calibX2 = 0.94f, calibY2 = 0.9433333f),
        SkinConfig(3, "温润玉石", 540, 600,
            calibX1 = 0.06462962f, calibY1 = 0.060770314f,
            calibX2 = 0.9372222f, calibY2 = 0.93666667f),
        SkinConfig(4, "人生如棋", 990, 1089,
            calibX1 = 0.071791336f, calibY1 = 0.068945564f,
            calibX2 = 0.93199086f, calibY2 = 0.93904245f),
        SkinConfig(5, "镂空线条", 1152, 1271),
        SkinConfig(6, "自绘线条", 0, 0)  // 第6套：不加载图片，代码绘制
    )

    // 棋子皮肤（5套）
    val PIECES = listOf(
        SkinConfig(1, "经典木纹", 0, 0, 80),
        SkinConfig(4, "悬浮青玉", 0, 0, 80),
        SkinConfig(6, "大理石子", 0, 0, 80),
        SkinConfig(8, "悬浮白玉", 0, 0, 80),
        SkinConfig(10, "一二极简", 0, 0, 80)
    )

    // 棋子文件名映射（UCCI notation → 文件名）
    val PIECE_FILE_NAMES = mapOf(
        // 红方（white）
        "wk" to "wk",  // 帅
        "wa" to "wa",  // 仕
        "wb" to "wb",  // 相
        "wr" to "wr",  // 车
        "wn" to "wn",  // 马
        "wc" to "wc",  // 炮
        "wp" to "wp",  // 兵
        // 黑方（black）
        "bk" to "bk",  // 将
        "ba" to "ba",  // 士
        "bb" to "bb",  // 象
        "br" to "br",  // 车
        "bn" to "bn",  // 马
        "bc" to "bc",  // 炮
        "bp" to "bp"   // 卒
    )

    // 必需的棋子文件列表
    val REQUIRED_PIECE_FILES = listOf("wk", "wa", "wb", "wr", "wn", "wc", "wp", "bk", "ba", "bb", "br", "bn", "bc", "bp")

    /**
     * 获取棋盘资源路径
     */
    fun getBoardPath(boardId: Int, skin: SkinConfig? = null): String {
        if (skin != null && skin.isUserSkin) {
            return "${skin.path}/board.png"
        }
        return "skins/board$boardId/board.png"
    }

    /**
     * 获取棋子资源路径
     */
    fun getPiecePath(pieceId: Int, pieceCode: String, skin: SkinConfig? = null): String {
        if (skin != null && skin.isUserSkin) {
            return "${skin.path}/${PIECE_FILE_NAMES[pieceCode]}.svg"
        }
        return "skins/piece$pieceId/${PIECE_FILE_NAMES[pieceCode]}.svg"
    }

    /**
     * 获取内置棋子皮肤的路径（不含扩展名）
     */
    fun getBuiltInPieceBasePath(pieceId: Int, pieceCode: String): String {
        return "skins/piece$pieceId/${PIECE_FILE_NAMES[pieceCode]}"
    }

    /**
     * 获取用户棋子文件的实际路径（支持SVG和PNG）
     * 优先SVG，不存在则尝试PNG。
     * 红方棋子（w前缀）兼容 r 前缀命名：如 wk 缺失时尝试 rk。
     * @return 文件路径，如果都不存在则返回null
     */
    fun getUserPieceFilePath(skinPath: String, pieceCode: String): String? {
        val baseName = PIECE_FILE_NAMES[pieceCode] ?: return null
        val altName = getAltPieceName(pieceCode)  // r 前缀备选名

        // 优先 SVG（主名）
        val svgFile = java.io.File("$skinPath/$baseName.svg")
        if (svgFile.exists()) return svgFile.absolutePath

        // 其次 PNG（主名）
        val pngFile = java.io.File("$skinPath/$baseName.png")
        if (pngFile.exists()) return pngFile.absolutePath

        if (altName != null) {
            // 红方备选：尝试 r 前缀
            val altSvg = java.io.File("$skinPath/$altName.svg")
            if (altSvg.exists()) return altSvg.absolutePath
            val altPng = java.io.File("$skinPath/$altName.png")
            if (altPng.exists()) return altPng.absolutePath
        }

        return null
    }

    /**
     * 获取红方棋子的备选文件名（r 前缀，用于兼容用户皮肤包）。
     * 黑方返回 null（无需兼容）。
     */
    fun getAltPieceName(pieceCode: String): String? {
        if (pieceCode.length != 2 || pieceCode[0] != 'w') return null
        return "r" + pieceCode[1]
    }
}