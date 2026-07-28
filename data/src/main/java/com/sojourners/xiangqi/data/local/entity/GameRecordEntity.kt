package com.sojourners.xiangqi.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 棋谱记录
 */
@Entity(tableName = "game_records")
data class GameRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,           // 标题(赛事/双方)
    val fen: String,             // 初始局面 FEN
    val moves: String,           // 着法列表(UCCI, 空格分隔)
    val result: String = "*",    // 结果: 1-0/0-1/1/2-1/2/*
    val date: String = "",       // 日期
    val redPlayer: String = "",  // 红方
    val blackPlayer: String = "",// 黑方
    val source: String = "local",// 来源(local/xqf)
    val category: String = "",   // 分类目录(如"古谱篇""残局"等)
    val comments: String = "",   // 注解列表( 空格分隔, 与moves一一对应)
    val sortOrder: Int = 0,      // 同分类内的排序序号(按文件内顺序)
    val createdAt: Long = System.currentTimeMillis()
)
