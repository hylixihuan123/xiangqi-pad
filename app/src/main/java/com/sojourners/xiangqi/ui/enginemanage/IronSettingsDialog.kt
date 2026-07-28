package com.sojourners.xiangqi.ui.enginemanage

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Piece
import com.sojourners.xiangqi.model.Position
import com.sojourners.xiangqi.ui.board.ChessBoardView
import com.sojourners.xiangqi.ui.theme.ChessBlack
import com.sojourners.xiangqi.ui.theme.ChessRed
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private data class IronPreset(
    val name: String,
    val activeKey: String,
    val coords: String,
    val pieces: List<Char>,
    val isBuiltin: Boolean = true
)

private val IRON_PRESETS = listOf(
    IronPreset("不铁子", "", "", emptyList()),
    IronPreset("一九铁兵", "c", "a4a5i4i5", listOf(Piece.RED_PAWN, Piece.BLACK_PAWN, Piece.RED_PAWN, Piece.BLACK_PAWN)),
    IronPreset("三七铁兵", "a", "g4c5", listOf(Piece.RED_PAWN, Piece.BLACK_PAWN)),
    IronPreset("三七铁兵×4", "b", "g4c5c4g5", listOf(Piece.RED_PAWN, Piece.BLACK_PAWN, Piece.RED_PAWN, Piece.BLACK_PAWN)),
    IronPreset("铁中兵", "d", "e4e5", listOf(Piece.RED_PAWN, Piece.BLACK_PAWN)),
    IronPreset("铁将", "f", "e0e9", listOf(Piece.RED_KING, Piece.BLACK_KING)),
    IronPreset("铁象", "g", "c0c9g0g9", listOf(Piece.RED_ELEPHANT, Piece.BLACK_ELEPHANT, Piece.RED_ELEPHANT, Piece.BLACK_ELEPHANT))
)

private fun ucciToRowCol(ucci: String, index: Int): Pair<Int, Int> {
    val letter = ucci[index * 2]
    val digit = ucci[index * 2 + 1]
    val col = letter - 'a'
    val row = 9 - (digit - '0')
    return row to col
}

private fun rowColToUcci(row: Int, col: Int): String {
    val letter = ('a' + col)
    val digit = ('0' + (9 - row))
    return "$letter$digit"
}

private fun boardToCoords(board: Array<CharArray>): Pair<String, List<Char>> {
    val sb = StringBuilder()
    val pieces = mutableListOf<Char>()
    for (row in 0 until 10) {
        for (col in 0 until 9) {
            val p = board[row][col]
            if (p != Piece.EMPTY) {
                sb.append(rowColToUcci(row, col))
                pieces.add(p)
            }
        }
    }
    return sb.toString() to pieces
}

private fun applyPreset(preset: IronPreset): Array<CharArray> {
    val board = Array(10) { CharArray(9) { Piece.EMPTY } }
    val pairs = preset.coords.length / 2
    for (i in 0 until pairs) {
        val (row, col) = ucciToRowCol(preset.coords, i)
        if (row in 0..9 && col in 0..8 && i < preset.pieces.size) {
            board[row][col] = preset.pieces[i]
        }
    }
    return board
}

private fun boardToMap(board: Array<CharArray>): Map<String, Char> {
    val map = mutableMapOf<String, Char>()
    for (row in 0 until 10) {
        for (col in 0 until 9) {
            val p = board[row][col]
            if (p != Piece.EMPTY) {
                map[rowColToUcci(row, col)] = p
            }
        }
    }
    return map
}

private fun presetToMap(preset: IronPreset): Map<String, Char> {
    val map = mutableMapOf<String, Char>()
    val pairs = preset.coords.length / 2
    for (i in 0 until pairs) {
        val (row, col) = ucciToRowCol(preset.coords, i)
        if (row in 0..9 && col in 0..8 && i < preset.pieces.size) {
            map[rowColToUcci(row, col)] = preset.pieces[i]
        }
    }
    return map
}

private fun matchPreset(board: Array<CharArray>, allPresets: List<IronPreset>): IronPreset? {
    val boardMap = boardToMap(board)
    if (boardMap.isEmpty()) return allPresets.firstOrNull { it.activeKey.isEmpty() }
    for (preset in allPresets) {
        if (presetToMap(preset) == boardMap) return preset
    }
    return null
}

