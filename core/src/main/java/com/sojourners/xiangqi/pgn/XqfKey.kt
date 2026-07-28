package com.sojourners.xiangqi.pgn

/**
 * XQF 解密密钥
 * 移植自 chinese-chess-fish-android 项目
 */
class XqfKey {
    var keyXY: Int = 0       // 棋子位置解密
    var keyXYf: Int = 0      // 着法起始位置解密
    var keyXYt: Int = 0      // 着法目标位置解密
    var keyRMKSize: Int = 0  // 注解长度解密

    var fKeyBytes: ByteArray = ByteArray(0)
    var f32Keys: ByteArray = "[(C) Copyright Mr. Dong Shiwei.]".toByteArray()

    fun initF32Keys() {
        for (i in f32Keys.indices) {
            f32Keys[i] = (f32Keys[i].toInt() and (fKeyBytes[i % 4].toInt() and 0xFF)).toByte()
        }
    }
}
