package com.sojourners.xiangqi.ui.game

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NavigateBefore
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Undo
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 悬浮球可绑定的动作池。
 *
 * 每个动作对应一个可被悬浮球按钮触发的能力：开局/上一步/下一步/终局/自动播放，
 * 以及开局库、云库、连线、翻转、引擎分析、悔棋、提示等可 DIY 选用动作。
 */
enum class FloatingBallAction(
    val key: String,
    val label: String,
    val defaultIcon: ImageVector,
) {
    GO_FIRST("goFirst", "开局", Icons.Filled.SkipPrevious),
    GO_PREV("goPrev", "上一步", Icons.Filled.NavigateBefore),
    GO_NEXT("goNext", "下一步", Icons.Filled.NavigateNext),
    GO_LAST("goLast", "终局", Icons.Filled.SkipNext),
    AUTO_PLAY("autoPlay", "自动播放", Icons.Filled.PlayArrow),
    TOGGLE_BOOK("toggleBook", "开局库", Icons.Filled.MenuBook),
    TOGGLE_CLOUD("toggleCloud", "云库", Icons.Filled.Cloud),
    TOGGLE_LINK("toggleLink", "连线", Icons.Filled.Link),
    FLIP_BOARD("flipBoard", "翻转棋盘", Icons.Filled.FlipCameraAndroid),
    ENGINE_ANALYZE("analyze", "引擎分析", Icons.Filled.Insights),
    UNDO_MOVE("undoMove", "悔棋", Icons.Filled.Undo),
    TOGGLE_HINT("toggleHint", "着法提示", Icons.Filled.Lightbulb),
    QUICK_MOVE("quickMove", "闪电出招", Icons.Filled.Bolt);

    companion object {
        /** 由 key 反查动作；找不到时返回 null。 */
        fun fromKey(key: String?): FloatingBallAction? =
            entries.firstOrNull { it.key == key }
    }
}

/**
 * 悬浮球按钮与动作的绑定。一个悬浮球有固定 5 个槽位：
 * - slot 0：左上（默认开局）
 * - slot 1：左（默认上一步）
 * - slot 2：中心（默认自动播放，锁定）
 * - slot 3：右（默认下一步）
 * - slot 4：右下（默认终局）
 */
data class FloatingBallBinding(
    val slot: Int,
    val actionKey: String,
    val locked: Boolean = false,
) {
    val action: FloatingBallAction?
        get() = FloatingBallAction.fromKey(actionKey)

    companion object {
        const val SLOT_COUNT = 5

        /** 5 个槽位的默认绑定。 */
        val DEFAULT: List<FloatingBallBinding> = listOf(
            FloatingBallBinding(0, FloatingBallAction.GO_FIRST.key),
            FloatingBallBinding(1, FloatingBallAction.GO_PREV.key),
            FloatingBallBinding(2, FloatingBallAction.AUTO_PLAY.key, locked = true),
            FloatingBallBinding(3, FloatingBallAction.GO_NEXT.key),
            FloatingBallBinding(4, FloatingBallAction.GO_LAST.key),
        )
    }
}
