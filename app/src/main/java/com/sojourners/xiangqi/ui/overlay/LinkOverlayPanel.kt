package com.sojourners.xiangqi.ui.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.service.GameStatus
import com.sojourners.xiangqi.service.LinkMode
import com.sojourners.xiangqi.service.LinkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

private val Gold = Color(0xFFF0C040)
private val GoldDim = Color(0x66F0C040)
private val TextPrimary = Color(0xFFE8E8EC)
private val TextSecondary = Color(0xFF8E8E98)
private val RedAccent = Color(0xFFE05555)
private val GreenAccent = Color(0xFF4CAF50)
private val WarningOrange = Color(0xFFF0A030)

// 根据透明度等级计算背景颜色
private fun getBgColor(alphaLevel: Int): Color {
    val alpha = when (alphaLevel) {
        1 -> 0x1A  // 10%
        2 -> 0x33  // 20%
        3 -> 0x66  // 40%
        4 -> 0x99  // 60%
        else -> 0x33  // 默认20%
    }
    return Color((alpha shl 24) or 0x001A1A20)
}

@Composable
fun LinkOverlayPanel(
    linkState: LinkState,
    serviceScope: CoroutineScope,
    linkStateFlow: StateFlow<LinkState>,
    onToggleRunning: () -> Unit,
    onToggleDebugBoard: () -> Unit,
    onToggleAutoPlay: () -> Unit,
    onToggleMoveDelay: () -> Unit,
    onToggleCollapsed: () -> Unit,  // 收起/展开切换
    onManualPlay: () -> Unit,
    onCancelManual: () -> Unit,
    onSubmitMove: (String) -> Unit,
    onResetBoard: () -> Unit,
    onExit: () -> Unit,
    onToggleHintMarkers: () -> Unit,
    onTogglePieceMarkers: () -> Unit,
    onSelectEngineTime: (Double) -> Unit,
    onSelectEngineDepth: (Int) -> Unit,
    onSelectEngine: (String) -> Unit,
    onToggleRandomTime: () -> Unit,
    onSelectBook: (String) -> Unit,
    onToggleAlpha: () -> Unit,  // 切换透明度
    onDrag: (Float, Float) -> Unit
) {
    val currentState by linkStateFlow.collectAsState()
    var showStartupTip by remember { mutableStateOf(true) }
    var timeExpanded by remember { mutableStateOf(false) }
    var depthExpanded by remember { mutableStateOf(false) }
    var engineExpanded by remember { mutableStateOf(false) }
    var bookExpanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // 引擎时间快速选择选项
    val timeOptions = listOf(0.1, 1.0, 5.0, 10.0, 20.0, 30.0, 40.0, 60.0)
    // 时间递增序列（用于加减按钮）
    val timeSequence = listOf(0.1, 0.2, 0.3, 0.5) + (1..60).map { it.toDouble() }
    // 引擎深度快速选择选项
    val depthOptions = listOf(1, 10, 15, 20, 25, 30, 40)

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(5000)
        showStartupTip = false
    }

    // 加减按钮组件（支持单击和长按快速加减）
    @Composable
    fun AdjustButton(
        isPlus: Boolean,
        onAdjust: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        var adjustJob by remember { mutableStateOf<Job?>(null) }

        Box(
            modifier = modifier
                .size(33.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onAdjust() },  // 单击时触发一次
                        onLongPress = {
                            // 按开始后快速加减
                            adjustJob = scope.launch {
                                while (true) {
                                    onAdjust()
                                    delay(80)
                                }
                            }
                        },
                        onPress = {
                            // 按下开始等待释放
                            val success = tryAwaitRelease()
                            // 释放时取消长按任务
                            adjustJob?.cancel()
                            adjustJob = null
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (isPlus) Icons.Filled.Add else Icons.Filled.Remove,
                contentDescription = if (isPlus) "增加" else "减少",
                tint = TextSecondary,
                modifier = Modifier.size(21.dp)
            )
        }
    }

    if (currentState.isManualMode) {
        ManualMoveInputPanel(
            boardState = currentState.boardState,
            onSubmit = onSubmitMove,
            onCancel = onCancelManual
        )
        return
    }

    // 收起模式：小悬浮球
    if (currentState.isCollapsed) {
        CollapsedFloatingBall(
            thinkData = currentState.thinkData,
            alphaLevel = currentState.overlayAlphaLevel,
            onDrag = onDrag,
            onExpand = onToggleCollapsed
        )
        return
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = getBgColor(currentState.overlayAlphaLevel),
        modifier = Modifier
            .widthIn(min = 240.dp, max = 390.dp)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            // ── 校准方案 + 引擎参数选择 ──
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // ── 引擎选择 ──
                    Box {
                        TextButton(
                            onClick = { engineExpanded = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.height(24.dp).defaultMinSize(minWidth = 50.dp)
                        ) {
                            // 从引擎列表中查找当前引擎名称
                            val currentEngineName = currentState.engineNames.zip(currentState.engineKeys)
                                .find { it.second == currentState.selectedEngineKey }
                                ?.first?.take(2) ?: "皮卡"
                            Text(
                                if (currentState.selectedEngineKey == "cloud") "云" else currentEngineName,
                                fontSize = 11.sp,
                                color = Gold,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                        DropdownMenu(
                            expanded = engineExpanded,
                            onDismissRequest = { engineExpanded = false }
                        ) {
                            // 所有引擎（内置+外置）
                            currentState.engineNames.zip(currentState.engineKeys).forEach { (name, key) ->
                                DropdownMenuItem(
                                    text = { Text(name, fontSize = 11.sp) },  // 下拉菜单显示全名
                                    onClick = {
                                        engineExpanded = false
                                        onSelectEngine(key)
                                    }
                                )
                            }
                            // 云引擎（如果有配置）
                            if (currentState.hasCloudEngine) {
                                DropdownMenuItem(
                                    text = { Text("云引擎", fontSize = 11.sp, color = GreenAccent) },
                                    onClick = {
                                        engineExpanded = false
                                        onSelectEngine("cloud")
                                    }
                                )
                            }
                        }
                    }

                    // ── 开局库选择 ──
                    Box {
                        TextButton(
                            onClick = { bookExpanded = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.height(24.dp).defaultMinSize(minWidth = 28.dp)
                        ) {
                            val bookDisplay = when (currentState.bookType) {
                                "off" -> "关"
                                "cloud" -> "云"
                                else -> currentState.bookType.take(1)  // 本地库取首字
                            }
                            Text(
                                bookDisplay,
                                fontSize = 11.sp,
                                color = if (currentState.bookType == "off") TextSecondary else GreenAccent,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                        DropdownMenu(
                            expanded = bookExpanded,
                            onDismissRequest = { bookExpanded = false }
                        ) {
                            // 关闭选项
                            DropdownMenuItem(
                                text = { Text("关", fontSize = 11.sp) },
                                onClick = {
                                    bookExpanded = false
                                    onSelectBook("off")
                                }
                            )
                            // 云库选项
                            DropdownMenuItem(
                                text = { Text("云库", fontSize = 11.sp) },
                                onClick = {
                                    bookExpanded = false
                                    onSelectBook("cloud")
                                }
                            )
                            // 本地库列表
                            currentState.bookNames.forEach { bookName ->
                                DropdownMenuItem(
                                    text = { Text(bookName, fontSize = 11.sp) },
                                    onClick = {
                                        bookExpanded = false
                                        onSelectBook(bookName)
                                    }
                                )
                            }
                        }
                    }

                    // ── 引擎时间选择（加减按钮 + 点击数字弹出快速选择）──
                    // 随机模式下禁用加减按钮
                    if (!currentState.useRandomTime) {
                        AdjustButton(
                            isPlus = false,
                            onAdjust = {
                                val idx = timeSequence.indexOfFirst { it >= currentState.engineTime }
                                val newIdx = (idx - 1).coerceAtLeast(0)
                                onSelectEngineTime(timeSequence[newIdx])
                            }
                        )
                    }
                    Box {
                        Text(
                            if (currentState.useRandomTime) "随机1-5秒" else formatTime(currentState.engineTime),
                            fontSize = 11.sp,
                            color = if (currentState.useRandomTime) GreenAccent else Gold,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .widthIn(min = 28.dp)
                                .clickable { timeExpanded = true },
                            maxLines = 1
                        )
                        DropdownMenu(
                            expanded = timeExpanded,
                            onDismissRequest = { timeExpanded = false }
                        ) {
                            // 随机时间选项
                            DropdownMenuItem(
                                text = { Text("随机(1-5秒)", fontSize = 11.sp, color = GreenAccent) },
                                onClick = {
                                    timeExpanded = false
                                    onToggleRandomTime()
                                }
                            )
                            // 固定时间选项
                            timeOptions.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(formatTime(t), fontSize = 11.sp) },
                                    onClick = {
                                        timeExpanded = false
                                        onSelectEngineTime(t)
                                    }
                                )
                            }
                        }
                    }
                    if (!currentState.useRandomTime) {
                        AdjustButton(
                            isPlus = true,
                            onAdjust = {
                                val idx = timeSequence.indexOfFirst { it >= currentState.engineTime }
                                val newIdx = (idx + 1).coerceAtMost(timeSequence.lastIndex)
                                onSelectEngineTime(timeSequence[newIdx])
                            }
                        )
                    }

                    Spacer(Modifier.width(4.dp))

                    // ── 引擎深度选择（加减按钮 + 点击数字弹出快速选择）──
                    AdjustButton(
                        isPlus = false,
                        onAdjust = {
                            val newDepth = (currentState.engineDepth - 1).coerceIn(1, 50)
                            onSelectEngineDepth(newDepth)
                        }
                    )
                    Box {
                        Text(
                            "${currentState.engineDepth}层",
                            fontSize = 11.sp,
                            color = Gold,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .widthIn(min = 28.dp)
                                .clickable { depthExpanded = true },
                            maxLines = 1
                        )
                        DropdownMenu(
                            expanded = depthExpanded,
                            onDismissRequest = { depthExpanded = false }
                        ) {
                            depthOptions.forEach { d ->
                                DropdownMenuItem(
                                    text = { Text("${d}层", fontSize = 11.sp) },
                                    onClick = {
                                        depthExpanded = false
                                        onSelectEngineDepth(d)
                                    }
                                )
                            }
                        }
                    }
                    AdjustButton(
                        isPlus = true,
                        onAdjust = {
                            val newDepth = (currentState.engineDepth + 1).coerceIn(1, 50)
                            onSelectEngineDepth(newDepth)
                        }
                    )
                }

            // ── 按钮行 ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                MiniBtn(
                    text = if (currentState.isRunning) "停" else "启",
                    active = currentState.isRunning,
                    onClick = onToggleRunning
                )
                MiniBtn(
                    text = "盘",
                    active = currentState.showDebugBoard,
                    onClick = onToggleDebugBoard
                )
                MiniBtn(
                    text = when (currentState.moveDelaySeconds) {
                        2 -> "延2秒"
                        -5 -> "随5"
                        -10 -> "随10"
                        -25 -> "随25"
                        else -> "不延时"
                    },
                    active = currentState.moveDelaySeconds != 0,
                    onClick = onToggleMoveDelay
                )
                                MiniBtn(
                    text = if (currentState.isAutoPlay && currentState.autoCountdown > 0) "${currentState.autoCountdown}" else "自",
                    active = currentState.isAutoPlay,
                    onClick = onToggleAutoPlay
                )
                MiniBtn(
                    text = "收",
                    active = false,
                    onClick = onToggleCollapsed
                )
                MiniBtn(
                    text = "透",
                    active = false,
                    onClick = onToggleAlpha
                )
                Spacer(modifier = Modifier.weight(1f))

                IconButton(
                    onClick = onExit,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "退出",
                        tint = RedAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // ── 启动提示 ──
            if (showStartupTip) {
                Text(
                    "连线启动时请勿遮挡棋盘，移动悬浮窗！",
                    fontSize = 10.sp,
                    color = WarningOrange,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            // ── 状态行 ──
            Box(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                if (!currentState.isRunning) {
                    Text("未连线", fontSize = 10.sp, color = TextSecondary)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            gameStatusText(currentState.gameStatus),
                            fontSize = 10.sp,
                            color = gameStatusColor(currentState.gameStatus),
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            " · ${if (currentState.mode == LinkMode.AUTO_MODE) "全自动" else "人机"}",
                            fontSize = 9.sp, color = TextSecondary
                        )
                        Spacer(Modifier.width(4.dp))
                        if (currentState.thinkData != null) {
                            val td = currentState.thinkData!!
                            Text("${td.depth}", fontSize = 10.sp, color = TextSecondary, fontFamily = FontFamily.Monospace)
                            Text(" ", fontSize = 9.sp)
                            Text(scoreText(td), fontSize = 10.sp, color = scoreColor(td), fontFamily = FontFamily.Monospace, maxLines = 1)
                            if (currentState.pvText.isNotEmpty()) {
                                Text("  ${currentState.pvText}", fontSize = 11.sp, color = Gold, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                }
            }

            
            // ── 错误提示 ──
            if (currentState.errorMsg != null) {
                Text(
                    currentState.errorMsg!!,
                    fontSize = 9.sp,
                    color = RedAccent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun MiniBtn(text: String, active: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.height(28.dp).defaultMinSize(minWidth = 32.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (active) Gold else TextSecondary
        )
    ) {
        Text(text, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

private fun scoreText(td: com.sojourners.xiangqi.model.ThinkData): String {
    return if (td.isMate) {
        if (td.score > 0) "杀${td.score}" else "被杀${-td.score}"
    } else {
        val s = td.score
        if (s == 0) "0"
        else if (s > 0) "+$s"
        else "$s"
    }
}

private fun gameStatusText(gs: GameStatus): String = when (gs) {
    GameStatus.IDLE -> "空闲"
    GameStatus.SCANNING_AND_DEBOUNCING -> "扫描中"
    GameStatus.THINKING -> "计算中"
    GameStatus.SHOWING_HINT -> "提示就绪"
}

private fun gameStatusColor(gs: GameStatus): Color = when (gs) {
    GameStatus.IDLE -> TextSecondary
    GameStatus.SCANNING_AND_DEBOUNCING -> Gold
    GameStatus.THINKING -> WarningOrange
    GameStatus.SHOWING_HINT -> GreenAccent
}

private fun scoreColor(td: com.sojourners.xiangqi.model.ThinkData): Color {
    return when {
        td.isMate && td.score > 0 -> GreenAccent
        td.isMate && td.score < 0 -> RedAccent
        td.score > 50 -> Gold
        td.score > 0 -> GreenAccent
        td.score < -50 -> RedAccent
        td.score < 0 -> WarningOrange
        else -> TextSecondary
    }
}

private fun formatTime(seconds: Double): String {
    return if (seconds < 1.0) "${seconds}秒"
    else "${seconds.toInt()}秒"
}

/**
 * 收起模式的小悬浮球
 * 圆形、可拖动、显示深度和分数、单击展开
 */
@Composable
private fun CollapsedFloatingBall(
    thinkData: com.sojourners.xiangqi.model.ThinkData?,
    alphaLevel: Int,
    onDrag: (Float, Float) -> Unit,
    onExpand: () -> Unit
) {
    // 圆形悬浮球，直径约80dp
    val ballSize = 80.dp

    Box(
        modifier = Modifier
            .size(ballSize)
            .clip(RoundedCornerShape(ballSize / 2))  // 圆形
            .background(getBgColor(alphaLevel))  // 和主悬浮窗一样透明度
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
            .clickable { onExpand() }  // 单击展开
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // 第一行：深度
            Text(
                text = if (thinkData != null) "${thinkData.depth}层" else "--层",
                fontSize = 12.sp,
                color = TextSecondary,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            // 第二行：分数
            Text(
                text = if (thinkData != null) scoreText(thinkData) else "--",
                fontSize = 12.sp,
                color = if (thinkData != null) scoreColor(thinkData) else TextSecondary,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}