private fun parseIronActive(content: String): String {
    val lines = content.lines().filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("//") }
    for (line in lines) {
        val idx = line.indexOf('=')
        if (idx <= 0) continue
        val k = line.substring(0, idx).trim()
        val v = line.substring(idx + 1).trim()
        if (k == "active") return v
    }
    return ""
}

private fun loadUserPresets(jsonFile: File): List<IronPreset> {
    if (!jsonFile.exists()) return emptyList()
    return try {
        val json = JSONObject(jsonFile.readText())
        val arr = json.optJSONArray("presets") ?: return emptyList()
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            val coords = obj.optString("coords", "")
            val piecesArr = obj.optJSONArray("pieces") ?: JSONArray()
            val pieces = (0 until piecesArr.length()).map { j -> piecesArr.getString(j)[0] }
            IronPreset(
                name = obj.optString("name", "方案"),
                activeKey = obj.optString("key", ""),
                coords = coords,
                pieces = pieces,
                isBuiltin = false
            )
        }
    } catch (e: Exception) { emptyList() }
}

private fun saveUserPresetsJson(jsonFile: File, userPresets: List<IronPreset>) {
    val json = JSONObject()
    val arr = JSONArray()
    userPresets.forEach { preset ->
        val obj = JSONObject()
        obj.put("name", preset.name)
        obj.put("key", preset.activeKey)
        obj.put("coords", preset.coords)
        val piecesArr = JSONArray()
        preset.pieces.forEach { piecesArr.put(it.toString()) }
        obj.put("pieces", piecesArr)
        arr.put(obj)
    }
    json.put("presets", arr)
    jsonFile.parentFile?.mkdirs()
    jsonFile.writeText(json.toString())
}

private fun validatePiecePositions(board: Array<CharArray>): List<String> {
    val errors = mutableListOf<String>()
    for (row in 0 until 10) {
        for (col in 0 until 9) {
            val p = board[row][col]
            if (p == Piece.EMPTY) continue
            when (p) {
                Piece.RED_ELEPHANT -> {
                    if (row < 5) errors.add("红相在${rowColToUcci(row, col)}，象不能过河")
                    if (col % 2 != 0) errors.add("红相在${rowColToUcci(row, col)}，象只能在偶数列")
                }
                Piece.RED_ADVISOR -> {
                    if (row < 7 || row > 9 || col < 3 || col > 5)
                        errors.add("红仕在${rowColToUcci(row, col)}，仕只能在九宫内")
                }
                Piece.RED_KING -> {
                    if (row < 7 || row > 9 || col < 3 || col > 5)
                        errors.add("红帅在${rowColToUcci(row, col)}，帅只能在九宫内")
                }
                Piece.BLACK_ELEPHANT -> {
                    if (row > 4) errors.add("黑象在${rowColToUcci(row, col)}，象不能过河")
                    if (col % 2 != 0) errors.add("黑象在${rowColToUcci(row, col)}，象只能在偶数列")
                }
                Piece.BLACK_ADVISOR -> {
                    if (row > 2 || col < 3 || col > 5)
                        errors.add("黑士在${rowColToUcci(row, col)}，士只能在九宫内")
                }
                Piece.BLACK_KING -> {
                    if (row > 2 || col < 3 || col > 5)
                        errors.add("黑将在${rowColToUcci(row, col)}，将只能在九宫内")
                }
            }
        }
    }
    return errors
}

