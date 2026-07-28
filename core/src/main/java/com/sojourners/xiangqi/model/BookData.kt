package com.sojourners.xiangqi.model

/**
 * 开局库着法数据
 */
data class BookData(
    val move: String,        // UCCI 着法
    val score: Int = 0,      // 分数
    val winRate: Float = 0f, // 胜率 (0~1)
    val count: Int = 0,      // 出现次数
    val rank: Int = 0,       // 排序等级 (云库)
    val winNum: Int = 0,     // 胜局数 (本地库)
    val drawNum: Int = 0,    // 和局数 (本地库)
    val loseNum: Int = 0,    // 负局数 (本地库)
    val note: String = "",   // 备注 (云库, e.g. "! (44-02)")
    val source: String = ""  // 来源(本地库/云库)
)
