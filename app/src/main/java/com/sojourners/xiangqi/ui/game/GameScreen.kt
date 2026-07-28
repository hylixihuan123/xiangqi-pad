package com.sojourners.xiangqi.ui.game

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import java.io.File
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.hilt.navigation.compose.hiltViewModel
import com.sojourners.xiangqi.ui.board.ChessBoardView
import com.sojourners.xiangqi.model.BookData
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.GameNode
import com.sojourners.xiangqi.model.KeywordGroup
import com.sojourners.xiangqi.ui.common.FilePickerDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(
    onNavigateToEngineManage: () -> Unit,
    onNavigateToBoardEdit: (String) -> Unit,
    onNavigateToManualList: (String) -> Unit,  // 打开按钮 → 棋谱列表
    onNavigateToStudyTree: () -> Unit,   // 博士帽按钮 → 直接进入空棋盘
    onNavigateToSettings: () -> Unit,
    editedFen: String = "",
    selectedRecordId: Long = 0L,
    onRecordLoaded: () -> Unit = {},
    viewModel: GameViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileOpStatus by remember { mutableStateOf<String?>(null) }
    var showOpenDialog by remember { mutableStateOf(false) }
    var showFilePicker by remember { mutableStateOf(false) }
    var boardScale: Float by remember { mutableStateOf(viewModel.getSettingsManager().boardScale) }
    var pieceOffsetStep: Int by remember { mutableStateOf(5) }  // 偏移步进（像素：1/5/10，默认5）
    var showBottomBar by remember { mutableStateOf(true) }
    // 悬浮窗显示模式：0=圆形, 1=矩形, 2=关闭
    var floatingBallMode by remember { mutableStateOf(viewModel.getSettingsManager().floatingBallMode) }
    var showNewGameDialog by remember { mutableStateOf(false) }
    val configuration = LocalConfiguration.current

    // 从系统设置授权返回后刷新权限状态
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshLinkPermissions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(editedFen) {
        if (editedFen.isNotEmpty()) {
            viewModel.loadFen(editedFen)
        }
    }

    LaunchedEffect(selectedRecordId) {
        if (selectedRecordId != 0L) {
            viewModel.loadRecord(selectedRecordId)
            onRecordLoaded()
        }
    }

    // 文件保存启动器
    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-chess-pgn")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    val pgn = viewModel.exportPgn()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(pgn.toByteArray(Charsets.UTF_8))
                        }
                    }
                    fileOpStatus = "棋谱已保存"
                } catch (e: Exception) {
                    fileOpStatus = "保存失败: ${e.message}"
                }
            }
        }
    }

    uiState.editingBookMove?.let { editingMove ->
        BookMoveEditDialog(
            bookData = editingMove,
            onConfirm = { score, win, draw, lose, note ->
                viewModel.confirmEditBookMove(score, win, draw, lose, note)
            },
            onDismiss = { viewModel.dismissEditBookMove() }
        )
    }

    uiState.showAddBookMoveDialog.let { showDialog ->
        if (showDialog) {
            BookMoveAddDialog(
                title = "添加库招",
                countText = "将补入 ${uiState.addBookMoveCount} 步",
                moveCount = uiState.addBookMoveCount,
                onConfirm = { score, win, draw, lose, note ->
                    viewModel.confirmAddBookMoves(score, win, draw, lose, note)
                },
                onDismiss = { viewModel.dismissAddBookMove() }
            )
        }
    }

    uiState.showAddKnifeDialog.let { showDialog ->
        if (showDialog) {
            BookMoveAddDialog(
                title = "添加飞刀",
                countText = "将覆盖 ${uiState.addBookMoveCount} 步",
                moveCount = uiState.addBookMoveCount,
                onConfirm = { score, win, draw, lose, note ->
                    viewModel.confirmAddKnife(score, win, draw, lose, note)
                },
                onDismiss = { viewModel.dismissAddKnife() }
            )
        }
    }

    uiState.pendingDeleteBookMove?.let { pendingMove ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissDeleteBookMove() },
            title = { Text("删除库招") },
            text = { Text("将删除此着法及其后续库招，是否继续？") },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmDeleteBookMove() }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDeleteBookMove() }) {
                    Text("取消")
                }
            }
        )
    }

    if (showFilePicker) {
        FilePickerDialog(
            title = "打开棋谱文件",
            extensions = listOf("xqf", "pgn", "cbl", "cbr"),
            onFileSelected = { uri, fileName, dirFiles ->
                showFilePicker = false
                fileOpStatus = viewModel.loadFromUri(uri, fileName, dirFiles)
            },
            onDismiss = { showFilePicker = false }
        )
    }

    // 新局确认对话框
    if (showNewGameDialog) {
        AlertDialog(
            onDismissRequest = { showNewGameDialog = false },
            title = { Text("新局") },
            text = { Text("确定要开始新局吗？当前棋局将被清空。") },
            confirmButton = {
                TextButton(onClick = {
                    showNewGameDialog = false
                    viewModel.resetBoard()
                }) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewGameDialog = false }) {
                    Text("取消")
                }
            }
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

    if (uiState.cblSelectionItems.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = {
                viewModel.dismissCblSelection()
            },
            title = { Text(uiState.cblSelectionTitle.ifEmpty { "选择棋谱" }) },
            text = {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.cblSelectionItems) { item ->
                        TextButton(
                            onClick = {
                                viewModel.loadPendingCblGame(item.index)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${item.index + 1}. ${item.title}  ${item.red} vs ${item.black}")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissCblSelection() }) {
                    Text("取消")
                }
            }
        )
    }


    val userBoardSkins = remember { mutableStateOf(emptyList<com.sojourners.xiangqi.ui.theme.SkinConfig>()) }
    val userPieceSkins = remember { mutableStateOf(emptyList<com.sojourners.xiangqi.ui.theme.SkinConfig>()) }
    // 用户背景列表从ViewModel获取，导入后自动更新
    val userBackgrounds by viewModel.userBackgrounds.collectAsState()
    var selectedInfoTab by remember { mutableIntStateOf(0) }

    fun openBookEditManager() {
        selectedInfoTab = 1
        viewModel.toggleBookEditManager()
    }

    // 删除确认对话框状态
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteSkinId by remember { mutableIntStateOf(0) }
    var deleteSkinType by remember { mutableStateOf("") } // "board" or "piece"
    var deleteSkinName by remember { mutableStateOf("") }

    // 重命名对话框状态
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameSkinId by remember { mutableIntStateOf(0) }
    var renameSkinType by remember { mutableStateOf("") } // "board", "piece", "background"
    var renameSkinName by remember { mutableStateOf("") }
    var newSkinName by remember { mutableStateOf("") }

    // 网页导入状态
    var showWebImportDialog by remember { mutableStateOf(false) }
    var webImportUrl by remember { mutableStateOf("") }
    var webImportDownloadedZip by remember { mutableStateOf("") }

    // 初始化时读取用户皮肤列表（背景列表从ViewModel获取，不需要手动初始化）
    LaunchedEffect(Unit) {
        val settings = viewModel.getSettingsManager()
        userBoardSkins.value = settings.userBoardSkins
        userPieceSkins.value = settings.userPieceSkins
    }

    // 监听皮肤导入成功事件（参考引擎导入的实现）
    val skinImportSuccess by viewModel.skinImportSuccess.collectAsState()
    LaunchedEffect(skinImportSuccess) {
        if (skinImportSuccess.boardId > 0 || skinImportSuccess.pieceId > 0 || skinImportSuccess.backgroundId > 0) {
            // 刷新皮肤列表
            val settings = viewModel.getSettingsManager()
            userBoardSkins.value = settings.userBoardSkins
            userPieceSkins.value = settings.userPieceSkins
            // 刷新背景列表（如果有背景）
            if (skinImportSuccess.backgroundId >= 200) {
                viewModel.refreshBackgrounds()
            }
            // 自动切换到新导入的皮肤
            if (skinImportSuccess.boardId > 0) {
                viewModel.setBoardTheme(skinImportSuccess.boardId)
            }
            if (skinImportSuccess.pieceId > 0) {
                viewModel.setPieceTheme(skinImportSuccess.pieceId)
            }
            viewModel.resetSkinImportState()
        }
    }

    // 皮肤导入启动器（ZIP/RAR文件）
    val importSkinLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importSkinZip(uri)
        }
    }

    // 背景导入启动器（图片文件）
    val importBackgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importBackground(uri)
            // 不需要手动更新列表，ViewModel已自动更新StateFlow
        }
    }

    // 背景删除确认对话框状态
    var showDeleteBackgroundConfirm by remember { mutableStateOf(false) }
    var deleteBackgroundId by remember { mutableIntStateOf(0) }
    var deleteBackgroundName by remember { mutableStateOf("") }

    // 删除确认对话框
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("确认删除") },
            text = { Text("确定要删除皮肤 \"$deleteSkinName\" 吗？删除后无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        if (deleteSkinType == "board") {
                            viewModel.deleteUserBoardSkin(deleteSkinId)
                            userBoardSkins.value = viewModel.getSettingsManager().userBoardSkins
                        } else if (deleteSkinType == "piece") {
                            viewModel.deleteUserPieceSkin(deleteSkinId)
                            userPieceSkins.value = viewModel.getSettingsManager().userPieceSkins
                        }
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }

    // 背景删除确认对话框
    if (showDeleteBackgroundConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteBackgroundConfirm = false },
            title = { Text("确认删除") },
            text = { Text("确定要删除背景 \"$deleteBackgroundName\" 吗？删除后无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteBackgroundConfirm = false
                        viewModel.deleteUserBackground(deleteBackgroundId)
                        // 不需要手动更新列表，ViewModel已自动更新StateFlow
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteBackgroundConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }

    // 重命名对话框
    if (showRenameDialog) {
        val dialogTitle = when (renameSkinType) {
            "background" -> "重命名背景"
            else -> "重命名皮肤"
        }
        val dialogLabel = when (renameSkinType) {
            "background" -> "背景名称（最多7个字）"
            else -> "皮肤名称（最多7个字）"
        }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(dialogTitle) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newSkinName,
                        onValueChange = {
                            // 限制最多7个字符
                            if (it.length <= 7) newSkinName = it
                        },
                        label = { Text(dialogLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        isError = newSkinName.length > 7
                    )
                    if (newSkinName.length > 7) {
                        Text("名称不能超过7个字", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRenameDialog = false
                        if (newSkinName.isNotBlank() && newSkinName.length <= 7) {
                            if (renameSkinType == "board") {
                                viewModel.renameUserBoardSkin(renameSkinId, newSkinName)
                                userBoardSkins.value = viewModel.getSettingsManager().userBoardSkins
                            } else if (renameSkinType == "piece") {
                                viewModel.renameUserPieceSkin(renameSkinId, newSkinName)
                                userPieceSkins.value = viewModel.getSettingsManager().userPieceSkins
                            } else if (renameSkinType == "background") {
                                viewModel.renameUserBackground(renameSkinId, newSkinName)
                                // 不需要手动更新列表，ViewModel已自动更新StateFlow
                            }
                        }
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    // 网页导入皮肤对话框
    if (showWebImportDialog) {
        SkinWebImportDialog(
            initialUrl = webImportUrl,
            downloadedZip = webImportDownloadedZip,
            onUrlChange = { webImportUrl = it },
            onDownloadedZipChange = { webImportDownloadedZip = it },
            onImportFromZip = { uri ->
                viewModel.importSkinZip(uri)
            },
            onDismiss = { showWebImportDialog = false }
        )
    }

    // 操作结果提示（短暂显示后清除）
    LaunchedEffect(fileOpStatus) {
        if (fileOpStatus != null) {
            kotlinx.coroutines.delay(2000)
            fileOpStatus = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 背景层（最底层，覆盖整个页面包括底栏）
        if (uiState.backgroundId != 1) {
            BackgroundLayer(
                backgroundId = uiState.backgroundId,
                opacity = uiState.backgroundOpacity,
                userBackgrounds = userBackgrounds,
                modifier = Modifier.fillMaxSize()
            )
        }

        Scaffold(
            containerColor = Color.Transparent,  // 让 Scaffold 透明，背景层可以透过显示
            topBar = { },  // 空 topBar，保留系统状态栏空间
            bottomBar = {
                if (showBottomBar) Column {
                    AnimatedVisibility(
                        visible = uiState.showFileManager,
                        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
                    ) {
                        FileManagerBar(
                            onSave = {
                                val defaultName = "棋谱_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())}.pgn"
                                createDocumentLauncher.launch(defaultName)
                            },
                            onOpen = {
                                showOpenDialog = true
                            }
                        )
                    }

                    AnimatedVisibility(
                        visible = uiState.showBookEditManager,
                        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
                    ) {
                        BookEditManagerBar(
                            onAddMove = {
                                viewModel.requestAddBookMoves()
                            },
                            onSave = {
                                viewModel.requestAddKnife()
                            },
                            onExit = {
                                viewModel.closeBookEditManager()
                            }
                        )
                    }

                    // 文件操作状态提示
                    fileOpStatus?.let { msg ->
                        Text(
                            msg,
                            fontSize = 11.sp,
                            color = if (msg.startsWith("失败") || msg.startsWith("读取失败"))
                                MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 1.dp)
                        )
                    }
                    BottomNavBar(
                        uiState = uiState,
                        onFirst = { viewModel.goToFirst() },
                        onPrevious = { viewModel.goToPrevious() },
                        onNext = { viewModel.goToNext() },
                        onLast = { viewModel.goToLast() },
                        onBook = { viewModel.toggleBook() },
                        onBookEditManager = { openBookEditManager() },
                        onCloudBook = { viewModel.toggleCloudBook() },
                        onFileManager = { viewModel.toggleFileManager() },
                        onLink = { viewModel.toggleLinkService(context) },
                        onSkin = { viewModel.toggleSkinSheet() },
                        onArrow = { viewModel.toggleArrowSheet() },
                        onBackground = { viewModel.toggleBackgroundSheet() },
                        onScheme = { viewModel.toggleSchemeSheet() },
                        onManual = onNavigateToStudyTree,  // 博士帽按钮 → 直接进入空棋盘
                        opacity = uiState.bottomBarOpacity
                    )
                }
            }
        ) { padding ->
            // 内容层（应用 Scaffold 提供的 padding，包含系统状态栏空间）
            Column(
                modifier = Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            // 顶部区域（背景透明，按钮不透明）
            Column(modifier = Modifier.padding(top = 1.dp, bottom = 1.dp)) {
                GameToolBar(
                    uiState = uiState,
                    onNewGame = { showNewGameDialog = true },
                    onFlipBoard = { viewModel.flipBoard() },
                    onEngineRed = { viewModel.toggleEngineRed() },
                    onEngineBlack = { viewModel.toggleEngineBlack() },
                    onAnalysis = { viewModel.toggleAnalysis() },
                    onEditBoard = onNavigateToBoardEdit,
                    onManageEngine = onNavigateToEngineManage,
                    onSettings = onNavigateToSettings,
                    onEngineStop = { viewModel.stopEngine() },
                    onVaryMove = { viewModel.varyMove() },
                    onQuickMove = { viewModel.quickMove() },
                    onPasteFen = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = clipboard.primaryClip
                        if (clip != null && clip.itemCount > 0) {
                            val text = clip.getItemAt(0).coerceToText(context).toString()
                            try {
                                viewModel.loadFenOrMoves(text.trim())
                                Toast.makeText(context, "已粘贴", Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                Toast.makeText(context, "剪贴板内容不是有效FEN/FEN&Move: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        } else {
                            Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show()
                        }
                    },
                    showBottomBar = showBottomBar,
                    onToggleBottomBar = { showBottomBar = !showBottomBar },
                    floatingBallMode = floatingBallMode,
                    onToggleFloatingBallMode = { newMode ->
                        floatingBallMode = newMode
                        viewModel.getSettingsManager().floatingBallMode = newMode
                    },
                    opacity = uiState.topBarOpacity  // 传入透明度
                )

                val engineError = uiState.engineError
                if (engineError != null) {
                    EngineErrorBar(engineError, opacity = uiState.topBarOpacity)
                }

                if (uiState.showStatusBar) {
                    StatusBar(uiState, opacity = uiState.topBarOpacity)
                }
            }

            // 棋盘 (支持缩放)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                ChessBoardView(
                    boardState = uiState.boardState,
                    selectedPos = uiState.selectedPos,
                    legalMoves = uiState.legalMoves,
                    lastMove = uiState.lastMove,
                    bestMoveRed = if (uiState.showHint) uiState.bestMoveRed else null,
                    bestMoveBlack = if (uiState.showHint) uiState.bestMoveBlack else null,
                    redArrowColor = uiState.redArrowColor,
                    blackArrowColor = uiState.blackArrowColor,
                    moveHighlightColor = uiState.moveHighlightColor,
                    arrowOpacity = uiState.arrowOpacity,
                    isFlipped = uiState.isFlipped,
                    onSquareClick = { viewModel.onSquareClick(it) },
                    modifier = Modifier.fillMaxWidth(boardScale),
                    boardThemeId = uiState.boardThemeId,
                    pieceThemeId = uiState.pieceThemeId,
                    pieceScale = uiState.pieceScale,
                    pieceOffset = Pair(uiState.pieceOffsetX, uiState.pieceOffsetY),
                    boardOpacity = uiState.boardOpacity,
                    pieceOpacity = uiState.pieceOpacity,
                    userBoardSkins = userBoardSkins.value,
                    userPieceSkins = userPieceSkins.value,
                    cornerRadius = uiState.boardCornerRadius.dp,
                    isCalibrating = uiState.isCalibrating,
                    calibX1 = uiState.calibX1,
                    calibY1 = uiState.calibY1,
                    calibX2 = uiState.calibX2,
                    calibY2 = uiState.calibY2,
                    calibDragging = uiState.calibDragging,
                    onCalibDrag = { which, x, y -> viewModel.dragCalibPoint(which, x, y) },
                    onCalibDragStart = { viewModel.setCalibDragging(it) },
                    onCalibDragEnd = { viewModel.setCalibDragging(0) }
                )
            }

            // 信息面板 — 始终显示（皮肤选择时显示皮肤弹窗）
            Spacer(modifier = Modifier.height(4.dp))
            if (uiState.showSkinSheet) {
                // 皮肤选择弹窗（替换InfoPanel位置）
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.medium
                ) {
                    SkinSelectionSheet(
                        boardThemeId = uiState.boardThemeId,
                        pieceThemeId = uiState.pieceThemeId,
                        pieceScale = uiState.pieceScale,
                        pieceOffset = Pair(uiState.pieceOffsetX, uiState.pieceOffsetY),
                        pieceOffsetStep = pieceOffsetStep,
                        boardScale = uiState.boardScale,
                        boardOpacity = uiState.boardOpacity,
                        pieceOpacity = uiState.pieceOpacity,
                        boardCornerRadius = uiState.boardCornerRadius,
                        userBoardSkins = userBoardSkins.value,
                        userPieceSkins = userPieceSkins.value,
                        onBoardSelect = { viewModel.setBoardTheme(it) },
                        onPieceSelect = { viewModel.setPieceTheme(it) },
                        onRenameBoardSkin = { id, name ->
                            renameSkinId = id
                            renameSkinName = name
                            newSkinName = name
                            renameSkinType = "board"
                            showRenameDialog = true
                        },
                        onRenamePieceSkin = { id, name ->
                            renameSkinId = id
                            renameSkinName = name
                            newSkinName = name
                            renameSkinType = "piece"
                            showRenameDialog = true
                        },
                        onDeleteBoardSkin = { id, name ->
                            deleteSkinId = id
                            deleteSkinName = name
                            deleteSkinType = "board"
                            showDeleteConfirm = true
                        },
                        onDeletePieceSkin = { id, name ->
                            deleteSkinId = id
                            deleteSkinName = name
                            deleteSkinType = "piece"
                            showDeleteConfirm = true
                        },
                        onImportSkin = {
                            importSkinLauncher.launch(arrayOf(
                                "application/zip",
                                "application/x-zip-compressed",
                                "application/rar",
                                "application/x-rar-compressed",
                                "application/octet-stream"
                            ))
                        },
                        onWebImportSkin = {
                            showWebImportDialog = true
                            // 从服务器获取默认棋子棋盘下载地址
                            scope.launch {
                                try {
                                    val versionInfo = com.sojourners.xiangqi.data.settings.VersionChecker.checkVersion()
                                    if (versionInfo != null && versionInfo.defaultSkinUrl.isNotEmpty()) {
                                        webImportUrl = versionInfo.defaultSkinUrl
                                    } else {
                                        webImportUrl = "https://your-download-link.com/skin"
                                    }
                                } catch (e: Exception) {
                                    webImportUrl = "https://your-download-link.com/skin"
                                }
                            }
                            webImportDownloadedZip = ""
                        },
                        onIncreasePieceScale = { viewModel.increasePieceScale() },
                        onDecreasePieceScale = { viewModel.decreasePieceScale() },
                        onPieceOffsetChange = { dx, dy -> viewModel.adjustPieceOffset(dx, dy) },
                        onPieceOffsetStepChange = { pieceOffsetStep = it },
                        onBoardScaleChange = { scale ->
                            viewModel.setBoardScale(scale)
                            boardScale = scale
                        },
                        onBoardOpacityChange = { viewModel.setBoardOpacity(it) },
                        onPieceOpacityChange = { viewModel.setPieceOpacity(it) },
                        onBoardCornerRadiusChange = { viewModel.setBoardCornerRadius(it) },
                        isCalibrating = uiState.isCalibrating,
                        calibError = uiState.calibError,
                        onStartCalibration = { viewModel.startBoardCalibration(context) },
                        onConfirmCalibration = { viewModel.confirmBoardCalibration() },
                        onCancelCalibration = { viewModel.cancelBoardCalibration() },
                        onClearCalibError = { viewModel.clearCalibError() },
                        onDismiss = { viewModel.toggleSkinSheet() },
                        compact = true
                    )
                }
            } else if (uiState.showArrowSheet) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.medium
                ) {
                    ArrowSelectionSheet(
                        redArrowColor = uiState.redArrowColor,
                        blackArrowColor = uiState.blackArrowColor,
                        moveHighlightColor = uiState.moveHighlightColor,
                        arrowOpacity = uiState.arrowOpacity,
                        onRedArrowColorChange = { viewModel.setRedArrowColor(it) },
                        onBlackArrowColorChange = { viewModel.setBlackArrowColor(it) },
                        onMoveHighlightColorChange = { viewModel.setMoveHighlightColor(it) },
                        onArrowOpacityChange = { viewModel.setArrowOpacity(it) },
                        onDismiss = { viewModel.toggleArrowSheet() }
                    )
                }
            } else if (uiState.showBackgroundSheet) {
                // 背景选择弹窗（替换InfoPanel位置）
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.medium
                ) {
                    BackgroundSelectionSheet(
                        backgroundId = uiState.backgroundId,
                        backgroundOpacity = uiState.backgroundOpacity,
                        topBarOpacity = uiState.topBarOpacity,
                        bottomBarOpacity = uiState.bottomBarOpacity,
                        infoPanelOpacity = uiState.infoPanelOpacity,
                        panelFontColor = uiState.panelFontColor,
                        userBackgrounds = userBackgrounds,
                        onSelect = { viewModel.setBackground(it) },
                        onBackgroundOpacityChange = { viewModel.setBackgroundOpacity(it) },
                        onTopBarOpacityChange = { viewModel.setTopBarOpacity(it) },
                        onBottomBarOpacityChange = { viewModel.setBottomBarOpacity(it) },
                        onInfoPanelOpacityChange = { viewModel.setInfoPanelOpacity(it) },
                        onPanelFontColorChange = { viewModel.setPanelFontColor(it) },
                        onImport = {
                            importBackgroundLauncher.launch(arrayOf(
                                "image/png",
                                "image/jpeg",
                                "image/jpg",
                                "image/webp",
                                "image/*"
                            ))
                        },
                        onRename = { id, name ->
                            renameSkinId = id
                            renameSkinName = name
                            newSkinName = name
                            renameSkinType = "background"
                            showRenameDialog = true
                        },
                        onDelete = { id, name ->
                            deleteBackgroundId = id
                            deleteBackgroundName = name
                            showDeleteBackgroundConfirm = true
                        },
                        onDismiss = { viewModel.toggleBackgroundSheet() }
                    )
                }
            } else if (uiState.showSchemeSheet) {
                // UI方案选择（替换InfoPanel位置，可实时预览）
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.medium
                ) {
                    UiSchemeSelectionSheet(
                        currentSchemeId = viewModel.getCurrentScheme().id,
                        schemes = viewModel.getAllSchemes(),
                        onSelect = { scheme -> viewModel.applyScheme(scheme) },
                        onSave = { name -> viewModel.saveCurrentAsScheme(name) },
                        onDelete = { scheme -> viewModel.deleteScheme(scheme) },
                        onRename = { scheme, name -> viewModel.renameScheme(scheme, name) },
                        onShare = { scheme, desc -> viewModel.shareScheme(scheme, desc) },
                        onMarket = { viewModel.showSchemeMarket() },
                        isLoggedIn = viewModel.isLoggedIn(),
                        onDismiss = { viewModel.toggleSchemeSheet() }
                    )
                }

                // 方案市场对话框
                if (viewModel.showSchemeMarket.collectAsState().value) {
                    SchemeMarketDialog(
                        schemes = viewModel.marketSchemes.collectAsState().value,
                        mySchemes = viewModel.mySchemes.collectAsState().value,
                        loading = viewModel.marketLoading.collectAsState().value,
                        myLoading = viewModel.mySchemesLoading.collectAsState().value,
                        error = viewModel.marketError.collectAsState().value,
                        myError = viewModel.mySchemesError.collectAsState().value,
                        isLoggedIn = viewModel.isLoggedIn(),
                        onDownload = { schemeId -> viewModel.downloadAndApplyScheme(schemeId) },
                        onRefresh = { sort -> viewModel.refreshMarket(sort) },
                        onLoadMySchemes = { viewModel.loadMySchemes() },
                        onDeleteMyScheme = { schemeId -> viewModel.deleteMyScheme(schemeId) },
                        onLike = { schemeId -> viewModel.likeScheme(schemeId) },
                        onDismiss = { viewModel.closeSchemeMarket() }
                    )
                }

                // 点赞成功提示
                val likeSuccess = viewModel.likeSuccess.collectAsState().value
                if (likeSuccess != null) {
                    LaunchedEffect(likeSuccess) {
                        kotlinx.coroutines.delay(1500)
                        viewModel.clearLikeState()
                    }
                }

                // 点赞失败提示
                val likeError = viewModel.likeError.collectAsState().value
                if (likeError != null) {
                    AlertDialog(
                        onDismissRequest = { viewModel.clearLikeState() },
                        title = { Text("点赞失败") },
                        text = { Text(likeError) },
                        confirmButton = {
                            TextButton(onClick = { viewModel.clearLikeState() }) {
                                Text("确定")
                            }
                        }
                    )
                }

                // 分享成功提示
                val shareSuccess = viewModel.shareSuccess.collectAsState().value
                if (shareSuccess != null) {
                    LaunchedEffect(shareSuccess) {
                        kotlinx.coroutines.delay(3000)
                        viewModel.clearShareState()
                    }
                }

                // 分享失败提示
                val shareError = viewModel.shareError.collectAsState().value
                if (shareError != null) {
                    AlertDialog(
                        onDismissRequest = { viewModel.clearShareState() },
                        title = { Text("分享失败") },
                        text = { Text(shareError) },
                        confirmButton = {
                            TextButton(onClick = { viewModel.clearShareState() }) {
                                Text("确定")
                            }
                        }
                    )
                }
            } else {
                InfoPanel(
                    uiState,
                    selectedTab = selectedInfoTab,
                    onTabSelected = { selectedInfoTab = it },
                    onBookMoveClick = { viewModel.playBookMove(it) },
                    onEditBookMove = { viewModel.requestEditBookMove(it) },
                    onDeleteBookMove = { viewModel.requestDeleteBookMove(it) },
                    onNotationBranchClick = { info -> viewModel.selectBranchByUcciPath(info.ucciPath) },
                    onCommentChange = { path, comment -> viewModel.updateNodeComment(path, comment) },
                    modifier = Modifier.weight(1f),
                    opacity = uiState.infoPanelOpacity
                )
            }
        }

        // 连线权限检查对话框
        if (uiState.showLinkPermissionDialog) {
            val hasOverlay = uiState.hasOverlayPermission
            val hasAccessibility = uiState.hasAccessibilityPermission
            val hasBatteryOptimization = uiState.hasBatteryOptimizationIgnored
            // 只要有悬浮窗权限，连线按钮就应该出现
            val showConnectButton = hasOverlay

            AlertDialog(
                onDismissRequest = { viewModel.dismissLinkPermissionDialog() },
                title = { Text("连线权限检查") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("连线功能需要以下权限才能正常运行：", style = MaterialTheme.typography.bodyMedium)

                        // 悬浮窗权限
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = hasOverlay,
                                    onCheckedChange = null
                                )
                                Text("悬浮窗权限", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (!hasOverlay) {
                                TextButton(onClick = {
                                    val intent = android.content.Intent(
                                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        android.net.Uri.parse("package:${context.packageName}")
                                    )
                                    context.startActivity(intent)
                                }) { Text("授权") }
                            }
                        }
                        if (!hasOverlay) {
                            Text(
                                "允许应用在其他应用上层显示（用于显示分析悬浮窗）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }

                        // 无障碍权限
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = hasAccessibility,
                                    onCheckedChange = null
                                )
                                Text("无障碍权限", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (!hasAccessibility) {
                                TextButton(onClick = {
                                    val intent = android.content.Intent(
                                        android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
                                    )
                                    context.startActivity(intent)
                                }) { Text("授权") }
                            }
                        }
                        if (!hasAccessibility) {
                            Text(
                                "启用「极简象棋」无障碍服务（用于全自动走子）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }

                        // 电池优化白名单（新增）
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = hasBatteryOptimization,
                                    onCheckedChange = null
                                )
                                Text("优化白名单", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (!hasBatteryOptimization) {
                                TextButton(onClick = {
                                    val intent = android.content.Intent(
                                        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        android.net.Uri.parse("package:${context.packageName}")
                                    )
                                    context.startActivity(intent)
                                }) { Text("授权") }
                            }
                        }
                        if (!hasBatteryOptimization) {
                            Text(
                                "防止连线时被系统后台优化杀死（保持连线服务稳定运行）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }

                        // 分隔线
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                        // 连线方案选择
                        Text("连线方案:", style = MaterialTheme.typography.bodyMedium)
                        var schemeExpanded by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(
                                onClick = { schemeExpanded = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(uiState.currentLinkSchemeName)
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "选择方案")
                            }
                            DropdownMenu(
                                expanded = schemeExpanded,
                                onDismissRequest = { schemeExpanded = false }
                            ) {
                                uiState.linkSchemeNames.forEachIndexed { index, name ->
                                    DropdownMenuItem(
                                        text = { Text(name) },
                                        onClick = {
                                            schemeExpanded = false
                                            // 根据名称找到方案ID
                                            val schemes = viewModel.getSettingsManager().linkSchemes
                                            val schemeId = schemes.find { it.name == name }?.id ?: 1
                                            viewModel.selectLinkScheme(schemeId)
                                        }
                                    )
                                }
                            }
                        }

                        // 编辑关键词 + 新增方案 + 删除方案 按钮行（排成一排）
                        Row(
                            modifier = Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // 编辑关键词按钮（内置方案时变灰禁用）
                            TextButton(
                                enabled = uiState.canEditCurrentScheme,
                                onClick = { viewModel.showLinkSchemeEditDialog() }
                            ) {
                                Text("编辑关键词")
                            }
                            // 新增方案按钮（最多10个）
                            TextButton(
                                enabled = uiState.linkSchemeNames.size < 10,
                                onClick = { viewModel.showAddSchemeDialog() }
                            ) {
                                Text("新增方案")
                            }
                            // 删除方案按钮（内置方案时变灰禁用）
                            TextButton(
                                enabled = uiState.canDeleteCurrentScheme,
                                onClick = { viewModel.deleteLinkScheme(uiState.currentLinkSchemeId) }
                            ) {
                                Text("删除方案", color = if (uiState.canDeleteCurrentScheme) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                            }
                        }

                        // 关键词预览
                        if (uiState.currentLinkSchemeGroups.isNotEmpty()) {
                            Text(
                                "关键词检测:",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                            uiState.currentLinkSchemeGroups.forEach { group ->
                                Text(
                                    "优先级${group.priority}: ${group.keywords.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    if (showConnectButton) {
                        Button(onClick = {
                            viewModel.startLinkFromDialog(context)
                        }) {
                            Text("连线")
                        }
                    }
                },
                dismissButton = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = uiState.autoContinue,
                            onCheckedChange = { viewModel.toggleAutoContinue() }
                        )
                        Text("自动续盘", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(16.dp))
                        Checkbox(
                            checked = uiState.autoSaveToFavorite,
                            onCheckedChange = { viewModel.toggleAutoSaveToFavorite() }
                        )
                        Text("自动保存棋谱", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(16.dp))
                        TextButton(onClick = { viewModel.dismissLinkPermissionDialog() }) {
                            Text(if (showConnectButton) "取消" else "关闭")
                        }
                    }
                }
            )
        }

        // 关键词编辑对话框
        if (uiState.showLinkSchemeEditDialog) {
            // 初始化5个编辑框的值
            val initialKeywords = remember(uiState.currentLinkSchemeGroups) {
                val list = mutableListOf("", "", "", "", "")
                uiState.currentLinkSchemeGroups.forEach { group ->
                    if (group.priority in 1..5) {
                        list[group.priority - 1] = group.keywords.joinToString(",")
                    }
                }
                list
            }
            var editingKeywords by remember { mutableStateOf(initialKeywords) }

            AlertDialog(
                onDismissRequest = { viewModel.dismissLinkSchemeEditDialog() },
                title = { Text("编辑关键词 - ${uiState.currentLinkSchemeName}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("每个优先级可设置多个关键词，用逗号分隔", style = MaterialTheme.typography.bodySmall)

                        for (priority in 1..5) {
                            OutlinedTextField(
                                value = editingKeywords[priority - 1],
                                onValueChange = { newValue ->
                                    editingKeywords = editingKeywords.toMutableList().also {
                                        it[priority - 1] = newValue
                                    }
                                },
                                label = { Text("优先级 $priority") },
                                placeholder = { Text(if (priority == 1) "再来,一局" else if (priority == 2) "开始" else "可选") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        // 构建新的关键词组列表
                        val newGroups = editingKeywords.mapIndexedNotNull { index, keywordsStr ->
                            val keywords = keywordsStr.split(",")
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                            if (keywords.isNotEmpty()) {
                                KeywordGroup(keywords, index + 1)
                            } else null
                        }
                        viewModel.updateLinkSchemeKeywords(newGroups)
                        viewModel.dismissLinkSchemeEditDialog()
                    }) {
                        Text("保存")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissLinkSchemeEditDialog() }) {
                        Text("取消")
                    }
                }
            )
        }

        // 新增方案对话框
        if (uiState.showAddSchemeDialog) {
            var schemeName by remember { mutableStateOf("") }
            var editingKeywords by remember { mutableStateOf(listOf("", "", "", "", "")) }

            AlertDialog(
                onDismissRequest = { viewModel.dismissAddSchemeDialog() },
                title = { Text("新增连线方案") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = schemeName,
                            onValueChange = { schemeName = it },
                            label = { Text("方案名称") },
                            placeholder = { Text("如：天天象棋") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        Text("关键词设置（每个优先级可多个关键词，逗号分隔）:", style = MaterialTheme.typography.bodySmall)

                        for (priority in 1..3) {
                            OutlinedTextField(
                                value = editingKeywords[priority - 1],
                                onValueChange = { newValue ->
                                    editingKeywords = editingKeywords.toMutableList().also {
                                        it[priority - 1] = newValue
                                    }
                                },
                                label = { Text("优先级 $priority") },
                                placeholder = { Text(if (priority == 1) "再来一局" else if (priority == 2) "开始" else "可选") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        if (schemeName.isNotEmpty()) {
                            val groups = editingKeywords.mapIndexedNotNull { index, keywordsStr ->
                                val keywords = keywordsStr.split(",")
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                if (keywords.isNotEmpty()) {
                                    KeywordGroup(keywords, index + 1)
                                } else null
                            }
                            viewModel.addNewLinkScheme(schemeName, groups)
                            viewModel.dismissAddSchemeDialog()
                        }
                    }) {
                        Text("添加")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissAddSchemeDialog() }) {
                        Text("取消")
                    }
                }
            )
        }

        // NNUE 权重下载对话框
        if (uiState.showNnueDownloadDialog) {
            var showWebView by remember { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = { viewModel.dismissNnueDownloadDialog() },
                title = { Text("引擎权重缺失") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("铁子引擎需要下载权重文件", style = MaterialTheme.typography.bodyMedium)

                        if (uiState.nnueDownloadUrl.isNotEmpty()) {
                            Text("下载地址: ${uiState.nnueDownloadUrl}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }

                        if (uiState.nnueDownloadedZip.isNotEmpty()) {
                            Text("已下载: ${uiState.nnueDownloadedZip.substringAfterLast("/")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                        }

                        if (uiState.nnueExtracting) {
                            LinearProgressIndicator(
                                progress = { uiState.nnueDownloadProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("正在解压...", style = MaterialTheme.typography.bodySmall)
                        }

                        if (uiState.statusMessage.isNotEmpty()) {
                            Text(uiState.statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                confirmButton = {
                    if (uiState.nnueDownloadedZip.isNotEmpty() && !uiState.nnueExtracting) {
                        TextButton(onClick = { viewModel.extractNnueFromZip() }) {
                            Text("解压导入")
                        }
                    } else if (uiState.nnueDownloadUrl.isNotEmpty() && !uiState.nnueExtracting) {
                        TextButton(onClick = { showWebView = true }) {
                            Text("打开网页下载")
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { viewModel.dismissNnueDownloadDialog() },
                        enabled = !uiState.nnueExtracting
                    ) {
                        Text("取消")
                    }
                }
            )

            // WebView 全屏下载对话框
            if (showWebView) {
                NnueWebViewDialog(
                    url = uiState.nnueDownloadUrl,
                    onDownloadZip = { path ->
                        viewModel.onNnueZipDownloaded(path)
                        showWebView = false
                    },
                    onDismiss = { showWebView = false }
                )
            }
        }
        } // Scaffold lambda 结束（同时结束 Scaffold 调用）

        // 悬浮球（叠加在所有内容之上，独立于 Scaffold padding）
        val settings = viewModel.getSettingsManager()
        if (floatingBallMode != 2) {  // mode!=2 才显示（0=圆形, 1=矩形, 2=关闭）
            var fbBindings by remember {
                mutableStateOf(settings.floatingBallBindings)
            }
            // 初始位置：棋盘右下角
            val density = LocalDensity.current
            val initialX = settings.floatingBallX.takeIf { it >= 0 }
                ?: with(density) { (configuration.screenWidthDp - 100).dp.toPx() }
            val initialY = settings.floatingBallY.takeIf { it >= 0 }
                ?: with(density) { (configuration.screenHeightDp / 2 - 50).dp.toPx() }
            FloatingBallHost(
                viewModel = viewModel,
                context = context,
                bindings = fbBindings,
                initialPos = androidx.compose.ui.geometry.Offset(initialX, initialY),
                onBindingsChange = { updated ->
                    fbBindings = updated
                    settings.floatingBallBindings = updated
                },
                mode = floatingBallMode,
                modifier = Modifier.fillMaxSize()
            )
        }
    } // Box 结束（包裹 BackgroundLayer + Scaffold）
} // GameScreen 结束

/** NNUE WebView 全屏下载对话框 */
@Composable
private fun NnueWebViewDialog(
    url: String,
    onDownloadZip: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(true) }
    var downloadStatus by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
        ) {
            Column {
                // 标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("下载引擎权重", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }

                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider()
                }

                // 下载状态
                if (downloadStatus.isNotEmpty()) {
                    Text(
                        downloadStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                // WebView
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    isLoading = true
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                }
                            }

                            setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, contentLength ->
                                var fileName = contentDisposition?.let {
                                    Regex("filename=\"?([^\"]+)\"?").find(it)?.groupValues?.get(1)
                                } ?: downloadUrl.substringAfterLast("/").substringBefore("?")

                                downloadStatus = "正在下载: $fileName ..."
                                val cacheFile = File(context.cacheDir, "nnue_download_${System.currentTimeMillis()}_$fileName")

                                Thread {
                                    try {
                                        var conn = java.net.URL(downloadUrl).openConnection() as java.net.HttpURLConnection
                                        conn.setRequestProperty("User-Agent", userAgent)
                                        conn.setRequestProperty("Referer", downloadUrl)
                                        conn.connectTimeout = 30000
                                        conn.readTimeout = 120000
                                        conn.instanceFollowRedirects = false

                                        // 手动处理重定向
                                        var redirectCount = 0
                                        while (redirectCount < 10) {
                                            val responseCode = conn.responseCode
                                            if (responseCode == java.net.HttpURLConnection.HTTP_MOVED_PERM ||
                                                responseCode == java.net.HttpURLConnection.HTTP_MOVED_TEMP ||
                                                responseCode == java.net.HttpURLConnection.HTTP_SEE_OTHER) {
                                                val newUrl = conn.getHeaderField("Location")
                                                val urlFileName = newUrl.substringAfterLast("/").substringBefore("?")
                                                if (urlFileName.contains(".") && urlFileName.length > 3) {
                                                    fileName = urlFileName
                                                }
                                                conn.disconnect()
                                                conn = java.net.URL(newUrl).openConnection() as java.net.HttpURLConnection
                                                conn.setRequestProperty("User-Agent", userAgent)
                                                conn.connectTimeout = 30000
                                                conn.readTimeout = 120000
                                                conn.instanceFollowRedirects = false
                                                redirectCount++
                                                continue
                                            }
                                            break
                                        }

                                        conn.inputStream.buffered().use { input ->
                                            cacheFile.outputStream().buffered().use { output ->
                                                val buffer = ByteArray(8192)
                                                var total = 0L
                                                while (true) {
                                                    val read = input.read(buffer)
                                                    if (read == -1) break
                                                    output.write(buffer, 0, read)
                                                    total += read
                                                    if (total % (1024 * 1024) == 0L) {
                                                        val mb = total / (1024 * 1024)
                                                        downloadStatus = "正在下载: $fileName (${mb}MB)"
                                                    }
                                                }
                                            }
                                        }

                                        downloadStatus = "下载完成: $fileName"
                                        onDownloadZip(cacheFile.absolutePath)
                                    } catch (e: Exception) {
                                        downloadStatus = "下载失败: ${e.message}"
                                        android.util.Log.e("NnueWebView", "下载失败", e)
                                    }
                                }.start()
                            }

                            loadUrl(url)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StatusBar(uiState: GameUiState, opacity: Float = 1f) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = opacity))
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val isRedTurn = uiState.boardState.redGo
        val turnText = if (isRedTurn) "红方走棋" else "黑方走棋"
        val turnColor = if (isRedTurn) Color(0xFFC0392B) else Color(0xFF2C2416)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(turnColor, shape = MaterialTheme.shapes.extraLarge)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(turnText, fontSize = 13.sp, color = turnColor, fontWeight = FontWeight.Medium)
            if (uiState.isCloudEngine) {
                Spacer(modifier = Modifier.width(6.dp))
                Text("☁", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(2.dp))
                Text("云引擎", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (uiState.statusMessage.isNotEmpty()) {
            Text(
                uiState.statusMessage,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                color = if (uiState.isThinking) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(
            "第${uiState.boardState.fullMoveNum}回合",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun EngineErrorBar(error: String, opacity: Float = 1f) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = opacity))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            error,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onErrorContainer,
            maxLines = 5
        )
    }
}

@Composable
private fun InfoPanel(
    uiState: GameUiState,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onBookMoveClick: (String) -> Unit,
    onEditBookMove: (BookData) -> Unit,
    onDeleteBookMove: (BookData) -> Unit,
    onNotationBranchClick: (NotationBranchClickInfo) -> Unit,
    onCommentChange: (List<String>, String) -> Unit,
    modifier: Modifier = Modifier,
    opacity: Float = 1f
) {
    val bookSize = uiState.bookMoves.size
    val moveCount = uiState.totalMoves
    val tabs = listOf("引擎分析", if (bookSize > 0) "开局库($bookSize)" else "开局库", if (moveCount > 0) "棋谱($moveCount)" else "棋谱")

    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = opacity)),
        shape = MaterialTheme.shapes.medium,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = opacity),
                contentColor = MaterialTheme.colorScheme.primary,
                divider = { HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant) }
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { onTabSelected(index) },
                        text = {
                            Text(
                                title, fontSize = 13.sp,
                                fontWeight = if (selectedTab == index) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selectedTab == index) MaterialTheme.colorScheme.primary
                                        else Color.Black
                            )
                        }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                when (selectedTab) {
                    0 -> ThinkInfoContent(uiState)
                    1 -> BookInfoContent(
                        uiState = uiState,
                        onBookMoveClick = onBookMoveClick,
                        isEditMode = uiState.showBookEditManager,
                        onEditBookMove = onEditBookMove,
                        onDeleteBookMove = onDeleteBookMove
                    )
                    2 -> GameRecordContent(uiState, onNotationBranchClick, onCommentChange)
                }
            }
        }
    }
}

@Composable
private fun ThinkInfoContent(uiState: GameUiState) {
    val think = uiState.thinkData
    val fontColor = Color(uiState.panelFontColor)
    // 有分析数据时显示详细信息（分析模式、引擎执棋、或保留的上次结果）
    val showDetails = think != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(10.dp)
    ) {
        if (think != null) {
            // 分析模式或引擎执棋模式下显示详细信息
            if (showDetails) {
                // 一行显示：深度 | 分数 | 时间 | 节点 | NPS
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InfoChip("深度", "${think.depth}", Modifier.weight(1f), highlight = true, fontColor = fontColor)
                    Box(modifier = Modifier.width(0.5.dp).height(28.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)))
                    // 分数颜色：正分绿色，0分或负分红色
                    val scoreColor = when {
                        think.score > 0 -> Color(0xFF4CAF50)  // 绿色
                        think.score < 0 -> Color(0xFFC0392B)  // 红色
                        else -> MaterialTheme.colorScheme.error  // 0分用错误色（红色）
                    }
                    InfoChip("分数", think.scoreText, Modifier.weight(1f), highlight = true, fontColor = fontColor, valueColor = scoreColor)
                    Box(modifier = Modifier.width(0.5.dp).height(28.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)))
                    InfoChip("时间", String.format("%.1fs", think.timeMs / 1000.0), Modifier.weight(1f), fontColor = fontColor)
                    Box(modifier = Modifier.width(0.5.dp).height(28.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)))
                    InfoChip("节点", formatNumber(think.nodes), Modifier.weight(1f), fontColor = fontColor)
                    Box(modifier = Modifier.width(0.5.dp).height(28.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)))
                    InfoChip("NPS", formatNumber(think.nps), Modifier.weight(1f), fontColor = fontColor)
                }
            }

            if (think.pv.isNotEmpty()) {
                if (showDetails) {
                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    Spacer(modifier = Modifier.height(4.dp))
                }
                // 引擎走子后保留的思考细节，用走子前的棋盘状态解析PV中文着法
                val boardForPv = uiState.preservedBoardState ?: uiState.boardState
                val pvMoves = think.pvChineseMoves(boardForPv)
                // 每行6步，行首对齐
                val pvLines = pvMoves.chunked(6).map { it.joinToString(" ") }
                pvLines.forEach { line ->
                    Text(
                        line,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = fontColor.copy(alpha = 0.8f),
                        lineHeight = 18.sp
                    )
                }
            }
        } else {
            // 空白占位
            Text(
                "点击分析按钮开始引擎分析",
                fontSize = 12.sp,
                color = fontColor.copy(alpha = 0.5f),
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun InfoChip(label: String, value: String, modifier: Modifier = Modifier, highlight: Boolean = false, fontColor: Color = Color.Black, valueColor: Color? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            color = valueColor ?: if (highlight) Color(0xFFD32F2F) else fontColor.copy(alpha = 0.6f),
            letterSpacing = 0.5.sp
        )
        Text(
            value,
            fontSize = 13.sp,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
            color = valueColor ?: if (highlight) Color(0xFFD32F2F) else fontColor
        )
    }
}

