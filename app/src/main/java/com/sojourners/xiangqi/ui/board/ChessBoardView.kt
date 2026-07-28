package com.sojourners.xiangqi.ui.board

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.svg.SvgDecoder
import kotlin.math.sqrt
import kotlin.math.abs
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.round
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Piece
import com.sojourners.xiangqi.model.Position
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.ui.theme.ChessRed
import com.sojourners.xiangqi.ui.theme.ChessBlack
import com.sojourners.xiangqi.ui.theme.BuiltInSkins
import com.sojourners.xiangqi.ui.theme.SkinConfig

@Composable
fun ChessBoardView(
    boardState: BoardState,
    selectedPos: Position? = null,
    legalMoves: List<Move> = emptyList(),
    lastMove: Move? = null,
    bestMoveRed: Move? = null,
    bestMoveBlack: Move? = null,
    redArrowColor: Int = 0xFFE05540.toInt(),
    blackArrowColor: Int = 0xFF4088CC.toInt(),
    moveHighlightColor: Int = 0xFF2E7D32.toInt(),
    arrowOpacity: Float = 0.55f,
    isFlipped: Boolean = false,
    variationMoves: List<Move> = emptyList(),
    modifier: Modifier = Modifier,
    onSquareClick: (Position) -> Unit = {},
    // 编辑模式
    isEditMode: Boolean = false,
    editPiece: Char = Piece.EMPTY,
    onEditClick: ((Position) -> Unit)? = null,
    // 皮肤参数
    boardThemeId: Int = 1,
    pieceThemeId: Int = 1,
    pieceScale: Float = 0.9f,  // 棋子缩放比例（0.6~1.1）
    pieceOffset: Pair<Float, Float> = Pair(0f, 0f),  // 棋子偏移（归一化值，相对于棋子尺寸）
    boardOpacity: Float = 1.0f,  // 棋盘透明度（0.0~1.0）
    pieceOpacity: Float = 1.0f,  // 棋子透明度（0.0~1.0）
    userBoardSkins: List<SkinConfig> = emptyList(),
    userPieceSkins: List<SkinConfig> = emptyList(),
    // 圆角参数
    cornerRadius: Dp = 16.dp,
    // 校准参数
    isCalibrating: Boolean = false,
    calibX1: Float = 0.06f,
    calibY1: Float = 0.05f,
    calibX2: Float = 0.94f,
    calibY2: Float = 0.95f,
    calibDragging: Int = 0,
    onCalibDrag: (Int, Float, Float) -> Unit = { _, _, _ -> },
    onCalibDragStart: (Int) -> Unit = {},
    onCalibDragEnd: () -> Unit = {}
) {
    val currentOnClick by rememberUpdatedState(onSquareClick)
    val currentOnEditClick by rememberUpdatedState(onEditClick)
    val currentIsFlipped by rememberUpdatedState(isFlipped)
    val currentIsEditMode by rememberUpdatedState(isEditMode)
    val currentVariationMoves by rememberUpdatedState(variationMoves)
    val currentIsCalibrating by rememberUpdatedState(isCalibrating)
    val currentCalibX1 by rememberUpdatedState(calibX1)
    val currentCalibY1 by rememberUpdatedState(calibY1)
    val currentCalibX2 by rememberUpdatedState(calibX2)
    val currentCalibY2 by rememberUpdatedState(calibY2)
    val currentCalibDragging by rememberUpdatedState(calibDragging)
    val currentOnCalibDrag by rememberUpdatedState(onCalibDrag)
    val currentOnCalibDragStart by rememberUpdatedState(onCalibDragStart)
    val currentOnCalibDragEnd by rememberUpdatedState(onCalibDragEnd)

    var canvasSizePx by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current

    // 获取皮肤配置（优先用户皮肤，其次内置皮肤）
    val boardSkin = userBoardSkins.find { it.id == boardThemeId } ?: BuiltInSkins.BOARDS.find { it.id == boardThemeId }
    val pieceSkin = userPieceSkins.find { it.id == pieceThemeId } ?: BuiltInSkins.PIECES.find { it.id == pieceThemeId }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.9f)
            .onSizeChanged { canvasSizePx = it }
            .pointerInput(boardState, selectedPos, isEditMode, isCalibrating) {
                if (currentIsCalibrating) {
                    // 校准模式：拖动十字架
                    // 使用本地缓存避免每帧读取state（卡顿主因）
                    var localX1 = currentCalibX1
                    var localY1 = currentCalibY1
                    var localX2 = currentCalibX2
                    var localY2 = currentCalibY2
                    var whichDragging = 0
                    var lastTouchX = 0f
                    var lastTouchY = 0f
                    detectDragGestures(
                        onDragStart = { offset ->
                            val size = Size(canvasSizePx.width.toFloat(), canvasSizePx.height.toFloat())
                            val p1 = Offset(localX1 * size.width, localY1 * size.height)
                            val p2 = Offset(localX2 * size.width, localY2 * size.height)
                            val d1 = (offset - p1).getDistance()
                            val d2 = (offset - p2).getDistance()
                            // 响应范围：靠近哪个十字星就拖哪个
                            val touchRadius = minOf(size.width, size.height) * 0.3f
                            whichDragging = if (d1 <= d2) 1 else 2
                            lastTouchX = offset.x
                            lastTouchY = offset.y
                            currentOnCalibDragStart(whichDragging)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val size = Size(canvasSizePx.width.toFloat(), canvasSizePx.height.toFloat())
                            if (size.width <= 0f || size.height <= 0f) return@detectDragGestures
                            // 增量拖动：本次位移 = 当前位置 - 上次位置
                            val dx = change.position.x - lastTouchX
                            val dy = change.position.y - lastTouchY
                            lastTouchX = change.position.x
                            lastTouchY = change.position.y
                            if (whichDragging == 1) {
                                // 左上十字星：限制在左上1/4区域
                                val maxX = size.width * 0.5f
                                val maxY = size.height * 0.5f
                                localX1 = (localX1 * size.width + dx).coerceIn(0f, maxX) / size.width
                                localY1 = (localY1 * size.height + dy).coerceIn(0f, maxY) / size.height
                                currentOnCalibDrag(1, localX1, localY1)
                            } else if (whichDragging == 2) {
                                // 右下十字星：限制在右下1/4区域
                                val minX = size.width * 0.5f
                                val minY = size.height * 0.5f
                                localX2 = (localX2 * size.width + dx).coerceIn(minX, size.width) / size.width
                                localY2 = (localY2 * size.height + dy).coerceIn(minY, size.height) / size.height
                                currentOnCalibDrag(2, localX2, localY2)
                            }
                        },
                        onDragEnd = {
                            whichDragging = 0
                            currentOnCalibDragEnd()
                        },
                        onDragCancel = {
                            whichDragging = 0
                            currentOnCalibDragEnd()
                        }
                    )
                } else {
                    detectTapGestures { offset ->
                        try {
                            val size = Size(canvasSizePx.width.toFloat(), canvasSizePx.height.toFloat())
                            if (size.width <= 0f || size.height <= 0f) return@detectTapGestures
                            val pos = pixelToPos(offset, size, currentIsFlipped, currentCalibX1, currentCalibY1, currentCalibX2, currentCalibY2)
                            if (pos != null) {
                                if (currentIsEditMode) {
                                    currentOnEditClick?.invoke(pos)
                                } else {
                                    currentOnClick(pos)
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("ChessBoardView", "Tap error", e)
                        }
                    }
                }
            }
    ) {
        val canvasSize = Size(canvasSizePx.width.toFloat(), canvasSizePx.height.toFloat())
        if (canvasSize.width > 0f && canvasSize.height > 0f) {
            // 棋盘背景 - 根据皮肤ID判断是否加载图片或自绘线条
            val boardSkin = userBoardSkins.find { it.id == boardThemeId }
            val isDrawnBoard = boardThemeId == 6 && boardSkin == null  // 第6套内置：自绘线条

            if (!isDrawnBoard) {
                val boardModel = if (boardSkin != null) {
                    "${boardSkin.path}/board.png"  // 用户皮肤：文件路径
                } else {
                    "file:///android_asset/${BuiltInSkins.getBoardPath(boardThemeId)}"  // 内置皮肤：assets路径
                }
                AsyncImage(
                    model = boardModel,
                    contentDescription = "棋盘",
                    modifier = Modifier.fillMaxWidth().aspectRatio(0.9f).clip(RoundedCornerShape(cornerRadius)).alpha(boardOpacity),
                    contentScale = ContentScale.Fit
                )
            }

            // Canvas 绘制棋盘线条（仅当第6套）和辅助元素
            Canvas(
                modifier = Modifier.fillMaxWidth().aspectRatio(0.9f).zIndex(1f).clip(RoundedCornerShape(cornerRadius))
            ) {
                // 第6套：自绘棋盘线条
                if (isDrawnBoard) {
                    drawBoardLines(canvasSize, currentCalibX1, currentCalibY1, currentCalibX2, currentCalibY2)
                }

                if (currentIsCalibrating) {
                    // 校准模式：只画两个十字星，不画棋子/箭头/选中等辅助元素
                    drawCalibCrosshair(canvasSize, currentCalibX1, currentCalibY1, Color(0xFFFF3030))
                    drawCalibCrosshair(canvasSize, currentCalibX2, currentCalibY2, Color(0xFF30A0FF))
                } else if (!currentIsEditMode) {
                    if (lastMove != null) {
                        drawLastMoveHighlight(canvasSize, lastMove, currentIsFlipped, Color(moveHighlightColor), currentCalibX1, currentCalibY1, currentCalibX2, currentCalibY2)
                    }

                    if (selectedPos != null) {
                        drawSelection(canvasSize, selectedPos, currentIsFlipped, currentCalibX1, currentCalibY1, currentCalibX2, currentCalibY2)
                    }

                    if (bestMoveRed != null) {
                        drawBestMoveArrow(canvasSize, bestMoveRed, currentIsFlipped, Color(redArrowColor).copy(alpha = arrowOpacity), boardState, currentCalibX1, currentCalibY1, currentCalibX2, currentCalibY2)
                    }
                    if (bestMoveBlack != null) {
                        drawBestMoveArrow(canvasSize, bestMoveBlack, currentIsFlipped, Color(blackArrowColor).copy(alpha = arrowOpacity), boardState, currentCalibX1, currentCalibY1, currentCalibX2, currentCalibY2)
                    }

                    if (currentVariationMoves.size > 1) {
                        for ((idx, move) in currentVariationMoves.withIndex()) {
                            val branchColor = Color(0xFF4CAF50).copy(alpha = 0.6f)
                            drawVariationArrow(canvasSize, move, currentIsFlipped, branchColor, idx + 1, currentCalibX1, currentCalibY1, currentCalibX2, currentCalibY2)
                        }
                    }
                }
            }

            // 绘制棋子图片（校准模式下隐藏）
            if (!currentIsCalibrating) {
                val marginX = currentCalibX1 * canvasSize.width
                val marginY = currentCalibY1 * canvasSize.height
                val cellW = (currentCalibX2 - currentCalibX1) * canvasSize.width / 8
                val cellH = (currentCalibY2 - currentCalibY1) * canvasSize.height / 9
                val pieceSize = minOf(cellW, cellH) * pieceScale
                val density = LocalDensity.current

                for (r in 0..9) {
                    for (c in 0..8) {
                        val piece = boardState.board[r][c]
                        if (piece == Piece.EMPTY) continue

                        val pieceCode = Piece.toUcci(piece)
                        val altCode = BuiltInSkins.getAltPieceName(pieceCode)  // 红方备选 r 前缀
                        val (px, py) = posToPixel(r, c, cellW, cellH, marginX, marginY, currentIsFlipped)

                        // 棋子图片 - 根据皮肤ID判断加载路径
                        val pieceSkin = userPieceSkins.find { it.id == pieceThemeId }
                        val (piecePath, isSvg) = if (pieceSkin != null) {
                            // 用户皮肤：查找实际文件（支持SVG和PNG，红方兼容r前缀）
                            val filePath = BuiltInSkins.getUserPieceFilePath(pieceSkin.path, pieceCode)
                            if (filePath != null) {
                                Pair(filePath, filePath.endsWith(".svg"))
                            } else {
                                // 默认尝试SVG
                                Pair("${pieceSkin.path}/${pieceCode}.svg", true)
                            }
                        } else {
                            // 内置皮肤：检查assets中的文件（支持SVG和PNG，红方兼容r前缀）
                            val basePath = BuiltInSkins.getBuiltInPieceBasePath(pieceThemeId, pieceCode)
                            val svgPath = "$basePath.svg"
                            val pngPath = "$basePath.png"
                            val altBasePath = altCode?.let { "skins/piece$pieceThemeId/$it" }
                            val altSvgPath = altBasePath?.let { "$it.svg" }
                            val altPngPath = altBasePath?.let { "$it.png" }

                            // 检查assets中是否存在SVG或PNG（主名 + r前缀备选）
                            val hasSvg = try { context.assets.open(svgPath).close(); true } catch (e: Exception) { false }
                            val hasPng = try { context.assets.open(pngPath).close(); true } catch (e: Exception) { false }
                            val hasAltSvg = altSvgPath != null && try { context.assets.open(altSvgPath).close(); true } catch (e: Exception) { false }
                            val hasAltPng = altPngPath != null && try { context.assets.open(altPngPath).close(); true } catch (e: Exception) { false }

                            when {
                                hasSvg -> Pair("file:///android_asset/$svgPath", true)
                                hasPng -> Pair("file:///android_asset/$pngPath", false)
                                hasAltSvg -> Pair("file:///android_asset/$altSvgPath", true)
                                hasAltPng -> Pair("file:///android_asset/$altPngPath", false)
                                else -> Pair("file:///android_asset/$svgPath", true)  // 默认尝试SVG
                            }
                        }
                        AsyncImage(
                            model = coil3.request.ImageRequest.Builder(context)
                                .data(piecePath)
                                .let { builder ->
                                    if (isSvg) {
                                        builder.decoderFactory(SvgDecoder.Factory())
                                    } else {
                                        builder  // PNG使用默认解码器
                                    }
                                }
                                .build(),
                            contentDescription = Piece.cnName(piece),
                            modifier = Modifier
                                .size(with(density) { pieceSize.toDp() })
                                .offset { IntOffset((px - pieceSize / 2 + pieceOffset.first * pieceSize).toInt(), (py - pieceSize / 2 + pieceOffset.second * pieceSize).toInt()) }
                                .alpha(pieceOpacity)
                                .zIndex(2f),
                            contentScale = ContentScale.Fit
                        )
                    }
                }
            }
        }
    }
}
/** 绘制木质纹理棋盘背景 — 使用图片重复平铺 */
private fun DrawScope.drawWoodBoard(canvasSize: Size, bitmap: ImageBitmap) {
    val nativeBmp = bitmap.asAndroidBitmap()
    val shader = android.graphics.BitmapShader(nativeBmp,
        android.graphics.Shader.TileMode.REPEAT,
        android.graphics.Shader.TileMode.REPEAT)
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        setShader(shader)
    }
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawRect(0f, 0f, canvasSize.width, canvasSize.height, paint)
    }
}

