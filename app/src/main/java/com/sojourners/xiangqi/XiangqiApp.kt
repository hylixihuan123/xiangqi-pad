package com.sojourners.xiangqi

import android.app.Application
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.flow.MutableSharedFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 崩溃诊断工具 —— 仅在崩溃时上报诊断信息到服务器。
 * 正常启动日志不再上报，减少服务器压力。
 */
@HiltAndroidApp
class XiangqiApp : Application() {

    companion object {
        private const val TAG = "XiangqiApp"

        @Volatile
        var pendingMediaProjectionResult: Pair<Int, Intent>? = null
        val screenCaptureRequests = MutableSharedFlow<Unit>(replay = 0, extraBufferCapacity = 1)
        val screenCaptureResults = MutableSharedFlow<Boolean>(replay = 0, extraBufferCapacity = 1)
        val linkServiceHint = MutableSharedFlow<Pair<com.sojourners.xiangqi.model.Move, Boolean>>(replay = 0, extraBufferCapacity = 2)
        @Volatile
        var requestScreenCaptureAction: (() -> Unit)? = null
    }

    // ═══ 静态初始化（类加载时执行，最早） ═══
    init {
        try {
            android.util.Log.i("XiangqiApp", ">>> class init{} 开始 <<<")
        } catch (e: Throwable) {
            android.util.Log.e("XiangqiApp", "class init 异常: ${e.message}", e)
        }
    }

    // ═══ 最早的生命周期回调 ═══
    override fun attachBaseContext(base: Context?) {
        try {
            android.util.Log.i("XiangqiApp", ">>> attachBaseContext() 开始 <<<")
            super.attachBaseContext(base)
            android.util.Log.i("XiangqiApp", ">>> attachBaseContext() 完成 <<<")
        } catch (e: Throwable) {
            android.util.Log.e("XiangqiApp", "attachBaseContext 异常: ${e.message}", e)
        }
    }

    override fun onCreate() {
        super.onCreate()
        // 安装崩溃日志上报器
        CrashReporter.install(this)
        android.util.Log.i(TAG, "App启动完成")
    }
}
