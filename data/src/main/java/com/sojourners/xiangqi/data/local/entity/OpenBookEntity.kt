package com.sojourners.xiangqi.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 开局库着法缓存
 */
@Entity(
    tableName = "open_book",
    indices = [Index(value = ["fenHash"], unique = false)]
)
data class OpenBookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val fenHash: Long,      // Zobrist 哈希
    val move: String,       // UCCI 着法
    val score: Int,         // 分数
    val winRate: Float,     // 胜率
    val count: Int,         // 出现次数
    val source: String      // 来源文件路径
)
