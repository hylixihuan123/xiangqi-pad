package com.sojourners.xiangqi.service

/**
 * 连线管道统一状态机。
 * 通过 Kotlin StateFlow 向 UI 暴露当前状态。
 */
enum class GameStatus {
    /** 空闲，连线未启动 */
    IDLE,

    /** 正在截屏 + 两帧一致性验证，过滤天天象棋吃子/走子动画 */
    SCANNING_AND_DEBOUNCING,

    /** 盘面已稳定，正在等待引擎计算最佳着法 */
    THINKING,

    /** 人机模式：已计算出提示，正在等待人类玩家走子 */
    SHOWING_HINT
}

/** 连线模式 */
enum class LinkMode {
    /** 全自动模式：识别 → 引擎 → 自动点击走子 */
    AUTO_MODE,

    /** 人机辅助模式：识别 → 引擎 → 显示提示，玩家手动走子 */
    HINT_MODE
}
