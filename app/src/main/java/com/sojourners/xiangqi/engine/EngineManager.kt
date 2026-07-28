package com.sojourners.xiangqi.engine

import android.content.Context
import com.sojourners.xiangqi.engine.UcciProtocol.Response
import com.sojourners.xiangqi.model.ThinkData
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class EngineState {
    IDLE,
    INITIALIZING,
    READY,
    SEARCHING,
    STOPPING
}

enum class EngineMode {
    LOCAL,
    CLOUD
}

/**
 * 引擎管理器 — 高层 API
 * 通过 IEngineStrategy 接口适配本地引擎和云引擎
 */
class EngineManager(private val context: Context) {

    companion object {
        private const val TAG = "EngineManager"
    }

    @Volatile
    var currentConfig: EngineConfig? = null

    @Volatile
    var engineMode: EngineMode = EngineMode.LOCAL

    @Volatile
    var cloudUrl: String = ""

    @Volatile
    var cloudToken: String = ""

    private var strategy: IEngineStrategy = NoOpEngineStrategy()
    private var engineScope: CoroutineScope? = null

    private val _state = MutableStateFlow(EngineState.IDLE)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _thinkData = MutableStateFlow<ThinkData?>(null)
    val thinkData: StateFlow<ThinkData?> = _thinkData.asStateFlow()

    // 存储所有 MultiPV 结果（用于禁招检测）
    private val _allPvResults = MutableStateFlow<List<ThinkData>>(emptyList())
    val allPvResults: StateFlow<List<ThinkData>> = _allPvResults.asStateFlow()

