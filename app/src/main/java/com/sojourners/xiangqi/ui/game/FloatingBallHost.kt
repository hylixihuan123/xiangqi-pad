package com.sojourners.xiangqi.ui.game

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.ExperimentalFoundationApi
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 主界面悬浮球宿主：
 * - mode=0: 圆形布局，5 个按钮放在圆盘内部（中心+上/下/左/右）
 * - mode=1: 矩形布局，5 个按钮水平排列成一行
 * - 整个区域可拖拽，松手留在原地（停留任意位置）
 * - 长按任一按钮：DIY 选择该按钮的功能
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FloatingBallHost(
    viewModel: GameViewModel,
    context: Context,
    bindings: List<FloatingBallBinding>,
    initialPos: Offset,
    onBindingsChange: (List<FloatingBallBinding>) -> Unit,
    mode: Int = 0,  // 0=圆形, 1=矩形
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    // 悬浮球在屏幕上的左上角偏移（px）
    var offset by remember {
        mutableStateOf(IntOffset(initialPos.x.roundToInt(), initialPos.y.roundToInt()))
    }
    // 正在显示 DIY 选择弹窗的槽位，-1 表示不显示
    var diySlot by remember { mutableStateOf(-1) }
    // 是否正在拖拽
    var dragging by remember { mutableStateOf(false) }
    // 拖拽累计位移，用于区分点击与拖拽
    var dragAccum by remember { mutableStateOf(0f) }

    // 尺寸定义
    val diskSizeDp = 77.dp
    val satSizeDp = 23.dp
    val centerSizeDp = 28.dp
    // 矩形模式按钮尺寸
    val rectBtnSizeDp = 28.dp
    // 矩形模式总宽度（5个按钮 + 间距）
    val rectWidthDp = rectBtnSizeDp * 5 + 8.dp * 4

    val diskPx = with(density) { diskSizeDp.toPx() }
    val rectWidthPx = with(density) { rectWidthDp.toPx() }
    val rectHeightPx = with(density) { rectBtnSizeDp.toPx() }
    val screenW = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenH = with(density) { configuration.screenHeightDp.dp.toPx() }

    // 根据模式计算当前尺寸
    val activeSizePx = if (mode == 1) rectWidthPx else diskPx
    val activeHeightPx = if (mode == 1) rectHeightPx else diskPx

    fun clampPosition(x: Int, y: Int): IntOffset {
        val maxX = (screenW - activeSizePx).roundToInt().coerceAtLeast(0)
        val maxY = (screenH - activeHeightPx).roundToInt().coerceAtLeast(0)
        return IntOffset(x.coerceIn(0, maxX), y.coerceIn(0, maxY))
    }

    Box(modifier = modifier) {
        val uiState by viewModel.uiState.collectAsState()
        val isAutoPlaying = uiState.isAutoPlaying

        if (mode == 0) {
            // ─── 圆形布局 ───
            Box(
                modifier = Modifier
                    .offset { offset }
                    .size(diskSizeDp)
                    .background(Color(0xE62A2A2A), CircleShape)
                    .border(1.5.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                dragging = true
                                dragAccum = 0f
                            },
                            onDragEnd = {
                                dragging = false
                                offset = clampPosition(offset.x, offset.y)
                                dragAccum = 0f
                            },
                            onDragCancel = {
                                dragging = false
                                dragAccum = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragAccum += hypot(dragAmount.x, dragAmount.y)
                                val nx = offset.x + dragAmount.x.roundToInt()
                                val ny = offset.y + dragAmount.y.roundToInt()
                                offset = clampPosition(nx, ny)
                            }
                        )
                    }
            ) {
                // 5 个按钮放在圆盘内部（中心+上/下/左/右）
                val placements = listOf(
                    Triple(0, Alignment.TopCenter, "开局位"),
                    Triple(1, Alignment.CenterStart, "上一步位"),
                    Triple(2, Alignment.Center, "中心自动播放位"),
                    Triple(3, Alignment.CenterEnd, "下一步位"),
                    Triple(4, Alignment.BottomCenter, "终局位"),
                )
                placements.forEach { (slot, alignment, _) ->
                    val binding = bindings.firstOrNull { it.slot == slot } ?: return@forEach
                    val isCenter = slot == 2
                    val btnSizeDp = if (isCenter) centerSizeDp else satSizeDp
                    DiskButton(
                        binding = binding,
                        isAutoPlaying = isAutoPlaying,
                        isCenter = isCenter,
                        sizeDp = btnSizeDp,
                        modifier = Modifier.align(alignment),
                        onClick = {
                            binding.action?.let { act ->
                                viewModel.executeFloatingBallAction(act, context)
                            }
                        },
                        onLongClick = { diySlot = slot }
                    )
                }
            }
        } else {
            // ─── 矩形布局：5个按钮水平排列 ───
            Row(
                modifier = Modifier
                    .offset { offset }
                    .width(rectWidthDp)
                    .height(rectBtnSizeDp)
                    .background(Color(0xE62A2A2A), RoundedCornerShape(14.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                dragging = true
                                dragAccum = 0f
                            },
                            onDragEnd = {
                                dragging = false
                                offset = clampPosition(offset.x, offset.y)
                                dragAccum = 0f
                            },
                            onDragCancel = {
                                dragging = false
                                dragAccum = 0f
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragAccum += hypot(dragAmount.x, dragAmount.y)
                                val nx = offset.x + dragAmount.x.roundToInt()
                                val ny = offset.y + dragAmount.y.roundToInt()
                                offset = clampPosition(nx, ny)
                            }
                        )
                    },
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 5个按钮水平排列
                for (slot in 0..4) {
                    val binding = bindings.firstOrNull { it.slot == slot } ?: continue
                    RectButton(
                        binding = binding,
                        isAutoPlaying = isAutoPlaying,
                        sizeDp = rectBtnSizeDp,
                        onClick = {
                            binding.action?.let { act ->
                                viewModel.executeFloatingBallAction(act, context)
                            }
                        },
                        onLongClick = { diySlot = slot }
                    )
                }
            }
        }

        // DIY 动作选择弹窗
        if (diySlot >= 0) {
            val currentBinding = bindings.firstOrNull { it.slot == diySlot }
            ActionPickerSheet(
                currentActionKey = currentBinding?.actionKey,
                locked = currentBinding?.locked == true,
                onDismiss = { diySlot = -1 },
                onSelect = { action ->
                    if (currentBinding?.locked != true) {
                        val updated = bindings.map {
                            if (it.slot == diySlot) it.copy(actionKey = action.key) else it
                        }
                        onBindingsChange(updated)
                    }
                    diySlot = -1
                }
            )
        }
    }
}