// ─── 工具栏 ───

@Composable
fun GameToolBar(
    uiState: GameUiState,
    onNewGame: () -> Unit,
    onFlipBoard: () -> Unit,
    onEngineRed: () -> Unit,
    onEngineBlack: () -> Unit,
    onAnalysis: () -> Unit,

    onEditBoard: (String) -> Unit,
    onManageEngine: () -> Unit,
    onSettings: () -> Unit,
    onEngineStop: () -> Unit,
    onVaryMove: () -> Unit = {},
    onQuickMove: () -> Unit = {},
    onPasteFen: () -> Unit = {},
    showBottomBar: Boolean = true,
    onToggleBottomBar: () -> Unit = {},
    floatingBallMode: Int = 0,  // 0=圆形, 1=矩形, 2=关闭
    onToggleFloatingBallMode: (Int) -> Unit = {},
    opacity: Float = 1f  // 顶栏透明度
) {
    // 悬浮窗矩形模式时按钮间距加倍
    val buttonSpacing = if (floatingBallMode == 1) 4.dp else 2.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = opacity))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 2.dp, vertical = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(buttonSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolbarIcon(
            icon = Icons.Outlined.Settings,
            contentDescription = "设置",
            onClick = onSettings,
            buttonSize = 36.dp,
            iconSize = 28.dp
        )
        ToolbarIcon(
            icon = Icons.Outlined.Add,
            contentDescription = "新局",
            onClick = onNewGame,
            buttonSize = 36.dp,
            iconSize = 28.dp
        )
        ToolbarIcon(
            icon = Icons.Outlined.SwapVert,
            contentDescription = "翻转",
            onClick = onFlipBoard,
            buttonSize = 36.dp,
            iconSize = 28.dp
        )

        // 引擎执红 — 电脑图标+红色圆点（分析模式下不亮）
        val isRedActive = uiState.enginePlayRed && !uiState.analysisMode
        EngineSideButton(
            onClick = onEngineRed,
            isActive = isRedActive,
            activeColor = Color(0xFFC0392B),
            inactiveColor = Color(0xFFC0392B).copy(alpha = 0.4f),
            contentDescription = "引擎执红"
        )

        // 引擎执黑 — 电脑图标+黑色圆点（分析模式下不亮）
        val isBlackActive = uiState.enginePlayBlack && !uiState.analysisMode
        EngineSideButton(
            onClick = onEngineBlack,
            isActive = isBlackActive,
            activeColor = Color(0xFF2C2416),
            inactiveColor = Color(0xFF2C2416).copy(alpha = 0.4f),
            contentDescription = "引擎执黑"
        )

        // 分析按钮（选中时显示绿色）
        ToolbarIcon(
            icon = if (uiState.analysisMode) Icons.Filled.Search else Icons.Outlined.Search,
            contentDescription = "分析",
            onClick = onAnalysis,
            tint = if (uiState.analysisMode) Color(0xFF4CAF50) // 绿色，更显眼
                   else Color.Black,
            buttonSize = 36.dp,
            iconSize = 28.dp
        )
        ToolbarIcon(
            icon = Icons.Outlined.Edit,
            contentDescription = "编辑局面",
            onClick = { onEditBoard(uiState.boardState.toFen()) },
            buttonSize = 36.dp,
            iconSize = 28.dp
        )
        // 闪电出招
        ToolbarIcon(
            icon = Icons.Filled.Bolt,
            contentDescription = "闪电出招",
            onClick = onQuickMove,
            tint = if (uiState.isThinking && !uiState.analysisMode) MaterialTheme.colorScheme.primary
                   else Color.Black,
            buttonSize = 36.dp,
            iconSize = 28.dp
        )
        // 变招 — 大写 B
        ToolbarTextIcon(
            text = "B",
            contentDescription = "变招",
            onClick = onVaryMove,
            active = uiState.multiPvIndex > 0,
            activeColor = MaterialTheme.colorScheme.primary,
            inactiveColor = Color.Black.copy(alpha = 0.6f),
            buttonSize = 36.dp
        )
        // 粘贴（自动识别 FEN / FEN&Move）
        ToolbarIcon(
            icon = Icons.Outlined.ContentPaste,
            contentDescription = "粘贴",
            onClick = onPasteFen,
            buttonSize = 36.dp,
            iconSize = 22.dp
        )
        // 悬浮窗模式切换按钮（圆形→矩形→关闭→圆形...）
        ToolbarIcon(
            icon = when (floatingBallMode) {
                0 -> Icons.Outlined.Lens  // 圆形模式
                1 -> Icons.Outlined.CropSquare  // 矩形模式
                else -> Icons.Outlined.VisibilityOff  // 关闭模式
            },
            contentDescription = when (floatingBallMode) {
                0 -> "悬浮窗: 圆形"
                1 -> "悬浮窗: 矩形"
                else -> "悬浮窗: 关闭"
            },
            onClick = { onToggleFloatingBallMode((floatingBallMode + 1) % 3) },
            tint = when (floatingBallMode) {
                0 -> MaterialTheme.colorScheme.primary  // 圆形：主题色
                1 -> Color(0xFF4CAF50)  // 矩形：绿色
                else -> Color.Black.copy(alpha = 0.4f)  // 关闭：灰色
            },
            buttonSize = 36.dp,
            iconSize = 22.dp
        )
        ToolbarIcon(
            icon = if (showBottomBar) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
            contentDescription = if (showBottomBar) "隐藏底栏" else "显示底栏",
            onClick = onToggleBottomBar,
            tint = if (showBottomBar) Color.Black.copy(alpha = 0.6f) else MaterialTheme.colorScheme.primary,
            buttonSize = 36.dp,
            iconSize = 22.dp
        )
    }
}

