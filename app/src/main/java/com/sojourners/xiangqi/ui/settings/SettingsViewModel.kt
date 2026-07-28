package com.sojourners.xiangqi.ui.settings

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sojourners.xiangqi.book.BookManager
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.engine.EngineConfig
import com.sojourners.xiangqi.engine.EngineManager
import com.sojourners.xiangqi.engine.EngineState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject

data class SettingsUiState(
    val showHint: Boolean = true,
    val showStatusBar: Boolean = true,
    val enableSound: Boolean = true,
    val fixedTime: String = "3000",
    val fixedDepth: String = "0",
    val hashSize: Int = 128,
    val hashOptions: List<Int> = emptyList(),
    val threads: Int = 1,
    val threadsMax: Int = 8,  // 根据引擎模式动态计算最大值
    val multiPV: Int = 1,
    val enableBook: Boolean = false,
    val bookDepth: Int = 0,  // 脱谱步数（0=不限制）
    val enableCloudBook: Boolean = true,
    val cloudBookUrl: String = "",
    val cloudBookTimeout: String = "5000",
    val bookNames: List<String> = emptyList(),
    val bookPaths: List<String> = emptyList(),
    val selectedEngine: String = "iron",
    val engineOptions: List<EngineConfig> = emptyList(),
    val engineRule: String = "default",  // 引擎棋规: default / chinese / asian / tiantian
    val engineMode: String = "local",
    val cloudEngineUrl: String = "",
    val cloudEngineToken: String = "",
    val cloudConnectionState: String = "", // "" / "connecting" / "connected" / "failed"
    val relayUserId: String = "",
    val relayPassword: String = "",
    val relayConnectionState: String = "",  // "" / "connecting" / "connected" / "failed"
    val relayConnectionMessage: String = "",
    val relayRegisterState: String = "",     // "" / "registering" / "ok" / "fail"
    val relayRegisterMessage: String = "",
    // 主题风格
    val appThemeStyle: Int = 0,
    val customPrimaryColor: String = "#9B7653"
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsManager: SettingsManager,
    private val bookManager: BookManager,
    private val engineManager: EngineManager,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val hashOptions = computeHashOptions()
    private val localMaxThreads = maxOf(1, Runtime.getRuntime().availableProcessors())
    private val cloudMaxThreads = 64

    private fun getThreadsMax(mode: String): Int = if (mode == "local") localMaxThreads else cloudMaxThreads

    private val validHash: Int
        get() = settingsManager.hashSize.let { if (it in hashOptions) it else hashOptions.first() }
    private val validThreads: Int
        get() {
            val max = getThreadsMax(settingsManager.engineMode)
            return settingsManager.threads.coerceIn(1, max)
        }

    private val _uiState = MutableStateFlow(SettingsUiState(
        showHint = settingsManager.showHint,
        showStatusBar = settingsManager.showStatusBar,
        enableSound = settingsManager.enableSound,
        fixedTime = settingsManager.fixedTime.toString(),
        fixedDepth = settingsManager.fixedDepth.toString(),
        hashSize = validHash,
        hashOptions = hashOptions,
        threads = validThreads,
        threadsMax = getThreadsMax(settingsManager.engineMode),
        multiPV = settingsManager.multiPV,
        enableBook = settingsManager.enableBook,
        bookDepth = settingsManager.bookDepth,
        enableCloudBook = settingsManager.enableCloudBook,
        cloudBookUrl = settingsManager.cloudBookUrl,
        cloudBookTimeout = settingsManager.cloudBookTimeout.toString(),
        bookNames = bookManager.getBookNames(),
        bookPaths = bookManager.getBookPaths(),
        selectedEngine = settingsManager.selectedEngine,
        engineRule = settingsManager.engineRule,
        engineMode = settingsManager.engineMode,
        cloudEngineUrl = settingsManager.cloudEngineUrl,
        cloudEngineToken = settingsManager.cloudEngineToken,
        relayUserId = settingsManager.relayUserId,
        relayPassword = settingsManager.relayPassword,
        appThemeStyle = settingsManager.appThemeStyle,
        customPrimaryColor = settingsManager.customPrimaryColor
    ))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private fun computeHashOptions(): List<Int> {
        val standard = listOf(128, 256, 512, 1024, 2048, 4096)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val halfMemoryMB = (memInfo.totalMem / (1024 * 1024) / 2).toInt()
        return standard.filter { it <= minOf(halfMemoryMB, 1024) }
    }

    fun setShowHint(value: Boolean) {
        settingsManager.showHint = value
        _uiState.value = _uiState.value.copy(showHint = value)
    }

    fun setShowStatusBar(value: Boolean) {
        settingsManager.showStatusBar = value
        _uiState.value = _uiState.value.copy(showStatusBar = value)
    }

    fun setEnableSound(value: Boolean) {
        settingsManager.enableSound = value
        _uiState.value = _uiState.value.copy(enableSound = value)
    }

    fun setAppThemeStyle(value: Int) {
        settingsManager.appThemeStyle = value
        _uiState.value = _uiState.value.copy(appThemeStyle = value)
    }

    fun setCustomPrimaryColor(value: String) {
        settingsManager.customPrimaryColor = value
        _uiState.value = _uiState.value.copy(customPrimaryColor = value)
    }

    fun setFixedTime(value: String) {
        // 允许空字符串，方便用户清空后重新输入
        if (value.isEmpty()) {
            _uiState.value = _uiState.value.copy(fixedTime = "")
            return
        }
        val num = value.toIntOrNull() ?: return
        settingsManager.fixedTime = num
        _uiState.value = _uiState.value.copy(fixedTime = value)
    }

    fun setFixedDepth(value: String) {
        // 允许空字符串，方便用户清空后重新输入
        if (value.isEmpty()) {
            _uiState.value = _uiState.value.copy(fixedDepth = "")
            return
        }
        val num = value.toIntOrNull() ?: return
        settingsManager.fixedDepth = num
        _uiState.value = _uiState.value.copy(fixedDepth = value)
    }

    fun setHashSize(value: Int) {
        settingsManager.hashSize = value
        engineManager.setHash(value)
        _uiState.value = _uiState.value.copy(hashSize = value)
    }

    fun setThreads(value: Int) {
        val max = getThreadsMax(_uiState.value.engineMode)
        val validValue = value.coerceIn(1, max)
        settingsManager.threads = validValue
        engineManager.setThreads(validValue)
        _uiState.value = _uiState.value.copy(threads = validValue)
    }

    fun setMultiPV(value: Int) {
        settingsManager.multiPV = value
        engineManager.setMultiPV(value)
        _uiState.value = _uiState.value.copy(multiPV = value)
    }

    fun setEnableBook(value: Boolean) {
        settingsManager.enableBook = value
        _uiState.value = _uiState.value.copy(enableBook = value)
    }

    fun setBookDepth(value: Int) {
        settingsManager.bookDepth = value
        _uiState.value = _uiState.value.copy(bookDepth = value)
    }

    fun setEnableCloudBook(value: Boolean) {
        settingsManager.enableCloudBook = value
        _uiState.value = _uiState.value.copy(enableCloudBook = value)
    }

    fun setCloudBookUrl(value: String) {
        settingsManager.cloudBookUrl = value
        _uiState.value = _uiState.value.copy(cloudBookUrl = value)
    }

    fun setCloudBookTimeout(value: String) {
        val num = value.toIntOrNull() ?: return
        settingsManager.cloudBookTimeout = num
        _uiState.value = _uiState.value.copy(cloudBookTimeout = value)
    }

    // ─── 引擎选择 ───

    fun setSelectedEngine(key: String) {
        if (key == settingsManager.selectedEngine) return
        settingsManager.selectedEngine = key
        _uiState.value = _uiState.value.copy(selectedEngine = key)
        // 已移除内置引擎查找，引擎切换由 EngineModule/EngineManageViewModel 处理
    }

    fun setEngineRule(rule: String) {
        settingsManager.engineRule = rule
        _uiState.value = _uiState.value.copy(engineRule = rule)
    }

    // ─── 云引擎 ───

    fun setEngineMode(mode: String) {
        settingsManager.engineMode = mode
        val newMax = getThreadsMax(mode)
        val validThreads = _uiState.value.threads.coerceIn(1, newMax)
        settingsManager.threads = validThreads
        _uiState.value = _uiState.value.copy(
            engineMode = mode,
            threadsMax = newMax,
            threads = validThreads
        )
        viewModelScope.launch {
            when (mode) {
                "cloud" -> {
                    val url = settingsManager.cloudEngineUrl
                    val token = settingsManager.cloudEngineToken
                    if (url.isNotEmpty() && token.isNotEmpty()) {
                        engineManager.switchToCloud(url, token)
                    }
                }
                "relay" -> {
                    val userId = settingsManager.relayUserId
                    val password = settingsManager.relayPassword
                    if (userId.isNotEmpty() && password.isNotEmpty()) {
                        val relayWsUrl = buildRelayClientUrl(userId, password)
                        engineManager.switchToCloud(relayWsUrl, password)
                    }
                }
                else -> {
                    engineManager.switchToLocal()
                }
            }
        }
    }

    fun setCloudEngineUrl(value: String) {
        settingsManager.cloudEngineUrl = value
        _uiState.value = _uiState.value.copy(cloudEngineUrl = value)
    }

    fun setCloudEngineToken(value: String) {
        settingsManager.cloudEngineToken = value
        _uiState.value = _uiState.value.copy(cloudEngineToken = value)
    }

    // ─── 中转模式 ───

    fun setRelayPassword(value: String) {
        settingsManager.relayPassword = value
        _uiState.value = _uiState.value.copy(relayPassword = value)
    }

    fun registerRelayUser() {
        val password = settingsManager.relayPassword
        if (password.isEmpty()) {
            _uiState.value = _uiState.value.copy(relayRegisterState = "fail", relayRegisterMessage = "请输入密码")
            return
        }
        if (password.length < 6) {
            _uiState.value = _uiState.value.copy(relayRegisterState = "fail", relayRegisterMessage = "密码至少6个字符")
            return
        }
        val deviceId = getDeviceId()
        _uiState.value = _uiState.value.copy(relayRegisterState = "registering")
        val registerUrl = settingsManager.relayUrl.trimEnd('/') + "/register?deviceId=" + deviceId + "&password=" + password
        doRegister(registerUrl) { success, message, userId ->
            if (success && userId != null) {
                settingsManager.relayUserId = userId
                settingsManager.relayPassword = password
            }
            _uiState.value = _uiState.value.copy(
                relayRegisterState = if (success) "ok" else "fail",
                relayRegisterMessage = message ?: if (success) "注册成功" else "注册失败",
                relayUserId = userId ?: settingsManager.relayUserId
            )
        }
    }

    private fun getDeviceId(): String {
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
    }

    private var registerResultReceived = false

    private fun doRegister(url: String, onResult: (Boolean, String?, String?) -> Unit) {
        registerResultReceived = false
        val builder = okhttp3.OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)

        if (url.startsWith("wss://")) {
            try {
                val trustAllCerts = arrayOf<javax.net.ssl.TrustManager>(object : javax.net.ssl.X509TrustManager {
                    override fun checkClientTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) {}
                    override fun checkServerTrusted(chain: Array<out java.security.cert.X509Certificate>?, authType: String?) {}
                    override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = arrayOf()
                })
                val sslContext = javax.net.ssl.SSLContext.getInstance("TLS")
                sslContext.init(null, trustAllCerts, java.security.SecureRandom())
                builder.sslSocketFactory(sslContext.socketFactory, trustAllCerts[0] as javax.net.ssl.X509TrustManager)
                builder.hostnameVerifier { _, _ -> true }
            } catch (_: Exception) {}
        }

        val client = builder.build()
        val request = okhttp3.Request.Builder().url(url).build()
        client.newWebSocket(request, object : okhttp3.WebSocketListener() {
            override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
            }
            override fun onMessage(webSocket: okhttp3.WebSocket, text: String) {
                registerResultReceived = true
                try {
                    val json = org.json.JSONObject(text)
                    val result = json.optString("result", "")
                    val message = json.optString("message", "")
                    val userId = json.optString("user_id", null)
                    onResult(result == "ok", message, userId)
                } catch (e: Exception) {
                    onResult(false, e.message, null)
                }
            }
            override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
            override fun onClosed(webSocket: okhttp3.WebSocket, code: Int, reason: String) {
                if (!registerResultReceived) {
                    onResult(false, "服务器关闭连接未返回结果", null)
                }
            }
            override fun onFailure(webSocket: okhttp3.WebSocket, t: Throwable, response: okhttp3.Response?) {
                android.util.Log.e("Register", "连接失败: ${t.message}", t)
                if (!registerResultReceived) {
                    onResult(false, "连接失败: ${t.message}", null)
                }
            }
        })
    }

    fun testRelayConnection() {
        // 使用VIP账号的手机号和密码
        val userId = settingsManager.loginUsername  // 手机号
        val password = settingsManager.loginPassword

        if (userId.isEmpty()) {
            _uiState.value = _uiState.value.copy(
                relayConnectionState = "failed",
                relayConnectionMessage = "请先登录账号"
            )
            return
        }
        if (password.isEmpty()) {
            _uiState.value = _uiState.value.copy(
                relayConnectionState = "failed",
                relayConnectionMessage = "请先登录账号"
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            relayConnectionState = "connecting",
            relayConnectionMessage = ""
        )
        viewModelScope.launch {
            try {
                val relayWsUrl = buildRelayClientUrl(userId, password)
                val result = engineManager.switchToCloud(relayWsUrl, password)
                val initResult = engineManager.initialize()
                if (initResult.isSuccess) {
                    _uiState.value = _uiState.value.copy(
                        relayConnectionState = "connected",
                        relayConnectionMessage = ""
                    )
                    engineManager.quit()
                } else {
                    _uiState.value = _uiState.value.copy(
                        relayConnectionState = "failed",
                        relayConnectionMessage = initResult.exceptionOrNull()?.message ?: "引擎初始化失败"
                    )
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    relayConnectionState = "failed",
                    relayConnectionMessage = e.message ?: "连接失败"
                )
            }
        }
    }

    private fun buildRelayClientUrl(userId: String, password: String): String {
        val base = settingsManager.relayUrl.trimEnd('/')
        return "$base/client?userId=$userId&password=$password"
    }

    fun testCloudConnection() {
        val url = settingsManager.cloudEngineUrl
        val token = settingsManager.cloudEngineToken
        if (url.isEmpty() || token.isEmpty()) {
            _uiState.value = _uiState.value.copy(cloudConnectionState = "failed")
            return
        }
        _uiState.value = _uiState.value.copy(cloudConnectionState = "connecting")
        viewModelScope.launch {
            try {
                val result = engineManager.switchToCloud(url, token)
                val initResult = engineManager.initialize()
                if (initResult.isSuccess) {
                    _uiState.value = _uiState.value.copy(cloudConnectionState = "connected")
                    engineManager.quit()
                } else {
                    _uiState.value = _uiState.value.copy(cloudConnectionState = "failed")
                }
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(cloudConnectionState = "failed")
            }
        }
    }

    // ─── 本地库管理 ───

    fun addBook(path: String, name: String): Boolean {
        val ok = bookManager.addBook(path, name)
        if (ok) {
            settingsManager.bookPaths = bookManager.getBookPaths().toSet()
            refreshBookList()
        }
        return ok
    }

    fun removeBook(index: Int) {
        val paths = bookManager.getBookPaths()
        if (index in paths.indices) {
            bookManager.removeBook(paths[index])
            settingsManager.bookPaths = bookManager.getBookPaths().toSet()
            refreshBookList()
        }
    }

    private fun refreshBookList() {
        _uiState.value = _uiState.value.copy(
            bookNames = bookManager.getBookNames(),
            bookPaths = bookManager.getBookPaths()
        )
    }

    // ─── 版本检查 ───

    fun checkUpdate(onResult: (Map<String, Any>?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val client = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                val request = okhttp3.Request.Builder()
                    .url("https://your-server.com:8005/api/version")
                    .build()
                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    val body = response.body?.string()
                    val json = org.json.JSONObject(body ?: "")
                    val info = mapOf(
                        "versionCode" to json.getInt("versionCode"),
                        "versionName" to json.getString("versionName"),
                        "downloadUrl" to json.getString("downloadUrl"),
                        "updateLog" to json.getString("updateLog"),
                        "forceUpdate" to json.optBoolean("forceUpdate", false)
                    )
                    onResult(info)
                } else {
                    onResult(null)
                }
            } catch (e: Exception) {
                android.util.Log.e("SettingsViewModel", "检查更新失败: ${e.message}")
                onResult(null)
            }
        }
    }
}
