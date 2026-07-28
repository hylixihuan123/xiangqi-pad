package com.sojourners.xiangqi.ui.manual

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sojourners.xiangqi.data.XqfImporter
import com.sojourners.xiangqi.data.local.entity.GameRecordEntity
import com.sojourners.xiangqi.data.repository.GameRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale
import javax.inject.Inject

data class SubCategory(
    val name: String,
    val fullPath: String,
    val count: Int
)

data class ManualBrowseState(
    val currentPath: String = "",
    val pathSegments: List<String> = emptyList(),
    val subCategories: List<SubCategory> = emptyList(),
    val records: List<GameRecordEntity> = emptyList(),
    val isImporting: Boolean = false,
    val importProgress: String = ""
)

@HiltViewModel
class ManualListViewModel @Inject constructor(
    private val application: Application,
    private val gameRepository: GameRepository
) : ViewModel() {

    companion object { private const val TAG = "ManualListVM" }

    private val _state = MutableStateFlow(ManualBrowseState())
    val state: StateFlow<ManualBrowseState> = _state.asStateFlow()

    private val chineseCollator = Collator.getInstance(Locale.CHINESE)

    // 目录位置保存
    private val positionSp = application.getSharedPreferences("manual_directory", android.content.Context.MODE_PRIVATE)

    init {
        viewModelScope.launch {
            val count = gameRepository.getRecordCount()
            val needsReimport = count > 0 && gameRepository.hasOldPgnRecords()
            if (count == 0 || needsReimport) {
                if (needsReimport) {
                    gameRepository.deleteOldPgnRecords()
                }
                importXqfAssets()
            } else {
                // 恢复上次保存的目录位置
                val savedPath = positionSp.getString("last_directory", "") ?: ""
                loadDirectory(savedPath)
            }
        }
    }

    fun importXqfAssets() {
        if (_state.value.isImporting) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isImporting = true, importProgress = "正在导入棋谱...")
            try {
                val count = XqfImporter.importAll(application, gameRepository)
                _state.value = _state.value.copy(importProgress = "已导入 $count 个棋谱")
                loadDirectory("")
            } catch (e: Exception) {
                _state.value = _state.value.copy(importProgress = "导入失败: ${e.message}")
            } finally {
                _state.value = _state.value.copy(isImporting = false)
            }
        }
    }

    fun navigateInto(subPath: String) {
        val newPath = if (_state.value.currentPath.isEmpty()) subPath else "${_state.value.currentPath}/$subPath"
        loadDirectory(newPath)
    }

    fun navigateBack() {
        val current = _state.value.currentPath
        val newPath = current.substringBeforeLast("/", "")
        loadDirectory(newPath)
    }

    fun navigateToRoot() {
        loadDirectory("")
    }

    fun openDirectory(path: String) {
        loadDirectory(path)
    }

    private fun loadDirectory(path: String) {
        viewModelScope.launch {
            val prefix = if (path.isEmpty()) "" else path

            // 一次性查询所有相关分类及其棋谱数
            val categoryCounts = if (path.isEmpty()) {
                gameRepository.getAllCategoryCounts()
            } else {
                gameRepository.getCategoryCounts(prefix)
            }

            // 过滤出当前层级的直接子目录
            val directSubs = categoryCounts.mapNotNull { (fullCat, _) ->
                if (path.isEmpty()) {
                    val firstSeg = fullCat.substringBefore("/")
                    if (firstSeg.isNotEmpty()) firstSeg to fullCat else null
                } else {
                    if (fullCat.startsWith("$path/")) {
                        val rest = fullCat.substring(path.length + 1)
                        val nextSeg = rest.substringBefore("/")
                        if (nextSeg.isNotEmpty()) nextSeg to fullCat else null
                    } else null
                }
            }.distinctBy { it.first }

            // 查询当前路径下的棋谱
            val records = if (path.isEmpty()) {
                gameRepository.getRecordsByCategorySync("其他")
            } else {
                gameRepository.getRecordsByCategorySync(path)
            }

            // 统计每个子目录的总棋谱数（含子目录下的）
            val subCategories = directSubs.map { (name, fullPath) ->
                val totalCount = categoryCounts
                    .filter { it.category == fullPath || it.category.startsWith("$fullPath/") }
                    .sumOf { it.cnt }
                SubCategory(
                    name = name,
                    fullPath = fullPath,
                    count = totalCount
                )
            }.sortedWith(compareBy(chineseCollator) { it.name })

            val pathSegments = if (path.isEmpty()) emptyList() else path.split("/")

            _state.value = _state.value.copy(
                currentPath = path,
                pathSegments = pathSegments,
                subCategories = subCategories,
                records = records
            )
            // 保存当前目录位置
            positionSp.edit().putString("last_directory", path).apply()
        }
    }

    fun deleteRecord(record: GameRecordEntity) {
        viewModelScope.launch {
            gameRepository.deleteRecord(record.id)
            // 刷新当前目录
            loadDirectory(_state.value.currentPath)
        }
    }
}
