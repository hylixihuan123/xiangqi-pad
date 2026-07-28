package com.sojourners.xiangqi.engine

import android.content.Context
import com.sojourners.xiangqi.engine.UcciProtocol.Response
import kotlinx.coroutines.flow.SharedFlow

/**
 * 本地引擎策略 — 委托给EngineProcess
 * 封装现有本地引擎进程通信逻辑
 */
class LocalEngineStrategy(
    private val context: Context,
    private val config: EngineConfig
) : IEngineStrategy {

    private val engineProcess = EngineProcess(context, config)

    override val responses: SharedFlow<Response>
        get() = engineProcess.responses

    override val isRunning: Boolean
        get() = engineProcess.isRunning

    override suspend fun initialize(options: Map<String, String>): Result<Map<String, String>> {
        val extractResult = engineProcess.extractBinaries()
        if (extractResult.isFailure) {
            return Result.failure(extractResult.exceptionOrNull()!!)
        }
        val startResult = engineProcess.start(options)
        if (startResult.isFailure) {
            return Result.failure(startResult.exceptionOrNull()!!)
        }
        // 返回引擎基本信息
        return Result.success(mapOf("name" to config.displayName, "protocol" to config.protocol))
    }

    override fun send(command: String) {
        engineProcess.send(command)
    }

    override fun stopSearch() {
        engineProcess.stopSearch()
    }

    override fun setPosition(fen: String, moves: List<String>) {
        engineProcess.setPosition(fen, moves)
    }

    override fun setPositionStartpos(moves: List<String>) {
        engineProcess.setPositionStartpos(moves)
    }

    override fun search(depth: Int, timeMs: Int, searchMoves: List<String>) {
        engineProcess.search(depth, timeMs, searchMoves)
    }

    override fun analyze(searchMoves: List<String>) {
        engineProcess.analyze(searchMoves)
    }

    override suspend fun quit() {
        engineProcess.stop()
    }
}
