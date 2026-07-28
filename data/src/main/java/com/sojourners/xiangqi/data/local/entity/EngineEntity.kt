package com.sojourners.xiangqi.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 引擎配置实体
 */
@Entity(tableName = "engines")
data class EngineEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val key: String,                    // 引擎唯一标识
    val name: String,                   // 引擎显示名称
    val protocol: String = "ucci",      // 协议: uci/ucci
    val binaryName: String,             // 二进制文件名
    val nnueFileName: String? = null,   // NNUE权重文件名（可空）
    val libName: String,                // .so名称
    val configFileName: String? = null, // 引擎配置文件名（如iron.txt）
    val hasDotprodVariant: Boolean = false,
    val binaryNameDotprod: String? = null,
    val libNameDotprod: String? = null,
    val isBuiltin: Boolean = true,      // 是否内置引擎
    val isActive: Boolean = true,       // 是否启用
    val options: String = "",           // JSON格式的自定义选项
    val sortOrder: Int = 0              // 排序
)