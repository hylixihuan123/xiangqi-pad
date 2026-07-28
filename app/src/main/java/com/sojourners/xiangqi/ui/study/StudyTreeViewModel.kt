package com.sojourners.xiangqi.ui.study

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sojourners.xiangqi.R
import com.sojourners.xiangqi.audio.ChessSoundManager
import com.sojourners.xiangqi.data.CblImporter
import com.sojourners.xiangqi.data.local.entity.GameRecordEntity
import com.sojourners.xiangqi.data.repository.GameRepository
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.engine.EngineManager
import com.sojourners.xiangqi.model.*
import com.sojourners.xiangqi.pgn.CblParser
import com.sojourners.xiangqi.pgn.PgnMetadata
import com.sojourners.xiangqi.pgn.PgnParser
import com.sojourners.xiangqi.pgn.XqfParser
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class InteractionMode { VIEW }
enum class StudyButtonMode { RECORD, EDIT, VIEW }

data class StudyTreeUiState(
    val boardState: BoardState = BoardState.initial(),
    val currentFen: String = BoardState.INITIAL_FEN,
    val legalMoves: List<Move> = emptyList(),
    val lastMove: Move? = null,
    val bestMoveRed: Move? = null,
    val bestMoveBlack: Move? = null,
    val selectedPos: Position? = null,
    val isFlipped: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val canGoToStart: Boolean = false,
    val canGoToEnd: Boolean = false,
    val currentDepth: Int = 0,
    val totalMainLineMoves: Int = 0,
    val hasVariations: Boolean = false,
    val variationCount: Int = 0,
    val currentBranchIndex: Int = -1,
    val variationLabels: List<String> = emptyList(),
    val variationMoves: List<Move> = emptyList(),  // 分支着法，用于棋盘箭头绘制
    val thinkData: ThinkData? = null,
    val isAnalyzing: Boolean = false,
    val currentComment: String = "",
    val title: String = "",
    val redPlayer: String = "",
    val blackPlayer: String = "",
    val result: String = "*",
    val interactionMode: InteractionMode = InteractionMode.VIEW,
    val buttonMode: StudyButtonMode = StudyButtonMode.RECORD,
    val statusMessage: String? = null,  // 提示消息
    val isLoaded: Boolean = false,
    val isAutoPlaying: Boolean = false,  // 自动播放中
    val cblGames: List<CblParser.CblGame>? = null,  // CBL 解析后的棋谱列表（待用户选择）
    val cblFileName: String = ""  // CBL 文件名（用于显示）
)