/** 圆盘内的按钮：圆形图标按钮，支持点击执行与长按 DIY。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DiskButton(
    binding: FloatingBallBinding,
    isAutoPlaying: Boolean,
    isCenter: Boolean,
    sizeDp: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val action = binding.action
    val isActive = action == FloatingBallAction.AUTO_PLAY && isAutoPlaying
    val icon = if (isActive && action == FloatingBallAction.AUTO_PLAY)
        Icons.Filled.Pause else (action?.defaultIcon ?: Icons.Filled.PlayArrow)
    Box(
        modifier = modifier
            .size(sizeDp)
            .background(
                if (isActive) MaterialTheme.colorScheme.primary
                else Color(0xF2505050),
                CircleShape
            )
            .border(
                if (isCenter) 1.5.dp else 1.dp,
                if (binding.locked) Color(0xFFF0C040)
                else Color.White.copy(alpha = 0.35f),
                CircleShape
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = action?.label,
            tint = Color.White,
            modifier = Modifier.size(if (isCenter) 14.dp else 11.dp)
        )
    }
}

/** 矩形布局的按钮：方形图标按钮，支持点击执行与长按 DIY。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RectButton(
    binding: FloatingBallBinding,
    isAutoPlaying: Boolean,
    sizeDp: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val action = binding.action
    val isActive = action == FloatingBallAction.AUTO_PLAY && isAutoPlaying
    val icon = if (isActive && action == FloatingBallAction.AUTO_PLAY)
        Icons.Filled.Pause else (action?.defaultIcon ?: Icons.Filled.PlayArrow)
    Box(
        modifier = modifier
            .size(sizeDp)
            .background(
                if (isActive) MaterialTheme.colorScheme.primary
                else Color(0xF2505050),
                CircleShape
            )
            .border(
                1.dp,
                if (binding.locked) Color(0xFFF0C040)
                else Color.White.copy(alpha = 0.35f),
                CircleShape
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = action?.label,
            tint = Color.White,
            modifier = Modifier.size(14.dp)
        )
    }
}

/** DIY 动作选择底部弹窗：列出动作池，高亮当前动作，锁定槽位只读。 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ActionPickerSheet(
    currentActionKey: String?,
    locked: Boolean,
    onDismiss: () -> Unit,
    onSelect: (FloatingBallAction) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    if (locked) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState
        ) {
            Text(
                "此槽位已锁定，不可更改",
                fontSize = 16.sp,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(24.dp)
            )
        }
        return
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Text(
            "选择该按钮的功能",
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp, bottom = 12.dp)
        )
        FloatingBallAction.entries.forEach { action ->
            val selected = action.key == currentActionKey
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                        else Color.Transparent
                    )
                    .combinedClickable { onSelect(action) }
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            ) {
                Icon(
                    imageVector = action.defaultIcon,
                    contentDescription = action.label,
                    tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    action.label,
                    fontSize = 15.sp,
                    color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 16.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
