package com.sojourners.xiangqi

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.data.settings.UserManager
import com.sojourners.xiangqi.data.settings.VersionChecker
import com.sojourners.xiangqi.data.settings.VersionInfo
import com.sojourners.xiangqi.service.LinkService
import com.sojourners.xiangqi.ui.components.ForceUpdateScreen
import com.sojourners.xiangqi.ui.navigation.XiangqiNavHost
import com.sojourners.xiangqi.ui.theme.XiangqiTheme
import com.sojourners.xiangqi.ui.theme.AppThemeStyle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsManager: SettingsManager

    /** 版本检查状态（决定启动时显示什么界面） */
    private sealed class VersionCheckState {
        /** 正在检查版本 */
        object Checking : VersionCheckState()
        /** 无需强制更新，继续正常启动 */
        object Ok : VersionCheckState()
        /** 需要强制更新 */
        data class ForceUpdate(val info: VersionInfo) : VersionCheckState()
    }
    private var versionCheckState by mutableStateOf<VersionCheckState>(VersionCheckState.Checking)

    // 用户管理器
    private lateinit var userManager: UserManager

    // 主题状态流，用于实时响应设置变化
    private val _themeState = MutableStateFlow(ThemeState())
    val themeState = _themeState.asStateFlow()

    // SharedPreferences 监听器
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "app_theme_style" || key == "custom_primary_color") {
            updateThemeState()
        }
    }

    data class ThemeState(
        val style: Int = 0,
        val customColor: Color = Color(0xFF9B7653)
    )

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val granted = result.resultCode == Activity.RESULT_OK && result.data != null
        if (granted) {
            // 保存权限数据供 ViewModel 使用
            XiangqiApp.pendingMediaProjectionResult = Pair(result.resultCode, result.data!!)

            // 直接启动连线服务（避免用户再点一次）
            val intent = Intent(this@MainActivity, LinkService::class.java).apply {
                putExtra("mpResultCode", result.resultCode)
                putExtra("mpData", result.data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } else {
        }
        XiangqiApp.screenCaptureResults.tryEmit(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 初始化用户管理器
        userManager = UserManager(this)

        // 启动时版本检查（在登录之前），然后同步VIP状态
        lifecycleScope.launch {
            // 1. 先检查版本
            val currentVersionCode = VersionChecker.getCurrentVersionCode(this@MainActivity)
            val versionInfo = VersionChecker.checkVersion()
            if (versionInfo != null && versionInfo.forceUpdate && currentVersionCode < versionInfo.versionCode) {
                // 服务器要求强制更新，阻断登录流程
                versionCheckState = VersionCheckState.ForceUpdate(versionInfo)
                return@launch
            }

            // 2. 无需强制更新，标记状态并继续正常流程
            versionCheckState = VersionCheckState.Ok

            // 3. 原有启动时VIP同步/登录逻辑
            if (settingsManager.isLoggedIn) {
                // 已登录：强制走账号同步（loginAccount拉取最新VIP）
                val autoLoginSuccess = userManager.autoLogin(settingsManager)
                if (!autoLoginSuccess) {
                    // 自动登录失败（如设备未绑定等），仍用账号查VIP
                    userManager.syncVipStatus(settingsManager)
                }
            } else {
                userManager.reportActive()
                userManager.syncVipStatus(settingsManager)
            }
        }

        // 初始化主题状态
        updateThemeState()

        // 注册截图权限请求回调，供 ViewModel 直接调用
        XiangqiApp.requestScreenCaptureAction = { requestScreenCapture() }

        // 注册 SharedPreferences 监听器
        settingsManager.registerOnSharedPreferenceChangeListener(prefsListener)

        // 把用户UI方案导出到外部存储，便于 adb pull 备份
        try {
            val exportedPath = settingsManager.exportUserUiSchemesToFile()
        } catch (e: Exception) {
            Log.e("MainActivity", "导出方案失败", e)
        }

        enableEdgeToEdge()

        setContent {
            val theme by themeState.collectAsState()

            XiangqiTheme(
                themeStyle = theme.style,
                customPrimaryColor = theme.customColor
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when (val state = versionCheckState) {
                        is VersionCheckState.Checking -> {
                            // 版本检查中，显示加载界面（带诊断信息）
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CircularProgressIndicator()
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "正在检查版本...",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                        is VersionCheckState.ForceUpdate -> {
                            // 需要强制更新，显示强制更新界面
                            ForceUpdateScreen(
                                versionInfo = state.info
                            )
                        }
                        is VersionCheckState.Ok -> {
                            // 版本已就绪，显示主界面
                            XiangqiNavHost()
                        }
                    }
                }
            }
        }
    }

    /** 更新主题状态 */
    private fun updateThemeState() {
        val style = settingsManager.appThemeStyle
        val colorStr = settingsManager.customPrimaryColor
        val customColor = try {
            Color(android.graphics.Color.parseColor(colorStr))
        } catch (e: Exception) {
            Color(0xFF9B7653)
        }
        _themeState.value = ThemeState(style, customColor)
    }

    /** 启动系统屏幕截图权限对话框 */
    private fun requestScreenCapture() {
        try {
            android.widget.Toast.makeText(this, "正在请求截图权限...", android.widget.Toast.LENGTH_SHORT).show()
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(manager.createScreenCaptureIntent())
        } catch (e: Exception) {
            Log.e("MainActivity", "启动屏幕截图权限失败", e)
            android.widget.Toast.makeText(this, "请求截图失败: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
}
