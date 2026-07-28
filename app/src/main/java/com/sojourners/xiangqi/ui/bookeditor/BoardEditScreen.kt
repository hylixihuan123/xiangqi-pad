package com.sojourners.xiangqi.ui.bookeditor

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sojourners.xiangqi.board.FenValidator
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Piece
import com.sojourners.xiangqi.ui.board.ChessBoardView
import androidx.hilt.navigation.compose.hiltViewModel
import com.sojourners.xiangqi.ui.theme.ChessRed
import com.sojourners.xiangqi.ui.theme.ChessBlack
import com.sojourners.xiangqi.ui.theme.BuiltInSkins
import coil3.compose.AsyncImage
import coil3.svg.SvgDecoder
import coil3.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardEditScreen(
    onBack: () -> Unit,
    onDone: ((String) -> Unit)? = null,
    initialFen: String = "",
    viewModel: BoardEditViewModel = hiltViewModel()
) {
    val settings = viewModel.getSettingsManager()

    var boardState by remember {
        mutableStateOf(
            if (initialFen.isNotEmpty()) BoardState.fromFen(initialFen) else BoardState.initial()
        )
    }
    var selectedPiece by remember { mutableStateOf(Piece.EMPTY) }
    var isFlipped by remember { mutableStateOf(false) }
    var isScanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    // 扫描来源: "camera" 或 "gallery"
    var scanSource by remember { mutableStateOf<String?>(null) }
    var galleryUri by remember { mutableStateOf<Uri?>(null) }

    val context = LocalContext.current

    val fen = remember(boardState) { boardState.toFen() }

    // ─── 相机扫描 ───
    val photoFile = remember { File(context.cacheDir, "chess_scan_photo.jpg") }
    val photoUri = remember { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            scanSource = "camera"
            isScanning = true
        } else {
            scanError = "拍照失败"
        }
    }

    // ─── 相册选图 ───
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            galleryUri = uri
            scanSource = "gallery"
            isScanning = true
        }
    }

    // 处理扫描触发
    LaunchedEffect(isScanning) {
        if (isScanning) {
            try {
                val result = withContext(Dispatchers.IO) {
                    // 先解码尺寸算采样率，避免大图 OOM
                    val sampleOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    when (scanSource) {
                        "camera" -> BitmapFactory.decodeFile(photoFile.absolutePath, sampleOpts)
                        "gallery" -> {
                            val uri = galleryUri ?: return@withContext null
                            context.contentResolver.openInputStream(uri)?.use { s ->
                                BitmapFactory.decodeStream(s, null, sampleOpts)
                            }
                        }
                    }
                    val maxDim = maxOf(sampleOpts.outWidth, sampleOpts.outHeight)
                    val sampleSize = if (maxDim > 1920) (maxDim / 1920f).toInt().coerceAtLeast(1) else 1

                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                    }
                    var bitmap: android.graphics.Bitmap? = when (scanSource) {
                        "camera" -> BitmapFactory.decodeFile(photoFile.absolutePath, opts)
                        "gallery" -> {
                            val uri = galleryUri ?: return@withContext null
                            context.contentResolver.openInputStream(uri)?.use { s ->
                                BitmapFactory.decodeStream(s, null, opts)
                            }
                        }
                        else -> null
                    }

                    // 相机照片处理 EXIF 旋转
                    if (bitmap != null && scanSource == "camera") {
                        val ei = androidx.exifinterface.media.ExifInterface(photoFile.absolutePath)
                        val ori = ei.getAttributeInt(
                            androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION,
                            androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
                        )
                        val m = android.graphics.Matrix()
                        when (ori) {
                            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
                        }
                        if (!m.isIdentity) {
                            val rotated = android.graphics.Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
                            if (rotated != bitmap) bitmap.recycle()
                            bitmap = rotated
                        }
                    }

                    if (bitmap != null) {
                        ChessBoardScanner.scan(bitmap, context)
                    } else null
                }
                if (result != null) {
                    boardState = result.boardState
                    scanError = if (result.confidence < 0.2f) "识别置信度较低(${(result.confidence * 100).toInt()}%)，请核对局面" else null
                } else {
                    scanError = "无法读取照片"
                }
            } catch (e: Exception) {
                scanError = "扫描失败: ${e.message}"
            }
            isScanning = false
        }
    }

    // 权限请求
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraLauncher.launch(photoUri)
        } else {
            scanError = "需要相机权限才能扫描棋盘"
        }
    }

    fun triggerScan() {
        val permCheck = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
        if (permCheck == PackageManager.PERMISSION_GRANTED) {
            cameraLauncher.launch(photoUri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun triggerPickImage() {
        galleryLauncher.launch("image/*")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("局面编辑") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    // 清空棋盘（保留双方老将）
                    IconButton(onClick = {
                        val board = Array(10) { CharArray(9) { Piece.EMPTY } }
                        board[0][4] = Piece.BLACK_KING  // 黑将
                        board[9][4] = Piece.RED_KING    // 红帅
                        boardState = BoardState(board, redGo = boardState.redGo, fullMoveNum = 1)
                    }) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = "清空（保留将帅）",
                            tint = MaterialTheme.colorScheme.error)
                    }
                    // 重置初始局面
                    IconButton(onClick = { boardState = BoardState.initial() }) {
                        Icon(Icons.Outlined.Restore, contentDescription = "重置")
                    }
                    // 翻转
                    IconButton(onClick = { isFlipped = !isFlipped }) {
                        Icon(Icons.Outlined.SwapVert, contentDescription = "翻转")
                    }
                    // 完成
                    IconButton(onClick = {
                        onDone?.invoke(fen)
                        if (onDone == null) onBack()
                    }) {
                        Icon(Icons.Filled.Done, contentDescription = "完成",
                            tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        },
        bottomBar = {
            val navBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            PieceSelector(
                selectedPiece = selectedPiece,
                redGo = boardState.redGo,
                pieceThemeId = settings.pieceThemeId,
                userPieceSkins = settings.userPieceSkins,
                onSelectPiece = { selectedPiece = it },
                onSetRedGo = { boardState = boardState.copy(redGo = true) },
                onSetBlackGo = { boardState = boardState.copy(redGo = false) },
                modifier = Modifier.padding(bottom = (navBarHeight - 3.dp).coerceAtLeast(0.dp))
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 棋盘
            // 棋盘
            val boardSkin = settings.userBoardSkins.find { it.id == settings.boardThemeId }
            val calib = boardSkin ?: viewModel.getBuiltinBoardCalib(settings.boardThemeId)
            ChessBoardView(
                boardState = boardState,
                isFlipped = isFlipped,
                isEditMode = true,
                editPiece = selectedPiece,
                onEditClick = { pos ->
                    val newBoard = Array(10) { row -> boardState.board[row].copyOf() }
                    val current = newBoard[pos.row][pos.col]
                    newBoard[pos.row][pos.col] = if (current == selectedPiece) Piece.EMPTY else selectedPiece
                    boardState = boardState.copy(board = newBoard)
                },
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

            // 扫描状态
            if (isScanning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("正在识别棋盘局面...", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            scanError?.let { err ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                ) {
                    Text(
                        err,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // FEN 展示行
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 走棋方指示
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(
                                if (boardState.redGo) Color(0xFFC0392B) else Color(0xFF2C2416),
                                shape = CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "FEN",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        fen,
                        fontSize = 11.sp,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("FEN", fen))
                            Toast.makeText(context, "FEN已复制", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ContentCopy,
                            contentDescription = "复制FEN",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = clipboard.primaryClip
                            if (clip != null && clip.itemCount > 0) {
                                val text = clip.getItemAt(0).coerceToText(context).toString()
                                try {
                                    val parsed = BoardState.fromFen(text.trim())
                                    val error = FenValidator.validate(parsed.board)
                                    if (error != null) {
                                        Toast.makeText(context, "FEN局面不合法: $error", Toast.LENGTH_SHORT).show()
                                    } else {
                                        boardState = parsed
                                        Toast.makeText(context, "FEN已粘贴", Toast.LENGTH_SHORT).show()
                                    }
                                } catch (e: Exception) {
                                    Toast.makeText(context, "剪贴板内容不是有效FEN", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ContentPaste,
                            contentDescription = "粘贴FEN",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // 拍照识谱 / 图片识谱
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = { triggerScan() },
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(
                        Icons.Outlined.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("拍照识谱", fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.width(16.dp))
                FilledTonalButton(
                    onClick = { triggerPickImage() },
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(
                        Icons.Outlined.Image,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("图片识谱", fontSize = 13.sp)
                }
            }
        }
    }
}

// ─── 棋子选择面板 ───

@Composable
private fun PieceSelector(
    selectedPiece: Char,
    redGo: Boolean,
    pieceThemeId: Int,
    userPieceSkins: List<com.sojourners.xiangqi.ui.theme.SkinConfig>,
    onSelectPiece: (Char) -> Unit,
    onSetRedGo: () -> Unit,
    onSetBlackGo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        tonalElevation = 2.dp,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            // 红方
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "红方",
                    fontSize = 11.sp,
                    color = Color(0xFFC0392B),
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.width(32.dp)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    PieceChip('K', "wk", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('A', "wa", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('B', "wb", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('R', "wr", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('N', "wn", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('C', "wc", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('P', "wp", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // 黑方
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "黑方",
                    fontSize = 11.sp,
                    color = Color(0xFF2C2416),
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.width(32.dp)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    PieceChip('k', "bk", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('a', "ba", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('b', "bb", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('r', "br", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('n', "bn", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('c', "bc", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                    PieceChip('p', "bp", selectedPiece, pieceThemeId, userPieceSkins, onSelectPiece)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))

            // 橡皮擦
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "擦除",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.width(32.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                EraserChip(selectedPiece == Piece.EMPTY) {
                    onSelectPiece(Piece.EMPTY)
                }

                Spacer(modifier = Modifier.width(8.dp))
                VerticalDivider(
                    modifier = Modifier.height(28.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                Spacer(modifier = Modifier.width(8.dp))

                // 红先
                ActionChip(
                    label = "红先",
                    isActive = redGo,
                    activeColor = Color(0xFFC0392B),
                    onClick = onSetRedGo
                )
                Spacer(modifier = Modifier.width(6.dp))
                // 黑先
                ActionChip(
                    label = "黑先",
                    isActive = !redGo,
                    activeColor = Color(0xFF2C2416),
                    onClick = onSetBlackGo
                )
            }
        }
    }
}

@Composable
private fun PieceChip(
    piece: Char,
    pieceCode: String,
    selectedPiece: Char,
    pieceThemeId: Int,
    userPieceSkins: List<com.sojourners.xiangqi.ui.theme.SkinConfig>,
    onSelect: (Char) -> Unit
) {
    val context = LocalContext.current
    val isSelected = selectedPiece == piece

    // 获取棋子图片路径（和ChessBoardView一样的方式，红方兼容r前缀）
    val altCode = BuiltInSkins.getAltPieceName(pieceCode)
    val pieceSkin = userPieceSkins.find { it.id == pieceThemeId }
    val (imagePath, isSvg) = if (pieceSkin != null) {
        // 用户皮肤
        val filePath = BuiltInSkins.getUserPieceFilePath(pieceSkin.path, pieceCode)
        if (filePath != null) {
            Pair(filePath, filePath.endsWith(".svg"))
        } else {
            Pair("${pieceSkin.path}/${pieceCode}.svg", true)
        }
    } else {
        // 内置皮肤：检查SVG和PNG（主名 + r前缀备选）
        val basePath = BuiltInSkins.getBuiltInPieceBasePath(pieceThemeId, pieceCode)
        val svgPath = "$basePath.svg"
        val pngPath = "$basePath.png"
        val altBasePath = altCode?.let { "skins/piece$pieceThemeId/$it" }
        val altSvgPath = altBasePath?.let { "$it.svg" }
        val altPngPath = altBasePath?.let { "$it.png" }
        val hasSvg = try { context.assets.open(svgPath).close(); true } catch (e: Exception) { false }
        val hasPng = try { context.assets.open(pngPath).close(); true } catch (e: Exception) { false }
        val hasAltSvg = altSvgPath != null && try { context.assets.open(altSvgPath).close(); true } catch (e: Exception) { false }
        val hasAltPng = altPngPath != null && try { context.assets.open(altPngPath).close(); true } catch (e: Exception) { false }
        when {
            hasSvg -> Pair("file:///android_asset/$svgPath", true)
            hasPng -> Pair("file:///android_asset/$pngPath", false)
            hasAltSvg -> Pair("file:///android_asset/$altSvgPath", true)
            hasAltPng -> Pair("file:///android_asset/$altPngPath", false)
            else -> Pair("file:///android_asset/$svgPath", true)
        }
    }

    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.Transparent, CircleShape)
            .border(
                width = if (isSelected) 3.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape
            )
            .clickable { onSelect(piece) },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(imagePath)
                .let { builder ->
                    if (isSvg) {
                        builder.decoderFactory(SvgDecoder.Factory())
                    } else {
                        builder
                    }
                }
                .build(),
            contentDescription = pieceCode,
            modifier = Modifier.size(36.dp)
        )
    }
}

@Composable
private fun EraserChip(
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(
                if (isSelected) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                CircleShape
            )
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Outlined.DeleteForever,
            contentDescription = "擦除",
            modifier = Modifier.size(18.dp),
            tint = if (isSelected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ActionChip(
    label: String,
    isActive: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isActive) activeColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (isActive) 1.5.dp else 0.5.dp,
                color = if (isActive) activeColor else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                fontSize = 12.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                color = if (isActive) activeColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