private fun DrawScope.drawBoard(canvasSize: Size, isFlipped: Boolean, woodBitmap: ImageBitmap) {
    val cols = 8
    val rows = 9
    val marginX = canvasSize.width * 0.06f
    val marginY = canvasSize.height * 0.05f
    val cellW = (canvasSize.width - 2 * marginX) / cols
    val cellH = (canvasSize.height - 2 * marginY) / rows

    // 棋盘背景 — 木质纹理图，圆角裁剪
    val cornerRadius = 20f
    val bgPath = Path().apply {
        addRoundRect(RoundRect(0f, 0f, canvasSize.width, canvasSize.height, CornerRadius(cornerRadius)))
    }
    clipPath(bgPath) {
        drawWoodBoard(canvasSize, woodBitmap)
    }

    val lineColor = Color(0xFF5C3D2E)
    val thinLine = 1.8f
    val thickLine = 3.2f

    // 外框 — 距最外侧网格线 5f 的包围长方形
    val frameGap = 5f
    drawLine(lineColor, Offset(marginX - frameGap, marginY - frameGap), Offset(canvasSize.width - marginX + frameGap, marginY - frameGap), thickLine)
    drawLine(lineColor, Offset(marginX - frameGap, marginY + 9 * cellH + frameGap), Offset(canvasSize.width - marginX + frameGap, marginY + 9 * cellH + frameGap), thickLine)
    drawLine(lineColor, Offset(marginX - frameGap, marginY - frameGap), Offset(marginX - frameGap, marginY + 9 * cellH + frameGap), thickLine)
    drawLine(lineColor, Offset(canvasSize.width - marginX + frameGap, marginY - frameGap), Offset(canvasSize.width - marginX + frameGap, marginY + 9 * cellH + frameGap), thickLine)

    // 横线
    for (i in 0..rows) {
        val y = marginY + i * cellH
        drawLine(
            color = lineColor,
            start = Offset(marginX, y),
            end = Offset(canvasSize.width - marginX, y),
            strokeWidth = thinLine
        )
    }

    // 竖线
    for (i in 0..cols) {
        val x = marginX + i * cellW
        if (i == 0 || i == cols) {
            // 左右边界线必须连贯 (楚河汉界不断开)
            drawLine(
                color = lineColor,
                start = Offset(x, marginY),
                end = Offset(x, marginY + 9 * cellH),
                strokeWidth = thinLine
            )
        } else {
            // 内部竖线在楚河汉界处断开
            drawLine(
                color = lineColor,
                start = Offset(x, marginY),
                end = Offset(x, marginY + 4 * cellH),
                strokeWidth = thinLine
            )
            drawLine(
                color = lineColor,
                start = Offset(x, marginY + 5 * cellH),
                end = Offset(x, marginY + 9 * cellH),
                strokeWidth = thinLine
            )
        }
    }

    // 九宫斜线
    val leftX = marginX + 3 * cellW
    val rightX = marginX + 5 * cellW
    drawLine(lineColor, Offset(leftX, marginY), Offset(rightX, marginY + 2 * cellH), thinLine)
    drawLine(lineColor, Offset(rightX, marginY), Offset(leftX, marginY + 2 * cellH), thinLine)
    val bottomY = marginY + 9 * cellH
    drawLine(lineColor, Offset(leftX, bottomY - 2 * cellH), Offset(rightX, bottomY), thinLine)
    drawLine(lineColor, Offset(rightX, bottomY - 2 * cellH), Offset(leftX, bottomY), thinLine)

    // 楚河汉界 — 位于棋盘中央河流区域
    val riverCenterY = marginY + 4.5f * cellH
    val riverFontSize = cellH * 0.55f
    drawContext.canvas.nativeCanvas.apply {
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(0x5C, 0x3D, 0x2E)
            textSize = riverFontSize
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
            isFakeBoldText = true
            letterSpacing = 0.15f
        }
        // 楚河 — 左半侧
        val leftCenterX = marginX + 2 * cellW
        val textY = riverCenterY - (paint.descent() + paint.ascent()) / 2
        drawText("楚  河", leftCenterX, textY, paint)
        // 汉界 — 右半侧
        val rightCenterX = marginX + 6 * cellW
        drawText("汉  界", rightCenterX, textY, paint)
    }

    // 炮和兵/卒的起始位置标志
    drawPositionMarkers(canvasSize, isFlipped)
}