private fun saveIronTxt(ironFile: File, board: Array<CharArray>, userPresets: List<IronPreset>) {
    val boardMap = boardToMap(board)
    val sb = StringBuilder()
    sb.append("# 铁子引擎配置\n")
    sb.append("# 由极简象棋自动生成\n\n")

    if (boardMap.isEmpty()) {
        sb.append("active=\n\n")
    } else {
        val allPresets = IRON_PRESETS + userPresets
        val matchedPreset = allPresets.firstOrNull { presetToMap(it) == boardMap }
        val activeKey = matchedPreset?.activeKey ?: "z"
        sb.append("active=$activeKey\n\n")
        if (matchedPreset == null) {
            val (coords, _) = boardToCoords(board)
            sb.append("z=$coords\n")
        }
    }

    sb.append("# 预设方案\n")
    IRON_PRESETS.filter { it.activeKey.isNotEmpty() }.forEach { preset ->
        sb.append("${preset.activeKey}=${preset.coords}\n")
    }

    if (userPresets.isNotEmpty()) {
        sb.append("\n# 用户方案\n")
        userPresets.forEach { preset ->
            sb.append("${preset.activeKey}=${preset.coords}\n")
        }
    }

    ironFile.parentFile?.mkdirs()
    ironFile.writeText(sb.toString())
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IronSettingsDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val ironFile = remember { File(context.filesDir, "engine/iron.txt") }
    val userPresetsFile = remember { File(context.filesDir, "engine/iron_user_presets.json") }
    val userPresetsFromJson = remember { loadUserPresets(userPresetsFile) }

    val initialBoard = remember {
        val b = Array(10) { CharArray(9) { Piece.EMPTY } }
        if (ironFile.exists()) {
            val content = ironFile.readText()
            val active = parseIronActive(content)
            if (active.isNotEmpty()) {
                val builtinMatch = IRON_PRESETS.find { it.activeKey == active }
                if (builtinMatch != null) {
                    val presetBoard = applyPreset(builtinMatch)
                    for (r in 0..9) for (c in 0..8) b[r][c] = presetBoard[r][c]
                } else {
                    val userMatch = userPresetsFromJson.find { it.activeKey == active }
                    if (userMatch != null) {
                        val presetBoard = applyPreset(userMatch)
                        for (r in 0..9) for (c in 0..8) b[r][c] = presetBoard[r][c]
                    }
                }
            }
        }
        b
    }

    var boardState by remember { mutableStateOf(BoardState.initial().copy(board = initialBoard)) }
    var selectedPiece by remember { mutableStateOf(Piece.RED_PAWN) }
    var userPresets by remember { mutableStateOf(userPresetsFromJson) }
    val allPresets = remember(userPresets) { IRON_PRESETS + userPresets }
    val currentPreset = remember(boardState, allPresets) { matchPreset(boardState.board, allPresets) }

    var showConfirmDialog by remember { mutableStateOf(false) }
    var showMaxPresetsDialog by remember { mutableStateOf(false) }
    var invalidPositions by remember { mutableStateOf<List<String>>(emptyList()) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 标题栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("铁子设置", style = MaterialTheme.typography.titleMedium)
                    Row {
                        // 保存为用户方案
                        IconButton(onClick = {
                            val (coords, pieces) = boardToCoords(boardState.board)
                            if (coords.isNotEmpty()) {
                                val errors = validatePiecePositions(boardState.board)
                                if (errors.isNotEmpty()) {
                                    invalidPositions = errors
                                } else {
                                    val exists = allPresets.any { it.coords == coords && it.pieces == pieces }
                                    if (!exists) {
                                        if (userPresets.size >= 6) {
                                            showMaxPresetsDialog = true
                                        } else {
                                            val nextNum = userPresets.size + 1
                                            val key = "u$nextNum"
                                            userPresets = userPresets + IronPreset("方案$nextNum", key, coords, pieces, isBuiltin = false)
                                        }
                                    }
                                }
                            }
                        }) {
                            Icon(Icons.Default.Save, contentDescription = "保存方案",
                                tint = MaterialTheme.colorScheme.tertiary)
                        }
                        // 删除当前用户方案
                        IconButton(
                            onClick = {
                                val matched = currentPreset
                                if (matched != null && !matched.isBuiltin) {
                                    userPresets = userPresets.filter { it.activeKey != matched.activeKey }
                                    userPresets = userPresets.mapIndexed { idx, p ->
                                        p.copy(name = "方案${idx + 1}", activeKey = "u${idx + 1}")
                                    }
                                    boardState = boardState.copy(board = Array(10) { CharArray(9) { Piece.EMPTY } })
                                }
                            },
                            enabled = currentPreset != null && !currentPreset.isBuiltin
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "删除方案",
                                tint = if (currentPreset != null && !currentPreset.isBuiltin)
                                    MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f))
                        }
                        // 完成
                        IconButton(onClick = {
                            val errors = validatePiecePositions(boardState.board)
                            if (errors.isNotEmpty()) {
                                invalidPositions = errors
                            } else {
                                showConfirmDialog = true
                            }
                        }) {
                            Icon(Icons.Default.Done, contentDescription = "完成",
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 棋盘
                ChessBoardView(
                    boardState = boardState,
                    isEditMode = true,
                    editPiece = selectedPiece,
                    onEditClick = { pos: Position ->
                        val newBoard = Array(10) { row -> boardState.board[row].copyOf() }
                        val current = newBoard[pos.row][pos.col]
                        newBoard[pos.row][pos.col] = if (current == selectedPiece) Piece.EMPTY else selectedPiece
                        boardState = boardState.copy(board = newBoard)
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 快捷方案
                Text("快捷方案", style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    allPresets.forEach { preset ->
                        IronPresetChip(
                            label = preset.name,
                            isSelected = currentPreset?.name == preset.name,
                            enabled = true,
                            onClick = {
                                boardState = boardState.copy(board = applyPreset(preset))
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 手动编辑
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))
                Text("手动编辑", style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditPieceChip('K', "帅", ChessRed, selectedPiece) { selectedPiece = it }
                    EditPieceChip('A', "仕", ChessRed, selectedPiece) { selectedPiece = it }
                    EditPieceChip('B', "相", ChessRed, selectedPiece) { selectedPiece = it }
                    EditPieceChip('R', "车", ChessRed, selectedPiece) { selectedPiece = it }
                    EditPieceChip('N', "马", ChessRed, selectedPiece) { selectedPiece = it }
                    EditPieceChip('C', "炮", ChessRed, selectedPiece) { selectedPiece = it }
                    EditPieceChip('P', "兵", ChessRed, selectedPiece) { selectedPiece = it }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditPieceChip('k', "将", ChessBlack, selectedPiece) { selectedPiece = it }
                    EditPieceChip('a', "士", ChessBlack, selectedPiece) { selectedPiece = it }
                    EditPieceChip('b', "象", ChessBlack, selectedPiece) { selectedPiece = it }
                    EditPieceChip('r', "车", ChessBlack, selectedPiece) { selectedPiece = it }
                    EditPieceChip('n', "马", ChessBlack, selectedPiece) { selectedPiece = it }
                    EditPieceChip('c', "炮", ChessBlack, selectedPiece) { selectedPiece = it }
                    EditPieceChip('p', "卒", ChessBlack, selectedPiece) { selectedPiece = it }
                }
            }
        }
    }

    // 完成确认对话框
    if (showConfirmDialog) {
        val schemeName = currentPreset?.name ?: "自定义方案"
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("铁子设置") },
            text = { Text("当前选择方案：$schemeName\n\n确认保存并关闭？") },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmDialog = false
                    saveIronTxt(ironFile, boardState.board, userPresets)
                    saveUserPresetsJson(userPresetsFile, userPresets)
                    onDismiss()
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) { Text("取消") }
            }
        )
    }

    // 方案上限提示
    if (showMaxPresetsDialog) {
        AlertDialog(
            onDismissRequest = { showMaxPresetsDialog = false },
            title = { Text("提示") },
            text = { Text("用户自定义方案最多6个，请先删除不再使用的方案。") },
            confirmButton = {
                TextButton(onClick = { showMaxPresetsDialog = false }) { Text("确定") }
            }
        )
    }

    // 棋子位置不合法提示
    if (invalidPositions.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { invalidPositions = emptyList() },
            title = { Text("棋子位置不合法") },
            text = {
                Column {
                    Text("以下棋子位置不合法，请修正后再保存：")
                    Spacer(modifier = Modifier.height(8.dp))
                    invalidPositions.forEach { msg ->
                        Text("• $msg", fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("象不过河、士将不出九宫。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = { invalidPositions = emptyList() }) { Text("确定") }
            }
        )
    }
}

@Composable
private fun IronPresetChip(
    label: String,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val bgColor = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val borderColor = when {
        !enabled -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
        isSelected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val textColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        isSelected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .border(
                width = if (isSelected && enabled) 1.5.dp else 0.5.dp,
                color = borderColor,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(enabled = enabled) { onClick() }
    ) {
        Box(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (isSelected && enabled) FontWeight.Bold else FontWeight.Normal,
                color = textColor,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun EditPieceChip(
    piece: Char,
    name: String,
    fillColor: Color,
    selectedPiece: Char,
    onSelect: (Char) -> Unit
) {
    val isSelected = selectedPiece == piece
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(fillColor, CircleShape)
            .border(
                width = if (isSelected) 3.dp else 0.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = CircleShape
            )
            .clickable { onSelect(piece) },
        contentAlignment = Alignment.Center
    ) {
        Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}
