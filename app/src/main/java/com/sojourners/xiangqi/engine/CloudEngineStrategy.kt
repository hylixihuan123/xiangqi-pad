package com.sojourners.xiangqi.engine

import com.sojourners.xiangqi.engine.UcciProtocol.Response
import com.sojourners.xiangqi.model.ThinkData
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.*
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * 云引擎策略 - 通过WebSocket连接远程引擎服务
 */
class CloudEngineStrategy(
    private val serverUrl: String,
    private val token: String
) : IEngineStrategy {

    companion object {
        private const val TAG = "CloudEngine"
    }

    private val client: OkHttpClient by lazy { createOkHttpClient() }

    private var webSocket: WebSocket? = null
    private var scope: CoroutineScope? = null

    private val _responses = MutableSharedFlow<Response>(replay = 64, extraBufferCapacity = 256)
    override val responses: SharedFlow<Response> = _responses.asSharedFlow()

    @Volatile
    override var isRunning: Boolean = false
        private set

    enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED, FAILED }

    @Volatile
    var connectionState: ConnectionState = ConnectionState.DISCONNECTED
        private set

    private var connectDeferred: CompletableDeferred<Result<Unit>>? = null
    private var relayPairDeferred: CompletableDeferred<Boolean>? = null

    private suspend fun waitForRelayPair(timeoutMs: Long): Boolean {
        relayPairDeferred = CompletableDeferred()
        return try {
            withTimeout(timeoutMs) { relayPairDeferred!!.await() }
        } catch (e: TimeoutCancellationException) {
            false
        }
    }

    override suspend fun initialize(options: Map<String, String>): Result<Map<String, String>> {
        if (isRunning && connectionState == ConnectionState.CONNECTED) {
            return Result.success(emptyMap())
        }

        val separator = if (serverUrl.contains("?")) "&" else "?"
        val url = if (serverUrl.contains("userId=")) {
            // 中转模式：URL已包含完整参数，不再追加
            serverUrl
        } else {
            // 直连模式：追加token参数
            "${serverUrl}${separator}token=$token"
        }

        connectionState = ConnectionState.CONNECTING
        connectDeferred = CompletableDeferred()

        val request = Request.Builder().url(url).build()
        webSocket = client.newWebSocket(request, createWebSocketListener())

        val result = connectDeferred!!.await()
        if (result.isFailure) {
            connectionState = ConnectionState.FAILED
            isRunning = false
            android.util.Log.e(TAG, "云引擎连接失败: ${result.exceptionOrNull()?.message}")
            return Result.failure(result.exceptionOrNull()!!)
        }

        isRunning = true
        connectionState = ConnectionState.CONNECTED
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

        // 中转模式下等待配对
        val isRelay = serverUrl.contains("userId=")
        if (isRelay) {
            // 等待收到 paired 状态消息（由 onMessage 中的处理触发）
            // 超时60秒
            val paired = waitForRelayPair(60_000)
            if (!paired) {
                android.util.Log.e(TAG, "中转模式配对超时")
                connectionState = ConnectionState.FAILED
                isRunning = false
                return Result.failure(Exception("等待引擎端配对超时，请确保PC已启动引擎并连接中转服务器"))
            }
        }

        // UCI初始化握手
        sendCommand("uci")
        delay(500)

        // 设置引擎选项
        for ((name, value) in options) {
            sendCommand("setoption", mapOf("name" to name, "value" to value))
        }
        sendCommand("isready")

        return Result.success(mapOf("name" to "云引擎", "protocol" to "uci"))
    }

    override fun send(command: String) {
        val jsonCmd = ucciToJson(command)
        if (jsonCmd != null) {
            sendJson(jsonCmd)
        } else {
            android.util.Log.w(TAG, "无法转为JSON的UCCI命令: $command")
        }
    }

    override fun stopSearch() {
        sendCommand("stop")
    }

    override fun setPosition(fen: String, moves: List<String>) {
        sendCommand("position", mapOf("fen" to fen, "moves" to moves))
    }

    override fun setPositionStartpos(moves: List<String>) {
        sendCommand("position", mapOf("fen" to "startpos", "moves" to moves))
    }

    override fun search(depth: Int, timeMs: Int, searchMoves: List<String>) {
        val params = mutableMapOf<String, Any>()
        if (depth > 0) params["depth"] = depth
        if (timeMs > 0) params["movetime"] = timeMs
        if (searchMoves.isNotEmpty()) params["searchmoves"] = searchMoves
        sendCommand("go", params)
    }

    override fun analyze(searchMoves: List<String>) {
        val params = mutableMapOf<String, Any>("infinite" to true)
        if (searchMoves.isNotEmpty()) params["searchmoves"] = searchMoves
        sendCommand("go", params)
    }

    override suspend fun quit() {
        sendCommand("quit")
        delay(200)
        webSocket?.close(1000, "客户端主动断开")
        webSocket = null
        scope?.cancel()
        scope = null
        isRunning = false
        connectionState = ConnectionState.DISCONNECTED
    }

    // ─── 内部方法 ───

    private fun createOkHttpClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MINUTES)
            .writeTimeout(10, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS)

        // wss:// 连接时信任自签名证书
        if (serverUrl.startsWith("wss://")) {
            try {
                val trustAllCerts = arrayOf<TrustManager>(object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                    override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
                })

                val sslContext = SSLContext.getInstance("TLS")
                sslContext.init(null, trustAllCerts, SecureRandom())

                builder.sslSocketFactory(sslContext.socketFactory, trustAllCerts[0] as X509TrustManager)
                builder.hostnameVerifier { _, _ -> true }
            } catch (e: Exception) {
                android.util.Log.e(TAG, "配置SSL失败: ${e.message}", e)
            }
        }

        return builder.build()
    }

    private fun sendCommand(cmd: String, params: Map<String, Any> = emptyMap()) {
        val json = JSONObject()
        json.put("cmd", cmd)
        for ((key, value) in params) {
            if (value is List<*>) {
                json.put(key, JSONArray(value))
            } else {
                json.put(key, value)
            }
        }
        sendJson(json)
    }

    private fun sendJson(json: JSONObject) {
        val text = json.toString()
        webSocket?.send(text)
    }

    /** 将UCCI文本命令转为JSON */
    private fun ucciToJson(ucciCmd: String): JSONObject? {
        val t = ucciCmd.trim()
        return when {
            t.startsWith("setoption name ") -> {
                val rest = t.removePrefix("setoption name ")
                val parts = rest.split(" value ", limit = 2)
                val json = JSONObject()
                json.put("cmd", "setoption")
                json.put("name", parts[0])
                if (parts.size > 1) json.put("value", parts[1])
                json
            }
            t == "stop" -> JSONObject().put("cmd", "stop")
            t == "quit" -> JSONObject().put("cmd", "quit")
            t == "isready" -> JSONObject().put("cmd", "isready")
            t == "uci" -> JSONObject().put("cmd", "uci")
            t == "go infinite" -> JSONObject().put("cmd", "go").put("infinite", true)
            t.startsWith("position fen ") -> {
                val rest = t.removePrefix("position fen ")
                val json = JSONObject()
                if (rest.contains(" moves ")) {
                    val fenAndMoves = rest.split(" moves ", limit = 2)
                    json.put("cmd", "position")
                    json.put("fen", fenAndMoves[0])
                    json.put("moves", JSONArray(fenAndMoves[1].split(" ")))
                } else {
                    json.put("cmd", "position")
                    json.put("fen", rest)
                }
                json
            }
            t.startsWith("position startpos") -> {
                val json = JSONObject()
                json.put("cmd", "position")
                json.put("fen", "startpos")
                val movesPart = t.removePrefix("position startpos")
                if (movesPart.startsWith(" moves ")) {
                    json.put("moves", JSONArray(movesPart.removePrefix(" moves ").split(" ")))
                }
                json
            }
            t.startsWith("go ") -> {
                val rest = t.removePrefix("go ")
                val json = JSONObject().put("cmd", "go")
                val tokens = rest.split(" ").filter { it.isNotBlank() }
                var i = 0
                while (i < tokens.size) {
                    when (tokens[i]) {
                        "depth" -> { json.put("depth", tokens[++i].toInt()) }
                        "movetime" -> { json.put("movetime", tokens[++i].toInt()) }
                        "infinite" -> { json.put("infinite", true) }
                        "searchmoves" -> {
                            val moves = JSONArray()
                            while (i + 1 < tokens.size) {
                                moves.put(tokens[++i])
                            }
                            json.put("searchmoves", moves)
                        }
                    }
                    i++
                }
                json
            }
            else -> null
        }
    }

    /** 将服务端JSON响应转为UcciProtocol.Response */
    private fun jsonToResponse(json: JSONObject): Response? {
        val type = json.optString("type", "")
        return when (type) {
            "ucciok", "uciok" -> Response.UcciOk
            "readyok" -> Response.ReadyOk
            "bestmove" -> {
                val move = json.optString("move", "")
                val ponder = if (json.has("ponder") && !json.isNull("ponder")) json.optString("ponder") else null
                Response.BestMove(move, ponder)
            }
            "info" -> {
                val thinkData = ThinkData(
                    depth = json.optInt("depth", 0),
                    score = if (json.has("score_cp")) json.optInt("score_cp", 0) else json.optInt("score_mate", 0),
                    isMate = json.has("score_mate"),
                    pv = json.optString("pv", ""),
                    timeMs = json.optLong("time", 0),
                    nodes = json.optLong("nodes", 0),
                    nps = json.optLong("nps", 0),
                    multipv = json.optInt("multipv", 1)
                )
                Response.Info(thinkData)
            }
            "infostring" -> Response.InfoString(json.optString("message", ""))
            "id" -> Response.InfoString("${json.optString("key", "")}: ${json.optString("value", "")}")
            "option" -> Response.InfoString("option: ${json.optString("text", "")}")
            "error" -> Response.Error(json.optString("message", "未知错误"))
            "status" -> {
                // 中转服务器状态消息
                val state = json.optString("state", "")
                if (state == "paired") {
                    relayPairDeferred?.complete(true)
                }
                null
            }
            else -> Response.Unknown(json.toString())
        }
    }

    private fun createWebSocketListener(): WebSocketListener {
        return object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                connectDeferred?.complete(Result.success(Unit))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val json = JSONObject(text)
                    val ucciResponse = jsonToResponse(json)
                    if (ucciResponse != null) {
                        scope?.launch {
                            _responses.emit(ucciResponse)
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e(TAG, "解析服务端消息失败: $text", e)
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {}

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handleDisconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) {
                android.util.Log.e(TAG, "WebSocket连接失败: ${t.message}", t)
                connectDeferred?.complete(Result.failure(Exception("连接失败: ${t.message}")))
                handleDisconnect()
            }
        }
    }

    private fun handleDisconnect() {
        isRunning = false
        connectionState = ConnectionState.DISCONNECTED
    }
}
