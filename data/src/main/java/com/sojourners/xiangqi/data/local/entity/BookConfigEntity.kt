package com.sojourners.xiangqi.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 开局库配置实体（类似 EngineEntity）
 */
@Entity(tableName = "book_configs")
data class BookConfigEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val path: String,           // 文件路径
    val name: String,           // 显示名称
    val isBuiltin: Boolean = false,  // 是否内置
    val sortOrder: Int = 0      // 排序
)