/**
 * 绘制炮位和兵/卒位的四角传统棋盘标志
 */
private fun DrawScope.drawPositionMarkers(canvasSize: Size, isFlipped: Boolean) {
    val cols = 8
    val rows = 9
    val marginX = canvasSize.width * 0.06f
    val marginY = canvasSize.height * 0.05f
    val cellW = (canvasSize.width - 2 * marginX) / cols
    val cellH = (canvasSize.height - 2 * marginY) / rows
    val markColor = Color(0xFF5C3D2E)
    val cannonGap = minOf(cellW, cellH) * 0.07f
    val pawnGap = minOf(cellW, cellH) * 0.08f

    // 炮位: 红方(row=7, col=1,7), 黑方(row=2, col=1,7) — 四角标志
    val cannonPositions = listOf(
        Position(2, 1), Position(2, 7),  // 黑炮
        Position(7, 1), Position(7, 7)   // 红炮
    )
    for (pos in cannonPositions) {
        drawCornerMarks(pos, cellW, cellH, marginX, marginY, cannonGap, markColor, isFlipped)
    }

    // 兵/卒位: 红方(row=6, col=0,2,4,6,8), 黑方(row=3, col=0,2,4,6,8)
    // 最外侧两列(col=0,8)只画棋盘内侧一半的标线
    val pawnPositions = mutableListOf<Pair<Position, Pair<Boolean, Boolean>>>()
    for (col in 0..8 step 2) {
        val drawLeft = col != 0   // col=0 左边是棋盘外，不画
        val drawRight = col != 8  // col=8 右边是棋盘外，不画
        pawnPositions.add(Position(3, col) to (drawLeft to drawRight))
        pawnPositions.add(Position(6, col) to (drawLeft to drawRight))
    }
    for ((pos, sides) in pawnPositions) {
        drawCornerMarks(pos, cellW, cellH, marginX, marginY, pawnGap, markColor, isFlipped, drawLeft = sides.first, drawRight = sides.second)
    }
}

