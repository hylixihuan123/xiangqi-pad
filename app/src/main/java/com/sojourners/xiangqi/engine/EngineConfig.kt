package com.sojourners.xiangqi.engine

/**
 * 引擎配置：定义象棋引擎的文件布局和元信息
 * 所有引擎均为外置引擎（通过导入功能添加）
 */
data class EngineConfig(
    val key: String,                          // 持久化键值（唯一标识）
    val displayName: String,                  // UI 显示名
    val protocol: String = "ucci",            // 协议: uci/ucci
    val binaryName: String,                   // 引擎可执行文件名
    val nnueFileName: String? = null,         // NNUE 权重文件名（可空，某些引擎不用NNUE）
    val libName: String,                      // 复制到 nativeLibDir 时的 .so 名称
    val hasDotprodVariant: Boolean = false,
    val binaryNameDotprod: String? = null,
    val libNameDotprod: String? = null,       // dotprod 变体的 .so 名称
    val configFileName: String? = null,       // 引擎配置文件（如 iron.txt）
    val isBuiltin: Boolean = false,           // 是否内置引擎（已废弃，统一为外置）
    val engineDir: String = ENGINE_DIR_EXTERNAL, // 引擎文件目录
    val requiresAuth: Boolean = false         // 是否需要授权验证（铁子引擎专用）
) {
    companion object {
        const val ENGINE_DIR_EXTERNAL = "engine/external"
    }
}

/** EngineEntity 转换为 EngineConfig */
fun com.sojourners.xiangqi.data.local.entity.EngineEntity.toEngineConfig(): EngineConfig {
    val engineDir = "${EngineConfig.ENGINE_DIR_EXTERNAL}/${key}"
    return EngineConfig(
        key = key,
        displayName = name,
        protocol = protocol,
        binaryName = binaryName,
        nnueFileName = nnueFileName,
        libName = libName,
        configFileName = configFileName,
        hasDotprodVariant = hasDotprodVariant,
        binaryNameDotprod = binaryNameDotprod,
        libNameDotprod = libNameDotprod,
        isBuiltin = false,
        engineDir = engineDir
    )
}

/** EngineConfig 转换为 EngineEntity */
fun EngineConfig.toEngineEntity(): com.sojourners.xiangqi.data.local.entity.EngineEntity {
    return com.sojourners.xiangqi.data.local.entity.EngineEntity(
        key = key,
        name = displayName,
        protocol = protocol,
        binaryName = binaryName,
        nnueFileName = nnueFileName,
        libName = libName,
        configFileName = configFileName,
        hasDotprodVariant = hasDotprodVariant,
        binaryNameDotprod = binaryNameDotprod,
        libNameDotprod = libNameDotprod,
        isBuiltin = false,
        isActive = true,
        sortOrder = 99
    )
}
