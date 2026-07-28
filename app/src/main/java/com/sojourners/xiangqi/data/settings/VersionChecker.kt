package com.sojourners.xiangqi.data.settings

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 版本信息数据类
 */
data class VersionInfo(
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val updateLog: String,
    val forceUpdate: Boolean = false,
    val nnueDownloadUrl: String = "",
    val defaultEngineUrl: String = "",
    val defaultSkinUrl: String = ""
)

/**
 * 版本检查工具，独立于 ViewModel，可在任何地方调用
 */
object VersionChecker {

    private const val TAG = "VersionChecker"
    private const val VERSION_URL = "https://your-server.com:8005/api/version"

    /**
     * 检查最新版本信息
     * @return 成功返回 VersionInfo，失败（网络错误等）返回 null
     */
    suspend fun checkVersion(): VersionInfo? = withContext(Dispatchers.IO) {
        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
            val request = Request.Builder()
                .url(VERSION_URL)
                .build()
            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val json = JSONObject(response.body?.string() ?: "")
                VersionInfo(
                    versionCode = json.getInt("versionCode"),
                    versionName = json.getString("versionName"),
                    downloadUrl = json.getString("downloadUrl"),
                    updateLog = json.getString("updateLog"),
                    forceUpdate = json.optBoolean("forceUpdate", false),
                    nnueDownloadUrl = json.optString("nnueDownloadUrl", ""),
                    defaultEngineUrl = json.optString("defaultEngineUrl", ""),
                    defaultSkinUrl = json.optString("defaultSkinUrl", "")
                )
            } else {
                Log.w(TAG, "版本检查请求失败: ${response.code}")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "版本检查失败: ${e.message}")
            null
        }
    }

    /**
     * 获取当前安装版本的 versionCode
     */
    fun getCurrentVersionCode(context: android.content.Context): Int {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
        } catch (e: Exception) {
            Log.e(TAG, "获取当前版本号失败: ${e.message}")
            1
        }
    }

    /**
     * 获取当前安装版本的 versionName
     */
    fun getCurrentVersionName(context: android.content.Context): String {
        return try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }
}
