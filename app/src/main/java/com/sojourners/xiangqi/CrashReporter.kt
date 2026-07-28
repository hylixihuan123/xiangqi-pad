package com.sojourners.xiangqi

import android.content.Context
import android.os.Build
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * 崩溃日志上报器 —— 三重保障捕获崩溃信息：
 *
 * 1. 本地文件日志：崩溃时先写入本地文件（不依赖网络）
 * 2. 网络上报：尝试发送到服务器（可能因进程被杀而来不及）
 * 3. 下次启动补发：启动时检查本地是否有未发送的崩溃日志，有则补发
 *
 * 这样即使崩溃发生得很快、网络不通、或进程被系统强杀，
 * 也能通过本地文件 + 下次启动补发的方式捕获到崩溃信息。
 */
object CrashReporter {

    private const val TAG = "CrashReporter"
    private const val CRASH_URL = "http://your-crash-server:8011/crash"
    private const val SEND_TIMEOUT_SECONDS = 5L
    private const val CRASH_DIR_NAME = "crash_logs"
    private const val SENT_DIR_NAME = "crash_logs_sent"

    /**
     * 安装全局崩溃处理器，应尽早调用。
     */
    fun install(context: Context) {
        val appContext = context.applicationContext

        // 第一步：尝试补发上次崩溃的日志
        retryPendingCrashLogs(appContext)

        // 第二步：安装未捕获异常处理器
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val stackTrace = buildStackTrace(throwable)
                val deviceInfo = buildDeviceInfo(appContext)
                val payload = buildPayload(stackTrace, deviceInfo)

                Log.e(TAG, "未捕获异常崩溃！线程: ${thread.name}\n$stackTrace")

                // 1. 先写本地文件（最可靠，不依赖网络）
                saveCrashToFile(appContext, payload)

                // 2. 尝试网络上报
                val sendThread = Thread({
                    try {
                        sendCrashReport(payload)
                        // 发送成功，标记已发送
                        markLastCrashAsSent(appContext)
                    } catch (e: Exception) {
                        Log.e(TAG, "网络上报失败(下次启动补发): ${e.message}")
                    }
                }, "CrashReport-Send")
                sendThread.start()
                sendThread.join(SEND_TIMEOUT_SECONDS * 1000)
            } catch (e: Exception) {
                Log.e(TAG, "崩溃日志处理异常: ${e.message}")
            }