@Composable
private fun ToolbarIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = Color.Black,  // 默认黑色
    buttonSize: Dp = 44.dp,
    iconSize: Dp = 28.dp,
    enabled: Boolean = true,
    iconModifier: Modifier = Modifier  // 新增：支持对图标应用额外修饰符（如旋转）
) {
    // Box 包裹：透明背景覆盖 IconButton 内部的默认背景
    Box(modifier = Modifier.size(buttonSize).background(Color.Transparent)) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.matchParentSize()
        ) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize).then(iconModifier)
            )
        }
    }
}

@Composable
private fun ToolbarTextIcon(
    text: String,
    contentDescription: String,
    onClick: () -> Unit,
    active: Boolean = false,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
    buttonSize: Dp = 44.dp
) {
    IconButton(onClick = onClick, modifier = Modifier.size(buttonSize)) {
        Text(
            text,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) activeColor else inactiveColor
        )
    }
}

@Composable
private fun EngineSideButton(
    onClick: () -> Unit,
    isActive: Boolean,
    activeColor: Color,
    contentDescription: String,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
) {
    Box(modifier = Modifier.size(36.dp).background(Color.Transparent)) {
        IconButton(onClick = onClick, modifier = Modifier.matchParentSize()) {
            Icon(
                if (isActive) Icons.Filled.Computer else Icons.Outlined.Computer,
                contentDescription = contentDescription,
                tint = if (isActive) activeColor else inactiveColor,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

// ─── 开局库表格 (T-CHESS 风格) ───

@Composable
private fun BookMoveAddDialog(
    title: String,
    countText: String,
    moveCount: Int,
    onConfirm: (String, String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var score by remember { mutableStateOf("0") }
    var win by remember { mutableStateOf("0") }
    var draw by remember { mutableStateOf("0") }
    var lose by remember { mutableStateOf("0") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(countText, fontSize = 12.sp)
                BookMoveFields(
                    score = score,
                    onScoreChange = { score = it },
                    win = win,
                    onWinChange = { win = it },
                    draw = draw,
                    onDrawChange = { draw = it },
                    lose = lose,
                    onLoseChange = { lose = it },
                    note = note,
                    onNoteChange = { note = it }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(score, win, draw, lose, note) }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun BookMoveFields(
    score: String,
    onScoreChange: (String) -> Unit,
    win: String,
    onWinChange: (String) -> Unit,
    draw: String,
    onDrawChange: (String) -> Unit,
    lose: String,
    onLoseChange: (String) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit
) {
    OutlinedTextField(
        value = score,
        onValueChange = onScoreChange,
        label = { Text("分数") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = win,
            onValueChange = onWinChange,
            label = { Text("胜") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = draw,
            onValueChange = onDrawChange,
            label = { Text("和") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = lose,
            onValueChange = onLoseChange,
            label = { Text("负") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f)
        )
    }
    OutlinedTextField(
        value = note,
        onValueChange = onNoteChange,
        label = { Text("备注") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun BookMoveEditDialog(
    bookData: BookData,
    onConfirm: (String, String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var score by remember(bookData) { mutableStateOf(bookData.score.toString()) }
    var win by remember(bookData) { mutableStateOf(bookData.winNum.toString()) }
    var draw by remember(bookData) { mutableStateOf(bookData.drawNum.toString()) }
    var lose by remember(bookData) { mutableStateOf(bookData.loseNum.toString()) }
    var note by remember(bookData) { mutableStateOf(bookData.note) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑库招") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("着法: ${bookData.move}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                BookMoveFields(
                    score = score,
                    onScoreChange = { score = it },
                    win = win,
                    onWinChange = { win = it },
                    draw = draw,
                    onDrawChange = { draw = it },
                    lose = lose,
                    onLoseChange = { lose = it },
                    note = note,
                    onNoteChange = { note = it }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(score, win, draw, lose, note) }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

/** 列权重: 招法/分数/胜率/胜/和/负/备注/来源 */
private val ColWeight = listOf(2f, 1.2f, 1.2f, 1f, 1f, 1f, 2f, 1f)

@Composable
private fun BookInfoContent(
    uiState: GameUiState,
    onBookMoveClick: (String) -> Unit,
    isEditMode: Boolean = false,
    onEditBookMove: (BookData) -> Unit = {},
    onDeleteBookMove: (BookData) -> Unit = {}
) {
    val sorted = uiState.bookMoves.sortedByDescending { it.score }
    val hasCloud = sorted.any { it.source == "cloud" }
    val hasLocal = sorted.any { it.source != "cloud" }
    val fontColor = Color(uiState.panelFontColor)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        if (sorted.isEmpty()) {
            Text(
                "暂无可用的开局库着法",
                fontSize = 12.sp,
                color = fontColor.copy(alpha = 0.4f),
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            // 表头 — 云库和本地库有不同的列
            val headerColor = fontColor.copy(alpha = 0.6f)
            Row(modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                Text("着法", fontSize = 10.sp, color = headerColor, modifier = Modifier.weight(2.5f))
                if (isEditMode) {
                    Text("编辑", fontSize = 10.sp, color = headerColor, modifier = Modifier.weight(1.2f), textAlign = TextAlign.Center)
                    Text("删除", fontSize = 10.sp, color = headerColor, modifier = Modifier.weight(1.2f), textAlign = TextAlign.Center)
                }
                Text("分数", fontSize = 10.sp, color = headerColor, modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
                Text("胜率", fontSize = 10.sp, color = headerColor, modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
                if (hasLocal) {
                    Text("胜/和/负", fontSize = 10.sp, color = headerColor, modifier = Modifier.weight(2f), textAlign = TextAlign.Center)
                    Text("备注", fontSize = 10.sp, color = headerColor, modifier = Modifier.weight(2f))
                }
                if (hasCloud) {
                    Text("排名", fontSize = 10.sp, color = headerColor, modifier = Modifier.weight(1.2f), textAlign = TextAlign.Center)
                    Text("备注", fontSize = 10.sp, color = headerColor, modifier = Modifier.weight(2f))
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            sorted.forEachIndexed { index, bookData ->
                val move = Move.fromUcci(bookData.move)
                val chineseMove = if (move != null) {
                    val piece = uiState.boardState[move.from]
                    move.copy(piece = piece).toChineseNotation(uiState.boardState)
                } else bookData.move

                val isCloud = bookData.source == "cloud"
                // 分数颜色：正分绿色，0分或负分红色
                val scoreColor = when {
                    bookData.score > 0 -> Color(0xFF4CAF50)  // 绿色
                    else -> Color(0xFFC0392B)  // 0分或负分用红色
                }
                val scoreText = if (bookData.score > 0) "+${bookData.score}" else "${bookData.score}"
                val winRateText = "${(bookData.winRate * 100).toInt()}%"

                val bgColor = if (index % 2 == 0) MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)  // 白色调柔和
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)

                Surface(
                    onClick = { onBookMoveClick(bookData.move) },
                    color = bgColor,
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(chineseMove, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium,
                            color = fontColor,  // 使用面板字体颜色
                            modifier = Modifier.weight(2.5f))
                        if (isEditMode) {
                            TextButton(
                                onClick = { onEditBookMove(bookData) },
                                modifier = Modifier.weight(1.2f).height(24.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                                colors = ButtonDefaults.textButtonColors(containerColor = Color.Transparent)
                            ) {
                                Text("编辑", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            TextButton(
                                onClick = { onDeleteBookMove(bookData) },
                                modifier = Modifier.weight(1.2f).height(24.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                                colors = ButtonDefaults.textButtonColors(containerColor = Color.Transparent)
                            ) {
                                Text("删除", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        Text(scoreText, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = scoreColor, fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
                        Text(winRateText, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                            color = fontColor.copy(alpha = 0.7f),
                            modifier = Modifier.weight(1.5f), textAlign = TextAlign.Center)
                        if (hasLocal && !isCloud) {
                            Text("${bookData.winNum}/${bookData.drawNum}/${bookData.loseNum}",
                                fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                                color = fontColor.copy(alpha = 0.7f),
                                modifier = Modifier.weight(2f), textAlign = TextAlign.Center)
                            Text(bookData.note.ifEmpty { "-" },
                                fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                                color = fontColor.copy(alpha = 0.7f),
                                maxLines = 1, modifier = Modifier.weight(2f))
                        } else if (hasLocal && isCloud) {
                            Text("", modifier = Modifier.weight(2f))
                            Text("", modifier = Modifier.weight(2f))
                        }
                        if (hasCloud && isCloud) {
                            Text(if (bookData.rank > 0) "${bookData.rank}" else "-",
                                fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(1.2f), textAlign = TextAlign.Center)
                            Text(bookData.note.ifEmpty { "-" },
                                fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                                color = fontColor.copy(alpha = 0.7f),
                                maxLines = 1, modifier = Modifier.weight(2f))
                        } else if (hasCloud && !isCloud) {
                            Text("", modifier = Modifier.weight(1.2f))
                            Text("", modifier = Modifier.weight(2f))
                        }
                    }
                }
            }  // forEachIndexed
            }  // CompositionLocalProvider
        }
    }
}

@Composable
private fun BookTableRow(
    bookData: BookData,
    boardState: BoardState,
    index: Int,
    onClick: (String) -> Unit
) {
    val move = Move.fromUcci(bookData.move)
    val chineseMove = if (move != null) {
        val piece = boardState[move.from]
        move.copy(piece = piece).toChineseNotation(boardState)
    } else {
        bookData.move
    }

    val scoreColor = when {
        bookData.score > 0 -> Color(0xFF4CAF50)  // 绿色
        else -> Color(0xFFC0392B)  // 0分或负分用红色
    }
    val scoreText = if (bookData.score > 0) "+${bookData.score}" else "${bookData.score}"

    val isCloud = bookData.source == "cloud"
    val bgColor = when {
        isCloud -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f)
        index % 2 == 0 -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    }

    // 胜/和/负: 本地库始终显示数字(含0)，云库显示 "-"
    val winText = if (isCloud) "-" else "${bookData.winNum}"
    val drawText = if (isCloud) "-" else "${bookData.drawNum}"
    val loseText = if (isCloud) "-" else "${bookData.loseNum}"

    val noteText = bookData.note.ifEmpty { "-" }
    val sourceText = if (isCloud) "云库" else bookData.source

    Surface(
        onClick = { onClick(bookData.move) },
        color = bgColor,
        shape = MaterialTheme.shapes.extraSmall
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                chineseMove, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(ColWeight[0])
            )
            Text(
                scoreText, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = scoreColor,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(ColWeight[1]),
                textAlign = TextAlign.Center
            )
            Text(
                "${(bookData.winRate * 100).toInt()}%",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(ColWeight[2]),
                textAlign = TextAlign.Center
            )
            Text(
                winText, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(ColWeight[3]),
                textAlign = TextAlign.Center
            )
            Text(
                drawText, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(ColWeight[4]),
                textAlign = TextAlign.Center
            )
            Text(
                loseText, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(ColWeight[5]),
                textAlign = TextAlign.Center
            )
            Text(
                noteText, fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1,
                modifier = Modifier.weight(ColWeight[6])
            )
            Text(
                sourceText, fontSize = 11.sp,
                color = if (isCloud) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.weight(ColWeight[7]),
                textAlign = TextAlign.Center
            )
        }
    }
}

// ─── 棋谱记录 ───

/**
 * 棋谱树渲染中传递给点击回调的信息。
 * 调用方根据 ucciPath 在 ViewModel 中重新构建主线历史并跳转到对应节点。
 */
data class NotationBranchClickInfo(val ucciPath: List<String>)

/**
 * 横向回合行数据：一个回合包含红方着法 + 可选的黑方着法。
 * boardBeforeRed / boardAfterRed 用于分支弹窗中计算子节点着法的中文记谱。
 */
private data class RoundRowData(
    val roundNumber: Int,
    val redNode: GameNode,
    val redNotation: String,
    val boardBeforeRed: BoardState,
    val boardAfterRed: BoardState,
    val isRedCurrent: Boolean,
    val redComment: String,
    val blackNode: GameNode?,
    val blackNotation: String?,
    val boardBeforeBlack: BoardState?,
    val boardAfterBlack: BoardState?,
    val isBlackCurrent: Boolean,
    val blackComment: String
) {
    val redVariationCount: Int get() = redNode.parent?.children?.size?.takeIf { it > 1 } ?: 0
    val blackVariationCount: Int get() = blackNode?.parent?.children?.size?.takeIf { it > 1 } ?: 0
}

@Composable
private fun GameRecordContent(
    uiState: GameUiState,
    onBranchClick: (NotationBranchClickInfo) -> Unit,
    onCommentChange: (List<String>, String) -> Unit
) {
    val root = uiState.rootNode
    var isCommentPanelOpen by remember { mutableStateOf(false) }
    var commentOffset by remember { mutableStateOf(androidx.compose.ui.unit.IntOffset(0, 0)) }
    val fontColor = Color(uiState.panelFontColor)

    if (root == null) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "暂无走棋记录",
                fontSize = 12.sp,
                color = fontColor.copy(alpha = 0.4f)
            )
        }
        return
    }

    val currentPath = uiState.currentNode?.toUcciPath() ?: emptyList()
    val initialBoard = BoardState.fromFen(root.fen)
    val rounds = remember(root, currentPath, uiState.commentRevision) { collectRounds(root, initialBoard, currentPath) }

    val currentRoundIdx = rounds.indexOfFirst { it.isRedCurrent || it.isBlackCurrent }
    val listState = rememberLazyListState()
    LaunchedEffect(currentRoundIdx) {
        if (currentRoundIdx >= 0) {
            listState.animateScrollToItem(currentRoundIdx)
        }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items(rounds, key = { "r${it.roundNumber}" }) { round ->
                RoundRow(
                    round = round,
                    onMoveClick = { node ->
                        onBranchClick(NotationBranchClickInfo(node.toUcciPath()))
                    },
                    onCommentClick = { node ->
                        onBranchClick(NotationBranchClickInfo(node.toUcciPath()))
                        isCommentPanelOpen = true
                        commentOffset = androidx.compose.ui.unit.IntOffset(0, 0)
                    },
                    onBranchSelect = { childNode ->
                        onBranchClick(NotationBranchClickInfo(childNode.toUcciPath()))
                    },
                    fontColor = fontColor
                )
            }
        }

        if (isCommentPanelOpen && uiState.currentNode != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { commentOffset }
                    .padding(top = 12.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            commentOffset = androidx.compose.ui.unit.IntOffset(
                                commentOffset.x + dragAmount.x.toInt(),
                                commentOffset.y + dragAmount.y.toInt()
                            )
                        }
                    },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                shadowElevation = 8.dp,
                tonalElevation = 2.dp
            ) {
                Column(modifier = Modifier.widthIn(max = 320.dp).padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { isCommentPanelOpen = false }) {
                            Text("关闭")
                        }
                    }
                    OutlinedTextField(
                        value = uiState.currentComment,
                        onValueChange = { onCommentChange(currentPath, it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp, max = 220.dp),
                        textStyle = LocalTextStyle.current.copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        placeholder = { Text("输入备注") },
                        minLines = 4
                    )
                }
            }
        }
    }
}

/**
 * 沿主线收集回合对：每回合 = 红方一步 + 黑方一步。
 * 奇数步（只有红方无黑方）时 blackNode 为 null。
 * 同时记录每步应用后的 boardState，供分支弹窗计算中文记谱。
 */
private fun collectRounds(
    root: GameNode,
    initialBoard: BoardState,
    currentUcciPath: List<String>
): List<RoundRowData> {
    val rounds = mutableListOf<RoundRowData>()
    var node = root
    var board = initialBoard
    var roundNum = 1

    while (node.children.isNotEmpty()) {
        val redChild = selectDisplayChild(node, currentUcciPath) ?: break
        val redMove = redChild.move ?: break
        val boardBeforeRed = board
        val redNotation = redMove.toChineseNotation(boardBeforeRed)
        val redComment = redChild.comment
        val isRedCurrent = (redChild.toUcciPath() == currentUcciPath)
        board = board.makeMove(redMove)
        val boardAfterRed = board

        var blackNode: GameNode? = null
        var blackNotation: String? = null
        var boardBeforeBlack: BoardState? = null
        var boardAfterBlack: BoardState? = null
        var isBlackCurrent = false
        var blackComment = ""

        if (redChild.children.isNotEmpty()) {
            val blackChild = selectDisplayChild(redChild, currentUcciPath) ?: break
            val blackMove = blackChild.move ?: break
            boardBeforeBlack = board
            blackNode = blackChild
            blackNotation = blackMove.toChineseNotation(boardBeforeBlack)
            blackComment = blackChild.comment
            isBlackCurrent = (blackChild.toUcciPath() == currentUcciPath)
            board = board.makeMove(blackMove)
            boardAfterBlack = board
            node = blackChild
        } else {
            node = redChild
        }

        rounds.add(RoundRowData(
            roundNumber = roundNum,
            redNode = redChild,
            redNotation = redNotation,
            boardBeforeRed = boardBeforeRed,
            boardAfterRed = boardAfterRed,
            isRedCurrent = isRedCurrent,
            redComment = redComment,
            blackNode = blackNode,
            blackNotation = blackNotation,
            boardBeforeBlack = boardBeforeBlack,
            boardAfterBlack = boardAfterBlack,
            isBlackCurrent = isBlackCurrent,
            blackComment = blackComment
        ))
        roundNum++
    }
    return rounds
}

private fun selectDisplayChild(node: GameNode, currentUcciPath: List<String>): GameNode? {
    val nextMove = currentUcciPath.getOrNull(node.depth)
    if (nextMove != null) {
        node.children.firstOrNull { it.move?.toUcci() == nextMove }?.let { return it }
    }
    return node.children.firstOrNull()
}

/**
 * 横向单行渲染一个回合。
 * 红方着法固定在左侧，黑方着法固定在右侧；分支标记贴在对应着法旁边。
 */
@Composable
private fun RoundRow(
    round: RoundRowData,
    onMoveClick: (GameNode) -> Unit,
    onCommentClick: (GameNode) -> Unit,
    onBranchSelect: (GameNode) -> Unit,
    fontColor: Color = Color.Black
) {
    var showRedBranchMenu by remember { mutableStateOf(false) }
    var showBlackBranchMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 回合号
        Text(
            "${round.roundNumber}.",
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = fontColor,
            modifier = Modifier.width(28.dp),
            textAlign = TextAlign.End
        )

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Text(
                round.redNotation,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (round.isRedCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (round.isRedCurrent) MaterialTheme.colorScheme.primary else fontColor,
                maxLines = 1,
                modifier = Modifier
                    .background(
                        if (round.isRedCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        else Color.Transparent,
                        shape = MaterialTheme.shapes.extraSmall
                    )
                    .clickable { onMoveClick(round.redNode) }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            )

            if (round.redComment.isNotBlank()) {
                CommentMarker(onClick = { onCommentClick(round.redNode) })
            }

            if (round.redVariationCount > 1) {
                BranchMarker(
                    label = "${round.redNode.branchIndex + 1}/${round.redVariationCount}",
                    expanded = showRedBranchMenu,
                    onToggle = { showRedBranchMenu = !showRedBranchMenu },
                    onDismiss = { showRedBranchMenu = false }
                ) {
                    round.redNode.parent?.children?.forEachIndexed { index, child ->
                        val childMove = child.move
                        if (childMove != null) {
                            BranchMenuItem(
                                label = childMove.toChineseNotation(round.boardBeforeRed),
                                isMain = index == 0,
                                onClick = {
                                    showRedBranchMenu = false
                                    onBranchSelect(child)
                                }
                            )
                        }
                    }
                }
            }
        }

        if (round.blackNode != null && round.blackNotation != null) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start
            ) {
                Text(
                    round.blackNotation,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (round.isBlackCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (round.isBlackCurrent) MaterialTheme.colorScheme.primary else fontColor,
                    maxLines = 1,
                    modifier = Modifier
                        .background(
                            if (round.isBlackCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            else Color.Transparent,
                            shape = MaterialTheme.shapes.extraSmall
                        )
                        .clickable { onMoveClick(round.blackNode!!) }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )

                if (round.blackComment.isNotBlank()) {
                    CommentMarker(onClick = { onCommentClick(round.blackNode) })
                }

                if (round.blackVariationCount > 1) {
                    BranchMarker(
                        label = "${round.blackNode.branchIndex + 1}/${round.blackVariationCount}",
                        expanded = showBlackBranchMenu,
                        onToggle = { showBlackBranchMenu = !showBlackBranchMenu },
                        onDismiss = { showBlackBranchMenu = false }
                    ) {
                        round.blackNode.parent?.children?.forEachIndexed { index, child ->
                            val childMove = child.move
                            if (childMove != null) {
                                BranchMenuItem(
                                    label = childMove.toChineseNotation(round.boardBeforeBlack!!),
                                    isMain = index == 0,
                                    onClick = {
                                        showBlackBranchMenu = false
                                        onBranchSelect(child)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

/**
 * 分支标记按钮 + DropdownMenu 容器。
 * 样式：紧凑的 2A/3A 文字按钮，点击展开分支列表。
 */
@Composable
private fun CommentMarker(onClick: () -> Unit) {
    Text(
        "注",
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clickable { onClick() }
            .padding(start = 2.dp, end = 2.dp, top = 1.dp, bottom = 1.dp)
    )
}

/**
 * 分支标记按钮 + DropdownMenu 容器。
 * 样式：紧凑的 2A/3A 文字按钮，点击展开分支列表。
 */
@Composable
private fun BranchMarker(
    label: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Box {
        Text(
            label,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clickable { onToggle() }
                .padding(horizontal = 3.dp, vertical = 2.dp)
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss
        ) {
            content()
        }
    }
}

/**
 * 分支菜单项：主线用 ★ 前缀标记。
 */
@Composable
private fun ColumnScope.BranchMenuItem(
    label: String,
    isMain: Boolean,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Text(
                if (isMain) "★ $label" else label,
                fontSize = 13.sp,
                fontWeight = if (isMain) FontWeight.SemiBold else FontWeight.Normal
            )
        },
        onClick = onClick
    )
}

// ─── 底部导航栏 ───

@Composable
private fun BottomNavBar(
    uiState: GameUiState,
    onFirst: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
    onBook: () -> Unit,
    onBookEditManager: () -> Unit,
    onCloudBook: () -> Unit,
    onFileManager: () -> Unit,
    onLink: () -> Unit,
    onSkin: () -> Unit,
    onArrow: () -> Unit,
    onBackground: () -> Unit,
    onScheme: () -> Unit,  // UI方案按钮
    onManual: () -> Unit,
    opacity: Float = 1f
) {
    val navBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val bookTint by animateColorAsState(
        targetValue = if (uiState.enableBook) MaterialTheme.colorScheme.primary
                      else Color.Black,
        label = "bookTint"
    )
    val cloudTint by animateColorAsState(
        targetValue = if (uiState.enableCloudBook) MaterialTheme.colorScheme.primary
                      else Color.Black.copy(alpha = 0.6f),
        label = "cloudTint"
    )
    val fileTint by animateColorAsState(
        targetValue = if (uiState.showFileManager) MaterialTheme.colorScheme.primary
                      else Color.Black.copy(alpha = 0.6f),
        label = "fileTint"
    )
    val bookEditTint by animateColorAsState(
        targetValue = if (uiState.showBookEditManager) MaterialTheme.colorScheme.primary
                      else Color.Black.copy(alpha = 0.6f),
        label = "bookEditTint"
    )
    val linkTint by animateColorAsState(
        targetValue = if (uiState.linkServiceRunning) MaterialTheme.colorScheme.primary
                      else Color.Black.copy(alpha = 0.6f),
        label = "linkTint"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = (navBarHeight - 3.dp).coerceAtLeast(0.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = opacity))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 2.dp, vertical = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 最前按钮
        ToolbarIcon(
            icon = Icons.Filled.SkipPrevious,
            contentDescription = "最前",
            onClick = onFirst,
            enabled = uiState.canUndo,
            buttonSize = 32.dp,
            iconSize = 30.dp,
            tint = if (uiState.canUndo) Color.Black else Color.Black.copy(alpha = 0.25f)
        )

        Spacer(modifier = Modifier.width(20.dp))

        // 上一步按钮
        ToolbarIcon(
            icon = Icons.Filled.NavigateBefore,
            contentDescription = "上一步",
            onClick = onPrevious,
            enabled = uiState.canUndo,
            buttonSize = 32.dp,
            iconSize = 30.dp,
            tint = if (uiState.canUndo) Color.Black else Color.Black.copy(alpha = 0.25f)
        )

        Spacer(modifier = Modifier.width(10.dp))

        // 下一步按钮
        ToolbarIcon(
            icon = Icons.Filled.NavigateNext,
            contentDescription = "下一步",
            onClick = onNext,
            enabled = uiState.canRedo,
            buttonSize = 32.dp,
            iconSize = 30.dp,
            tint = if (uiState.canRedo) Color.Black else Color.Black.copy(alpha = 0.25f)
        )

        Spacer(modifier = Modifier.width(10.dp))

        // 最末按钮
        ToolbarIcon(
            icon = Icons.Filled.SkipNext,
            contentDescription = "最末",
            onClick = onLast,
            enabled = uiState.canRedo,
            buttonSize = 32.dp,
            iconSize = 30.dp,
            tint = if (uiState.canRedo) Color.Black else Color.Black.copy(alpha = 0.25f)
        )

        // 打谱按钮
        ToolbarIcon(
            icon = Icons.Filled.School,
            contentDescription = "打谱",
            onClick = onManual
        )

        // 开局库按钮
        ToolbarIcon(
            icon = if (uiState.enableBook) Icons.Filled.MenuBook else Icons.Outlined.MenuBook,
            contentDescription = "开局库",
            onClick = onBook,
            tint = bookTint
        )

        // 开局库编辑按钮
        ToolbarIcon(
            icon = Icons.Outlined.EditNote,
            contentDescription = "开局库编辑",
            onClick = onBookEditManager,
            tint = bookEditTint
        )

        // 云库按钮
        ToolbarIcon(
            icon = if (uiState.enableCloudBook) Icons.Filled.Cloud else Icons.Outlined.Cloud,
            contentDescription = "云库",
            onClick = onCloudBook,
            tint = cloudTint
        )

        // 连线按钮（旋转45度）
        ToolbarIcon(
            icon = if (uiState.linkServiceRunning) Icons.Filled.Link else Icons.Outlined.Link,
            contentDescription = "连线",
            onClick = onLink,
            tint = linkTint,
            iconModifier = Modifier.graphicsLayer { rotationZ = 45f }
        )

        // 皮肤按钮
        ToolbarIcon(
            icon = Icons.Outlined.Brush,
            contentDescription = "皮肤",
            onClick = onSkin
        )

        // 箭头样式按钮
        ToolbarIcon(
            icon = Icons.Filled.ArrowForward,
            contentDescription = "箭头样式",
            onClick = onArrow,
            tint = if (uiState.showArrowSheet) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.6f)
        )

        // 背景按钮
        ToolbarIcon(
            icon = Icons.Outlined.Image,
            contentDescription = "背景",
            onClick = onBackground
        )

        // UI方案按钮
        ToolbarIcon(
            icon = Icons.Outlined.Palette,
            contentDescription = "方案",
            onClick = onScheme
        )

        // 棋谱管理按钮
        ToolbarIcon(
            icon = if (uiState.showFileManager) Icons.Filled.FolderOpen else Icons.Outlined.FolderOpen,
            contentDescription = "棋谱管理",
            onClick = onFileManager,
            tint = fileTint
        )
    }
}

// ─── 棋谱管理二级按钮栏 ───

@Composable
private fun FileManagerBar(onSave: () -> Unit, onOpen: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onSave,
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)
            ) {
                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("保存", fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.width(12.dp))

            FilledTonalButton(
                onClick = onOpen,
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("打开", fontSize = 12.sp)
            }
        }
    }
}

// ─── 开局库编辑二级按钮栏 ───

@Composable
private fun BookEditManagerBar(
    onAddMove: () -> Unit,
    onSave: () -> Unit,
    onExit: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onAddMove,
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("添加招法", fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.width(10.dp))

            FilledTonalButton(
                onClick = onSave,
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("飞刀", fontSize = 12.sp)
            }

            Spacer(modifier = Modifier.width(10.dp))

            FilledTonalButton(
                onClick = onExit,
                modifier = Modifier.height(32.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
            ) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("退出", fontSize = 12.sp)
            }
        }
    }
}

// ─── 皮肤选择底部弹窗 ───

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SkinSelectionSheet(
    boardThemeId: Int,
    pieceThemeId: Int,
    pieceScale: Float = 0.9f,  // 棋子缩放比例
    pieceOffset: Pair<Float, Float> = Pair(0f, 0f),  // 棋子偏移（归一化值）
    pieceOffsetStep: Int = 5,  // 偏移步进（像素：1/5/10）
    boardScale: Float = 1.0f,  // 棋盘大小（0.5~1.0）
    boardOpacity: Float = 1.0f,  // 棋盘透明度
    pieceOpacity: Float = 1.0f,  // 棋子透明度
    boardCornerRadius: Int = 16,  // 棋盘圆角
    isCalibrating: Boolean = false,  // 是否处于校准模式
    calibError: String = "",  // 校准错误提示
    userBoardSkins: List<com.sojourners.xiangqi.ui.theme.SkinConfig>,
    userPieceSkins: List<com.sojourners.xiangqi.ui.theme.SkinConfig>,
    onBoardSelect: (Int) -> Unit,
    onPieceSelect: (Int) -> Unit,
    onRenameBoardSkin: (Int, String) -> Unit,  // (id, currentName) -> 显示重命名对话框
    onRenamePieceSkin: (Int, String) -> Unit,  // (id, currentName) -> 显示重命名对话框
    onDeleteBoardSkin: (Int, String) -> Unit,  // (id, name) -> 显示确认对话框
    onDeletePieceSkin: (Int, String) -> Unit,  // (id, name) -> 显示确认对话框
    onImportSkin: () -> Unit,
    onWebImportSkin: () -> Unit,  // 网页导入
    onIncreasePieceScale: () -> Unit,  // 放大棋子
    onDecreasePieceScale: () -> Unit,  // 缩小棋子
    onPieceOffsetChange: (Float, Float) -> Unit,  // 调整棋子偏移
    onPieceOffsetStepChange: (Int) -> Unit,  // 设置偏移步进
    onBoardScaleChange: (Float) -> Unit,  // 设置棋盘大小
    onBoardOpacityChange: (Float) -> Unit,  // 设置棋盘透明度
    onPieceOpacityChange: (Float) -> Unit,  // 设置棋子透明度
    onBoardCornerRadiusChange: (Int) -> Unit,  // 设置棋盘圆角
    onStartCalibration: () -> Unit,  // 开始校准
    onConfirmCalibration: () -> Unit,  // 确认校准
    onCancelCalibration: () -> Unit,  // 取消校准
    onClearCalibError: () -> Unit = {},  // 清除校准错误提示
    onDismiss: () -> Unit,
    compact: Boolean = false
) {
    val builtInBoards = com.sojourners.xiangqi.ui.theme.BuiltInSkins.BOARDS
    val builtInPieces = com.sojourners.xiangqi.ui.theme.BuiltInSkins.PIECES

    // 合并内置和用户皮肤
    val allBoards = builtInBoards + userBoardSkins
    val allPieces = builtInPieces + userPieceSkins

    // 当前选中的名称
    val selectedBoardName = allBoards.find { it.id == boardThemeId }?.name ?: "默认"
    val selectedPieceName = allPieces.find { it.id == pieceThemeId }?.name ?: "默认"

    // 下拉框展开状态
    var boardExpanded by remember { mutableStateOf(false) }
    var pieceExpanded by remember { mutableStateOf(false) }

    val padding = if (compact) 6.dp else 12.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(padding)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 棋盘和棋子并列显示
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 棋盘选择下拉框
            ExposedDropdownMenuBox(
                expanded = boardExpanded,
                onExpandedChange = { boardExpanded = !boardExpanded },
                modifier = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value = selectedBoardName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("棋盘", fontSize = 12.sp) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = boardExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
                )
                ExposedDropdownMenu(
                    expanded = boardExpanded,
                    onDismissRequest = { boardExpanded = false }
                ) {
                    // 内置皮肤
                    builtInBoards.forEach { skin ->
                        DropdownMenuItem(
                            text = { Text(skin.name, fontSize = 13.sp) },
                            onClick = {
                                onBoardSelect(skin.id)
                                boardExpanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                        )
                    }
                    // 用户皮肤（如果有）
                    if (userBoardSkins.isNotEmpty()) {
                        HorizontalDivider()
                        userBoardSkins.forEach { skin ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(skin.name, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            // 编辑按钮
                                            Icon(
                                                Icons.Outlined.Edit,
                                                contentDescription = "重命名",
                                                modifier = Modifier.size(16.dp).clickable {
                                                    onRenameBoardSkin(skin.id, skin.name)
                                                    boardExpanded = false
                                                },
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            // 删除按钮
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = "删除",
                                                modifier = Modifier.size(16.dp).clickable {
                                                    onDeleteBoardSkin(skin.id, skin.name)
                                                    boardExpanded = false
                                                },
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    onBoardSelect(skin.id)
                                    boardExpanded = false
                                },
                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                            )
                        }
                    }
                }
            }

            // 棋子选择下拉框
            ExposedDropdownMenuBox(
                expanded = pieceExpanded,
                onExpandedChange = { pieceExpanded = !pieceExpanded },
                modifier = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value = selectedPieceName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("棋子", fontSize = 12.sp) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = pieceExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
                )
                ExposedDropdownMenu(
                    expanded = pieceExpanded,
                    onDismissRequest = { pieceExpanded = false }
                ) {
                    // 内置皮肤
                    builtInPieces.forEach { skin ->
                        DropdownMenuItem(
                            text = { Text(skin.name, fontSize = 13.sp) },
                            onClick = {
                                onPieceSelect(skin.id)
                                pieceExpanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                        )
                    }
                    // 用户皮肤（如果有）
                    if (userPieceSkins.isNotEmpty()) {
                        HorizontalDivider()
                        userPieceSkins.forEach { skin ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(skin.name, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            // 编辑按钮
                                            Icon(
                                                Icons.Outlined.Edit,
                                                contentDescription = "重命名",
                                                modifier = Modifier.size(16.dp).clickable {
                                                    onRenamePieceSkin(skin.id, skin.name)
                                                    pieceExpanded = false
                                                },
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            // 删除按钮
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = "删除",
                                                modifier = Modifier.size(16.dp).clickable {
                                                    onDeletePieceSkin(skin.id, skin.name)
                                                    pieceExpanded = false
                                                },
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    onPieceSelect(skin.id)
                                    pieceExpanded = false
                                },
                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                            )
                        }
                    }
                }
            }
        }

        // 圆角选择 / 校准按钮 / 校准模式下的确认取消
        if (isCalibrating) {
            // 校准模式：显示确认/取消
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("校准", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                if (calibError.isNotEmpty()) {
                    Text(calibError, fontSize = 10.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f).clickable { onClearCalibError() })
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                TextButton(onClick = onCancelCalibration, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("取消", fontSize = 12.sp)
                }
                Button(onClick = onConfirmCalibration, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)) {
                    Text("确认", fontSize = 12.sp)
                }
            }
        } else {
            // 正常模式：圆角选择 + 校准按钮（固定宽度按钮，确保对齐，间距一致）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("圆角", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FilterChip(selected = boardCornerRadius == 0, onClick = { onBoardCornerRadiusChange(0) }, label = { Text("无", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 36.dp))
                FilterChip(selected = boardCornerRadius == 4, onClick = { onBoardCornerRadiusChange(4) }, label = { Text("4", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 32.dp))
                FilterChip(selected = boardCornerRadius == 8, onClick = { onBoardCornerRadiusChange(8) }, label = { Text("8", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 32.dp))
                FilterChip(selected = boardCornerRadius == 12, onClick = { onBoardCornerRadiusChange(12) }, label = { Text("12", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 36.dp))
                FilterChip(selected = boardCornerRadius == 16, onClick = { onBoardCornerRadiusChange(16) }, label = { Text("16", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 36.dp))
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onStartCalibration, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("校准", fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 棋盘大小调整
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("棋盘的大小", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = boardScale,
                onValueChange = onBoardScaleChange,
                valueRange = 0.5f..1.0f,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            )
            Text("${(boardScale * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 棋盘透明度调整
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("棋盘透明度", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = boardOpacity,
                onValueChange = onBoardOpacityChange,
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            )
            Text("${(boardOpacity * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 棋子透明度调整
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("棋子透明度", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = pieceOpacity,
                onValueChange = onPieceOpacityChange,
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            )
            Text("${(pieceOpacity * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("偏移", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // 方向按钮
            FilterChip(selected = false, onClick = { onPieceOffsetChange(0f, -pieceOffsetStep / 80f) }, label = { Text("上", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 32.dp))
            FilterChip(selected = false, onClick = { onPieceOffsetChange(0f, pieceOffsetStep / 80f) }, label = { Text("下", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 32.dp))
            FilterChip(selected = false, onClick = { onPieceOffsetChange(-pieceOffsetStep / 80f, 0f) }, label = { Text("左", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 32.dp))
            FilterChip(selected = false, onClick = { onPieceOffsetChange(pieceOffsetStep / 80f, 0f) }, label = { Text("右", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 32.dp))
            // 步进选择按钮
            FilterChip(selected = pieceOffsetStep == 1, onClick = { onPieceOffsetStepChange(1) }, label = { Text("1", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 32.dp))
            FilterChip(selected = pieceOffsetStep == 5, onClick = { onPieceOffsetStepChange(5) }, label = { Text("5", fontSize = 12.sp) }, modifier = Modifier.height(28.dp).widthIn(min = 32.dp))
            Spacer(modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 导入和关闭按钮（固定布局，确保对齐）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onImportSkin, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                Icon(Icons.Outlined.FolderZip, contentDescription = "本地导入", modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(2.dp))
                Text("本地导入", fontSize = 12.sp)
            }
            TextButton(onClick = onWebImportSkin, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                Icon(Icons.Outlined.Language, contentDescription = "网页导入", modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(2.dp))
                Text("网页导入", fontSize = 12.sp)
            }
            // 棋子大小调整
            Spacer(modifier = Modifier.width(4.dp))
            // 缩小按钮
            IconButton(
                onClick = onDecreasePieceScale,
                modifier = Modifier.size(28.dp),
                enabled = pieceScale > 0.6f
            ) {
                Icon(Icons.Outlined.Remove, contentDescription = "缩小", modifier = Modifier.size(16.dp))
            }
            // 显示当前大小百分比
            Text(
                "${((pieceScale / 0.9f) * 100).toInt()}%",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
            // 放大按钮
            IconButton(
                onClick = onIncreasePieceScale,
                modifier = Modifier.size(28.dp),
                enabled = pieceScale < 1.4f
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "放大", modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Text("关闭", fontSize = 12.sp)
            }
        }
    }
}

private fun formatNumber(n: Long): String = when {
    n >= 1_000_000 -> "${n / 1_000_000}M"
    n >= 1_000 -> "${n / 1_000}K"
    else -> "$n"
}

/** 皮肤网页导入对话框 */
@Composable
private fun SkinWebImportDialog(
    initialUrl: String,
    downloadedZip: String,
    onUrlChange: (String) -> Unit,
    onDownloadedZipChange: (String) -> Unit,
    onImportFromZip: (android.net.Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var showWebView by remember { mutableStateOf(false) }
    var webViewUrl by remember { mutableStateOf(initialUrl) }
    var downloadStatus by remember { mutableStateOf("") }
    var downloadedFile by remember { mutableStateOf(downloadedZip) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("网页导入皮肤") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("输入下载页网址，在网页中下载皮肤压缩包（ZIP/RAR）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)

                OutlinedTextField(
                    value = webViewUrl,
                    onValueChange = { webViewUrl = it; onUrlChange(it) },
                    label = { Text("下载页网址") },
                    placeholder = { Text("蓝奏云、网盘分享链接等") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showWebView = true },
                        modifier = Modifier.weight(1f),
                        enabled = webViewUrl.isNotBlank()
                    ) {
                        Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("打开网页")
                    }
                    if (downloadedFile.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = {
                                // 从下载的文件导入皮肤
                                val file = java.io.File(downloadedFile)
                                if (file.exists()) {
                                    val uri = android.net.Uri.fromFile(file)
                                    onImportFromZip(uri)
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("导入皮肤")
                        }
                    }
                }

                if (downloadedFile.isNotEmpty()) {
                    Text("已下载: ${downloadedFile.substringAfterLast("/")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }

                if (downloadStatus.isNotEmpty()) {
                    Text(downloadStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text("皮肤包应包含 board.png（棋盘图片）和棋子图片文件（如 wk.svg、bk.svg 等，支持SVG和PNG格式）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )

    // WebView 全屏对话框
    if (showWebView) {
        SkinWebViewDialog(
            url = webViewUrl,
            onDownloadZip = { filePath ->
                downloadedFile = filePath
                onDownloadedZipChange(filePath)
                downloadStatus = "下载完成"
            },
            onDismiss = { showWebView = false }
        )
    }
}

/** WebView 全屏下载对话框 */
@Composable
private fun SkinWebViewDialog(
    url: String,
    onDownloadZip: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(true) }
    var downloadStatus by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
        ) {
            Column {
                // 标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("网页下载皮肤", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }

                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider()
                }

                // 下载状态
                if (downloadStatus.isNotEmpty()) {
                    Text(
                        downloadStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                // WebView
                AndroidView(
                    factory = { ctx ->
                        android.webkit.WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true

                            webViewClient = object : android.webkit.WebViewClient() {
                                override fun onPageStarted(view: android.webkit.WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    isLoading = true
                                }
                                override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                                    isLoading = false
                                }
                                override fun shouldOverrideUrlLoading(view: android.webkit.WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                                    return false
                                }
                            }

                            setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, contentLength ->
                                var fileName = contentDisposition?.let {
                                    Regex("filename=\"?([^\"]+)\"?").find(it)?.groupValues?.get(1)
                                } ?: downloadUrl.substringAfterLast("/").substringBefore("?")

                                downloadStatus = "正在下载: $fileName ..."
                                val cacheFile = java.io.File(context.cacheDir, "skin_webview_download_${System.currentTimeMillis()}_$fileName")

                                Thread {
                                    try {
                                        var conn = java.net.URL(downloadUrl).openConnection() as java.net.HttpURLConnection
                                        conn.setRequestProperty("User-Agent", userAgent)
                                        conn.setRequestProperty("Referer", downloadUrl)
                                        conn.connectTimeout = 30000
                                        conn.readTimeout = 60000
                                        conn.instanceFollowRedirects = false

                                        // 处理重定向
                                        var redirectCount = 0
                                        while (redirectCount < 10) {
                                            val responseCode = conn.responseCode
                                            if (responseCode == java.net.HttpURLConnection.HTTP_MOVED_PERM ||
                                                responseCode == java.net.HttpURLConnection.HTTP_MOVED_TEMP ||
                                                responseCode == java.net.HttpURLConnection.HTTP_SEE_OTHER) {
                                                val newUrl = conn.getHeaderField("Location")
                                                val urlFileName = newUrl.substringAfterLast("/").substringBefore("?")
                                                if (urlFileName.contains(".") && urlFileName.length > 3) {
                                                    fileName = urlFileName
                                                }
                                                conn.disconnect()
                                                conn = java.net.URL(newUrl).openConnection() as java.net.HttpURLConnection
                                                conn.setRequestProperty("User-Agent", userAgent)
                                                conn.connectTimeout = 30000
                                                conn.readTimeout = 60000
                                                conn.instanceFollowRedirects = false
                                                redirectCount++
                                                continue
                                            }
                                            break
                                        }

                                        conn.inputStream.buffered().use { input ->
                                            cacheFile.outputStream().buffered().use { output ->
                                                val buffer = ByteArray(8192)
                                                while (true) {
                                                    val read = input.read(buffer)
                                                    if (read <= 0) break
                                                    output.write(buffer, 0, read)
                                                }
                                            }
                                        }

                                        downloadStatus = "下载完成: $fileName"
                                        onDownloadZip(cacheFile.absolutePath)

                                    } catch (e: Exception) {
                                        downloadStatus = "下载失败: ${e.message}"
                                    }
                                }.start()
                            }

                            loadUrl(url)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

// ─── 箭头样式弹窗 ───

private val ARROW_PRESET_COLORS = listOf(
    Color(0xFFE05540),
    Color(0xFFD32F2F),
    Color(0xFFF28B30),
    Color(0xFFFFB300),
    Color(0xFFE0C23A),
    Color(0xFF4CAF50),
    Color(0xFF2E7D32),
    Color(0xFF26A69A),
    Color(0xFF00ACC1),
    Color(0xFF4088CC),
    Color(0xFF1565C0),
    Color(0xFF5C6BC0),
    Color(0xFF8E6CE6),
    Color(0xFF8E24AA),
    Color(0xFFD6D8DD),
    Color(0xFF455A64)
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ArrowSelectionSheet(
    redArrowColor: Int,
    blackArrowColor: Int,
    moveHighlightColor: Int,
    arrowOpacity: Float,
    onRedArrowColorChange: (Int) -> Unit,
    onBlackArrowColorChange: (Int) -> Unit,
    onMoveHighlightColorChange: (Int) -> Unit,
    onArrowOpacityChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("箭头样式", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onDismiss, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Text("关闭", fontSize = 12.sp)
            }
        }

        ArrowColorPalette(
            title = "红棋箭头",
            selectedColor = redArrowColor,
            onColorChange = onRedArrowColorChange
        )

        ArrowColorPalette(
            title = "黑棋箭头",
            selectedColor = blackArrowColor,
            onColorChange = onBlackArrowColorChange
        )

        ArrowColorPalette(
            title = "着法提示",
            selectedColor = moveHighlightColor,
            onColorChange = onMoveHighlightColorChange
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("箭头透明度", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = arrowOpacity,
                onValueChange = onArrowOpacityChange,
                valueRange = 0.15f..1f,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            )
            Text(
                "${(arrowOpacity * 100).toInt()}%",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArrowColorPalette(
    title: String,
    selectedColor: Int,
    onColorChange: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ARROW_PRESET_COLORS.forEach { color ->
                val selected = color.toArgb() == selectedColor
                Surface(
                    modifier = Modifier.size(34.dp).clickable { onColorChange(color.toArgb()) },
                    shape = CircleShape,
                    color = color,
                    border = BorderStroke(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    ),
                    shadowElevation = if (selected) 3.dp else 0.dp
                ) {}
            }
        }
    }
}

// ─── 背景选择弹窗 ───

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackgroundSelectionSheet(
    backgroundId: Int,
    backgroundOpacity: Float,
    topBarOpacity: Float,
    bottomBarOpacity: Float,
    infoPanelOpacity: Float,
    panelFontColor: Long,
    userBackgrounds: List<com.sojourners.xiangqi.ui.theme.BackgroundConfig>,
    onSelect: (Int) -> Unit,
    onBackgroundOpacityChange: (Float) -> Unit,
    onTopBarOpacityChange: (Float) -> Unit,
    onBottomBarOpacityChange: (Float) -> Unit,
    onInfoPanelOpacityChange: (Float) -> Unit,
    onPanelFontColorChange: (Long) -> Unit,
    onImport: () -> Unit,
    onRename: (Int, String) -> Unit,  // (id, currentName) -> 显示重命名对话框
    onDelete: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    val builtInBackgrounds = com.sojourners.xiangqi.ui.theme.BuiltInBackgrounds.BACKGROUNDS
    val allBackgrounds = builtInBackgrounds + userBackgrounds

    val selectedBackgroundName = allBackgrounds.find { it.id == backgroundId }?.name ?: "默认"

    var backgroundExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 背景下拉框
        ExposedDropdownMenuBox(
            expanded = backgroundExpanded,
            onExpandedChange = { backgroundExpanded = !backgroundExpanded },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = selectedBackgroundName,
                onValueChange = {},
                readOnly = true,
                label = { Text("背景", fontSize = 12.sp) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = backgroundExpanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
            )
            ExposedDropdownMenu(
                expanded = backgroundExpanded,
                onDismissRequest = { backgroundExpanded = false }
            ) {
                // 内置背景
                builtInBackgrounds.forEach { bg ->
                    DropdownMenuItem(
                        text = { Text(bg.name, fontSize = 13.sp) },
                        onClick = {
                            onSelect(bg.id)
                            backgroundExpanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                    )
                }
                // 用户背景（如果有）
                if (userBackgrounds.isNotEmpty()) {
                    HorizontalDivider()
                    userBackgrounds.forEach { bg ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(bg.name, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        // 编辑按钮
                                        Icon(
                                            Icons.Outlined.Edit,
                                            contentDescription = "重命名",
                                            modifier = Modifier.size(16.dp).clickable {
                                                onRename(bg.id, bg.name)
                                                backgroundExpanded = false
                                            },
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        // 删除按钮
                                        Icon(
                                            Icons.Outlined.Close,
                                            contentDescription = "删除",
                                            modifier = Modifier.size(16.dp).clickable {
                                                onDelete(bg.id, bg.name)
                                                backgroundExpanded = false
                                            },
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            },
                            onClick = {
                                onSelect(bg.id)
                                backgroundExpanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                        )
                    }
                }
            }
        }

        // 背景透明度
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("背景透明度", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = backgroundOpacity,
                onValueChange = onBackgroundOpacityChange,
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            )
            Text("${(backgroundOpacity * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }

        // 顶栏透明度
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("顶栏透明度", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = topBarOpacity,
                onValueChange = onTopBarOpacityChange,
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            )
            Text("${(topBarOpacity * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }

        // 底栏透明度
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("底栏透明度", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = bottomBarOpacity,
                onValueChange = onBottomBarOpacityChange,
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            )
            Text("${(bottomBarOpacity * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }

        // 面板透明度
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("面板透明度", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = infoPanelOpacity,
                onValueChange = onInfoPanelOpacityChange,
                valueRange = 0f..1f,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            )
            Text("${(infoPanelOpacity * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }

        // 面板字体颜色
        var showFontColorPicker by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("字体颜色", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 8种预设颜色：黑、白、深灰、浅灰、深棕、浅棕、深蓝、浅蓝
                val presetColors = listOf(
                    0xFF000000L,  // 黑
                    0xFFFFFFFFL,  // 白
                    0xFF424242L,  // 深灰
                    0xFF9E9E9EL,  // 浅灰
                    0xFF5D4037L,  // 深棕
                    0xFF8D6E63L,  // 浅棕
                    0xFF1565C0L,  // 深蓝
                    0xFF42A5F5L   // 浅蓝
                )
                presetColors.forEach { color ->
                    val isSelected = panelFontColor == color
                    Surface(
                        modifier = Modifier
                            .size(24.dp)
                            .clickable { onPanelFontColorChange(color) },
                        shape = CircleShape,
                        color = Color(color),
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                                   else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        )
                    ) {}
                }
                // 自定义颜色选择按钮
                Surface(
                    modifier = Modifier
                        .size(24.dp)
                        .clickable { showFontColorPicker = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    )
                ) {
                    Icon(
                        Icons.Default.Palette,
                        contentDescription = "自定义颜色",
                        modifier = Modifier.padding(4.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 字体颜色选择器对话框
        if (showFontColorPicker) {
            var customColor by remember { mutableStateOf(panelFontColor) }
            AlertDialog(
                onDismissRequest = { showFontColorPicker = false },
                title = { Text("选择字体颜色") },
                text = {
                    Column {
                        // 预览当前颜色
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("当前颜色:", fontSize = 12.sp)
                            Surface(
                                modifier = Modifier.size(32.dp),
                                shape = CircleShape,
                                color = Color(customColor),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {}
                            Text("示例文字", fontSize = 14.sp, color = Color(customColor))
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        // RGB滑块
                        Text("红色", fontSize = 11.sp)
                        Slider(
                            value = ((customColor shr 16) and 0xFF).toFloat(),
                            onValueChange = { red ->
                                customColor = (customColor and 0xFF00FFFF) or (red.toLong() shl 16)
                            },
                            valueRange = 0f..255f,
                            modifier = Modifier.height(20.dp)
                        )
                        Text("绿色", fontSize = 11.sp)
                        Slider(
                            value = ((customColor shr 8) and 0xFF).toFloat(),
                            onValueChange = { green ->
                                customColor = (customColor and 0xFFFF00FF) or (green.toLong() shl 8)
                            },
                            valueRange = 0f..255f,
                            modifier = Modifier.height(20.dp)
                        )
                        Text("蓝色", fontSize = 11.sp)
                        Slider(
                            value = (customColor and 0xFF).toFloat(),
                            onValueChange = { blue ->
                                customColor = (customColor and 0xFFFFFF00) or blue.toLong()
                            },
                            valueRange = 0f..255f,
                            modifier = Modifier.height(20.dp)
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        onPanelFontColorChange(customColor)
                        showFontColorPicker = false
                    }) {
                        Text("确定")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showFontColorPicker = false }) {
                        Text("取消")
                    }
                }
            )
        }

        // 导入和关闭按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onImport) {
                Icon(Icons.Outlined.Image, contentDescription = "导入", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("导入背景", fontSize = 12.sp)
            }
            TextButton(onClick = onDismiss) {
                Text("关闭", fontSize = 12.sp)
            }
        }
    }
}

// ─── UI方案选择 ───

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UiSchemeSelectionSheet(
    currentSchemeId: Int,
    schemes: List<com.sojourners.xiangqi.ui.theme.UiScheme>,
    onSelect: (com.sojourners.xiangqi.ui.theme.UiScheme) -> Unit,
    onSave: (String) -> Unit,
    onDelete: (com.sojourners.xiangqi.ui.theme.UiScheme) -> Unit,
    onRename: (com.sojourners.xiangqi.ui.theme.UiScheme, String) -> Unit,
    onShare: (com.sojourners.xiangqi.ui.theme.UiScheme, String) -> Unit,
    onMarket: () -> Unit,
    isLoggedIn: Boolean,
    onDismiss: () -> Unit
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var renameScheme by remember { mutableStateOf<com.sojourners.xiangqi.ui.theme.UiScheme?>(null) }
    var newSchemeName by remember { mutableStateOf("") }
    var shareDescription by remember { mutableStateOf("") }
    var schemeExpanded by remember { mutableStateOf(false) }

    val currentScheme = schemes.find { it.id == currentSchemeId } ?: schemes.first()
    val builtinSchemes = schemes.filter { it.isBuiltin }
    val userSchemes = schemes.filter { !it.isBuiltin }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 方案下拉框
        ExposedDropdownMenuBox(
            expanded = schemeExpanded,
            onExpandedChange = { schemeExpanded = !schemeExpanded },
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = currentScheme.name,
                onValueChange = {},
                readOnly = true,
                label = { Text("UI方案", fontSize = 12.sp) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = schemeExpanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp)
            )
            ExposedDropdownMenu(
                expanded = schemeExpanded,
                onDismissRequest = { schemeExpanded = false }
            ) {
                // 内置方案
                builtinSchemes.forEach { scheme ->
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(scheme.name, fontSize = 13.sp)
                                if (scheme.id == currentSchemeId) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("当前", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        },
                        onClick = {
                            onSelect(scheme)
                            schemeExpanded = false
                        },
                        contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                    )
                }
                // 用户自定义方案
                if (userSchemes.isNotEmpty()) {
                    HorizontalDivider()
                    userSchemes.forEach { scheme ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(scheme.name, fontSize = 13.sp)
                                    if (scheme.id == currentSchemeId) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("当前", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            },
                            onClick = {
                                onSelect(scheme)
                                schemeExpanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                            trailingIcon = {
                                Row {
                                    IconButton(
                                        onClick = { renameScheme = scheme; newSchemeName = scheme.name; showRenameDialog = true },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "重命名", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { onDelete(scheme) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "删除", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        // 保存新方案按钮
        Button(
            onClick = { showSaveDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.Add, contentDescription = "保存", modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("保存当前为新方案", fontSize = 13.sp)
        }

        // 方案市场按钮
        OutlinedButton(
            onClick = onMarket,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.CloudDownload, contentDescription = "市场", modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("方案市场", fontSize = 13.sp)
        }

        // 分享方案按钮（需要登录）
        OutlinedButton(
            onClick = { showShareDialog = true },
            modifier = Modifier.fillMaxWidth(),
            enabled = isLoggedIn && !currentScheme.isBuiltin
        ) {
            Icon(Icons.Outlined.CloudUpload, contentDescription = "分享", modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(if (isLoggedIn) "分享当前方案" else "分享（需登录）", fontSize = 13.sp)
        }

        // 关闭按钮
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("关闭", fontSize = 13.sp)
        }
    }

    // 保存新方案对话框
    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("保存新方案") },
            text = {
                OutlinedTextField(
                    value = newSchemeName,
                    onValueChange = { newSchemeName = it },
                    label = { Text("方案名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newSchemeName.isNotBlank()) {
                        onSave(newSchemeName)
                        showSaveDialog = false
                    }
                }) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    // 重命名对话框
    if (showRenameDialog && renameScheme != null) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("重命名方案") },
            text = {
                OutlinedTextField(
                    value = newSchemeName,
                    onValueChange = { newSchemeName = it },
                    label = { Text("方案名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newSchemeName.isNotBlank()) {
                        onRename(renameScheme!!, newSchemeName)
                        showRenameDialog = false
                    }
                }) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    // 分享方案对话框
    if (showShareDialog) {
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("分享方案") },
            text = {
                Column {
                    Text("方案名称: ${currentScheme.name}", fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = shareDescription,
                        onValueChange = { shareDescription = it },
                        label = { Text("描述（可选）") },
                        placeholder = { Text("介绍一下你的方案...") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onShare(currentScheme, shareDescription)
                    showShareDialog = false
                }) {
                    Text("分享")
                }
            },
            dismissButton = {
                TextButton(onClick = { showShareDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

// ─── 方案市场对话框 ───

@Composable
private fun SchemeMarketDialog(
    schemes: List<com.sojourners.xiangqi.data.settings.SharedScheme>,
    mySchemes: List<com.sojourners.xiangqi.data.settings.SharedScheme>,
    loading: Boolean,
    myLoading: Boolean,
    error: String?,
    myError: String?,
    isLoggedIn: Boolean,
    onDownload: (Int) -> Unit,
    onRefresh: (String) -> Unit,
    onLoadMySchemes: () -> Unit,
    onDeleteMyScheme: (Int) -> Unit,
    onLike: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableStateOf("rating") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("方案市场") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().height(450.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 标签选择：评分 | 下载 | 最新 | 我的
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedTab == "rating",
                        onClick = { selectedTab = "rating"; onRefresh("rating") },
                        label = { Text("点赞", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = selectedTab == "downloads",
                        onClick = { selectedTab = "downloads"; onRefresh("downloads") },
                        label = { Text("下载", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = selectedTab == "time",
                        onClick = { selectedTab = "time"; onRefresh("time") },
                        label = { Text("最新", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = selectedTab == "my",
                        onClick = {
                            if (isLoggedIn) {
                                selectedTab = "my"
                                onLoadMySchemes()
                            }
                        },
                        label = { Text(if (isLoggedIn) "我的" else "我的(需登录)", fontSize = 12.sp) }
                    )
                }

                // 加载状态
                val isLoading = if (selectedTab == "my") myLoading else loading
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                // 错误提示
                val currentError = if (selectedTab == "my") myError else error
                if (currentError != null) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text(currentError, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                }

                // 方案列表
                if (!isLoading && currentError == null) {
                    val displaySchemes = if (selectedTab == "my") mySchemes else schemes
                    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        if (displaySchemes.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    Text(if (selectedTab == "my") "您还没有上传方案" else "暂无方案", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                }
                            }
                        } else {
                            items(displaySchemes) { scheme ->
                                Card(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(scheme.name, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Outlined.Star, contentDescription = "点赞", modifier = Modifier.size(14.dp))
                                                Text(" ${scheme.ratingCount}", fontSize = 12.sp)
                                            }
                                        }
                                        Text("作者: ${scheme.authorName}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (scheme.description.isNotEmpty()) {
                                            Text(scheme.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("下载: ${scheme.downloads}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                // 我的方案显示删除按钮，否则显示点赞和下载按钮
                                                if (selectedTab == "my") {
                                                    Button(
                                                        onClick = { onDeleteMyScheme(scheme.id) },
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                                    ) {
                                                        Text("删除", fontSize = 12.sp)
                                                    }
                                                } else {
                                                    if (isLoggedIn) {
                                                        OutlinedButton(
                                                            onClick = { onLike(scheme.id) },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                                        ) {
                                                            Icon(Icons.Outlined.Star, contentDescription = "点赞", modifier = Modifier.size(12.dp))
                                                            Spacer(modifier = Modifier.width(2.dp))
                                                            Text("赞", fontSize = 11.sp)
                                                        }
                                                    }
                                                    Button(
                                                        onClick = { onDownload(scheme.id) },
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                                    ) {
                                                        Text("下载", fontSize = 12.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

// ─── 背景层 ───

@Composable
private fun BackgroundLayer(
    backgroundId: Int,
    opacity: Float,
    userBackgrounds: List<com.sojourners.xiangqi.ui.theme.BackgroundConfig>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // 获取背景路径
    val userBg = userBackgrounds.find { it.id == backgroundId }
    val bgModel = if (userBg != null) {
        "file://${userBg.path}/background.png"  // 用户背景：需要 file:// 前缀
    } else {
        val assetsPath = com.sojourners.xiangqi.ui.theme.BuiltInBackgrounds.getBackgroundPath(backgroundId)
        if (assetsPath.isNotEmpty()) {
            "file:///android_asset/$assetsPath"  // 内置背景：assets路径
        } else null
    }

    if (bgModel != null) {
        AsyncImage(
            model = bgModel,
            contentDescription = "背景",
            modifier = modifier.alpha(opacity),
            contentScale = ContentScale.Crop
        )
    }
}