/**
 * 在指定位置绘制角标志。drawLeft/drawRight 控制左右两侧是否绘制
 */
private fun DrawScope.drawCornerMarks(
    pos: Position,
    cellW: Float, cellH: Float,
    marginX: Float, marginY: Float,
    gap: Float, color: Color,
    isFlipped: Boolean,
    drawLeft: Boolean = true,
    drawRight: Boolean = true
) {
    val (cx, cy) = posToPixel(pos.row, pos.col, cellW, cellH, marginX, marginY, isFlipped)
    val len = gap * 2.5f
    val strokeW = 1.8f

    if (drawLeft) {
        // 左上象限: ┘
        val topLeft = Offset(cx - gap, cy - gap)
        drawLine(color, topLeft, Offset(topLeft.x, topLeft.y - len), strokeW)
        drawLine(color, topLeft, Offset(topLeft.x - len, topLeft.y), strokeW)

        // 左下象限: ┐
        val bottomLeft = Offset(cx - gap, cy + gap)
        drawLine(color, bottomLeft, Offset(bottomLeft.x, bottomLeft.y + len), strokeW)
        drawLine(color, bottomLeft, Offset(bottomLeft.x - len, bottomLeft.y), strokeW)
    }

    if (drawRight) {
        // 右上象限: └
        val topRight = Offset(cx + gap, cy - gap)
        drawLine(color, topRight, Offset(topRight.x, topRight.y - len), strokeW)
        drawLine(color, topRight, Offset(topRight.x + len, topRight.y), strokeW)

        // 右下象限: ┌
        val bottomRight = Offset(cx + gap, cy + gap)
        drawLine(color, bottomRight, Offset(bottomRight.x, bottomRight.y + len), strokeW)
        drawLine(color, bottomRight, Offset(bottomRight.x + len, bottomRight.y), strokeW)
    }
}

