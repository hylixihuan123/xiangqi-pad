package com.sojourners.xiangqi.ui.bookeditor

import android.content.Context
import androidx.lifecycle.ViewModel
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.ui.theme.SkinConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

@HiltViewModel
class BoardEditViewModel @Inject constructor(
    private val settingsManager: SettingsManager,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    /** 获取SettingsManager（用于读取皮肤设置） */
    fun getSettingsManager(): SettingsManager = settingsManager

    /** 获取内置棋盘的校准数据（优先SP保存的，其次默认） */
    fun getBuiltinBoardCalib(boardId: Int): SkinConfig {
        val sp = appContext.getSharedPreferences("builtin_board_calib", Context.MODE_PRIVATE)
        if (sp.contains("x1_$boardId")) {
            return SkinConfig(
                id = boardId, name = "", boardWidth = 0, boardHeight = 0,
                calibX1 = sp.getFloat("x1_$boardId", 0.06f),
                calibY1 = sp.getFloat("y1_$boardId", 0.05f),
                calibX2 = sp.getFloat("x2_$boardId", 0.94f),
                calibY2 = sp.getFloat("y2_$boardId", 0.95f)
            )
        }
        return com.sojourners.xiangqi.ui.theme.BuiltInSkins.BOARDS.find { it.id == boardId }
            ?: SkinConfig(0, "", 0, 0)
    }
}
