package com.sojourners.xiangqi.ui.enginemanage

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.DownloadListener
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import com.sojourners.xiangqi.data.local.entity.EngineEntity
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.data.settings.UserManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineManageScreen(
    onBack: () -> Unit,
    viewModel: EngineManageViewModel = hiltViewModel()
) {
    val engines by viewModel.engines.collectAsState()
    val currentEngineKey by viewModel.currentEngineKey.collectAsState()
    val importState by viewModel.importState.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val context = LocalContext.current

    // 初始化appContext
    LaunchedEffect(Unit) {
        viewModel.setAppContext(context)
    }

    // ZIP 文件选择器
    val zipFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importZipFile(context, uri)
        }
    }

    // 对话框状态
    var showImportDialog by remember { mutableStateOf(false) }
    var showWebView by remember { mutableStateOf(false) }
    var webViewUrl by remember { mutableStateOf("") }
    var webViewDownloadedZip by remember { mutableStateOf("") }
    var showRenameDialog by remember { mutableStateOf<EngineEntity?>(null) }
    var showIronSettings by remember { mutableStateOf(false) }

    // WebView 下载完成后自动开始解压
    LaunchedEffect(webViewDownloadedZip) {
        if (webViewDownloadedZip.isNotEmpty()) {
            viewModel.importWebViewZip(context, webViewDownloadedZip)
            viewModel.extractFromWebView(null)
        }
    }

    // 从服务器获取默认引擎包文件地址
    LaunchedEffect(Unit) {
        try {
            val versionInfo = com.sojourners.xiangqi.data.settings.VersionChecker.checkVersion()
            if (versionInfo != null && versionInfo.defaultEngineUrl.isNotEmpty()) {
                webViewUrl = versionInfo.defaultEngineUrl
            }
        } catch (e: Exception) {
            // 获取失败时使用默认地址
            webViewUrl = "https://your-download-link.com/engine"
        }
    }

    // 导入成功后自动关闭
    val importSuccess by viewModel.importSuccess.collectAsState()
    LaunchedEffect(importSuccess) {
        if (importSuccess) {
            showImportDialog = false
            viewModel.resetImportState()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("引擎管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        showImportDialog = true
                        viewModel.resetImportState()
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "导入引擎")
                    }
                }
            )
        }
    ) { padding ->
        if (engines.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("暂无引擎配置", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                // 错误消息显示
                errorMessage?.let { error ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                error,
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            IconButton(onClick = { viewModel.clearError() }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "关闭",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(engines, key = { it.id }) { engine ->
                        EngineItem(
                            engine = engine,
                            isCurrent = engine.key == currentEngineKey,
                            onSelect = { viewModel.selectEngine(engine.key) },
                            onRename = { showRenameDialog = engine },
                            onIronSettings = { showIronSettings = true },
                            onDelete = { viewModel.deleteEngine(engine) }
                        )
                    }
                }
            }
        }
    }

    // 重命名对话框
    showRenameDialog?.let { engine ->
        var newName by remember { mutableStateOf(engine.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = null },
            title = { Text("重命名引擎") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("引擎名称") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameEngine(engine, newName)
                    showRenameDialog = null
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = null }) { Text("取消") }
            }
        )
    }

    // 导入引擎对话框（根据阶段显示不同内容）
    if (showImportDialog) {
        when (importState.phase) {
            ImportPhase.IDLE, ImportPhase.DOWNLOADING, ImportPhase.EXTRACTING -> {
                ImportStartDialog(
                    state = importState,
                    webViewUrl = webViewUrl,
                    webViewDownloadedZip = webViewDownloadedZip,
                    showWebView = showWebView,
                    onWebViewUrlChange = { webViewUrl = it },
                    onSelectZipFile = { zipFilePicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    onExtract = { viewModel.extractFromUri(null) },
                    onExtractFromWebView = { viewModel.extractFromWebView(null) },
                    onShowWebView = { showWebView = it },
                    onWebViewDownloaded = { path ->
                        webViewDownloadedZip = path
                        viewModel.importWebViewZip(context, path)
                    },
                    onDismiss = {
                        showImportDialog = false
                        viewModel.resetImportState()
                    }
                )
            }
            ImportPhase.WAITING_CONFIRM -> {
                ImportConfirmDialog(
                    state = importState,
                    onSelectBinary = { viewModel.selectBinary(it) },
                    onConfirm = { viewModel.confirmImport() },
                    onDismiss = {
                        showImportDialog = false
                        viewModel.resetImportState()
                    }
                )
            }
            ImportPhase.IMPORTING -> {
                AlertDialog(
                    onDismissRequest = { },
                    title = { Text("正在导入...") },
                    text = { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) },
                    confirmButton = { }
                )
            }
            ImportPhase.COMPLETED -> { /* 自动关闭，由 LaunchedEffect 处理 */ }
        }
    }

    // 铁子设置对话框
    if (showIronSettings) {
        IronSettingsDialog(onDismiss = { showIronSettings = false })
    }
}