private fun DrawScope.drawPieces(canvasSize: Size, state: BoardState, isFlipped: Boolean) {
    val marginX = canvasSize.width * 0.06f
    val marginY = canvasSize.height * 0.05f
    val cellW = (canvasSize.width - 2 * marginX) / 8
    val cellH = (canvasSize.height - 2 * marginY) / 9
    val pieceRadius = minOf(cellW, cellH) * 0.42f
    val shadowOffset = pieceRadius * 0.04f

    for (r in 0..9) {
        for (c in 0..8) {
            val piece = state.board[r][c]
            if (piece == Piece.EMPTY) continue

            val (px, py) = posToPixel(r, c, cellW, cellH, marginX, marginY, isFlipped)
            val isRed = Piece.isRed(piece)
            val fillColor = if (isRed) ChessRed else ChessBlack

            // 棋子阴影
            drawCircle(
                color = Color(0x40000000),
                radius = pieceRadius,
                center = Offset(px + shadowOffset, py + shadowOffset)
            )

            // 棋子实心圆
            drawCircle(
                color = fillColor,
                radius = pieceRadius,
                center = Offset(px, py)
            )
            // 外圈（稍深色）
            drawCircle(
                color = fillColor.copy(alpha = 0.7f),
                radius = pieceRadius,
                center = Offset(px, py),
                style = Stroke(width = 1.5f)
            )
            // 内圈（浅色）
            val innerColor = if (isRed) Color(0xFFF0A0A0) else Color(0xFF666666)
            drawCircle(
                color = innerColor,
                radius = pieceRadius * 0.8f,
                center = Offset(px, py),
                style = Stroke(width = 0.8f)
            )

            // 白字
            val text = Piece.cnName(piece)
            val textColor = Color.White
            drawContext.canvas.nativeCanvas.apply {
                val paint = android.graphics.Paint().apply {
                    color = android.graphics.Color.rgb(255, 255, 255)
                    textSize = pieceRadius * 1.1f
                    textAlign = android.graphics.Paint.Align.CENTER
                    isAntiAlias = true
                    isFakeBoldText = true
                }
                drawText(
                    text,
                    px,
                    py - (paint.descent() + paint.ascent()) / 2,
                    paint
                )
            }
        }
    }
}

private fun DrawScope.drawSelection(canvasSize: Size, pos: Position, isFlipped: Boolean, calibX1: Float, calibY1: Float, calibX2: Float, calibY2: Float) {
    val marginX = calibX1 * canvasSize.width
    val marginY = calibY1 * canvasSize.height
    val cellW = (calibX2 - calibX1) * canvasSize.width / 8
    val cellH = (calibY2 - calibY1) * canvasSize.height / 9
    val (px, py) = posToPixel(pos.row, pos.col, cellW, cellH, marginX, marginY, isFlipped)
    val r = minOf(cellW, cellH) * 0.48f

    drawCircle(Color(0x3000AA00), r, Offset(px, py))
    drawCircle(Color(0xFF2E7D32), r, Offset(px, py), style = Stroke(width = 2.5f))
}

private fun DrawScope.drawLegalMoveDot(canvasSize: Size, pos: Position, isFlipped: Boolean, calibX1: Float, calibY1: Float, calibX2: Float, calibY2: Float) {
    val marginX = calibX1 * canvasSize.width
    val marginY = calibY1 * canvasSize.height
    val cellW = (calibX2 - calibX1) * canvasSize.width / 8
    val cellH = (calibY2 - calibY1) * canvasSize.height / 9
    val (px, py) = posToPixel(pos.row, pos.col, cellW, cellH, marginX, marginY, isFlipped)

    drawCircle(Color(0x6000AA00), minOf(cellW, cellH) * 0.13f, Offset(px, py))
}

private fun DrawScope.drawLastMoveHighlight(canvasSize: Size, move: Move, isFlipped: Boolean, highlightColor: Color, calibX1: Float, calibY1: Float, calibX2: Float, calibY2: Float) {
    val marginX = calibX1 * canvasSize.width
    val marginY = calibY1 * canvasSize.height
    val cellW = (calibX2 - calibX1) * canvasSize.width / 8
    val cellH = (calibY2 - calibY1) * canvasSize.height / 9
    val r = minOf(cellW, cellH) * 0.48f

    // 目标位置 — 圆环（被选中的效果）
    val (toX, toY) = posToPixel(move.to.row, move.to.col, cellW, cellH, marginX, marginY, isFlipped)
    drawCircle(highlightColor.copy(alpha = 0.18f), r, Offset(toX, toY))
    drawCircle(highlightColor, r, Offset(toX, toY), style = Stroke(width = 2.5f))

    // 起始位置 — 实心圆标记
    val (fromX, fromY) = posToPixel(move.from.row, move.from.col, cellW, cellH, marginX, marginY, isFlipped)
    drawCircle(highlightColor.copy(alpha = 0.45f), r * 0.35f, Offset(fromX, fromY))
}

