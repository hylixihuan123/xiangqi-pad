package com.sojourners.xiangqi.engine

import android.content.Context
import android.util.Base64
import com.sojourners.xiangqi.engine.UcciProtocol.Response
import kotlinx.coroutines.flow.SharedFlow
import java.io.File
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 铁子引擎策略 — 进程模式（stdin/stdout 通信）
 * 与 LocalEngineStrategy 相同的通信方式，移除授权验证，所有功能免费开放
 */
class IronEngineStrategy(
    private val context: Context,
    private val config: EngineConfig
) : IEngineStrategy {

    companion object {
        private const val TAG = "IronEngineStrategy"
    }

    private val engineProcess = EngineProcess(context, config)

    override val responses: SharedFlow<Response>
        get() = engineProcess.responses

    override val isRunning: Boolean
        get() = engineProcess.isRunning

    override suspend fun initialize(options: Map<String, String>): Result<Map<String, String>> {
        // 1. 提取引擎二进制和NNUE权重
        val extractResult = engineProcess.extractBinaries()
        if (extractResult.isFailure) {
            return Result.failure(extractResult.exceptionOrNull()!!)
        }

        // 2. 跳过授权验证，直接标记为已激活（所有功能免费开放）
        val machineCode = com.sojourners.xiangqi.Engine.getMachineCodeFromSystem()
        android.util.Log.i(TAG, "铁子引擎初始化，跳过授权验证，所有功能免费开放")

        // 3. 启动引擎进程（UCI握手）
        val startResult = engineProcess.start(options)
        if (startResult.isFailure) {
            return Result.failure(startResult.exceptionOrNull()!!)
        }

        return Result.success(mapOf(
            "name" to config.displayName,
            "protocol" to config.protocol,
            "activated" to "true",  // 始终返回已激活状态
            "machineCode" to machineCode
        ))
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
