package com.sojourners.xiangqi.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.sojourners.xiangqi.MainActivity
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.engine.EngineManager
import com.sojourners.xiangqi.engine.toEngineConfig
import com.sojourners.xiangqi.book.BookManager
import com.sojourners.xiangqi.book.CloudBook
import com.sojourners.xiangqi.data.local.AppDatabase
import androidx.room.Room
import java.text.SimpleDateFormat
import com.sojourners.xiangqi.engine.EngineState
import com.sojourners.xiangqi.board.FenParser
import com.sojourners.xiangqi.board.RuleChecker
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.MoveGenerator
import com.sojourners.xiangqi.model.GameNode
import com.sojourners.xiangqi.pgn.PgnMetadata
import com.sojourners.xiangqi.pgn.PgnParser
import com.sojourners.xiangqi.recognition.YoloDetector
import com.sojourners.xiangqi.ui.overlay.LinkOverlayPanel
import com.sojourners.xiangqi.ui.theme.XiangqiTheme
import com.sojourners.xiangqi.ui.bookeditor.ChessBoardScanner
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class LinkService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    // ── 数据库 ──
    private lateinit var database: AppDatabase

    // ── 引擎 ──
    private lateinit var engineManager: EngineManager

    // ── 开局库 ──
    private lateinit var bookManager: BookManager
    @Volatile private var localBooksLoaded = false

    // ── 新 Manager ──
    private lateinit var captureManager: ScreenCaptureManager
    private lateinit var recognizer: ChessRecognizer
    private lateinit var automator: ChessAutomator
    private lateinit var textRecognizer: TextRecognizer

    // ── 悬浮窗 ──
    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var debugOverlayView: ComposeView? = null
    private var debugWindowParams: WindowManager.LayoutParams? = null
    // ── 协程 ──
    private val exceptionHandler = CoroutineExceptionHandler { _, e -> Log.e(TAG, "协程异常", e) }
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob() + exceptionHandler)
    private var pipelineJob: Job? = null
    private val ocrCleanupMutex = Mutex()

    // ── 状态 ──
    private val _linkState = MutableStateFlow(LinkState())
    val linkState: StateFlow<LinkState> = _linkState.asStateFlow()

    // ── 引擎着法缓存，用于重试点击（走子失败时复用，避免重复搜索）──
    private var cachedEngineMove: Move? = null

    // 走子前盘面（标准坐标系），用于首次走子后确认着法已生效
    private var boardBeforeOurMove: Array<CharArray>? = null

    // 走子连续失败重试计数，防止死循环
    private var moveRetryCount = 0

    // ── 棋盘位置变化检测（用于判断结算界面）──
    // 基准棋盘上方两角位置（左上角和右上角），用于检测结算界面导致的棋盘位置变化
    private var baseTopLeftCorner: Pair<Float, Float>? = null  // (left, top)
    private var baseTopRightCorner: Pair<Float, Float>? = null  // (right, top)
    // 连续位置变化计数，超过阈值触发OCR
    private var consecutivePositionChangeCount = 0
    // 位置变化阈值（像素）
    private val positionChangeThreshold = 20f

    // ── explainBoardChange返回null时的二次验证机制 ──
    // 连续返回null的计数，超过阈值才判为新局
    private var consecutiveNullCount = 0
    // null阈值，连续多少次才判为新局
    private val nullThreshold = 3

    // 基准 FEN：首次扫描时的盘面（标准坐标），用于中局切入时棋谱推导。为空则用初始盘面
    private var baseFen: String? = null

    // 新局标志：区分"连线开始"和"新局开始"。新局时红方先走，连线时假定我方先走
    private var isNewGame = false

    // 新局面基准盘面（标准坐标）：检测到新局面后保存，用于观察一轮判断回合
    private var newGameBaseBoard: Array<CharArray>? = null

    companion object {
        const val CHANNEL_ID = "link_service"
        const val CHANNEL_NAME = "象棋连线"
        const val NOTIFICATION_ID = 2
        private const val TAG = "LinkService"
        private const val OCR_SCALE = 0.5f

        /** 服务是否正在运行（静态标志，用于外部检查） */
        var isRunning: Boolean = false
            private set

        /** 生成moveNames格式：棋子字符 + UCCI坐标（如"Cf1h1", "ci7h7"） */
        fun toMoveName(move: Move): String {
            val piece = move.piece  // 大写=红方，小写=黑方
            val ucci = move.toUcci()
            return "$piece$ucci"
        }

        /** 从moveNames判断回合：最后一步是谁走的 */
        fun deriveRedGoFromNames(moveNames: List<String>): Boolean {
            if (moveNames.isEmpty()) return true  // 棋谱空，默认红方回合
            val lastMove = moveNames.last()
            val lastPiece = lastMove[0]
            val wasRedMove = lastPiece.isUpperCase()  // 大写=红方走的
            // 红方走完 → 下一步黑方回合；黑方走完 → 下一步红方回合
            return !wasRedMove
        }
    }

    // ═══ 生命周期 ═══

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        try {
            engineManager = EngineManager(applicationContext)
            bookManager = BookManager(CloudBook(), true)
            // 初始化数据库
            database = Room.databaseBuilder(applicationContext, AppDatabase::class.java, AppDatabase.DATABASE_NAME).build()
            // 异步加载开局库（不阻塞onCreate）
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val settingsManager = SettingsManager(applicationContext)
                    val books = database.bookConfigDao().getAllOnce()
                    if (books.isNotEmpty()) {
                        val pathNameMap = books.associate { it.path to it.name }
                        bookManager.reloadBooks(pathNameMap)
                        // 设置当前选中的开局库
                        val selectedPath = settingsManager.selectedBookPath
                        if (selectedPath.isNotEmpty() && books.any { it.path == selectedPath }) {
                            bookManager.currentBookPath = selectedPath
                        } else {
                            bookManager.currentBookPath = books.first().path
                            settingsManager.selectedBookPath = books.first().path
                        }
                    }
                    localBooksLoaded = true
                } catch (e: Exception) {
                    Log.e(TAG, "开局库异步加载失败", e)
                }
            }
            captureManager = ScreenCaptureManager()
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
            recognizer = ChessRecognizer(applicationContext, captureManager)
            textRecognizer = TextRecognizer(applicationContext)
            automator = ChessAutomator(this, windowManager, resources.displayMetrics.density)
            createNotificationChannel()
        } catch (e: Exception) {
            Log.e(TAG, "onCreate 异常", e)
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hasMediaProjection = intent?.hasExtra("mpResultCode") == true
        return try {
            // 按Android版本分级设置前台服务类型
            // 安卓14+: 必须同时声明 mediaProjection 和 specialUse
            // 安卓10-13: 不需要声明类型（mediaProjection 类型在安卓10是可选的，部分设备不支持）
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, createNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                // 安卓10-13 及以下: 不声明类型
                startForeground(NOTIFICATION_ID, createNotification())
            }
            showOverlay()

            if (hasMediaProjection) {
                intent!!.setExtrasClassLoader(this::class.java.classLoader)
                val mpResultCode = intent.getIntExtra("mpResultCode", 0)
                val mpData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra("mpData", Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra("mpData")
                }
                if (mpData != null) {
                    captureManager.setup(mpResultCode, mpData, resources.displayMetrics, this)
                }
                // 加载引擎时间和深度设置
                loadEngineParams()
            }
            initializeEngine()
            START_NOT_STICKY
        } catch (e: Exception) {
            Log.e(TAG, "启动失败", e)
            stopSelf()
            START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        isRunning = false
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        stopPipeline()
        try { serviceScope.launch { engineManager.stopSearch(); engineManager.quit() } } catch (_: Exception) {}
        captureManager.release()
        textRecognizer.release()
        automator.hideTapMarkers()
        automator.hideAllPieceMarkers()
        removeOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }

    // ═══ 引擎管理 ═══

    private fun getEngineOptions(): Map<String, String> {
        val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
        return mapOf("Hash" to prefs.getInt("hash_size", 16).toString(),
                     "Threads" to prefs.getInt("threads", 1).toString())
    }

    private fun initializeEngine() {
        serviceScope.launch(Dispatchers.IO) {
            try {
                // 初始化OCR引擎
                val ocrSuccess = textRecognizer.initialize()

            // 根据设置切换引擎模式（本地/直连/中转）
            val settingsManager = SettingsManager(applicationContext)
            val mode = settingsManager.engineMode
            when (mode) {
                "cloud" -> {
                    val url = settingsManager.cloudEngineUrl
                    val token = settingsManager.cloudEngineToken
                    if (url.isNotEmpty() && token.isNotEmpty()) {
                        engineManager.switchToCloud(url, token)
                    } else {
                        Log.e(TAG, "直连模式未配置地址或密码，回退本地引擎")
                        engineManager.switchToLocal()
                    }
                }
                "relay" -> {
                    val userId = settingsManager.relayUserId
                    val password = settingsManager.relayPassword
                    if (userId.isNotEmpty() && password.isNotEmpty()) {
                        val relayWsUrl = settingsManager.relayUrl.trimEnd('/') + "/client?userId=$userId&password=$password"
                        engineManager.switchToCloud(relayWsUrl, password)
                    } else {
                        Log.e(TAG, "中转模式未配置用户ID或密码，回退本地引擎")
                        engineManager.switchToLocal()
                    }
                }
                else -> {
                    // 恢复用户选择的外置引擎。不能再调用已废弃的 switchEngineByKey，
                    // 否则连线服务会停留在 NoOpEngineStrategy，自动走子搜索一直超时。
                    val savedEngineKey = settingsManager.selectedEngine
                    if (savedEngineKey.isNotEmpty()) {
                        val db = Room.databaseBuilder(applicationContext, AppDatabase::class.java, AppDatabase.DATABASE_NAME).build()
                        val entity = db.engineDao().getByKey(savedEngineKey)
                        if (entity != null) {
                            engineManager.switchEngineWithConfig(entity.toEngineConfig())
                            // 更新 UI 状态显示当前引擎
                            withContext(Dispatchers.Main) {
                                _linkState.update { it.copy(selectedEngineKey = savedEngineKey) }
                            }
                        } else {
                            Log.e(TAG, "未找到已选择引擎: $savedEngineKey")
                            engineManager.switchToLocal()
                        }
                    } else {
                        engineManager.switchToLocal()
                    }
                }
            }
            if (engineManager.initialize(getEngineOptions()).isSuccess) {
                _linkState.value = _linkState.value.copy(isConnected = true)
            }
        } catch (e: Exception) {
            Log.e(TAG, "引擎初始化失败", e)
            engineManager.switchToLocal()
            if (engineManager.initialize(getEngineOptions()).isSuccess) {
                _linkState.value = _linkState.value.copy(isConnected = true)
            }
        }
        }
        serviceScope.launch {
            val pvMap = mutableMapOf<Int, Move>()
            engineManager.thinkData.collect { thinkData ->
                if (thinkData != null) {
                    val s = _linkState.value
                    if (s.gameStatus != GameStatus.THINKING && s.gameStatus != GameStatus.SCANNING_AND_DEBOUNCING && s.gameStatus != GameStatus.SHOWING_HINT) return@collect
                    val moves = thinkData.pvMoves
                    val first = if (moves.isNotEmpty()) Move.fromUcci(moves[0]) else null
                    if (first != null) pvMap[thinkData.multipv] = first
                    val sorted = pvMap.entries.sortedBy { it.key }.map { it.value }
                    val idx = if (sorted.isNotEmpty()) s.currentPvIndex.coerceIn(0, sorted.size - 1) else 0
                    val pvStr = thinkData.pvChineseMoves(s.boardState).take(4).joinToString("，")
                    val boardFen = FenParser.boardToFen(s.boardState)
                    val hintMove = sorted.getOrNull(idx) ?: sorted.firstOrNull()
                    _linkState.value = s.copy(
                        thinkData = thinkData, pvMoves = sorted,
                        hintMove = hintMove,
                        pvText = if (pvStr.isNotEmpty()) pvStr else s.pvText  // currmove空pv不覆盖旧提示
                    )
                    if (hintMove != null && s.showHintMarkers) showHintTapMarkers(hintMove)
                }
            }
        }
        serviceScope.launch {
            engineManager.state.collect { es ->
                if (es == EngineState.READY && !_linkState.value.isConnected) {
                    _linkState.value = _linkState.value.copy(isConnected = true)
                }
            }
        }
    }

    // ═══ 棋谱辅助方法 ═══

    /** 从棋谱推导标准坐标系下的 BoardState。棋谱为空时：
     * - 新局：红方先走（象棋规则）
     * - 连线：假定我方先走（猜错也无妨——对方走一步后自动修正）
     */
    private fun deriveBoardState(moveHistory: List<String>, playerIsRed: Boolean): BoardState {
        // 从基准FEN开始，按棋谱走子推导
        var state = if (baseFen != null && (baseFen!!.contains(" w") || baseFen!!.contains(" b"))) {
            FenParser.parseFen(baseFen!!)
        } else if (_linkState.value.lastStableFen.isNotEmpty()) {
            FenParser.parseFen(_linkState.value.lastStableFen)
        } else {
            // 没有基准FEN，从初始盘面开始
            // 棋谱空时假定我方先走：我方是红方→redGo=true，我方是黑方→redGo=false
            val initialRedGo = playerIsRed
            BoardState.initial().copy(redGo = initialRedGo)
        }
        for (ucci in moveHistory) {
            val move = Move.fromUcci(ucci) ?: break
            state = state.makeMove(move)
        }
        return state
    }

    /** 从棋谱推导当前该谁走。
     * 棋谱为空时：
     * - 新局：红方先走（象棋规则）
     * - 连线：假定我方先走（猜错也无妨——对方走一步后自动修正）
     */
    private fun deriveRedGo(moveHistory: List<String>, moveNames: List<String>, playerIsRed: Boolean, currentFen: String?): Boolean {
        // 回合判断：优先用moveNames（棋谱镜像）
        if (moveNames.isNotEmpty()) {
            val redGo = deriveRedGoFromNames(moveNames)
            return redGo
        }
        // 棋谱空时：连线首次启动，假定我方先走（猜错也无妨——对方走一步后自动修正）
        if (moveHistory.isEmpty()) {
            return playerIsRed
        }
        // 棋谱有记录但moveNames空时，用FEN的回合信息
        if (currentFen != null) {
            val fenTurn = if (currentFen.contains(" w")) true else if (currentFen.contains(" b")) false else null
            if (fenTurn != null) {
                return fenTurn
            }
        }
        // 都没有时，假定我方先走
        return playerIsRed
    }

    /** 用正确的 redGo 修正 FEN。 */
    private fun correctFen(result: RecognizedResult, redGo: Boolean): String {
        val board = result.boardState.board
        val row0 = board[0].joinToString("")
        val row9 = board[9].joinToString("")
        val fen = FenParser.boardToFen(BoardState(board, redGo))
        return fen
    }

    /**
     * 尝试用合法着法解释从预期盘面到观察盘面的变化。
     * 返回 null = 无法解释（噪声），空列表 = 无变化，1个着法 = 走了一步，2个着法 = 双方各一步。
     * 所有输入/输出均为标准坐标系。
     */
    private fun explainBoardChange(
        expectedState: BoardState,
        observedStandard: Array<CharArray>
    ): List<Move>? {
        if (ChessRecognizer.boardsEqual(expectedState.board, observedStandard)) return emptyList()

        // 1步：遍历所有合法着法，找匹配的
        val legalMoves = MoveGenerator.generateLegalMoves(expectedState.board, expectedState.redGo)
        for (move in legalMoves) {
            val after = ChessRecognizer.applyMoveToBoard(expectedState.board, move)
            if (ChessRecognizer.boardsEqual(after, observedStandard)) return listOf(move)
        }

        // 2步：遍历所有两步组合
        for (move1 in legalMoves) {
            val after1 = ChessRecognizer.applyMoveToBoard(expectedState.board, move1)
            val state1 = expectedState.makeMove(move1)
            val legalMoves2 = MoveGenerator.generateLegalMoves(state1.board, state1.redGo)
            for (move2 in legalMoves2) {
                val after2 = ChessRecognizer.applyMoveToBoard(after1, move2)
                if (ChessRecognizer.boardsEqual(after2, observedStandard)) return listOf(move1, move2)
            }
        }
        return null
    }

    /** 更新棋盘状态到 UI */
    private suspend fun updateBoardState(result: RecognizedResult, newState: BoardState, newHistory: List<String>, newNames: List<String>, newFenHistory: List<String>? = null) {
        withContext(Dispatchers.Main) {
            _linkState.value = _linkState.value.copy(
                boardState = BoardState(newState.board, newState.redGo),
                moveHistory = newHistory,
                fenHistory = newFenHistory ?: _linkState.value.fenHistory,
                moveNames = newNames,
                lastStableFen = newState.toFen(),
                recognitionConfidence = result.confidence,
                captureSuccesses = _linkState.value.captureSuccesses + 1
            )
        }
        // 棋谱有记录，清除新局标志
        isNewGame = false
    }

    // ═══ 引擎参数设置 ═══

    /** 选择引擎思考时间（秒），范围0.1-60，立即生效 */
    fun selectEngineTime(seconds: Double) {
        val clampedSeconds = seconds.coerceIn(0.1, 60.0)
        val millis = (clampedSeconds * 1000).toInt()
        serviceScope.launch(Dispatchers.IO) {
            try {
                val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
                prefs.edit()
                    .putInt("fixed_time", millis)
                    .putBoolean("use_random_time", false)  // 切换固定时间时关闭随机模式
                    .apply()
                withContext(Dispatchers.Main) {
                    _linkState.update { it.copy(engineTime = clampedSeconds, useRandomTime = false) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "设置引擎时间失败", e)
            }
        }
    }

    /** 选择引擎搜索深度，范围15-40，立即生效 */
    fun selectEngineDepth(depth: Int) {
        val clampedDepth = depth.coerceIn(1, 50)
        serviceScope.launch(Dispatchers.IO) {
            try {
                val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
                prefs.edit().putInt("fixed_depth", clampedDepth).apply()
                withContext(Dispatchers.Main) {
                    _linkState.update { it.copy(engineDepth = clampedDepth) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "设置引擎深度失败", e)
            }
        }
    }

    /** 切换引擎（按key），立即重启引擎 */
    fun selectEngine(key: String) {
        if (_linkState.value.selectedEngineKey == key) return  // 避免重复切换
        serviceScope.launch(Dispatchers.IO) {
            try {
                val isRunning = _linkState.value.isRunning

                // ★问题2修复：切换引擎时清理走子缓存
                cachedEngineMove = null
                boardBeforeOurMove = null
                moveRetryCount = 0

                // 1. 停止当前搜索，等待引擎响应stop
                engineManager.stopSearch()
                delay(100)  // ★问题5修复：等待引擎响应stop命令

                // 2. 切换引擎配置
                if (key == "cloud") {
                    // 云引擎切换
                    val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
                    val url = prefs.getString("cloud_engine_url", "") ?: ""
                    val token = prefs.getString("cloud_engine_token", "") ?: ""
                    if (url.isEmpty() || token.isEmpty()) {
                        withContext(Dispatchers.Main) {
                            _linkState.update { it.copy(errorMsg = "云引擎不可用，请返回主界面设置") }
                        }
                        return@launch
                    }
                    engineManager.switchToCloud(url, token)
                    // 持久化引擎模式为云引擎
                    prefs.edit().putString("engine_mode", "cloud").apply()
                } else {
                    // 本地外置引擎切换
                    val db = Room.databaseBuilder(applicationContext, AppDatabase::class.java, AppDatabase.DATABASE_NAME).build()
                    val entity = db.engineDao().getByKey(key)
                    if (entity == null) {
                        withContext(Dispatchers.Main) {
                            _linkState.update { it.copy(errorMsg = "未找到引擎: $key") }
                        }
                        return@launch
                    }
                    engineManager.switchEngineWithConfig(entity.toEngineConfig())
                    val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
                    prefs.edit().putString("engine_mode", "local").apply()
                    val settingsManager = SettingsManager(applicationContext)
                    settingsManager.selectedEngine = key
                }

                // 3. 重新初始化引擎
                engineManager.initialize(getEngineOptions())

                // 4. 更新UI状态
                withContext(Dispatchers.Main) {
                    _linkState.update { it.copy(selectedEngineKey = key, errorMsg = null) }
                }

                // ★问题2修复：如果连线正在运行且是HINT_MODE，重启分析
                if (isRunning && _linkState.value.mode == LinkMode.HINT_MODE) {
                    delay(100)
                    val s = _linkState.value
                    val fen = if (s.moveHistory.isNotEmpty()) {
                        baseFen ?: s.lastStableFen
                    } else {
                        s.lastStableFen
                    }
                    engineManager.setMultiPV(s.multiPvCount)
                    engineManager.updateOptions(getEngineOptions())
                    engineManager.startAnalysis(fen, s.moveHistory)
                }

            } catch (e: Exception) {
                Log.e(TAG, "切换引擎失败", e)
                withContext(Dispatchers.Main) {
                    _linkState.update { it.copy(errorMsg = "切换引擎失败: ${e.message}") }
                }
            }
        }
    }

    /** 切换随机时间模式（1-5秒随机） */
    fun toggleRandomTime() {
        val newRandomMode = !_linkState.value.useRandomTime
        serviceScope.launch(Dispatchers.IO) {
            try {
                val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
                prefs.edit().putBoolean("use_random_time", newRandomMode).apply()
                withContext(Dispatchers.Main) {
                    _linkState.update { it.copy(useRandomTime = newRandomMode) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "设置随机时间模式失败", e)
            }
        }
    }

    /** 切换开局库（off/cloud/本地库名称） */
    fun selectBook(type: String) {
        if (_linkState.value.bookType == type) return
        serviceScope.launch(Dispatchers.IO) {
            try {
                // 更新 BookManager 状态
                when (type) {
                    "off" -> {
                        bookManager.enableLocalBook = false
                        bookManager.enableCloudBook = false
                    }
                    "cloud" -> {
                        bookManager.enableLocalBook = false
                        bookManager.enableCloudBook = true
                    }
                    else -> {
                        // 本地库：启用本地库，关闭云库
                        bookManager.enableLocalBook = true
                        bookManager.enableCloudBook = false
                        // 从数据库重新加载开局库列表
                        val db = Room.databaseBuilder(applicationContext, AppDatabase::class.java, AppDatabase.DATABASE_NAME).build()
                        val books = db.bookConfigDao().getAllOnce()
                        if (books.isNotEmpty()) {
                            // 重新加载所有开局库
                            val pathNameMap = books.associate { it.path to it.name }
                            bookManager.reloadBooks(pathNameMap)
                            // 根据名称找到路径并切换
                            val book = books.find { it.name == type }
                            if (book != null) {
                                bookManager.currentBookPath = book.path
                            }
                            // 更新 LinkState 的 bookNames
                            val bookNames = books.map { it.name }
                            withContext(Dispatchers.Main) {
                                _linkState.update { it.copy(bookNames = bookNames) }
                            }
                        }
                    }
                }

                // 持久化设置
                val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
                prefs.edit().putString("link_book_type", type).apply()

                // 更新UI状态
                withContext(Dispatchers.Main) {
                    _linkState.update { it.copy(bookType = type) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "切换开局库失败", e)
            }
        }
    }

    /** 加载已保存的引擎时间和深度设置到状态，如果是0则取最小值 */
    private fun loadEngineParams() {
        serviceScope.launch(Dispatchers.IO) {
            try {
                val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
                val savedTime = prefs.getInt("fixed_time", 0)
                val savedDepth = prefs.getInt("fixed_depth", 0)
                val useRandomTime = prefs.getBoolean("use_random_time", false)
                // fixed_time 存储的是毫秒，转换为秒显示；如果是0则取最小值0.1
                val timeSeconds = if (savedTime == 0) 0.1 else (savedTime / 1000.0).coerceIn(0.1, 60.0)
                // depth 如果是0则取默认值15，范围1-50
                val depth = if (savedDepth == 0) 15 else savedDepth.coerceIn(1, 50)
                // 开局库设置
                val bookType = prefs.getString("link_book_type", "off") ?: "off"
                // 从数据库获取开局库列表和引擎列表
                val db = androidx.room.Room.databaseBuilder(applicationContext, AppDatabase::class.java, AppDatabase.DATABASE_NAME).build()
                val books = db.bookConfigDao().getAllOnce()
                val bookNames = books.map { it.name }
                val engines = db.engineDao().getAllOnce()
                val engineNames = engines.map { it.name }
                val engineKeys = engines.map { it.key }
                // 同步开局库到 BookManager
                if (books.isNotEmpty()) {
                    val pathNameMap = books.associate { it.path to it.name }
                    bookManager.reloadBooks(pathNameMap)
                    localBooksLoaded = true
                }
                // 云引擎配置检查
                val hasCloudEngine = prefs.getString("cloud_engine_url", "")?.isNotEmpty() == true && prefs.getString("cloud_engine_token", "")?.isNotEmpty() == true
                // 走子延时（0/2/4秒）
                val moveDelaySeconds = prefs.getInt("move_delay_seconds", 0)
                withContext(Dispatchers.Main) {
                    _linkState.update { it.copy(engineTime = timeSeconds, engineDepth = depth, useRandomTime = useRandomTime, bookType = bookType, bookNames = bookNames, engineNames = engineNames, engineKeys = engineKeys, hasCloudEngine = hasCloudEngine, moveDelaySeconds = moveDelaySeconds) }
                }
                // 应用开局库设置到 BookManager
                when (bookType) {
                    "off" -> { bookManager.enableLocalBook = false; bookManager.enableCloudBook = false }
                    "cloud" -> { bookManager.enableLocalBook = false; bookManager.enableCloudBook = true }
                    else -> { bookManager.enableLocalBook = true; bookManager.enableCloudBook = false }
                }
            } catch (e: Exception) {
                Log.e(TAG, "加载引擎参数失败", e)
            }
        }
    }

    // ═══ 统一管道 ═══

    private fun startPipeline() {
        stopPipeline()
        automator.hideTapMarkers()

        // 先检查截图是否已初始化
        if (!captureManager.isReady) {
            Log.e(TAG, "★截图未初始化：isReady=false，无法启动管道")
            _linkState.value = _linkState.value.copy(
                isRunning = false,
                gameStatus = GameStatus.IDLE,
                errorMsg = "截图未初始化，请重新连线授权"
            )
            return
        }

        val current = _linkState.value
        _linkState.value = current.copy(
            isRunning = true,
            gameStatus = if (current.mode == LinkMode.HINT_MODE) GameStatus.SHOWING_HINT else GameStatus.SCANNING_AND_DEBOUNCING,
            captureStatus = "识别中...",
            moveHistory = emptyList(), fenHistory = emptyList(), lastStableFen = "",
            thinkData = null, hintMove = null, pvText = "", pvMoves = emptyList(), currentPvIndex = 0,
            recognitionConfidence = 0f, captureAttempts = 0, captureSuccesses = 0,
            boardRect = null
        )
        cachedEngineMove = null
        boardBeforeOurMove = null
        baseFen = null
        moveRetryCount = 0
        newGameBaseBoard = null

        // 启动帧回调驱动模式
        captureManager.setCaptureRunning(true)
        val callbackStarted = captureManager.startFrameCallback(serviceScope)
        if (callbackStarted) {
        } else {
            Log.e(TAG, "★帧回调启动失败！captureHandler/imageReader/virtualDisplay 可能为 null")
        }

        pipelineJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive && _linkState.value.isRunning) {
                try {
                    when (_linkState.value.gameStatus) {
                        GameStatus.SCANNING_AND_DEBOUNCING -> stepScanAndDebounce()
                        GameStatus.SHOWING_HINT -> stepShowingHint()
                        GameStatus.THINKING -> delay(50)
                        GameStatus.IDLE -> delay(500)
                        else -> delay(500)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "管道异常", e)
                    if (captureManager.isCaptureBroken) {
                        Log.w(TAG, "管道异常+截图断线，尝试重连...")
                        if (captureManager.tryReconnect()) {
                            Log.i(TAG, "重连成功，继续管道")
                            _linkState.update { it.copy(gameStatus = GameStatus.SCANNING_AND_DEBOUNCING, errorMsg = null) }
                        } else {
                            Log.e(TAG, "重连失败，停止管道")
                            val msg = if (captureManager.isProjectionStoppedBySystem) {
                                "截图授权已失效，请重新连线授权"
                            } else {
                                "截图服务断开，请重新连线"
                            }
                            _linkState.update { it.copy(gameStatus = GameStatus.IDLE, errorMsg = msg) }
                            break
                        }
                    } else {
                        delay(800)
                    }
                }
            }
        }
    }

    /** 检测棋盘角位置变化，用于判断结算界面
     * 轮到对方时检测，连续三次变化超过阈值则触发OCR */
    private fun checkBoardPositionChange(result: RecognizedResult) {
        val currentBoardRect = result.boardRect
        if (currentBoardRect == null) {
            return
        }
        if (baseTopLeftCorner == null || baseTopRightCorner == null) {
            return
        }

        // 当前棋盘上方两角
        val currentTopLeft = Pair(currentBoardRect.left, currentBoardRect.top)
        val currentTopRight = Pair(currentBoardRect.right, currentBoardRect.top)

        // 计算X和Y方向的偏移（取最大值）
        val dxLeft = kotlin.math.abs(currentTopLeft.first - baseTopLeftCorner!!.first)
        val dyLeft = kotlin.math.abs(currentTopLeft.second - baseTopLeftCorner!!.second)
        val dxRight = kotlin.math.abs(currentTopRight.first - baseTopRightCorner!!.first)
        val dyRight = kotlin.math.abs(currentTopRight.second - baseTopRightCorner!!.second)

        val maxDx = kotlin.math.max(dxLeft, dxRight)
        val maxDy = kotlin.math.max(dyLeft, dyRight)


        if (maxDx > positionChangeThreshold || maxDy > positionChangeThreshold) {
            consecutivePositionChangeCount++
            Log.w(TAG, "棋盘角位置变化超过阈值: count=$consecutivePositionChangeCount/3")
            if (consecutivePositionChangeCount >= 3) {
                Log.w(TAG, "连续三次角位置变化，判定为结算界面，触发OCR")
                consecutivePositionChangeCount = 0
                serviceScope.launch(Dispatchers.IO) {
                    tryCloseAd()
                }
            }
        } else {
            // 位置正常，重置计数器
            consecutivePositionChangeCount = 0
        }
    }

    private fun stopPipeline() {
        pipelineJob?.cancel(); pipelineJob = null
        captureManager.setCaptureRunning(false)
        captureManager.stopFrameCallback()
        serviceScope.launch(Dispatchers.IO) { engineManager.stopSearch() }
        // 清空棋盘坐标，防止停止后移动悬浮窗导致坐标偏移
        captureManager.boardScreenRect = null
        captureManager.captureRect = null
    }

    /** 处理弹窗/广告界面：只用OCR识别并点击"一局"、"开始"、"确定"按钮
     * 只有自动走子模式（isAutoPlay=true）才执行 */
    private suspend fun tryCloseAd() {
        // 只有自动模式才处理弹窗
        if (!_linkState.value.isAutoPlay) {
            ChessRecognizer.resetNoBoardCount()
            return
        }

        if (!AutoClickService.isReady()) {
            Log.w(TAG, "无障碍服务不可用，无法自动处理弹窗")
            return
        }

        // 先重置计数器，确保后续扫描能执行（否则consecutiveNoBoardCount>=5会直接返回AdScreen导致死循环）
        ChessRecognizer.resetNoBoardCount()


        // 循环处理弹窗，直到检测到初始棋盘或超时（最多10次尝试）
        var attempts = 0
        val maxAttempts = 10
        while (attempts < maxAttempts) {
            if (!ocrCleanupMutex.isLocked) {
                // 继续执行下面的 OCR 逻辑
            } else {
                delay(800)
                attempts++
                continue
            }
            attempts++

            // OCR识别并点击按钮
            val buttonClicked = tryClickOcrButton()
            if (buttonClicked) {
                delay(1500)
            } else {
                delay(800)
            }

            // 尝试YOLO扫描，看是否检测到棋盘
            val outcome = recognizer.recognizeFast()
            if (outcome is RecognizeOutcome.Success) {
                val result = outcome.result
                val pieceCount = ChessRecognizer.countPieces(result.board)
                // 检测到棋盘，退出OCR循环，恢复正常扫描
                ChessRecognizer.resetNoBoardCount()
                return
            }
        }

        Log.w(TAG, "弹窗处理尝试${maxAttempts}次后仍未检测到初始棋盘")
        ChessRecognizer.resetNoBoardCount()
    }

    /** 重置游戏状态，准备新局 */
    private fun resetGameStateForNewGame() {
        _linkState.update { it.copy(
            moveHistory = emptyList(),
            fenHistory = emptyList(),
            moveNames = emptyList(),
            lastStableFen = "",
            thinkData = null,
            hintMove = null,
            pvText = "",
            pvMoves = emptyList(),
            currentPvIndex = 0,
            gameStatus = GameStatus.SCANNING_AND_DEBOUNCING,
            captureStatus = "新局识别中..."
        )}
        cachedEngineMove = null
        boardBeforeOurMove = null
        baseFen = null
        moveRetryCount = 0
        isNewGame = true  // 标记为新局，首次扫描时红方先走
    }

    /** 尝试点击常见的弹窗关闭位置 */
    private suspend fun tryClickClosePositions() {
        val screenWidth = 1080f
        val screenHeight = 2400f

        // 悬浮窗在右上角，需要避开（距右边16px，距顶部200px）
        val closePositions = listOf(
            Pair(screenWidth - 30f, 30f),   // 右上角最边缘
            Pair(screenWidth - 20f, 20f),
            Pair(50f, 50f),                 // 左上角
            Pair(screenWidth - 80f, screenHeight - 80f)  // 右下角
        )

        for ((x, y) in closePositions) {
            AutoClickService.tap(x, y)
            delay(200)
        }
    }

    /** OCR识别并点击按钮（使用用户配置的关键词方案） */
    private suspend fun tryClickOcrButton(): Boolean {
        if (!textRecognizer.isInitialized()) {
            Log.w(TAG, "OCR未初始化")
            return false
        }

        // 检查自动续盘开关
        val settingsManager = SettingsManager(applicationContext)
        if (!settingsManager.autoContinue) {
            return false
        }

        if (!ocrCleanupMutex.tryLock()) {
            return false
        }

        val bitmap = captureManager.captureBitmap()
        if (bitmap == null) {
            Log.w(TAG, "OCR截图失败")
            ocrCleanupMutex.unlock()
            return false
        }

        val ocrBitmap = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * OCR_SCALE).toInt().coerceAtLeast(1),
            (bitmap.height * OCR_SCALE).toInt().coerceAtLeast(1),
            true
        )

        // 获取当前连线方案的关键词组
        val scheme = settingsManager.currentLinkScheme
        val groups = scheme.getSortedGroups()

        return try {
            val textResults = textRecognizer.recognize(ocrBitmap)
            if (textResults == null || textResults.isEmpty()) {
                return false
            }


            // 按优先级顺序检测关键词组
            for (group in groups) {
                val found = textRecognizer.findText(textResults, group.keywords)
                if (found != null) {
                    val keywordsStr = group.keywords.joinToString("/")
                    clickOcrButton(found, keywordsStr, OCR_SCALE)
                    return true
                }
            }

            return false
        } catch (e: Exception) {
            Log.e(TAG, "OCR识别异常", e)
            return false
        } finally {
            if (ocrBitmap !== bitmap) ocrBitmap.recycle()
            bitmap.recycle()
            ocrCleanupMutex.unlock()
        }
    }

    /** 点击OCR识别到的按钮 */
    private fun clickOcrButton(result: TextResult, buttonName: String, ocrScale: Float) {
        val scaleX = captureManager.captureScale * ocrScale
        val scaleY = captureManager.captureScaleY * ocrScale
        val physicalX = result.centerX / scaleX
        val physicalY = result.centerY / scaleY
        AutoClickService.tap(physicalX, physicalY)
    }

    /** 尝试识别并点击"再来一局"按钮（已废弃，改用tryClickOcrButton） */
    private suspend fun tryDetectPlayAgainButton() {
        // 已合并到tryClickOcrButton
    }

    // ── 管道步骤 ──

    /** 统一入口：YOLO 扫描 → 与棋谱预期对比 → 判定 0/1/2 步变化 → 对应处理 */
    private suspend fun stepScanAndDebounce() {
        val state = _linkState.value

        // 1. YOLO 多帧投票扫描（区分断线和暂时失败）
        val outcome = recognizer.recognizeStable()
        when (outcome) {
            is RecognizeOutcome.CaptureBroken -> {
                Log.e(TAG, "截图断线，尝试重连...")
                if (captureManager.tryReconnect()) {
                    Log.i(TAG, "重连成功，继续扫描")
                    _linkState.update { it.copy(errorMsg = null) }
                } else {
                    Log.e(TAG, "重连失败，暂停管道")
                    val msg = if (captureManager.isProjectionStoppedBySystem) {
                        "截图授权已失效，请重新连线授权"
                    } else {
                        "截图断开，请重新连线"
                    }
                    _linkState.update { it.copy(gameStatus = GameStatus.IDLE, errorMsg = msg) }
                }
                return
            }
            is RecognizeOutcome.RetryLater -> return  // 暂时失败，下次再试
            is RecognizeOutcome.AdScreen -> {
                // 广告界面：尝试点击右上角关闭广告
                Log.w(TAG, "检测到广告界面，尝试关闭... histSize=${state.moveHistory.size} hist=${state.moveHistory.takeLast(3).joinToString(",")} moveNames=${state.moveNames.takeLast(3).joinToString(",")} lastFen=${state.lastStableFen.take(15)}")
                tryCloseAd()
                return
            }
            is RecognizeOutcome.Success -> {}  // 继续处理
        }
        val result = (outcome as RecognizeOutcome.Success).result

        // 保存棋子检测结果和网格映射到状态
        _linkState.update { it.copy(pieceDetections = result.pieceDetections, boardRect = result.boardRect, boardRectTop = result.boardRectTop) }

        // 2. 棋谱推导预期盘面（标准坐标系），YOLO 结果也转标准坐标系
        // 注意：首次扫描时 state.playerIsRed 可能还是默认值，优先用 YOLO 检测结果
        val effectivePlayerIsRed = if (state.moveHistory.isEmpty()) result.playerIsRed else state.playerIsRed
        val expectedState = deriveBoardState(state.moveHistory, effectivePlayerIsRed)
        val observedStandard = ChessRecognizer.flipIfBlack(result.board, effectivePlayerIsRed)

        // 棋谱为空 → 首次扫描 或 首次走子后验证 或 新局面观察
        if (state.moveHistory.isEmpty()) {
            val actualPlayerIsRed = result.playerIsRed
            val redGo = deriveRedGo(emptyList(), emptyList(), actualPlayerIsRed, result.fen)

            // ★棋谱为空但 cachedEngineMove 存在 → 首次走子后验证
            if (cachedEngineMove != null) {
                val explanation = explainBoardChange(expectedState, observedStandard)

                when {
                    explanation == null -> {
                        // 盘面无法解释，增加重试计数
                        moveRetryCount++
                        withContext(Dispatchers.Main) {
                            _linkState.update { it.copy(boardState = result.boardState) }
                        }
                        if (moveRetryCount >= 3) {
                            // 超过3次，可能是游戏结束，尝试点击下一局
                            Log.w(TAG, "首次走子验证连续失败3次，可能是游戏结束，尝试点击下一局")
                            cachedEngineMove = null
                            moveRetryCount = 0

                            // 尝试OCR点击下一局按钮
                            tryCloseAd()
                        }
                        return
                    }
                    explanation.isEmpty() -> {
                        // 盘面未变化 → 走子失败，增加重试计数
                        moveRetryCount++
                        withContext(Dispatchers.Main) {
                            _linkState.update { it.copy(boardState = result.boardState) }
                        }
                        if (moveRetryCount >= 3) {
                            // 超过3次，可能是游戏结束，尝试点击下一局
                            Log.w(TAG, "首次走子验证连续失败3次（走子未生效），可能是游戏结束，尝试点击下一局")
                            cachedEngineMove = null
                            moveRetryCount = 0

                            // 尝试OCR点击下一局按钮
                            tryCloseAd()
                            return
                        }
                        return
                    }
                    explanation.size == 1 -> {
                        val move = explanation[0]
                        if (move.toUcci() == cachedEngineMove!!.toUcci()) {
                            // 走子成功，更新棋谱
                            val newHistory = listOf(move.toUcci())
                            val newNames = listOf(toMoveName(move))
                            val newState = expectedState.makeMove(move)
                            updateBoardState(result, newState, newHistory, newNames)
                            cachedEngineMove = null
                            moveRetryCount = 0
                            // 轮到对方，等待对方走子
                            return
                        } else {
                            // 一步但不匹配，可能是对方走了，继续扫描
                            // 但先更新观察到的盘面到UI（小棋盘刷新）
                            withContext(Dispatchers.Main) {
                                _linkState.update { it.copy(boardState = result.boardState) }
                            }
                            return
                        }
                    }
                    explanation.size == 2 -> {
                        // 两步：放宽匹配条件，根据行棋方判断谁走了哪步
                        // explainBoardChange返回的两步顺序：[第一步方] → [第二步方]
                        // 第一步方 = expectedState.redGo 方
                        val move0 = explanation[0]
                        val move1 = explanation[1]
                        val firstMoveByMe = expectedState.redGo == state.playerIsRed

                        if (firstMoveByMe) {
                            // 第一步是我方着法，直接接受
                            val ourMove = move0
                            val oppMove = move1
                            val newHistory = listOf(ourMove.toUcci(), oppMove.toUcci())
                            val newNames = listOf(toMoveName(ourMove), toMoveName(oppMove))
                            val step1 = expectedState.makeMove(ourMove)
                            val step2 = step1.makeMove(oppMove)
                            updateBoardState(result, step2, newHistory, newNames)
                            cachedEngineMove = null
                            moveRetryCount = 0
                            // 轮到我方，继续走子
                            if (step2.redGo == state.playerIsRed && state.mode == LinkMode.AUTO_MODE) {
                                doEngineMove(result, step2)
                            }
                            return
                        } else {
                            // 第一步是对方着法（异常：我方走子失败？对方抢走？）
                            // 继续扫描，等待我方走子被识别
                            return
                        }
                    }
                    else -> {
                        // 超过2步，异常，继续扫描
                        return
                    }
                }
            }

            // ★新局面观察：有基准盘面，对比判断回合
            if (newGameBaseBoard != null) {
                val baseExplanation = explainBoardChange(
                    BoardState(newGameBaseBoard!!, true),
                    observedStandard
                )

                when {
                    baseExplanation == null -> {
                        // 盘面又变了？可能是再次新局面，重新保存基准
                        Log.w(TAG, "观察期间盘面又变化，重新保存基准")
                        newGameBaseBoard = observedStandard
                        return
                    }
                    baseExplanation.isEmpty() -> {
                        // 盘面未变 → 我方回合 → 走子
                        newGameBaseBoard = null  // 清空基准
                        val initState = BoardState(observedStandard, actualPlayerIsRed)
                        when (state.mode) {
                            LinkMode.AUTO_MODE -> doEngineMove(result, initState)
                            LinkMode.HINT_MODE -> doHint(result, initState)
                        }
                    }
                    baseExplanation.size == 1 -> {
                        // 对方走了 → 更新棋谱 → 我方回合 → 走子
                        val oppMove = baseExplanation[0]
                        newGameBaseBoard = null  // 清空基准
                        val newHistory = listOf(oppMove.toUcci())
                        val newNames = listOf(toMoveName(oppMove))
                        val newState = BoardState(observedStandard, !actualPlayerIsRed)  // 对方走后，轮到我方
                        updateBoardState(result, newState, newHistory, newNames)
                        when (state.mode) {
                            LinkMode.AUTO_MODE -> doEngineMove(result, newState)
                            LinkMode.HINT_MODE -> doHint(result, newState)
                        }
                    }
                    else -> {
                        // 2步以上？异常，重新保存基准
                        Log.w(TAG, "新局面观察: 变化超过1步，重新保存基准")
                        newGameBaseBoard = observedStandard
                        return
                    }
                }
                return
            }

            // ★首次扫描检查：对方是否已经走了？（续盘后我方执黑场景）
            // 但首先要检查：盘面是否是初始局面？
            val initialExplanation = explainBoardChange(expectedState, observedStandard)
            if (initialExplanation == null) {
                // 盘面无法从初始局面解释 → 当前是残局/续盘，直接以YOLO盘面为基准
                val corrected = result.copy(
                    fen = correctFen(result, result.boardState.redGo),
                    boardState = result.boardState.copy(redGo = result.boardState.redGo)
                )
                withContext(Dispatchers.Main) {
                    _linkState.update { current ->
                        current.copy(
                            playerIsRed = actualPlayerIsRed,
                            boardState = corrected.boardState,
                            lastStableFen = corrected.fen
                        )
                    }
                }
                baseFen = corrected.fen
                boardBeforeOurMove = corrected.boardState.board
                // 判断是否轮到我方
                val isMyTurn = corrected.boardState.redGo == actualPlayerIsRed
                if (isMyTurn) {
                    when (state.mode) {
                        LinkMode.AUTO_MODE -> doEngineMove(corrected, corrected.boardState)
                        LinkMode.HINT_MODE -> doHint(corrected, corrected.boardState)
                    }
                } else {
                    _linkState.update { it.copy(captureStatus = "等待对方走子...") }
                }
                return
            }
            if (initialExplanation.size == 1) {
                // 盘面已变化1步 → 对方走了
                val oppMove = initialExplanation[0]
                val newHistory = listOf(oppMove.toUcci())
                val newNames = listOf(toMoveName(oppMove))
                val newState = expectedState.makeMove(oppMove)
                updateBoardState(result, newState, newHistory, newNames)
                isNewGame = false  // 清除新局标志
                // 轮到我方，走子
                when (state.mode) {
                    LinkMode.AUTO_MODE -> doEngineMove(result, newState)
                    LinkMode.HINT_MODE -> doHint(result, newState)
                }
                return
            }

            // 真正的首次扫描（连线启动或新局未开始）
            val corrected = result.copy(
                fen = correctFen(result, redGo),
                boardState = result.boardState.copy(redGo = redGo)
            )
            withContext(Dispatchers.Main) {
                _linkState.update { current ->
                    current.copy(
                        playerIsRed = actualPlayerIsRed,
                        boardState = corrected.boardState,
                        lastStableFen = corrected.fen
                    )
                }
            }
            baseFen = corrected.fen
            boardBeforeOurMove = corrected.boardState.board
            // 保存基准角位置（首次扫描时）
            if (result.boardRect != null) {
                baseTopLeftCorner = Pair(result.boardRect!!.left, result.boardRect!!.top)
                baseTopRightCorner = Pair(result.boardRect!!.right, result.boardRect!!.top)
                consecutivePositionChangeCount = 0
            }

            val isMyTurn = redGo == actualPlayerIsRed

            if (isMyTurn) {
                val initState = BoardState(observedStandard, redGo)
                when (state.mode) {
                    LinkMode.AUTO_MODE -> doEngineMove(corrected, initState)
                    LinkMode.HINT_MODE -> doHint(corrected, initState)
                }
            } else {
                _linkState.update { it.copy(captureStatus = "等待对方走子...") }
                // 自动模式下轮到对方，停止引擎搜索（节省资源）
                if (state.mode == LinkMode.AUTO_MODE) {
                    serviceScope.launch(Dispatchers.IO) {
                        engineManager.stopSearch()
                    }
                }
            }
            return
        }

        // 3. 统一判定：差几步？
        val explanation = explainBoardChange(expectedState, observedStandard)

        if (explanation == null) {
            // 无法解释 → 可能是吃子特效导致的YOLO识别异常，进行二次验证
            consecutiveNullCount++
            Log.w(TAG, "盘面无法解释(null)，二次验证: consecutiveNullCount=$consecutiveNullCount/$nullThreshold histSize=${state.moveHistory.size}")

            if (consecutiveNullCount >= nullThreshold) {
                // 连续多次null，判定为新局
                consecutiveNullCount = 0
                Log.w(TAG, "连续${nullThreshold}次无法解释，判为新局。histSize=${state.moveHistory.size}")
                startNewGame(result, observedStandard, state)
                return
            } else {
                // 未达阈值，保留棋谱，只更新盘面显示，等待下次扫描验证
                updateBoardState(result, expectedState, state.moveHistory, state.moveNames)
                return
            }
        }

        // explanation成功，重置null计数器
        consecutiveNullCount = 0


        when (explanation.size) {
            0 -> {
                // 盘面未变
                updateBoardState(result, expectedState, state.moveHistory, state.moveNames)
                val isMyTurn = expectedState.redGo == state.playerIsRed
                if (isMyTurn && state.mode == LinkMode.AUTO_MODE) {
                    doEngineMove(result, expectedState)
                } else if (!isMyTurn && state.mode == LinkMode.AUTO_MODE) {
                    // 轮到对方，停止引擎搜索（节省资源）
                    serviceScope.launch(Dispatchers.IO) {
                        engineManager.stopSearch()
                    }
                    // 检测棋盘角位置变化（判断是否结算界面）
                    checkBoardPositionChange(result)
                }
            }
            1 -> {
                // 走了一步：判断是我方还是对方
                val move = explanation[0]
                val isOurMove = if (state.mode == LinkMode.HINT_MODE) {
                    expectedState.redGo == state.playerIsRed
                } else {
                    cachedEngineMove != null && move.toUcci() == cachedEngineMove!!.toUcci()
                }
                cachedEngineMove = null
                moveRetryCount = 0

                val newHistory = state.moveHistory + move.toUcci()
                val newNames = state.moveNames + toMoveName(move)
                val newState = expectedState.makeMove(move)
                updateBoardState(result, newState, newHistory, newNames)

                if (isOurMove) {
                    // 保存基准棋盘角位置（用于后续检测结算界面）
                    if (result.boardRect != null) {
                        baseTopLeftCorner = Pair(result.boardRect!!.left, result.boardRect!!.top)
                        baseTopRightCorner = Pair(result.boardRect!!.right, result.boardRect!!.top)
                        consecutivePositionChangeCount = 0
                    }
                    if (state.mode == LinkMode.HINT_MODE) {
                        doHint(result, newState)
                    }
                } else {
                    if (state.mode == LinkMode.AUTO_MODE) {
                        doEngineMove(result, newState)
                    } else if (state.mode == LinkMode.HINT_MODE) {
                        doHint(result, newState)
                    }
                }
            }
            2 -> {
                // 两步变化：棋谱空→新局；棋谱有记录→正常处理
                if (state.moveHistory.isEmpty()) {
                    // 棋谱空，两步是"凑出来"的，不是实际走子
                    Log.w(TAG, "size=2但棋谱空，当作新局")
                    startNewGame(result, observedStandard, state)
                    return
                }
                // 棋谱有记录：正常两步处理
                val firstMoveByMe = expectedState.redGo == state.playerIsRed
                val ourMove = if (firstMoveByMe) explanation[0] else explanation[1]
                val oppMove = if (firstMoveByMe) explanation[1] else explanation[0]
                cachedEngineMove = null
                moveRetryCount = 0

                val newHistory = state.moveHistory + ourMove.toUcci() + oppMove.toUcci()
                val newNames = state.moveNames + toMoveName(ourMove) + toMoveName(oppMove)
                val step1 = expectedState.makeMove(ourMove)
                val step2 = step1.makeMove(oppMove)
                updateBoardState(result, step2, newHistory, newNames)

                if (step2.redGo == state.playerIsRed && state.mode == LinkMode.AUTO_MODE) {
                    doEngineMove(result, step2)
                }
            }
            else -> {
                // 超过2步 → 新局
                Log.w(TAG, "变化超过2步(size=${explanation.size})，当作新局")
                startNewGame(result, observedStandard, state)
            }
        }
    }

    /** 以YOLO盘面为基准开始新局，重置所有棋谱相关状态 */
    private suspend fun startNewGame(
        result: RecognizedResult,
        observedStandard: Array<CharArray>,
        state: LinkState
    ) {
        // ★ 自动保存棋谱到收藏夹：上一局有棋谱记录且用户勾选了自动保存
        if (state.moveHistory.isNotEmpty()) {
            val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
            val autoSaveToFavorite = prefs.getBoolean("auto_save_to_favorite", false)
            if (autoSaveToFavorite) {
                // ★ BUG修复：在 baseFen 被更新前捕获旧值，否则异步保存时读到的是新局的FEN
                val previousBaseFen = baseFen
                serviceScope.launch(Dispatchers.IO) {
                    try {
                        savePreviousGameToFavorite(state, previousBaseFen)
                    } catch (e: Exception) {
                        Log.e(TAG, "自动保存棋谱失败", e)
                    }
                }
            }
        }

        val redGo = result.boardState.redGo
        val corrected = result.copy(
            fen = correctFen(result, redGo),
            boardState = result.boardState.copy(redGo = redGo)
        )
        // 重置所有棋谱相关状态
        val newHistory = emptyList<String>()
        baseFen = corrected.fen
        boardBeforeOurMove = null
        cachedEngineMove = null
        moveRetryCount = 0
        newGameBaseBoard = null
        isNewGame = false
        ChessRecognizer.resetNoBoardCount()
        // 重置棋盘角位置检测
        baseTopLeftCorner = null
        baseTopRightCorner = null
        consecutivePositionChangeCount = 0
        // 重置null二次验证计数器
        consecutiveNullCount = 0
        // 保存基准角位置（如果boardRect可用）
        if (result.boardRect != null) {
            baseTopLeftCorner = Pair(result.boardRect!!.left, result.boardRect!!.top)
            baseTopRightCorner = Pair(result.boardRect!!.right, result.boardRect!!.top)
        }

        // 更新LinkState：清空棋谱、更新盘面、更新玩家颜色（新局可能重新分配红黑）
        val newPlayerIsRed = result.playerIsRed
        withContext(Dispatchers.Main) {
            _linkState.update { it.copy(
                playerIsRed = newPlayerIsRed,
                moveHistory = emptyList(),
                fenHistory = emptyList(),
                moveNames = emptyList(),
                boardState = corrected.boardState,
                lastStableFen = corrected.fen,
                thinkData = null,
                hintMove = null,
                pvText = "",
                pvMoves = emptyList()
            )}
        }

        // 判断回合，轮到我方则走子
        val isMyTurn = redGo == newPlayerIsRed
        if (isMyTurn) {
            when (state.mode) {
                LinkMode.AUTO_MODE -> doEngineMove(corrected, corrected.boardState)
                LinkMode.HINT_MODE -> doHint(corrected, corrected.boardState)
            }
        } else {
            _linkState.update { it.copy(captureStatus = "等待对方走子...") }
        }
    }

    /**
     * 自动保存上一局棋谱到收藏夹
     * 当判断为新局时调用，保存上一局的棋谱记录
     * @param previousBaseFen 上一局的起始FEN（必须在 baseFen 被更新前传入）
     */
    private suspend fun savePreviousGameToFavorite(state: LinkState, previousBaseFen: String?) {
        if (state.moveHistory.isEmpty()) return

        try {
            val initialFen = previousBaseFen ?: BoardState.INITIAL_FEN

            // ── 1. 查询收藏夹最后一条记录 ──
            val lastRecord = withContext(Dispatchers.IO) {
                val allFavorites = database.gameRecordDao().getByCategorySync("收藏夹")
                allFavorites.lastOrNull { it.source == "link" }
            }

            // ── 2. 尝试合并 ──
            if (lastRecord != null) {
                val merged = tryMergeRecords(lastRecord, initialFen, state.moveHistory)
                if (merged != null) {
                    // 合并成功：更新数据库
                    withContext(Dispatchers.IO) {
                        database.gameRecordDao().update(merged)
                    }
                    val mergedMoveCount = PgnParser.extractMainLineMoves(merged.moves).size
                    Log.i(TAG, "棋谱合并成功: ${merged.title}, 共 ${mergedMoveCount} 步")
                    return
                }
            }

            // ── 3. 无法合并：创建新记录 ──
            val rootNode = GameNode.createRoot(initialFen)
            var currentNode = rootNode

            // 重建棋谱树（简化版，只有主线）
            val initialState = BoardState.fromFen(initialFen)
            var currentState = initialState
            for (ucci in state.moveHistory) {
                val move = Move.fromUcci(ucci) ?: continue
                val fullMove = move.copy(piece = currentState.board[move.from.row][move.from.col])
                currentState = currentState.makeMove(move)
                val childNode = GameNode(fullMove, currentNode)
                currentNode.children.add(childNode)
                currentNode = childNode
            }

            // 导出PGN格式
            val metadata = PgnMetadata(
                event = "连线对局",
                red = "红方",
                black = "黑方",
                result = "*",
                fen = initialFen
            )
            val pgn = PgnParser.export(rootNode, metadata)

            // 获取收藏夹已有记录数（用于排序）
            val sortOrder = withContext(Dispatchers.IO) {
                database.gameRecordDao().getByCategorySync("收藏夹").size
            }

            // 生成标题：包含日期时间
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date())
            val title = "连线对局 $timestamp"

            // 保存到数据库
            val entity = com.sojourners.xiangqi.data.local.entity.GameRecordEntity(
                title = title,
                fen = initialFen,
                moves = pgn,
                result = "*",
                redPlayer = "红方",
                blackPlayer = "黑方",
                source = "link",
                category = "收藏夹",
                comments = "自动保存的连线对局棋谱",
                sortOrder = sortOrder
            )
            withContext(Dispatchers.IO) {
                database.gameRecordDao().insert(entity)
            }
        } catch (e: Exception) {
            Log.e(TAG, "自动保存棋谱到收藏夹失败", e)
        }
    }

    /**
     * 尝试将新棋谱合并到已有记录。
     *
     * 合并条件：旧棋谱终局FEN可以通过0~2步合法走法到达新棋谱开局FEN。
     *
     * @param oldRecord 已有记录
     * @param newInitialFen 新棋谱的初始FEN
     * @param newMoves 新棋谱的UCCI走法列表
     * @return 合并后的记录，或null表示无法合并
     */
    private fun tryMergeRecords(
        oldRecord: com.sojourners.xiangqi.data.local.entity.GameRecordEntity,
        newInitialFen: String,
        newMoves: List<String>
    ): com.sojourners.xiangqi.data.local.entity.GameRecordEntity? {
        if (newMoves.isEmpty()) return null

        // 提取旧记录的主线走法
        val oldMoves = PgnParser.extractMainLineMoves(oldRecord.moves)

        // Case 1: 旧记录无走法 → 直接用新棋谱替换
        if (oldMoves.isEmpty()) {
            return buildMergedRecord(oldRecord, newInitialFen, newMoves)
        }

        // Case 2: 续盘合并 — 查找从旧终局到新开局的连接走法
        val oldTerminalFen = FenParser.computeTerminalFen(oldRecord.fen, oldMoves)
        val connectingMoves = findConnectingMoves(oldTerminalFen, newInitialFen)

        if (connectingMoves != null) {
            // 找到连接走法：旧走法 + 连接走法 + 新走法
            val mergedMoves = oldMoves + connectingMoves.map { it.toUcci() } + newMoves
            return buildMergedRecord(oldRecord, oldRecord.fen, mergedMoves)
        }

        // Case 3: 同一初始FEN → 前缀检测
        if (FenParser.fensEqual(oldRecord.fen, newInitialFen)) {
            // 新棋谱是旧记录的前缀 → 保留旧记录（更长），返回null表示不合并
            if (oldMoves.size >= newMoves.size &&
                oldMoves.take(newMoves.size) == newMoves) {
                return null  // 旧记录已包含新棋谱，无需操作
            }

            // 旧记录是新棋谱的前缀 → 用新棋谱替换（更长）
            if (newMoves.size > oldMoves.size &&
                newMoves.take(oldMoves.size) == oldMoves) {
                return buildMergedRecord(oldRecord, newInitialFen, newMoves)
            }
        }

        return null  // 无法合并，创建新记录
    }

    /**
     * 查找从 fenA 到 fenB 的连接走法（0~2步）。
     *
     * @param fenA 起始局面FEN
     * @param fenB 目标局面FEN
     * @return 连接走法列表，找不到返回null
     */
    private fun findConnectingMoves(fenA: String, fenB: String): List<Move>? {
        // 0步：直接相同
        if (FenParser.fensEqual(fenA, fenB)) return emptyList()

        val stateA = FenParser.parseFen(fenA)

        // 1步：红方或黑方走1步
        val legalMoves1 = MoveGenerator.generateLegalMoves(stateA.board, stateA.redGo)
        for (move1 in legalMoves1) {
            val state1 = stateA.makeMove(move1)
            if (FenParser.fensEqual(state1.toFen(), fenB)) return listOf(move1)
        }

        // 2步：双方各走1步
        for (move1 in legalMoves1) {
            val state1 = stateA.makeMove(move1)
            val legalMoves2 = MoveGenerator.generateLegalMoves(state1.board, state1.redGo)
            for (move2 in legalMoves2) {
                val state2 = state1.makeMove(move2)
                if (FenParser.fensEqual(state2.toFen(), fenB)) return listOf(move1, move2)
            }
        }

        return null  // 无法在2步内到达
    }

    /**
     * 根据已有记录和新的走法列表构建合并后的记录。
     * 重新生成PGN，保留旧记录的标题和元数据。
     */
    private fun buildMergedRecord(
        oldRecord: com.sojourners.xiangqi.data.local.entity.GameRecordEntity,
        mergedFen: String,
        mergedMoves: List<String>
    ): com.sojourners.xiangqi.data.local.entity.GameRecordEntity {
        val rootNode = GameNode.createRoot(mergedFen)
        var currentNode = rootNode

        // 重建棋谱树
        var currentState = BoardState.fromFen(mergedFen)
        for (ucci in mergedMoves) {
            val move = Move.fromUcci(ucci) ?: continue
            val fullMove = move.copy(piece = currentState.board[move.from.row][move.from.col])
            currentState = currentState.makeMove(move)
            val childNode = GameNode(fullMove, currentNode)
            currentNode.children.add(childNode)
            currentNode = childNode
        }

        // 导出PGN
        val metadata = PgnMetadata(
            event = "连线对局",
            red = "红方",
            black = "黑方",
            result = "*",
            fen = mergedFen
        )
        val pgn = PgnParser.export(rootNode, metadata)

        return oldRecord.copy(
            fen = mergedFen,
            moves = pgn,
            comments = "自动合并的连线对局棋谱 (${mergedMoves.size}步)"
        )
    }

    // ── 管道步骤：人机提示 ──

    /** HINT_MODE 专属循环：YOLO 扫描 → 棋谱对比 → 有合法走子才重启引擎分析。旧提示保留到新结果覆盖。 */
    private suspend fun stepShowingHint() {
        delay(100)

        val state = _linkState.value

        // 1. YOLO 多帧投票扫描（区分断线和暂时失败）
        val outcome = recognizer.recognizeStable()
        when (outcome) {
            is RecognizeOutcome.CaptureBroken -> {
                Log.e(TAG, "HINT截图断线，尝试重连...")
                if (captureManager.tryReconnect()) {
                    _linkState.update { it.copy(errorMsg = null) }
                } else {
                    val msg = if (captureManager.isProjectionStoppedBySystem) {
                        "截图授权已失效，请重新连线授权"
                    } else {
                        "截图断开，请重新连线"
                    }
                    _linkState.update { it.copy(gameStatus = GameStatus.IDLE, errorMsg = msg) }
                }
                return
            }
            is RecognizeOutcome.RetryLater -> return
            is RecognizeOutcome.AdScreen -> {
                // 广告界面：尝试点击关闭
                Log.w(TAG, "HINT检测到广告界面，尝试关闭...")
                tryCloseAd()
                return
            }
            is RecognizeOutcome.Success -> {}
        }
        val result = (outcome as RecognizeOutcome.Success).result

        // 2. 棋谱推导预期盘面
        // 注意：首次扫描时 state.playerIsRed 可能还是默认值，优先用 YOLO 检测结果
        val effectivePlayerIsRed = if (state.moveHistory.isEmpty()) result.playerIsRed else state.playerIsRed
        val expectedState = deriveBoardState(state.moveHistory, effectivePlayerIsRed)
        val observedStandard = ChessRecognizer.flipIfBlack(result.board, effectivePlayerIsRed)

        // 3. 首次迭代：空棋谱+没有基准FEN → 设置初始盘面，启动引擎
        if (state.moveHistory.isEmpty() && state.lastStableFen.isEmpty()) {
            val actualPlayerIsRed = result.playerIsRed
            val redGo = deriveRedGo(emptyList(), emptyList(), actualPlayerIsRed, result.fen)
            val corrected = result.copy(
                fen = correctFen(result, redGo),
                boardState = result.boardState.copy(redGo = redGo)
            )
            withContext(Dispatchers.Main) {
                _linkState.update { current ->
                    current.copy(
                        playerIsRed = corrected.playerIsRed,
                        boardState = corrected.boardState,
                        recognitionConfidence = corrected.confidence,
                        captureSuccesses = current.captureSuccesses + 1,
                        lastStableFen = corrected.fen
                    )
                }
            }
            isNewGame = false  // HINT首次扫描成功，清除新局标志

            // 记录基准盘面，后续重启引擎时用
            baseFen = corrected.fen

            // 启动引擎持续分析
            val initState = BoardState(observedStandard, redGo)
            doHint(corrected, initState)
            return
        }

        // 4. 棋谱对比：差几步？
        val explanation = explainBoardChange(expectedState, observedStandard)
        if (explanation == null) {
            // 无法解释 → 可能是YOLO识别噪声，进行二次验证
            consecutiveNullCount++
            Log.w(TAG, "HINT: 盘面无法解释(null)，二次验证: consecutiveNullCount=$consecutiveNullCount/$nullThreshold histSize=${state.moveHistory.size}")

            if (consecutiveNullCount >= nullThreshold) {
                // 连续多次null，判定为新局
                consecutiveNullCount = 0
                Log.w(TAG, "HINT: 连续${nullThreshold}次无法解释，判为新局。histSize=${state.moveHistory.size}")
                startNewGame(result, observedStandard, state)
                return
            } else {
                // 未达阈值，保留棋谱，只更新盘面显示，等待下次扫描验证
                // ★关键：停止引擎并清空提示，避免引擎按旧position继续输出与新盘面不符的非法走法
                engineManager.stopSearch()
                _linkState.update { it.copy(
                    hintMove = null,
                    pvText = "",
                    pvMoves = emptyList(),
                    thinkData = null,
                    captureStatus = "盘面待确认..."
                ) }
                automator.hideTapMarkers()
                updateBoardState(result, expectedState, state.moveHistory, state.moveNames)
                return
            }
        }

        // explanation成功，重置null计数器
        consecutiveNullCount = 0


        when (explanation.size) {
            0 -> {
                // 盘面未变，引擎持续分析中，thinkData collector 自动更新提示
                updateBoardState(result, expectedState, state.moveHistory, state.moveNames)
            }
            1 -> {
                val move = explanation[0]
                val isOurMove = expectedState.redGo == state.playerIsRed
                val newHistory = state.moveHistory + move.toUcci()
                val newNames = state.moveNames + toMoveName(move)
                val newState = expectedState.makeMove(move)
                updateBoardState(result, newState, newHistory, newNames)

                // 有合法走子 → 重启引擎分析（保留旧提示，新结果由 thinkData collector 覆盖）
                _linkState.value = _linkState.value.copy(captureStatus = "分析中...")
                engineManager.restartAnalysis(
                    baseFen ?: state.lastStableFen,
                    newHistory
                )
                _linkState.value = _linkState.value.copy(captureStatus = "提示就绪")
            }
            2 -> {
                // explainBoardChange返回的两步顺序：[第一步方] → [第二步方]
                // 第一步方 = expectedState.redGo 方，需要根据行棋方判断谁走了哪步
                val firstMoveByMe = expectedState.redGo == state.playerIsRed
                val ourMove = if (firstMoveByMe) explanation[0] else explanation[1]
                val oppMove = if (firstMoveByMe) explanation[1] else explanation[0]
                val newHistory = state.moveHistory + ourMove.toUcci() + oppMove.toUcci()
                val newNames = state.moveNames + toMoveName(ourMove) + toMoveName(oppMove)
                val step1 = expectedState.makeMove(ourMove)
                val step2 = step1.makeMove(oppMove)
                updateBoardState(result, step2, newHistory, newNames)

                _linkState.value = _linkState.value.copy(captureStatus = "分析中...")
                engineManager.restartAnalysis(
                    baseFen ?: state.lastStableFen,
                    newHistory
                )
                _linkState.value = _linkState.value.copy(captureStatus = "提示就绪")
            }
            else -> {
                // 超过2步 → 可能是快棋多步累积或YOLO识别噪声，二次验证
                consecutiveNullCount++
                Log.w(TAG, "HINT: 变化超过2步(size=${explanation.size})，二次验证: consecutiveNullCount=$consecutiveNullCount/$nullThreshold histSize=${state.moveHistory.size}")

                if (consecutiveNullCount >= nullThreshold) {
                    consecutiveNullCount = 0
                    Log.w(TAG, "HINT: 连续${nullThreshold}次超过2步变化，判为新局。histSize=${state.moveHistory.size}")
                    startNewGame(result, observedStandard, state)
                } else {
                    // 未达阈值，保留棋谱，只更新盘面显示，等待下次扫描验证
                    // ★关键：停止引擎并清空提示，避免引擎按旧position继续输出与新盘面不符的非法走法
                    engineManager.stopSearch()
                    _linkState.update { it.copy(
                        hintMove = null,
                        pvText = "",
                        pvMoves = emptyList(),
                        thinkData = null,
                        captureStatus = "盘面待确认..."
                    ) }
                    automator.hideTapMarkers()
                    updateBoardState(result, expectedState, state.moveHistory, state.moveNames)
                }
            }
        }
    }

    // ── 模式分支：全自动 ──

    // ═══ 禁招检测辅助函数 ═══

    /**
     * 检测着法是否违反棋规，返回禁招检测结果
     * 统一封装供所有走子路径调用（正常引擎搜索、重试、MultiPV备选）
     */
    private suspend fun checkForbiddenMove(move: Move, fen: String, state: LinkState): RuleChecker.ForbiddenResult {
        val settingsMgr = SettingsManager(applicationContext)
        val ruleType = RuleChecker.fromString(settingsMgr.engineRule)
        if (ruleType == RuleChecker.RuleType.DEFAULT) {
            return RuleChecker.ForbiddenResult(false)
        }

        val currentFen = if (state.moveHistory.isNotEmpty()) {
            baseFen ?: state.lastStableFen
        } else {
            fen
        }

        return RuleChecker.checkForbidden(state.fenHistory, currentFen, move, ruleType)
    }

    /**
     * 验证着法合法性（是否在当前局面的合法着法列表中）
     */
    private fun isMoveLegal(move: Move, boardState: BoardState): Boolean {
        val legalMoves = MoveGenerator.generateLegalMoves(boardState.board, boardState.redGo)
        return legalMoves.any { it.toUcci() == move.toUcci() }
    }

    /** 引擎搜索 + 走子。走子是否成功由下一轮统一判定处理。 */
    private suspend fun doEngineMove(result: RecognizedResult, expectedState: BoardState) {
        if (!_linkState.value.isRunning) return
        // 自动走子需要无障碍服务
        if (!AutoClickService.isReady()) {
            Log.e(TAG, "无障碍服务不可用，无法自动走子")
            _linkState.update { it.copy(
                hasAccessibility = false,
                errorMsg = if (AutoClickService.wasKilled) "无障碍服务被系统关闭，请在设置中重新开启" else "请先开启无障碍服务（设置→无障碍→象棋助手）"
            ) }
            return
        }
        _linkState.update { it.copy(hasAccessibility = true, errorMsg = if (it.errorMsg?.contains("无障碍") == true) null else it.errorMsg) }

        val state = _linkState.value

        if (cachedEngineMove != null) {
            moveRetryCount++
            if (moveRetryCount > 3) {
                Log.e(TAG, "走子连续失败${moveRetryCount}次，可能游戏结束，进入OCR按钮检测")
                cachedEngineMove = null
                moveRetryCount = 0
                // 进入游戏结束判断：OCR检测"再来一局"、"开始"、"确定"按钮
                tryCloseAd()
                return
            }
            automator.executeMove(
                cachedEngineMove!!, state.playerIsRed, captureManager.boardScreenRect, captureManager.captureScale,
                captureManager.captureScaleY
            ) { computeMoveDelaySeconds() }
            // cachedEngineMove 保留，等 explainBoardChange 验证
            boardBeforeOurMove = expectedState.board
            _linkState.update { it.copy(gameStatus = GameStatus.SCANNING_AND_DEBOUNCING) }
            return
        }

        // 新盘面 → 引擎计算
        val fen = correctFen(result, expectedState.redGo)
        _linkState.update { it.copy(gameStatus = GameStatus.THINKING, captureStatus = "引擎搜索中", hintMove = null, pvText = "") }

        val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)

        // 先查询开局库
        val bookType = prefs.getString("link_book_type", "off") ?: "off"
        if (bookType != "off") {
            if (bookType != "cloud" && !localBooksLoaded) {
                Log.w(TAG, "本地开局库尚未加载完成，跳过本次开局库查询")
            } else {
                val boardState = state.boardState
                val moveCount = state.moveHistory.size
                val bookDepth = prefs.getInt("book_depth", 0)  // 脱谱步数（0=不限制）
                val bookMove = bookManager.queryBestMove(boardState, moveCount, bookDepth)
                if (bookMove != null) {
                    val move = Move.fromUcci(bookMove)
                    if (move != null) {
                        // ★ 问题4修复：开局库着法合法性验证
                        if (!isMoveLegal(move, expectedState)) {
                            Log.e(TAG, "开局库着法非法: ${move.toUcci()}，跳过开局库")
                        } else {
                            cachedEngineMove = move
                            _linkState.update { it.copy(captureStatus = "开局库着法") }
                            // 开局库着法延时：用户配置为随机模式（-5/-10/-25）时统一改为随机1-3秒；其他情况按用户配置
                            if (automator.executeMove(move, state.playerIsRed, captureManager.boardScreenRect, captureManager.captureScale, captureManager.captureScaleY) { computeBookMoveDelaySeconds() }) {
                                boardBeforeOurMove = expectedState.board
                                // cachedEngineMove 保留，等 explainBoardChange 验证
                                _linkState.update { it.copy(gameStatus = GameStatus.SCANNING_AND_DEBOUNCING) }
                                return
                            }
                        }
                    }
                }
            }
        }

        // 开局库无结果 → 引擎搜索
        val useRandomTime = prefs.getBoolean("use_random_time", false)
        val savedTime = prefs.getInt("fixed_time", 3000)
        val savedDepth = prefs.getInt("fixed_depth", 0)
        val t = if (useRandomTime) {
            // 随机时间：1-5秒（1000-5000毫秒）
            (1 + kotlin.random.Random.nextInt(5)) * 1000
        } else {
            savedTime
        }
        val d = if (t <= 0 && savedDepth <= 0) 15 else savedDepth
        if (t <= 0 && savedDepth <= 0) {
            Log.w(TAG, "自动走子搜索参数为无限搜索，改用默认深度: time=$t depth=$d")
        }
        // 棋谱非空 → 基准FEN+棋谱复盘；棋谱为空 → YOLO FEN
        val engineResult = if (state.moveHistory.isNotEmpty()) {
            val initFen = baseFen ?: state.lastStableFen
            engineManager.search(initFen, state.moveHistory, t, d)
        } else {
            engineManager.search(fen, emptyList(), t, d)
        }

        if (engineResult.isFailure) {
            Log.e(TAG, "引擎失败: ${engineResult.exceptionOrNull()?.message}")
            // 重试一次：重新初始化引擎后再搜索
            val retryResult = try {
                engineManager.quit()
                delay(200)
                engineManager.initialize(getEngineOptions())
                delay(100)
                if (state.moveHistory.isNotEmpty()) {
                    val initFen = baseFen ?: state.lastStableFen
                    engineManager.search(initFen, state.moveHistory, t, d)
                } else {
                    engineManager.search(fen, emptyList(), t, d)
                }
            } catch (e: Exception) {
                Log.e(TAG, "引擎重试异常", e)
                Result.failure(e)
            }
            if (retryResult.isFailure) {
                Log.e(TAG, "引擎重试也失败，暂停自动走子")
                val reason = retryResult.exceptionOrNull()?.message ?: "未知原因"
                _linkState.update { it.copy(
                    gameStatus = GameStatus.SCANNING_AND_DEBOUNCING,
                    captureStatus = "引擎失败",
                    errorMsg = "引擎失败: $reason"
                ) }
                return
            }
            // 重试成功，继续处理
            val retryMove = Move.fromUcci(retryResult.getOrNull()!!) ?: run {
                // 引擎返回 (none) 表示游戏结束
                Log.w(TAG, "引擎重试返回 (none)，游戏结束，尝试点击下一局")
                tryCloseAd()
                return
            }
            engineManager.stopSearch()

            // ★ 问题2修复：引擎重试后也需要禁招检测
            val forbiddenResult = checkForbiddenMove(retryMove, fen, state)
            if (forbiddenResult.isForbidden) {
                Log.w(TAG, "引擎重试着法违反棋规: ${forbiddenResult.forbiddenType}，放弃走子")
                _linkState.update { it.copy(
                    gameStatus = GameStatus.SCANNING_AND_DEBOUNCING,
                    captureStatus = "引擎失败",
                    errorMsg = "引擎重试着法违反棋规: ${forbiddenResult.forbiddenType}"
                ) }
                return
            }

            cachedEngineMove = retryMove
            if (!automator.executeMove(retryMove, state.playerIsRed, captureManager.boardScreenRect, captureManager.captureScale, captureManager.captureScaleY) { computeMoveDelaySeconds() }) {
                cachedEngineMove = null
                _linkState.update { it.copy(gameStatus = GameStatus.SCANNING_AND_DEBOUNCING) }; return
            }
            boardBeforeOurMove = expectedState.board
            // cachedEngineMove 保留，等 explainBoardChange 验证
            _linkState.update { it.copy(gameStatus = GameStatus.SCANNING_AND_DEBOUNCING) }
            return
        }

        val move = Move.fromUcci(engineResult.getOrNull()!!) ?: run {
            // 引擎返回 (none) 表示游戏结束（绝杀/死局）
            Log.w(TAG, "引擎返回 (none)，游戏结束，尝试点击下一局")
            tryCloseAd()
            return
        }
        engineManager.stopSearch()

        // ── 棋规检测 ──
        val forbiddenResult = checkForbiddenMove(move, fen, state)
        if (forbiddenResult.isForbidden) {
            Log.w(TAG, "禁招检测: ${forbiddenResult.forbiddenType}，重新搜索剔除禁招")

            // 设置 MultiPV=5 获取多路变化
            engineManager.setMultiPV(5)
            delay(50)

            // 重新搜索
            val multiPvResult = if (state.moveHistory.isNotEmpty()) {
                val initFen = baseFen ?: state.lastStableFen
                engineManager.search(initFen, state.moveHistory, t, d)
            } else {
                engineManager.search(fen, emptyList(), t, d)
            }

            // 恢复 MultiPV=1
            engineManager.setMultiPV(1)

            if (multiPvResult.isSuccess) {
                // 获取所有 MultiPV 结果的候选着法
                val allPvData = engineManager.allPvResults.value
                val candidates = allPvData.mapNotNull { td ->
                    td.pvMoves.firstOrNull()  // 取每个PV的第一个着法
                }.distinct().toMutableList()


                // ★ 问题3修复：遍历所有候选，找第一个合法且非禁招的
                var selectedMove: Move? = null
                for (candidateUcci in candidates) {
                    if (candidateUcci == move.toUcci()) continue  // 跳过原禁招

                    val candidateMove = Move.fromUcci(candidateUcci)
                    if (candidateMove == null) continue

                    // 验证候选着法是否违反棋规
                    val candidateForbidden = checkForbiddenMove(candidateMove, fen, state)
                    if (!candidateForbidden.isForbidden) {
                        selectedMove = candidateMove
                        break
                    } else {
                    }
                }

                if (selectedMove != null) {
                    cachedEngineMove = selectedMove

                    if (!automator.executeMove(selectedMove, state.playerIsRed, captureManager.boardScreenRect, captureManager.captureScale, captureManager.captureScaleY) { computeMoveDelaySeconds() }) {
                        Log.e(TAG, "备选着法点击失败: ${selectedMove.toUcci()}")
                        cachedEngineMove = null
                        _linkState.update { it.copy(gameStatus = GameStatus.SCANNING_AND_DEBOUNCING) }
                        return
                    }

                    boardBeforeOurMove = expectedState.board
                    _linkState.update { it.copy(gameStatus = GameStatus.SCANNING_AND_DEBOUNCING) }
                    return
                }

                Log.w(TAG, "所有候选都是禁招，无法变招")
                // 如果所有候选都是禁招，继续执行原着法（引擎无法提供合法替代）
            }
        }

        cachedEngineMove = move

        if (!automator.executeMove(move, state.playerIsRed, captureManager.boardScreenRect, captureManager.captureScale, captureManager.captureScaleY) { computeMoveDelaySeconds() }) {
            Log.e(TAG, "点击失败: ${move.toUcci()}，boardScreenRect=${captureManager.boardScreenRect}，清除缓存")
            cachedEngineMove = null
            _linkState.update { it.copy(gameStatus = GameStatus.SCANNING_AND_DEBOUNCING) }; return
        }

        boardBeforeOurMove = expectedState.board  // 记录走子前盘面
        // cachedEngineMove 保留，等 explainBoardChange 验证
        _linkState.update { it.copy(gameStatus = GameStatus.SCANNING_AND_DEBOUNCING) }
    }

    // ── 模式分支：人机 ──

    private suspend fun doHint(result: RecognizedResult, expectedState: BoardState) {
        if (!_linkState.value.isRunning) return
        val state = _linkState.value

        val engineFen: String
        val engineMoves: List<String>
        if (state.moveHistory.isNotEmpty()) {
            engineFen = baseFen ?: state.lastStableFen
            engineMoves = state.moveHistory
        } else {
            engineFen = correctFen(result, expectedState.redGo)
            engineMoves = emptyList()
        }

        _linkState.update { it.copy(captureStatus = "分析中...") }

        engineManager.setMultiPV(state.multiPvCount)
        engineManager.updateOptions(getEngineOptions())
        engineManager.restartAnalysis(engineFen, engineMoves)

        _linkState.value = _linkState.value.copy(captureStatus = "提示就绪")
    }

    // ═══ 用户操作 ═══

    fun toggleRunning() {
        val c = _linkState.value
        if (c.isRunning) {
            // ★ BUG修复：停止前保存未完成的棋谱
            if (c.moveHistory.isNotEmpty()) {
                val prefs = getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
                val autoSaveToFavorite = prefs.getBoolean("auto_save_to_favorite", false)
                if (autoSaveToFavorite) {
                    val previousBaseFen = baseFen
                    serviceScope.launch(Dispatchers.IO) {
                        try {
                            savePreviousGameToFavorite(c, previousBaseFen)
                        } catch (e: Exception) {
                            Log.e(TAG, "停止时自动保存棋谱失败", e)
                        }
                    }
                }
            }
            // 停：彻底清空所有状态
            stopPipeline()
            cachedEngineMove = null
            boardBeforeOurMove = null
            baseFen = null
            moveRetryCount = 0
            isNewGame = false  // 清空新局标志，下次启动时按首次连线处理
            newGameBaseBoard = null
            baseTopLeftCorner = null
            baseTopRightCorner = null
            consecutivePositionChangeCount = 0
            consecutiveNullCount = 0
            automator.hideTapMarkers()
            automator.hideAllPieceMarkers()
            automator.hideClickDiag()
            _linkState.value = LinkState(
                engineTime = c.engineTime,      // 保持引擎时间设置
                useRandomTime = c.useRandomTime, // 保持随机时间设置
                engineDepth = c.engineDepth,    // 保持引擎深度设置
                selectedEngineKey = c.selectedEngineKey, // 保持引擎选择
                engineNames = c.engineNames,    // 保持引擎列表
                engineKeys = c.engineKeys,      // 保持引擎key列表
                hasCloudEngine = c.hasCloudEngine, // 保持云引擎配置状态
                bookType = c.bookType,          // 保持开局库设置
                bookNames = c.bookNames,        // 保持本地库列表
                // fenHistory在LinkState构造时默认为emptyList()，这里不需要显式指定
            )
            // 同步等引擎完全退出，确保下次启动时引擎处于干净状态
            serviceScope.launch(Dispatchers.IO) {
                engineManager.stopSearch()
                engineManager.quit()
                delay(200)  // 等进程退出
                withContext(Dispatchers.Main) {
                    _linkState.update { it.copy(captureStatus = "已暂停") }
                }
            }
        } else {
            // 启：先等待引擎完全退出（如果之前按了停），然后初始化引擎+启动管道
            serviceScope.launch(Dispatchers.IO) {
                // 确保引擎已退出
                engineManager.stopSearch()
                engineManager.quit()
                delay(200)

                // ★问题4修复：启动前清理所有走子/局面缓存，防止残留状态影响新一局
                cachedEngineMove = null
                boardBeforeOurMove = null
                baseFen = null
                moveRetryCount = 0
                newGameBaseBoard = null
                isNewGame = false
                consecutiveNullCount = 0
                consecutivePositionChangeCount = 0

                // 初始化引擎
                engineManager.initialize(getEngineOptions())
                engineManager.setMultiPV(_linkState.value.multiPvCount)

                // 清空 boardScreenRect，等待 YOLO 扫描重新获取正确坐标
                withContext(Dispatchers.Main) {
                    captureManager.boardScreenRect = null
                    captureManager.captureRect = null
                }

                withContext(Dispatchers.Main) {
                    // 在主线程启动管道（保证状态一致性）
                    startPipeline()
                    _linkState.update { it.copy(isConnected = true) }
                }
            }
        }
    }

    fun toggleAutoPlay() {
        val c = _linkState.value
        val on = !c.isAutoPlay
        // 开启自动走子时检查无障碍服务
        if (on && !AutoClickService.isReady()) {
            _linkState.update { it.copy(
                errorMsg = if (AutoClickService.wasKilled) "无障碍服务被系统关闭，请在设置中重新开启" else "请先开启无障碍服务（设置→无障碍→象棋助手）",
                hasAccessibility = false
            ) }
            return
        }
        val newMode = if (on) LinkMode.AUTO_MODE else LinkMode.HINT_MODE
        _linkState.update {
            it.copy(
                isAutoPlay = on,
                mode = newMode,
                gameStatus = when {
                    !it.isRunning -> GameStatus.IDLE
                    on -> GameStatus.SCANNING_AND_DEBOUNCING
                    else -> GameStatus.SHOWING_HINT
                }
            )
        }
        if (on) {
            cachedEngineMove = null
            boardBeforeOurMove = null
            // 切换到自动模式时，停止引擎分析（后续按需搜索）
            serviceScope.launch(Dispatchers.IO) {
                engineManager.stopSearch()
            }
        } else if (c.isRunning) {
            // 切到人机模式：清除缓存，防止继续自动走子
            cachedEngineMove = null
            boardBeforeOurMove = null
            moveRetryCount = 0
            // 启动持续分析
            serviceScope.launch(Dispatchers.IO) {
                engineManager.stopSearch(); delay(100)
                engineManager.updateOptions(getEngineOptions())
                val s = _linkState.value
                val fen = if (s.moveHistory.isNotEmpty()) {
                    baseFen ?: s.lastStableFen
                } else { s.lastStableFen }
                engineManager.startAnalysis(fen, s.moveHistory)
            }
        }
    }

    /** 切换收起模式 */
    fun toggleCollapsed() {
        _linkState.update { it.copy(isCollapsed = !it.isCollapsed) }
    }

    /** 切换悬浮窗透明度 (10% 20% 30% 40% 循环) */
    fun toggleAlpha() {
        _linkState.update { it.copy(overlayAlphaLevel = (it.overlayAlphaLevel % 4) + 1) }
    }

    /** 切换走子延时：0→2→-5(随机1-5)→-10(随机1-10)→-25(随机1-25)→0 循环 */
    fun toggleMoveDelay() {
        val current = _linkState.value.moveDelaySeconds
        val newDelay = when (current) {
            0 -> 2
            2 -> -5
            -5 -> -10
            -10 -> -25
            else -> 0
        }
        _linkState.update { it.copy(moveDelaySeconds = newDelay) }
        // 持久化，重启后保留
        getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
            .edit().putInt("move_delay_seconds", newDelay).apply()
    }

    /** 根据 moveDelaySeconds 配置计算本次走子延时（秒）。负值表示随机模式，每次调用都重新随机 */
    private fun computeMoveDelaySeconds(): Int {
        val cfg = _linkState.value.moveDelaySeconds
        return when {
            cfg == 0 -> 0
            cfg > 0 -> cfg
            cfg == -5 -> kotlin.random.Random.nextInt(1, 6)   // 1..5
            cfg == -10 -> kotlin.random.Random.nextInt(1, 11) // 1..10
            cfg == -25 -> kotlin.random.Random.nextInt(1, 26) // 1..25
            else -> 0
        }
    }

    /**
     * 开局库着法延时：用户配置为随机模式（-5/-10/-25）时统一改为随机1-3秒；
     * 用户配置为不延时(0)或固定延时(>0)时按用户配置。
     */
    private fun computeBookMoveDelaySeconds(): Int {
        val cfg = _linkState.value.moveDelaySeconds
        return when {
            cfg == 0 -> 0
            cfg > 0 -> cfg
            else -> kotlin.random.Random.nextInt(1, 4)  // 随机模式统一为 1..3
        }
    }

    fun toggleDebugBoard() {
        val c = _linkState.value; val v = !c.showDebugBoard
        _linkState.update { it.copy(showDebugBoard = v) }
        if (v) showDebugBoardOverlay() else hideDebugBoardOverlay()
    }

    fun toggleHintMarkers() {
        val c = _linkState.value
        val v = !c.showHintMarkers
        _linkState.update { it.copy(showHintMarkers = v) }
        if (!v) Handler(Looper.getMainLooper()).post { automator.hideTapMarkers(); automator.hideAllPieceMarkers() }
        if (v && c.hintMove != null) showHintTapMarkers(c.hintMove)
    }

    private fun showHintTapMarkers(move: Move) {
        val state = _linkState.value
        val boardRect = captureManager.boardScreenRect ?: return
        val playerIsRed = state.playerIsRed

        val fromRow: Int; val fromCol: Int; val toRow: Int; val toCol: Int
        if (playerIsRed) {
            fromRow = move.from.row; fromCol = move.from.col
            toRow = move.to.row; toCol = move.to.col
        } else {
            fromRow = 9 - move.from.row; fromCol = 8 - move.from.col
            toRow = 9 - move.to.row; toCol = 8 - move.to.col
        }

        val scaleX = 1f / captureManager.captureScale
        val scaleY = 1f / captureManager.captureScaleY
        val cellW = boardRect.width() / 8f
        val cellH = boardRect.height() / 9f
        val fromX = (boardRect.left + fromCol * cellW) * scaleX
        val fromY = (boardRect.top + fromRow * cellH) * scaleY
        val toX = (boardRect.left + toCol * cellW) * scaleX
        val toY = (boardRect.top + toRow * cellH) * scaleY

        Handler(Looper.getMainLooper()).post { automator.showTapMarkers(fromX, fromY, toX, toY) }
    }

    fun togglePieceMarkers() {
        val c = _linkState.value
        val v = !c.showPieceMarkers
        _linkState.update { it.copy(showPieceMarkers = v) }
        if (v) {
            val boardRect = captureManager.boardScreenRect
            val scale = captureManager.captureScale
            if (boardRect != null) {
                Handler(Looper.getMainLooper()).post {
                    automator.showAllPieceMarkers(c.boardState.board, c.playerIsRed, boardRect, scale, captureManager.captureScaleY)
                }
            }
        } else {
            Handler(Looper.getMainLooper()).post { automator.hideAllPieceMarkers() }
        }
    }

    fun changeVariation() {
        val c = _linkState.value
        if (!c.isRunning) return
        if (c.multiPvCount == 1) {
            _linkState.update { it.copy(multiPvCount = 3, currentPvIndex = 0) }
            serviceScope.launch(Dispatchers.IO) {
                engineManager.setMultiPV(3); engineManager.stopSearch(); delay(100)
                engineManager.startAnalysis(c.lastStableFen)
            }
        } else {
            if (c.pvMoves.isEmpty()) return
            val idx = (c.currentPvIndex + 1) % c.pvMoves.size
            _linkState.update { it.copy(currentPvIndex = idx, hintMove = it.pvMoves.getOrNull(idx) ?: it.hintMove) }
        }
    }

    fun resetBoard() {
        serviceScope.launch(Dispatchers.IO) {
            engineManager.stopSearch(); delay(100)
            val init = BoardState.initial()
            engineManager.updateOptions(getEngineOptions()); engineManager.startAnalysis(init.toFen(), emptyList())
            _linkState.value = LinkState(boardState = init)
        }
    }

    fun enterManualMode() { _linkState.value = _linkState.value.copy(isManualMode = true) }
    fun cancelManualMode() { _linkState.value = _linkState.value.copy(isManualMode = false) }

    fun submitOpponentMove(ucci: String) {
        serviceScope.launch(Dispatchers.IO) {
            val s = _linkState.value
            val move = Move.fromUcci(ucci) ?: return@launch
            if (move !in MoveGenerator.generateLegalMoves(s.boardState.board, s.boardState.redGo)) return@launch
            val nb = s.boardState.makeMove(move)
            engineManager.stopSearch(); delay(100)
            engineManager.updateOptions(getEngineOptions()); engineManager.startAnalysis(nb.toFen())
            withContext(Dispatchers.Main) {
                _linkState.update { current ->
                    current.copy(boardState = nb, moveHistory = s.moveHistory + ucci, isManualMode = false, hintMove = null, pvText = "")
                }
            }
        }
    }

    fun exitService() { stopSelf() }

    // ═══ 悬浮窗 ═══

    private fun showOverlay() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
                stopSelf(); return
            }
            val lt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            val wp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                lt, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START; x = 16; y = 200 }
            windowParams = wp

            val cv = ComposeView(this).also {
                it.setViewTreeLifecycleOwner(this); it.setViewTreeSavedStateRegistryOwner(this)
            }
            overlayView = cv
            cv.setContent {
                XiangqiTheme(darkTheme = true) {
                    LinkOverlayPanel(
                        linkState = _linkState.value, serviceScope = serviceScope, linkStateFlow = _linkState,
                        onToggleRunning = ::toggleRunning, onToggleDebugBoard = ::toggleDebugBoard,
                        onToggleAutoPlay = ::toggleAutoPlay, onToggleMoveDelay = ::toggleMoveDelay,
                        onToggleCollapsed = ::toggleCollapsed,
                        onManualPlay = ::enterManualMode,
                        onCancelManual = ::cancelManualMode, onSubmitMove = ::submitOpponentMove,
                        onResetBoard = ::resetBoard, onExit = ::exitService,
                        onToggleHintMarkers = ::toggleHintMarkers,
                        onTogglePieceMarkers = ::togglePieceMarkers,
                        onSelectEngineTime = ::selectEngineTime,
                        onSelectEngineDepth = ::selectEngineDepth,
                        onSelectEngine = ::selectEngine,
                        onToggleRandomTime = ::toggleRandomTime,
                        onSelectBook = ::selectBook,
                        onToggleAlpha = ::toggleAlpha,
                        onDrag = { dx, dy ->
                            wp.x += dx.toInt(); wp.y += dy.toInt()
                            windowManager?.updateViewLayout(cv, wp)
                            // 悬浮窗只是UI面板，移动不影响棋盘坐标
                            // boardScreenRect由YOLO检测或校准方案确定
                            debugWindowParams?.let { dw ->
                                dw.x += dx.toInt(); dw.y += dy.toInt()
                                debugOverlayView?.let { windowManager?.updateViewLayout(it, dw) }
                            }
                        }
                    )
                }
            }
            windowManager?.addView(cv, wp)
        } catch (e: Exception) { Log.e(TAG, "悬浮窗失败", e); stopSelf() }
    }

    private fun removeOverlay() {
        overlayView?.let { if (it.isAttachedToWindow) windowManager?.removeView(it) }; overlayView = null
        hideDebugBoardOverlay()
    }

    private fun showDebugBoardOverlay() {
        if (debugOverlayView?.isAttachedToWindow == true) return
        try {
            val lt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            val dp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, lt,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (windowParams?.x ?: 16) + (260 * resources.displayMetrics.density).toInt() + 8
                y = windowParams?.y ?: 200
            }
            debugWindowParams = dp
            val cv = ComposeView(this).also { it.setViewTreeLifecycleOwner(this); it.setViewTreeSavedStateRegistryOwner(this) }
            debugOverlayView = cv
            var lb: Array<CharArray>? = null; var lh: String? = null

            // 获取皮肤设置
            val settingsManager = SettingsManager(applicationContext)
            val boardThemeId = settingsManager.boardThemeId
            val pieceThemeId = settingsManager.pieceThemeId
            val pieceScale = settingsManager.pieceScale
            val pieceOffsetX = settingsManager.pieceOffsetX
            val pieceOffsetY = settingsManager.pieceOffsetY
            val backgroundId = settingsManager.backgroundId
            val backgroundOpacity = settingsManager.backgroundOpacity
            val userBoardSkins = settingsManager.userBoardSkins
            val userPieceSkins = settingsManager.userPieceSkins

            // 获取棋盘校准参数
            val boardSkin = userBoardSkins.find { it.id == boardThemeId }
            val calibX1 = boardSkin?.calibX1 ?: com.sojourners.xiangqi.ui.theme.BuiltInSkins.BOARDS.find { it.id == boardThemeId }?.calibX1 ?: 0.06f
            val calibY1 = boardSkin?.calibY1 ?: com.sojourners.xiangqi.ui.theme.BuiltInSkins.BOARDS.find { it.id == boardThemeId }?.calibY1 ?: 0.05f
            val calibX2 = boardSkin?.calibX2 ?: com.sojourners.xiangqi.ui.theme.BuiltInSkins.BOARDS.find { it.id == boardThemeId }?.calibX2 ?: 0.94f
            val calibY2 = boardSkin?.calibY2 ?: com.sojourners.xiangqi.ui.theme.BuiltInSkins.BOARDS.find { it.id == boardThemeId }?.calibY2 ?: 0.95f

            val redArrowColor = settingsManager.redArrowColor
            val blackArrowColor = settingsManager.blackArrowColor
            val arrowOpacity = settingsManager.arrowOpacity

            // 调整大小回调：单击左边缩小15%，单击右边放大15%，范围0.7-1.2
            val onResize: (Float) -> Unit = { delta ->
                val currentScale = _linkState.value.debugBoardScale
                val newScale = if (delta < 0) {
                    // 缩小：乘以0.85
                    (currentScale * 0.85f).coerceIn(0.7f, 1.2f)
                } else {
                    // 放大：乘以1.15
                    (currentScale * 1.15f).coerceIn(0.7f, 1.2f)
                }
                _linkState.update { it.copy(debugBoardScale = newScale) }
            }

            serviceScope.launch {
                var lastScale = _linkState.value.debugBoardScale
                _linkState.collect { s ->
                    val db = ChessRecognizer.flipIfBlack(s.boardState.board, s.playerIsRed)
                    val dh = s.hintMove?.let { m ->
                        if (!s.playerIsRed) m.copy(from = com.sojourners.xiangqi.model.Position(9 - m.from.row, 8 - m.from.col),
                                                   to = com.sojourners.xiangqi.model.Position(9 - m.to.row, 8 - m.to.col)) else m
                    }
                    // 检查棋盘状态、hintMove、缩放比例是否有变化
                    val boardChanged = lb == null || !ChessRecognizer.boardsEqual(db, lb!!)
                    val hintChanged = dh?.toUcci() != lh
                    val scaleChanged = s.debugBoardScale != lastScale
                    if (!boardChanged && !hintChanged && !scaleChanged) return@collect

                    lb = db; lh = dh?.toUcci(); lastScale = s.debugBoardScale
                    cv.setContent {
                        XiangqiTheme(darkTheme = true) {
                            com.sojourners.xiangqi.ui.overlay.DebugBoardOverlay(
                                boardState = s.boardState.copy(board = db),
                                hintMove = dh,
                                onDrag = { dx, dy -> dp.x += dx.toInt(); dp.y += dy.toInt(); windowManager?.updateViewLayout(cv, dp) },
                                onResize = onResize,
                                boardScale = s.debugBoardScale,
                                boardThemeId = boardThemeId,
                                pieceThemeId = pieceThemeId,
                                pieceScale = pieceScale,
                                pieceOffsetX = pieceOffsetX,
                                pieceOffsetY = pieceOffsetY,
                                backgroundId = backgroundId,
                                backgroundOpacity = backgroundOpacity,
                                redArrowColor = redArrowColor,
                                blackArrowColor = blackArrowColor,
                                arrowOpacity = arrowOpacity,
                                calibX1 = calibX1,
                                calibY1 = calibY1,
                                calibX2 = calibX2,
                                calibY2 = calibY2,
                                userBoardSkins = userBoardSkins,
                                userPieceSkins = userPieceSkins,
                                onRectChanged = { x1, y1, x2, y2 ->
                                    // Compose窗口内坐标 + 窗口左上角偏移 = 屏幕物理坐标
                                    val screenLeft = dp.x + x1
                                    val screenTop = dp.y + y1
                                    val screenRight = dp.x + x2
                                    val screenBottom = dp.y + y2
                                    _linkState.update { it.copy(debugBoardScreenRect = RectF(screenLeft, screenTop, screenRight, screenBottom)) }
                                }
                            )
                        }
                    }
                }
            }
            windowManager?.addView(cv, dp)
        } catch (e: Exception) { Log.e(TAG, "调试棋盘失败", e) }
    }

    private fun hideDebugBoardOverlay() {
        debugOverlayView?.let { if (it.isAttachedToWindow) windowManager?.removeView(it) }
        debugOverlayView = null; debugWindowParams = null
        _linkState.update { it.copy(debugBoardScreenRect = null) }
        // 清除 YOLO 屏蔽矩形
        if (::recognizer.isInitialized) recognizer.maskRectInBitmap = null
    }

    // ═══ 通知 ═══

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "象棋连线分析悬浮窗" }
            )
        }
    }

    private fun createNotification(): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID).setContentTitle("象棋连线")
                .setContentText("连线分析悬浮窗运行中").setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentIntent(pi).setOngoing(true).build()
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this).setContentTitle("象棋连线")
                .setContentText("连线分析悬浮窗运行中").setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentIntent(pi).setOngoing(true).build()
        }
    }
}