    private val _bestMove = MutableSharedFlow<String>(replay = 0, extraBufferCapacity = 1)
    private val _infoString = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 32)
    val infoStringFlow: SharedFlow<String> = _infoString.asSharedFlow()

    // 等待 bestmove 的 CompletableDeferred
    private var bestMoveDeferred: CompletableDeferred<String>? = null
    private var responseCollectJob: Job? = null

    // 记录当前引擎参数，用于运行时重新设置和断线重连
    private var currentOptions: Map<String, String> = emptyMap()

    // ─── 生命周期 ───

    suspend fun initialize(options: Map<String, String> = emptyMap()): Result<Unit> {
        if (_state.value == EngineState.READY || _state.value == EngineState.SEARCHING) {
            return Result.success(Unit)
        }

        val modeStr = if (engineMode == EngineMode.CLOUD) "云引擎" else currentConfig?.displayName ?: "未选择引擎"
        currentOptions = options
        _state.value = EngineState.INITIALIZING

        val initResult = strategy.initialize(options)
        if (initResult.isFailure) {
            _state.value = EngineState.IDLE
            return Result.failure(initResult.exceptionOrNull()!!)
        }

        engineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        startResponseCollector()

        _state.value = EngineState.READY
        return Result.success(Unit)
    }

    /**
     * 搜索最佳着法（限时）
     * @return UCCI 格式的最佳着法, 如 "b0c2"
     */
    suspend fun search(
        fen: String,
        moves: List<String> = emptyList(),
        timeMs: Int = 3000,
        depth: Int = 0,
        searchMoves: List<String> = emptyList()
    ): Result<String> {
        // 取消旧的 deferred，防止旧 bestmove 污染新搜索
        bestMoveDeferred?.cancel()

        if (_state.value != EngineState.READY && _state.value != EngineState.IDLE) {
            stopSearch()
        }

        if (_state.value == EngineState.IDLE) {
            val initResult = initialize(currentOptions)
            if (initResult.isFailure) return Result.failure(initResult.exceptionOrNull()!!)
        }

        // 每次搜索前重新发送参数，确保线程数等核心选项即时生效
        applyOptions()

        _state.value = EngineState.SEARCHING

        // 创建新的 CompletableDeferred 等待最佳着法
        bestMoveDeferred = CompletableDeferred()

        strategy.setPosition(fen, moves)

        // 同时传深度和时间给引擎，引擎会在任一条件满足时停止
        strategy.search(depth, timeMs, searchMoves)

        return try {
            withTimeout(timeMs + 10000L) {
                val move = bestMoveDeferred!!.await()
                strategy.stopSearch()
                _state.value = EngineState.READY
                Result.success(move)
            }
        } catch (e: TimeoutCancellationException) {
            android.util.Log.e(TAG, "search() 超时(timeMs+10s=${timeMs + 10000})")
            strategy.stopSearch()
            _state.value = EngineState.READY
            Result.failure(Exception("引擎搜索超时"))
        } catch (e: Exception) {
            android.util.Log.e(TAG, "search() 异常: ${e.message}", e)
            strategy.stopSearch()
            _state.value = EngineState.READY
            Result.failure(e)
        }
    }

    /**
     * 开始局面分析（无限搜索）— 冷启动用
     */
    suspend fun startAnalysis(
        fen: String,
        moves: List<String> = emptyList(),
        searchMoves: List<String> = emptyList()
    ) {
        if (_state.value == EngineState.IDLE) {
            val initResult = initialize(currentOptions)
            if (initResult.isFailure) {
                android.util.Log.e(TAG, "startAnalysis: initialize failed", initResult.exceptionOrNull())
                return
            }
        }

        if (_state.value == EngineState.SEARCHING) {
            strategy.stopSearch()
            delay(100)
        }

        _thinkData.value = null
        _allPvResults.value = emptyList()

        applyOptions()
        _state.value = EngineState.SEARCHING
        strategy.setPosition(fen, moves)
        strategy.analyze(searchMoves)
    }

    /**
     * 热重启分析：stop → position → go infinite，无 delay
     * 前提：引擎已初始化且在 SEARCHING/READY 状态
     */
    fun restartAnalysis(fen: String, moves: List<String>, searchMoves: List<String> = emptyList()) {
        _state.value = EngineState.SEARCHING
        strategy.stopSearch()
        strategy.setPosition(fen, moves)
        strategy.analyze(searchMoves)
    }

    /** 停止搜索/分析 */
    suspend fun stopSearch() {
        strategy.stopSearch()
        delay(50)
        _thinkData.value = null
        _allPvResults.value = emptyList()
        _state.value = EngineState.READY
    }

    /** ★新增：停止搜索但保留 thinkData（用于引擎执棋模式切换） */
    suspend fun strategyStopSearch() {
        strategy.stopSearch()
        delay(50)
        _state.value = EngineState.READY
    }

    /** 动态设置 MultiPV，引擎运行时也可调用 */
    fun setMultiPV(value: Int) {
        currentOptions = currentOptions + ("MultiPV" to value.toString())
        strategy.send(UcciProtocol.setOption("MultiPV", value.toString()))
    }

    /** 动态设置哈希表大小(MB)，引擎运行时也可调用 */
    fun setHash(value: Int) {
        currentOptions = currentOptions + ("Hash" to value.toString())
        strategy.send(UcciProtocol.setOption("Hash", value.toString()))
    }

    /** 动态设置搜索线程数，引擎运行时也可调用 */
    fun setThreads(value: Int) {
        currentOptions = currentOptions + ("Threads" to value.toString())
        strategy.send(UcciProtocol.setOption("Threads", value.toString()))
    }

    /** 批量更新引擎参数（用于连线模式从 SharedPreferences 同步设置） */
    fun updateOptions(options: Map<String, String>) {
        currentOptions = currentOptions + options
        for ((name, value) in options) {
            strategy.send(UcciProtocol.setOption(name, value))
        }
    }

    /** 从初始局面 + 棋谱搜索（避免 FEN + moves 重复应用问题） */
    suspend fun searchFromStart(
        moves: List<String>,
        timeMs: Int = 3000,
        depth: Int = 0,
        searchMoves: List<String> = emptyList()
    ): Result<String> {
        bestMoveDeferred?.cancel()

        if (_state.value != EngineState.READY && _state.value != EngineState.IDLE) {
            stopSearch()
        }

        if (_state.value == EngineState.IDLE) {
            val initResult = initialize(currentOptions)
            if (initResult.isFailure) return Result.failure(initResult.exceptionOrNull()!!)
        }

        applyOptions()
        _state.value = EngineState.SEARCHING
        _thinkData.value = null
        _allPvResults.value = emptyList()  // 清空 MultiPV 结果
        bestMoveDeferred = CompletableDeferred()

        strategy.setPositionStartpos(moves)
        strategy.search(depth, timeMs, searchMoves)

        return try {
            withTimeout(timeMs + 10000L) {
                val move = bestMoveDeferred!!.await()
                strategy.stopSearch()
                _state.value = EngineState.READY
                Result.success(move)
            }
        } catch (e: TimeoutCancellationException) {
            strategy.stopSearch()
            _state.value = EngineState.READY
            Result.failure(Exception("引擎搜索超时"))
        } catch (e: Exception) {
            strategy.stopSearch()
            _state.value = EngineState.READY
            Result.failure(e)
        }
    }

    /** 强制引擎立即输出当前最佳着法，不等待时限/深度 */
    fun triggerBestMove() {
        strategy.stopSearch()
    }

    /** 切换本地引擎：关闭当前引擎并使用新配置重新初始化 */
    suspend fun switchEngine(config: EngineConfig) {
        if (config == currentConfig && engineMode == EngineMode.LOCAL && _state.value != EngineState.IDLE) return
        quit()
        currentConfig = config
        engineMode = EngineMode.LOCAL
        // 铁子引擎或有配置文件的引擎使用 IronEngineStrategy（已移除授权验证）
        strategy = if (config.key == "iron" || config.configFileName != null) {
            IronEngineStrategy(context, config)
        } else {
            LocalEngineStrategy(context, config)
        }
    }

    /** 切换到云引擎 */
    suspend fun switchToCloud(url: String, token: String) {
        quit()
        engineMode = EngineMode.CLOUD
        cloudUrl = url
        cloudToken = token
        strategy = CloudEngineStrategy(url, token)
    }

    /** 切换回本地引擎 */
    suspend fun switchToLocal() {
        quit()
        engineMode = EngineMode.LOCAL
        strategy = if (currentConfig?.requiresAuth == true) {
            IronEngineStrategy(context, currentConfig!!)
        } else if (currentConfig != null) {
            LocalEngineStrategy(context, currentConfig!!)
        } else {
            NoOpEngineStrategy()
        }
    }

    /** 根据key切换引擎（需要外部调用方提供 EngineConfig） */
    suspend fun switchEngineByKey(key: String) {
        // 已移除内置引擎查找，调用方应通过 switchEngine(entity.toConfig()) 切换
        android.util.Log.w(TAG, "switchEngineByKey($key) 已废弃，请使用 switchEngineWithConfig()")
    }

    /** 切换引擎（使用 EngineConfig 对象，支持外部引擎） */
    suspend fun switchEngineWithConfig(config: EngineConfig) {
        switchEngine(config)
    }

    /** 关闭引擎 */
    suspend fun quit() {
        bestMoveDeferred?.cancel()
        responseCollectJob?.cancel()
        engineScope?.cancel()
        strategy.quit()
        // ★问题3修复：清空残留的搜索结果，防止切换引擎后新引擎读到旧数据
        _thinkData.value = null
        _allPvResults.value = emptyList()
        _state.value = EngineState.IDLE
    }

    // ─── 内部 ───

    /** 重新发送当前所有引擎参数，确保运行时修改即时生效 */
    private fun applyOptions() {
        for ((name, value) in currentOptions) {
            strategy.send(UcciProtocol.setOption(name, value))
        }
    }

    /**
     * 启动响应收集器
     * 持续监听引擎输出，分发 info 和 bestmove
     */
    private fun startResponseCollector() {
        responseCollectJob?.cancel()
        responseCollectJob = engineScope?.launch {
            strategy.responses.collect { response ->
                when (response) {
                    is Response.Info -> {
                        // currmove 行 pv 为空，不覆盖完整 info 的 thinkData
                        if (response.thinkData.pv.isNotEmpty()) {
                            _thinkData.value = response.thinkData

                            // 收集所有 MultiPV 结果
                            val currentList = _allPvResults.value.toMutableList()
                            val multipv = response.thinkData.multipv
                            val existingIndex = currentList.indexOfFirst { it.multipv == multipv }
                            if (existingIndex >= 0) {
                                currentList[existingIndex] = response.thinkData
                            } else {
                                currentList.add(response.thinkData)
                            }
                            currentList.sortBy { it.multipv }
                            _allPvResults.value = currentList
                        }
                        if (response.thinkData.depth >= 0 && response.thinkData.depth % 5 == 0) {
                        }
                    }
                    is Response.BestMove -> {
                        bestMoveDeferred?.complete(response.move)
                    }
                    is Response.ReadyOk -> {
                        // readyok 仅用于初始化握手
                    }
                    is Response.Error -> {
                        android.util.Log.e("EngineManager", "引擎错误: ${response.message}")
                    }
                    is Response.InfoString -> {
                        _infoString.emit(response.message)
                    }
                    is Response.Unknown -> {
                        if (response.line.isNotEmpty()) {
                        }
                    }
                    else -> { /* ucciok, readyok 等忽略 */ }
                }
            }
        }
    }
}
