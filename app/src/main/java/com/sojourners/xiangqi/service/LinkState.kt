package com.sojourners.xiangqi.service

import android.graphics.RectF
import com.sojourners.xiangqi.model.BoardState
import com.sojourners.xiangqi.model.Move
import com.sojourners.xiangqi.model.ThinkData
import com.sojourners.xiangqi.recognition.YoloDetector

/**
 * 连线服务运行时状态
 */
data class LinkState(
    val isRunning: Boolean = false,
    val isConnected: Boolean = false,
    val isManualMode: Boolean = false,
    val isCollapsed: Boolean = false,  // 收起模式：小悬浮球
    val playerIsRed: Boolean = true,
    val boardState: BoardState = BoardState.initial(),
    val moveHistory: List<String> = emptyList(),
    val fenHistory: List<String> = emptyList(),  // 每步棋后的FEN历史（用于棋规检测）
    val moveNames: List<String> = emptyList(),  // 棋谱镜像：红方中文格式（炮二平五），黑方数字格式（炮2平5）
    val thinkData: ThinkData? = null,
    val hintMove: Move? = null,
    val pvMoves: List<Move> = emptyList(),
    val currentPvIndex: Int = 0,
    val multiPvCount: Int = 1,
    val pvText: String = "",
    val recognitionConfidence: Float = 0f,
    val lastDetectedUcci: String = "",
    val captureStatus: String = "未启动",
    val captureAttempts: Int = 0,
    val captureSuccesses: Int = 0,
    val showDebugBoard: Boolean = false,
    val debugBoardScale: Float = 1.0f,  // 小棋盘缩放比例
    val debugBoardScreenRect: RectF? = null,  // 小棋盘在屏幕物理坐标系的矩形（用于YOLO屏蔽）
    val isAutoPlay: Boolean = false,
    val autoCountdown: Int = 0,
    val moveDelaySeconds: Int = 0,  // 走子延时: 0=不延时, 2=延时2秒, -5=随机1-5秒, -10=随机1-10秒, -25=随机1-25秒
    val gameStatus: GameStatus = GameStatus.IDLE,
    val mode: LinkMode = LinkMode.HINT_MODE,
    val lastStableFen: String = "",
    val errorMsg: String? = null,
    val hasAccessibility: Boolean = true,
    val showPieceMarkers: Boolean = false,
    val pieceDetections: List<YoloDetector.Detection> = emptyList(),
    val showHintMarkers: Boolean = false,
    val boardRect: RectF? = null,
    val boardRectTop: Float = 0f,
    val engineTime: Double = 1.0,      // 引擎思考时间（秒），范围0.1-60
    val useRandomTime: Boolean = false,  // 是否使用随机时间（1-5秒）
    val engineDepth: Int = 15,    // 引擎搜索深度，范围1-50
    val selectedEngineKey: String = "iron",  // 当前引擎key（铁子引擎）
    val engineNames: List<String> = emptyList(),  // 所有引擎名称列表（内置+外置）
    val engineKeys: List<String> = emptyList(),   // 所有引擎key列表
    val hasCloudEngine: Boolean = false,          // 是否有云引擎配置
    val bookType: String = "off",  // 开局库类型: "off", "cloud", 或本地库名称
    val bookNames: List<String> = emptyList(),  // 本地库列表
    val overlayAlphaLevel: Int = 4  // 悬浮窗透明度等级: 1=10%, 2=20%, 3=40%, 4=60%（默认60%）
)