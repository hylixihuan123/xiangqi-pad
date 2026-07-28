package com.sojourners.xiangqi.ui.theme

/**
 * 背景配置
 * @param id 背景ID（内置1-15，用户从200开始）
 * @param name 显示名称
 * @param isUserBackground 是否为用户导入的背景
 * @param path 用户背景的存储路径
 */
data class BackgroundConfig(
    val id: Int,
    val name: String,
    val isUserBackground: Boolean = false,
    val path: String = ""
)

/**
 * 内置背景定义
 */
object BuiltInBackgrounds {
    val BACKGROUNDS = listOf(
        BackgroundConfig(1, "默认"),
        BackgroundConfig(2, "桃雾纱山"),
        BackgroundConfig(3, "浅墨山居"),
        BackgroundConfig(4, "晴峰沐晖"),
        BackgroundConfig(5, "清雾荷塘"),
        BackgroundConfig(6, "素布茶闲"),
        BackgroundConfig(7, "古纹浪影"),
        BackgroundConfig(8, "丝路古笺"),
        BackgroundConfig(9, "木扇清简"),
        BackgroundConfig(10, "仗剑武侠"),
        BackgroundConfig(11, "玉竹栖雀"),
        BackgroundConfig(12, "原木素纹"),
        BackgroundConfig(13, "青竹幽影"),
        BackgroundConfig(14, "雾山行舟"),
        BackgroundConfig(15, "云江远岫")
    )

    /**
     * 获取内置背景的assets路径
     */
    fun getBackgroundPath(id: Int): String {
        return when (id) {
            2 -> "backgrounds/bg_01.png"
            3 -> "backgrounds/bg_02.jpg"
            4 -> "backgrounds/bg_03.png"
            5 -> "backgrounds/bg_04.png"
            6 -> "backgrounds/bg_05.png"
            7 -> "backgrounds/bg_06.png"
            8 -> "backgrounds/bg_07.png"
            9 -> "backgrounds/bg_08.png"
            10 -> "backgrounds/bg_09.png"
            11 -> "backgrounds/bg_10.png"
            12 -> "backgrounds/bg_11.png"
            13 -> "backgrounds/bg_12.png"
            14 -> "backgrounds/bg_13.gif"
            15 -> "backgrounds/bg_14.png"
            else -> ""  // 默认无背景
        }
    }
}