package com.sojourners.xiangqi.engine

import com.sojourners.xiangqi.engine.UcciProtocol.Response
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 空操作引擎策略，当没有选择任何引擎时使用
 * 所有操作静默忽略，不会崩溃
 */
class NoOpEngineStrategy : IEngineStrategy {

    private val _responses = MutableSharedFlow<Response>(extraBufferCapacity = 64)
    override val responses: SharedFlow<Response> = _responses.asSharedFlow()

    override val isRunning: Boolean
        get() = false

    override suspend fun initialize(options: Map<String, String>): Result<Map<String, String>> {
        return Result.success(emptyMap())
    }

    override fun send(command: String) {
        // 空操作
    }

    override fun stopSearch() {
        // 空操作
    }

    override fun setPosition(fen: String, moves: List<String>) {
        // 空操作
    }

    override fun setPositionStartpos(moves: List<String>) {
        // 空操作
    }

    override fun search(depth: Int, timeMs: Int, searchMoves: List<String>) {
        // 空操作
    }

    override fun analyze(searchMoves: List<String>) {
        // 空操作
    }

    override suspend fun quit() {
        // 空操作
    }
}