            defaultHandler?.uncaughtException(thread, throwable)
        }

        Log.i(TAG, "崩溃日志上报器已安装")
    }

    /**
     * 补发上次崩溃的本地日志
     */
    private fun retryPendingCrashLogs(context: Context) {
        Thread {
            try {
                val crashDir = File(context.filesDir, CRASH_DIR_NAME)
                if (!crashDir.exists()) return@Thread

                val pendingFiles = crashDir.listFiles()?.filter {
                    it.name.endsWith(".json")
                }?.sortedBy { it.lastModified() } ?: return@Thread

                if (pendingFiles.isEmpty()) return@Thread

                Log.i(TAG, "发现 ${pendingFiles.size} 条未发送的崩溃日志，尝试补发...")

                val client = OkHttpClient.Builder()
                    .connectTimeout(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .writeTimeout(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .readTimeout(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .build()

                val sentDir = File(context.filesDir, SENT_DIR_NAME)
                sentDir.mkdirs()

                for (file in pendingFiles) {
                    try {
                        val content = file.readText()
                        val mediaType = "application/json; charset=utf-8".toMediaType()
                        val body = content.toRequestBody(mediaType)
                        val request = Request.Builder()
                            .url(CRASH_URL)
                            .post(body)
                            .build()

                        val response = client.newCall(request).execute()
                        if (response.isSuccessful) {
                            Log.i(TAG, "补发成功: ${file.name}")
                            // 移动到已发送目录
                            file.renameTo(File(sentDir, file.name))
                        } else {
                            Log.w(TAG, "补发失败 HTTP ${response.code}: ${file.name}")
                        }
                        response.close()
                    } catch (e: Exception) {
                        Log.e(TAG, "补发异常: ${e.message}")
                        break // 网络不通就不继续了
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "补发流程异常: ${e.message}")
            }
        }.start()
    }

    /**
     * 保存崩溃日志到本地文件
     */
    private fun saveCrashToFile(context: Context, payload: JSONObject) {
        try {
            val crashDir = File(context.filesDir, CRASH_DIR_NAME)
            crashDir.mkdirs()

            val timestamp = payload.optLong("timestamp", System.currentTimeMillis())
            val model = payload.optJSONObject("device")?.optString("model", "unknown")?.replace(" ", "_") ?: "unknown"
            val filename = "crash_${timestamp}_${model}.json"
            val file = File(crashDir, filename)
            file.writeText(payload.toString(2))

            Log.i(TAG, "崩溃日志已保存到: ${file.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "保存崩溃日志失败: ${e.message}")
        }
    }

    /**
     * 标记最后一条崩溃日志为已发送
     */
    private fun markLastCrashAsSent(context: Context) {
        try {
            val crashDir = File(context.filesDir, CRASH_DIR_NAME)
            val sentDir = File(context.filesDir, SENT_DIR_NAME)
            sentDir.mkdirs()

            crashDir.listFiles()?.filter { it.name.endsWith(".json") }
                ?.forEach { it.renameTo(File(sentDir, it.name)) }
        } catch (e: Exception) {
            Log.e(TAG, "标记已发送失败: ${e.message}")
        }
    }

    /**
     * 发送崩溃报告到服务器
     */
    private fun sendCrashReport(payload: JSONObject) {
        val client = OkHttpClient.Builder()
            .connectTimeout(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val body = payload.toString().toRequestBody(mediaType)

        val request = Request.Builder()
            .url(CRASH_URL)
            .post(body)
            .build()

        val response = client.newCall(request).execute()
        if (response.isSuccessful) {
            Log.i(TAG, "崩溃日志上报成功: ${response.code}")
        } else {
            Log.w(TAG, "崩溃日志上报失败: HTTP ${response.code}")
        }
        response.close()
    }

    /**
     * 构建 JSON 载荷
     */
    private fun buildPayload(stackTrace: StringWriter, deviceInfo: JSONObject): JSONObject {
        return JSONObject().apply {
            put("timestamp", System.currentTimeMillis())
            put("stackTrace", stackTrace.toString())
            put("device", deviceInfo)
        }
    }

    /**
     * 收集设备信息
     */
    private fun buildDeviceInfo(context: Context): JSONObject {
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(context.packageName, 0)

        return JSONObject().apply {
            put("brand", Build.BRAND)
            put("model", Build.MODEL)
            put("device", Build.DEVICE)
            put("product", Build.PRODUCT)
            put("hardware", Build.HARDWARE)
            put("sdkInt", Build.VERSION.SDK_INT)
            put("release", Build.VERSION.RELEASE)
            put("incremental", Build.VERSION.INCREMENTAL)
            put("display", Build.DISPLAY)
            put("board", Build.BOARD)
            put("abi", Build.SUPPORTED_ABIS.joinToString(", "))
            put("packageName", context.packageName)
            put("versionName", pkgInfo.versionName ?: "unknown")
            put("versionCode", pkgInfo.longVersionCode.toInt())

            val runtime = Runtime.getRuntime()
            put("maxMemory", runtime.maxMemory() / 1024 / 1024)
            put("totalMemory", runtime.totalMemory() / 1024 / 1024)
            put("freeMemory", runtime.freeMemory() / 1024 / 1024)

            put("timezone", TimeZone.getDefault().id)
            put("locale", Locale.getDefault().toString())
        }
    }

    /**
     * 格式化异常堆栈
     */
    private fun buildStackTrace(throwable: Throwable): StringWriter {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        return sw
    }
}
