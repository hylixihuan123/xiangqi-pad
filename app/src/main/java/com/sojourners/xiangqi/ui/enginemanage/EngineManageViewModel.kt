package com.sojourners.xiangqi.ui.enginemanage

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sojourners.xiangqi.data.local.entity.EngineEntity
import com.sojourners.xiangqi.data.repository.EngineRepository
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.engine.EngineConfig
import com.sojourners.xiangqi.engine.EngineManager
import com.sojourners.xiangqi.engine.toEngineConfig
import com.sojourners.xiangqi.engine.toEngineEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.sf.sevenzipjbinding.ExtractAskMode
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.IArchiveExtractCallback
import net.sf.sevenzipjbinding.IArchiveOpenCallback
import net.sf.sevenzipjbinding.IInArchive
import net.sf.sevenzipjbinding.ISequentialOutStream
import net.sf.sevenzipjbinding.PropID
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.SevenZipException
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import javax.inject.Inject

enum class ImportPhase {
    IDLE,
    DOWNLOADING,
    EXTRACTING,
    WAITING_CONFIRM,
    IMPORTING,
    COMPLETED
}

enum class FileType {
    BINARY_CANDIDATE,
    NNUE,
    CONFIG,
    OTHER
}

data class ExtractedFileInfo(
    val name: String,
    val size: Long,
    val type: FileType
)

data class ImportState(
    val zipUri: Uri? = null,
    val zipUrl: String = "",
    val webViewZipPath: String = "",
    val engineName: String = "",
    val extractedFiles: List<ExtractedFileInfo> = emptyList(),
    val candidateBinaries: List<String> = emptyList(),
    val selectedBinary: String? = null,
    val detectedNnue: String? = null,
    val detectedDotprod: String? = null,
    val phase: ImportPhase = ImportPhase.IDLE,
    val downloadProgress: Int = 0,
    val extractingProgress: Int = 0,
    val error: String? = null
)

private data class FileAnalysisResult(
    val candidateBinaries: List<String>,
    val nnueFile: String?,
    val dotprodFile: String?
)

