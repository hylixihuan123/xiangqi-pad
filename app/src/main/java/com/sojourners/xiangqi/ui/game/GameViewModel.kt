package com.sojourners.xiangqi.ui.game

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sojourners.xiangqi.R
import com.sojourners.xiangqi.XiangqiApp
import com.sojourners.xiangqi.board.MoveValidator
import com.sojourners.xiangqi.audio.ChessSoundManager
import com.sojourners.xiangqi.book.BookManager
import com.sojourners.xiangqi.data.repository.EngineRepository
import com.sojourners.xiangqi.data.repository.GameRepository
import com.sojourners.xiangqi.engine.EngineManager
import com.sojourners.xiangqi.engine.EngineMode
import com.sojourners.xiangqi.engine.EngineState
import com.sojourners.xiangqi.engine.NnueMissingException
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.data.settings.SchemeManager
import com.sojourners.xiangqi.data.settings.SharedScheme
import com.sojourners.xiangqi.model.*
import com.sojourners.xiangqi.ui.theme.BackgroundConfig
import com.sojourners.xiangqi.ui.theme.BuiltInBackgrounds
import com.sojourners.xiangqi.ui.theme.BuiltInSkins
import com.sojourners.xiangqi.ui.theme.SkinConfig
import com.sojourners.xiangqi.ui.theme.UiScheme
import com.sojourners.xiangqi.ui.theme.BuiltInUiSchemes
import com.sojourners.xiangqi.service.AutoClickService
import com.sojourners.xiangqi.service.LinkService
import com.sojourners.xiangqi.pgn.CblParser
import com.sojourners.xiangqi.pgn.PgnParser
import com.sojourners.xiangqi.pgn.XqfParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.IInArchive
import net.sf.sevenzipjbinding.ISequentialOutStream
import net.sf.sevenzipjbinding.PropID
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import java.io.RandomAccessFile
import javax.inject.Inject

data class GameUiState(
    val boardState: BoardState = BoardState.initial(),
    val selectedPos: Position? = null,
    val legalMoves: List<Move> = emptyList(),
    val lastMove: Move? = null,
    val bestMoveRed: Move? = null,
    val bestMoveBlack: Move? = null,
    val thinkData: ThinkData? = null,
    val isFlipped: Boolean = false,
    val enginePlayRed: Boolean = false,  // 引擎执红（独立开关）
    val enginePlayBlack: Boolean = false,  // 引擎执黑（独立开关）
    val analysisMode: Boolean = false,
    val fixedTime: Int = 3000,
    val fixedDepth: Int = 0,
    val isThinking: Boolean = false,
    val enableBook: Boolean = false,
    val showHint: Boolean = true,
    val showStatusBar: Boolean = true,
    val statusMessage: String = "",
    val engineError: String? = null,
    val showBookPanel: Boolean = false,
    val bookMoves: List<BookData> = emptyList(),
    val bookDebugInfo: String = "",
    val enableCloudBook: Boolean = true,
    val cloudBookUrl: String = "",
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val moveIndex: Int = 0,
    val totalMoves: Int = 0,
    val linkServiceRunning: Boolean = false,
    val showLinkPermissionDialog: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasAccessibilityPermission: Boolean = false,
    val hasBatteryOptimizationIgnored: Boolean = false,  // 是否在电池优化白名单中
    val multiPvIndex: Int = 0,  // 当前变招层数，0=最佳
    val moveNotations: List<String> = emptyList(),  // 中文着法记录列表（主线）
    // 棋谱树（含分支+备注），加载 PGN/XQF 时填充
    val rootNode: GameNode? = null,
    val currentNode: GameNode? = null,
    val currentBranchIndex: Int = -1,  // 当前节点在父节点 children 中的位置，-1=根/无父
    val currentComment: String = "",
    val commentRevision: Int = 0,
    val showFileManager: Boolean = false,  // 棋谱管理二级按钮栏是否显示
    val showBookEditManager: Boolean = false,  // 开局库编辑二级按钮栏是否显示
    val pendingDeleteBookMove: BookData? = null,
    val editingBookMove: BookData? = null,
    val showAddBookMoveDialog: Boolean = false,
    val showAddKnifeDialog: Boolean = false,
    val addBookMoveCount: Int = 0,
    val enableSound: Boolean = true,  // 走子声音
    val isCloudEngine: Boolean = false,  // 是否使用云引擎
    val showSkinSheet: Boolean = false,  // 显示皮肤选择框
    val showArrowSheet: Boolean = false,  // 显示箭头样式选择框
    val boardThemeId: Int = 1,  // 棋盘主题ID
    val pieceThemeId: Int = 1,   // 棋子主题ID
    val pieceScale: Float = 0.9f, // 棋子缩放比例（0.6~1.4）
    val pieceOffsetX: Float = 0f, // 棋子X偏移（归一化值）
    val pieceOffsetY: Float = 0f, // 棋子Y偏移（归一化值）
    val boardOpacity: Float = 1.0f, // 棋盘透明度（0.0~1.0）
    val pieceOpacity: Float = 1.0f, // 棋子透明度（0.0~1.0）
    val boardCornerRadius: Int = 16, // 棋盘圆角（0~40）
    val redArrowColor: Int = 0xFFE05540.toInt(), // 红棋推荐箭头颜色
    val blackArrowColor: Int = 0xFF4088CC.toInt(), // 黑棋推荐箭头颜色
    val moveHighlightColor: Int = 0xFF2E7D32.toInt(), // 着法提示颜色
    val arrowOpacity: Float = 0.55f, // 推荐箭头透明度
    // 棋盘校准
    val isCalibrating: Boolean = false,  // 是否处于校准模式
    val calibX1: Float = 0.06f,  // 左上角交叉点X（归一化0~1）
    val calibY1: Float = 0.05f,  // 左上角交叉点Y（归一化0~1）
    val calibX2: Float = 0.94f,  // 右下角交叉点X（归一化0~1）
    val calibY2: Float = 0.95f,  // 右下角交叉点Y（归一化0~1）
    val calibDragging: Int = 0,  // 当前拖动的十字架：0=无, 1=左上, 2=右下
    val calibError: String = "",  // 校准错误提示
    val preservedBoardState: BoardState? = null,  // 引擎走子前保存的棋盘状态，用于PV中文着法显示
    // 背景设置
    val showBackgroundSheet: Boolean = false,  // 显示背景选择框
    val backgroundId: Int = 1,  // 当前背景ID（内置1-5，用户200+）
    val backgroundOpacity: Float = 0.3f,  // 背景透明度（0.0~1.0）
    val topBarOpacity: Float = 0.9f,  // 顶栏透明度
    val bottomBarOpacity: Float = 0.85f,  // 底栏透明度
    val infoPanelOpacity: Float = 0.8f,  // 信息面板透明度
    val panelFontColor: Long = 0xFF000000L,  // 面板字体颜色（黑色）
    val boardScale: Float = 1.0f,  // 棋盘缩放比例
    val appThemeStyle: Int = 0,  // 主题风格
    val currentSchemeName: String = "默认",  // 当前UI方案名称
    val showSchemeSheet: Boolean = false,  // 显示方案选择框
    // NNUE 下载
    val showNnueDownloadDialog: Boolean = false,  // 显示下载对话框
    val nnueDownloadUrl: String = "",  // NNUE 下载地址（蓝奏云）
    val nnueDownloadedZip: String = "",  // 已下载的压缩包路径
    val nnueDownloadProgress: Float = 0f,  // 下载进度 0-1
    val nnueDownloading: Boolean = false,  // 正在下载
    val nnueExtracting: Boolean = false,  // 正在解压
    // 连线方案
    val linkSchemeNames: List<String> = emptyList(),  // 方案名称列表
    val currentLinkSchemeId: Int = 1,  // 当前方案ID
    val currentLinkSchemeName: String = "天天JJ测评人机自动续盘",  // 当前方案名称
    val currentLinkSchemeGroups: List<KeywordGroup> = emptyList(),  // 当前方案关键词组
    val showLinkSchemeEditDialog: Boolean = false,  // 显示关键词编辑对话框
    val showAddSchemeDialog: Boolean = false,  // 显示新增方案对话框
    val autoContinue: Boolean = true,  // 自动续盘开关
    val autoSaveToFavorite: Boolean = false,  // 自动保存棋谱到收藏夹开关
    val canEditCurrentScheme: Boolean = false,  // 当前方案是否可编辑（内置方案不可编辑）
    val canDeleteCurrentScheme: Boolean = false,  // 当前方案是否可删除（内置方案不可删除）
    val cblSelectionTitle: String = "",
    val cblSelectionItems: List<CblSelectionItem> = emptyList(),
    // 悬浮球自动播放状态
    val isAutoPlaying: Boolean = false
)

data class CblSelectionItem(
    val index: Int,
    val title: String,
    val red: String,
    val black: String
)


