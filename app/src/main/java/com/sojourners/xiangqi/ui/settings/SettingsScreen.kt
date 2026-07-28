package com.sojourners.xiangqi.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.WebView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import com.sojourners.xiangqi.R
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.data.settings.UserManager
import com.sojourners.xiangqi.ui.components.extractAndInstallApk
import com.sojourners.xiangqi.ui.components.installApk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigateToEngineManage: () -> Unit = {},
    onNavigateToBookManage: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val contentMaxHeight = (configuration.screenHeightDp.dp - 96.dp).coerceAtLeast(240.dp)
    var selectedTab by remember { mutableIntStateOf(0) }

    val tabs = listOf("用户中心", "显示", "引擎", "库管理")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Tab导航
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                title,
                                fontSize = 14.sp,
                                fontWeight = if (selectedTab == index)
                                    androidx.compose.ui.text.font.FontWeight.SemiBold
                                else
                                    androidx.compose.ui.text.font.FontWeight.Normal
                            )
                        }
                    )
                }
            }

            // Tab内容
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = contentMaxHeight)
            ) {
                when (selectedTab) {
                    0 -> UserCenterTab(context, viewModel)
                    1 -> DisplayTab(uiState, viewModel)
                    2 -> EngineTab(uiState, viewModel, onNavigateToEngineManage)
                    3 -> DataTab(uiState, viewModel, onNavigateToBookManage)
                }
            }
        }
    }
}

