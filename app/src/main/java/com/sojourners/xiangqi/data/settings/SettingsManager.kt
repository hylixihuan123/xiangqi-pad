package com.sojourners.xiangqi.data.settings

import android.content.Context
import android.content.SharedPreferences
import com.sojourners.xiangqi.ui.theme.BackgroundConfig
import com.sojourners.xiangqi.ui.theme.SkinConfig
import com.sojourners.xiangqi.ui.theme.UiScheme
import com.sojourners.xiangqi.ui.theme.BuiltInUiSchemes
import com.sojourners.xiangqi.model.LinkScheme
import com.sojourners.xiangqi.model.KeywordGroup
import com.sojourners.xiangqi.ui.game.FloatingBallAction
import com.sojourners.xiangqi.ui.game.FloatingBallBinding
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 应用设置管理器（基于 SharedPreferences）
 */
@Singleton
class SettingsManager @Inject constructor(@ApplicationContext private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)

    private val filesDir = context.filesDir

    // ─── 棋盘设置 ───

    fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    var showHint: Boolean
        get() = prefs.getBoolean("show_hint", true)
        set(value) = prefs.edit().putBoolean("show_hint", value).apply()

    var showStatusBar: Boolean
        get() = prefs.getBoolean("show_status_bar", true)
        set(value) = prefs.edit().putBoolean("show_status_bar", value).apply()

    var enableSound: Boolean
        get() = prefs.getBoolean("enable_sound", true)
        set(value) = prefs.edit().putBoolean("enable_sound", value).apply()

    // ─── 引擎搜索设置 ───

    /** 思考时间(毫秒), 0=不限 */
    var fixedTime: Int
        get() = prefs.getInt("fixed_time", 3000)
        set(value) = prefs.edit().putInt("fixed_time", value).apply()

    /** 搜索深度, 0=不限 */
    var fixedDepth: Int
        get() = prefs.getInt("fixed_depth", 18)
        set(value) = prefs.edit().putInt("fixed_depth", value).apply()

    // ─── UCI 引擎选项 ───

    /** 置换表内存大小(MB) */
    var hashSize: Int
        get() = prefs.getInt("hash_size", 16)
        set(value) = prefs.edit().putInt("hash_size", value).apply()

    /** 搜索线程数 */
    var threads: Int
        get() = prefs.getInt("threads", 1)
        set(value) = prefs.edit().putInt("threads", value).apply()

    /** 多PV分析路数 */
    var multiPV: Int
        get() = prefs.getInt("multi_pv", 1)
        set(value) = prefs.edit().putInt("multi_pv", value).apply()

    /** 是否使用开局库 */
    var enableBook: Boolean
        get() = prefs.getBoolean("enable_book", false)
        set(value) = prefs.edit().putBoolean("enable_book", value).apply()

    /** 脱谱步数：超过此步数后不再使用开局库，改用引擎分析（默认0=不限制，只要开局库有就走） */
    var bookDepth: Int
        get() = prefs.getInt("book_depth", 0)
        set(value) = prefs.edit().putInt("book_depth", value).apply()

    /** 是否启用云库查询 */
    var enableCloudBook: Boolean
        get() = prefs.getBoolean("enable_cloud_book", true)
        set(value) = prefs.edit().putBoolean("enable_cloud_book", value).apply()

    /** 云库服务器地址 */
    var cloudBookUrl: String
        get() = prefs.getString("cloud_book_url", "") ?: ""
        set(value) = prefs.edit().putString("cloud_book_url", value).apply()

    /** 云库查询超时(毫秒) */
    var cloudBookTimeout: Int
        get() = prefs.getInt("cloud_book_timeout", 5000)
        set(value) = prefs.edit().putInt("cloud_book_timeout", value).apply()

    /** 本地开局库文件路径列表 (内部存储路径) */
    var bookPaths: Set<String>
        get() = prefs.getStringSet("book_paths", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("book_paths", value).apply()

    /** 当前选择的开局库路径（单选模式） */
    var selectedBookPath: String
        get() = prefs.getString("selected_book_path", "") ?: ""
        set(value) = prefs.edit().putString("selected_book_path", value).apply()

    // ─── 引擎选择 ───

    /** 引擎棋规: default / chinese / asian / tiantian */
    var engineRule: String
        get() = prefs.getString("engine_rule", "default") ?: "default"
        set(value) = prefs.edit().putString("engine_rule", value).apply()

    /** 当前选择的引擎 key，默认不加载任何引擎 */
    var selectedEngine: String
        get() = prefs.getString("selected_engine", "") ?: ""
        set(value) = prefs.edit().putString("selected_engine", value).apply()

    /** 引擎模式: local / cloud / relay */
    var engineMode: String
        get() = prefs.getString("engine_mode", "local") ?: "local"
        set(value) = prefs.edit().putString("engine_mode", value).apply()

    /** 云引擎服务器地址 */
    var cloudEngineUrl: String
        get() = prefs.getString("cloud_engine_url", "") ?: ""
        set(value) = prefs.edit().putString("cloud_engine_url", value).apply()

    /** 云引擎认证密码 */
    var cloudEngineToken: String
        get() = prefs.getString("cloud_engine_token", "") ?: ""
        set(value) = prefs.edit().putString("cloud_engine_token", value).apply()

    /** 中转服务器地址（固定内置） */
    val relayUrl: String = "wss://your-server.com:8080"

    /** 中转用户ID */
    var relayUserId: String
        get() = prefs.getString("relay_user_id", "") ?: ""
        set(value) = prefs.edit().putString("relay_user_id", value).apply()

    /** 中转密码 */
    var relayPassword: String
        get() = prefs.getString("relay_password", "") ?: ""
        set(value) = prefs.edit().putString("relay_password", value).apply()

    // ─── 皮肤设置 ───

    /** 应用主题风格（0=经典木纹，1=现代简约，2=暗夜专业，3=清新绿意，4=自定义） */
    var appThemeStyle: Int
        get() = prefs.getInt("app_theme_style", 0)
        set(value) = prefs.edit().putInt("app_theme_style", value).apply()

    /** 自定义主色调（仅当 appThemeStyle=4 时使用，格式：#RRGGBB） */
    var customPrimaryColor: String
        get() = prefs.getString("custom_primary_color", "#9B7653") ?: "#9B7653"
        set(value) = prefs.edit().putString("custom_primary_color", value).apply()

    /** 棋盘主题ID（内置1-5，用户100+） */
    var boardThemeId: Int
        get() = prefs.getInt("board_theme_id", 1)
        set(value) = prefs.edit().putInt("board_theme_id", value).apply()

    /** 棋子主题ID（内置1-5，用户100+） */
    var pieceThemeId: Int
        get() = prefs.getInt("piece_theme_id", 1)
        set(value) = prefs.edit().putInt("piece_theme_id", value).apply()

    /** 棋子缩放比例（相对于格子大小的比例，默认0.9，范围0.6~1.1） */
    var pieceScale: Float
        get() = prefs.getFloat("piece_scale", 0.9f)
        set(value) = prefs.edit().putFloat("piece_scale", value.coerceIn(0.6f, 1.4f)).apply()

    /** 棋子X偏移（归一化值，相对于棋子尺寸） */
    var pieceOffsetX: Float
        get() = prefs.getFloat("piece_offset_x", 0f)
        set(value) = prefs.edit().putFloat("piece_offset_x", value).apply()

    /** 棋子Y偏移（归一化值，相对于棋子尺寸） */
    var pieceOffsetY: Float
        get() = prefs.getFloat("piece_offset_y", 0f)
        set(value) = prefs.edit().putFloat("piece_offset_y", value).apply()

    /** 棋盘透明度（0.0~1.0，默认1.0即100%） */
    var boardOpacity: Float
        get() = prefs.getFloat("board_opacity", 1.0f)
        set(value) = prefs.edit().putFloat("board_opacity", value.coerceIn(0f, 1f)).apply()

    /** 棋子透明度（0.0~1.0，默认1.0即100%） */
    var pieceOpacity: Float
        get() = prefs.getFloat("piece_opacity", 1.0f)
        set(value) = prefs.edit().putFloat("piece_opacity", value.coerceIn(0f, 1f)).apply()

    /** 棋盘圆角（0~40，默认16） */
    var boardCornerRadius: Int
        get() = prefs.getInt("board_corner_radius", 16)
        set(value) = prefs.edit().putInt("board_corner_radius", value.coerceIn(0, 40)).apply()

    /** 主界面棋盘缩放比例（默认1.0，范围0.5~1.0） */
    var boardScale: Float
        get() = prefs.getFloat("board_scale", 1.0f)
        set(value) = prefs.edit().putFloat("board_scale", value.coerceIn(0.5f, 1.0f)).apply()

    // ─── 悬浮球设置 ───

    /** 悬浮窗显示模式：0=圆形, 1=矩形, 2=关闭（默认关闭） */
    var floatingBallMode: Int
        get() = prefs.getInt("floating_ball_mode", 2)
        set(value) = prefs.edit().putInt("floating_ball_mode", value.coerceIn(0, 2)).apply()

    /** 是否显示主界面悬浮球（默认显示） */
    var showFloatingBall: Boolean
        get() = prefs.getBoolean("show_floating_ball", true)
        set(value) = prefs.edit().putBoolean("show_floating_ball", value).apply()

    /** 悬浮球 5 个槽位的动作绑定（JSON，默认开局/上一步/自动播放/下一步/终局） */
    var floatingBallBindings: List<FloatingBallBinding>
        get() = parseFloatingBallBindings(prefs.getString("floating_ball_bindings", null))
        set(value) = prefs.edit().putString("floating_ball_bindings", serializeFloatingBallBindings(value)).apply()

    /** 悬浮球在屏幕上的 X 偏移（px，默认贴近右边） */
    var floatingBallX: Float
        get() = prefs.getFloat("floating_ball_x", -1f)
        set(value) = prefs.edit().putFloat("floating_ball_x", value).apply()

    /** 悬浮球在屏幕上的 Y 偏移（px，默认贴近顶部） */
    var floatingBallY: Float
        get() = prefs.getFloat("floating_ball_y", -1f)
        set(value) = prefs.edit().putFloat("floating_ball_y", value).apply()

    /** 自动播放间隔（毫秒，默认800，范围200~5000） */
    var autoPlayInterval: Int
        get() = prefs.getInt("auto_play_interval", 800).coerceIn(200, 5000)
        set(value) = prefs.edit().putInt("auto_play_interval", value.coerceIn(200, 5000)).apply()

    /** 解析悬浮球绑定 JSON；非法或缺失时回退到默认绑定。 */
    private fun parseFloatingBallBindings(json: String?): List<FloatingBallBinding> {
        if (json.isNullOrBlank()) return FloatingBallBinding.DEFAULT
        return try {
            val arr = JSONArray(json)
            val list = mutableListOf<FloatingBallBinding>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    FloatingBallBinding(
                        slot = obj.getInt("slot"),
                        actionKey = obj.optString("actionKey", FloatingBallAction.AUTO_PLAY.key),
                        locked = obj.optBoolean("locked", false),
                    )
                )
            }
            // 保证槽位齐全且顺序正确；缺失槽位补默认动作
            val result = (0 until FloatingBallBinding.SLOT_COUNT).map { slot ->
                list.firstOrNull { it.slot == slot }
                    ?: FloatingBallBinding.DEFAULT.first { it.slot == slot }
            }
            result
        } catch (e: Exception) {
            FloatingBallBinding.DEFAULT
        }
    }

    /** 序列化悬浮球绑定为 JSON。 */
    private fun serializeFloatingBallBindings(list: List<FloatingBallBinding>): String {
        val arr = JSONArray()
        for (b in list) {
            val obj = JSONObject()
            obj.put("slot", b.slot)
            obj.put("actionKey", b.actionKey)
            obj.put("locked", b.locked)
            arr.put(obj)
        }
        return arr.toString()
    }

    /** 用户棋盘皮肤列表（JSON格式） */
    var userBoardSkins: List<SkinConfig>
        get() {
            val json = prefs.getString("user_board_skins", "[]") ?: "[]"
            return parseSkinList(json)
        }
        set(value) {
            prefs.edit().putString("user_board_skins", serializeSkinList(value)).apply()
        }

    /** 用户棋子皮肤列表（JSON格式） */
    var userPieceSkins: List<SkinConfig>
        get() {
            val json = prefs.getString("user_piece_skins", "[]") ?: "[]"
            return parseSkinList(json)
        }
        set(value) {
            prefs.edit().putString("user_piece_skins", serializeSkinList(value)).apply()
        }

    /** 下一个用户棋盘皮肤ID（从100开始） */
    var nextUserBoardId: Int
        get() = prefs.getInt("next_user_board_id", 100)
        set(value) = prefs.edit().putInt("next_user_board_id", value).apply()

    /** 下一个用户棋子皮肤ID（从100开始） */
    var nextUserPieceId: Int
        get() = prefs.getInt("next_user_piece_id", 100)
        set(value) = prefs.edit().putInt("next_user_piece_id", value).apply()

    /** 获取皮肤存储目录 */
    fun getSkinDir(): java.io.File = java.io.File(filesDir, "skins")

    // ─── 背景设置 ───

    /** 当前背景ID（内置1-13，用户200+），默认13为竹林景 */
    var backgroundId: Int
        get() = prefs.getInt("background_id", 13)
        set(value) = prefs.edit().putInt("background_id", value).apply()

    /** 背景透明度（0.0~1.0，默认1.0即100%） */
    var backgroundOpacity: Float
        get() = prefs.getFloat("background_opacity", 1.0f)
        set(value) = prefs.edit().putFloat("background_opacity", value.coerceIn(0f, 1f)).apply()

    /** 顶栏透明度（0.0~1.0，默认0即0%） */
    var topBarOpacity: Float
        get() = prefs.getFloat("top_bar_opacity", 0f)
        set(value) = prefs.edit().putFloat("top_bar_opacity", value.coerceIn(0f, 1f)).apply()

    /** 底栏透明度（0.0~1.0，默认0即0%） */
    var bottomBarOpacity: Float
        get() = prefs.getFloat("bottom_bar_opacity", 0f)
        set(value) = prefs.edit().putFloat("bottom_bar_opacity", value.coerceIn(0f, 1f)).apply()

    /** 信息面板透明度（0.0~1.0，默认0即0%） */
    var infoPanelOpacity: Float
        get() = prefs.getFloat("info_panel_opacity", 0f)
        set(value) = prefs.edit().putFloat("info_panel_opacity", value.coerceIn(0f, 1f)).apply()

    /** 面板字体颜色（默认黑色） */
    var panelFontColor: Long
        get() = prefs.getLong("panel_font_color", 0xFF000000L)
        set(value) = prefs.edit().putLong("panel_font_color", value).apply()

    /** 红棋推荐箭头颜色 */
    var redArrowColor: Int
        get() = prefs.getInt("red_arrow_color", 0xFFE05540.toInt())
        set(value) = prefs.edit().putInt("red_arrow_color", value).apply()

    /** 黑棋推荐箭头颜色 */
    var blackArrowColor: Int
        get() = prefs.getInt("black_arrow_color", 0xFF4088CC.toInt())
        set(value) = prefs.edit().putInt("black_arrow_color", value).apply()

    /** 推荐箭头透明度 */
    var arrowOpacity: Float
        get() = prefs.getFloat("arrow_opacity", 0.55f)
        set(value) = prefs.edit().putFloat("arrow_opacity", value.coerceIn(0f, 1f)).apply()

    /** 着法提示颜色 */
    var moveHighlightColor: Int
        get() = prefs.getInt("move_highlight_color", 0xFF2E7D32.toInt())
        set(value) = prefs.edit().putInt("move_highlight_color", value).apply()

    /** 用户自定义背景列表（JSON格式） */
    var userBackgrounds: List<BackgroundConfig>
        get() {
            val json = prefs.getString("user_backgrounds", "[]") ?: "[]"
            return parseBackgroundList(json)
        }
        set(value) {
            prefs.edit().putString("user_backgrounds", serializeBackgroundList(value)).apply()
        }

    /** 下一个用户背景ID（从200开始） */
    var nextUserBackgroundId: Int
        get() = prefs.getInt("next_user_background_id", 200)
        set(value) = prefs.edit().putInt("next_user_background_id", value).apply()

    /** 获取背景存储目录 */
    fun getBackgroundDir(): java.io.File = java.io.File(filesDir, "backgrounds")

    /** 解析JSON背景列表 */
    private fun parseBackgroundList(json: String): List<BackgroundConfig> {
        val arr = JSONArray(json)
        val list = mutableListOf<BackgroundConfig>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(BackgroundConfig(
                id = obj.getInt("id"),
                name = obj.getString("name"),
                isUserBackground = true,
                path = obj.getString("path")
            ))
        }
        return list
    }

    /** 序列化背景列表为JSON */
    private fun serializeBackgroundList(list: List<BackgroundConfig>): String {
        val arr = JSONArray()
        list.forEach { bg ->
            val obj = JSONObject()
            obj.put("id", bg.id)
            obj.put("name", bg.name)
            obj.put("path", bg.path)
            arr.put(obj)
        }
        return arr.toString()
    }

    /** 解析JSON皮肤列表 */
    private fun parseSkinList(json: String): List<SkinConfig> {
        val arr = JSONArray(json)
        val list = mutableListOf<SkinConfig>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(SkinConfig(
                id = obj.getInt("id"),
                name = obj.getString("name"),
                boardWidth = obj.optInt("boardWidth", 0),
                boardHeight = obj.optInt("boardHeight", 0),
                pieceSize = obj.optInt("pieceSize", 80),
                isUserSkin = true,
                path = obj.getString("path"),
                calibX1 = obj.optDouble("calibX1", 0.06).toFloat(),
                calibY1 = obj.optDouble("calibY1", 0.05).toFloat(),
                calibX2 = obj.optDouble("calibX2", 0.94).toFloat(),
                calibY2 = obj.optDouble("calibY2", 0.95).toFloat(),
                pieceOffsetX = obj.optDouble("pieceOffsetX", 0.0).toFloat(),
                pieceOffsetY = obj.optDouble("pieceOffsetY", 0.0).toFloat()
            ))
        }
        return list
    }

    /** 序列化皮肤列表为JSON */
    private fun serializeSkinList(list: List<SkinConfig>): String {
        val arr = JSONArray()
        list.forEach { skin ->
            val obj = JSONObject()
            obj.put("id", skin.id)
            obj.put("name", skin.name)
            obj.put("boardWidth", skin.boardWidth)
            obj.put("boardHeight", skin.boardHeight)
            obj.put("pieceSize", skin.pieceSize)
            obj.put("path", skin.path)
            obj.put("calibX1", skin.calibX1)
            obj.put("calibY1", skin.calibY1)
            obj.put("calibX2", skin.calibX2)
            obj.put("calibY2", skin.calibY2)
            obj.put("pieceOffsetX", skin.pieceOffsetX)
            obj.put("pieceOffsetY", skin.pieceOffsetY)
            arr.put(obj)
        }
        return arr.toString()
    }

    // ─── UI方案设置 ───

    /** UI方案列表（内置方案 + 用户自定义方案） */
    val uiSchemes: List<UiScheme>
        get() {
            val builtin = BuiltInUiSchemes.SCHEMES
            val json = prefs.getString("user_ui_schemes", "[]") ?: "[]"
            val userSchemes = parseUiSchemeList(json)
            return builtin + userSchemes
        }

    /** 用户自定义UI方案列表（仅用户创建的方案） */
    var userUiSchemes: List<UiScheme>
        get() {
            val json = prefs.getString("user_ui_schemes", "[]") ?: "[]"
            return parseUiSchemeList(json)
        }
        set(value) {
            prefs.edit().putString("user_ui_schemes", serializeUiSchemeList(value)).apply()
        }

    /** 当前使用的方案ID */
    var currentUiSchemeId: Int
        get() = prefs.getInt("current_ui_scheme_id", 1)  // 默认方案ID=1
        set(value) = prefs.edit().putInt("current_ui_scheme_id", value).apply()

    /** 下一个用户自定义方案ID（从100开始） */
    var nextUiSchemeId: Int
        get() = prefs.getInt("next_ui_scheme_id", 100)
        set(value) = prefs.edit().putInt("next_ui_scheme_id", value).apply()

    /** 解析JSON UI方案列表 */
    private fun parseUiSchemeList(json: String): List<UiScheme> {
        val arr = JSONArray(json)
        val list = mutableListOf<UiScheme>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(UiScheme(
                id = obj.getInt("id"),
                name = obj.getString("name"),
                isBuiltin = false,
                appThemeStyle = obj.getInt("appThemeStyle"),
                customPrimaryColor = obj.optString("customPrimaryColor", "#9B7653"),
                boardThemeId = obj.getInt("boardThemeId"),
                pieceThemeId = obj.getInt("pieceThemeId"),
                pieceScale = obj.optDouble("pieceScale", 0.9).toFloat(),
                pieceOffsetX = obj.optDouble("pieceOffsetX", 0.0).toFloat(),
                pieceOffsetY = obj.optDouble("pieceOffsetY", 0.0).toFloat(),
                boardScale = obj.optDouble("boardScale", 1.0).toFloat(),
                boardOpacity = obj.optDouble("boardOpacity", 1.0).toFloat(),
                pieceOpacity = obj.optDouble("pieceOpacity", 1.0).toFloat(),
                boardCornerRadius = obj.optInt("boardCornerRadius", 16),
                backgroundId = obj.getInt("backgroundId"),
                backgroundOpacity = obj.optDouble("backgroundOpacity", 0.7).toFloat(),
                topBarOpacity = obj.optDouble("topBarOpacity", 0.0).toFloat(),
                bottomBarOpacity = obj.optDouble("bottomBarOpacity", 0.0).toFloat(),
                infoPanelOpacity = obj.optDouble("infoPanelOpacity", 0.0).toFloat(),
                panelFontColor = obj.optLong("panelFontColor", 0xFF000000L)
            ))
        }
        return list
    }

    /** 序列化UI方案列表为JSON */
    private fun serializeUiSchemeList(list: List<UiScheme>): String {
        val arr = JSONArray()
        list.forEach { scheme ->
            val obj = JSONObject()
            obj.put("id", scheme.id)
            obj.put("name", scheme.name)
            obj.put("appThemeStyle", scheme.appThemeStyle)
            obj.put("customPrimaryColor", scheme.customPrimaryColor)
            obj.put("boardThemeId", scheme.boardThemeId)
            obj.put("pieceThemeId", scheme.pieceThemeId)
            obj.put("pieceScale", scheme.pieceScale)
            obj.put("pieceOffsetX", scheme.pieceOffsetX)
            obj.put("pieceOffsetY", scheme.pieceOffsetY)
            obj.put("boardScale", scheme.boardScale)
            obj.put("boardOpacity", scheme.boardOpacity)
            obj.put("pieceOpacity", scheme.pieceOpacity)
            obj.put("boardCornerRadius", scheme.boardCornerRadius)
            obj.put("backgroundId", scheme.backgroundId)
            obj.put("backgroundOpacity", scheme.backgroundOpacity)
            obj.put("topBarOpacity", scheme.topBarOpacity)
            obj.put("bottomBarOpacity", scheme.bottomBarOpacity)
            obj.put("infoPanelOpacity", scheme.infoPanelOpacity)
            obj.put("panelFontColor", scheme.panelFontColor)
            arr.put(obj)
        }
        return arr.toString()
    }

    // ─── VIP设置 ───

    /** VIP过期时间（毫秒时间戳，0表示未购买） */
    var vipExpireTime: Long
        get() = prefs.getLong("vip_expire_time", 0L)
        set(value) = prefs.edit().putLong("vip_expire_time", value).apply()

    /** VIP订单ID（用于查询支付状态） */
    var vipOrderId: String
        get() = prefs.getString("vip_order_id", "") ?: ""
        set(value) = prefs.edit().putString("vip_order_id", value).apply()

    /** 是否是永久VIP */
    val isForeverVip: Boolean
        get() = vipExpireTime == Long.MAX_VALUE

    /** 当前是否是VIP */
    val isVip: Boolean
        get() = vipExpireTime > System.currentTimeMillis()

    // ─── 账号设置 ───

    /** 登录用户名 */
    var loginUsername: String
        get() = prefs.getString("login_username", "") ?: ""
        set(value) = prefs.edit().putString("login_username", value).apply()

    /** 是否已登录 */
    var isLoggedIn: Boolean
        get() = prefs.getBoolean("is_logged_in", false)
        set(value) = prefs.edit().putBoolean("is_logged_in", value).apply()

    /** 登录密码（本地保存，用于自动登录） */
    var loginPassword: String
        get() = prefs.getString("login_password", "") ?: ""
        set(value) = prefs.edit().putString("login_password", value).apply()

    /** 自动登录开关 */
    var autoLoginEnabled: Boolean
        get() = prefs.getBoolean("auto_login_enabled", true)
        set(value) = prefs.edit().putBoolean("auto_login_enabled", value).apply()

    // ─── 生成 UCI 引擎选项映射 ───

    fun getEngineOptions(): Map<String, String> = mapOf(
        "Hash" to hashSize.toString(),
        "Threads" to threads.toString(),
        "MultiPV" to multiPV.toString()
    )

    // ─── 连线方案设置 ───

    /** 连线方案列表（内置方案 + 用户自定义方案） */
    val linkSchemes: List<LinkScheme>
        get() {
            val json = prefs.getString("user_link_schemes", "[]") ?: "[]"
            val userSchemes = parseLinkSchemeList(json)
            // 始终包含内置方案（ID=1），放在列表最前
            return listOf(LinkScheme.DEFAULT) + userSchemes.filter { it.id != 1 }
        }

    /** 用户自定义连线方案列表（仅用户创建的方案） */
    var userLinkSchemes: List<LinkScheme>
        get() {
            val json = prefs.getString("user_link_schemes", "[]") ?: "[]"
            return parseLinkSchemeList(json)
        }
        set(value) {
            prefs.edit().putString("user_link_schemes", serializeLinkSchemeList(value)).apply()
        }

    /** 当前使用的连线方案ID */
    var currentLinkSchemeId: Int
        get() = prefs.getInt("current_link_scheme_id", 1)  // 默认方案ID=1
        set(value) = prefs.edit().putInt("current_link_scheme_id", value).apply()

    /** 获取当前连线方案 */
    val currentLinkScheme: LinkScheme
        get() = linkSchemes.find { it.id == currentLinkSchemeId } ?: LinkScheme.DEFAULT

    /** 下一个用户自定义连线方案ID（从100开始） */
    var nextLinkSchemeId: Int
        get() = prefs.getInt("next_link_scheme_id", 100)
        set(value) = prefs.edit().putInt("next_link_scheme_id", value).apply()

    /** 自动续盘开关（默认开启），关闭后不进行关键词检测 */
    var autoContinue: Boolean
        get() = prefs.getBoolean("auto_continue", true)
        set(value) = prefs.edit().putBoolean("auto_continue", value).apply()

    /** 自动保存棋谱到收藏夹开关（默认关闭），连线新局时自动保存上一局棋谱 */
    var autoSaveToFavorite: Boolean
        get() = prefs.getBoolean("auto_save_to_favorite", false)
        set(value) = prefs.edit().putBoolean("auto_save_to_favorite", value).apply()

    /** 解析JSON连线方案列表 */
    private fun parseLinkSchemeList(json: String): List<LinkScheme> {
        val arr = JSONArray(json)
        val list = mutableListOf<LinkScheme>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val groupsArr = obj.getJSONArray("groups")
            val groups = mutableListOf<KeywordGroup>()
            for (j in 0 until groupsArr.length()) {
                val groupObj = groupsArr.getJSONObject(j)
                val keywordsArr = groupObj.getJSONArray("keywords")
                val keywords = mutableListOf<String>()
                for (k in 0 until keywordsArr.length()) {
                    keywords.add(keywordsArr.getString(k))
                }
                groups.add(KeywordGroup(keywords, groupObj.getInt("priority")))
            }
            list.add(LinkScheme(
                id = obj.getInt("id"),
                name = obj.getString("name"),
                isBuiltin = obj.optBoolean("isBuiltin", false),
                groups = groups
            ))
        }
        return list
    }

    /** 序列化连线方案列表为JSON */
    private fun serializeLinkSchemeList(list: List<LinkScheme>): String {
        val arr = JSONArray()
        list.forEach { scheme ->
            val obj = JSONObject()
            obj.put("id", scheme.id)
            obj.put("name", scheme.name)
            obj.put("isBuiltin", scheme.isBuiltin)
            val groupsArr = JSONArray()
            scheme.groups.forEach { group ->
                val groupObj = JSONObject()
                val keywordsArr = JSONArray()
                group.keywords.forEach { keywordsArr.put(it) }
                groupObj.put("keywords", keywordsArr)
                groupObj.put("priority", group.priority)
                groupsArr.put(groupObj)
            }
            obj.put("groups", groupsArr)
            arr.put(obj)
        }
        return arr.toString()
    }

    // ═══ 游戏状态保存（中途退出恢复）═══

    /** 保存的棋盘状态（FEN格式） */
    var savedGameFen: String
        get() = prefs.getString("saved_game_fen", "") ?: ""
        set(value) = prefs.edit().putString("saved_game_fen", value).apply()

    /** 保存的走棋历史（UCCI格式，逗号分隔） */
    var savedGameMoves: String
        get() = prefs.getString("saved_game_moves", "") ?: ""
        set(value) = prefs.edit().putString("saved_game_moves", value).apply()

    /** 保存的回合状态（红方回合） */
    var savedGameRedGo: Boolean
        get() = prefs.getBoolean("saved_game_red_go", true)
        set(value) = prefs.edit().putBoolean("saved_game_red_go", value).apply()

    /** 保存时间（毫秒，用于判断是否过期） */
    var savedGameTime: Long
        get() = prefs.getLong("saved_game_time", 0)
        set(value) = prefs.edit().putLong("saved_game_time", value).apply()

    /** 清除保存的游戏状态 */
    fun clearSavedGame() {
        prefs.edit()
            .remove("saved_game_fen")
            .remove("saved_game_moves")
            .remove("saved_game_red_go")
            .remove("saved_game_time")
            .apply()
    }

    /** 导出用户UI方案数据到文件 */
    fun exportUserUiSchemesToFile(): String {
        val json = prefs.getString("user_ui_schemes", "[]") ?: "[]"
        // 写到 externalFilesDir（/sdcard/Android/data/com.sojourners.xiangqi/files/），
        // 这样 adb shell 在不需 root 的情况下也能直接读取
        val dir = context.getExternalFilesDir(null) ?: filesDir
        val file = java.io.File(dir, "user_ui_schemes_export.json")
        file.writeText(json)
        return file.absolutePath
    }
}
