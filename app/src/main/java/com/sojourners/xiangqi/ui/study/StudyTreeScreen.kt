package com.sojourners.xiangqi.ui.study

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.ThinkData
import com.sojourners.xiangqi.ui.board.ChessBoardView
import com.sojourners.xiangqi.ui.theme.BuiltInBackgrounds
import com.sojourners.xiangqi.ui.common.FilePickerDialog
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyTreeScreen(
    recordId: Long = 0,
    onBack: () -> Unit,
    onBackHome: () -> Unit,
    onNavigateToManualList: (String) -> Unit = {},
    viewModel: StudyTreeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = viewModel.getSettingsManager()
    val context = LocalContext.current

    // 文件选择器状态（用于从外部存储导入）
    var showFilePicker by remember { mutableStateOf(false) }
    var showOpenDialog by remember { mutableStateOf(false) }
    var showCommentDialog by remember { mutableStateOf(false) }
    var showViewDialog by remember { mutableStateOf(false) }
    var showMarkDialog by remember { mutableStateOf(false) }
    var showDeleteBranchDialog by remember { mutableStateOf(false) }
    var showTitle by remember { mutableStateOf(true) }
    var showMoveHint by remember { mutableStateOf(settings.showHint) }
    var showMoveStep by remember { mutableStateOf(true) }
    var showFullComment by remember { mutableStateOf(false) }
    val commentScrollState = rememberScrollState()
    var loadStatus by remember { mutableStateOf<String?>(null) }

    // 获取背景设置
    val backgroundId = settings.backgroundId
    val backgroundOpacity = settings.backgroundOpacity
    val userBackgrounds = settings.userBackgrounds

    val leaveStudyTree = {
        viewModel.cleanupBeforeLeaving()
        onBack()
    }
    val leaveStudyTreeHome = {
        viewModel.cleanupBeforeLeaving()
        onBackHome()
    }

    BackHandler(onBack = leaveStudyTree)

    DisposableEffect(Unit) {
        onDispose { viewModel.cleanupBeforeLeaving() }
    }

    // 获取背景路径
    val userBg = userBackgrounds.find { it.id == backgroundId }
    val bgModel = if (userBg != null) {
        "file://${userBg.path}/background.png"  // 用户背景
    } else {
        val assetsPath = BuiltInBackgrounds.getBackgroundPath(backgroundId)
        if (assetsPath.isNotEmpty()) {
            "file:///android_asset/$assetsPath"  // 内置背景
        } else null
    }

    LaunchedEffect(uiState.currentComment) {
        showFullComment = false
        commentScrollState.scrollTo(0)
    }

    LaunchedEffect(recordId) {
        if (recordId > 0) viewModel.loadRecord(recordId)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 背景层
        if (bgModel != null) {
            AsyncImage(
                model = bgModel,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().alpha(backgroundOpacity),
                contentScale = ContentScale.Crop
            )
        }

        Column(
            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部空白区域：分析时显示引擎思考信息，非分析时显示当前节点注解（距顶端40dp，距棋盘40dp）
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 24.dp, bottom = 24.dp)
            ) {
                if (uiState.isAnalyzing && uiState.thinkData != null) {
                    EngineInfoBar(uiState.thinkData!!, uiState.boardState, Color(settings.panelFontColor))
                } else if (uiState.isAnalyzing) {
                    Text(
                        text = uiState.statusMessage ?: "分析中...",
                        modifier = Modifier.align(Alignment.Center),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                } else if (uiState.currentComment.isNotEmpty()) {
                    Text(
                        text = uiState.currentComment,
                        modifier = Modifier
                            .align(if (showFullComment) Alignment.TopCenter else Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .then(if (showFullComment) Modifier.verticalScroll(commentScrollState) else Modifier)
                            .clickable { showFullComment = !showFullComment },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(settings.panelFontColor),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = if (showFullComment) Int.MAX_VALUE else 5,
                        overflow = if (showFullComment) TextOverflow.Visible else TextOverflow.Ellipsis
                    )
                }
            }

            // 棋盘上方：棋谱标题（一行）
            if (showTitle && uiState.title.isNotEmpty()) {
                Text(
                    text = uiState.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // 棋盘（使用Box让变招栏覆盖在下方，不影响棋盘位置）
            if (!uiState.isLoaded) {
                CircularProgressIndicator()
            } else {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val boardSkin = settings.userBoardSkins.find { it.id == settings.boardThemeId }
                        val calib = boardSkin ?: viewModel.getBuiltinBoardCalib(settings.boardThemeId)
                        ChessBoardView(
                            boardState = uiState.boardState,
                            selectedPos = uiState.selectedPos,
                            legalMoves = uiState.legalMoves,
                            lastMove = uiState.lastMove,
                            bestMoveRed = if (showMoveHint) uiState.bestMoveRed else null,
                            bestMoveBlack = if (showMoveHint) uiState.bestMoveBlack else null,
                            redArrowColor = settings.redArrowColor,
                            blackArrowColor = settings.blackArrowColor,
                            moveHighlightColor = settings.moveHighlightColor,
                            arrowOpacity = settings.arrowOpacity,
                            isFlipped = uiState.isFlipped,
                            variationMoves = uiState.variationMoves,
                            modifier = Modifier.fillMaxWidth(),
                            onSquareClick = { pos -> viewModel.onSquareClick(pos.row, pos.col) },
                            boardThemeId = settings.boardThemeId,
                            pieceThemeId = settings.pieceThemeId,
                            pieceScale = settings.pieceScale,
                            pieceOffset = Pair(settings.pieceOffsetX, settings.pieceOffsetY),
                            boardOpacity = settings.boardOpacity,
                            userBoardSkins = settings.userBoardSkins,
                            userPieceSkins = settings.userPieceSkins,
                            cornerRadius = settings.boardCornerRadius.dp,
                            calibX1 = calib.calibX1,
                            calibY1 = calib.calibY1,
                            calibX2 = calib.calibX2,
                            calibY2 = calib.calibY2
                        )
                    }

                    // 分支选择栏覆盖在棋盘下方（不影响棋盘位置）
                    if (uiState.variationLabels.size > 1) {
                        Column(
                            modifier = Modifier.align(Alignment.BottomCenter).offset(y = 50.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            VariationBar(
                                labels = uiState.variationLabels,
                                isRedTurn = uiState.boardState.redGo,
                                currentBranchIndex = uiState.currentBranchIndex,
                                onSelect = viewModel::selectBranch
                            )
                        }
                    }

                    // 棋盘右下角：棋步计数（当前步/总步数），仅文字无背景
                    if (showMoveStep) {
                        val moveStepText = "${uiState.currentDepth}/${uiState.totalMainLineMoves}"
                        Text(
                            text = moveStepText,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = (-8).dp, y = 35.dp),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color.Black,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // 棋盘与按钮间隔：40dp
            Spacer(modifier = Modifier.height(40.dp))

            // 按钮面板（底部）
            StudyButtonPanel(
                onOpen = { showOpenDialog = true },
                onGoToStart = viewModel::goToStart,
                onGoBack = viewModel::goBack,
                onGoForward = viewModel::goForward,
                onGoToEnd = viewModel::goToEnd,
                onSwitch = viewModel::toggleSwitchMode,
                buttonMode = uiState.buttonMode,
                onPrevRecord = viewModel::prevRecord,
                onNextRecord = viewModel::nextRecord,
                onComment = { showCommentDialog = true },
                onView = { showViewDialog = true },
                onMark = { showMarkDialog = true },
                onAnalyze = viewModel::toggleEngineAnalysis,
                onPrevBranch = viewModel::prevBranch,
                onNextBranch = viewModel::nextBranch,
                onDeleteBranch = { showDeleteBranchDialog = true },
                onFlip = viewModel::toggleFlip,
                onAutoPlay = viewModel::toggleAutoPlay,
                isAutoPlaying = uiState.isAutoPlaying,
                onBackHome = leaveStudyTreeHome
            )
        }

        // 状态消息提示
        if (uiState.statusMessage != null) {
            Snackbar(
                modifier = Modifier.padding(16.dp),
                action = {
                    TextButton(onClick = viewModel::clearStatusMessage) {
                        Text("关闭")
                    }
                }
            ) {
                Text(uiState.statusMessage!!)
            }
        }

        if (showCommentDialog) {
            var commentText by remember(uiState.currentComment) { mutableStateOf(uiState.currentComment) }
            AlertDialog(
                onDismissRequest = { showCommentDialog = false },
                text = {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = commentText,
                            onValueChange = { commentText = it },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 8
                        )
                        // 关闭按钮覆盖在文本框右下角
                        IconButton(
                            onClick = { showCommentDialog = false },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(32.dp)
                                .padding(4.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "关闭",
                                modifier = Modifier.size(18.dp),
                                tint = Color.Black.copy(alpha = 0.5f)
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.updateComment(commentText)
                        showCommentDialog = false
                    }) { Text("保存") }
                },
                dismissButton = {
                    TextButton(onClick = { showCommentDialog = false }) { Text("取消") }
                }
            )
        }

        if (showDeleteBranchDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteBranchDialog = false },
                title = { Text("删除分支") },
                text = { Text("确定删除从当前棋步开始的后续所有棋步吗？") },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.deleteCurrentBranch()
                        showDeleteBranchDialog = false
                    }) { Text("删除") }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteBranchDialog = false }) { Text("取消") }
                }
            )
        }

        if (showViewDialog) {
            AlertDialog(
                onDismissRequest = { showViewDialog = false },
                title = { Text("视图") },
                text = {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("标题")
                            Checkbox(checked = showTitle, onCheckedChange = { showTitle = it })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("棋步提示")
                            Checkbox(checked = showMoveHint, onCheckedChange = {
                                showMoveHint = it
                                settings.showHint = it
                            })
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("步数")
                            Checkbox(checked = showMoveStep, onCheckedChange = { showMoveStep = it })
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showViewDialog = false }) { Text("确定") }
                }
            )
        }

        if (showMarkDialog) {
            AlertDialog(
                onDismissRequest = { showMarkDialog = false },
                title = { Text("标记棋谱") },
                text = {
                    Column {
                        TextButton(
                            onClick = {
                                viewModel.copyCurrentRecordToCategory("错题集")
                                showMarkDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("错题集") }
                        TextButton(
                            onClick = {
                                viewModel.copyCurrentRecordToCategory("收藏夹")
                                showMarkDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("收藏夹") }
                    }
                },
                confirmButton = {}
            )
        }

        if (showOpenDialog) {
            AlertDialog(
                onDismissRequest = { showOpenDialog = false },
                title = { Text("打开棋谱") },
                text = {
                    Column {
                        TextButton(
                            onClick = {
                                showOpenDialog = false
                                showFilePicker = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("本地棋谱") }
                        TextButton(
                            onClick = {
                                showOpenDialog = false
                                onNavigateToManualList("")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("内置棋谱") }
                        TextButton(
                            onClick = {
                                showOpenDialog = false
                                onNavigateToManualList("错题集")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("错题集") }
                        TextButton(
                            onClick = {
                                showOpenDialog = false
                                onNavigateToManualList("收藏夹")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("收藏夹") }
                    }
                },
                confirmButton = {}
            )
        }

        // CBL 棋谱选择对话框
        if (uiState.cblGames != null) {
            CblGameSelectDialog(
                fileName = uiState.cblFileName,
                games = uiState.cblGames!!,
                onSelect = { index -> viewModel.selectCblGame(index) },
                onDismiss = { viewModel.cancelCblSelection() }
            )
        }

        // 文件选择器对话框
        if (showFilePicker) {
            FilePickerDialog(
                title = "打开棋谱文件",
                extensions = listOf("xqf", "pgn", "cbl", "cbr"),
                onFileSelected = { uri, fileName, dirFiles ->
                    showFilePicker = false
                    loadStatus = viewModel.loadFromUri(uri, fileName, dirFiles)
                },
                onDismiss = { showFilePicker = false }
            )
        }

        // 加载状态提示
        if (loadStatus != null) {
            Snackbar(
                modifier = Modifier.padding(16.dp),
                action = {
                    TextButton(onClick = { loadStatus = null }) {
                        Text("关闭")
                    }
                }
            ) {
                Text(loadStatus!!)
            }
        }
    }
}

@Composable
private fun StudyButtonPanel(
    onOpen: () -> Unit,
    onGoToStart: () -> Unit,
    onGoBack: () -> Unit,
    onGoForward: () -> Unit,
    onGoToEnd: () -> Unit,
    onSwitch: () -> Unit,
    buttonMode: StudyButtonMode,
    onPrevRecord: () -> Unit,
    onNextRecord: () -> Unit,
    onComment: () -> Unit,
    onView: () -> Unit,
    onMark: () -> Unit,
    onAnalyze: () -> Unit,
    onPrevBranch: () -> Unit,
    onNextBranch: () -> Unit,
    onDeleteBranch: () -> Unit,
    onFlip: () -> Unit,
    onAutoPlay: () -> Unit,
    isAutoPlaying: Boolean,
    onBackHome: () -> Unit
) {
    val buttonColor = MaterialTheme.colorScheme.primary
    val modeButtonColor = when (buttonMode) {
        StudyButtonMode.RECORD -> buttonColor
        StudyButtonMode.EDIT -> lerp(buttonColor, Color.Black, 0.16f)
        StudyButtonMode.VIEW -> lerp(buttonColor, Color.Black, 0.28f)
    }
    val buttonShape = RoundedCornerShape(8.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 第一排：打开、开局、后退、前进、终局
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StudyButton("打开", buttonColor, buttonShape, onOpen)
            StudyButton("开局", buttonColor, buttonShape, onGoToStart)
            StudyButton("后退", buttonColor, buttonShape, onGoBack)
            StudyButton("前进", buttonColor, buttonShape, onGoForward)
            StudyButton("终局", buttonColor, buttonShape, onGoToEnd)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StudyButton("切换", buttonColor, buttonShape, onSwitch)
            when (buttonMode) {
                StudyButtonMode.RECORD -> {
                    StudyButton(if (isAutoPlaying) "手动" else "自动", modeButtonColor, buttonShape, onAutoPlay)
                    StudyButton("上变", modeButtonColor, buttonShape, onPrevBranch)
                    StudyButton("下变", modeButtonColor, buttonShape, onNextBranch)
                    StudyButton("分析", modeButtonColor, buttonShape, onAnalyze)
                }
                StudyButtonMode.EDIT -> {
                    StudyButton("上局", modeButtonColor, buttonShape, onPrevRecord)
                    StudyButton("下局", modeButtonColor, buttonShape, onNextRecord)
                    StudyButton("删支", modeButtonColor, buttonShape, onDeleteBranch)
                    StudyButton("注释", modeButtonColor, buttonShape, onComment)
                }
                StudyButtonMode.VIEW -> {
                    StudyButton("视图", modeButtonColor, buttonShape, onView)
                    StudyButton("翻转", modeButtonColor, buttonShape, onFlip)
                    StudyButton("标记", modeButtonColor, buttonShape, onMark)
                    StudyButton("返回", modeButtonColor, buttonShape, onBackHome)
                }
            }
        }
    }
}

@Composable
private fun RowScope.StudyButton(
    text: String,
    color: Color,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier.weight(1f).height(48.dp),
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Color.White
        ),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Text(text, fontSize = 16.sp, letterSpacing = 5.sp, maxLines = 1)
    }
}

@Composable
private fun VariationBar(
    labels: List<String>,
    isRedTurn: Boolean,
    currentBranchIndex: Int,
    onSelect: (Int) -> Unit
) {
    val turnLabel = if (isRedTurn) "红" else "黑"
    val turnColor = if (isRedTurn) Color(0xFFD32F2F) else Color(0xFF424242)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$turnLabel:",
            style = MaterialTheme.typography.labelSmall,
            color = turnColor,
            fontWeight = FontWeight.Bold
        )
        labels.forEachIndexed { index, label ->
            val isMain = index == 0
            val isCurrentBranch = index == currentBranchIndex && currentBranchIndex > 0
            SuggestionChip(
                onClick = { onSelect(index) },
                label = {
                    Text(
                        text = if (isMain && labels.size > 1) "★ $label" else label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isCurrentBranch) FontWeight.Bold else FontWeight.Normal,
                        color = Color.Black
                    )
                },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = if (isCurrentBranch)
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    else
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            )
        }
        if (labels.size > 1) {
            Text(
                text = "${minOf(currentBranchIndex + 1, labels.size)}/${labels.size}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.Black.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun EngineInfoBar(thinkData: ThinkData, boardState: BoardState, fontColor: Color = Color.Black) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 10.dp)
    ) {
        val movesPerLine = if (maxWidth >= 320.dp) 6 else 4
        val maxPvLines = if (maxHeight >= 96.dp) 4 else 3

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                InfoChip("深度", "${thinkData.depth}", highlight = true, fontColor = fontColor)
                // 分数颜色：正分绿色，0分或负分红色
                val scoreColor = when {
                    thinkData.score > 0 -> Color(0xFF4CAF50)  // 绿色
                    else -> Color(0xFFC0392B)  // 0分或负分用红色
                }
                InfoChip("分数", thinkData.scoreText, highlight = true, valueColor = scoreColor, fontColor = fontColor)
                InfoChip("时间", String.format("%.1fs", thinkData.timeMs / 1000.0), fontColor = fontColor)
                InfoChip("NPS", formatNumber(thinkData.nps), fontColor = fontColor)
            }
            if (thinkData.pv.isNotEmpty()) {
                val pvMoves = thinkData.pvChineseMoves(boardState)
                val pvLines = pvMoves.chunked(movesPerLine).take(maxPvLines)
                pvLines.forEach { lineMoves ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 1.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        lineMoves.forEach { moveText ->
                            Text(
                                text = moveText,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = fontColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(movesPerLine - lineMoves.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoChip(label: String, value: String, highlight: Boolean = false, valueColor: Color? = null, fontColor: Color = Color.Black) {
    val labelColor = valueColor ?: if (highlight) Color(0xFFD32F2F) else fontColor
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            fontSize = 12.sp,
            color = labelColor.copy(alpha = if (highlight) 1f else 0.6f),
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal
        )
        Spacer(Modifier.width(2.dp))
        Text(
            value,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = valueColor ?: if (highlight) Color(0xFFD32F2F) else fontColor,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal
        )
    }
}

private fun formatNumber(n: Long): String = when {
    n >= 1_000_000_000 -> "${n / 1_000_000_000}G"
    n >= 1_000_000 -> "${n / 1_000_000}M"
    n >= 1_000 -> "${n / 1_000}k"
    else -> "$n"
}

@Composable
private fun CblGameSelectDialog(
    fileName: String,
    games: List<com.sojourners.xiangqi.pgn.CblParser.CblGame>,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择棋谱（$fileName · 共 ${games.size} 盘）") },
        text = {
            LazyColumn {
                itemsIndexed(games) { index, game ->
                    val meta = game.metadata
                    val title = meta.title.ifEmpty { "未命名 #${index + 1}" }
                    val subtitle = "${meta.red} vs ${meta.black}"
                    TextButton(
                        onClick = { onSelect(index) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "${index + 1}. $title",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = subtitle,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}