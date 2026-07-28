package com.sojourners.xiangqi.ui.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.MoveGenerator
import com.sojourners.xiangqi.model.MoveNotation
import com.sojourners.xiangqi.model.Position

/**
 * 手动着法输入面板 — 显示在悬浮窗中
 * 用户选择 from 和 to 位置来输入对方着法
 */
@Composable
fun ManualMoveInputPanel(
    boardState: BoardState,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit
) {
    var fromPos by remember { mutableStateOf<Position?>(null) }
    var toPos by remember { mutableStateOf<Position?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val legalMoves = remember(boardState) {
        MoveGenerator.generateLegalMoves(boardState.board, boardState.redGo)
    }

    // 根据选中的 from 过滤可用的 to 位置
    val candidateToPositions = remember(fromPos, legalMoves) {
        if (fromPos == null) emptySet()
        else legalMoves.filter { it.from == fromPos }.map { it.to }.toSet()
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xEE1A1A2E),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "输入对手着法",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFFFD700)
            )

            Spacer(modifier = Modifier.height(4.dp))

            // 步骤提示
            val stepText = when {
                fromPos == null -> "点击起点"
                toPos == null -> "点击终点"
                else -> "确认着法"
            }
            Text(stepText, fontSize = 10.sp, color = Color(0xFFAAAAAA))

            Spacer(modifier = Modifier.height(4.dp))

            // 10x9 迷你棋盘网格
            for (row in 0 until 10) {
                Row(horizontalArrangement = Arrangement.Center) {
                    for (col in 0 until 9) {
                        val pos = Position(row, col)
                        val piece = boardState[pos]
                        val isFrom = fromPos == pos
                        val isTo = toPos == pos
                        val isCandidateTo = pos in candidateToPositions
                        val isCandidateFrom = fromPos == null &&
                                legalMoves.any { it.from == pos }

                        val bgColor = when {
                            isFrom -> Color(0xFF4CAF50)
                            isTo -> Color(0xFFFF9800)
                            isCandidateTo -> Color(0x44FF9800)
                            isCandidateFrom -> Color(0x444CAF50)
                            else -> if ((row + col) % 2 == 0) Color(0xFFC8A96E) else Color(0xFF7B5B3A)
                        }

                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .padding(1.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(bgColor)
                                .then(
                                    if (isCandidateFrom || isCandidateTo) {
                                        Modifier.border(
                                            1.dp,
                                            if (isCandidateFrom) Color(0xFF4CAF50) else Color(0xFFFF9800),
                                            RoundedCornerShape(2.dp)
                                        )
                                    } else Modifier
                                )
                                .clickable {
                                    when {
                                        fromPos == null -> {
                                            if (isCandidateFrom) fromPos = pos
                                        }
                                        toPos == null -> {
                                            if (isCandidateTo) toPos = pos
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (piece != ' ') {
                                val isRed = piece in "RNBAKCP"
                                Text(
                                    piece.toString(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRed) Color(0xFFE74C3C) else Color(0xFF1A1A1A),
                                    fontFamily = FontFamily.Serif,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // 显示选中的着法
            if (fromPos != null && toPos != null) {
                val move = Move(fromPos!!, toPos!!, boardState[fromPos!!])
                val chinese = move.toChineseNotation(boardState)
                Text(
                    chinese,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFFD700)
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            // 错误提示
            if (errorMsg != null) {
                Text(errorMsg!!, fontSize = 10.sp, color = Color(0xFFE74C3C))
                Spacer(modifier = Modifier.height(4.dp))
            }

            // 按钮行
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCancel) {
                    Text("取消", fontSize = 11.sp, color = Color(0xFFAAAAAA))
                }
                TextButton(
                    onClick = {
                        if (fromPos != null) fromPos = null; toPos = null; errorMsg = null
                    }
                ) {
                    Text("重选", fontSize = 11.sp, color = Color(0xFFAAAAAA))
                }
                TextButton(
                    onClick = {
                        if (fromPos != null && toPos != null) {
                            val move = Move(fromPos!!, toPos!!, boardState[fromPos!!])
                            if (move in legalMoves) {
                                onSubmit(move.toUcci())
                            } else {
                                errorMsg = "此着法不合法"
                            }
                        }
                    },
                    enabled = fromPos != null && toPos != null
                ) {
                    Text(
                        "确认",
                        fontSize = 11.sp,
                        color = if (fromPos != null && toPos != null) Color(0xFF4CAF50) else Color(0xFF555555)
                    )
                }
            }
        }
    }
}