@HiltViewModel
class StudyTreeViewModel @Inject constructor(
    private val gameRepository: GameRepository,
    private val engineManager: EngineManager,
    private val settingsManager: SettingsManager,
    private val soundManager: ChessSoundManager,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(StudyTreeUiState())
    val uiState: StateFlow<StudyTreeUiState> = _uiState.asStateFlow()

    private var rootNode: GameNode? = null
    private var currentNode: GameNode? = null
    private var recordId: Long = 0
    private var localCurrentUri: Uri? = null
    private var localCurrentFileName: String? = null
    // 当前目录下棋谱文件列表（Uri, FileName），用于上/下局切换
    private var localCurrentDirFiles: List<Pair<Uri, String>> = emptyList()
    private var localCblGames: List<CblParser.CblGame>? = null
    private var localCblIndex: Int = -1
    private var pendingCblUri: Uri? = null
    private var pendingCblFileName: String? = null
    private var analysisJob: Job? = null
    private var autoPlayJob: Job? = null
    private val pvThinkCache = arrayOfNulls<ThinkData>(5)

    // 位置保存的 SharedPreferences
    private val positionSp = appContext.getSharedPreferences("chess_position", android.content.Context.MODE_PRIVATE)
    private val lastRecordSp = appContext.getSharedPreferences("last_record", android.content.Context.MODE_PRIVATE)

    // 走子音效由 ChessSoundManager 统一管理

    /** 获取SettingsManager（用于读取皮肤设置） */
    fun getSettingsManager(): SettingsManager = settingsManager

    /** 获取内置棋盘的校准数据（优先SP保存的，其次默认） */
    fun getBuiltinBoardCalib(boardId: Int): com.sojourners.xiangqi.ui.theme.SkinConfig {
        val sp = appContext.getSharedPreferences("builtin_board_calib", android.content.Context.MODE_PRIVATE)
        if (sp.contains("x1_$boardId")) {
            return com.sojourners.xiangqi.ui.theme.SkinConfig(
                id = boardId, name = "", boardWidth = 0, boardHeight = 0,
                calibX1 = sp.getFloat("x1_$boardId", 0.06f),
                calibY1 = sp.getFloat("y1_$boardId", 0.05f),
                calibX2 = sp.getFloat("x2_$boardId", 0.94f),
                calibY2 = sp.getFloat("y2_$boardId", 0.95f)
            )
        }
        return com.sojourners.xiangqi.ui.theme.BuiltInSkins.BOARDS.find { it.id == boardId }
            ?: com.sojourners.xiangqi.ui.theme.SkinConfig(0, "", 0, 0)
    }

    init {
        viewModelScope.launch {
            engineManager.thinkData.collect { td ->
                if (td != null) {
                    val idx = td.multipv - 1
                    if (idx in 0..4) pvThinkCache[idx] = td

                    val selected = pvThinkCache[0]
                    if (selected != null) {
                        val pvMoves = selected.pvMoves
                        val board = _uiState.value.boardState
                        val firstMove = if (pvMoves.isNotEmpty()) {
                            val m = Move.fromUcci(pvMoves[0])
                            if (m != null) m.copy(piece = board[m.from], captured = board[m.to]) else null
                        } else null
                        val secondMove = if (pvMoves.size >= 2) {
                            val m1 = Move.fromUcci(pvMoves[0])
                            val board2 = if (m1 != null) {
                                val p1 = board[m1.from]
                                board.makeMove(m1.copy(piece = p1, captured = board[m1.to]))
                            } else board
                            val m2 = Move.fromUcci(pvMoves[1])
                            if (m2 != null) m2.copy(piece = board2[m2.from], captured = board2[m2.to]) else null
                        } else null
                        val isRedTurn = board.redGo
                        _uiState.update {
                            it.copy(
                                thinkData = selected,
                                bestMoveRed = if (isRedTurn) firstMove else secondMove,
                                bestMoveBlack = if (isRedTurn) secondMove else firstMove
                            )
                        }
                    }
                } else {
                    pvThinkCache.fill(null)
                    _uiState.update { it.copy(thinkData = null, bestMoveRed = null, bestMoveBlack = null) }
                }
            }
        }
        // 初始化默认棋盘（初始局面）
        rootNode = GameNode.createRoot(BoardState.INITIAL_FEN)
        currentNode = rootNode
        _uiState.update {
            it.copy(
                boardState = BoardState.initial(),
                currentFen = BoardState.INITIAL_FEN,
                isLoaded = true
            )
        }
        refreshUiState()

        // 自动加载上次保存的棋谱
        viewModelScope.launch {
            val lastRecordId = lastRecordSp.getLong("last_record_id", 0L)
            if (lastRecordId > 0) {
                loadRecord(lastRecordId)
            }
        }
    }

    fun loadRecord(id: Long) {
        recordId = id
        localCurrentUri = null
        localCurrentFileName = null
        localCurrentDirFiles = emptyList()
        localCblGames = null
        localCblIndex = -1
        pendingCblUri = null
        pendingCblFileName = null
        viewModelScope.launch {
            val record = gameRepository.getRecord(id) ?: return@launch

            // 优先尝试 PGN 解析（支持分支），失败则回退 UCCI 列表
            val pgnResult = PgnParser.parse(record.moves)
            val root = if (pgnResult != null && pgnResult.root.children.isNotEmpty()) {
                pgnResult.root
            } else {
                val moves = record.moves.split(" ").filter { it.isNotBlank() }
                val comments = record.comments.split("\n")
                GameNode.fromUcciList(record.fen, moves, comments)
            }
            rootNode = root
            currentNode = root

            // 恢复上次保存的位置
            restorePosition()

            val node = currentNode ?: root
            _uiState.update {
                it.copy(
                    boardState = computeBoardAt(node),
                    currentFen = node.fen,
                    title = record.title,
                    redPlayer = record.redPlayer,
                    blackPlayer = record.blackPlayer,
                    result = record.result,
                    isLoaded = true
                )
            }
            refreshUiState()
        }
    }

    fun importPgn(pgnText: String): Boolean {
        val parseResult = PgnParser.parse(pgnText) ?: return false
        rootNode = parseResult.root
        currentNode = parseResult.root
        recordId = 0
        localCurrentUri = null
        localCurrentFileName = null
        localCurrentDirFiles = emptyList()
        localCblGames = null
        localCblIndex = -1
        pendingCblUri = null
        pendingCblFileName = null
        val m = parseResult.metadata

        _uiState.update {
            it.copy(
                boardState = BoardState.fromFen(m.fen),
                currentFen = m.fen,
                title = "${m.red} vs ${m.black}",
                redPlayer = m.red,
                blackPlayer = m.black,
                result = m.result,
                isLoaded = true
            )
        }
        refreshUiState()
        return true
    }

    /**
     * 从 SAF Uri 加载棋谱（支持 XQF、PGN、CBL、CBR）
     *
     * @param uri 用户在文件选择器中选中的文件 Uri
     * @param fileName 文件名（用于显示和判断扩展名）
     * @param dirFiles 当前目录下的棋谱文件列表（用于上/下局切换），可为空
     */
    fun loadFromUri(uri: Uri, fileName: String, dirFiles: List<Pair<Uri, String>> = emptyList()): String {
        return try {
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return "无法读取文件: $fileName"
            val dotIndex = fileName.lastIndexOf('.')
            val extension = if (dotIndex >= 0) fileName.substring(dotIndex + 1).lowercase() else ""
            val nameNoExt = if (dotIndex >= 0) fileName.substring(0, dotIndex) else fileName
            localCurrentUri = uri
            localCurrentFileName = fileName
            localCurrentDirFiles = dirFiles
            localCblGames = null
            localCblIndex = -1
            pendingCblUri = null
            pendingCblFileName = null

            when (extension) {
                "xqf" -> loadXqfFile(bytes, nameNoExt)
                "pgn" -> loadPgnFile(bytes)
                "cbl" -> loadCblFile(uri, fileName, bytes, nameNoExt)
                "cbr" -> loadCbrFile(uri, fileName, bytes, nameNoExt)
                else -> {
                    localCurrentUri = null
                    localCurrentFileName = null
                    localCurrentDirFiles = emptyList()
                    "不支持的文件格式: $extension"
                }
            }
        } catch (e: Exception) {
            localCurrentUri = null
            localCurrentFileName = null
            localCurrentDirFiles = emptyList()
            localCblGames = null
            localCblIndex = -1
            pendingCblUri = null
            pendingCblFileName = null
            "加载失败: ${e.message}"
        }
    }

    private fun loadXqfFile(bytes: ByteArray, fileName: String): String {
        val xqf = XqfParser.parse(bytes)
        if (xqf == null) return "XQF 解析失败"

        rootNode = xqf.root
        currentNode = xqf.root
        recordId = 0

        _uiState.update {
            it.copy(
                boardState = BoardState.fromFen(xqf.board.toFen()),
                currentFen = xqf.board.toFen(),
                title = xqf.title.ifEmpty { fileName },
                redPlayer = xqf.red.ifEmpty { "红方" },
                blackPlayer = xqf.black.ifEmpty { "黑方" },
                result = xqf.result,
                isLoaded = true
            )
        }
        refreshUiState()
        return "XQF 棋谱已加载: ${xqf.title}"
    }

    private fun loadPgnFile(bytes: ByteArray): String {
        val content = bytes.toString(Charsets.UTF_8)
        val parseResult = PgnParser.parse(content)
        if (parseResult == null) return "PGN 解析失败"

        rootNode = parseResult.root
        currentNode = parseResult.root
        recordId = 0
        val m = parseResult.metadata

        _uiState.update {
            it.copy(
                boardState = BoardState.fromFen(m.fen),
                currentFen = m.fen,
                title = "${m.red} vs ${m.black}",
                redPlayer = m.red,
                blackPlayer = m.black,
                result = m.result,
                isLoaded = true
            )
        }
        refreshUiState()
        return "PGN 棋谱已加载"
    }

    private fun loadCblFile(uri: Uri, fileName: String, bytes: ByteArray, nameNoExt: String): String {
        val cblFile = CblParser.parseCblFile(bytes)
            ?: return "CBL 解析失败"

        if (cblFile.games.isEmpty()) {
            return "CBL 文件中没有棋谱"
        }

        // 只有一条棋谱时直接加载
        if (cblFile.games.size == 1) {
            recordId = 0
            loadGameFromCbl(cblFile.games[0], nameNoExt)
            return "CBL 棋谱已加载: ${cblFile.games[0].metadata.title.ifEmpty { nameNoExt }}"
        }

        // 多条棋谱：暂存列表，由界面弹窗让用户选择
        pendingCblUri = uri
        pendingCblFileName = fileName
        _uiState.update {
            it.copy(
                cblGames = cblFile.games,
                cblFileName = nameNoExt,
                statusMessage = null
            )
        }
        return "CBL 已解析：共 ${cblFile.games.size} 个棋谱，请选择"
    }

    /** 用户从 CBL 选择对话框中选中一盘棋谱后调用 */
    fun selectCblGame(index: Int) {
        val games = _uiState.value.cblGames ?: return
        val game = games.getOrNull(index) ?: return
        val fileName = _uiState.value.cblFileName
        recordId = 0
        // CBL 多棋谱文件：保留当前 Uri 作为"当前文件"，用于上/下局切换
        if (pendingCblUri != null) {
            localCurrentUri = pendingCblUri
            localCurrentFileName = pendingCblFileName
        }
        localCblGames = games
        localCblIndex = index
        pendingCblUri = null
        pendingCblFileName = null
        loadGameFromCbl(game, fileName)
        _uiState.update { it.copy(cblGames = null, cblFileName = "") }
    }

    /** 取消 CBL 选择 */
    fun cancelCblSelection() {
        pendingCblUri = null
        pendingCblFileName = null
        _uiState.update { it.copy(cblGames = null, cblFileName = "") }
    }

    private fun loadCbrFile(uri: Uri, fileName: String, bytes: ByteArray, nameNoExt: String): String {
        val game = CblParser.parseCbrFile(bytes)
            ?: return "CBR 解析失败"

        localCblGames = null
        localCblIndex = -1

        // 入库（分类 CBR），同时加载到当前界面
        viewModelScope.launch {
            val id = CblImporter.importCbrFromUri(uri, fileName, appContext, gameRepository)
            if (id > 0) {
                recordId = id
                _uiState.update {
                    it.copy(statusMessage = "CBR 已入库: id=$id")
                }
            }
        }
        loadGameFromCbl(game, nameNoExt)
        return "CBR 棋谱已加载: ${game.metadata.title.ifEmpty { nameNoExt }}"
    }

    private fun loadGameFromCbl(game: CblParser.CblGame, fileName: String) {
        val meta = game.metadata
        rootNode = game.root
        currentNode = game.root
        if (recordId <= 0) recordId = 0

        _uiState.update {
            it.copy(
                boardState = BoardState.fromFen(game.board.toFen()),
                currentFen = game.board.toFen(),
                title = meta.title.ifEmpty { fileName },
                redPlayer = meta.red.ifEmpty { "红方" },
                blackPlayer = meta.black.ifEmpty { "黑方" },
                result = meta.result,
                isLoaded = true
            )
        }
        refreshUiState()
    }

    fun exportPgn(): String {
        val root = rootNode ?: return ""
        val state = _uiState.value
        val metadata = PgnMetadata(
            event = state.title.ifEmpty { "Casual Game" },
            red = state.redPlayer.ifBlank { "红方" },
            black = state.blackPlayer.ifBlank { "黑方" },
            result = state.result,
            fen = root.fen
        )
        return PgnParser.export(root, metadata)
    }

    fun saveToDatabase() {
        val root = rootNode ?: return
        viewModelScope.launch {
            saveRootToDatabase(root)
        }
    }

    fun copyCurrentRecordToCategory(category: String) {
        val root = rootNode ?: return
        val state = _uiState.value
        viewModelScope.launch {
            try {
                val sortOrder = gameRepository.getRecordsByCategorySync(category).size
                val entity = GameRecordEntity(
                    title = state.title.ifEmpty { "未命名棋谱" },
                    fen = root.fen,
                    moves = exportRootPgn(root, state),
                    result = state.result,
                    redPlayer = state.redPlayer,
                    blackPlayer = state.blackPlayer,
                    source = "local",
                    category = category,
                    comments = "",
                    sortOrder = sortOrder
                )
                gameRepository.saveRecord(entity)
                _uiState.update { it.copy(statusMessage = "已加入$category") }
            } catch (e: Exception) {
                _uiState.update { it.copy(statusMessage = "标记失败：${e.message}") }
            }
        }
    }

    private suspend fun saveRootToDatabase(root: GameNode): Long {
        val state = _uiState.value
        val pgn = exportRootPgn(root, state)
        val entity = if (recordId > 0) {
            val existing = gameRepository.getRecord(recordId)
            existing?.copy(
                title = state.title,
                fen = root.fen,
                moves = pgn,
                result = state.result,
                redPlayer = state.redPlayer,
                blackPlayer = state.blackPlayer,
                comments = ""
            ) ?: GameRecordEntity(
                id = recordId,
                title = state.title,
                fen = root.fen,
                moves = pgn,
                result = state.result,
                redPlayer = state.redPlayer,
                blackPlayer = state.blackPlayer,
                comments = ""
            )
        } else {
            GameRecordEntity(
                title = state.title,
                fen = root.fen,
                moves = pgn,
                result = state.result,
                redPlayer = state.redPlayer,
                blackPlayer = state.blackPlayer,
                comments = ""
            )
        }
        val newId = gameRepository.saveRecord(entity)
        recordId = newId
        lastRecordSp.edit().putLong("last_record_id", newId).apply()
        return newId
    }

    private fun exportRootPgn(root: GameNode, state: StudyTreeUiState): String {
        val metadata = PgnMetadata(
            event = state.title.ifEmpty { "Casual Game" },
            red = state.redPlayer.ifBlank { "红方" },
            black = state.blackPlayer.ifBlank { "黑方" },
            result = state.result,
            fen = root.fen
        )
        return PgnParser.export(root, metadata)
    }

    private fun collectComments(root: GameNode): List<String> {
        val result = mutableListOf<String>()
        var node: GameNode? = root
        while (node != null) {
            result.add(node.comment)
            node = if (node.children.isNotEmpty()) node.children[0] else null
        }
        return result
    }

    // ─── 导航 ───

    fun goBack() {
        val node = currentNode ?: return
        val parent = node.parent ?: return
        soundManager.playMoveSound()
        currentNode = parent
        refreshUiState()
    }

    fun goForward() {
        val node = currentNode ?: return
        if (node.children.isEmpty()) return
        // 默认走第一个子节点（主线）
        soundManager.playMoveSound()
        currentNode = node.children[0]
        refreshUiState()
    }

    fun goToStart() {
        soundManager.playMoveSound()
        currentNode = rootNode
        refreshUiState()
    }

    fun goToEnd() {
        soundManager.playMoveSound()
        currentNode = currentNode?.mainLineLeaf()
        refreshUiState()
    }

    fun selectBranch(index: Int) {
        val child = currentNode?.children?.getOrNull(index) ?: return
        soundManager.playMoveSound()
        currentNode = child
        refreshUiState()
    }

    /** 上变：往前找最近的有分支节点 */
    fun prevBranch() {
        val node = currentNode ?: return
        // 往前遍历，找最近的有多个子节点的节点
        var target: GameNode? = node.parent
        while (target != null) {
            if (target.children.size > 1) {
                soundManager.playMoveSound()
                currentNode = target
                refreshUiState()
                return
            }
            target = target.parent
        }
        // 没找到，停在开局位置
        if (rootNode?.children?.size ?: 0 > 1) {
            soundManager.playMoveSound()
            currentNode = rootNode
            refreshUiState()
        }
    }

    /** 下变：往后找最近的有分支节点 */
    fun nextBranch() {
        val node = currentNode ?: return
        // 往后遍历主线，找最近的有多个子节点的节点
        var target: GameNode? = node.children.firstOrNull()
        while (target != null) {
            if (target.children.size > 1) {
                soundManager.playMoveSound()
                currentNode = target
                refreshUiState()
                return
            }
            target = target.children.firstOrNull()
        }
        // 没找到分支
    }

    fun promoteToMainLine() {
        currentNode?.promoteChild(currentNode!!.branchIndex)
        refreshUiState()
    }

    fun deleteCurrentBranch() {
        val root = rootNode ?: return
        val node = currentNode ?: return
        if (node.isRoot) {
            _uiState.update { it.copy(statusMessage = "开局节点不能删除") }
            return
        }
        currentNode = node.deleteSelf()
        refreshUiState()
        viewModelScope.launch {
            try {
                saveRootToDatabase(root)
            } catch (e: Exception) {
                _uiState.update { it.copy(statusMessage = "自动保存失败：${e.message}") }
            }
        }
    }

    fun toggleInteractionMode() {
        _uiState.update { it.copy(interactionMode = InteractionMode.VIEW) }
    }

    fun toggleFlip() {
        _uiState.update { it.copy(isFlipped = !it.isFlipped) }
    }

    fun toggleSwitchMode() {
        _uiState.update {
            val nextMode = when (it.buttonMode) {
                StudyButtonMode.RECORD -> StudyButtonMode.EDIT
                StudyButtonMode.EDIT -> StudyButtonMode.VIEW
                StudyButtonMode.VIEW -> StudyButtonMode.RECORD
            }
            it.copy(buttonMode = nextMode)
        }
    }

    /** 上局：加载当前目录下的上一个棋谱 */
    fun prevRecord() {
        val currentUri = localCurrentUri
        if (currentUri != null) {
            prevLocalRecord()
            return
        }
        if (recordId <= 0) {
            _uiState.update { it.copy(statusMessage = "当前没有加载棋谱") }
            return
        }
        viewModelScope.launch {
            val currentRecord = gameRepository.getRecord(recordId) ?: return@launch
            val category = currentRecord.category
            val records = gameRepository.getRecordsByCategorySync(category)

            if (records.size <= 1) {
                _uiState.update { it.copy(statusMessage = "当前目录只有一条棋谱") }
                return@launch
            }

            val currentIndex = records.indexOfFirst { it.id == recordId }
            if (currentIndex <= 0) {
                _uiState.update { it.copy(statusMessage = "已经是第一条棋谱") }
                return@launch
            }

            val prevRecord = records[currentIndex - 1]
            loadRecord(prevRecord.id)
        }
    }

    /** 下局：加载当前目录下的下一个棋谱 */
    fun nextRecord() {
        val currentUri = localCurrentUri
        if (currentUri != null) {
            nextLocalRecord()
            return
        }
        if (recordId <= 0) {
            _uiState.update { it.copy(statusMessage = "当前没有加载棋谱") }
            return
        }
        viewModelScope.launch {
            val currentRecord = gameRepository.getRecord(recordId) ?: return@launch
            val category = currentRecord.category
            val records = gameRepository.getRecordsByCategorySync(category)

            if (records.size <= 1) {
                _uiState.update { it.copy(statusMessage = "当前目录只有一条棋谱") }
                return@launch
            }

            val currentIndex = records.indexOfFirst { it.id == recordId }
            if (currentIndex >= records.size - 1) {
                _uiState.update { it.copy(statusMessage = "已经是最后一条棋谱") }
                return@launch
            }

            val nextRec = records[currentIndex + 1]
            loadRecord(nextRec.id)
        }
    }

    private fun prevLocalRecord() {
        val cblGames = localCblGames
        if (cblGames != null && localCblIndex > 0) {
            loadLocalCblGame(localCblIndex - 1)
            return
        }
        loadNeighborLocalFile(-1)
    }

    private fun nextLocalRecord() {
        val cblGames = localCblGames
        if (cblGames != null && localCblIndex in 0 until cblGames.lastIndex) {
            loadLocalCblGame(localCblIndex + 1)
            return
        }
        loadNeighborLocalFile(1)
    }

    private fun loadLocalCblGame(index: Int) {
        val games = localCblGames ?: return
        val game = games.getOrNull(index) ?: return
        val fileName = localCurrentFileName?.substringBeforeLast('.') ?: _uiState.value.cblFileName
        recordId = 0
        localCblIndex = index
        loadGameFromCbl(game, fileName)
    }

    /** 基于缓存目录列表加载同目录的上/下一个棋谱文件 */
    private fun loadNeighborLocalFile(direction: Int) {
        val records = localCurrentDirFiles
        if (records.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "当前文件没有可用目录") }
            return
        }

        if (records.size <= 1) {
            _uiState.update { it.copy(statusMessage = "当前目录只有一条棋谱") }
            return
        }

        val currentUri = localCurrentUri ?: return
        val currentIndex = records.indexOfFirst { it.first == currentUri }
        if (currentIndex < 0) {
            _uiState.update { it.copy(statusMessage = "当前棋谱不在目录列表中") }
            return
        }

        val targetIndex = currentIndex + direction
        if (targetIndex !in records.indices) {
            _uiState.update { it.copy(statusMessage = if (direction < 0) "已经是第一条棋谱" else "已经是最后一条棋谱") }
            return
        }

        val (targetUri, targetName) = records[targetIndex]
        val message = loadFromUri(targetUri, targetName, records)
        _uiState.update { it.copy(statusMessage = message) }
    }

    /** 清除状态消息 */
    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    // ─── 棋盘点击 ───

    fun onSquareClick(row: Int, col: Int) {
        if (_uiState.value.isAnalyzing || _uiState.value.isAutoPlaying) return
        handleBoardClick(_uiState.value, row, col)
    }

    private fun handleBoardClick(state: StudyTreeUiState, row: Int, col: Int) {
        val selected = state.selectedPos
        if (selected == null) {
            val piece = state.boardState.board[row][col]
            if (piece == Piece.EMPTY) {
                _uiState.update { it.copy(selectedPos = null, legalMoves = emptyList()) }
                return
            }
            val pieceIsRed = Piece.isRed(piece)
            if (pieceIsRed != state.boardState.redGo) {
                _uiState.update { it.copy(selectedPos = null, legalMoves = emptyList()) }
                return
            }
            val moves = MoveGenerator.generateLegalMoves(state.boardState.board, pieceIsRed)
                .filter { it.from.row == row && it.from.col == col }
            _uiState.update { it.copy(selectedPos = Position(row, col), legalMoves = moves) }
        } else {
            val legal = state.legalMoves.firstOrNull {
                it.to.row == row && it.to.col == col
            }
            if (legal != null) {
                val fullMove = legal.copy(
                    piece = state.boardState.board[legal.from.row][legal.from.col],
                    captured = state.boardState.board[legal.to.row][legal.to.col]
                )
                addMove(fullMove)
            } else {
                val piece = state.boardState.board[row][col]
                val pieceIsRed = piece != Piece.EMPTY && Piece.isRed(piece) == state.boardState.redGo
                if (pieceIsRed) {
                    val moves = MoveGenerator.generateLegalMoves(state.boardState.board, Piece.isRed(piece))
                        .filter { it.from.row == row && it.from.col == col }
                    _uiState.update { it.copy(selectedPos = Position(row, col), legalMoves = moves) }
                } else {
                    _uiState.update { it.copy(selectedPos = null, legalMoves = emptyList()) }
                }
            }
        }
    }

    private fun addMove(move: Move) {
        val root = rootNode ?: return
        val node = currentNode ?: return
        soundManager.playMoveResult(_uiState.value.boardState, move)
        val ucci = move.toUcci()
        val existing = node.children.firstOrNull { it.move?.toUcci() == ucci }
        val shouldAutoSave = existing == null
        currentNode = existing ?: node.addVariation(move)
        refreshUiState()
        if (shouldAutoSave) {
            viewModelScope.launch {
                try {
                    saveRootToDatabase(root)
                } catch (e: Exception) {
                    _uiState.update { it.copy(statusMessage = "自动保存失败：${e.message}") }
                }
            }
        }
    }

    // ─── 引擎分析（无限分析模式） ───

    fun toggleEngineAnalysis() {
        if (_uiState.value.isAnalyzing) stopAnalysis() else startAnalysis()
    }

    private fun startAnalysis() {
        val root = rootNode ?: return
        val node = currentNode ?: return
        analysisJob?.cancel()
        _uiState.update { it.copy(isAnalyzing = true, statusMessage = null, bestMoveRed = null, bestMoveBlack = null) }
        analysisJob = viewModelScope.launch {
            try {
                // 先停止再退出，确保干净
                engineManager.stopSearch()
                delay(100)
                engineManager.quit()
                delay(200)

                // 重新初始化引擎
                val initResult = engineManager.initialize(settingsManager.getEngineOptions())
                if (initResult.isFailure) {
                    _uiState.update {
                        it.copy(
                            isAnalyzing = false,
                            statusMessage = "引擎初始化失败：${initResult.exceptionOrNull()?.message ?: ""}"
                        )
                    }
                    return@launch
                }
                engineManager.setMultiPV(1)
                delay(30)
                engineManager.startAnalysis(root.fen, node.toUcciPath())
            } catch (e: Exception) {
                _uiState.update { it.copy(isAnalyzing = false, statusMessage = "分析失败：${e.message}") }
            }
        }
    }

    private fun clearAnalysisHints() {
        pvThinkCache.fill(null)
        _uiState.update {
            it.copy(
                isAnalyzing = false,
                thinkData = null,
                bestMoveRed = null,
                bestMoveBlack = null
            )
        }
    }

    fun cleanupBeforeLeaving() {
        analysisJob?.cancel()
        analysisJob = null
        autoPlayJob?.cancel()
        autoPlayJob = null
        clearAnalysisHints()
        viewModelScope.launch {
            engineManager.stopSearch()
            delay(50)
            engineManager.quit()
        }
    }

    private fun stopAnalysis() {
        analysisJob?.cancel()
        analysisJob = null
        viewModelScope.launch {
            engineManager.stopSearch()
            delay(50)
            engineManager.quit()
            clearAnalysisHints()
        }
    }

    private fun restartAnalysisIfNeeded() {
        if (!_uiState.value.isAnalyzing) return
        val root = rootNode ?: return
        val node = currentNode ?: return
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            try {
                engineManager.restartAnalysis(root.fen, node.toUcciPath())
            } catch (_: Exception) {
                // 引擎未就绪时静默忽略，下次点击会重新初始化
            }
        }
    }

    // ─── 自动播放 ───

    fun toggleAutoPlay() {
        if (_uiState.value.isAutoPlaying) stopAutoPlay() else startAutoPlay()
    }

    private fun startAutoPlay() {
        autoPlayJob?.cancel()
        _uiState.update { it.copy(isAutoPlaying = true) }
        autoPlayJob = viewModelScope.launch {
            while (currentNode?.children?.isNotEmpty() == true) {
                delay(2000)
                goForward()
            }
            stopAutoPlay()
        }
    }

    private fun stopAutoPlay() {
        autoPlayJob?.cancel()
        autoPlayJob = null
        _uiState.update { it.copy(isAutoPlaying = false) }
    }

    fun updateTitle(title: String) { _uiState.update { it.copy(title = title) } }
    fun updateResult(result: String) { _uiState.update { it.copy(result = result) } }
    fun updatePlayers(red: String, black: String) {
        _uiState.update { it.copy(redPlayer = red, blackPlayer = black) }
    }
    fun updateComment(comment: String) {
        val root = rootNode ?: return
        val node = currentNode ?: return
        val cleanComment = sanitizeComment(comment)
        node.comment = cleanComment
        _uiState.update { it.copy(currentComment = cleanComment) }
        viewModelScope.launch {
            try {
                saveRootToDatabase(root)
            } catch (e: Exception) {
                _uiState.update { it.copy(statusMessage = "自动保存失败：${e.message}") }
            }
        }
    }

    // ─── 内部 ───

    private fun refreshUiState() {
        val node = currentNode ?: return
        val root = rootNode ?: return
        val board = computeBoardAt(node)
        // 总步数：沿当前节点所在分支的主线走到底（选择不同分支时随之变化）
        val totalMain = node.mainLineLeaf().depth

        // 分支选择显示当前节点的子节点（下一步可选着法）
        // 中文记谱需要走棋前的棋盘状态（即当前节点的棋盘），而不是走棋后的
        val children = node.children
        val varLabels = children.map { child ->
            child.move?.toChineseNotation(board) ?: ""
        }

        // 当前分支索引：在父节点的children中的位置
        val branchIdx = node.branchIndex

        // 分支着法列表（用于棋盘箭头绘制），多分支时才显示
        val varMoves = if (children.size > 1) {
            children.mapNotNull { it.move }
        } else emptyList()

        _uiState.update {
            it.copy(
                boardState = board,
                currentFen = board.toFen(),
                lastMove = node.move,
                selectedPos = null,
                legalMoves = emptyList(),
                bestMoveRed = null,
                bestMoveBlack = null,
                canGoBack = !node.isRoot,
                canGoForward = node.children.isNotEmpty(),
                canGoToStart = !node.isRoot,
                canGoToEnd = node.children.isNotEmpty(),
                currentDepth = node.depth,
                totalMainLineMoves = totalMain,
                hasVariations = children.size > 1,
                variationCount = children.size,
                currentBranchIndex = branchIdx,
                variationLabels = varLabels,
                variationMoves = varMoves,
                currentComment = sanitizeComment(node.comment)
            )
        }

        restartAnalysisIfNeeded()
    }

    private fun sanitizeComment(comment: String): String {
        return comment
            .replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace(" ", " ")
            .trim()
    }

    private fun computeBoardAt(node: GameNode): BoardState {
        val root = rootNode ?: return BoardState.initial()
        val ucciPath = node.toUcciPath()
        var board = BoardState.fromFen(root.fen)
        for (ucci in ucciPath) {
            val move = Move.fromUcci(ucci) ?: continue
            val fullMove = move.copy(
                piece = board.board[move.from.row][move.from.col],
                captured = board.board[move.to.row][move.to.col]
            )
            board = board.makeMove(fullMove)
        }
        return board
    }

    private fun countMainLineMoves(root: GameNode): Int {
        var count = 0
        var node: GameNode? = root
        while (node != null && node.children.isNotEmpty()) {
            count++
            node = node.children[0]
        }
        return count
    }

    // ─── 位置保存与恢复 ───

    /** 保存当前位置到 SharedPreferences */
    fun saveCurrentPosition() {
        if (recordId <= 0) return
        val node = currentNode ?: return
        val path = node.toUcciPath().joinToString(" ")
        positionSp.edit().putString("position_$recordId", path).apply()
    }

    /** 从 SharedPreferences 恢复位置 */
    private fun restorePosition() {
        if (recordId <= 0) return
        val savedPath = positionSp.getString("position_$recordId", "") ?: ""
        if (savedPath.isEmpty()) return

        val root = rootNode ?: return
        val ucciList = savedPath.split(" ").filter { it.isNotBlank() }

        // 从根节点沿着路径恢复
        var node = root
        for (ucci in ucciList) {
            // 查找匹配的子节点
            val child = node.children.firstOrNull { it.move?.toUcci() == ucci }
            if (child != null) {
                node = child
            } else {
                break  // 路径不匹配，停在当前位置
            }
        }
        currentNode = node
    }

    override fun onCleared() {
        super.onCleared()
        // 保存当前棋谱 ID
        if (recordId > 0) {
            lastRecordSp.edit().putLong("last_record_id", recordId).apply()
        }
        // 保存当前位置
        saveCurrentPosition()
        clearAnalysisHints()
        analysisJob?.cancel()
        analysisJob = null
        autoPlayJob?.cancel()
        autoPlayJob = null
        CoroutineScope(Dispatchers.IO).launch {
            engineManager.stopSearch()
            engineManager.quit()
        }
    }
}