// ═══ 显示Tab ═══
@Composable
private fun DisplayTab(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 棋盘设置
        SectionTitle("棋盘设置")

        SettingsSwitch("棋步提示", uiState.showHint) { viewModel.setShowHint(it) }
        SettingsDescription("在棋盘上显示引擎推荐着法箭头")

        SettingsSwitch("状态栏显示", uiState.showStatusBar) { viewModel.setShowStatusBar(it) }
        SettingsDescription("在棋盘上方显示走棋方、回合数等信息")

        SettingsSwitch("走子声音", uiState.enableSound) { viewModel.setEnableSound(it) }
        SettingsDescription("走棋时播放落子音效")

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        // 主题风格
        SectionTitle("主题风格")

        SettingsDescription("常用主题")
        SettingsChipSelect(
            options = listOf(0, 1, 2, 3),
            selected = uiState.appThemeStyle,
            formatLabel = { style ->
                when (style) {
                    0 -> "经典木纹"
                    1 -> "现代简约"
                    2 -> "暗夜专业"
                    3 -> "清新绿意"
                    else -> ""
                }
            },
            onSelect = { viewModel.setAppThemeStyle(it) }
        )

        Spacer(modifier = Modifier.height(8.dp))

        SettingsDescription("场景主题")
        SettingsChipSelect(
            options = listOf(4, 5, 6, 7),
            selected = uiState.appThemeStyle,
            formatLabel = { style ->
                when (style) {
                    4 -> "深夜护眼"
                    5 -> "晨光明亮"
                    6 -> "暖阳舒适"
                    7 -> "夜间阅读"
                    else -> ""
                }
            },
            onSelect = { viewModel.setAppThemeStyle(it) }
        )

        Spacer(modifier = Modifier.height(8.dp))

        SettingsDescription("特殊主题")
        SettingsChipSelect(
            options = listOf(8, 9, 10),
            selected = uiState.appThemeStyle,
            formatLabel = { style ->
                when (style) {
                    8 -> "高对比度"
                    9 -> "琥珀护眼"
                    10 -> "自定义"
                    else -> ""
                }
            },
            onSelect = { viewModel.setAppThemeStyle(it) }
        )

        // 自定义主色调
        if (uiState.appThemeStyle == 10) {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsDescription("自定义主色调（输入颜色值如 #FF5722）")
            OutlinedTextField(
                value = uiState.customPrimaryColor,
                onValueChange = { viewModel.setCustomPrimaryColor(it) },
                label = { Text("主色调 #RRGGBB") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

            }
}

// ═══ 引擎Tab ═══
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EngineTab(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onNavigateToEngineManage: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 引擎搜索设置
        SectionTitle("引擎搜索设置")

        OutlinedTextField(
            value = uiState.fixedTime,
            onValueChange = { viewModel.setFixedTime(it) },
            label = { Text("思考时间(毫秒, 0=不限)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )

        OutlinedTextField(
            value = uiState.fixedDepth,
            onValueChange = { viewModel.setFixedDepth(it) },
            label = { Text("搜索深度(0=不限)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        // 引擎参数
        SectionTitle("引擎参数")

        OutlinedButton(
            onClick = onNavigateToEngineManage,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.List, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("引擎管理（导入/切换）")
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 哈希表
        SettingsChipSelect(
            label = "哈希表",
            options = uiState.hashOptions,
            selected = uiState.hashSize,
            formatLabel = { formatHashOption(it) },
            onSelect = { viewModel.setHashSize(it) }
        )

        Spacer(modifier = Modifier.height(8.dp))

        // 线程数
        Text("搜索线程", style = MaterialTheme.typography.bodyLarge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Slider(
                value = uiState.threads.toFloat(),
                onValueChange = { viewModel.setThreads(it.toInt()) },
                valueRange = 1f..uiState.threadsMax.toFloat(),
                steps = uiState.threadsMax - 1,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = { Box(modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) }
            )
            Text("${uiState.threads}线程", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
        }
        SettingsDescription("范围: 1-${uiState.threadsMax}（${if (uiState.engineMode == "local") "本地引擎" else "云引擎"}最大${uiState.threadsMax}线程）")

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        // 引擎棋规
        SectionTitle("引擎棋规")
        SettingsDescription("选择引擎遵循的棋规（禁招检测）")
        Spacer(modifier = Modifier.height(4.dp))
        // 第一行：默认棋规、中国棋规
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = uiState.engineRule == "default",
                onClick = { viewModel.setEngineRule("default") },
                label = { Text("默认棋规", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = uiState.engineRule == "chinese",
                onClick = { viewModel.setEngineRule("chinese") },
                label = { Text("中国棋规", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        // 第二行：亚洲棋规、天天棋规
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = uiState.engineRule == "asian",
                onClick = { viewModel.setEngineRule("asian") },
                label = { Text("亚洲棋规", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = uiState.engineRule == "tiantian",
                onClick = { viewModel.setEngineRule("tiantian") },
                label = { Text("天天棋规", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        // 云引擎
        SectionTitle("云引擎")

        // 模式选择
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = uiState.engineMode == "local",
                onClick = { viewModel.setEngineMode("local") },
                label = { Text("本地引擎", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = uiState.engineMode == "cloud",
                onClick = { viewModel.setEngineMode("cloud") },
                label = { Text("直连", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = uiState.engineMode == "relay",
                onClick = { viewModel.setEngineMode("relay") },
                label = { Text("中转", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                modifier = Modifier.weight(1f)
            )
        }

        if (uiState.engineMode == "cloud") {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsDescription("局域网直连家用PC（手机和PC在同一网络）")
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedTextField(
                value = uiState.cloudEngineUrl,
                onValueChange = { viewModel.setCloudEngineUrl(it) },
                label = { Text("PC地址") },
                placeholder = { Text("wss://192.168.1.100:8080") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = uiState.cloudEngineToken,
                onValueChange = { viewModel.setCloudEngineToken(it) },
                label = { Text("认证密码") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = { viewModel.testCloudConnection() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(when (uiState.cloudConnectionState) {
                    "connecting" -> "连接中..."
                    "connected" -> "连接成功"
                    "failed" -> "连接失败"
                    else -> "测试连接"
                })
            }
            if (uiState.cloudConnectionState == "connected") {
                SettingsDescription("已成功连接到云引擎服务器", color = MaterialTheme.colorScheme.primary)
            } else if (uiState.cloudConnectionState == "failed") {
                SettingsDescription("连接失败，请检查地址、密码和网络", color = MaterialTheme.colorScheme.error)
            }
        }

        if (uiState.engineMode == "relay") {
            Spacer(modifier = Modifier.height(8.dp))
            SettingsDescription("通过中转服务器连接家用PC（支持互联网）")
            SettingsDescription("使用VIP账号登录，PC端填写相同手机号和密码")
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = { viewModel.testRelayConnection() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(when (uiState.relayConnectionState) {
                    "connecting" -> "连接中..."
                    "connected" -> "连接成功"
                    else -> "测试连接"
                })
            }
            if (uiState.relayConnectionState == "connected") {
                SettingsDescription("已成功连接到中转服务器", color = MaterialTheme.colorScheme.primary)
            } else if (uiState.relayConnectionState == "failed") {
                SettingsDescription(uiState.relayConnectionMessage.ifEmpty { "连接失败，请先登录账号，并确保PC端已启动引擎" }, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

// ═══ 数据Tab ═══
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DataTab(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onNavigateToBookManage: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 开局库
        SectionTitle("开局库")

        OutlinedButton(
            onClick = onNavigateToBookManage,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.List, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("开局库管理")
        }

        Spacer(modifier = Modifier.height(4.dp))

        SettingsSwitch("启用开局库", uiState.enableBook) { viewModel.setEnableBook(it) }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        // 脱谱步数设置（开局库和云库共用）
        SectionTitle("脱谱步数")
        SettingsDescription("超过此步数后不再使用开局库/云库，改用引擎分析（0=不限制，只要库有就走）")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Slider(
                value = uiState.bookDepth.toFloat(),
                onValueChange = { viewModel.setBookDepth(it.toInt()) },
                valueRange = 0f..50f,
                steps = 50,
                modifier = Modifier.weight(1f).height(24.dp),
                thumb = {
                    Box(
                        modifier = Modifier.size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                    )
                }
            )
            Text(
                if (uiState.bookDepth == 0) "不限制" else "${uiState.bookDepth}步",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        // 云库
        SectionTitle("云库")

        SettingsSwitch("启用云库查询", uiState.enableCloudBook) { viewModel.setEnableCloudBook(it) }

        OutlinedTextField(
            value = uiState.cloudBookUrl,
            onValueChange = { viewModel.setCloudBookUrl(it) },
            label = { Text("云库服务器地址 (留空使用默认)") },
            placeholder = { Text("http://www.chessdb.cn/chessdb.php") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        OutlinedTextField(
            value = uiState.cloudBookTimeout,
            onValueChange = { viewModel.setCloudBookTimeout(it) },
            label = { Text("查询超时(毫秒)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
    }
}

// ═══ 用户中心Tab ═══
@Composable
private fun UserCenterTab(
    context: android.content.Context,
    viewModel: SettingsViewModel
) {
    val settingsManager = remember { SettingsManager(context) }
    val userManager = remember { UserManager(context) }
    val scope = rememberCoroutineScope()

    // 登录状态
    var isLoggedIn by remember { mutableStateOf(settingsManager.isLoggedIn) }
    var phone by remember { mutableStateOf(settingsManager.loginUsername) }
    var vipExpireTime by remember { mutableStateOf(settingsManager.vipExpireTime) }
    // 预填保存的账号密码（方便自动登录）
    var loginPhoneInput by remember { mutableStateOf(if (!isLoggedIn) settingsManager.loginUsername else "") }
    var loginPasswordInput by remember { mutableStateOf(if (!isLoggedIn) settingsManager.loginPassword else "") }
    var isRegister by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var registerSuccessDialog by remember { mutableStateOf<String?>(null) }

    // 修改密码对话框状态
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var oldPasswordInput by remember { mutableStateOf("") }
    var newPasswordInput by remember { mutableStateOf("") }
    var changePasswordLoading by remember { mutableStateOf(false) }
    var changePasswordMessage by remember { mutableStateOf<String?>(null) }

    // 解绑设备对话框状态
    var showUnbindDialog by remember { mutableStateOf(false) }
    var unbindFromLoggedIn by remember { mutableStateOf(false) }  // 从已登录状态触发
    var unbindLoading by remember { mutableStateOf(false) }
    var unbindPhoneInput by remember { mutableStateOf("") }
    var unbindPasswordInput by remember { mutableStateOf("") }

    // 提取校验+发起请求的公共逻辑，供"登录"和"注册账号"按钮共用
    fun submitAuthForm(targetRegister: Boolean) {
        if (loginPhoneInput.length != 11 || !loginPhoneInput.startsWith("1")) {
            errorMessage = "请输入正确的手机号"
            return
        }
        if (loginPasswordInput.length < 6 || loginPasswordInput.length > 20) {
            errorMessage = "密码6-20字符"
            return
        }
        isLoading = true
        errorMessage = null
        scope.launch(Dispatchers.IO) {
            val result = if (targetRegister) {
                userManager.registerAccount(loginPhoneInput, loginPasswordInput)
            } else {
                userManager.loginAndSync(loginPhoneInput, loginPasswordInput, settingsManager)
            }
            withContext(Dispatchers.Main) {
                isLoading = false
                if (result.isSuccess) {
                    if (targetRegister) {
                        val pairResult = result.getOrThrow() as Pair<Long, String>
                        // 注册成功后自动登录并同步VIP
                        val loginResult = userManager.loginAndSync(loginPhoneInput, loginPasswordInput, settingsManager)
                        if (loginResult.isSuccess) {
                            vipExpireTime = settingsManager.vipExpireTime
                        } else {
                            vipExpireTime = 0L
                        }
                        isLoggedIn = true
                        phone = pairResult.second
                        // 注册成功后弹窗提示，并自动切回登录态（下次默认登录）
                        isRegister = false
                        registerSuccessDialog = pairResult.second
                    } else {
                        val uname = result.getOrThrow() as String
                        isLoggedIn = true
                        phone = uname
                        // 重新读取 settingsManager.vipExpireTime（loginAndSync已写入服务端最新值）
                        vipExpireTime = settingsManager.vipExpireTime
                    }
                } else {
                    val errMsg = result.exceptionOrNull()?.message ?: "操作失败"
                    errorMessage = errMsg
                    // 注册失败且提示"已注册"，自动切换到登录模式
                    if (targetRegister && errMsg.contains("已注册")) {
                        isRegister = false
                    }
                    // 登录失败且提示"已绑定其他设备"，显示解绑对话框
                    if (!targetRegister && errMsg.contains("已绑定其他设备")) {
                        unbindPhoneInput = loginPhoneInput
                        unbindPasswordInput = loginPasswordInput
                        unbindFromLoggedIn = false
                        showUnbindDialog = true
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // 用户登录区域（顶部）
        SectionTitle("账号登录")

        if (isLoggedIn) {
            // 已登录状态
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("手机号: $phone", style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = {
                            userManager.logout(settingsManager)
                            isLoggedIn = false
                            phone = ""
                        }) { Text("退出", color = MaterialTheme.colorScheme.error) }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val isVip = vipExpireTime > System.currentTimeMillis()
                    val vipDate = if (vipExpireTime > 0) {
                        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(java.util.Date(vipExpireTime))
                    } else "未购买"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("VIP状态: ${if (isVip) "有效" else "已过期"}", style = MaterialTheme.typography.bodyMedium,
                            color = if (isVip) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error)
                        Text("到期: $vipDate", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    // 修改密码 + 解绑设备按钮
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showChangePasswordDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("修改密码")
                        }
                        OutlinedButton(
                            onClick = {
                                unbindPhoneInput = phone
                                unbindPasswordInput = settingsManager.loginPassword
                                unbindFromLoggedIn = true
                                showUnbindDialog = true
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("解绑设备")
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            SettingsDescription("VIP绑定账号，卸载重装后登录即可恢复")

            // 修改密码对话框
            if (showChangePasswordDialog) {
                AlertDialog(
                    onDismissRequest = {
                        showChangePasswordDialog = false
                        oldPasswordInput = ""
                        newPasswordInput = ""
                        changePasswordMessage = null
                    },
                    title = { Text("修改密码") },
                    text = {
                        Column {
                            OutlinedTextField(
                                value = oldPasswordInput,
                                onValueChange = { oldPasswordInput = it },
                                label = { Text("旧密码") },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = newPasswordInput,
                                onValueChange = { newPasswordInput = it },
                                label = { Text("新密码（6-20字符）") },
                                singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (changePasswordMessage != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    changePasswordMessage!!,
                                    color = if (changePasswordMessage!!.contains("成功"))
                                        MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (oldPasswordInput.isEmpty()) {
                                    changePasswordMessage = "请输入旧密码"
                                    return@Button
                                }
                                if (newPasswordInput.length < 6 || newPasswordInput.length > 20) {
                                    changePasswordMessage = "新密码6-20字符"
                                    return@Button
                                }
                                changePasswordLoading = true
                                changePasswordMessage = null
                                scope.launch(Dispatchers.IO) {
                                    val result = userManager.changePassword(phone, oldPasswordInput, newPasswordInput)
                                    withContext(Dispatchers.Main) {
                                        changePasswordLoading = false
                                        if (result.isSuccess) {
                                            changePasswordMessage = "密码修改成功"
                                            settingsManager.loginPassword = newPasswordInput
                                            oldPasswordInput = ""
                                            newPasswordInput = ""
                                        } else {
                                            changePasswordMessage = result.exceptionOrNull()?.message ?: "修改失败"
                                        }
                                    }
                                }
                            },
                            enabled = !changePasswordLoading
                        ) {
                            if (changePasswordLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("确认")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            showChangePasswordDialog = false
                            oldPasswordInput = ""
                            newPasswordInput = ""
                            changePasswordMessage = null
                        }) {
                            Text("取消")
                        }
                    }
                )
            }
            // 解绑设备对话框
            if (showUnbindDialog) {
                AlertDialog(
                    onDismissRequest = {
                        showUnbindDialog = false
                        unbindPhoneInput = ""
                        unbindPasswordInput = ""
                    },
                    title = { Text(if (unbindFromLoggedIn) "解绑设备" else "设备已绑定") },
                    text = {
                        Column {
                            if (unbindFromLoggedIn) {
                                Text("解绑后当前设备将退出登录，需要重新登录才能继续使用。")
                            } else {
                                Text("此账号已绑定其他设备，需要先解绑才能在此设备登录。")
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("确认解绑后，原设备将无法使用此账号。")
                            Spacer(modifier = Modifier.height(16.dp))
                    // 登录失败时触发：需要填写账号密码
                    if (!unbindFromLoggedIn) {
                        OutlinedTextField(
                            value = unbindPhoneInput,
                            onValueChange = { unbindPhoneInput = it.filter { c -> c.isDigit() }.take(11) },
                            label = { Text("手机号") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = unbindPasswordInput,
                            onValueChange = { unbindPasswordInput = it },
                            label = { Text("密码") },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (unbindPhoneInput.length != 11 || unbindPasswordInput.length < 6) return@Button
                                unbindLoading = true
                                scope.launch(Dispatchers.IO) {
                                    val result = userManager.unbindDevice(unbindPhoneInput, unbindPasswordInput)
                                    withContext(Dispatchers.Main) {
                                        unbindLoading = false
                                        if (result.isSuccess) {
                                            showUnbindDialog = false
                                            if (unbindFromLoggedIn) {
                                                // 已登录状态解绑：退出登录，提示重新登录
                                                userManager.logout(settingsManager)
                                                isLoggedIn = false
                                                phone = ""
                                                loginPhoneInput = unbindPhoneInput
                                                loginPasswordInput = unbindPasswordInput
                                                errorMessage = "解绑成功，请重新登录"
                                                unbindFromLoggedIn = false
                                            } else {
                                                // 登录失败状态解绑：自动重新登录
                                                errorMessage = "解绑成功，请重新登录"
                                                loginPhoneInput = unbindPhoneInput
                                                loginPasswordInput = unbindPasswordInput
                                            }
                                        } else {
                                            errorMessage = result.exceptionOrNull()?.message ?: "解绑失败"
                                        }
                                    }
                                }
                            },
                            enabled = !unbindLoading
                        ) {
                            if (unbindLoading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Text(if (unbindFromLoggedIn) "确认解绑" else "解绑并登录")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showUnbindDialog = false }) {
                            Text("取消")
                        }
                    }
                )
            }
        } else {
            // 未登录状态 - 登录表单
            OutlinedTextField(
                value = loginPhoneInput,
                onValueChange = { loginPhoneInput = it.filter { c -> c.isDigit() }.take(11) },
                label = { Text("手机号（11位）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = loginPasswordInput,
                onValueChange = { loginPasswordInput = it },
                label = { Text("密码（6-20字符）") },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(errorMessage!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { submitAuthForm(false) },
                    enabled = !isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isLoading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("登录")
                }
                OutlinedButton(
                    onClick = { submitAuthForm(true) },
                    enabled = !isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isLoading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("注册账号")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            // 自动登录开关
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("自动登录（保存账号密码）", style = MaterialTheme.typography.bodySmall)
                Switch(
                    checked = settingsManager.autoLoginEnabled,
                    onCheckedChange = { settingsManager.autoLoginEnabled = it }
                )
            }
        }

        // 注册成功弹窗
        registerSuccessDialog?.let { phone ->
            AlertDialog(
                onDismissRequest = { registerSuccessDialog = null },
                title = { Text("注册成功") },
                text = { Text("账号 $phone 注册成功，已自动登录。") },
                confirmButton = {
                    TextButton(onClick = { registerSuccessDialog = null }) { Text("确定") }
                }
            )
        }

        // 设备信息
        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
        SectionTitle("设备信息")
        SettingsDescription("当前设备UUID: ${userManager.getUuid()}")

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        // 交流群
        SectionTitle("交流群")
        SettingsDescription("QQ群：1群 94846686  普及群 779590771")
        SettingsDescription("加入群聊，获得更多开局库，引擎等资料")
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val qqIntent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("mqqapi://card/show_pslcard?src_type=internal&version=1&uin=94846686&type=group&card_type=group")
                    )
                    try {
                        context.startActivity(qqIntent)
                    } catch (_: Exception) {
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://qm.qq.com/cgi-bin/qm/qr?k=94846686&jump_from=webapi")
                            )
                        )
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("一键加入1群")
            }
            OutlinedButton(
                onClick = {
                    val qqIntent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("mqqapi://card/show_pslcard?src_type=internal&version=1&uin=779590771&type=group&card_type=group")
                    )
                    try {
                        context.startActivity(qqIntent)
                    } catch (_: Exception) {
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://qm.qq.com/cgi-bin/qm/qr?k=779590771&jump_from=webapi")
                            )
                        )
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("一键加入普及群")
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

        // 关于（原来的内容）
        SectionTitle("关于")

        val versionName = remember {
            try {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            } catch (_: Exception) { "1.0" }
        }
        val currentVersionCode = remember {
            try {
                context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
            } catch (_: Exception) { 1 }
        }
        Text("极简象棋 $versionName", style = MaterialTheme.typography.bodyMedium)
        SettingsDescription("支持通用UCCI引擎")
        SettingsDescription("作者：夕幻")
        SettingsDescription("UI贡献者：网上邻居 刘刚大师")
       

        Spacer(modifier = Modifier.height(8.dp))

        // 检查更新按钮
        var showUpdateDialog by remember { mutableStateOf(false) }
        var updateInfo by remember { mutableStateOf<Map<String, Any>?>(null) }
        var checking by remember { mutableStateOf(false) }
        var showWebView by remember { mutableStateOf(false) }
        var webViewUrl by remember { mutableStateOf("") }
        var noUpdateNeeded by remember { mutableStateOf(false) }

        OutlinedButton(
            onClick = {
                checking = true
                noUpdateNeeded = false
                // 调用版本检查API
                viewModel.checkUpdate { info ->
                    checking = false
                    if (info != null) {
                        val serverVersionCode = info["versionCode"] as Int
                        if (currentVersionCode < serverVersionCode) {
                            // 客户端版本低于服务器版本，需要更新
                            updateInfo = info
                            showUpdateDialog = true
                        } else {
                            // 客户端版本>=服务器版本，已是最新
                            noUpdateNeeded = true
                        }
                    }
                }
            },
            enabled = !checking
        ) {
            if (checking) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("检查中...")
            } else {
                Text("检查更新")
            }
        }

        // 已是最新版本提示
        if (noUpdateNeeded) {
            Text("已是最新版本", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        // 更新对话框
        if (showUpdateDialog && updateInfo != null) {
            val isForceUpdate = updateInfo!!["forceUpdate"] as? Boolean ?: false
            AlertDialog(
                onDismissRequest = { if (!isForceUpdate) showUpdateDialog = false },
                title = { Text(if (isForceUpdate) "强制更新" else "版本更新") },
                text = {
                    Column {
                        if (isForceUpdate) {
                            Text(
                                "当前版本过低，必须更新后才能继续使用",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Text("最新版本: ${updateInfo!!["versionName"]}")
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("当前版本: $versionName")
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("更新内容:")
                        Text(updateInfo!!["updateLog"] as String, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        showUpdateDialog = false
                        // 显示 WebView 下载页面
                        webViewUrl = updateInfo!!["downloadUrl"] as String
                        showWebView = true
                    }) {
                        Text("前往下载")
                    }
                },
                dismissButton = {
                    if (!isForceUpdate) {
                        TextButton(onClick = { showUpdateDialog = false }) {
                            Text("稍后")
                        }
                    }
                }
            )
        }

        // WebView 下载对话框
        if (showWebView) {
            ApkDownloadDialog(
                url = webViewUrl,
                onDismiss = { showWebView = false }
            )
        }
    }
}

// ═══ 公共组件 ═══

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun SettingsDescription(text: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
    )
}

/** 格式化哈希表选项：>=1024MB 显示为 GB */
private fun formatHashOption(mb: Int): String {
    return if (mb >= 1024 && mb % 1024 == 0) "${mb / 1024} GB"
    else if (mb >= 1024) "%.1f GB".format(mb / 1024.0)
    else "$mb MB"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> SettingsChipSelect(
    label: String = "",
    options: List<T>,
    selected: T,
    formatLabel: (T) -> String,
    onSelect: (T) -> Unit
) {
    Column {
        if (label.isNotEmpty()) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(formatLabel(option)) }
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitch(
    label: String,
    checked: Boolean,
    onChanged: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChanged)
    }
}

/** APK 下载对话框（使用 WebView） */
@Composable
private fun ApkDownloadDialog(
    url: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(true) }
    var downloadStatus by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
        ) {
            Column {
                // 标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("下载更新", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }

                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider()
                }

                // 下载状态
                if (downloadStatus.isNotEmpty()) {
                    Text(
                        downloadStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                // WebView
                AndroidView(
                    factory = { ctx ->
                        android.webkit.WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true

                            webViewClient = object : android.webkit.WebViewClient() {
                                override fun onPageStarted(view: android.webkit.WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    isLoading = true
                                }
                                override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                                    isLoading = false
                                }
                            }

                            setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, contentLength ->
                                var fileName = contentDisposition?.let {
                                    Regex("filename=\"?([^\"]+)\"?").find(it)?.groupValues?.get(1)
                                } ?: downloadUrl.substringAfterLast("/").substringBefore("?")

                                downloadStatus = "正在下载: $fileName ..."
                                val cacheFile = java.io.File(context.cacheDir, "update_${System.currentTimeMillis()}_$fileName")

                                Thread {
                                    try {
                                        var conn = java.net.URL(downloadUrl).openConnection() as java.net.HttpURLConnection
                                        conn.setRequestProperty("User-Agent", userAgent)
                                        conn.setRequestProperty("Referer", downloadUrl)
                                        conn.connectTimeout = 30000
                                        conn.readTimeout = 60000
                                        conn.instanceFollowRedirects = false

                                        // 处理重定向
                                        var redirectCount = 0
                                        while (redirectCount < 10) {
                                            val responseCode = conn.responseCode
                                            if (responseCode == java.net.HttpURLConnection.HTTP_MOVED_PERM ||
                                                responseCode == java.net.HttpURLConnection.HTTP_MOVED_TEMP ||
                                                responseCode == java.net.HttpURLConnection.HTTP_SEE_OTHER) {
                                                val newUrl = conn.getHeaderField("Location")
                                                val urlFileName = newUrl.substringAfterLast("/").substringBefore("?")
                                                if (urlFileName.contains(".") && urlFileName.length > 3) {
                                                    fileName = urlFileName
                                                }
                                                val disposition = conn.getHeaderField("Content-Disposition")
                                                disposition?.let {
                                                    Regex("filename=\"?([^\"]+)\"?").find(it)?.groupValues?.get(1)?.let { fn ->
                                                        fileName = fn
                                                    }
                                                }
                                                conn.disconnect()
                                                conn = java.net.URL(newUrl).openConnection() as java.net.HttpURLConnection
                                                conn.setRequestProperty("User-Agent", userAgent)
                                                conn.connectTimeout = 30000
                                                conn.readTimeout = 60000
                                                conn.instanceFollowRedirects = false
                                                redirectCount++
                                                continue
                                            }
                                            break
                                        }

                                        // 从最终响应提取文件名
                                        val finalDisposition = conn.getHeaderField("Content-Disposition")
                                        finalDisposition?.let {
                                            Regex("filename=\"?([^\"]+)\"?").find(it)?.groupValues?.get(1)?.let { fn ->
                                                fileName = fn
                                            }
                                        }

                                        conn.inputStream.buffered().use { input ->
                                            cacheFile.outputStream().buffered().use { output ->
                                                val buffer = ByteArray(8192)
                                                var total = 0L
                                                while (true) {
                                                    val read = input.read(buffer)
                                                    if (read == -1) break
                                                    output.write(buffer, 0, read)
                                                    total += read
                                                    if (total % (1024 * 1024) == 0L) {
                                                        val mb = total / (1024 * 1024)
                                                        downloadStatus = "正在下载: $fileName (${mb}MB)"
                                                    }
                                                }
                                            }
                                        }

                                        downloadStatus = "下载完成，正在解压..."
                                        // 解压 RAR/ZIP 并安装 APK
                                        val apkFile = extractAndInstallApk(context, cacheFile, fileName)
                                        if (apkFile != null) {
                                            downloadStatus = "解压完成，正在安装..."
                                            installApk(context, apkFile)
                                        } else {
                                            downloadStatus = "解压失败：未找到APK文件"
                                        }
                                    } catch (e: Exception) {
                                        downloadStatus = "下载失败: ${e.message}"
                                        android.util.Log.e("ApkDownload", "下载失败", e)
                                    }
                                }.start()
                            }

                            loadUrl(url)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }
}