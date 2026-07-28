package com.sojourners.xiangqi.data.settings

import android.content.Context
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 用户管理器（UUID生成、用户注册、VIP状态查询、账号登录）
 */
class UserManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("user_config", Context.MODE_PRIVATE)
    private val settingsPrefs = context.getSharedPreferences("xiangqi_settings", Context.MODE_PRIVATE)
    private val serverUrl = "https://your-server.com:8005"

    // 获取UUID（基于ANDROID_ID）
    fun getUuid(): String {
        val savedUuid = prefs.getString("uuid", null)
        if (savedUuid != null) return savedUuid

        val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        val uuid = "device_$androidId"
        prefs.edit().putString("uuid", uuid).apply()
        return uuid
    }

    var isRegistered: Boolean
        get() = prefs.getBoolean("is_registered", false)
        set(value) = prefs.edit().putBoolean("is_registered", value).apply()

    suspend fun registerToServer(): Boolean = withContext(Dispatchers.IO) {
        val uuid = getUuid()
        if (isRegistered) return@withContext reportActive(uuid)
        try {
            val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
            val jsonBody = JSONObject().put("uuid", uuid)
            val requestBody = RequestBody.create("application/json; charset=utf-8".toMediaType(), jsonBody.toString())
            val request = Request.Builder().url("$serverUrl/api/user/register").post(requestBody).build()
            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")
            if (json.optString("status") == "ok") { isRegistered = true; true } else false
        } catch (e: Exception) { false }
    }

    suspend fun reportActive(uuid: String = getUuid()): Boolean = withContext(Dispatchers.IO) {
        try {
            val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
            val jsonBody = JSONObject().put("uuid", uuid)
            val requestBody = RequestBody.create("application/json; charset=utf-8".toMediaType(), jsonBody.toString())
            val request = Request.Builder().url("$serverUrl/api/user/active").post(requestBody).build()
            val json = JSONObject(client.newCall(request).execute().body?.string() ?: "")
            json.optString("status") == "ok"
        } catch (e: Exception) { false }
    }

    suspend fun queryVipStatus(): Long = withContext(Dispatchers.IO) {
        val isLoggedIn = settingsPrefs.getBoolean("is_logged_in", false)
        val uuid = if (isLoggedIn) {
            val username = settingsPrefs.getString("login_username", "") ?: ""
            "account_$username"
        } else {
            getUuid()
        }
        try {
            val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
            val request = Request.Builder().url("$serverUrl/api/user/vip_status?uuid=$uuid").get().build()
            val json = JSONObject(client.newCall(request).execute().body?.string() ?: "")
            if (json.optString("status") == "ok") json.optLong("vip_expire_time", 0) else 0
        } catch (e: Exception) { 0 }
    }

    suspend fun syncVipStatus(settingsManager: SettingsManager) {
        val serverExpireTime = queryVipStatus()
        if (serverExpireTime > 0) settingsManager.vipExpireTime = serverExpireTime
    }

    // ─── 账号登录注册 ───

    suspend fun registerAccount(username: String, password: String): Result<Pair<Long, String>> = withContext(Dispatchers.IO) {
        try {
            val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
            val jsonBody = JSONObject().put("username", username).put("password", password).put("uuid", getUuid()).put("app_id", APP_ID)
            val requestBody = RequestBody.create("application/json; charset=utf-8".toMediaType(), jsonBody.toString())
            val request = Request.Builder().url("$serverUrl/api/account/register").post(requestBody).build()
            val responseStr = client.newCall(request).execute().body?.string() ?: ""
            val json = JSONObject(responseStr)
            if (json.optString("status") == "ok") {
                Result.success(0L to username)
            } else {
                Result.failure(Exception(json.optString("message", "注册失败")))
            }
        } catch (e: Exception) {
            Log.e("UserManager", "注册异常: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun loginAccount(username: String, password: String): Result<Pair<Long, String>> = withContext(Dispatchers.IO) {
        try {
            val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
            val jsonBody = JSONObject().put("username", username).put("password", password).put("uuid", getUuid()).put("app_id", APP_ID)
            val requestBody = RequestBody.create("application/json; charset=utf-8".toMediaType(), jsonBody.toString())
            val request = Request.Builder().url("$serverUrl/api/account/login").post(requestBody).build()
            val responseStr = client.newCall(request).execute().body?.string() ?: ""
            val json = JSONObject(responseStr)
            if (json.optString("status") == "ok") {
                val vipExpireTime = json.optLong("vip_expire_time", 0)
                val uname = json.optString("username", username)
                Result.success(vipExpireTime to uname)
            } else {
                Result.failure(Exception(json.optString("message", "登录失败")))
            }
        } catch (e: Exception) {
            Log.e("UserManager", "登录异常: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun loginAndSync(username: String, password: String, settingsManager: SettingsManager): Result<String> {
        val result = loginAccount(username, password)
        if (result.isSuccess) {
            val (vipExpireTime, uname) = result.getOrThrow()
            settingsManager.vipExpireTime = vipExpireTime
            settingsManager.loginUsername = uname
            settingsManager.loginPassword = password
            settingsManager.isLoggedIn = true
            return Result.success(uname)
        }
        return Result.failure(result.exceptionOrNull()!!)
    }

    suspend fun autoLogin(settingsManager: SettingsManager): Boolean {
        if (!settingsManager.isLoggedIn) return false
        val username = settingsManager.loginUsername
        val password = settingsManager.loginPassword
        if (username.isEmpty() || password.isEmpty()) return false
        return loginAndSync(username, password, settingsManager).isSuccess
    }

    fun logout(settingsManager: SettingsManager) {
        settingsManager.isLoggedIn = false
        settingsManager.loginUsername = ""
        settingsManager.loginPassword = ""
    }

    // ─── 修改密码 ───

    suspend fun changePassword(username: String, oldPassword: String, newPassword: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
            val jsonBody = JSONObject()
                .put("username", username)
                .put("old_password", oldPassword)
                .put("new_password", newPassword)
            val requestBody = RequestBody.create("application/json; charset=utf-8".toMediaType(), jsonBody.toString())
            val request = Request.Builder().url("$serverUrl/api/account/change_password").post(requestBody).build()
            val responseStr = client.newCall(request).execute().body?.string() ?: ""
            val json = JSONObject(responseStr)
            if (json.optString("status") == "ok") {
                Result.success(json.optString("message", "密码修改成功"))
            } else {
                Result.failure(Exception(json.optString("message", "密码修改失败")))
            }
        } catch (e: Exception) {
            Log.e("UserManager", "修改密码异常: ${e.message}", e)
            Result.failure(e)
        }
    }

    // ─── 解绑设备 ───

    suspend fun unbindDevice(username: String, password: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
            val jsonBody = JSONObject()
                .put("username", username)
                .put("password", password)
                .put("app_id", APP_ID)
            val requestBody = RequestBody.create("application/json; charset=utf-8".toMediaType(), jsonBody.toString())
            val request = Request.Builder().url("$serverUrl/api/account/unbind").post(requestBody).build()
            val responseStr = client.newCall(request).execute().body?.string() ?: ""
            val json = JSONObject(responseStr)
            if (json.optString("status") == "ok") {
                Result.success(json.optString("message", "解绑成功"))
            } else {
                Result.failure(Exception(json.optString("message", "解绑失败")))
            }
        } catch (e: Exception) {
            Log.e("UserManager", "解绑设备异常: ${e.message}", e)
            Result.failure(e)
        }
    }

    private companion object {
        const val APP_ID = "xiangqi"
    }
}