/** 导入外部引擎 */
@Composable
private fun ImportStartDialog(
    state: ImportState,
    webViewUrl: String,
    webViewDownloadedZip: String,
    showWebView: Boolean,
    onWebViewUrlChange: (String) -> Unit,
    onSelectZipFile: () -> Unit,
    onExtract: () -> Unit,
    onExtractFromWebView: () -> Unit,
    onShowWebView: (Boolean) -> Unit,
    onWebViewDownloaded: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isWorking = state.phase == ImportPhase.EXTRACTING

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text("导入外部引擎") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // 方式1: 网页下载
                Text("方式1: 网页下载", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)

                OutlinedTextField(
                    value = webViewUrl,
                    onValueChange = onWebViewUrlChange,
                    label = { Text("下载页网址") },
                    placeholder = { Text("蓝奏云、网盘分享链接等") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isWorking,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onShowWebView(true) },
                        modifier = Modifier.weight(1f),
                        enabled = !isWorking && webViewUrl.isNotBlank()
                    ) {
                        Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("打开网页")
                    }
                    if (webViewDownloadedZip.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = onExtractFromWebView,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("解压导入")
                        }
                    }
                }

                if (webViewDownloadedZip.isNotEmpty()) {
                    Text("已下载: ${webViewDownloadedZip.substringAfterLast("/")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // 方式2: 本地 ZIP 文件
                Text("方式2: 选择本地 ZIP", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)

                OutlinedButton(
                    onClick = onSelectZipFile,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isWorking
                ) {
                    Icon(Icons.Default.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (state.zipUri != null) "已选择 ZIP 文件 ✓" else "选择 ZIP 文件")
                }

                if (state.zipUri != null) {
                    FilledTonalButton(
                        onClick = onExtract,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isWorking
                    ) {
                        Text("解压导入")
                    }
                }

                // 进度显示
                if (state.phase == ImportPhase.EXTRACTING) {
                    Text("正在解压...", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(
                        progress = { state.extractingProgress / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 协议说明
                Text(
                    "协议: UCCI（中国象棋引擎标准协议）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // 错误
                if (state.error != null) {
                    Text(state.error!!, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isWorking) {
                Text("取消")
            }
        }
    )

    // WebView 全屏对话框
    if (showWebView) {
        WebViewDialog(
            url = webViewUrl,
            onDownloadZip = { path ->
                onWebViewDownloaded(path)
                onShowWebView(false)
            },
            onDismiss = { onShowWebView(false) }
        )
    }
}

/** 步骤2：选择引擎主程序（仅多候选时显示） */
@Composable
private fun ImportConfirmDialog(
    state: ImportState,
    onSelectBinary: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择引擎主程序") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "ZIP 包含多个可执行文件，请选择引擎主程序：",
                    style = MaterialTheme.typography.bodyMedium
                )

                // 候选引擎列表
                Column(modifier = Modifier.selectableGroup()) {
                    state.candidateBinaries.forEach { binary ->
                        val isSelected = state.selectedBinary == binary
                        val isDotprod = binary.lowercase().contains("dotprod")

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = isSelected,
                                    onClick = { onSelectBinary(binary) },
                                    role = Role.RadioButton
                                )
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { onSelectBinary(binary) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (isDotprod) "$binary (dotprod 变体)" else binary,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                // 自动检测结果
                if (state.detectedNnue != null) {
                    Text(
                        "NNUE 权重: ${state.detectedNnue}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.detectedDotprod != null) {
                    Text(
                        "dotprod 变体: ${state.detectedDotprod}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 其他文件
                val otherFiles = state.extractedFiles.filter {
                    it.type != FileType.BINARY_CANDIDATE &&
                    it.name != state.detectedNnue &&
                    it.name != state.detectedDotprod
                }
                if (otherFiles.isNotEmpty()) {
                    Text("其他文件:", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    otherFiles.forEach { f ->
                        Text("  ${f.name} (${formatFileSize(f.size)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // 提示
                if (state.candidateBinaries.size > 1) {
                    Text(
                        "提示: 通常选择不带 \"dotprod\" 字样的作为主程序",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (state.error != null) {
                    Text(state.error!!, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = state.selectedBinary != null
            ) {
                Text("确认导入")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

private fun formatFileSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)} MB"
}

/** WebView 全屏下载对话框 */
@Composable
private fun WebViewDialog(
    url: String,
    onDownloadZip: (String) -> Unit,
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
                    Text("网页下载", style = MaterialTheme.typography.titleMedium)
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
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                }
                                // 阻止跳转到外部浏览器
                                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                                    return false
                                }
                            }

                            setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, contentLength ->
                                // 从 contentDisposition 提取文件名
                                var fileName = contentDisposition?.let {
                                    Regex("filename=\"?([^\"]+)\"?").find(it)?.groupValues?.get(1)
                                } ?: downloadUrl.substringAfterLast("/").substringBefore("?")

                                downloadStatus = "正在下载: $fileName ..."
                                val cacheFile = File(context.cacheDir, "webview_download_${System.currentTimeMillis()}_$fileName")

                                Thread {
                                    try {
                                        var conn = java.net.URL(downloadUrl).openConnection() as java.net.HttpURLConnection
                                        conn.setRequestProperty("User-Agent", userAgent)
                                        conn.setRequestProperty("Referer", downloadUrl)
                                        conn.connectTimeout = 30000
                                        conn.readTimeout = 60000
                                        conn.instanceFollowRedirects = false

                                        // 手动处理重定向，跟踪最终URL和文件名
                                        var redirectCount = 0
                                        while (redirectCount < 10) {
                                            val responseCode = conn.responseCode
                                            if (responseCode == java.net.HttpURLConnection.HTTP_MOVED_PERM ||
                                                responseCode == java.net.HttpURLConnection.HTTP_MOVED_TEMP ||
                                                responseCode == java.net.HttpURLConnection.HTTP_SEE_OTHER) {
                                                val newUrl = conn.getHeaderField("Location")

                                                // 从重定向URL中提取文件名（如果contentDisposition没给）
                                                val urlFileName = newUrl.substringAfterLast("/").substringBefore("?")
                                                if (urlFileName.contains(".") && !urlFileName.contains("?") && urlFileName.length > 3) {
                                                    fileName = urlFileName
                                                }

                                                // 从Content-Disposition头提取文件名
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

                                        // 从最终响应的Content-Disposition提取文件名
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

                                        downloadStatus = "下载完成: $fileName (${cacheFile.length() / 1024}KB)"
                                        onDownloadZip(cacheFile.absolutePath)
                                    } catch (e: Exception) {
                                        downloadStatus = "下载失败: ${e.message}"
                                        android.util.Log.e("WebViewDownload", "下载失败", e)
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

@Composable
private fun EngineItem(
    engine: EngineEntity,
    isCurrent: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: (() -> Unit)?,
    onIronSettings: (() -> Unit)? = null
) {
    // 铁子引擎需要授权验证，极简引擎不需要
    val requiresAuth = engine.key == "iron"

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                else MaterialTheme.colorScheme.surface
        )
    ) {
        if (requiresAuth) {
            // 铁子引擎：只保留切换和配置入口
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(engine.name, style = MaterialTheme.typography.titleMedium)
                    if (isCurrent) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("当前", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("开放", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!isCurrent) {
                        FilledTonalButton(onClick = onSelect, modifier = Modifier.weight(1f)) {
                            Text("切换")
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (onIronSettings != null) {
                        OutlinedButton(onClick = onIronSettings, modifier = Modifier.weight(1f)) {
                            Text("铁子")
                        }
                    }
                }
            }
        } else {
            // 其他引擎
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(engine.name, style = MaterialTheme.typography.titleMedium)
                    if (isCurrent) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("当前", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isCurrent) {
                        FilledTonalButton(onClick = onSelect) {
                            Text("切换")
                        }
                    }
                    TextButton(onClick = onRename) {
                        Text("重命名", color = MaterialTheme.colorScheme.primary)
                    }
                    if (onDelete != null) {
                        TextButton(onClick = onDelete) {
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

// VIP 商品数据
data class VipProduct(
    val id: String,
    val name: String,
    val price: String,
    val description: String
)

// VIP 购买对话框
@Composable
fun VipPurchaseDialog(
    onDismiss: () -> Unit,
    onPurchaseSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val userManager = remember { UserManager(context) }
    val settingsManager = remember { SettingsManager(context) }

    // VIP 商品列表
    val products = listOf(
        VipProduct("iron_day", "日卡", "2元", "有效期1天"),
        VipProduct("iron_week", "周卡", "5元", "有效期7天"),
        VipProduct("iron_month", "月卡", "10元", "有效期30天"),
        VipProduct("iron_year", "年卡", "50元", "有效期365天"),
        VipProduct("iron_lifetime", "永久卡", "188元", "永久有效")
    )

    var selectedProduct by remember { mutableStateOf<VipProduct?>(null) }
    var qrUrl by remember { mutableStateOf<String?>(null) }
    var orderId by remember { mutableStateOf<String?>(null) }
    var orderExpireTime by remember { mutableStateOf<Long?>(null) }  // 订单过期时间戳
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // 剩余支付时间（秒）
    var remainingSeconds by remember { mutableStateOf(0) }
    var isExpired by remember { mutableStateOf(false) }

    // 倒计时更新
    LaunchedEffect(orderExpireTime) {
        if (orderExpireTime != null) {
            while (true) {
                val now = System.currentTimeMillis()
                val remaining = ((orderExpireTime!! - now) / 1000).toInt()
                if (remaining <= 0) {
                    isExpired = true
                    remainingSeconds = 0
                    break
                } else {
                    isExpired = false
                    remainingSeconds = remaining
                }
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    // 自动轮询订单状态（每3秒查询一次）
    var isPaid by remember { mutableStateOf(false) }
    LaunchedEffect(orderId, isExpired, isPaid) {
        if (orderId != null && !isExpired && !isPaid) {
            while (orderId != null && !isExpired && !isPaid) {
                kotlinx.coroutines.delay(3000)  // 每3秒查询一次
                val result = queryOrder(orderId!!)
                if (result.status == "paid") {
                    isPaid = true
                    // 计算VIP过期时间并保存
                    val expireTime = calculateVipExpireTime(selectedProduct!!.id)
                    settingsManager.vipExpireTime = expireTime
                    // 延迟一下再关闭，让用户看到成功提示
                    kotlinx.coroutines.delay(1500)
                    onPurchaseSuccess()
                    break
                }
            }
        }
    }

    // 生成二维码图片
    LaunchedEffect(qrUrl) {
        if (qrUrl != null) {
            withContext(Dispatchers.IO) {
                try {
                    val bitmap = generateQrCodeBitmap(qrUrl!!, 256)
                    qrBitmap = bitmap
                } catch (e: Exception) {
                    android.util.Log.e("VipPurchase", "生成二维码失败", e)
                }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 标题
                Text(
                    "VIP会员购买",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(8.dp))

                // 登录状态显示
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    "购买VIP后可解锁更多强大功能",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                if (qrUrl == null) {
                    // 商品选择界面
                    Text("选择会员类型", style = MaterialTheme.typography.titleSmall)

                    Spacer(modifier = Modifier.height(12.dp))

                    // 商品列表
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        products.forEach { product ->
                            val isSelected = selectedProduct == product
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected)
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                ),
                                onClick = { selectedProduct = product }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(product.name, style = MaterialTheme.typography.titleMedium)
                                        Text(product.description, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        product.price,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    // 错误提示
                    if (errorMessage != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(errorMessage!!, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // 购买按钮
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("取消")
                        }
                        Button(
                            onClick = {
                                if (selectedProduct != null) {
                                    isLoading = true
                                    errorMessage = null
                                    scope.launch {
                                        try {
                                            // 已登录时用 account_<username> 作为 order_uid，确保VIP写入账号记录
                                            val orderUid = if (settingsManager.isLoggedIn) {
                                                "account_${settingsManager.loginUsername}"
                                            } else {
                                                userManager.getUuid()
                                            }
                                            val result = createOrder(selectedProduct!!.id, orderUid)
                                            if (result.status == "ok") {
                                                qrUrl = result.qr
                                                orderId = result.orderId
                                                // 设置过期时间（7200秒 = 2小时）
                                                orderExpireTime = System.currentTimeMillis() + 7200 * 1000
                                                isExpired = false
                                            } else {
                                                errorMessage = "下单失败: ${result.message}"
                                            }
                                        } catch (e: Exception) {
                                            errorMessage = "网络错误: ${e.message}"
                                        }
                                        isLoading = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = selectedProduct != null && !isLoading
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("立即购买")
                            }
                        }
                    }
                } else {
                    // 支付二维码界面
                    Text("请使用微信扫码支付", style = MaterialTheme.typography.titleSmall)

                    Spacer(modifier = Modifier.height(16.dp))

                    // 二维码图片
                    if (qrBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(200.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White)
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = qrBitmap!!.asImageBitmap(),
                                contentDescription = "支付二维码",
                                modifier = Modifier.size(180.dp)
                            )
                        }
                    } else {
                        CircularProgressIndicator(modifier = Modifier.size(80.dp))
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 商品信息
                    Text(
                        "${selectedProduct?.name} - ${selectedProduct?.price}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // 倒计时显示
                    if (isExpired) {
                        Text(
                            "订单已过期，请返回重新下单",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        val minutes = remainingSeconds / 60
                        val seconds = remainingSeconds % 60
                        Text(
                            "剩余支付时间: ${minutes}分${seconds}秒",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (remainingSeconds < 300) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // 支付状态显示
                    if (isPaid) {
                        // 支付成功
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF4CAF50),
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "支付成功！VIP已激活",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFF4CAF50)
                        )
                    } else if (isExpired) {
                        // 订单过期
                        Text(
                            "订单已过期，请返回重新下单",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                qrUrl = null
                                orderId = null
                                qrBitmap = null
                                orderExpireTime = null
                                isExpired = false
                                isPaid = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("返回重新选择")
                        }
                    } else {
                        // 等待支付
                        val minutes = remainingSeconds / 60
                        val seconds = remainingSeconds % 60
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "剩余支付时间: ",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                "${minutes}:${String.format("%02d", seconds)}",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (remainingSeconds < 300) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.primary
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            "支付完成后将自动激活VIP...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // 返回按钮
                        OutlinedButton(
                            onClick = {
                                qrUrl = null
                                orderId = null
                                qrBitmap = null
                                orderExpireTime = null
                                isExpired = false
                                isPaid = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ArrowBack, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("取消支付")
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // 手动验证按钮（备选方案）
                        var isVerifying by remember { mutableStateOf(false) }
                        var verifyMessage by remember { mutableStateOf<String?>(null) }

                        Button(
                            onClick = {
                                if (orderId != null) {
                                    isVerifying = true
                                    verifyMessage = null
                                    scope.launch {
                                        val settingsManager = SettingsManager(context)
                                        val result = queryOrder(orderId!!)
                                        if (result.status == "paid") {
                                            val expireTime = calculateVipExpireTime(selectedProduct!!.id)
                                            settingsManager.vipExpireTime = expireTime
                                            isPaid = true
                                            verifyMessage = "支付成功！VIP已激活"
                                            kotlinx.coroutines.delay(1500)
                                            onPurchaseSuccess()
                                        } else {
                                            verifyMessage = "订单未支付，请完成支付后再点击"
                                        }
                                        isVerifying = false
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isVerifying
                        ) {
                            if (isVerifying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("我已完成支付")
                            }
                        }

                        if (verifyMessage != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                verifyMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (verifyMessage!!.contains("成功")) Color(0xFF4CAF50)
                                        else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

// 调用支付服务创建订单
data class OrderResult(
    val status: String,
    val message: String = "",
    val qr: String? = null,
    val orderId: String? = null
)

suspend fun createOrder(productId: String, orderUid: String): OrderResult = withContext(Dispatchers.IO) {
    try {

        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        // 使用JSON格式发送请求（包含order_uid）
        val jsonBody = JSONObject()
        jsonBody.put("product_id", productId)
        jsonBody.put("pay_type", "native")
        jsonBody.put("order_uid", orderUid)

        val requestBody = okhttp3.RequestBody.create(
            "application/json; charset=utf-8".toMediaType(),
            jsonBody.toString()
        )

        val request = Request.Builder()
            .url("https://your-server.com:8005/api/order")
            .post(requestBody)
            .build()


        val response = client.newCall(request).execute()
        val body = response.body?.string() ?: ""


        val json = JSONObject(body)
        val status = json.optString("status")

        if (status == "ok") {
            val qr = json.optString("qr")
            val orderId = json.optString("order_id")
            OrderResult(
                status = "ok",
                qr = qr,
                orderId = orderId
            )
        } else {
            val message = json.optString("message", "未知错误: $status")
            android.util.Log.e("VipPurchase", "下单失败: $message")
            OrderResult(
                status = "error",
                message = message
            )
        }
    } catch (e: Exception) {
        android.util.Log.e("VipPurchase", "下单异常: ${e.message}", e)
        OrderResult(status = "error", message = e.message ?: "网络错误")
    }
}

// 生成二维码 Bitmap
fun generateQrCodeBitmap(content: String, size: Int): Bitmap {
    // 使用简单的二维码生成方法（需要第三方库或自己实现）
    // 这里使用 zxing 库的方式（如果没有库，可以用 WebView 方式）
    val hints = hashMapOf<com.google.zxing.EncodeHintType, Any>(
        com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8",
        com.google.zxing.EncodeHintType.MARGIN to 1
    )
    val bitMatrix = com.google.zxing.qrcode.QRCodeWriter().encode(
        content,
        com.google.zxing.BarcodeFormat.QR_CODE,
        size,
        size,
        hints
    )
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (x in 0 until size) {
        for (y in 0 until size) {
            bitmap.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    return bitmap
}

// 查询订单状态
suspend fun queryOrder(orderId: String): OrderQueryResult = withContext(Dispatchers.IO) {
    try {

        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        val request = Request.Builder()
            .url("https://your-server.com:8005/api/query/$orderId")
            .get()
            .build()

        val response = client.newCall(request).execute()
        val body = response.body?.string() ?: ""


        val json = JSONObject(body)
        val status = json.optString("status")

        if (status == "ok") {
            val orderJson = json.optJSONObject("order")
            val orderStatus = orderJson?.optString("status") ?: "unknown"
            OrderQueryResult(status = orderStatus)
        } else {
            OrderQueryResult(status = "error")
        }
    } catch (e: Exception) {
        android.util.Log.e("VipPurchase", "查询订单异常: ${e.message}", e)
        OrderQueryResult(status = "error")
    }
}

data class OrderQueryResult(val status: String)

// 根据商品ID计算VIP过期时间
fun calculateVipExpireTime(productId: String): Long {
    val now = System.currentTimeMillis()
    val oneDay = 24 * 60 * 60 * 1000L
    return when (productId) {
        "iron_day" -> now + oneDay
        "iron_week" -> now + 7 * oneDay
        "iron_month" -> now + 30 * oneDay
        "iron_year" -> now + 365 * oneDay
        "iron_lifetime" -> Long.MAX_VALUE
        else -> now + oneDay
    }
}