@HiltViewModel
class GameViewModel @Inject constructor(
    private val engineRepository: EngineRepository,
    private val gameRepository: GameRepository,
    private val engineManager: EngineManager,
    private val settingsManager: SettingsManager,
    private val bookManager: BookManager,
    private val soundManager: ChessSoundManager,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(GameUiState(
        fixedTime = settingsManager.fixedTime,
        fixedDepth = settingsManager.fixedDepth,
        showHint = settingsManager.showHint,
        showStatusBar = settingsManager.showStatusBar,
        enableBook = settingsManager.enableBook,
        enableCloudBook = settingsManager.enableCloudBook,
        enableSound = settingsManager.enableSound,
        cloudBookUrl = settingsManager.cloudBookUrl,
        isCloudEngine = settingsManager.engineMode != "local",
        // 从用户保存的UI方案读取参数，而不是分散的SharedPreferences
        boardThemeId = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardThemeId ?: 1,
        pieceThemeId = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.pieceThemeId ?: 1,
        pieceScale = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.pieceScale ?: 0.9f,
        pieceOffsetX = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.pieceOffsetX ?: 0f,
        pieceOffsetY = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.pieceOffsetY ?: 0f,
        boardOpacity = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardOpacity ?: 1.0f,
        pieceOpacity = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.pieceOpacity ?: 1.0f,
        boardCornerRadius = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardCornerRadius ?: 16,
        redArrowColor = settingsManager.redArrowColor,
        blackArrowColor = settingsManager.blackArrowColor,
        moveHighlightColor = settingsManager.moveHighlightColor,
        arrowOpacity = settingsManager.arrowOpacity,
        backgroundId = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.backgroundId ?: 1,
        backgroundOpacity = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.backgroundOpacity ?: 0.7f,
        topBarOpacity = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.topBarOpacity ?: 0f,
        bottomBarOpacity = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.bottomBarOpacity ?: 0f,
        infoPanelOpacity = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.infoPanelOpacity ?: 0f,
        panelFontColor = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.panelFontColor
            ?: settingsManager.panelFontColor,
        boardScale = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardScale ?: 1.0f,
        appThemeStyle = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.appThemeStyle ?: 0,
        currentSchemeName = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.name ?: "默认",
        calibX1 = getBuiltinBoardCalib(settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardThemeId ?: 1).let {
            val boardId = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardThemeId ?: 1
            val userSkin = settingsManager.userBoardSkins.find { s -> s.id == boardId }
            (userSkin ?: it).calibX1
        },
        calibY1 = getBuiltinBoardCalib(settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardThemeId ?: 1).let {
            val boardId = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardThemeId ?: 1
            val userSkin = settingsManager.userBoardSkins.find { s -> s.id == boardId }
            (userSkin ?: it).calibY1
        },
        calibX2 = getBuiltinBoardCalib(settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardThemeId ?: 1).let {
            val boardId = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardThemeId ?: 1
            val userSkin = settingsManager.userBoardSkins.find { s -> s.id == boardId }
            (userSkin ?: it).calibX2
        },
        calibY2 = getBuiltinBoardCalib(settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardThemeId ?: 1).let {
            val boardId = settingsManager.uiSchemes.find { it.id == settingsManager.currentUiSchemeId }?.boardThemeId ?: 1
            val userSkin = settingsManager.userBoardSkins.find { s -> s.id == boardId }
            (userSkin ?: it).calibY2
        }
    ))
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    // 皮肤导入成功事件
    private val _skinImportSuccess = MutableStateFlow(SkinImportResult())
    val skinImportSuccess: StateFlow<SkinImportResult> = _skinImportSuccess.asStateFlow()

    // 用户自定义背景列表
    private val _userBackgrounds = MutableStateFlow(settingsManager.userBackgrounds)
    val userBackgrounds: StateFlow<List<BackgroundConfig>> = _userBackgrounds.asStateFlow()

    /** 刷新背景列表 */
    fun refreshBackgrounds() {
        _userBackgrounds.value = settingsManager.userBackgrounds
    }

    // ─── 方案共享功能 ───
    private val schemeManager = SchemeManager(appContext)

    // 方案市场状态
    private val _showSchemeMarket = MutableStateFlow(false)
    val showSchemeMarket: StateFlow<Boolean> = _showSchemeMarket.asStateFlow()

    private val _marketSchemes = MutableStateFlow<List<SharedScheme>>(emptyList())
    val marketSchemes: StateFlow<List<SharedScheme>> = _marketSchemes.asStateFlow()

    private val _marketLoading = MutableStateFlow(false)
    val marketLoading: StateFlow<Boolean> = _marketLoading.asStateFlow()

    private val _marketError = MutableStateFlow<String?>(null)
    val marketError: StateFlow<String?> = _marketError.asStateFlow()

    private val _shareSuccess = MutableStateFlow<String?>(null)
    val shareSuccess: StateFlow<String?> = _shareSuccess.asStateFlow()

    private val _shareError = MutableStateFlow<String?>(null)
    val shareError: StateFlow<String?> = _shareError.asStateFlow()

    // 我的方案状态
    private val _mySchemes = MutableStateFlow<List<SharedScheme>>(emptyList())
    val mySchemes: StateFlow<List<SharedScheme>> = _mySchemes.asStateFlow()

    private val _mySchemesLoading = MutableStateFlow(false)
    val mySchemesLoading: StateFlow<Boolean> = _mySchemesLoading.asStateFlow()

    private val _mySchemesError = MutableStateFlow<String?>(null)
    val mySchemesError: StateFlow<String?> = _mySchemesError.asStateFlow()

    private val _likeSuccess = MutableStateFlow<Int?>(null)  // 点赞成功的方案ID
    val likeSuccess: StateFlow<Int?> = _likeSuccess.asStateFlow()

    private val _likeError = MutableStateFlow<String?>(null)
    val likeError: StateFlow<String?> = _likeError.asStateFlow()

    fun resetSkinImportState() {
        _skinImportSuccess.value = SkinImportResult()
    }

    // 走子音效由 ChessSoundManager 统一管理

    // ─── 走棋历史：保存每一步的局面快照（用于引擎）
    // 当不在树形导航时，历史记录用于快速上/下一步导航和引擎调用
    private val boardHistory = mutableListOf(BoardState.initial())
    private val movesHistory = mutableListOf<Move>()  // 对应的着法记录
    private var historyIndex = 0  // 当前显示的局面在历史中的位置
    private var baseFen: String = BoardState.INITIAL_FEN  // 当前游戏的起始FEN

    // 树形导航：独立于简单历史记录的导航
    private var rootNode: GameNode? = null
    private var currentNode: GameNode? = null
    private var pendingCblGames: List<CblParser.CblGame> = emptyList()
    private var pendingCblName: String = ""

    // 存储各 PV 路数的思考数据（最多3路），变招时从中选取
    // SharedPreferences 监听器：设置页面修改后实时生效
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "show_hint" -> _uiState.value = _uiState.value.copy(showHint = settingsManager.showHint)
            "show_status_bar" -> _uiState.value = _uiState.value.copy(showStatusBar = settingsManager.showStatusBar)
            "enable_sound" -> _uiState.value = _uiState.value.copy(enableSound = settingsManager.enableSound)
            "red_arrow_color" -> _uiState.value = _uiState.value.copy(redArrowColor = settingsManager.redArrowColor)
            "black_arrow_color" -> _uiState.value = _uiState.value.copy(blackArrowColor = settingsManager.blackArrowColor)
            "move_highlight_color" -> _uiState.value = _uiState.value.copy(moveHighlightColor = settingsManager.moveHighlightColor)
            "arrow_opacity" -> _uiState.value = _uiState.value.copy(arrowOpacity = settingsManager.arrowOpacity)
            "enable_book" -> {
                bookManager.enableLocalBook = settingsManager.enableBook
                _uiState.value = _uiState.value.copy(enableBook = settingsManager.enableBook)
            }
            "enable_cloud_book" -> {
                bookManager.enableCloudBook = settingsManager.enableCloudBook
                _uiState.value = _uiState.value.copy(enableCloudBook = settingsManager.enableCloudBook)
            }
            "cloud_book_url" -> _uiState.value = _uiState.value.copy(cloudBookUrl = settingsManager.cloudBookUrl)
            "fixed_time" -> _uiState.value = _uiState.value.copy(fixedTime = settingsManager.fixedTime)
            "fixed_depth" -> _uiState.value = _uiState.value.copy(fixedDepth = settingsManager.fixedDepth)
            "engine_mode" -> _uiState.value = _uiState.value.copy(isCloudEngine = settingsManager.engineMode == "cloud")
        }
    }

    private val pvThinkCache = arrayOfNulls<ThinkData>(5)
    private var variationTacticList: MutableList<String>? = null

    private fun resetVariationSearch() {
        variationTacticList = null
        pvThinkCache.fill(null)
        _uiState.value = _uiState.value.copy(multiPvIndex = 0)
    }

    private fun buildVariationTacticList(redGo: Boolean): MutableList<String> {
        val board = _uiState.value.boardState.board
        val tactics = mutableListOf<String>()
        for (r1 in 0..9) {
            for (c1 in 0..8) {
                val piece = board[r1][c1]
                if (piece == Piece.EMPTY || Piece.isRed(piece) != redGo) continue
                for (r2 in 0..9) {
                    for (c2 in 0..8) {
                        if ((r1 != r2 || c1 != c2) && MoveValidator.isValidMove(board, r1, c1, r2, c2)) {
                            tactics.add(Move(Position(r1, c1), Position(r2, c2), piece).toUcci())
                        }
                    }
                }
            }
        }
        return tactics
    }

    private fun currentRootPvMove(): String? {
        val thinkData = _uiState.value.thinkData ?: run {
            return null
        }
        val rootMove = thinkData.pvMoves.firstOrNull()?.takeIf { Move.fromUcci(it) != null }
        return rootMove
    }

    // 分析模式协程 Job，用于取消旧协程避免冲突
    private var analysisJob: Job? = null

    // 分析版本号：每次走子时增加，用于过滤旧局面思考数据
    private var analysisGeneration = 0

    init {
        // 注册 SharedPreferences 监听，设置变化时实时更新 UI
        settingsManager.registerOnSharedPreferenceChangeListener(prefsListener)

        // 应用开局库设置
        bookManager.enableLocalBook = settingsManager.enableBook
        bookManager.enableCloudBook = settingsManager.enableCloudBook

        // 应用用户上次选择的UI方案（确保方案参数一致）
        val savedScheme = getCurrentScheme()
        applyScheme(savedScheme)

        // 尝试恢复上次保存的游戏状态
        val restored = restoreGameState()

        // 监听引擎思考数据，提取PV前两步作为红黑双方提示箭头
        viewModelScope.launch {
            engineManager.thinkData.collect { thinkData ->
                if (thinkData != null) {
                    // 存入对应 multipv 的缓存槽
                    val idx = thinkData.multipv - 1
                    if (idx in 0..4) pvThinkCache[idx] = thinkData

                    val incomingRootMove = thinkData.pvMoves.firstOrNull()?.takeIf { Move.fromUcci(it) != null }
                    val allPvResults = engineManager.allPvResults.value

                    val selected = allPvResults.firstOrNull()
                    if (selected != null) {
                        val rootMove = selected.pvMoves.firstOrNull()?.takeIf { Move.fromUcci(it) != null }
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
                        _uiState.value = _uiState.value.copy(
                            thinkData = selected,
                            bestMoveRed = if (isRedTurn) firstMove else secondMove,
                            bestMoveBlack = if (isRedTurn) secondMove else firstMove
                        )
                    } else {
                    }
                } else {
                    // 引擎搜索开始时清空 thinkData，走子后间隙不清空
                    val currentState = _uiState.value
                    if (currentState.enginePlayRed || currentState.enginePlayBlack) {
                        // 引擎执棋模式：仅清箭头，不清思考细节
                        pvThinkCache.fill(null)
                        _uiState.value = _uiState.value.copy(
                            bestMoveRed = null,
                            bestMoveBlack = null
                        )
                    } else {
                        // 分析模式：全部清空
                        pvThinkCache.fill(null)
                        _uiState.value = _uiState.value.copy(
                            thinkData = null,
                            bestMoveRed = null,
                            bestMoveBlack = null,
                            preservedBoardState = null
                        )
                    }
                }
            }
        }
        // 监听引擎状态
        viewModelScope.launch {
            engineManager.state.collect { engineState ->
                val thinking = engineState == EngineState.SEARCHING || engineState == EngineState.INITIALIZING
                _uiState.value = _uiState.value.copy(isThinking = thinking)
            }
        }

        // 启动时自动查询开局库
        if (settingsManager.enableBook || settingsManager.enableCloudBook) {
            viewModelScope.launch {
                val moves = bookManager.queryAll(BoardState.initial())
                _uiState.value = _uiState.value.copy(bookMoves = moves)
            }
        }
        // 引擎分析由用户手动开启，不在启动时自动运行
    }

    // ─── 棋盘操作 ───

    /** 直接执行开局库着法 */
    fun playBookMove(ucciMove: String) {
        val state = _uiState.value
        if (state.isThinking) return

        val move = Move.fromUcci(ucciMove) ?: return
        val piece = state.boardState[move.from]
        val captured = state.boardState[move.to]
        val fullMove = move.copy(piece = piece, captured = captured)

        val legalMoves = MoveGenerator.generateLegalMoves(state.boardState.board, state.boardState.redGo)
        val legalMove = legalMoves.find { it.from == move.from && it.to == move.to } ?: return
        makeMove(legalMove)
    }

    fun onSquareClick(pos: Position) {
        try {
            val state = _uiState.value
            if (state.isThinking && !state.analysisMode) return

            val clickedPiece = state.boardState.board[pos.row][pos.col]

            if (state.selectedPos != null) {
                if (pos == state.selectedPos) {
                    clearSelection()
                } else if (clickedPiece != Piece.EMPTY &&
                    Piece.sameSide(clickedPiece, state.boardState.board[state.selectedPos.row][state.selectedPos.col])
                ) {
                    selectPiece(pos)
                } else {
                    val move = state.legalMoves.find { it.to == pos }
                    if (move != null) {
                        makeMove(move)
                    }
                }
            } else {
                if (clickedPiece != Piece.EMPTY && Piece.isRed(clickedPiece) == state.boardState.redGo) {
                    selectPiece(pos)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("GameViewModel", "onSquareClick error", e)
        }
    }

    private fun selectPiece(pos: Position) {
        val state = _uiState.value
        val moves = MoveGenerator.generateLegalMoves(state.boardState.board, state.boardState.redGo)
            .filter { it.from == pos }
        _uiState.value = state.copy(selectedPos = pos, legalMoves = moves)
    }

    private fun clearSelection() {
        _uiState.value = _uiState.value.copy(selectedPos = null, legalMoves = emptyList())
    }

    private fun makeMove(move: Move) {
        val state = _uiState.value
        val captured = state.boardState[move.to]
        val fullMove = Move(move.from, move.to, state.boardState[move.from], captured)
        soundManager.playMoveResult(state.boardState, fullMove)
        val newBoard = state.boardState.makeMove(fullMove)

        // 如果当前不在历史末尾，截断后面的记录
        if (historyIndex < boardHistory.size - 1) {
            boardHistory.subList(historyIndex + 1, boardHistory.size).clear()
            movesHistory.subList(historyIndex, movesHistory.size).clear()
        }
        boardHistory.add(newBoard)
        movesHistory.add(fullMove)
        historyIndex = boardHistory.size - 1

        // 同步树形导航
        if (rootNode != null) {
            val cur = currentNode ?: rootNode!!
            // 查找是否已有相同着法的子节点
            val existing = cur.children.firstOrNull { it.move?.toUcci() == fullMove.toUcci() }
            val newNode = if (existing != null) {
                existing
            } else {
                val n = GameNode(fullMove, cur)
                cur.children.add(0, n)  // 主线放第一位
                n
            }
            currentNode = newNode
        } else {
            // 空棋盘下创建树形根节点，只记录主线
            val root = GameNode.createRoot(state.boardState.toFen())
            val newNode = GameNode(fullMove, root)
            root.children.add(newNode)
            rootNode = root
            currentNode = newNode
        }

        _uiState.value = state.copy(
            boardState = newBoard,
            selectedPos = null,
            legalMoves = emptyList(),
            lastMove = move,
            engineError = null,
            statusMessage = "",
            canUndo = historyIndex > 0,
            canRedo = false,
            moveIndex = historyIndex,
            totalMoves = movesHistory.size,
            moveNotations = computeMoveNotations(),
            rootNode = rootNode,
            currentNode = currentNode,
            currentBranchIndex = currentNode?.branchIndex ?: -1,
            currentComment = currentNode?.comment ?: ""
        )

        // 新局面清空上一局面的变招列表
        resetVariationSearch()

        // 新局面的开局库查询（本地库或云库任一开启时自动刷新）
        if (state.enableBook || state.enableCloudBook) {
            viewModelScope.launch {
                val moves = bookManager.queryAll(newBoard)
                _uiState.value = _uiState.value.copy(bookMoves = moves)
            }
        }

        checkEngineGo()

        // 分析模式下热重启分析新局面（协程异步，遵守UCCI协议时序）
        if (state.analysisMode) {
            // 1. 立即清空所有思考数据和箭头（同步，防止旧数据污染UI）
            pvThinkCache.fill(null)
            _uiState.value = _uiState.value.copy(
                multiPvIndex = 0,
                bestMoveRed = null,
                bestMoveBlack = null,
                preservedBoardState = null,
                statusMessage = "分析中..."
            )
            // 2. 取消旧的分析Job，用新协程异步安全处理
            analysisJob?.cancel()
            analysisJob = viewModelScope.launch {
                // 先命令引擎停止当前局面的搜索
                engineManager.stopSearch()
                // 关键：给引擎搜索线程留出安全退出的收尾时间
                delay(100)
                // 重置MultiPV
                engineManager.setMultiPV(1)
                // 重新启动新局面的分析（发送position和go）
                engineManager.startAnalysis(baseFen, getUcciMoveList())
            }
        }

        // 保存游戏状态（中途退出恢复）
        saveGameState()
    }

    // ─── 游戏状态保存/恢复 ───

    /** 保存当前游戏状态到SharedPreferences */
    private fun saveGameState() {
        val state = _uiState.value
        val fen = state.boardState.toFen()
        val moves = getUcciMoveList().joinToString(",")
        val redGo = state.boardState.redGo
        settingsManager.savedGameFen = fen
        settingsManager.savedGameMoves = moves
        settingsManager.savedGameRedGo = redGo
        settingsManager.savedGameTime = System.currentTimeMillis()
    }

    /** 恢复保存的游戏状态 */
    private fun restoreGameState(): Boolean {
        val savedFen = settingsManager.savedGameFen
        if (savedFen.isEmpty()) return false

        // 检查保存时间（7天内有效）
        val savedTime = settingsManager.savedGameTime
        if (savedTime > 0 && System.currentTimeMillis() - savedTime > 7 * 24 * 60 * 60 * 1000) {
            settingsManager.clearSavedGame()
            return false
        }

        try {
            val boardState = BoardState.fromFen(savedFen)
            val movesStr = settingsManager.savedGameMoves
            val moves = if (movesStr.isNotEmpty()) movesStr.split(",").map { it.trim() } else emptyList()

            // 重建历史记录
            boardHistory.clear()
            movesHistory.clear()
            boardHistory.add(BoardState.initial())

            // 同步重建树形导航：以初始局面为根，逐着添加为主线
            val root = GameNode.createRoot(BoardState.INITIAL_FEN)
            var node = root

            var currentBoard = BoardState.initial()
            for (ucci in moves) {
                val move = Move.fromUcci(ucci)
                if (move != null) {
                    val piece = currentBoard[move.from]
                    val captured = currentBoard[move.to]
                    currentBoard = currentBoard.makeMove(Move(move.from, move.to, piece, captured))
                    boardHistory.add(currentBoard)
                    val fullMove = Move(move.from, move.to, piece, captured)
                    movesHistory.add(fullMove)
                    // 添加为当前节点的主线子节点
                    val child = GameNode(fullMove, node)
                    node.children.add(child)
                    node = child
                }
            }
            historyIndex = boardHistory.size - 1

            // 同步树形导航状态
            rootNode = root
            currentNode = node

            // 使用copy保留现有UI参数，只更新游戏状态相关字段
            _uiState.value = _uiState.value.copy(
                boardState = boardState,
                canUndo = historyIndex > 0,
                canRedo = false,
                moveIndex = historyIndex,
                totalMoves = movesHistory.size,
                moveNotations = computeMoveNotations(),
                rootNode = rootNode,
                currentNode = currentNode,
                currentBranchIndex = currentNode?.branchIndex ?: -1,
                currentComment = currentNode?.comment ?: ""
            )
            return true
        } catch (e: Exception) {
            settingsManager.clearSavedGame()
            return false
        }
    }

    // ─── 引擎控制 ───

    /** 切换引擎执红 */
    fun toggleEngineRed() {
        val state = _uiState.value
        if (state.enginePlayRed) {
            // 关闭引擎执红：先更新状态，再判断是否需要继续运行
            _uiState.value = _uiState.value.copy(enginePlayRed = false)
            val newState = _uiState.value
            if (!newState.enginePlayRed && !newState.enginePlayBlack && !newState.analysisMode) {
                stopEngine()
            } else {
                checkEngineGo()
            }
        } else {
            // 开启引擎执红，强制停止分析模式再初始化
            analysisJob?.cancel()
            analysisJob = null
            // ★修复：停止搜索时保留 thinkData，不清空
            viewModelScope.launch {
                engineManager.strategyStopSearch()
            }
            _uiState.value = _uiState.value.copy(
                enginePlayRed = true,
                analysisMode = false
            )
            startEngineIfNeeded()
        }
    }

    /** 切换引擎执黑 */
    fun toggleEngineBlack() {
        val state = _uiState.value
        if (state.enginePlayBlack) {
            // 关闭引擎执黑：先更新状态，再判断是否需要继续运行
            _uiState.value = _uiState.value.copy(enginePlayBlack = false)
            val newState = _uiState.value
            if (!newState.enginePlayRed && !newState.enginePlayBlack && !newState.analysisMode) {
                stopEngine()
            } else {
                checkEngineGo()
            }
        } else {
            // 开启引擎执黑，强制停止分析模式再初始化
            analysisJob?.cancel()
            analysisJob = null
            // ★修复：停止搜索时保留 thinkData，不清空
            viewModelScope.launch {
                engineManager.strategyStopSearch()
            }
            _uiState.value = _uiState.value.copy(
                enginePlayBlack = true,
                analysisMode = false
            )
            startEngineIfNeeded()
        }
    }

    /** 如果引擎未启动，启动引擎 */
    private fun startEngineIfNeeded() {
        val state = _uiState.value
        if (state.analysisMode) return
        if (!state.enginePlayRed && !state.enginePlayBlack) return

        // 引擎对战模式，启动引擎
        viewModelScope.launch {
            // 检查是否已选择引擎
            if (engineManager.currentConfig == null && engineManager.engineMode != EngineMode.CLOUD) {
                _uiState.value = _uiState.value.copy(
                    enginePlayRed = false,
                    enginePlayBlack = false,
                    statusMessage = "",
                    engineError = "未选择引擎，请先在引擎管理中导入或选择引擎"
                )
                return@launch
            }

            _uiState.value = _uiState.value.copy(statusMessage = "正在初始化引擎...")
            // 先停止当前搜索并退出，再重新初始化，避免残留状态
            engineManager.stopSearch()
            engineManager.quit()
            delay(200)
            val result = engineManager.initialize(settingsManager.getEngineOptions())
            if (result.isFailure) {
                val exception = result.exceptionOrNull()!!
                // 检测 NNUE 缺失，显示下载对话框并获取下载地址
                if (exception is NnueMissingException) {
                    _uiState.value = _uiState.value.copy(
                        enginePlayRed = false,
                        enginePlayBlack = false,
                        statusMessage = "",
                        showNnueDownloadDialog = true
                    )
                    showNnueDownloadDialog() // 自动获取下载地址
                    return@launch
                }
                _uiState.value = _uiState.value.copy(
                    engineError = "引擎初始化失败: ${exception.message}",
                    enginePlayRed = false,
                    enginePlayBlack = false,
                    statusMessage = ""
                )
                return@launch
            }
            // 确保引擎对战模式使用 MultiPV=1
            engineManager.setMultiPV(1)
            // 清空分析模式残留的思考缓存
            resetVariationSearch()
            _uiState.value = _uiState.value.copy(
                statusMessage = "引擎就绪",
                multiPvIndex = 0,
                thinkData = null,
                bestMoveRed = null,
                bestMoveBlack = null,
                preservedBoardState = null
            )
            delay(500)
            checkEngineGo()
        }
    }

    fun stopEngine() {
        viewModelScope.launch {
            engineManager.stopSearch()
            engineManager.quit()
        }
        resetVariationSearch()
        _uiState.value = _uiState.value.copy(
            enginePlayRed = false,
            enginePlayBlack = false,
            isThinking = false,
            analysisMode = false,
            statusMessage = "",
            bestMoveRed = null,
            bestMoveBlack = null
        )
    }

    fun toggleAnalysis() {
        val state = _uiState.value

        // 如果已经是分析模式，关闭分析
        if (state.analysisMode) {
            // ★修复：先保存分析结果，再停止引擎
            val savedThinkData = state.thinkData

            // 取消正在运行的分析协程
            analysisJob?.cancel()
            analysisJob = null
            viewModelScope.launch {
                engineManager.quit()
                // 引擎退出后，恢复保存的分析结果（不清除箭头）
                val current = _uiState.value
                _uiState.value = current.copy(
                    thinkData = savedThinkData
                )
            }
            _uiState.value = state.copy(
                analysisMode = false,
                enginePlayRed = false,
                enginePlayBlack = false,
                isThinking = false,
                statusMessage = "",
                bestMoveRed = null,
                bestMoveBlack = null
            )
            return
        }

        // 开启分析模式（关闭引擎执红/执黑）
        // 立即设置 analysisMode = true，让走子后能正确检测并继续分析
        _uiState.value = _uiState.value.copy(
            analysisMode = true,
            enginePlayRed = false,
            enginePlayBlack = false,
            statusMessage = "正在初始化引擎..."
        )

        // 检查是否已选择引擎
        if (engineManager.currentConfig == null && engineManager.engineMode != EngineMode.CLOUD) {
            _uiState.value = state.copy(
                analysisMode = false,
                statusMessage = "",
                engineError = "未选择引擎，请先在引擎管理中导入或选择引擎"
            )
            return
        }

        // 先取消旧的分析协程，避免多个协程冲突
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            // 先停止当前搜索，再退出引擎
            engineManager.stopSearch()
            delay(100)
            engineManager.quit()
            delay(200)

            // 清空之前的思考数据
            resetVariationSearch()
            _uiState.value = _uiState.value.copy(
                bestMoveRed = null,
                bestMoveBlack = null,
                thinkData = null
            )

            // 重新初始化引擎
            val result = engineManager.initialize(settingsManager.getEngineOptions())
            if (result.isFailure) {
                val exception = result.exceptionOrNull()!!
                // 检测 NNUE 缺失，显示下载对话框并获取下载地址
                if (exception is NnueMissingException) {
                    _uiState.value = _uiState.value.copy(
                        analysisMode = false,
                        statusMessage = "",
                        showNnueDownloadDialog = true
                    )
                    showNnueDownloadDialog() // 自动获取下载地址
                    analysisJob = null
                    return@launch
                }
                _uiState.value = _uiState.value.copy(
                    engineError = exception.message ?: "引擎初始化失败",
                    analysisMode = false,
                    statusMessage = ""
                )
                analysisJob = null
                return@launch
            }

            engineManager.setMultiPV(1)
            delay(30)

            // 开始分析：如果有历史着法，从起始局面+着法；否则直接用当前FEN
            val currentFen = if (movesHistory.isEmpty()) {
                _uiState.value.boardState.toFen()
            } else {
                baseFen
            }
            engineManager.startAnalysis(currentFen, getUcciMoveList())
            _uiState.value = _uiState.value.copy(statusMessage = "分析中...")
        }
    }

    /** 变招：参考桌面版，维护候选着法列表，每次剔除当前 PV1 首着后重新搜索 */
    fun varyMove() {
        val state = _uiState.value
        if (!state.analysisMode && !state.enginePlayRed && !state.enginePlayBlack) {
            return
        }

        val rootMove = currentRootPvMove()
        if (rootMove == null) {
            _uiState.value = state.copy(statusMessage = "等待引擎出招后再变招")
            return
        }

        val tactics = variationTacticList?.takeIf { it.size > 1 } ?: buildVariationTacticList(state.boardState.redGo).also {
            variationTacticList = it
        }
        tactics.remove(rootMove)

        if (tactics.isEmpty()) {
            variationTacticList = null
            _uiState.value = state.copy(statusMessage = "没有更多变招", multiPvIndex = 0)
            return
        }

        viewModelScope.launch {
            pvThinkCache.fill(null)
            _uiState.value = _uiState.value.copy(
                multiPvIndex = (state.multiPvIndex + 1).coerceAtLeast(1),
                bestMoveRed = null,
                bestMoveBlack = null,
                statusMessage = "变招搜索中..."
            )
            engineManager.stopSearch()
            delay(50)
            engineManager.setMultiPV(1)
            val currentFen = if (movesHistory.isEmpty()) {
                _uiState.value.boardState.toFen()
            } else {
                baseFen
            }
            engineManager.startAnalysis(currentFen, getUcciMoveList(), tactics)
        }
    }

    /** 闪电出招：强制引擎立即输出当前最佳着法 */
    fun quickMove() {
        val state = _uiState.value
        if (state.analysisMode) return
        if (!state.enginePlayRed && !state.enginePlayBlack) return
        viewModelScope.launch {
            engineManager.triggerBestMove()
            _uiState.value = _uiState.value.copy(statusMessage = "闪电出招")
        }
    }

    private fun startEngineAnalysis() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(statusMessage = "正在初始化引擎...")
            val result = engineManager.initialize(settingsManager.getEngineOptions())
            if (result.isFailure) {
                val exception = result.exceptionOrNull()!!
                // 检测 NNUE 缺失，显示下载对话框并获取下载地址
                if (exception is NnueMissingException) {
                    _uiState.value = _uiState.value.copy(
                        statusMessage = "",
                        showNnueDownloadDialog = true
                    )
                    showNnueDownloadDialog() // 自动获取下载地址
                    return@launch
                }
                _uiState.value = _uiState.value.copy(
                    engineError = exception.message ?: "引擎初始化失败",
                    statusMessage = ""
                )
                return@launch
            }
            engineManager.setMultiPV(1)
            delay(30)
            pvThinkCache.fill(null)
            _uiState.value = _uiState.value.copy(multiPvIndex = 0)
            // 如果有历史着法，从起始局面+着法；否则直接用当前FEN
            val currentFen = if (movesHistory.isEmpty()) {
                _uiState.value.boardState.toFen()
            } else {
                baseFen
            }
            engineManager.startAnalysis(currentFen, getUcciMoveList())
            _uiState.value = _uiState.value.copy(statusMessage = "分析中...")
        }
    }

    private fun checkEngineGo() {
        val state = _uiState.value
        if (state.analysisMode) return
        if (!state.enginePlayRed && !state.enginePlayBlack) return

        // 如果引擎正在思考，不要重复启动
        if (state.isThinking) return

        // 判断是否轮到引擎走棋
        val isEngineTurn = if (state.enginePlayRed && state.enginePlayBlack) {
            // 引擎对引擎模式，始终是引擎回合
            true
        } else if (state.enginePlayRed && state.boardState.redGo) {
            // 引擎执红，轮到红方
            true
        } else if (state.enginePlayBlack && !state.boardState.redGo) {
            // 引擎执黑，轮到黑方
            true
        } else {
            false
        }

        if (isEngineTurn) {
            engineGo()
        }
    }

    private fun engineGo() {
        viewModelScope.launch {
            val state = _uiState.value

            // 先查开局库（带脱谱步数检查）
            if (state.enableBook) {
                val moveCount = historyIndex  // 当前步数（从0开始）
                val bookDepth = settingsManager.bookDepth
                val bookMove = bookManager.queryBestMove(state.boardState, moveCount, bookDepth)
                if (bookMove != null) {
                    val allBookMoves = bookManager.queryAll(state.boardState)
                    // 更新UI显示所有着法
                    _uiState.value = _uiState.value.copy(bookMoves = allBookMoves)

                    val move = Move.fromUcci(bookMove)
                    if (move != null) {
                        val piece = state.boardState[move.from]
                        val captured = state.boardState[move.to]
                        val fullMove = move.copy(piece = piece, captured = captured)

                        val legalMoves = MoveGenerator.generateLegalMoves(state.boardState.board, state.boardState.redGo)
                        val legalMove = legalMoves.find { it.from == move.from && it.to == move.to }

                        if (legalMove != null) {
                            // 判断着法来源
                            val source = allBookMoves.find { it.move == bookMove }?.source
                            val msg = if (source == "cloud") "云库着法" else "开局库着法"
                            _uiState.value = _uiState.value.copy(statusMessage = msg, bookMoves = allBookMoves)
                            makeMove(legalMove)
                            return@launch
                        }
                    }
                }
            }

            _uiState.value = state.copy(statusMessage = "引擎思考中...", engineError = null)

            // 发送初始FEN+历史走法，让引擎从初始局面重放所有走法
            val result = engineManager.search(
                fen = boardHistory.first().toFen(),
                moves = getUcciMoveList(),
                timeMs = state.fixedTime,
                depth = state.fixedDepth
            )

            result.onSuccess { ucciMove ->
                // 绝杀或困毙：引擎返回 (none) 或 0000
                if (ucciMove.isBlank() || ucciMove == "(none)" || ucciMove == "0000") {
                    _uiState.value = _uiState.value.copy(
                        statusMessage = "将杀！无合法着法",
                        engineError = null
                    )
                    return@launch
                }
                val move = Move.fromUcci(ucciMove)
                if (move != null) {
                    val state = _uiState.value
                    val piece = state.boardState[move.from]
                    val captured = state.boardState[move.to]
                    val fullMove = move.copy(piece = piece, captured = captured)

                    // 验证着法合法性
                    val legalMoves = MoveGenerator.generateLegalMoves(state.boardState.board, state.boardState.redGo)
                    val legalMove = legalMoves.find { it.from == move.from && it.to == move.to }

                    if (legalMove != null) {
                        // 保存走子前的思考细节和棋盘状态（PV中文着法需要走子前的局面来解析）
                        val lastThink = _uiState.value.thinkData
                        val lastBoard = _uiState.value.boardState
                        makeMove(legalMove)
                        // 走子后清除箭头，恢复思考细节（附带走子前的棋盘状态）
                        _uiState.value = _uiState.value.copy(
                            bestMoveRed = null,
                            bestMoveBlack = null,
                            thinkData = lastThink,
                            preservedBoardState = lastBoard
                        )
                    } else {
                        _uiState.value = _uiState.value.copy(
                            engineError = "引擎返回了非法着法: $ucciMove",
                            statusMessage = ""
                        )
                    }
                } else {
                    _uiState.value = _uiState.value.copy(
                        engineError = "无法解析引擎着法: $ucciMove",
                        statusMessage = ""
                    )
                }
            }.onFailure { e ->
                // 协程取消是正常行为（如切换到分析模式），不显示为错误
                if (e is kotlinx.coroutines.CancellationException) {
                    return@launch
                }
                _uiState.value = _uiState.value.copy(
                    engineError = "引擎错误: ${e.message}",
                    statusMessage = ""
                )
            }
        }
    }

    /** 获取当前局面之前的所有着法 UCCI 列表 (用于引擎) */
    private fun getUcciMoveList(): List<String> {
        return movesHistory.take(historyIndex).map { it.toUcci() }
    }

    // ─── 走棋历史导航 ───

    fun goToFirst() {
        if (boardHistory.isNotEmpty() && historyIndex > 0) {
            soundManager.playMoveSound()
            historyIndex = 0
            restoreBoardAtIndex()
        }
    }

    fun goToPrevious() {
        if (historyIndex > 0) {
            soundManager.playMoveSound()
            historyIndex--
            restoreBoardAtIndex()
        }
    }

    fun goToNext() {
        if (historyIndex < boardHistory.size - 1) {
            soundManager.playMoveSound()
            historyIndex++
            restoreBoardAtIndex()
        }
    }

    fun goToLast() {
        if (historyIndex < boardHistory.size - 1) {
            soundManager.playMoveSound()
            historyIndex = boardHistory.size - 1
            restoreBoardAtIndex()
        }
    }

    /** 跳转到指定着法之后的局面（index 为着法索引，0=第一步） */
    fun goToMove(index: Int) {
        val targetIndex = (index + 1).coerceIn(0, boardHistory.size - 1)
        historyIndex = targetIndex
        restoreBoardAtIndex()
    }

    // ─── 悬浮球自动播放 ───
    private var autoPlayJob: Job? = null

    /** 当前是否处于自动播放状态（供悬浮球中心按钮显示） */
    val isAutoPlaying: Boolean
        get() = autoPlayJob?.isActive == true

    /** 切换自动播放：正在播放则停止，否则开始播放。 */
    fun toggleAutoPlay() {
        if (autoPlayJob?.isActive == true) {
            stopAutoPlay()
        } else {
            startAutoPlay()
        }
    }

    /** 开始自动播放：按设置间隔逐手前进，直到末尾。 */
    fun startAutoPlay() {
        if (autoPlayJob?.isActive == true) return
        // 已在末尾则回到开局重新播放
        if (historyIndex >= boardHistory.size - 1 && boardHistory.size > 1) {
            goToFirst()
        }
        _uiState.value = _uiState.value.copy(isAutoPlaying = true)
        autoPlayJob = viewModelScope.launch {
            try {
                while (historyIndex < boardHistory.size - 1) {
                    delay(settingsManager.autoPlayInterval.toLong())
                    if (historyIndex >= boardHistory.size - 1) break
                    goToNext()
                }
            } finally {
                _uiState.value = _uiState.value.copy(isAutoPlaying = false)
            }
        }
    }

    /** 停止自动播放。 */
    fun stopAutoPlay() {
        autoPlayJob?.cancel()
        autoPlayJob = null
        _uiState.value = _uiState.value.copy(isAutoPlaying = false)
    }

    /**
     * 悬浮球动作统一入口：根据绑定的动作执行对应能力。
     * [context] 仅在动作需要时传入（如连线服务）。
     */
    fun executeFloatingBallAction(action: FloatingBallAction, context: Context? = null) {
        when (action) {
            FloatingBallAction.GO_FIRST -> goToFirst()
            FloatingBallAction.GO_PREV -> goToPrevious()
            FloatingBallAction.GO_NEXT -> goToNext()
            FloatingBallAction.GO_LAST -> goToLast()
            FloatingBallAction.AUTO_PLAY -> toggleAutoPlay()
            FloatingBallAction.TOGGLE_BOOK -> toggleBook()
            FloatingBallAction.TOGGLE_CLOUD -> toggleCloudBook()
            FloatingBallAction.TOGGLE_LINK -> {
                if (context != null) toggleLinkService(context)
            }
            FloatingBallAction.FLIP_BOARD -> flipBoard()
            FloatingBallAction.ENGINE_ANALYZE -> toggleAnalysis()
            FloatingBallAction.UNDO_MOVE -> goToPrevious()  // 象棋按局面回退即上一步
            FloatingBallAction.TOGGLE_HINT -> toggleHint()
            FloatingBallAction.QUICK_MOVE -> quickMove()
        }
    }

    /** 根据走棋历史计算中文着法列表 */
    private fun computeMoveNotations(): List<String> {
        if (movesHistory.isEmpty() || boardHistory.isEmpty()) return emptyList()
        return movesHistory.mapIndexed { i, move ->
            val board = boardHistory.getOrNull(i) ?: return@mapIndexed ""
            try {
                move.copy(piece = board[move.from]).toChineseNotation(board)
            } catch (e: Exception) {
                ""
            }
        }.filter { it.isNotEmpty() }
    }

    private fun restoreBoardAtIndex() {
        resetVariationSearch()
        val board = boardHistory[historyIndex]
        val state = _uiState.value

        // 同步树形导航：沿主线走 historyIndex 步定位 currentNode
        // (boardHistory[0] = 根节点局面，boardHistory[i] = 走 i 步后的局面)
        var node: GameNode? = rootNode
        if (node != null) {
            for (i in 0 until historyIndex) {
                val next = node?.children?.firstOrNull() ?: break
                node = next
            }
            currentNode = node
        }

        _uiState.value = state.copy(
            boardState = board,
            selectedPos = null,
            legalMoves = emptyList(),
            lastMove = null,
            thinkData = null,
            statusMessage = "",
            canUndo = historyIndex > 0,
            canRedo = historyIndex < boardHistory.size - 1,
            moveIndex = historyIndex,
            totalMoves = movesHistory.size,
            moveNotations = computeMoveNotations(),
            rootNode = rootNode,
            currentNode = currentNode,
            currentBranchIndex = currentNode?.branchIndex ?: -1,
            currentComment = currentNode?.comment ?: ""
        )
        // 刷新当前局面的开局库着法
        if (_uiState.value.enableBook || _uiState.value.enableCloudBook) {
            viewModelScope.launch {
                val moves = bookManager.queryAll(board)
                _uiState.value = _uiState.value.copy(bookMoves = moves)
            }
        }
        // 分析模式下重新分析新局面，遵守UCCI协议时序
        if (state.analysisMode) {
            analysisJob?.cancel()
            analysisJob = viewModelScope.launch {
                if (!_uiState.value.analysisMode) return@launch
                // 必须先停搜索
                engineManager.stopSearch()
                // 安全缓冲，等待引擎返回bestmove
                delay(100)
                engineManager.startAnalysis(baseFen, getUcciMoveList())
                _uiState.value = _uiState.value.copy(statusMessage = "分析中...")
            }
        }
    }

    // ─── 棋谱文件管理 ───

    fun toggleFileManager() {
        val show = !_uiState.value.showFileManager
        _uiState.value = _uiState.value.copy(
            showFileManager = show,
            showBookEditManager = if (show) false else _uiState.value.showBookEditManager
        )
    }

    fun toggleBookEditManager() {
        val show = !_uiState.value.showBookEditManager
        _uiState.value = _uiState.value.copy(
            showBookEditManager = show,
            showFileManager = if (show) false else _uiState.value.showFileManager
        )
        if (show) refreshLocalBookMovesForEdit()
    }

    fun closeBookEditManager() {
        _uiState.value = _uiState.value.copy(showBookEditManager = false)
    }

    private suspend fun queryLocalBookMovesForEdit(
        boardState: BoardState,
        successMessage: String? = null,
        excludeMove: String? = null
    ) {
        val moves = bookManager.queryCurrentLocal(boardState)
            .filterNot { it.move == excludeMove }
        val msg = successMessage ?: when {
            bookManager.currentBookPath.isEmpty() -> "请先选择本地开局库"
            moves.isEmpty() -> "本地库无结果"
            else -> "本地库找到${moves.size}个着法"
        }
        _uiState.value = _uiState.value.copy(
            bookMoves = moves,
            showBookPanel = true,
            bookDebugInfo = bookManager.getBookDebugInfo(),
            statusMessage = msg
        )
    }

    fun refreshLocalBookMovesForEdit() {
        viewModelScope.launch {
            val state = _uiState.value
            _uiState.value = state.copy(statusMessage = "正在查询本地库...")
            try {
                queryLocalBookMovesForEdit(state.boardState)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    statusMessage = "本地库查询失败: ${e.message}",
                    bookMoves = emptyList()
                )
            }
        }
    }

    fun requestAddBookMoves() {
        viewModelScope.launch {
            try {
                val entries = buildMissingBookEntriesPreview()
                if (entries.isEmpty()) {
                    _uiState.value = _uiState.value.copy(statusMessage = "当前没有可添加的着法")
                    return@launch
                }
                _uiState.value = _uiState.value.copy(
                    showAddBookMoveDialog = true,
                    addBookMoveCount = entries.size
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(statusMessage = "添加失败: ${e.message}")
            }
        }
    }

    fun dismissAddBookMove() {
        _uiState.value = _uiState.value.copy(showAddBookMoveDialog = false, addBookMoveCount = 0)
    }

    fun requestAddKnife() {
        val entries = buildFullHistoryBookEntriesPreview()
        if (entries.isEmpty()) {
            _uiState.value = _uiState.value.copy(statusMessage = "当前没有可保存的飞刀")
            return
        }
        _uiState.value = _uiState.value.copy(
            showAddKnifeDialog = true,
            addBookMoveCount = entries.size
        )
    }

    fun dismissAddKnife() {
        _uiState.value = _uiState.value.copy(showAddKnifeDialog = false, addBookMoveCount = 0)
    }

    fun confirmAddKnife(
        scoreText: String,
        winText: String,
        drawText: String,
        loseText: String,
        note: String
    ) {
        val score = scoreText.trim().toIntOrNull()
        val win = winText.trim().toIntOrNull()
        val draw = drawText.trim().toIntOrNull()
        val lose = loseText.trim().toIntOrNull()
        if (score == null || win == null || draw == null || lose == null) {
            _uiState.value = _uiState.value.copy(statusMessage = "添加飞刀失败: 分数和胜和负必须是整数")
            return
        }
        if (win < 0 || draw < 0 || lose < 0) {
            _uiState.value = _uiState.value.copy(statusMessage = "添加飞刀失败: 胜和负不能为负数")
            return
        }

        _uiState.value = _uiState.value.copy(
            showAddKnifeDialog = false,
            addBookMoveCount = 0,
            statusMessage = "正在保存飞刀..."
        )
        viewModelScope.launch {
            try {
                val entries = buildBookDataEntries(buildFullHistoryBookEntriesPreview(), score, win, draw, lose, note)
                if (entries.isEmpty()) {
                    _uiState.value = _uiState.value.copy(statusMessage = "当前没有可保存的飞刀")
                    return@launch
                }
                val saved = bookManager.upsertCurrentLocalMoves(entries)
                queryLocalBookMovesForEdit(_uiState.value.boardState, "成功保存飞刀${saved}步")
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(statusMessage = "添加飞刀失败: ${e.message}")
            }
        }
    }

    fun confirmAddBookMoves(
        scoreText: String,
        winText: String,
        drawText: String,
        loseText: String,
        note: String
    ) {
        val score = scoreText.trim().toIntOrNull()
        val win = winText.trim().toIntOrNull()
        val draw = drawText.trim().toIntOrNull()
        val lose = loseText.trim().toIntOrNull()
        if (score == null || win == null || draw == null || lose == null) {
            _uiState.value = _uiState.value.copy(statusMessage = "添加失败: 分数和胜和负必须是整数")
            return
        }
        if (win < 0 || draw < 0 || lose < 0) {
            _uiState.value = _uiState.value.copy(statusMessage = "添加失败: 胜和负不能为负数")
            return
        }

        _uiState.value = _uiState.value.copy(
            showAddBookMoveDialog = false,
            addBookMoveCount = 0,
            statusMessage = "正在添加库招..."
        )
        viewModelScope.launch {
            try {
                val total = win + draw + lose
                val entries = buildBookDataEntries(buildMissingBookEntriesPreview(), score, win, draw, lose, note)
                if (entries.isEmpty()) {
                    _uiState.value = _uiState.value.copy(statusMessage = "当前没有可添加的着法")
                    return@launch
                }
                val inserted = bookManager.addCurrentLocalMoves(entries)
                queryLocalBookMovesForEdit(_uiState.value.boardState, "成功添加${inserted}条库招")
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(statusMessage = "添加失败: ${e.message}")
            }
        }
    }

    private suspend fun buildMissingBookEntriesPreview(): List<Pair<BoardState, Move>> {
        if (movesHistory.isEmpty() || historyIndex <= 0) return emptyList()
        val end = historyIndex.coerceAtMost(movesHistory.size)
        var start = 0
        for (i in end - 1 downTo 0) {
            val moves = bookManager.queryCurrentLocal(boardHistory[i])
            if (moves.isNotEmpty()) {
                start = i + 1
                break
            }
        }
        if (start >= end) return emptyList()

        val result = mutableListOf<Pair<BoardState, Move>>()
        for (i in start until end) {
            val state = boardHistory[i]
            val move = movesHistory[i]
            val exists = bookManager.queryCurrentLocal(state).any { it.move == move.toUcci() }
            if (!exists) result.add(state to move)
        }
        return result
    }

    private fun buildFullHistoryBookEntriesPreview(): List<Pair<BoardState, Move>> {
        if (movesHistory.isEmpty() || historyIndex <= 0) return emptyList()
        val end = historyIndex.coerceAtMost(movesHistory.size).coerceAtMost(boardHistory.size - 1)
        if (end <= 0) return emptyList()
        return (0 until end).map { i -> boardHistory[i] to movesHistory[i] }
    }

    private fun buildBookDataEntries(
        moves: List<Pair<BoardState, Move>>,
        score: Int,
        win: Int,
        draw: Int,
        lose: Int,
        note: String
    ): List<Pair<BoardState, BookData>> {
        val total = win + draw + lose
        return moves.map { (state, move) ->
            val moveScore = if (state.redGo) score else -score
            state to BookData(
                move = move.toUcci(),
                score = moveScore,
                winRate = if (total > 0) (win + draw / 2.0f) / total else 0f,
                count = total,
                winNum = win,
                drawNum = draw,
                loseNum = lose,
                note = note.trim()
            )
        }
    }

    fun requestEditBookMove(bookData: BookData) {
        _uiState.value = _uiState.value.copy(editingBookMove = bookData)
    }

    fun dismissEditBookMove() {
        _uiState.value = _uiState.value.copy(editingBookMove = null)
    }

    fun confirmEditBookMove(
        scoreText: String,
        winText: String,
        drawText: String,
        loseText: String,
        note: String
    ) {
        val target = _uiState.value.editingBookMove ?: return
        val stateBeforeEdit = _uiState.value.boardState
        val score = scoreText.trim().toIntOrNull()
        val win = winText.trim().toIntOrNull()
        val draw = drawText.trim().toIntOrNull()
        val lose = loseText.trim().toIntOrNull()
        if (score == null || win == null || draw == null || lose == null) {
            _uiState.value = _uiState.value.copy(statusMessage = "编辑失败: 分数和胜和负必须是整数")
            return
        }
        if (win < 0 || draw < 0 || lose < 0) {
            _uiState.value = _uiState.value.copy(statusMessage = "编辑失败: 胜和负不能为负数")
            return
        }

        val total = win + draw + lose
        val updated = target.copy(
            score = score,
            winNum = win,
            drawNum = draw,
            loseNum = lose,
            count = total,
            winRate = if (total > 0) (win + draw / 2.0f) / total else 0f,
            note = note.trim()
        )

        _uiState.value = _uiState.value.copy(
            editingBookMove = null,
            bookMoves = _uiState.value.bookMoves.map { if (it.move == target.move) updated else it },
            statusMessage = "正在保存库招..."
        )
        viewModelScope.launch {
            try {
                val updatedRows = bookManager.updateCurrentLocalMove(stateBeforeEdit, updated)
                queryLocalBookMovesForEdit(stateBeforeEdit, "成功保存，已更新${updatedRows}条库招")
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(statusMessage = "保存失败: ${e.message}")
            }
        }
    }

    fun requestDeleteBookMove(bookData: BookData) {
        _uiState.value = _uiState.value.copy(pendingDeleteBookMove = bookData)
    }

    fun dismissDeleteBookMove() {
        _uiState.value = _uiState.value.copy(pendingDeleteBookMove = null)
    }

    fun confirmDeleteBookMove() {
        val target = _uiState.value.pendingDeleteBookMove ?: return
        val stateBeforeDelete = _uiState.value.boardState
        _uiState.value = _uiState.value.copy(
            pendingDeleteBookMove = null,
            bookMoves = _uiState.value.bookMoves.filterNot { it.move == target.move },
            statusMessage = "正在删除开局库分支..."
        )
        viewModelScope.launch {
            try {
                val deleted = bookManager.deleteCurrentLocalBranch(stateBeforeDelete, target.move)
                queryLocalBookMovesForEdit(stateBeforeDelete, "成功删除，已删除${deleted}条库招", target.move)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    pendingDeleteBookMove = null,
                    statusMessage = "删除失败: ${e.message}"
                )
            }
        }
    }

    // ─── 皮肤选择 ───

    fun toggleSkinSheet() {
        val show = !_uiState.value.showSkinSheet
        _uiState.value = _uiState.value.copy(
            showSkinSheet = show,
            showArrowSheet = false,
            showBackgroundSheet = false,
            showSchemeSheet = false
        )
    }

    fun setBoardTheme(id: Int) {
        settingsManager.boardThemeId = id
        // 同步该棋盘的校准数据到UI
        val userSkin = settingsManager.userBoardSkins.find { it.id == id }
        val calib = userSkin ?: getBuiltinBoardCalib(id)
        _uiState.value = _uiState.value.copy(
            boardThemeId = id,
            calibX1 = calib.calibX1,
            calibY1 = calib.calibY1,
            calibX2 = calib.calibX2,
            calibY2 = calib.calibY2
        )
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(boardThemeId = id) }
    }

    fun setPieceTheme(id: Int) {
        settingsManager.pieceThemeId = id
        _uiState.value = _uiState.value.copy(pieceThemeId = id)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(pieceThemeId = id) }
    }

    /** 放大棋子（每次5%，最大20%） */
    fun increasePieceScale() {
        val newScale = (settingsManager.pieceScale + 0.05f).coerceIn(0.6f, 1.4f)
        settingsManager.pieceScale = newScale
        _uiState.value = _uiState.value.copy(pieceScale = newScale)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(pieceScale = newScale) }
    }

    /** 缩小棋子（每次5%，最小40%） */
    fun decreasePieceScale() {
        val newScale = (settingsManager.pieceScale - 0.05f).coerceIn(0.6f, 1.4f)
        settingsManager.pieceScale = newScale
        _uiState.value = _uiState.value.copy(pieceScale = newScale)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(pieceScale = newScale) }
    }

    /** 获取当前棋子偏移值 */
    fun getCurrentPieceOffset(): Pair<Float, Float> {
        return Pair(_uiState.value.pieceOffsetX, _uiState.value.pieceOffsetY)
    }

    /** 调整棋子偏移（修改当前UI方案的偏移值） */
    fun adjustPieceOffset(dx: Float, dy: Float) {
        val newOffsetX = _uiState.value.pieceOffsetX + dx
        val newOffsetY = _uiState.value.pieceOffsetY + dy
        settingsManager.pieceOffsetX = newOffsetX
        settingsManager.pieceOffsetY = newOffsetY
        _uiState.value = _uiState.value.copy(
            pieceOffsetX = newOffsetX,
            pieceOffsetY = newOffsetY
        )
        // 如果是用户自定义方案，同时更新方案存储
        val schemeId = settingsManager.currentUiSchemeId
        val userSchemes = settingsManager.userUiSchemes
        val idx = userSchemes.indexOfFirst { it.id == schemeId }
        if (idx >= 0) {
            val scheme = userSchemes[idx]
            val newScheme = scheme.copy(pieceOffsetX = newOffsetX, pieceOffsetY = newOffsetY)
            val newSchemes = userSchemes.toMutableList()
            newSchemes[idx] = newScheme
            settingsManager.userUiSchemes = newSchemes
        }
    }

    /**
     * 把当前用户自定义方案的某个字段更新并写回持久化。
     * 当前选的是内置方案时（idx < 0）不写任何东西。
     */
    private fun updateCurrentUserScheme(transform: (com.sojourners.xiangqi.ui.theme.UiScheme) -> com.sojourners.xiangqi.ui.theme.UiScheme) {
        val schemeId = settingsManager.currentUiSchemeId
        val userSchemes = settingsManager.userUiSchemes
        val idx = userSchemes.indexOfFirst { it.id == schemeId }
        if (idx < 0) return
        val newSchemes = userSchemes.toMutableList()
        newSchemes[idx] = transform(userSchemes[idx])
        settingsManager.userUiSchemes = newSchemes
    }

    /** 设置棋盘大小（0.5~1.0） */
    fun setBoardScale(scale: Float) {
        val clamped = scale.coerceIn(0.5f, 1.0f)
        settingsManager.boardScale = clamped
        _uiState.value = _uiState.value.copy(boardScale = clamped)
        updateCurrentUserScheme { it.copy(boardScale = clamped) }
    }

    /** 设置棋盘透明度 */
    fun setBoardOpacity(opacity: Float) {
        settingsManager.boardOpacity = opacity
        _uiState.value = _uiState.value.copy(boardOpacity = opacity)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(boardOpacity = opacity) }
    }

    /** 设置棋子透明度 */
    fun setPieceOpacity(opacity: Float) {
        settingsManager.pieceOpacity = opacity
        _uiState.value = _uiState.value.copy(pieceOpacity = opacity)
        updateCurrentUserScheme { it.copy(pieceOpacity = opacity) }
    }

    fun toggleArrowSheet() {
        val show = !_uiState.value.showArrowSheet
        _uiState.value = _uiState.value.copy(
            showArrowSheet = show,
            showSkinSheet = false,
            showBackgroundSheet = false,
            showSchemeSheet = false
        )
    }

    fun setRedArrowColor(color: Int) {
        settingsManager.redArrowColor = color
        _uiState.value = _uiState.value.copy(redArrowColor = color)
    }

    fun setBlackArrowColor(color: Int) {
        settingsManager.blackArrowColor = color
        _uiState.value = _uiState.value.copy(blackArrowColor = color)
    }

    fun setMoveHighlightColor(color: Int) {
        settingsManager.moveHighlightColor = color
        _uiState.value = _uiState.value.copy(moveHighlightColor = color)
    }

    fun setArrowOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        settingsManager.arrowOpacity = clamped
        _uiState.value = _uiState.value.copy(arrowOpacity = clamped)
    }

    /** 设置棋盘圆角 */
    fun setBoardCornerRadius(radius: Int) {
        settingsManager.boardCornerRadius = radius
        _uiState.value = _uiState.value.copy(boardCornerRadius = radius)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(boardCornerRadius = radius) }
    }

    /** 开始棋盘校准：用YOLO初步定位棋盘，失败则用默认位置或已保存的校准 */
    fun startBoardCalibration(context: Context) {
        val boardThemeId = settingsManager.boardThemeId
        val boardSkin = settingsManager.userBoardSkins.find { it.id == boardThemeId }
        // 优先用已保存的校准数据，其次YOLO，最后默认
        val savedCalib = getSavedBuiltinCalib(boardThemeId)
        val defaultCalib = savedCalib ?: SkinConfig(0, "", 0, 0, 80, false, "", 0.06f, 0.05f, 0.94f, 0.95f)
        val calib = if (boardSkin != null) {
            // 用户自定义棋盘：用皮肤自带的校准数据作为起点
            boardSkin
        } else if (savedCalib != null) {
            savedCalib
        } else {
            // 内置棋盘且无保存数据：用默认值（不跑YOLO，避免卡顿）
            defaultCalib
        }
        _uiState.value = _uiState.value.copy(
            isCalibrating = true,
            calibX1 = calib.calibX1,
            calibY1 = calib.calibY1,
            calibX2 = calib.calibX2,
            calibY2 = calib.calibY2,
            calibDragging = 0,
            calibError = ""
        )
    }

    /** 读取内置棋盘的已保存校准数据，无则返回null */
    private fun getSavedBuiltinCalib(boardId: Int): SkinConfig? {
        val sp = appContext.getSharedPreferences("builtin_board_calib", android.content.Context.MODE_PRIVATE)
        if (!sp.contains("x1_$boardId")) return null
        return SkinConfig(
            id = boardId,
            name = "",
            boardWidth = 0,
            boardHeight = 0,
            calibX1 = sp.getFloat("x1_$boardId", 0.06f),
            calibY1 = sp.getFloat("y1_$boardId", 0.05f),
            calibX2 = sp.getFloat("x2_$boardId", 0.94f),
            calibY2 = sp.getFloat("y2_$boardId", 0.95f)
        )
    }

    /** 保存内置棋盘校准数据到SharedPreferences */
    private fun saveBuiltinCalib(boardId: Int, x1: Float, y1: Float, x2: Float, y2: Float) {
        val sp = appContext.getSharedPreferences("builtin_board_calib", android.content.Context.MODE_PRIVATE)
        sp.edit()
            .putFloat("x1_$boardId", x1)
            .putFloat("y1_$boardId", y1)
            .putFloat("x2_$boardId", x2)
            .putFloat("y2_$boardId", y2)
            .apply()
    }

    /** 获取内置棋盘的校准数据（优先SP保存的，其次默认） */
    fun getBuiltinBoardCalib(boardId: Int): SkinConfig {
        return getSavedBuiltinCalib(boardId) ?: BuiltInSkins.BOARDS.find { it.id == boardId } ?: SkinConfig(0, "", 0, 0)
    }

    /** 尝试使用YOLO检测棋盘位置，返回校准坐标（归一化0~1），失败返回null */
    private fun tryYoloBoardCalibration(skinPath: String): SkinConfig? {
        return try {
            val boardFile = java.io.File("$skinPath/board.png")
            if (!boardFile.exists()) return null
            val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
            val bitmap = android.graphics.BitmapFactory.decodeFile(boardFile.absolutePath, options) ?: return null
            try {
                val detector = com.sojourners.xiangqi.recognition.YoloDetector(appContext)
                detector.initialize()
                if (!detector.isLoaded()) return null
                val boardRect = detector.findBoardRect(bitmap) ?: return null
                // 转为归一化坐标
                val x1 = (boardRect.left / bitmap.width).coerceIn(0f, 1f)
                val y1 = (boardRect.top / bitmap.height).coerceIn(0f, 1f)
                val x2 = (boardRect.right / bitmap.width).coerceIn(0f, 1f)
                val y2 = (boardRect.bottom / bitmap.height).coerceIn(0f, 1f)
                SkinConfig(0, "", 0, 0, 80, false, "", x1, y1, x2, y2)
            } finally {
                bitmap.recycle()
            }
        } catch (e: Exception) {
            android.util.Log.e("GameViewModel", "YOLO校准失败", e)
            null
        }
    }

    /** 拖动校准十字架 */
    fun dragCalibPoint(which: Int, x: Float, y: Float) {
        val nx = x.coerceIn(0f, 1f)
        val ny = y.coerceIn(0f, 1f)
        _uiState.value = _uiState.value.copy(
            calibDragging = which,
            calibX1 = if (which == 1) nx else _uiState.value.calibX1,
            calibY1 = if (which == 1) ny else _uiState.value.calibY1,
            calibX2 = if (which == 2) nx else _uiState.value.calibX2,
            calibY2 = if (which == 2) ny else _uiState.value.calibY2
        )
    }

    fun setCalibDragging(dragging: Int) {
        _uiState.value = _uiState.value.copy(calibDragging = dragging)
    }

    /** 确认校准：保存到当前棋盘皮肤或内置棋盘SP。校准区域必须>=图片70% */
    fun confirmBoardCalibration() {
        val state = _uiState.value
        // 校验棋盘区域大小：宽高均需>=图片的70%
        val width = state.calibX2 - state.calibX1
        val height = state.calibY2 - state.calibY1
        if (width < 0.7f || height < 0.7f) {
            _uiState.value = _uiState.value.copy(
                calibError = "校准区域太小（宽${(width*100).toInt()}% 高${(height*100).toInt()}%），需≥70%才能确认"
            )
            return
        }
        val boardThemeId = settingsManager.boardThemeId
        val boardSkin = settingsManager.userBoardSkins.find { it.id == boardThemeId }
        if (boardSkin != null) {
            // 用户自定义棋盘：保存校准数据到皮肤
            val updated = boardSkin.copy(
                calibX1 = state.calibX1,
                calibY1 = state.calibY1,
                calibX2 = state.calibX2,
                calibY2 = state.calibY2
            )
            val userSkins = settingsManager.userBoardSkins.toMutableList()
            val idx = userSkins.indexOfFirst { it.id == boardSkin.id }
            if (idx >= 0) userSkins[idx] = updated
            settingsManager.userBoardSkins = userSkins
        } else {
            // 内置棋盘：保存到SharedPreferences
            saveBuiltinCalib(boardThemeId, state.calibX1, state.calibY1, state.calibX2, state.calibY2)
        }
        _uiState.value = _uiState.value.copy(isCalibrating = false, calibDragging = 0, calibError = "")
    }

    /** 清除校准错误提示 */
    fun clearCalibError() {
        if (_uiState.value.calibError.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(calibError = "")
        }
    }

    /** 取消校准 */
    fun cancelBoardCalibration() {
        _uiState.value = _uiState.value.copy(isCalibrating = false, calibDragging = 0, calibError = "")
    }

    /** 获取SettingsManager（用于读取用户皮肤列表） */
    fun getSettingsManager(): SettingsManager = settingsManager

    /** 删除用户棋盘皮肤 */
    fun deleteUserBoardSkin(id: Int) {
        val skins = settingsManager.userBoardSkins
        val skin = skins.find { it.id == id }
        if (skin != null) {
            // 删除文件目录
            val dir = java.io.File(skin.path)
            if (dir.exists()) dir.deleteRecursively()
            // 从列表移除
            settingsManager.userBoardSkins = skins.filter { it.id != id }
            // 如果当前选中的是被删除的皮肤，切换回默认
            if (settingsManager.boardThemeId == id) {
                settingsManager.boardThemeId = 1
                _uiState.value = _uiState.value.copy(boardThemeId = 1)
            }
        }
    }

    /** 删除用户棋子皮肤 */
    fun deleteUserPieceSkin(id: Int) {
        val skins = settingsManager.userPieceSkins
        val skin = skins.find { it.id == id }
        if (skin != null) {
            // 删除文件目录
            val dir = java.io.File(skin.path)
            if (dir.exists()) dir.deleteRecursively()
            // 从列表移除
            settingsManager.userPieceSkins = skins.filter { it.id != id }
            // 如果当前选中的是被删除的皮肤，切换回默认
            if (settingsManager.pieceThemeId == id) {
                settingsManager.pieceThemeId = 1
                _uiState.value = _uiState.value.copy(pieceThemeId = 1)
            }
        }
    }

    /** 重命名用户棋盘皮肤 */
    fun renameUserBoardSkin(id: Int, newName: String) {
        val skins = settingsManager.userBoardSkins
        val skin = skins.find { it.id == id }
        if (skin != null) {
            val newSkin = skin.copy(name = newName)
            settingsManager.userBoardSkins = skins.map { if (it.id == id) newSkin else it }
        }
    }

    /** 重命名用户棋子皮肤 */
    fun renameUserPieceSkin(id: Int, newName: String) {
        val skins = settingsManager.userPieceSkins
        val skin = skins.find { it.id == id }
        if (skin != null) {
            val newSkin = skin.copy(name = newName)
            settingsManager.userPieceSkins = skins.map { if (it.id == id) newSkin else it }
        }
    }

    /** 导入结果 */
    data class SkinImportResult(
        val boardId: Int = 0,
        val pieceId: Int = 0,
        val backgroundId: Int = 0,
        val names: List<String> = emptyList()
    )

    /** 导入用户皮肤ZIP/RAR包 */
    fun importSkinZip(uri: android.net.Uri) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    importSkinFromZip(uri)
                }
                if (result.names.isNotEmpty()) {
                    _uiState.value = _uiState.value.copy(statusMessage = "已导入: ${result.names.joinToString(", ")}")
                    // 设置导入成功状态，触发UI自动切换
                    _skinImportSuccess.value = result
                } else {
                    _uiState.value = _uiState.value.copy(statusMessage = "未检测到有效的皮肤文件")
                }
            } catch (e: Exception) {
                android.util.Log.e("SkinImport", "导入失败", e)
                _uiState.value = _uiState.value.copy(statusMessage = "导入失败: ${e.message}")
            }
        }
    }

    /** 从ZIP/RAR导入皮肤（返回导入的皮肤ID） */
    private fun importSkinFromZip(uri: android.net.Uri): SkinImportResult {
        val names = mutableListOf<String>()
        var boardId = 0
        var pieceId = 0
        val skinDir = settingsManager.getSkinDir()
        if (!skinDir.exists()) {
            skinDir.mkdirs()
        }

        // 创建临时目录解压
        val tempDir = java.io.File(skinDir, "temp_import")
        if (tempDir.exists()) tempDir.deleteRecursively()
        tempDir.mkdirs()

        // 先将URI内容复制到临时文件（SevenZip需要RandomAccessFile）
        val tempArchiveFile = java.io.File(tempDir, "archive.temp")
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            tempArchiveFile.outputStream().use { output -> input.copyTo(output) }
        }

        // 使用SevenZip解压（支持zip/rar等多种格式）
        var randomAccessFile: java.io.RandomAccessFile? = null
        var inArchive: net.sf.sevenzipjbinding.IInArchive? = null

        try {
            randomAccessFile = java.io.RandomAccessFile(tempArchiveFile, "r")
            val inStream = net.sf.sevenzipjbinding.impl.RandomAccessFileInStream(randomAccessFile)

            inArchive = net.sf.sevenzipjbinding.SevenZip.openInArchive(null, inStream)

            val itemCount = inArchive.numberOfItems

            var fileCount = 0
            for (i in 0 until itemCount) {
                val isDir = inArchive.getProperty(i, net.sf.sevenzipjbinding.PropID.IS_FOLDER) as? Boolean ?: false
                if (isDir) continue

                val path = inArchive.getStringProperty(i, net.sf.sevenzipjbinding.PropID.PATH) ?: continue
                if (path.startsWith(".") || path.contains("/.")) continue

                val name = java.io.File(path).name
                val targetFile = java.io.File(tempDir, name)

                // 解压单个文件
                var outStream: java.io.FileOutputStream? = null
                try {
                    inArchive.extractSlow(i, net.sf.sevenzipjbinding.ISequentialOutStream { data ->
                        if (outStream == null) {
                            targetFile.parentFile?.mkdirs()
                            outStream = java.io.FileOutputStream(targetFile)
                        }
                        outStream!!.write(data)
                        data.size
                    })
                    outStream?.close()
                    fileCount++
                } catch (e: Exception) {
                    outStream?.close()
                    android.util.Log.e("SkinImport", "解压失败: $name - ${e.message}")
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("SkinImport", "SevenZip解压失败: ${e.message}")
            // 如果SevenZip失败，尝试用ZipInputStream作为备选
            try {
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    java.util.zip.ZipInputStream(input).use { zipIn ->
                        var entry = zipIn.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val name = java.io.File(entry.name).name
                                val file = java.io.File(tempDir, name)
                                file.outputStream().use { output -> zipIn.copyTo(output) }
                            }
                            entry = zipIn.nextEntry
                        }
                    }
                }
            } catch (e2: Exception) {
                android.util.Log.e("SkinImport", "Zip备选解压也失败: ${e2.message}")
            }
        } finally {
            inArchive?.close()
            randomAccessFile?.close()
            // 删除临时压缩包文件
            tempArchiveFile.delete()
        }

        // 检测并解压嵌套压缩包（大压缩包里套的小压缩包）
        val nestedArchives = tempDir.listFiles()?.filter { file ->
            val name = file.name.lowercase()
            (name.endsWith(".zip") || name.endsWith(".rar") || name.endsWith(".7z")) && !name.startsWith(".")
        } ?: emptyList()


        // 解压每个嵌套压缩包到对应的子文件夹
        for (nestedArchive in nestedArchives) {
            val folderName = nestedArchive.nameWithoutExtension
            val subDir = java.io.File(tempDir, folderName)
            subDir.mkdirs()

            try {
                // 使用SevenZip解压嵌套压缩包
                val nestedRandomAccessFile = java.io.RandomAccessFile(nestedArchive, "r")
                val nestedInStream = net.sf.sevenzipjbinding.impl.RandomAccessFileInStream(nestedRandomAccessFile)
                val nestedInArchive = net.sf.sevenzipjbinding.SevenZip.openInArchive(null, nestedInStream)

                for (i in 0 until nestedInArchive.numberOfItems) {
                    val isDir = nestedInArchive.getProperty(i, net.sf.sevenzipjbinding.PropID.IS_FOLDER) as? Boolean ?: false
                    if (isDir) continue

                    val path = nestedInArchive.getStringProperty(i, net.sf.sevenzipjbinding.PropID.PATH) ?: continue
                    if (path.startsWith(".") || path.contains("/.")) continue

                    val name = java.io.File(path).name
                    val targetFile = java.io.File(subDir, name)

                    var outStream: java.io.FileOutputStream? = null
                    nestedInArchive.extractSlow(i, net.sf.sevenzipjbinding.ISequentialOutStream { data ->
                        if (outStream == null) {
                            targetFile.parentFile?.mkdirs()
                            outStream = java.io.FileOutputStream(targetFile)
                        }
                        outStream!!.write(data)
                        data.size
                    })
                    outStream?.close()
                }

                nestedInArchive.close()
                nestedRandomAccessFile.close()
                nestedArchive.delete() // 删除嵌套压缩包
            } catch (e: Exception) {
                android.util.Log.e("SkinImport", "嵌套压缩包解压失败: ${nestedArchive.name} - ${e.message}")
                // 尝试用ZipInputStream解压
                try {
                    java.util.zip.ZipInputStream(nestedArchive.inputStream()).use { zipIn ->
                        var entry = zipIn.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val name = java.io.File(entry.name).name
                                val file = java.io.File(subDir, name)
                                file.outputStream().use { output -> zipIn.copyTo(output) }
                            }
                            entry = zipIn.nextEntry
                        }
                    }
                    nestedArchive.delete()
                } catch (e2: Exception) {
                    android.util.Log.e("SkinImport", "嵌套Zip解压也失败: ${e2.message}")
                }
            }
        }

        // 检测棋盘文件（支持多个棋盘：board.png, board (1).png, board (2).png, board1.png 等）
        val boardFiles = tempDir.listFiles()?.filter { file ->
            val name = file.name.lowercase()
            name.startsWith("board") && name.endsWith(".png") && !name.contains("/.")
        }?.sortedBy { it.name } ?: emptyList()


        // 导入每个棋盘
        for (boardFile in boardFiles) {

            val id = settingsManager.nextUserBoardId
            val targetDir = java.io.File(skinDir, "user_board_$id")
            targetDir.mkdirs()
            boardFile.copyTo(java.io.File(targetDir, "board.png"), overwrite = true)

            // 获取图片尺寸
            val options = android.graphics.BitmapFactory.Options()
            options.inJustDecodeBounds = true
            android.graphics.BitmapFactory.decodeFile(boardFile.absolutePath, options)
            val width = options.outWidth
            val height = options.outHeight

            // 根据原始文件名生成皮肤名称（最多7个字）
            val originalName = boardFile.name
                .removeSuffix(".png")
                .removePrefix("board")
                .trim()
                .replace("(", "")
                .replace(")", "")
            val skinName = if (originalName.isEmpty() || originalName.matches(Regex("\\d+"))) {
                "棋盘${id - 99}"
            } else {
                // 截取前3个字作为后缀，确保总长度不超过7个字（"棋盘-" + 最多3字）
                val suffix = originalName.take(3)
                "棋盘-$suffix"
            }.take(7)  // 确保不超过7个字

            val skinConfig = com.sojourners.xiangqi.ui.theme.SkinConfig(
                id = id,
                name = skinName,
                boardWidth = width,
                boardHeight = height,
                pieceSize = 80,
                isUserSkin = true,
                path = targetDir.absolutePath
            )
            settingsManager.userBoardSkins = settingsManager.userBoardSkins + skinConfig
            settingsManager.nextUserBoardId = id + 1
            names.add(skinConfig.name)
            if (boardId == 0) boardId = id  // 记录第一个导入的棋盘ID
        }

        // 检测棋子文件（支持多套棋子，支持SVG和PNG格式）
        val requiredPieces = com.sojourners.xiangqi.ui.theme.BuiltInSkins.REQUIRED_PIECE_FILES

        fun findPieceFile(dir: java.io.File, code: String): java.io.File? {
            // 优先SVG
            val svgFile = java.io.File(dir, "$code.svg")
            if (svgFile.exists()) return svgFile
            // 其次PNG
            val pngFile = java.io.File(dir, "$code.png")
            if (pngFile.exists()) return pngFile
            return null
        }

        // 1. 检测根目录下的棋子文件
        val rootPieceFiles = requiredPieces.mapNotNull { code ->
            findPieceFile(tempDir, code)?.let { code }
        }

        if (rootPieceFiles.size == 14) {
            val id = settingsManager.nextUserPieceId
            val targetDir = java.io.File(skinDir, "user_piece_$id")
            targetDir.mkdirs()

            requiredPieces.forEach { code ->
                val srcFile = findPieceFile(tempDir, code)!!
                val ext = srcFile.extension  // 获取实际扩展名（svg或png）
                srcFile.copyTo(java.io.File(targetDir, "$code.$ext"), overwrite = true)
            }

            val skinConfig = com.sojourners.xiangqi.ui.theme.SkinConfig(
                id = id,
                name = "棋子${id - 99}".take(7),
                boardWidth = 0,
                boardHeight = 0,
                pieceSize = 80,
                isUserSkin = true,
                path = targetDir.absolutePath
            )
            settingsManager.userPieceSkins = settingsManager.userPieceSkins + skinConfig
            settingsManager.nextUserPieceId = id + 1
            names.add(skinConfig.name)
            if (pieceId == 0) pieceId = id
        }

        // 2. 检测子文件夹中的棋子文件（每个文件夹作为一套）
        val subDirs = tempDir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") } ?: emptyList()

        for (subDir in subDirs) {
            val subPieceFiles = requiredPieces.mapNotNull { code ->
                findPieceFile(subDir, code)?.let { code }
            }

            if (subPieceFiles.size == 14) {
                val id = settingsManager.nextUserPieceId
                val targetDir = java.io.File(skinDir, "user_piece_$id")
                targetDir.mkdirs()

                // 根据文件夹名生成皮肤名称（最多7个字）
                val folderName = subDir.name.trim()
                val skinName = if (folderName.isEmpty() || folderName.matches(Regex("\\d+"))) {
                    "棋子${id - 99}"
                } else {
                    // 截取前3个字作为后缀，确保总长度不超过7个字
                    val suffix = folderName.take(3)
                    "棋子-$suffix"
                }.take(7)  // 确保不超过7个字

                requiredPieces.forEach { code ->
                    val srcFile = findPieceFile(subDir, code)!!
                    val ext = srcFile.extension  // 获取实际扩展名（svg或png）
                    srcFile.copyTo(java.io.File(targetDir, "$code.$ext"), overwrite = true)
                }

                val skinConfig = com.sojourners.xiangqi.ui.theme.SkinConfig(
                    id = id,
                    name = skinName,
                    boardWidth = 0,
                    boardHeight = 0,
                    pieceSize = 80,
                    isUserSkin = true,
                    path = targetDir.absolutePath
                )
                settingsManager.userPieceSkins = settingsManager.userPieceSkins + skinConfig
                settingsManager.nextUserPieceId = id + 1
                names.add(skinConfig.name)
                if (pieceId == 0) pieceId = id
            } else if (subPieceFiles.isNotEmpty()) {
                android.util.Log.w("SkinImport", "文件夹 ${subDir.name} 棋子文件不完整: ${subPieceFiles.size}/14")
            }
        }

        // 清理临时目录
        tempDir.deleteRecursively()

        return SkinImportResult(boardId = boardId, pieceId = pieceId, names = names)
    }

    // ─── 背景选择 ───

    fun toggleBackgroundSheet() {
        val show = !_uiState.value.showBackgroundSheet
        _uiState.value = _uiState.value.copy(
            showBackgroundSheet = show,
            showSkinSheet = false,
            showArrowSheet = false,
            showSchemeSheet = false
        )
    }

    fun toggleSchemeSheet() {
        val show = !_uiState.value.showSchemeSheet
        _uiState.value = _uiState.value.copy(
            showSchemeSheet = show,
            showSkinSheet = false,
            showArrowSheet = false,
            showBackgroundSheet = false
        )
    }

    fun setBackground(id: Int) {
        settingsManager.backgroundId = id
        _uiState.value = _uiState.value.copy(backgroundId = id)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(backgroundId = id) }
    }

    fun setBackgroundOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        settingsManager.backgroundOpacity = clamped
        _uiState.value = _uiState.value.copy(backgroundOpacity = clamped)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(backgroundOpacity = clamped) }
    }

    fun setTopBarOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        settingsManager.topBarOpacity = clamped
        _uiState.value = _uiState.value.copy(topBarOpacity = clamped)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(topBarOpacity = clamped) }
    }

    fun setBottomBarOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        settingsManager.bottomBarOpacity = clamped
        _uiState.value = _uiState.value.copy(bottomBarOpacity = clamped)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(bottomBarOpacity = clamped) }
    }

    fun setInfoPanelOpacity(opacity: Float) {
        val clamped = opacity.coerceIn(0f, 1f)
        settingsManager.infoPanelOpacity = clamped
        _uiState.value = _uiState.value.copy(infoPanelOpacity = clamped)
        // 写回当前用户自定义方案（内置方案不写）
        updateCurrentUserScheme { it.copy(infoPanelOpacity = clamped) }
    }

    fun setPanelFontColor(color: Long) {
        settingsManager.panelFontColor = color
        _uiState.value = _uiState.value.copy(panelFontColor = color)
        updateCurrentUserScheme { it.copy(panelFontColor = color) }
    }

    /** 导入用户背景图片 */
    fun importBackground(uri: android.net.Uri) {
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    importBackgroundFromUri(uri)
                }
                if (result != null) {
                    // 更新用户背景列表（立即生效）
                    _userBackgrounds.value = settingsManager.userBackgrounds
                    _uiState.value = _uiState.value.copy(
                        statusMessage = "已导入背景: ${result.name}",
                        backgroundId = result.id
                    )
                } else {
                    _uiState.value = _uiState.value.copy(statusMessage = "导入背景失败")
                }
            } catch (e: Exception) {
                android.util.Log.e("BackgroundImport", "导入失败", e)
                _uiState.value = _uiState.value.copy(statusMessage = "导入失败: ${e.message}")
            }
        }
    }

    /** 从URI导入背景图片 */
    private fun importBackgroundFromUri(uri: android.net.Uri): BackgroundConfig? {
        val bgDir = settingsManager.getBackgroundDir()
        if (!bgDir.exists()) bgDir.mkdirs()

        // 分配新ID
        val id = settingsManager.nextUserBackgroundId
        settingsManager.nextUserBackgroundId = id + 1

        // 创建背景目录
        val targetDir = java.io.File(bgDir, "user_bg_$id")
        targetDir.mkdirs()

        // 复制图片文件
        val targetFile = java.io.File(targetDir, "background.png")
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            targetFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }

        // 生成名称
        val name = "背景$id"

        // 保存配置
        val bgConfig = BackgroundConfig(id, name, true, targetDir.absolutePath)
        val currentList = settingsManager.userBackgrounds
        settingsManager.userBackgrounds = currentList + bgConfig
        settingsManager.backgroundId = id

        return bgConfig
    }

    /** 删除用户背景 */
    fun deleteUserBackground(id: Int) {
        val backgrounds = settingsManager.userBackgrounds
        val bg = backgrounds.find { it.id == id }
        if (bg != null) {
            val dir = java.io.File(bg.path)
            if (dir.exists()) dir.deleteRecursively()
            settingsManager.userBackgrounds = backgrounds.filter { it.id != id }
            // 更新用户背景列表（立即生效）
            _userBackgrounds.value = settingsManager.userBackgrounds
            if (settingsManager.backgroundId == id) {
                settingsManager.backgroundId = 1
                _uiState.value = _uiState.value.copy(backgroundId = 1)
            }
        }
    }

    /** 重命名用户背景 */
    fun renameUserBackground(id: Int, newName: String) {
        val backgrounds = settingsManager.userBackgrounds
        val bg = backgrounds.find { it.id == id }
        if (bg != null) {
            val newBg = bg.copy(name = newName)
            settingsManager.userBackgrounds = backgrounds.map { if (it.id == id) newBg else it }
            // 更新用户背景列表（立即生效）
            _userBackgrounds.value = settingsManager.userBackgrounds
        }
    }

    /** 将当前走棋历史导出为 PGN 文本 */
    fun exportPgn(): String {
        val state = _uiState.value
        val initialBoard = boardHistory.firstOrNull() ?: BoardState.initial()
        return com.sojourners.xiangqi.pgn.PgnUtils.exportPgn(
            com.sojourners.xiangqi.pgn.PgnData(
                fen = initialBoard.toFen(),
                moves = movesHistory.toList(),
                notations = state.moveNotations
            )
        )
    }

    /** 按记录ID加载棋谱到主界面 */
    fun loadRecord(recordId: Long) {
        viewModelScope.launch {
            val record = gameRepository.getRecord(recordId) ?: return@launch
            val source = record.source.lowercase()
            val pgnResult = com.sojourners.xiangqi.pgn.PgnParser.parse(record.moves.trim())
            if (pgnResult != null) {
                loadGameTree(pgnResult.root, pgnResult.metadata.fen, record.title)
                return@launch
            }

            if (source == "xqf" || source == "cbl" || source == "cbr") {
                _uiState.value = _uiState.value.copy(statusMessage = "棋谱解析失败")
                return@launch
            }

            val moves = record.moves.split(Regex("[\\s,]+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            val root = GameNode.fromUcciList(record.fen.ifEmpty { BoardState.INITIAL_FEN }, moves)
            loadGameTree(root, record.fen.ifEmpty { BoardState.INITIAL_FEN }, record.title)
        }
    }

    /** 从 SAF Uri 导入棋谱，支持 XQF / PGN / CBL / CBR */
    fun loadFromUri(uri: android.net.Uri, fileName: String, dirFiles: List<Pair<android.net.Uri, String>> = emptyList()): String {
        return try {
            val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return "无法读取文件: $fileName"
            val dotIndex = fileName.lastIndexOf('.')
            val extension = if (dotIndex >= 0) fileName.substring(dotIndex + 1).lowercase() else ""
            val nameNoExt = if (dotIndex >= 0) fileName.substring(0, dotIndex) else fileName
            when (extension) {
                "xqf" -> {
                    val xqf = XqfParser.parse(bytes) ?: return "XQF 解析失败"
                    loadGameTree(xqf.root, xqf.board.toFen(), "已加载棋谱：${xqf.red.ifEmpty { "红方" }} vs ${xqf.black.ifEmpty { "黑方" }}")
                    "XQF 棋谱已加载"
                }
                "pgn" -> {
                    val text = bytes.toString(Charsets.UTF_8)
                    val result = PgnParser.parse(text) ?: return "PGN 解析失败"
                    loadGameTree(result.root, result.metadata.fen, "已加载棋谱：${result.metadata.red} vs ${result.metadata.black}")
                    "PGN 棋谱已加载"
                }
                "cbl" -> {
                    val cbl = CblParser.parseCblFile(bytes) ?: return "CBL 解析失败"
                    val game = cbl.games.firstOrNull() ?: return "CBL 文件中没有棋谱"
                    if (cbl.games.size > 1) {
                        pendingCblGames = cbl.games
                        pendingCblName = nameNoExt
                        _uiState.value = _uiState.value.copy(
                            cblSelectionTitle = "${cbl.name.ifEmpty { nameNoExt }}（${cbl.games.size}盘）",
                            cblSelectionItems = cbl.games.mapIndexed { index, item ->
                                CblSelectionItem(
                                    index = index,
                                    title = item.metadata.title.ifEmpty { "未命名 #${index + 1}" },
                                    red = item.metadata.red.ifEmpty { "红方" },
                                    black = item.metadata.black.ifEmpty { "黑方" }
                                )
                            },
                            statusMessage = "请选择要打开的棋谱"
                        )
                        "CBL 已解析：共 ${cbl.games.size} 个棋谱，请选择"
                    } else {
                        loadGameTree(game.root, game.board.toFen(), "已加载棋谱：${game.metadata.title.ifEmpty { nameNoExt }}")
                        "CBL 棋谱已加载: ${game.metadata.title.ifEmpty { nameNoExt }}"
                    }
                }
                "cbr" -> {
                    val game = CblParser.parseCbrFile(bytes) ?: return "CBR 解析失败"
                    loadGameTree(game.root, game.board.toFen(), "已加载棋谱：${game.metadata.title.ifEmpty { nameNoExt }}")
                    "CBR 棋谱已加载: ${game.metadata.title.ifEmpty { nameNoExt }}"
                }
                else -> "不支持的文件格式: $extension"
            }
        } catch (e: Exception) {
            "加载失败: ${e.message}"
        }
    }

    fun loadPendingCblGame(index: Int) {
        val game = pendingCblGames.getOrNull(index) ?: return
        val title = game.metadata.title.ifEmpty { "${pendingCblName.ifEmpty { "CBL" }} #${index + 1}" }
        pendingCblGames = emptyList()
        pendingCblName = ""
        _uiState.value = _uiState.value.copy(
            cblSelectionTitle = "",
            cblSelectionItems = emptyList()
        )
        loadGameTree(game.root, game.board.toFen(), "已加载棋谱：$title")
    }

    fun dismissCblSelection() {
        pendingCblGames = emptyList()
        pendingCblName = ""
        _uiState.value = _uiState.value.copy(
            cblSelectionTitle = "",
            cblSelectionItems = emptyList()
        )
    }

    fun loadPgn(pgnText: String) {
        val result = com.sojourners.xiangqi.pgn.PgnParser.parse(pgnText)
        if (result == null) {
            _uiState.value = _uiState.value.copy(statusMessage = "PGN 解析失败")
            return
        }
        val root = result.root
        val m = result.metadata
        loadGameTree(root, m.fen, "已加载棋谱：${m.red} vs ${m.black}")
    }

    /** 从 XQF 二进制导入棋谱（保留完整分支树） */
    fun loadXqf(bytes: ByteArray) {
        val xqf = com.sojourners.xiangqi.pgn.XqfParser.parse(bytes)
        if (xqf == null) {
            _uiState.value = _uiState.value.copy(statusMessage = "XQF 解析失败")
            return
        }
        val root = xqf.root
        val fen = xqf.board.toFen()
        val red = xqf.red.ifEmpty { "红方" }
        val black = xqf.black.ifEmpty { "黑方" }
        loadGameTree(root, fen, "已加载棋谱：$red vs $black")
    }

    /**
     * 通用树形加载：保留 GameNode 完整树（含变招+备注），同时沿主线构建 boardHistory/movesHistory 用于引擎兼容
     */
    private fun loadGameTree(root: GameNode, fen: String, statusMsg: String) {
        val initialBoard = BoardState.fromFen(fen)
        boardHistory.clear()
        boardHistory.add(initialBoard)
        movesHistory.clear()
        baseFen = fen

        // 沿主分支重放，构建完整历史（用于引擎 position moves 调用）
        var board = initialBoard
        var node = root
        while (node.children.isNotEmpty()) {
            val child = node.children[0]
            val move = child.move ?: break
            board = board.makeMove(move)
            boardHistory.add(board)
            movesHistory.add(move)
            node = child
        }
        historyIndex = boardHistory.size - 1

        // 设置树形导航：当前位于主线末尾
        rootNode = root
        currentNode = node

        val state = _uiState.value
        _uiState.value = state.copy(
            boardState = board,
            selectedPos = null,
            legalMoves = emptyList(),
            lastMove = node.move,
            thinkData = null,
            statusMessage = statusMsg,
            canUndo = historyIndex > 0,
            canRedo = false,
            moveIndex = historyIndex,
            totalMoves = movesHistory.size,
            moveNotations = computeMoveNotations(),
            rootNode = root,
            currentNode = node,
            currentBranchIndex = node.branchIndex,
            currentComment = node.comment,
            showFileManager = false
        )
    }

    /**
     * 切换到父节点的第 index 个子分支。
     */
    fun selectBranch(parentNode: GameNode, index: Int) {
        val target = parentNode.children.getOrNull(index) ?: return
        navigateToNode(target)
    }

    /**
     * 通过 UCCI 路径选择分支：用于 UI 点击棋谱树节点后的导航。
     */
    fun selectBranchByUcciPath(ucciPath: List<String>) {
        val root = rootNode ?: return
        var current = root
        for (ucci in ucciPath) {
            current = current.children.firstOrNull { it.move?.toUcci() == ucci } ?: return
        }
        navigateToNode(current)
    }

    fun updateNodeComment(ucciPath: List<String>, comment: String) {
        val root = rootNode ?: return
        var target = root
        for (ucci in ucciPath) {
            target = target.children.firstOrNull { it.move?.toUcci() == ucci } ?: return
        }
        target.comment = comment
        val state = _uiState.value
        _uiState.value = state.copy(
            rootNode = root,
            currentComment = if (target == currentNode) comment else state.currentComment,
            commentRevision = state.commentRevision + 1
        )
    }

    /**
     * 跳到指定节点（含其完整主线重放），同步 boardHistory/historyIndex/boardState。
     */
    private fun navigateToNode(target: GameNode) {
        val root = rootNode ?: return
        val initialBoard = BoardState.fromFen(root.fen)
        boardHistory.clear()
        boardHistory.add(initialBoard)
        movesHistory.clear()
        baseFen = root.fen

        // 沿主线重放，遇到 target 时停止继续累积（target 之后的着法不入历史，作为"未来着法"）
        var board = initialBoard
        var node: GameNode = root
        // 先沿主线走到 target 的深度
        val targetPath = target.toUcciPath()
        for (ucci in targetPath) {
            val move = Move.fromUcci(ucci) ?: continue
            val piece = board[move.from]
            val captured = board[move.to]
            val fullMove = Move(move.from, move.to, piece, captured)
            board = board.makeMove(fullMove)
            boardHistory.add(board)
            movesHistory.add(fullMove)
        }
        // currentNode 应当是 target；但主线可能仍包含 target 之后的内容，需沿 target 的主线继续构建剩余历史
        // 这里把 target 之后沿 children[0] 的所有着法也加入历史，以便支持"下一步"导航
        var tailNode = target
        while (tailNode.children.isNotEmpty()) {
            val ch = tailNode.children[0]
            val mv = ch.move ?: break
            val piece = board[mv.from]
            val captured = board[mv.to]
            val fullMove = Move(mv.from, mv.to, piece, captured)
            board = board.makeMove(fullMove)
            boardHistory.add(board)
            movesHistory.add(fullMove)
            tailNode = ch
        }
        historyIndex = targetPath.size  // target 是当前局面（historyIndex=已走过的步数）

        currentNode = target
        val state = _uiState.value
        _uiState.value = state.copy(
            boardState = boardHistory[historyIndex],
            selectedPos = null,
            legalMoves = emptyList(),
            lastMove = target.move,
            thinkData = null,
            statusMessage = "",
            canUndo = historyIndex > 0,
            canRedo = historyIndex < boardHistory.size - 1,
            moveIndex = historyIndex,
            totalMoves = movesHistory.size,
            moveNotations = computeMoveNotations(),
            rootNode = root,
            currentNode = target,
            currentBranchIndex = target.branchIndex,
            currentComment = target.comment
        )

        // 刷新开局库
        if (state.enableBook || state.enableCloudBook) {
            viewModelScope.launch {
                val moves = bookManager.queryAll(boardHistory[historyIndex])
                _uiState.value = _uiState.value.copy(bookMoves = moves)
            }
        }

        // 分析模式下重新分析新局面
        if (state.analysisMode) {
            analysisJob?.cancel()
            analysisJob = viewModelScope.launch {
                if (!_uiState.value.analysisMode) return@launch
                engineManager.stopSearch()
                delay(100)
                engineManager.startAnalysis(baseFen, getUcciMoveList())
                _uiState.value = _uiState.value.copy(statusMessage = "分析中...")
            }
        }
    }

    /** 沿主线重放 boardHistory/movesHistory（不改变 currentNode） */
    private fun rebuildHistoryAlongMain() {
        val root = rootNode ?: return
        val initialBoard = BoardState.fromFen(root.fen)
        boardHistory.clear()
        boardHistory.add(initialBoard)
        movesHistory.clear()
        baseFen = root.fen
        var board = initialBoard
        var node = root
        while (node.children.isNotEmpty()) {
            val child = node.children[0]
            val move = child.move ?: break
            val piece = board[move.from]
            val captured = board[move.to]
            val fullMove = Move(move.from, move.to, piece, captured)
            board = board.makeMove(fullMove)
            boardHistory.add(board)
            movesHistory.add(fullMove)
            node = child
        }
    }

    // ─── 局面编辑 ───

    fun resetBoard() {
        boardHistory.clear()
        boardHistory.add(BoardState.initial())
        movesHistory.clear()
        baseFen = BoardState.INITIAL_FEN  // 重置起始FEN
        historyIndex = 0
        settingsManager.clearSavedGame()  // 清除保存的游戏状态
        // 同步清空树形导航的私有字段（否则 makeMove 会往旧树上挂新着法）
        rootNode = null
        currentNode = null
        val state = _uiState.value
        _uiState.value = state.copy(
            boardState = BoardState.initial(),
            selectedPos = null,
            legalMoves = emptyList(),
            lastMove = null,
            thinkData = null,
            statusMessage = "",
            canUndo = false,
            canRedo = false,
            moveIndex = 0,
            totalMoves = 0,
            moveNotations = emptyList(),
            rootNode = null,
            currentNode = null,
            currentBranchIndex = -1,
            currentComment = "",
            enginePlayRed = false,
            enginePlayBlack = false,
            analysisMode = false
        )
    }

    fun flipBoard() {
        _uiState.value = _uiState.value.copy(isFlipped = !_uiState.value.isFlipped)
    }

    fun loadFen(fen: String) {
        val bs = BoardState.fromFen(fen)
        val state = _uiState.value
        boardHistory.clear()
        boardHistory.add(bs)
        movesHistory.clear()
        baseFen = fen  // 保存起始FEN
        historyIndex = 0
        // 重置树形导航：以该FEN为根
        val root = GameNode.createRoot(fen)
        rootNode = root
        currentNode = root
        _uiState.value = state.copy(
            boardState = bs,
            selectedPos = null,
            legalMoves = emptyList(),
            lastMove = null,
            thinkData = null,
            statusMessage = "",
            canUndo = false,
            canRedo = false,
            moveIndex = 0,
            totalMoves = 0,
            moveNotations = emptyList(),
            rootNode = root,
            currentNode = root,
            currentBranchIndex = -1,
            currentComment = ""
        )
        // 分析模式下重新分析新局面，遵守UCCI协议时序
        if (state.analysisMode) {
            analysisJob?.cancel()
            analysisJob = viewModelScope.launch {
                if (!_uiState.value.analysisMode) return@launch
                // 必须先停搜索
                engineManager.stopSearch()
                // 安全缓冲，等待引擎返回bestmove
                delay(100)
                // 编辑后的局面直接传FEN，不是从初始局面+着法
                engineManager.startAnalysis(fen, emptyList())
                _uiState.value = _uiState.value.copy(statusMessage = "分析中...")
            }
        }
    }

    /**
     * 粘贴入口：自动识别剪贴板文本是 FEN 还是 "FEN moves ucci..."。
     * - 纯 FEN：加载局面，清空棋谱
     * - FEN&Move：加载棋谱并填充到棋谱面板
     *
     * @throws IllegalArgumentException 解析失败时抛出，含具体步骤信息
     */
    fun loadFenOrMoves(text: String) {
        val parsed = com.sojourners.xiangqi.pgn.PgnUtils.parseFenAndMoves(text)

        if (parsed.moves.isEmpty()) {
            // 纯 FEN
            loadFen(parsed.fen)
            return
        }

        // FEN&Move：重放着法，构建棋谱历史
        val initialBoard = BoardState.fromFen(parsed.fen)
        boardHistory.clear()
        boardHistory.add(initialBoard)
        movesHistory.clear()
        baseFen = parsed.fen

        var board = initialBoard
        for (move in parsed.moves) {
            val piece = board[move.from]
            val fullMove = move.copy(piece = piece, captured = board[move.to])
            board = board.makeMove(fullMove)
            boardHistory.add(board)
            movesHistory.add(fullMove)
        }
        historyIndex = boardHistory.size - 1

        val state = _uiState.value
        _uiState.value = state.copy(
            boardState = board,
            selectedPos = null,
            legalMoves = emptyList(),
            lastMove = parsed.moves.lastOrNull(),
            thinkData = null,
            statusMessage = "已加载棋谱（FEN&Move，${parsed.moves.size}手）",
            canUndo = historyIndex > 0,
            canRedo = false,
            moveIndex = historyIndex,
            totalMoves = movesHistory.size,
            moveNotations = computeMoveNotations()
        )

        // 分析模式下重新分析末尾局面
        if (state.analysisMode) {
            analysisJob?.cancel()
            analysisJob = viewModelScope.launch {
                if (!_uiState.value.analysisMode) return@launch
                engineManager.stopSearch()
                delay(100)
                val ucciMoves = movesHistory.take(historyIndex).map { it.toUcci() }
                engineManager.startAnalysis(baseFen, ucciMoves)
                _uiState.value = _uiState.value.copy(statusMessage = "分析中...")
            }
        }
    }

    // ─── 设置 ───

    fun setFixedTime(timeMs: Int) {
        settingsManager.fixedTime = timeMs
        _uiState.value = _uiState.value.copy(fixedTime = timeMs)
    }

    fun setFixedDepth(depth: Int) {
        settingsManager.fixedDepth = depth
        _uiState.value = _uiState.value.copy(fixedDepth = depth)
    }

    fun toggleHint() {
        val newVal = !_uiState.value.showHint
        settingsManager.showHint = newVal
        _uiState.value = _uiState.value.copy(showHint = newVal)
    }

    /** 切换本地库 - 与云库互斥，只能二选一 */
    fun toggleBook() {
        val wasOn = _uiState.value.enableBook
        // 互斥: 开启本地库同时关闭云库
        bookManager.enableLocalBook = !wasOn
        bookManager.enableCloudBook = wasOn // 之前本地库开着则现在关→云库保持关; 之前关则现在开→关云库
        settingsManager.enableBook = !wasOn
        settingsManager.enableCloudBook = wasOn
        _uiState.value = _uiState.value.copy(
            enableBook = !wasOn,
            enableCloudBook = wasOn
        )
        if (!wasOn) refreshBookMoves()
        else _uiState.value = _uiState.value.copy(bookMoves = emptyList(), showBookPanel = false, bookDebugInfo = "")
    }

    /** 切换云库 - 与本地库互斥，只能二选一 */
    fun toggleCloudBook() {
        val wasOn = _uiState.value.enableCloudBook
        // 互斥: 开启云库同时关闭本地库
        bookManager.enableCloudBook = !wasOn
        bookManager.enableLocalBook = wasOn
        settingsManager.enableCloudBook = !wasOn
        settingsManager.enableBook = wasOn
        _uiState.value = _uiState.value.copy(
            enableCloudBook = !wasOn,
            enableBook = wasOn
        )
        if (!wasOn) refreshBookMoves()
        else _uiState.value = _uiState.value.copy(bookMoves = emptyList(), showBookPanel = false)
    }

    /** 切换连线服务 */
    fun toggleLinkService(context: Context) {
        // 只检查服务实际运行状态，这是最准确的状态
        if (LinkService.isRunning) {
            _uiState.value = _uiState.value.copy(
                linkServiceRunning = true,  // 同步UI状态
                statusMessage = "连线已在运行，请通过悬浮窗退出"
            )
            return
        }
        // 服务未运行，确保UI状态同步
        _uiState.value = _uiState.value.copy(linkServiceRunning = false)

        // 始终弹出权限对话框，让用户在对话框里操作连线
        val hasOverlayPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.provider.Settings.canDrawOverlays(context)
        } else true
        val hasAccessibilityPermission = AutoClickService.isReady()

        // 检查电池优化白名单状态
        val hasBatteryOptimizationIgnored = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        } else true

        // 获取连线方案信息
        val schemes = settingsManager.linkSchemes
        val currentScheme = settingsManager.currentLinkScheme

        _uiState.value = _uiState.value.copy(
            showLinkPermissionDialog = true,
            hasOverlayPermission = hasOverlayPermission,
            hasAccessibilityPermission = hasAccessibilityPermission,
            hasBatteryOptimizationIgnored = hasBatteryOptimizationIgnored,
            linkSchemeNames = schemes.map { it.name },
            currentLinkSchemeId = currentScheme.id,
            currentLinkSchemeName = currentScheme.name,
            currentLinkSchemeGroups = currentScheme.getSortedGroups(),
            autoContinue = settingsManager.autoContinue,
            autoSaveToFavorite = settingsManager.autoSaveToFavorite,
            canEditCurrentScheme = !currentScheme.isBuiltin,  // 内置方案不可编辑
            canDeleteCurrentScheme = !currentScheme.isBuiltin && schemes.size > 1  // 内置方案不可删除，且至少保留1个方案
        )
    }

    /** 选择连线方案 */
    fun selectLinkScheme(schemeId: Int) {
        settingsManager.currentLinkSchemeId = schemeId
        val schemes = settingsManager.linkSchemes
        val scheme = schemes.find { it.id == schemeId } ?: LinkScheme.DEFAULT
        _uiState.value = _uiState.value.copy(
            currentLinkSchemeId = schemeId,
            currentLinkSchemeName = scheme.name,
            currentLinkSchemeGroups = scheme.getSortedGroups(),
            canEditCurrentScheme = !scheme.isBuiltin,  // 内置方案不可编辑
            canDeleteCurrentScheme = !scheme.isBuiltin && schemes.size > 1  // 内置方案不可删除，且至少保留1个方案
        )
    }

    /** 从权限对话框中启动连线（权限齐全后点击） */
    fun startLinkFromDialog(context: Context) {
        // 关闭对话框
        _uiState.value = _uiState.value.copy(showLinkPermissionDialog = false)

        // Android 14+: 授权后 MainActivity 已直接启动 LinkService
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (LinkService.isRunning) {
                _uiState.value = _uiState.value.copy(
                    linkServiceRunning = true,
                    statusMessage = "连线服务已启动"
                )
                return
            }
            // 未运行则重新请求权限
            XiangqiApp.requestScreenCaptureAction?.invoke()
            return
        }

        // Android 13及以下：使用保存的权限数据
        val mpResult = XiangqiApp.pendingMediaProjectionResult
        if (mpResult == null) {
            _uiState.value = _uiState.value.copy(statusMessage = "请授权屏幕截图权限以启用连线功能")
            XiangqiApp.requestScreenCaptureAction?.invoke()
            return
        }

        startLinkServiceWithCapture(context, mpResult.first, mpResult.second)
    }

    /** 用 MediaProjection 数据启动连线服务 */
    private fun startLinkServiceWithCapture(context: Context, resultCode: Int, data: Intent) {
        try {
            val intent = Intent(context, LinkService::class.java).apply {
                putExtra("mpResultCode", resultCode)
                putExtra("mpData", data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            XiangqiApp.pendingMediaProjectionResult = null // 消费掉
            _uiState.value = _uiState.value.copy(
                linkServiceRunning = true,
                statusMessage = "连线服务已启动"
            )
        } catch (e: Exception) {
            android.util.Log.e("GameViewModel", "启动连线服务失败", e)
            _uiState.value = _uiState.value.copy(
                linkServiceRunning = false,
                statusMessage = "连线启动失败: ${e.message}"
            )
        }
    }

    /** 屏幕截图权限已授予（由 MainActivity onResume 检测到权限结果后调用） */
    fun onScreenCaptureGranted() {
        // 当 pendingMediaProjectionResult 已设置时，用户可能还需要再次点击连线
        _uiState.value = _uiState.value.copy(
            statusMessage = "屏幕截图权限已授予，请再次点击连线"
        )
    }

    /** 关闭悬浮窗权限提示对话框 */
    fun dismissLinkPermissionDialog() {
        _uiState.value = _uiState.value.copy(showLinkPermissionDialog = false)
    }

    /** 显示关键词编辑对话框 */
    fun showLinkSchemeEditDialog() {
        _uiState.value = _uiState.value.copy(showLinkSchemeEditDialog = true)
    }

    /** 关闭关键词编辑对话框 */
    fun dismissLinkSchemeEditDialog() {
        _uiState.value = _uiState.value.copy(showLinkSchemeEditDialog = false)
    }

    /** 显示新增方案对话框 */
    fun showAddSchemeDialog() {
        _uiState.value = _uiState.value.copy(showAddSchemeDialog = true)
    }

    /** 关闭新增方案对话框 */
    fun dismissAddSchemeDialog() {
        _uiState.value = _uiState.value.copy(showAddSchemeDialog = false)
    }

    /** 添加新的连线方案 */
    fun addNewLinkScheme(name: String, groups: List<KeywordGroup>): Boolean {
        if (name.isEmpty()) return false
        // 检查方案数量限制（最多10个：1个内置 + 9个用户）
        val totalSchemes = settingsManager.linkSchemes.size
        if (totalSchemes >= 10) {
            return false  // 超过限制，不添加
        }
        val newId = settingsManager.nextLinkSchemeId
        val newScheme = LinkScheme(
            id = newId,
            name = name,
            isBuiltin = false,
            groups = groups
        )
        val userSchemes = settingsManager.userLinkSchemes.toMutableList()
        userSchemes.add(newScheme)
        settingsManager.userLinkSchemes = userSchemes
        settingsManager.nextLinkSchemeId = newId + 1
        // 选中新方案
        settingsManager.currentLinkSchemeId = newId
        refreshLinkSchemeUiState()
        return true
    }

    /** 删除连线方案 */
    fun deleteLinkScheme(schemeId: Int) {
        if (schemeId == 1) return  // 不能删除默认方案
        val userSchemes = settingsManager.userLinkSchemes.toMutableList()
        userSchemes.removeIf { it.id == schemeId }
        settingsManager.userLinkSchemes = userSchemes
        // 如果删除的是当前方案，切换到默认方案
        if (settingsManager.currentLinkSchemeId == schemeId) {
            settingsManager.currentLinkSchemeId = 1
        }
        refreshLinkSchemeUiState()
    }

    /** 刷新连线方案UI状态 */
    private fun refreshLinkSchemeUiState() {
        val schemes = settingsManager.linkSchemes
        val currentScheme = settingsManager.currentLinkScheme
        _uiState.value = _uiState.value.copy(
            linkSchemeNames = schemes.map { it.name },
            currentLinkSchemeId = currentScheme.id,
            currentLinkSchemeName = currentScheme.name,
            currentLinkSchemeGroups = currentScheme.getSortedGroups(),
            autoContinue = settingsManager.autoContinue,
            canEditCurrentScheme = !currentScheme.isBuiltin,  // 内置方案不可编辑
            canDeleteCurrentScheme = !currentScheme.isBuiltin && schemes.size > 1  // 内置方案不可删除，且至少保留1个方案
        )
    }

    /** 切换自动续盘开关 */
    fun toggleAutoContinue() {
        settingsManager.autoContinue = !settingsManager.autoContinue
        _uiState.value = _uiState.value.copy(autoContinue = settingsManager.autoContinue)
    }

    /** 切换自动保存棋谱到收藏夹开关 */
    fun toggleAutoSaveToFavorite() {
        settingsManager.autoSaveToFavorite = !settingsManager.autoSaveToFavorite
        _uiState.value = _uiState.value.copy(autoSaveToFavorite = settingsManager.autoSaveToFavorite)
    }

    /** 更新当前方案的关键词组 */
    fun updateLinkSchemeKeywords(newGroups: List<KeywordGroup>) {
        val currentId = settingsManager.currentLinkSchemeId
        if (currentId == 1) return  // 内置方案不可编辑
        // 用户自定义方案：直接更新
        val userSchemes = settingsManager.userLinkSchemes.toMutableList()
        val index = userSchemes.indexOfFirst { it.id == currentId }
        if (index >= 0) {
            userSchemes[index] = userSchemes[index].copy(groups = newGroups)
            settingsManager.userLinkSchemes = userSchemes
        }
        // 更新UI状态
        val scheme = settingsManager.currentLinkScheme
        _uiState.value = _uiState.value.copy(
            currentLinkSchemeGroups = scheme.getSortedGroups()
        )
    }

    /** 刷新连线权限状态（onResume时调用） */
    fun refreshLinkPermissions(context: Context) {
        val hasOverlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            android.provider.Settings.canDrawOverlays(context)
        } else true
        val hasAccessibility = AutoClickService.isReady()
        val hasBatteryOptimizationIgnored = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        } else true
        _uiState.value = _uiState.value.copy(
            hasOverlayPermission = hasOverlay,
            hasAccessibilityPermission = hasAccessibility,
            hasBatteryOptimizationIgnored = hasBatteryOptimizationIgnored
        )
    }

    /** 设置云库地址 */
    fun setCloudBookUrl(url: String) {
        settingsManager.cloudBookUrl = url
        _uiState.value = _uiState.value.copy(cloudBookUrl = url)
    }

    /** 刷新开局库着法 */
    fun refreshBookMoves() {
        viewModelScope.launch {
            val state = _uiState.value
            val sourceName = if (state.enableCloudBook) "云库" else "本地库"

            _uiState.value = state.copy(statusMessage = "正在查询${sourceName}...")
            try {
                val moves = bookManager.queryAll(state.boardState)
                val debugInfo = bookManager.getBookDebugInfo()
                val msg = when {
                    moves.isEmpty() -> "${sourceName}无结果"
                    else -> "${sourceName}找到${moves.size}个着法"
                }
                _uiState.value = _uiState.value.copy(
                    bookMoves = moves,
                    showBookPanel = true,
                    bookDebugInfo = debugInfo,
                    statusMessage = msg
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    statusMessage = "${sourceName}查询失败: ${e.message}",
                    bookMoves = emptyList()
                )
            }
        }
    }

    // ─── UI方案管理 ───

    /** 应用UI方案 */
    fun applyScheme(scheme: UiScheme) {
        settingsManager.appThemeStyle = scheme.appThemeStyle
        settingsManager.customPrimaryColor = scheme.customPrimaryColor
        settingsManager.boardThemeId = scheme.boardThemeId
        settingsManager.pieceThemeId = scheme.pieceThemeId
        settingsManager.pieceScale = scheme.pieceScale
        settingsManager.pieceOffsetX = scheme.pieceOffsetX
        settingsManager.pieceOffsetY = scheme.pieceOffsetY
        settingsManager.boardScale = scheme.boardScale
        settingsManager.boardOpacity = scheme.boardOpacity
        settingsManager.pieceOpacity = scheme.pieceOpacity
        settingsManager.boardCornerRadius = scheme.boardCornerRadius
        settingsManager.backgroundId = scheme.backgroundId
        settingsManager.backgroundOpacity = scheme.backgroundOpacity
        settingsManager.topBarOpacity = scheme.topBarOpacity
        settingsManager.bottomBarOpacity = scheme.bottomBarOpacity
        settingsManager.infoPanelOpacity = scheme.infoPanelOpacity
        settingsManager.currentUiSchemeId = scheme.id

        // 更新UI状态
        _uiState.value = _uiState.value.copy(
            appThemeStyle = scheme.appThemeStyle,
            boardThemeId = scheme.boardThemeId,
            pieceThemeId = scheme.pieceThemeId,
            pieceScale = scheme.pieceScale,
            pieceOffsetX = scheme.pieceOffsetX,
            pieceOffsetY = scheme.pieceOffsetY,
            boardScale = scheme.boardScale,
            boardOpacity = scheme.boardOpacity,
            pieceOpacity = scheme.pieceOpacity,
            boardCornerRadius = scheme.boardCornerRadius,
            backgroundId = scheme.backgroundId,
            backgroundOpacity = scheme.backgroundOpacity,
            topBarOpacity = scheme.topBarOpacity,
            bottomBarOpacity = scheme.bottomBarOpacity,
            infoPanelOpacity = scheme.infoPanelOpacity,
            currentSchemeName = scheme.name,
            statusMessage = "已切换到${scheme.name}方案"
        )
    }

    /** 保存当前设置为新方案 */
    fun saveCurrentAsScheme(name: String) {
        val state = _uiState.value
        val newId = settingsManager.nextUiSchemeId

        val newScheme = UiScheme(
            id = newId,
            name = name,
            isBuiltin = false,
            appThemeStyle = state.appThemeStyle,
            customPrimaryColor = settingsManager.customPrimaryColor,
            boardThemeId = state.boardThemeId,
            pieceThemeId = state.pieceThemeId,
            pieceScale = state.pieceScale,
            pieceOffsetX = state.pieceOffsetX,
            pieceOffsetY = state.pieceOffsetY,
            boardScale = state.boardScale,
            boardOpacity = state.boardOpacity,
            pieceOpacity = state.pieceOpacity,
            boardCornerRadius = state.boardCornerRadius,
            backgroundId = state.backgroundId,
            backgroundOpacity = state.backgroundOpacity,
            topBarOpacity = state.topBarOpacity,
            bottomBarOpacity = state.bottomBarOpacity,
            infoPanelOpacity = state.infoPanelOpacity
        )

        // 添加到用户方案列表
        val userSchemes = settingsManager.userUiSchemes.toMutableList()
        userSchemes.add(newScheme)
        settingsManager.userUiSchemes = userSchemes
        settingsManager.nextUiSchemeId = newId + 1
        settingsManager.currentUiSchemeId = newId

        _uiState.value = _uiState.value.copy(
            currentSchemeName = name,
            statusMessage = "已保存方案: $name"
        )
    }

    /** 删除用户自定义方案 */
    fun deleteScheme(scheme: UiScheme) {
        if (scheme.isBuiltin) return  // 内置方案不可删除

        val userSchemes = settingsManager.userUiSchemes.toMutableList()
        userSchemes.removeAll { it.id == scheme.id }
        settingsManager.userUiSchemes = userSchemes

        // 如果删除的是当前方案，切换到默认方案
        if (settingsManager.currentUiSchemeId == scheme.id) {
            val defaultScheme = BuiltInUiSchemes.getById(1)!!
            applyScheme(defaultScheme)
        }

        _uiState.value = _uiState.value.copy(
            statusMessage = "已删除方案: ${scheme.name}"
        )
    }

    /** 重命名用户自定义方案 */
    fun renameScheme(scheme: UiScheme, newName: String) {
        if (scheme.isBuiltin) return  // 内置方案不可重命名

        val userSchemes = settingsManager.userUiSchemes.toMutableList()
        val index = userSchemes.indexOfFirst { it.id == scheme.id }
        if (index >= 0) {
            userSchemes[index] = userSchemes[index].copy(name = newName)
            settingsManager.userUiSchemes = userSchemes
        }

        // 如果是当前方案，更新显示名称
        if (settingsManager.currentUiSchemeId == scheme.id) {
            _uiState.value = _uiState.value.copy(currentSchemeName = newName)
        }

        _uiState.value = _uiState.value.copy(
            statusMessage = "已重命名方案: $newName"
        )
    }

    /** 获取所有UI方案（内置+用户） */
    fun getAllSchemes(): List<UiScheme> = settingsManager.uiSchemes

    /** 获取当前方案 */
    fun getCurrentScheme(): UiScheme {
        val id = settingsManager.currentUiSchemeId
        return settingsManager.uiSchemes.find { it.id == id } ?: BuiltInUiSchemes.getById(1)!!
    }

    // ─── NNUE 下载 ───

    companion object {
        private const val TAG = "GameViewModel"
        // 版本检查 API 地址
        const val VERSION_API_URL = "https://your-server.com:8005/api/version"
    }

    /** 显示 NNUE 下载对话框，获取下载地址 */
    fun showNnueDownloadDialog() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                showNnueDownloadDialog = true,
                nnueDownloading = false,
                nnueExtracting = false,
                nnueDownloadProgress = 0f,
                statusMessage = "正在获取下载地址..."
            )
            try {
                val nnueUrl = withContext(Dispatchers.IO) {
                    val client = okhttp3.OkHttpClient.Builder()
                        .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                        .build()

                    val request = okhttp3.Request.Builder()
                        .url(VERSION_API_URL)
                        .build()

                    val response = client.newCall(request).execute()
                    if (!response.isSuccessful) {
                        throw Exception("获取版本信息失败: HTTP ${response.code}")
                    }

                    val body = response.body?.string() ?: throw Exception("响应体为空")
                    val json = org.json.JSONObject(body)
                    json.optString("nnueDownloadUrl", "")
                }

                if (nnueUrl.isEmpty()) {
                    _uiState.value = _uiState.value.copy(
                        nnueDownloading = false,
                        statusMessage = "服务器未配置 NNUE 下载地址，请联系管理员"
                    )
                } else {
                    _uiState.value = _uiState.value.copy(
                        nnueDownloadUrl = nnueUrl,
                        statusMessage = "请在网页中点击下载"
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("GameViewModel", "获取NNUE地址失败", e)
                _uiState.value = _uiState.value.copy(
                    nnueDownloading = false,
                    statusMessage = "获取下载地址失败: ${e.message}"
                )
            }
        }
    }

    /** 关闭 NNUE 下载对话框 */
    fun dismissNnueDownloadDialog() {
        _uiState.value = _uiState.value.copy(
            showNnueDownloadDialog = false,
            nnueDownloadProgress = 0f,
            nnueDownloading = false,
            nnueExtracting = false,
            nnueDownloadedZip = "",
            statusMessage = ""
        )
    }

    /** WebView 下载完成后，记录路径 */
    fun onNnueZipDownloaded(zipPath: String) {
        _uiState.value = _uiState.value.copy(
            nnueDownloadedZip = zipPath,
            nnueDownloading = false,
            statusMessage = "下载完成，准备解压..."
        )
    }

    /** 从已下载的 ZIP/RAR 文件解压 NNUE */
    fun extractNnueFromZip() {
        val zipPath = _uiState.value.nnueDownloadedZip
        if (zipPath.isEmpty()) {
            _uiState.value = _uiState.value.copy(statusMessage = "未找到下载文件")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                nnueExtracting = true,
                nnueDownloadProgress = 0.5f,
                statusMessage = "正在解压..."
            )
            try {
                withContext(Dispatchers.IO) {
                    val archiveFile = java.io.File(zipPath)
                    val engineDir = java.io.File(appContext.filesDir, "engine")
                    if (!engineDir.exists()) engineDir.mkdirs()

                    extractNnueFromArchive(archiveFile, engineDir)
                    archiveFile.delete()
                }

                _uiState.value = _uiState.value.copy(
                    showNnueDownloadDialog = false,
                    nnueExtracting = false,
                    nnueDownloadProgress = 1f,
                    statusMessage = "引擎权重下载完成，请重新启动引擎"
                )
            } catch (e: Exception) {
                android.util.Log.e("GameViewModel", "解压失败", e)
                _uiState.value = _uiState.value.copy(
                    nnueExtracting = false,
                    statusMessage = "解压失败: ${e.message}"
                )
            }
        }
    }

    /** 使用 7-Zip 从压缩包中提取 NNUE 文件 */
    private suspend fun extractNnueFromArchive(archiveFile: java.io.File, targetDir: java.io.File) = withContext(Dispatchers.IO) {
        var randomAccessFile: RandomAccessFile? = null
        var inArchive: IInArchive? = null

        try {
            randomAccessFile = RandomAccessFile(archiveFile, "r")
            val inStream = RandomAccessFileInStream(randomAccessFile)

            inArchive = SevenZip.openInArchive(null, inStream)

            val itemCount = inArchive.numberOfItems

            // 查找 .nnue 文件
            var nnueFound = false
            for (i in 0 until itemCount) {
                val isDir = inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean ?: false
                if (isDir) continue

                val path = inArchive.getStringProperty(i, PropID.PATH) ?: continue
                val name = java.io.File(path).name

                if (name.lowercase().endsWith(".nnue")) {
                    val targetFile = java.io.File(targetDir, "iron.nnue")
                    var outStream: java.io.FileOutputStream? = null

                    try {
                        val result = inArchive.extractSlow(i, object : ISequentialOutStream {
                            override fun write(data: ByteArray): Int {
                                if (outStream == null) {
                                    targetFile.parentFile?.mkdirs()
                                    outStream = java.io.FileOutputStream(targetFile)
                                }
                                outStream!!.write(data)
                                return data.size
                            }
                        })

                        outStream?.close()
                        outStream = null

                        if (result == ExtractOperationResult.OK) {
                            nnueFound = true
                            break
                        } else {
                            android.util.Log.e("GameViewModel", "解压失败: $name, result=$result")
                            if (targetFile.exists()) targetFile.delete()
                        }
                    } catch (e: Exception) {
                        outStream?.close()
                        android.util.Log.e("GameViewModel", "解压异常: $name - ${e.message}")
                        if (targetFile.exists()) targetFile.delete()
                    } finally {
                        outStream?.close()
                    }
                }
            }

            if (!nnueFound) {
                throw Exception("压缩包中未找到 .nnue 文件")
            }

        } catch (e: Exception) {
            android.util.Log.e("GameViewModel", "打开压缩包失败: ${e.message}", e)
            throw Exception("无法打开压缩包: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { randomAccessFile?.close() } catch (_: Exception) {}
        }
    }

    override fun onCleared() {
        super.onCleared()
        settingsManager.unregisterOnSharedPreferenceChangeListener(prefsListener)
        viewModelScope.launch {
            engineManager.quit()
        }
    }

    // ─── 方案共享功能 ───

    /** 检查是否已登录 */
    fun isLoggedIn(): Boolean = settingsManager.isLoggedIn

    /** 显示方案市场 */
    fun showSchemeMarket() {
        _showSchemeMarket.value = true
        loadMarketSchemes()
    }

    /** 关闭方案市场 */
    fun closeSchemeMarket() {
        _showSchemeMarket.value = false
        _marketSchemes.value = emptyList()
        _marketError.value = null
    }

    /** 加载方案市场列表 */
    private fun loadMarketSchemes(sort: String = "rating") {
        viewModelScope.launch {
            _marketLoading.value = true
            _marketError.value = null
            val result = schemeManager.getSchemeList(page = 1, size = 50, sort = sort)
            result.onSuccess { data ->
                _marketSchemes.value = data.schemes
                _marketLoading.value = false
            }.onFailure { e ->
                _marketError.value = e.message ?: "加载失败"
                _marketLoading.value = false
            }
        }
    }

    /** 刷新方案市场（按不同排序） */
    fun refreshMarket(sort: String) {
        loadMarketSchemes(sort)
    }

    /** 加载我的方案列表 */
    fun loadMySchemes() {
        viewModelScope.launch {
            if (!settingsManager.isLoggedIn) {
                _mySchemesError.value = "请先登录"
                return@launch
            }

            _mySchemesLoading.value = true
            _mySchemesError.value = null

            val result = schemeManager.getMySchemes(
                username = settingsManager.loginUsername,
                password = settingsManager.loginPassword
            )

            result.onSuccess { schemes ->
                _mySchemes.value = schemes
                _mySchemesLoading.value = false
            }.onFailure { e ->
                _mySchemesError.value = e.message ?: "加载失败"
                _mySchemesLoading.value = false
            }
        }
    }

    /** 删除我的方案 */
    fun deleteMyScheme(schemeId: Int) {
        viewModelScope.launch {
            if (!settingsManager.isLoggedIn) {
                _mySchemesError.value = "请先登录"
                return@launch
            }

            _mySchemesLoading.value = true

            val result = schemeManager.deleteScheme(
                schemeId = schemeId,
                username = settingsManager.loginUsername,
                password = settingsManager.loginPassword
            )

            result.onSuccess {
                // 删除成功后刷新列表
                loadMySchemes()
            }.onFailure { e ->
                _mySchemesError.value = e.message ?: "删除失败"
                _mySchemesLoading.value = false
            }
        }
    }

    /** 为方案点赞 */
    fun likeScheme(schemeId: Int) {
        viewModelScope.launch {
            if (!settingsManager.isLoggedIn) {
                _likeError.value = "请先登录"
                return@launch
            }

            _likeError.value = null

            val result = schemeManager.likeScheme(
                schemeId = schemeId,
                username = settingsManager.loginUsername,
                password = settingsManager.loginPassword
            )

            result.onSuccess {
                _likeSuccess.value = schemeId
                // 点赞成功后刷新列表（更新点赞数）
                loadMarketSchemes("rating")
            }.onFailure { e ->
                _likeError.value = e.message ?: "点赞失败"
            }
        }
    }

    /** 清除点赞状态 */
    fun clearLikeState() {
        _likeSuccess.value = null
        _likeError.value = null
    }

    /** 下载并应用方案 */
    fun downloadAndApplyScheme(schemeId: Int) {
        viewModelScope.launch {
            _marketLoading.value = true
            _marketError.value = null

            val downloadResult = schemeManager.downloadScheme(schemeId)
            downloadResult.onSuccess { zipFile ->
                val result = schemeManager.applyDownloadedScheme(zipFile, settingsManager)
                if (result.scheme != null) {
                    // 检查是否已存在同名方案，如果存在则替换
                    val existingSchemes = settingsManager.userUiSchemes
                    val existingIndex = existingSchemes.indexOfFirst { it.name == result.scheme.name }
                    if (existingIndex >= 0) {
                        // 替换已存在的方案
                        settingsManager.userUiSchemes = existingSchemes.toMutableList().apply {
                            set(existingIndex, result.scheme)
                        }
                    } else {
                        // 添加新方案
                        settingsManager.userUiSchemes = existingSchemes + result.scheme
                    }
                    // 应用方案
                    applyScheme(result.scheme)
                    // 触发皮肤列表刷新（如果有自定义皮肤）
                    if (result.boardId >= 100 || result.pieceId >= 100 || result.backgroundId >= 200) {
                        _skinImportSuccess.value = SkinImportResult(
                            boardId = result.boardId,
                            pieceId = result.pieceId,
                            backgroundId = result.backgroundId
                        )
                    }
                    _marketLoading.value = false
                } else {
                    _marketError.value = "方案应用失败"
                    _marketLoading.value = false
                }
            }.onFailure { e ->
                _marketError.value = e.message ?: "下载失败"
                _marketLoading.value = false
            }
        }
    }

    /** 分享方案到服务器 */
    fun shareScheme(scheme: UiScheme, description: String) {
        viewModelScope.launch {
            _shareError.value = null
            _shareSuccess.value = null

            if (!settingsManager.isLoggedIn) {
                _shareError.value = "请先登录"
                return@launch
            }

            val username = settingsManager.loginUsername
            val password = settingsManager.loginPassword

            // 获取棋盘皮肤路径（如果有自定义棋盘）
            val boardSkinPath = if (scheme.boardThemeId >= 100) {
                settingsManager.userBoardSkins.find { it.id == scheme.boardThemeId }?.path
            } else null

            // 获取棋子皮肤路径（如果有自定义棋子）
            val pieceSkinPath = if (scheme.pieceThemeId >= 100) {
                settingsManager.userPieceSkins.find { it.id == scheme.pieceThemeId }?.path
            } else null

            // 获取背景路径（如果有自定义背景，ID >= 200）
            val backgroundPath = if (scheme.backgroundId >= 200) {
                settingsManager.userBackgrounds.find { it.id == scheme.backgroundId }?.path
            } else null

            val result = schemeManager.uploadScheme(scheme, boardSkinPath, pieceSkinPath, backgroundPath, username, password, description)
            result.onSuccess { schemeId ->
                _shareSuccess.value = "方案已分享，ID: $schemeId"
            }.onFailure { e ->
                _shareError.value = e.message ?: "分享失败"
            }
        }
    }

    /** 清除分享状态 */
    fun clearShareState() {
        _shareSuccess.value = null
        _shareError.value = null
    }
}
