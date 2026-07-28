package com.sojourners.xiangqi.ui.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.ui.board.ChessBoardView
import com.sojourners.xiangqi.ui.theme.BuiltInBackgrounds
import androidx.compose.ui.zIndex
import com.sojourners.xiangqi.ui.theme.SkinConfig
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

private val DebugBg = Color.Transparent  // 透明背景，去掉黑边框

// 小棋盘默认宽度（基准尺寸）
private val DEFAULT_BOARD_WIDTH = 150.dp
// 小棋盘圆角（0dp = 完全方角）
private val BOARD_CORNER_RADIUS = 0.dp

@Composable
fun DebugBoardOverlay(
    boardState: BoardState,
    hintMove: Move? = null,
    onDrag: (Float, Float) -> Unit,
    onResize: ((Float) -> Unit)? = null,
    // 小棋盘缩放比例（1.0 = 默认150dp）
    boardScale: Float = 1.0f,
    // 皮肤参数
    boardThemeId: Int = 1,
    pieceThemeId: Int = 1,
    pieceScale: Float = 0.9f,
    pieceOffsetX: Float = 0f,  // 棋子X偏移
    pieceOffsetY: Float = 0f,  // 棋子Y偏移
    backgroundId: Int = 1,     // 背景图ID
    backgroundOpacity: Float = 0.7f,  // 背景透明度
    redArrowColor: Int = 0xFFE05540.toInt(),
    blackArrowColor: Int = 0xFF4088CC.toInt(),
    arrowOpacity: Float = 0.55f,
    calibX1: Float = 0.06f,    // 校准参数：左上X
    calibY1: Float = 0.05f,    // 校准参数：左上Y
    calibX2: Float = 0.94f,    // 校准参数：右下X
    calibY2: Float = 0.95f,    // 校准参数：右下Y
    userBoardSkins: List<SkinConfig> = emptyList(),
    userPieceSkins: List<SkinConfig> = emptyList(),
    // 上报小棋盘在窗口内的实际位置和尺寸（像素，用于YOLO屏蔽）
    onRectChanged: ((Float, Float, Float, Float) -> Unit)? = null
) {
    val boardWidth = DEFAULT_BOARD_WIDTH * boardScale
    val density = LocalDensity.current
    val context = LocalContext.current

    // 判断是否为自绘线条棋盘
    val boardSkin = userBoardSkins.find { it.id == boardThemeId }
    val isDrawnBoard = boardThemeId == 6 && boardSkin == null

    // 背景图路径
    val bgPath = if (backgroundId > 1) BuiltInBackgrounds.getBackgroundPath(backgroundId) else ""

    Surface(
        color = DebugBg,
        shadowElevation = 4.dp,
        modifier = Modifier
            .width(boardWidth + 4.dp)
            .onGloballyPositioned { coords ->
                if (onRectChanged != null) {
                    val pos = coords.positionInRoot()
                    val w = coords.size.width.toFloat()
                    val h = coords.size.height.toFloat()
                    onRectChanged(pos.x, pos.y, pos.x + w, pos.y + h)
                }
            }
    ) {
        Column(
            modifier = Modifier.padding(2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 棋盘容器
            Box(modifier = Modifier.width(boardWidth).clip(RoundedCornerShape(BOARD_CORNER_RADIUS))) {
                // 自绘线条棋盘时显示背景图（按校准参数裁剪）
                if (isDrawnBoard && bgPath.isNotEmpty()) {
                    // 计算裁剪区域：背景图上对应棋盘的区域
                    // 校准参数是相对于棋盘图片的比例，需要反向映射到背景图
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data("file:///android_asset/$bgPath")
                            .crossfade(false)
                            .build(),
                        contentDescription = "背景",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.9f)  // 棋盘比例
                            .clip(RoundedCornerShape(BOARD_CORNER_RADIUS))
                    )
                    // 半透明遮罩层，模拟背景透明度
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.9f)
                            .background(Color.White.copy(alpha = 1f - backgroundOpacity))
                            .clip(RoundedCornerShape(BOARD_CORNER_RADIUS))
                    )
                }

                // 棋盘
                ChessBoardView(
                    boardState = boardState,
                    bestMoveRed = if (hintMove != null && boardState.redGo) hintMove else null,
                    bestMoveBlack = if (hintMove != null && !boardState.redGo) hintMove else null,
                    redArrowColor = redArrowColor,
                    blackArrowColor = blackArrowColor,
                    arrowOpacity = arrowOpacity,
                    modifier = Modifier.fillMaxWidth(),
                    boardThemeId = boardThemeId,
                    pieceThemeId = pieceThemeId,
                    pieceScale = pieceScale * 1.05f,
                    pieceOffset = Pair(pieceOffsetX, pieceOffsetY),
                    calibX1 = calibX1,
                    calibY1 = calibY1,
                    calibX2 = calibX2,
                    calibY2 = calibY2,
                    userBoardSkins = userBoardSkins,
                    userPieceSkins = userPieceSkins,
                    cornerRadius = 0.dp  // 小棋盘不裁剪
                )

                // 透明覆盖层：中间区域单击缩放，其他区域拖动移动
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .zIndex(10f)
                        .pointerInput(boardScale, onResize) {
                            detectDragGestures { change, dragAmount ->
                                // 只在非中间区域响应拖动
                                val midYStart = size.height * 0.35f
                                val midYEnd = size.height * 0.65f
                                if (change.position.y < midYStart || change.position.y > midYEnd) {
                                    change.consume()
                                    onDrag(dragAmount.x, dragAmount.y)
                                }
                            }
                        }
                        .pointerInput(boardScale, onResize) {
                            if (onResize != null) {
                                detectTapGestures(
                                    onTap = { offset ->
                                        // 只在中间区域响应缩放
                                        val midYStart = size.height * 0.35f
                                        val midYEnd = size.height * 0.65f
                                        if (offset.y >= midYStart && offset.y <= midYEnd) {
                                            val midX = size.width / 2f
                                            if (offset.x < midX) {
                                                // 单击左边：缩小15%
                                                onResize(-0.15f)
                                            } else {
                                                // 单击右边：放大15%
                                                onResize(0.15f)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                )
            }
        }
    }
}