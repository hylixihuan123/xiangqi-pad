package com.sojourners.xiangqi.engine

import android.content.Context
import com.sojourners.xiangqi.engine.UcciProtocol.Response
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import java.io.*

/**
 * 引擎进程管理器
 * 负责: 二进制提取 → 进程启动 → UCI 通信 → 响应解析
 * 支持内置引擎和外部引擎
 */
class EngineProcess(
    private val context: Context,
    private val config: EngineConfig
) {

    companion object {
        private const val TAG = "EngineProcess"

        /** 获取引擎可执行文件路径列表，按优先级排列 */
        private fun getEnginePathCandidates(context: Context, config: EngineConfig): List<Pair<String, String>> {
            val candidates = mutableListOf<Pair<String, String>>()
            val libDir = context.applicationInfo.nativeLibraryDir
            val engineDir = File(context.filesDir, config.engineDir)

            // dotprod 变体（优先，仅支持 dotprod 的引擎才有）
            if (config.hasDotprodVariant && config.libNameDotprod != null) {
                candidates.add("$libDir/${config.libNameDotprod}" to "nativeLib(dotprod)")
                context.codeCacheDir?.absolutePath?.let {
                    candidates.add("$it/${config.libNameDotprod}" to "codeCache(dotprod)")
                }
                config.binaryNameDotprod?.let { bin ->
                    candidates.add(File(engineDir, bin).absolutePath to "extracted(dotprod)")
                }
            }

            // 标准二进制
            candidates.add("$libDir/${config.libName}" to "nativeLib")
            context.codeCacheDir?.absolutePath?.let {
                candidates.add("$it/${config.libName}" to "codeCache")
            }
            candidates.add(File(engineDir, config.binaryName).absolutePath to "extracted")

            return candidates
        }
    }

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null
    private var errorReader: BufferedReader? = null
    private var readJob: Job? = null
    private var scope: CoroutineScope? = null

    private val _responses = MutableSharedFlow<Response>(replay = 64, extraBufferCapacity = 256)
    val responses: SharedFlow<Response> = _responses.asSharedFlow()

    private val _isRunning = MutableSharedFlow<Boolean>(replay = 1, extraBufferCapacity = 0)
    init { _isRunning.tryEmit(false) }

    val isRunning: Boolean get() = process?.isAlive == true

    // ─── 初始化 ───

    /**
     * 检测当前 CPU 是否为联发科(MediaTek,天玑/Helio 系列)
     *
     * 天玑系列 ROM 在 /proc/cpuinfo 中可能裁剪 Features 字段导致 dotprod 误判,
     * 因此对 MTK 全系列直接跳过 dotprod 候选,改用通用二进制。
     * 高通/三星/麒麟等其他厂商保持原 dotprod 检测逻辑。
     */
    private fun isMediaTekCpu(): Boolean {
        // 优先: Android 12(API 31+) 官方 SoC 厂商接口
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            try {
                val socField = android.os.Build::class.java.getDeclaredField("SOC_MANUFACTURER")
                socField.isAccessible = true
                val soc = socField.get(null) as? String ?: ""
                if (soc.equals("Mediatek", ignoreCase = true) ||
                    soc.equals("MTK", ignoreCase = true)) {
                    return true
                }
                if (soc.equals("Qualcomm", ignoreCase = true)) {
                    return false
                }
            } catch (_: Exception) { /* 反射失败则回退 */ }
        }

        // 回退1: Build.HARDWARE (天玑以 mt/MT 开头,高通是 qcom)
        val hw = android.os.Build.HARDWARE?.lowercase() ?: ""
        if (hw.startsWith("mt") || hw.contains("mediatek") || hw.startsWith("mtk")) {
            return true
        }
        if (hw.startsWith("qcom") || hw.contains("qualcomm")) {
            return false
        }

        // 回退2: /proc/cpuinfo 的 Hardware 字段
        return try {
            val cpuinfo = File("/proc/cpuinfo").readText()
            val hwLineMatch = Regex("(?i)^Hardware\\s*:\\s*(.+)$", RegexOption.MULTILINE)
                .find(cpuinfo)
            val hwLine = hwLineMatch?.value ?: ""
            hwLine.contains("MediaTek", ignoreCase = true) ||
                hwLine.contains("MTK", ignoreCase = true)
        } catch (_: Exception) { false }
    }

    /**
     * 检测 CPU 是否支持 ARMv8.2 dotprod 指令
     *
     * 联发科(天玑/Helio)全系列直接返回 false,绕过 /proc/cpuinfo 误判问题;
     * 其他厂商(高通/三星/麒麟等)读取 /proc/cpuinfo 的 Features 字段判断。
     */
    private fun cpuSupportsDotprod(): Boolean {
        if (isMediaTekCpu()) {
            return false
        }
        return try {
            val features = File("/proc/cpuinfo").readText()
            features.contains("dotprod") || features.contains("asimddp")
        } catch (_: Exception) { false }
    }

    /**
     * 校验引擎二进制和 NNUE 文件到内部存储
     * 所有引擎均为外置引擎，只做校验和复制到 nativeLibDir
     */
    suspend fun extractBinaries(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val engineDir = File(context.filesDir, config.engineDir)
            if (!engineDir.exists()) engineDir.mkdirs()

            // 校验外部引擎文件存在
            return@withContext verifyExternalFiles(engineDir)
        } catch (e: Exception) {
            android.util.Log.e(TAG, "extractBinaries 失败", e)
            Result.failure(e)
        }
    }

    /** 校验外部引擎文件存在且可执行，修复非PIE二进制，复制到nativeLibDir */
    private fun verifyExternalFiles(engineDir: File): Result<String> {
        val binFile = File(engineDir, config.binaryName)
        if (!binFile.exists()) {
            return Result.failure(Exception("外部引擎二进制文件不存在: ${binFile.absolutePath}"))
        }

        // targetSdk=28 时 SELinux 允许从 filesDir 执行，无需 PIE 修复
        binFile.setExecutable(true, false)

        // NNUE 权重校验（可选）
        config.nnueFileName?.let { nnueName ->
            val nnueFile = File(engineDir, nnueName)
            if (!nnueFile.exists()) {
                android.util.Log.w(TAG, "外部引擎NNUE权重不存在: ${nnueFile.absolutePath}（某些引擎不需要NNUE）")
            }
        }

        // 复制二进制到 nativeLibDir（绕过 SELinux 限制）
        copyToNativeLibDir(engineDir)

        return Result.success(binFile.absolutePath)
    }

    /** 修复非PIE二进制：仅将 e_type 从 ET_EXEC(2) 改为 ET_DYN(3) */
    private fun fixNonPieBinary(binFile: File) {
        try {
            java.io.RandomAccessFile(binFile, "rw").use { raf ->
                val magic = ByteArray(4)
                raf.read(magic)
                if (!magic.contentEquals(byteArrayOf(0x7f, 0x45, 0x4c, 0x46))) {
                    android.util.Log.w(TAG, "非ELF文件，跳过: ${binFile.name}")
                    return
                }
                raf.seek(16)
                val eTypeLow = raf.readUnsignedByte()
                val eTypeHigh = raf.readUnsignedByte()
                val eType = eTypeLow or (eTypeHigh shl 8)
                if (eType == 2) {
                    raf.seek(16)
                    raf.writeByte(3)
                    raf.writeByte(0)
                } else {
                }
            }
        } catch (e: Exception) {
            android.util.Log.e(TAG, "PIE修复失败: ${e.message}", e)
        }
    }

    /** 复制外部引擎二进制到 nativeLibDir 和 codeCacheDir（绕过 SELinux） */
    private fun copyToNativeLibDir(engineDir: File) {
        val libDir = context.applicationInfo.nativeLibraryDir
        val codeCache = context.codeCacheDir?.absolutePath

        val filesToCopy = mutableListOf<Pair<String, String>>()
        filesToCopy.add(config.binaryName to config.libName)
        if (config.hasDotprodVariant && config.binaryNameDotprod != null && config.libNameDotprod != null) {
            filesToCopy.add(config.binaryNameDotprod to config.libNameDotprod)
        }

        for ((binName, libName) in filesToCopy) {
            val srcFile = File(engineDir, binName)
            if (!srcFile.exists()) continue

            // 尝试复制到 nativeLibDir
            try {
                val libFile = File(libDir, libName)
                val needCopy = !libFile.exists() || libFile.length() != srcFile.length()
                if (needCopy) {
                    libFile.delete()
                    srcFile.inputStream().use { input ->
                        java.io.FileOutputStream(libFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                }
                libFile.setExecutable(true, false)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "复制到 nativeLibDir 失败: ${e.message}")
            }

            // 也复制到 codeCacheDir 作为备选
            if (codeCache != null) {
                try {
                    val ccFile = File(codeCache, libName)
                    val needCopy = !ccFile.exists() || ccFile.length() != srcFile.length()
                    if (needCopy) {
                        ccFile.delete()
                        srcFile.inputStream().use { input ->
                            java.io.FileOutputStream(ccFile).use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                    ccFile.setExecutable(true, false)
                } catch (e: Exception) {
                    android.util.Log.w(TAG, "复制到 codeCacheDir 失败: ${e.message}")
                }
            }
        }
    }

    private fun extractAsset(assetPath: String, destFile: File) {
        val expectedSize = try {
            context.assets.openFd(assetPath).use { it.length }
        } catch (_: Exception) { -1L }
        // 校验文件完整性：存在且大小匹配才跳过
        if (destFile.exists() && expectedSize > 0 && destFile.length() == expectedSize) return
        // 删除不完整的文件
        destFile.delete()
        context.assets.open(assetPath).use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        }
    }

    // ─── 启动/停止 ───

    /**
     * 启动引擎进程
     * 尝试多个候选路径，自动回退：dotprod 失败则尝试非 dotprod，反之亦然
     */
    suspend fun start(engineOptions: Map<String, String> = emptyMap()): Result<Unit> = withContext(Dispatchers.IO) {
        if (isRunning) stop()

        // NNUE 权重路径（可选，某些引擎不需要）
        val nnuePath = if (config.nnueFileName != null) {
            File(context.filesDir, "${config.engineDir}/${config.nnueFileName}").absolutePath
        } else null

        if (nnuePath != null) {
            val nnueFile = File(nnuePath)
            if (!nnueFile.exists()) {
                // 返回特殊错误，提示需要下载 NNUE 权重
                return@withContext Result.failure(NnueMissingException(
                    "引擎权重文件缺失，需要下载",
                    config.nnueFileName!!,
                    nnuePath
                ))
            }
            // 校验文件大小（至少 40MB）
            if (nnueFile.length() < 40_000_000) {
                android.util.Log.w(TAG, "NNUE权重文件大小异常: ${nnueFile.length()} bytes，可能不完整")
                nnueFile.delete()
                return@withContext Result.failure(NnueMissingException(
                    "引擎权重文件不完整，需要重新下载",
                    config.nnueFileName!!,
                    nnuePath
                ))
            }
        }

        // 收集所有可用候选（按优先级排列，优先 dotprod）
        val supportDotprod = cpuSupportsDotprod()

        data class Candidate(val path: String, val source: String)
        val candidates = mutableListOf<Candidate>()
        for ((path, source) in getEnginePathCandidates(context, config)) {
            val isDotprod = source.contains("dotprod")
            if (isDotprod && !supportDotprod) {
                continue
            }
            val f = File(path)
            if (f.exists()) {
                f.setExecutable(true, false)
                candidates.add(Candidate(path, source))
            }
        }

        // 如果 CPU 不支持 dotprod 但有 dotprod 文件，也加入作为最后备选（某些高通芯片可能误判）
        if (!supportDotprod) {
            for ((path, source) in getEnginePathCandidates(context, config)) {
                if (!source.contains("dotprod")) continue
                val f = File(path)
                if (f.exists()) {
                    f.setExecutable(true, false)
                    candidates.add(Candidate(path, "$source(备选)"))
                }
            }
        }

        if (candidates.isEmpty()) {
            return@withContext Result.failure(Exception("找不到引擎二进制文件"))
        }

        // 逐个尝试候选
        val allErrors = mutableListOf<String>()
        for ((enginePath, engineSource) in candidates) {

            // 重置 scope（之前尝试可能已取消）
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

            // ── 对每个候选尝试多种启动方式 ──
            val isNativeLib = engineSource.startsWith("nativeLib")
            val launchMethods = mutableListOf<Pair<String, List<String>>>()

            if (isNativeLib) {
                // nativeLibraryDir 中的文件有正确的 SELinux 标签，直接执行优先
                // linker64 会因 e_type=2 (非PIE) 拒绝，所以跳过
                launchMethods.add("direct" to listOf(enginePath))
                launchMethods.add("sh" to listOf("/system/bin/sh", "-c", enginePath))
                // 最后尝试 linker64（某些系统可能允许非PIE）
                val linkerPaths = listOf("/system/bin/linker64", "/apex/com.android.runtime/bin/linker64")
                for (linker in linkerPaths) {
                    if (File(linker).exists()) {
                        launchMethods.add("linker64($linker)" to listOf(linker, enginePath))
                    }
                }
            } else {
                // 非 nativeLibraryDir 的文件，linker64 可能通过 mmap 绕过 noexec
                val linkerPaths = listOf("/system/bin/linker64", "/apex/com.android.runtime/bin/linker64")
                for (linker in linkerPaths) {
                    if (File(linker).exists()) {
                        launchMethods.add("linker64($linker)" to listOf(linker, enginePath))
                    }
                }
                launchMethods.add("sh" to listOf("/system/bin/sh", "-c", enginePath))
                launchMethods.add("direct" to listOf(enginePath))
            }

            var launched = false
            val stderrLines = mutableListOf<String>()

            for ((method, cmdList) in launchMethods) {
                if (launched) break

                val pb = ProcessBuilder(cmdList)
                pb.directory(File(context.filesDir, config.engineDir))
                pb.redirectErrorStream(false)

                try {
                    process = pb.start()
                    // 短暂等待，检测进程是否立即退出
                    delay(100)
                    if (!isRunning) {
                        val exitCode = try { process?.exitValue() } catch (_: IllegalThreadStateException) { null }
                        val errPre = try { process?.errorStream?.bufferedReader()?.readLine() } catch (_: Exception) { null }
                        allErrors.add("[$engineSource][$method] 进程立即退出(exit=$exitCode): $errPre")
                        android.util.Log.w(TAG, allErrors.last())
                        destroyProcess()
                        continue
                    }

                    writer = process!!.outputStream.bufferedWriter()
                    reader = process!!.inputStream.bufferedReader()
                    errorReader = process!!.errorStream.bufferedReader()
                    launched = true
                } catch (e: IOException) {
                    allErrors.add("[$engineSource][$method] 无法启动: ${e.message}")
                    android.util.Log.w(TAG, allErrors.last())
                    destroyProcess()
                } catch (e: SecurityException) {
                    allErrors.add("[$engineSource][$method] SELinux拒绝: ${e.message}")
                    android.util.Log.w(TAG, allErrors.last())
                    destroyProcess()
                }
            }

            if (!launched) continue

            _isRunning.emit(true)

            // 收集 stderr
            scope?.launch {
                try {
                    var line: String?
                    while (errorReader?.readLine().also { line = it } != null) {
                        val errLine = line!!
                        stderrLines.add(errLine)
                        android.util.Log.e("${TAG}.stderr", errLine)
                    }
                } catch (_: IOException) {}
            }

            // 启动 stdout 读取
            readJob = scope?.launch {
                try {
                    var line: String?
                    while (reader?.readLine().also { line = it } != null) {
                        val outLine = line!!
                        val response = UcciProtocol.parse(outLine)
                        _responses.emit(response)
                    }
                    val exitCode = try { process?.exitValue() } catch (_: IllegalThreadStateException) { null }
                    android.util.Log.e(TAG, "引擎 stdout 关闭，进程可能已退出 (exitCode=$exitCode, isAlive=${process?.isAlive})")
                } catch (_: IOException) {}
            }

            // 等待引擎启动
            delay(300)
            if (!isRunning) {
                val errSummary = stderrLines.takeLast(10).joinToString("\n").ifEmpty { "无 stderr 输出" }
                allErrors.add("[$engineSource] 进程立即退出: $errSummary")
                android.util.Log.w(TAG, allErrors.last())
                destroyProcess()
                continue
            }

            // UCI 握手
            send(UcciProtocol.CMD_UCCI)

            val ucciOk = try {
                withTimeout(10000L) {
                    responses.first { it is Response.UcciOk }
                }
                true
            } catch (e: TimeoutCancellationException) {
                if (!isRunning) {
                    val errSummary = stderrLines.takeLast(10).joinToString("\n").ifEmpty { "无 stderr 输出" }
                    allErrors.add("[$engineSource] UCI握手时进程退出: $errSummary")
                } else {
                    val errSummary = stderrLines.takeLast(5).joinToString("\n").ifEmpty { "引擎无响应" }
                    allErrors.add("[$engineSource] UCI握手超时(10s): $errSummary")
                }
                android.util.Log.w(TAG, allErrors.last())
                destroyProcess()
                false
            }

            if (!ucciOk) continue

            // 设置 NNUE 权重文件路径（仅对需要 NNUE 的引擎）
            if (nnuePath != null) {
                send(UcciProtocol.setOption("EvalFile", nnuePath))
            }
            for ((name, value) in engineOptions) {
                send(UcciProtocol.setOption(name, value))
            }
            send(UcciProtocol.CMD_ISREADY)

            val readyOk = try {
                withTimeout(60000L) {
                    responses.first { it is Response.ReadyOk }
                }
                true
            } catch (e: TimeoutCancellationException) {
                if (!isRunning) {
                    val errSummary = stderrLines.takeLast(10).joinToString("\n").ifEmpty { "无 stderr 输出" }
                    allErrors.add("[$engineSource] 加载NNUE时进程退出: $errSummary")
                } else {
                    val errSummary = stderrLines.takeLast(5).joinToString("\n").ifEmpty { "引擎无响应" }
                    allErrors.add("[$engineSource] 引擎就绪超时(60s): $errSummary")
                }
                android.util.Log.w(TAG, allErrors.last())
                destroyProcess()
                false
            }

            if (!readyOk) continue

            // 成功
            return@withContext Result.success(Unit)
        }

        // 所有候选都失败
        val msg = if (allErrors.isEmpty()) "引擎启动失败，未知原因"
        else allErrors.joinToString("\n", "引擎启动失败，已尝试${allErrors.size}个候选:\n")
        android.util.Log.e(TAG, msg)
        Result.failure(Exception(msg))
    }

    private fun destroyProcess() {
        try {
            writer?.close()
            reader?.close()
            errorReader?.close()
            process?.destroyForcibly()
            process?.waitFor()
        } catch (_: Exception) {}
        process = null
        writer = null
        reader = null
        errorReader = null
    }

    private fun getPid(): Int {
        return try {
            val f = process?.javaClass?.getDeclaredField("pid")
            f?.isAccessible = true
            f?.getInt(process) ?: -1
        } catch (_: Exception) { -1 }
    }

    /** 发送 UCI 命令 */
    fun send(command: String) {
        try {
            if (writer == null) {
                android.util.Log.w(TAG, "引擎进程未启动，丢弃命令: $command")
                return
            }
            writer?.apply {
                write(command)
                newLine()
                flush()
            }
            // stop 后强制 flush，确保命令立即送达引擎进程
            if (command == "stop") {
                writer?.flush()
            }
        } catch (e: IOException) {
            android.util.Log.e(TAG, "发送命令失败: $command", e)
        }
    }

    /** 停止搜索 */
    fun stopSearch() {
        send(UcciProtocol.CMD_STOP)
    }

    /** 关闭引擎进程 */
    suspend fun stop() = withContext(Dispatchers.IO) {
        try {
            send(UcciProtocol.CMD_QUIT)
            delay(200)
            readJob?.cancel()
            scope?.cancel()
        } catch (_: Exception) {}
        destroyProcess()
        readJob = null
        scope = null
        _isRunning.emit(false)
    }

    // ─── 便捷方法 ───

    /** 设置局面 */
    fun setPosition(fen: String, moves: List<String> = emptyList()) {
        val cmd = if (moves.isEmpty()) {
            UcciProtocol.position(fen)
        } else {
            UcciProtocol.position(fen, moves)
        }
        send(cmd)
    }

    /** 从初始局面 + 棋谱设置局面（不会重复应用着法） */
    fun setPositionStartpos(moves: List<String>) {
        send(UcciProtocol.positionStartpos(moves))
    }

    /** 限时/限深度搜索 (深度和时间同时生效, 任一条件满足即停止) */
    fun search(depth: Int, timeMs: Int, searchMoves: List<String> = emptyList()) {
        val cmd = UcciProtocol.goSearch(depth, timeMs, searchMoves)
        send(cmd)
    }

    /** 限时搜索 */
    fun searchTime(ms: Int, searchMoves: List<String> = emptyList()) {
        send(UcciProtocol.goTime(ms, searchMoves))
    }

    /** 限深度搜索 */
    fun searchDepth(depth: Int, searchMoves: List<String> = emptyList()) {
        send(UcciProtocol.goDepth(depth, searchMoves))
    }

    /** 无限分析 */
    fun analyze(searchMoves: List<String> = emptyList()) {
        val cmd = UcciProtocol.goInfinite(searchMoves)
        send(cmd)
    }
}

/** NNUE 权重文件缺失异常 - 需要下载 */
class NnueMissingException(
    message: String,
    val nnueFileName: String,
    val expectedPath: String
) : Exception(message)