private fun DrawScope.drawBestMoveArrow(canvasSize: Size, move: Move, isFlipped: Boolean, arrowColor: Color, boardState: BoardState, calibX1: Float, calibY1: Float, calibX2: Float, calibY2: Float) {
    val marginX = calibX1 * canvasSize.width
    val marginY = calibY1 * canvasSize.height
    val cellW = (calibX2 - calibX1) * canvasSize.width / 8
    val cellH = (calibY2 - calibY1) * canvasSize.height / 9
    val pieceR = minOf(cellW, cellH) * 0.48f
    val isCapture = move.captured != Piece.EMPTY
    val shaftW = if (isCapture) minOf(cellW, cellH) * 0.14f else minOf(cellW, cellH) * 0.11f

    val (x1, y1) = posToPixel(move.from.row, move.from.col, cellW, cellH, marginX, marginY, isFlipped)
    val (x2, y2) = posToPixel(move.to.row, move.to.col, cellW, cellH, marginX, marginY, isFlipped)

    val from = Offset(x1, y1)
    val to = Offset(x2, y2)

    val dx = to.x - from.x
    val dy = to.y - from.y
    val dist = sqrt(dx * dx + dy * dy)
    if (dist > 0f) {
        val ux = dx / dist
        val uy = dy / dist

        // 吃子：终点停在目标棋子边缘
        val endOffset = if (isCapture) pieceR * 0.85f else pieceR * 0.15f

        // 箭头头部参数
        val arrowLen = pieceR * 0.7f
        val wing = arrowLen * 0.55f

        // 三角形尖端
        val tipXY = Offset(to.x - ux * endOffset, to.y - uy * endOffset)
        // 三角形底边中心
        val base = Offset(tipXY.x - ux * arrowLen, tipXY.y - uy * arrowLen)
        val left = Offset(base.x - uy * wing, base.y + ux * wing)
        val right = Offset(base.x + uy * wing, base.y - ux * wing)

        // 线段：从起点到三角形底边中心
        val shaftStart = Offset(from.x + ux * pieceR * 1.0f, from.y + uy * pieceR * 1.0f)
        drawLine(
            color = arrowColor,
            start = shaftStart,
            end = base,
            strokeWidth = shaftW,
            cap = StrokeCap.Butt
        )

        // 填充三角形箭头
        val arrowPath = Path().apply {
            moveTo(tipXY.x, tipXY.y)
            lineTo(left.x, left.y)
            lineTo(right.x, right.y)
            close()
        }
        drawPath(arrowPath, color = arrowColor)
    }

    // 起点圆点
    drawCircle(
        color = arrowColor,
        radius = shaftW * 0.8f,
        center = from
    )

    // 吃子：终点光圈
    if (isCapture) {
        drawCircle(
            color = arrowColor.copy(alpha = 0.3f),
            radius = pieceR * 0.55f,
            center = to
        )
    }
}

/**
 * 绘制分支箭头（参考 chinese-chess-fish 的 MULTIPV 绿色带编号箭头）
 * 在箭头中间位置显示编号数字
 */
private fun DrawScope.drawVariationArrow(canvasSize: Size, move: Move, isFlipped: Boolean, arrowColor: Color, branchIndex: Int, calibX1: Float, calibY1: Float, calibX2: Float, calibY2: Float) {
    val marginX = calibX1 * canvasSize.width
    val marginY = calibY1 * canvasSize.height
    val cellW = (calibX2 - calibX1) * canvasSize.width / 8
    val cellH = (calibY2 - calibY1) * canvasSize.height / 9
    val pieceR = minOf(cellW, cellH) * 0.48f
    val shaftW = minOf(cellW, cellH) * 0.10f

    val (x1, y1) = posToPixel(move.from.row, move.from.col, cellW, cellH, marginX, marginY, isFlipped)
    val (x2, y2) = posToPixel(move.to.row, move.to.col, cellW, cellH, marginX, marginY, isFlipped)

    val from = Offset(x1, y1)
    val to = Offset(x2, y2)

    val dx = to.x - from.x
    val dy = to.y - from.y
    val dist = sqrt(dx * dx + dy * dy)
    if (dist > 0f) {
        val ux = dx / dist
        val uy = dy / dist

        val arrowLen = pieceR * 0.65f
        val wing = arrowLen * 0.55f

        val tipXY = Offset(to.x - ux * pieceR * 0.15f, to.y - uy * pieceR * 0.15f)
        val base = Offset(tipXY.x - ux * arrowLen, tipXY.y - uy * arrowLen)
        val left = Offset(base.x - uy * wing, base.y + ux * wing)
        val right = Offset(base.x + uy * wing, base.y - ux * wing)

        val shaftStart = Offset(from.x + ux * pieceR * 1.1f, from.y + uy * pieceR * 1.1f)
        drawLine(
            color = arrowColor,
            start = shaftStart,
            end = base,
            strokeWidth = shaftW,
            cap = StrokeCap.Butt
        )

        val arrowPath = Path().apply {
            moveTo(tipXY.x, tipXY.y)
            lineTo(left.x, left.y)
            lineTo(right.x, right.y)
            close()
        }
        drawPath(arrowPath, color = arrowColor)

        // 在箭头中间位置显示编号数字
        val midX = (from.x + to.x) / 2
        val midY = (from.y + to.y) / 2
        val digitSize = pieceR * 0.7f

        drawContext.canvas.nativeCanvas.apply {
            val paint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(0x4C, 0xAF, 0x50)
                textSize = digitSize
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
                isFakeBoldText = true
            }
            drawCircle(Color.White, digitSize * 0.45f, Offset(midX, midY))
            drawText("$branchIndex", midX, midY - (paint.descent() + paint.ascent()) / 2, paint)
        }
    }

    drawCircle(
        color = arrowColor,
        radius = shaftW * 0.6f,
        center = from
    )
}