@HiltViewModel
class EngineManageViewModel @Inject constructor(
    private val engineRepository: EngineRepository,
    private val settingsManager: SettingsManager,
    private val engineManager: EngineManager
) : ViewModel() {

    val engines: StateFlow<List<EngineEntity>> = engineRepository.getAllEngines()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentEngineKey = MutableStateFlow(settingsManager.selectedEngine)
    val currentEngineKey: StateFlow<String> = _currentEngineKey.asStateFlow()

    private val _importState = MutableStateFlow(ImportState())
    val importState: StateFlow<ImportState> = _importState.asStateFlow()

    private val _importSuccess = MutableStateFlow(false)
    val importSuccess: StateFlow<Boolean> = _importSuccess.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private lateinit var appContext: Context
    private var pendingKey: String = ""

    init {
        // 已移除内置引擎同步逻辑
    }

    fun setAppContext(context: Context) {
        appContext = context.applicationContext
    }

    fun selectEngine(key: String) {
        if (key == settingsManager.selectedEngine) return
        viewModelScope.launch {
            settingsManager.selectedEngine = key
            _currentEngineKey.value = key
            val entity = engineRepository.getEngineByKey(key)
            if (entity != null) {
                engineManager.switchEngineWithConfig(entity.toEngineConfig())
            }
        }
    }

    fun deleteEngine(engine: EngineEntity) {
        if (engine.key == settingsManager.selectedEngine) {
            _errorMessage.value = "不能删除当前选中的引擎，请先切换到其他引擎"
            return
        }
        _errorMessage.value = null
        viewModelScope.launch {
            engineRepository.deleteEngine(engine)
            // 删除外部引擎文件
            if (::appContext.isInitialized) {
                val engineDir = File(appContext.filesDir, "${EngineConfig.ENGINE_DIR_EXTERNAL}/${engine.key}")
                engineDir.deleteRecursively()
            }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun renameEngine(engine: EngineEntity, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            engineRepository.updateEngine(engine.copy(name = newName))
        }
    }

    fun updateZipUrl(url: String) {
        _importState.value = _importState.value.copy(zipUrl = url, error = null)
    }

    fun importZipFile(context: Context, uri: Uri) {
        appContext = context.applicationContext
        _importState.value = _importState.value.copy(zipUri = uri, error = null)
    }

    fun importWebViewZip(context: Context, zipFilePath: String) {
        appContext = context.applicationContext
        _importState.value = _importState.value.copy(webViewZipPath = zipFilePath, error = null)
    }

    fun extractFromWebView(name: String?) {
        val state = _importState.value
        if (state.webViewZipPath.isEmpty()) {
            _importState.value = state.copy(error = "WebView 未下载到文件")
            return
        }

        val tempZipFile = File(state.webViewZipPath)

        val engineName = name?.takeIf { it.isNotBlank() }
            ?: guessEngineName(tempZipFile.name)
        val key = generateKey(engineName)
        pendingKey = key

        viewModelScope.launch {
            try {
                _importState.value = state.copy(phase = ImportPhase.EXTRACTING, engineName = engineName, error = null)

                if (!::appContext.isInitialized) {
                    throw Exception("appContext未初始化")
                }
                val engineDir = File(appContext.filesDir, "${EngineConfig.ENGINE_DIR_EXTERNAL}/$key")
                engineDir.mkdirs()

                val extractedFiles = extractArchive(tempZipFile, engineDir)
                tempZipFile.delete()

                processExtractedFiles(extractedFiles, engineDir)

            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                Log.e("EngineImport", "解压失败: $msg", e)
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.IDLE,
                    error = "解压失败: $msg"
                )
                cleanupOnError()
            }
        }
    }

    fun selectBinary(binaryName: String) {
        _importState.value = _importState.value.copy(selectedBinary = binaryName)
    }

    fun extractFromUri(name: String?) {
        val state = _importState.value
        if (state.zipUri == null) {
            _importState.value = state.copy(error = "请先选择 ZIP 文件")
            return
        }

        val engineName = name?.takeIf { it.isNotBlank() }
            ?: guessEngineName(state.zipUri?.lastPathSegment ?: "engine")
        val key = generateKey(engineName)
        pendingKey = key

        viewModelScope.launch {
            try {
                _importState.value = state.copy(phase = ImportPhase.EXTRACTING, engineName = engineName, error = null)

                if (!::appContext.isInitialized) {
                    throw Exception("appContext未初始化")
                }
                val tempZipFile = File(appContext.cacheDir, "engine_import_$key.zip")
                appContext.contentResolver.openInputStream(state.zipUri!!)?.use { input ->
                    tempZipFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw Exception("无法打开压缩文件")

                val engineDir = File(appContext.filesDir, "${EngineConfig.ENGINE_DIR_EXTERNAL}/$key")
                engineDir.mkdirs()

                val extractedFiles = extractArchive(tempZipFile, engineDir)
                tempZipFile.delete()

                processExtractedFiles(extractedFiles, engineDir)

            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.IDLE,
                    error = "解压失败: $msg"
                )
                cleanupOnError()
            }
        }
    }

    private fun processExtractedFiles(extractedFiles: List<ExtractedFileInfo>, engineDir: File) {
        val analysis = analyzeExtractedFiles(extractedFiles)

        if (analysis.candidateBinaries.isEmpty()) {
            _importState.value = _importState.value.copy(
                phase = ImportPhase.IDLE,
                error = "压缩包中未找到引擎二进制文件（无扩展名的可执行文件）"
            )
            engineDir.deleteRecursively()
            return
        }

        if (analysis.candidateBinaries.size == 1) {
            val binary = analysis.candidateBinaries.first()
            _importState.value = _importState.value.copy(
                phase = ImportPhase.WAITING_CONFIRM,
                extractedFiles = extractedFiles,
                candidateBinaries = analysis.candidateBinaries,
                selectedBinary = binary,
                detectedNnue = analysis.nnueFile,
                detectedDotprod = analysis.dotprodFile
            )
            confirmImport()
            return
        }

        val preSelected = analysis.candidateBinaries.firstOrNull {
            !it.lowercase().contains("dotprod")
        } ?: analysis.candidateBinaries.first()

        _importState.value = _importState.value.copy(
            phase = ImportPhase.WAITING_CONFIRM,
            extractedFiles = extractedFiles,
            candidateBinaries = analysis.candidateBinaries,
            selectedBinary = preSelected,
            detectedNnue = analysis.nnueFile,
            detectedDotprod = analysis.dotprodFile
        )
    }

    fun confirmImport() {
        val state = _importState.value
        if (state.selectedBinary == null) {
            _importState.value = state.copy(error = "请选择引擎主程序")
            return
        }

        val key = pendingKey

        viewModelScope.launch {
            try {
                _importState.value = state.copy(phase = ImportPhase.IMPORTING)

                if (!::appContext.isInitialized) {
                    throw Exception("appContext未初始化")
                }
                val engineDir = File(appContext.filesDir, "${EngineConfig.ENGINE_DIR_EXTERNAL}/$key")

                File(engineDir, state.selectedBinary!!).setExecutable(true, false)

                state.detectedDotprod?.let { dotprodName ->
                    File(engineDir, dotprodName).setExecutable(true, false)
                }

                val configFile = state.extractedFiles
                    .firstOrNull { it.type == FileType.CONFIG }
                    ?.name

                val entity = EngineEntity(
                    key = key,
                    name = state.engineName.ifBlank { key.replace("_", " ").trim() }.ifBlank { "外部引擎" },
                    protocol = "ucci",
                    binaryName = state.selectedBinary!!,
                    nnueFileName = state.detectedNnue,
                    libName = "lib$key.so",
                    configFileName = configFile,
                    hasDotprodVariant = state.detectedDotprod != null,
                    binaryNameDotprod = state.detectedDotprod,
                    libNameDotprod = if (state.detectedDotprod != null) "lib${key}_dotprod.so" else null,
                    isBuiltin = false,
                    isActive = true,
                    sortOrder = engines.value.size
                )

                engineRepository.addEngine(entity)
                _importState.value = _importState.value.copy(phase = ImportPhase.COMPLETED)
                _importSuccess.value = true

            } catch (e: Exception) {
                _importState.value = _importState.value.copy(
                    phase = ImportPhase.WAITING_CONFIRM,
                    error = "导入失败: ${e.message}"
                )
            }
        }
    }

    private fun generateKey(name: String): String {
        val baseKey = name.lowercase().replace(Regex("[^a-z0-9]"), "").take(12)
        return if (baseKey.isEmpty()) {
            "engine_" + System.currentTimeMillis() % 10000
        } else {
            baseKey + "_" + System.currentTimeMillis() % 10000
        }
    }

    /** 从文件名或URL猜测引擎名称 */
    private fun guessEngineName(source: String): String {
        // 从路径/URL提取文件名
        val fileName = source.substringAfterLast("/").substringBeforeLast(".")
        // 移除常见后缀如 _v1.0, _android, _arm64 等
        val cleaned = fileName.replace(Regex("_[vV]?[0-9].*"), "")
            .replace(Regex("_(android|arm64|aarch64|linux).*", RegexOption.IGNORE_CASE), "")
        return if (cleaned.length > 2) cleaned else "外部引擎"
    }

    /** 使用 7-Zip 解压任意格式压缩包（ZIP/RAR4/RAR5/7z等） */
    private suspend fun extractArchive(archiveFile: File, targetDir: File): List<ExtractedFileInfo> = withContext(Dispatchers.IO) {

        val files = mutableListOf<ExtractedFileInfo>()
        var randomAccessFile: RandomAccessFile? = null
        var inArchive: IInArchive? = null

        try {
            randomAccessFile = RandomAccessFile(archiveFile, "r")
            val inStream = RandomAccessFileInStream(randomAccessFile)

            // 自动检测格式打开压缩包
            inArchive = SevenZip.openInArchive(null, inStream, object : IArchiveOpenCallback {
                override fun setTotal(files: Long?, bytes: Long?) {}
                override fun setCompleted(files: Long?, bytes: Long?) {}
            })

            val format = inArchive.archiveFormat

            val itemCount = inArchive.numberOfItems

            // 收集所有非目录文件的信息
            val itemInfos = mutableListOf<Pair<Int, String>>() // index -> fileName
            for (i in 0 until itemCount) {
                val isDir = inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean ?: false
                if (isDir) continue

                val path = inArchive.getStringProperty(i, PropID.PATH) ?: continue
                if (path.startsWith(".") || path.contains("/.")) continue

                val name = File(path).name
                val targetFile = File(targetDir, name)
                if (!targetFile.canonicalPath.startsWith(targetDir.canonicalPath)) continue

                itemInfos.add(i to name)
            }

            val totalItems = itemInfos.size
            var extractedCount = 0

            // 逐个提取文件
            for ((index, name) in itemInfos) {
                val targetFile = File(targetDir, name)
                var outStream: FileOutputStream? = null

                try {
                    val result = inArchive.extractSlow(index, object : ISequentialOutStream {
                        override fun write(data: ByteArray): Int {
                            if (outStream == null) {
                                targetFile.parentFile?.mkdirs()
                                outStream = FileOutputStream(targetFile)
                            }
                            outStream!!.write(data)
                            return data.size
                        }
                    })

                    outStream?.close()
                    outStream = null

                    if (result != ExtractOperationResult.OK) {
                        Log.e("EngineImport", "提取失败: $name, result=$result")
                        if (targetFile.exists()) targetFile.delete()
                        continue
                    }

                    files.add(ExtractedFileInfo(
                        name = name,
                        size = targetFile.length(),
                        type = classifyFileType(name)
                    ))


                } catch (e: Exception) {
                    outStream?.close()
                    Log.e("EngineImport", "提取异常: $name - ${e.message}")
                    if (targetFile.exists()) targetFile.delete()
                } finally {
                    outStream?.close()
                }

                extractedCount++
                if (totalItems > 0) {
                    _importState.value = _importState.value.copy(
                        extractingProgress = (extractedCount * 100 / totalItems)
                    )
                }
            }


        } catch (e: Exception) {
            Log.e("EngineImport", "打开压缩包失败: ${e.javaClass.simpleName}: ${e.message}", e)
            throw Exception("无法打开压缩包: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { randomAccessFile?.close() } catch (_: Exception) {}
        }

        return@withContext files
    }

    private fun classifyFileType(fileName: String): FileType {
        val lowerName = fileName.lowercase()
        return when {
            lowerName.endsWith(".nnue") -> FileType.NNUE
            lowerName.endsWith(".txt") || lowerName.endsWith(".json") ||
                lowerName.endsWith(".ini") || lowerName.endsWith(".cfg") -> FileType.CONFIG
            !fileName.contains(".") -> FileType.BINARY_CANDIDATE
            else -> FileType.OTHER
        }
    }

    private fun analyzeExtractedFiles(files: List<ExtractedFileInfo>): FileAnalysisResult {
        val candidates = files.filter { it.type == FileType.BINARY_CANDIDATE }.map { it.name }

        val nnueFile = files.filter { it.type == FileType.NNUE }
            .maxByOrNull { it.size }
            ?.name

        val dotprodFile = candidates.find {
            it.lowercase().contains("dotprod")
        }

        return FileAnalysisResult(
            candidateBinaries = candidates,
            nnueFile = nnueFile,
            dotprodFile = dotprodFile
        )
    }

    private fun cleanupOnError() {
        if (pendingKey.isNotEmpty() && ::appContext.isInitialized) {
            val engineDir = File(appContext.filesDir, "${EngineConfig.ENGINE_DIR_EXTERNAL}/$pendingKey")
            if (engineDir.exists()) engineDir.deleteRecursively()
            val tempZip = File(appContext.cacheDir, "engine_import_$pendingKey.zip")
            if (tempZip.exists()) tempZip.delete()
        }
    }

    fun resetImportState() {
        _importState.value = ImportState()
        _importSuccess.value = false
        pendingKey = ""
    }
}
