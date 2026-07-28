package com.sojourners.xiangqi.engine

import com.sojourners.xiangqi.engine.UcciProtocol.Response
import kotlinx.coroutines.flow.SharedFlow

/**
 * 引擎策略接口
 * 本地引擎和云引擎实现此接口，EngineManager通过此接口与引擎交互
 */
interface IEngineStrategy {

    /** 引擎响应流，解析后的UCCI响应 */
    val responses: SharedFlow<Response>

    /** 引擎是否正在运行 */
    val isRunning: Boolean

    /**
     * 初始化引擎
     * 本地引擎：提取二进制 + 启动进程 + UCCI握手
     * 云引擎：建立WebSocket连接 + 握手
     * @param options UCCI选项 (Hash, Threads等)
     * @return 成功时返回引擎配置信息(id name等)，失败返回异常
     */
    suspend fun initialize(options: Map<String, String> = emptyMap()): Result<Map<String, String>>

    /** 发送UCCI命令 */
    fun send(command: String)

    /** 停止搜索 */
    fun stopSearch()

    /** 设置局面 (FEN + 着法列表) */
    fun setPosition(fen: String, moves: List<String> = emptyList())

    /** 从初始局面 + 棋谱设置局面 */
    fun setPositionStartpos(moves: List<String>)

    /** 限时/限深度搜索 */
    fun search(depth: Int, timeMs: Int, searchMoves: List<String> = emptyList())

    /** 无限分析 */
    fun analyze(searchMoves: List<String> = emptyList())

    /** 关闭引擎/断开连接 */
    suspend fun quit()
}