// ─── 坐标转换 ───

private fun posToPixel(r: Int, c: Int, cellW: Float, cellH: Float, marginX: Float, marginY: Float, isFlipped: Boolean): Pair<Float, Float> {
    val row = if (isFlipped) 9 - r else r
    val col = if (isFlipped) 8 - c else c
    val px = marginX + col * cellW
    val py = marginY + row * cellH
    return px to py
}

private fun pixelToPos(offset: Offset, canvasSize: Size, isFlipped: Boolean, calibX1: Float, calibY1: Float, calibX2: Float, calibY2: Float): Position? {
    val marginX = calibX1 * canvasSize.width
    val marginY = calibY1 * canvasSize.height
    val cellW = (calibX2 - calibX1) * canvasSize.width / 8
    val cellH = (calibY2 - calibY1) * canvasSize.height / 9

    if (cellW <= 0f || cellH <= 0f) return null

    val col = ((offset.x - marginX + cellW / 2) / cellW).toInt()
    val row = ((offset.y - marginY + cellH / 2) / cellH).toInt()

    if (row !in 0..9 || col !in 0..8) return null

    return if (isFlipped) Position(9 - row, 8 - col) else Position(row, col)
}

// ─── 自绘棋盘线条 ───

/**
 * 绘制棋盘线条（第6套棋盘）
 * 包含：9横线 + 10竖线 + 河界 + 九宫斜线 + 炮兵位置标记
 */
private fun DrawScope.drawBoardLines(canvasSize: Size, calibX1: Float = 0.06f, calibY1: Float = 0.05f, calibX2: Float = 0.94f, calibY2: Float = 0.95f) {
    val marginX = calibX1 * canvasSize.width
    val marginY = calibY1 * canvasSize.height
    val cellW = (calibX2 - calibX1) * canvasSize.width / 8
    val cellH = (calibY2 - calibY1) * canvasSize.height / 9

    // 百搭颜色：中性灰色，适合任何背景
    val lineColor = Color(0xFF555555)  // 深灰色
    val strokeWidth = cellW * 0.03f  // 线条粗细

    // 0. 最外层边框（双线效果）
    val outerMargin = strokeWidth * 3  // 外框偏移量
    // 上边外框
    drawLine(
        color = lineColor,
        start = Offset(marginX - outerMargin, marginY - outerMargin),
        end = Offset(marginX + 8 * cellW + outerMargin, marginY - outerMargin),
        strokeWidth = strokeWidth
    )
    // 下边外框
    drawLine(
        color = lineColor,
        start = Offset(marginX - outerMargin, marginY + 9 * cellH + outerMargin),
        end = Offset(marginX + 8 * cellW + outerMargin, marginY + 9 * cellH + outerMargin),
        strokeWidth = strokeWidth
    )
    // 左边外框
    drawLine(
        color = lineColor,
        start = Offset(marginX - outerMargin, marginY - outerMargin),
        end = Offset(marginX - outerMargin, marginY + 9 * cellH + outerMargin),
        strokeWidth = strokeWidth
    )
    // 右边外框
    drawLine(
        color = lineColor,
        start = Offset(marginX + 8 * cellW + outerMargin, marginY - outerMargin),
        end = Offset(marginX + 8 * cellW + outerMargin, marginY + 9 * cellH + outerMargin),
        strokeWidth = strokeWidth
    )

    // 1. 绘制9条横线（row 0-9）
    for (row in 0..9) {
        val y = marginY + row * cellH
        drawLine(
            color = lineColor,
            start = Offset(marginX, y),
            end = Offset(marginX + 8 * cellW, y),
            strokeWidth = strokeWidth
        )
    }

    // 2. 绘制竖线（左右各一条贯穿，中间分隔）
    // 左边竖线（col 0）
    drawLine(
        color = lineColor,
        start = Offset(marginX, marginY),
        end = Offset(marginX, marginY + 9 * cellH),
        strokeWidth = strokeWidth
    )
    // 右边竖线（col 8）
    drawLine(
        color = lineColor,
        start = Offset(marginX + 8 * cellW, marginY),
        end = Offset(marginX + 8 * cellW, marginY + 9 * cellH),
        strokeWidth = strokeWidth
    )

    // 上半部分竖线（row 0-4）
    for (col in 1..7) {
        val x = marginX + col * cellW
        drawLine(
            color = lineColor,
            start = Offset(x, marginY),
            end = Offset(x, marginY + 4 * cellH),
            strokeWidth = strokeWidth
        )
    }

    // 下半部分竖线（row 5-9）
    for (col in 1..7) {
        val x = marginX + col * cellW
        drawLine(
            color = lineColor,
            start = Offset(x, marginY + 5 * cellH),
            end = Offset(x, marginY + 9 * cellH),
            strokeWidth = strokeWidth
        )
    }

    // 3. 绘制九宫格斜线（上方 row 0-2，col 3-5）
    // 上方九宫左斜线
    drawLine(
        color = lineColor,
        start = Offset(marginX + 3 * cellW, marginY),
        end = Offset(marginX + 5 * cellW, marginY + 2 * cellH),
        strokeWidth = strokeWidth
    )
    // 上方九宫右斜线
    drawLine(
        color = lineColor,
        start = Offset(marginX + 5 * cellW, marginY),
        end = Offset(marginX + 3 * cellW, marginY + 2 * cellH),
        strokeWidth = strokeWidth
    )

    // 下方九宫左斜线（row 7-9，col 3-5）
    drawLine(
        color = lineColor,
        start = Offset(marginX + 3 * cellW, marginY + 7 * cellH),
        end = Offset(marginX + 5 * cellW, marginY + 9 * cellH),
        strokeWidth = strokeWidth
    )
    // 下方九宫右斜线
    drawLine(
        color = lineColor,
        start = Offset(marginX + 5 * cellW, marginY + 7 * cellH),
        end = Offset(marginX + 3 * cellW, marginY + 9 * cellH),
        strokeWidth = strokeWidth
    )

    // 4. 绘制炮和兵位置标记（小十字或圆点）
    // 炮位置：row 2, col 1,7 和 row 7, col 1,7
    // 兵位置：row 3, col 0,2,4,6,8 和 row 6, col 0,2,4,6,8
    val markerSize = cellW * 0.08f
    val markerGap = cellW * 0.04f

    // 炮位置标记
    val cannonPositions = listOf(
        Pair(2, 1), Pair(2, 7), Pair(7, 1), Pair(7, 7)
    )
    for ((row, col) in cannonPositions) {
        val cx = marginX + col * cellW
        val cy = marginY + row * cellH
        drawPositionMarker(cx, cy, markerSize, markerGap, lineColor, strokeWidth)
    }

    // 兵/卒位置标记
    val pawnPositions = listOf(
        Pair(3, 0), Pair(3, 2), Pair(3, 4), Pair(3, 6), Pair(3, 8),
        Pair(6, 0), Pair(6, 2), Pair(6, 4), Pair(6, 6), Pair(6, 8)
    )
    for ((row, col) in pawnPositions) {
        val cx = marginX + col * cellW
        val cy = marginY + row * cellH
        // 边线位置的兵只画一侧标记
        if (col == 0) {
            drawHalfMarker(cx, cy, markerSize, markerGap, lineColor, strokeWidth, isLeft = false)
        } else if (col == 8) {
            drawHalfMarker(cx, cy, markerSize, markerGap, lineColor, strokeWidth, isLeft = true)
        } else {
            drawPositionMarker(cx, cy, markerSize, markerGap, lineColor, strokeWidth)
        }
    }
}

/**
 * 绘制位置标记（四角小折线）
 */
private fun DrawScope.drawPositionMarker(cx: Float, cy: Float, size: Float, gap: Float, color: Color, strokeWidth: Float) {
    // 左上
    drawLine(color, Offset(cx - gap, cy - gap - size), Offset(cx - gap, cy - gap), strokeWidth)
    drawLine(color, Offset(cx - gap - size, cy - gap), Offset(cx - gap, cy - gap), strokeWidth)
    // 右上
    drawLine(color, Offset(cx + gap, cy - gap - size), Offset(cx + gap, cy - gap), strokeWidth)
    drawLine(color, Offset(cx + gap + size, cy - gap), Offset(cx + gap, cy - gap), strokeWidth)
    // 左下
    drawLine(color, Offset(cx - gap, cy + gap), Offset(cx - gap, cy + gap + size), strokeWidth)
    drawLine(color, Offset(cx - gap - size, cy + gap), Offset(cx - gap, cy + gap), strokeWidth)
    // 右下
    drawLine(color, Offset(cx + gap, cy + gap), Offset(cx + gap, cy + gap + size), strokeWidth)
    drawLine(color, Offset(cx + gap + size, cy + gap), Offset(cx + gap, cy + gap), strokeWidth)
}

/**
 * 绘制半边位置标记（用于边线位置）
 */
private fun DrawScope.drawHalfMarker(cx: Float, cy: Float, size: Float, gap: Float, color: Color, strokeWidth: Float, isLeft: Boolean) {
    if (isLeft) {
        // 左侧标记
        drawLine(color, Offset(cx - gap, cy - gap - size), Offset(cx - gap, cy - gap), strokeWidth)
        drawLine(color, Offset(cx - gap - size, cy - gap), Offset(cx - gap, cy - gap), strokeWidth)
        drawLine(color, Offset(cx - gap, cy + gap), Offset(cx - gap, cy + gap + size), strokeWidth)
        drawLine(color, Offset(cx - gap - size, cy + gap), Offset(cx - gap, cy + gap), strokeWidth)
    } else {
        // 右侧标记
        drawLine(color, Offset(cx + gap, cy - gap - size), Offset(cx + gap, cy - gap), strokeWidth)
        drawLine(color, Offset(cx + gap + size, cy - gap), Offset(cx + gap, cy - gap), strokeWidth)
        drawLine(color, Offset(cx + gap, cy + gap), Offset(cx + gap, cy + gap + size), strokeWidth)
        drawLine(color, Offset(cx + gap + size, cy + gap), Offset(cx + gap, cy + gap), strokeWidth)
    }
}

/**
 * 绘制校准十字星
 * @param canvasSize 画布尺寸
 * @param normX 归一化X坐标 (0~1)
 * @param normY 归一化Y坐标 (0~1)
 * @param color 十字星颜色
 */
private fun DrawScope.drawCalibCrosshair(canvasSize: Size, normX: Float, normY: Float, color: Color) {
    val cx = normX * canvasSize.width
    val cy = normY * canvasSize.height
    val armLen = minOf(canvasSize.width, canvasSize.height) * 0.04f
    val strokeW = 3f
    val circleR = minOf(canvasSize.width, canvasSize.height) * 0.018f

    // 横线
    drawLine(color, Offset(cx - armLen, cy), Offset(cx + armLen, cy), strokeW)
    // 竖线
    drawLine(color, Offset(cx, cy - armLen), Offset(cx, cy + armLen), strokeW)
    // 外圈
    drawCircle(color, circleR, Offset(cx, cy), style = Stroke(width = 2.5f))
    // 中心点
    drawCircle(color, circleR * 0.25f, Offset(cx, cy))
}
