package com.sojourners.xiangqi.ui.components

import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sojourners.xiangqi.data.settings.VersionChecker
import com.sojourners.xiangqi.data.settings.VersionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 强制更新全屏阻塞界面
 * 不可关闭，用户必须更新后才能继续使用
 */
@Composable
fun ForceUpdateScreen(
    versionInfo: VersionInfo,
    onUpdateComplete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 下载状态
    var downloadState by remember { mutableStateOf<DownloadState>(DownloadState.Idle) }
    var downloadProgress by remember { mutableStateOf(0f) }
    var statusText by remember { mutableStateOf("") }

    val currentVersionName = VersionChecker.getCurrentVersionName(context)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // 标题
            Text(
                text = "需要更新",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "请更新至最新版本后继续使用",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(24.dp))

            // 版本信息卡片
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    // 当前版本
                    InfoRow(label = "当前版本", value = currentVersionName)
                    Spacer(modifier = Modifier.height(8.dp))

                    // 新版本
                    InfoRow(label = "最新版本", value = versionInfo.versionName)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 更新日志
            if (versionInfo.updateLog.isNotBlank()) {
                Text(
                    text = "更新内容",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            text = versionInfo.updateLog,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }

            // 下载进度
            if (downloadState == DownloadState.Downloading || downloadState == DownloadState.Extracting) {
                LinearProgressIndicator(
                    progress = { downloadProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            // 状态文字
            if (statusText.isNotBlank()) {
                Text(
                    text = statusText,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            // 按钮
            when (downloadState) {
                DownloadState.Idle -> {
                    Button(
                        onClick = {
                            scope.launch {
                                downloadState = DownloadState.Downloading
                                startForceDownload(context, versionInfo.downloadUrl) { state, progress, text ->
                                    downloadState = state
                                    downloadProgress = progress
                                    statusText = text
                                    if (state == DownloadState.Complete) {
                                        onUpdateComplete?.invoke()
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("立即更新", fontSize = 16.sp)
                    }
                }

                DownloadState.Downloading,
                DownloadState.Extracting -> {
                    Button(
                        onClick = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        enabled = false
                    ) {
                        Text(
                            if (downloadState == DownloadState.Downloading) "下载中..."
                            else "解压中...",
                            fontSize = 16.sp
                        )
                    }
                }

                DownloadState.Installing -> {
                    Button(
                        onClick = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        enabled = false,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text("安装中...", fontSize = 16.sp)
                    }
                }

                DownloadState.Complete -> {
                    Text(
                        text = "更新完成",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                DownloadState.Failed -> {
                    Button(
                        onClick = {
                            scope.launch {
                                downloadState = DownloadState.Downloading
                                startForceDownload(context, versionInfo.downloadUrl) { state, progress, text ->
                                    downloadState = state
                                    downloadProgress = progress
                                    statusText = text
                                    if (state == DownloadState.Complete) {
                                        onUpdateComplete?.invoke()
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("重试", fontSize = 16.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 强制更新提示
            Text(
                text = "请务必完成更新，否则无法使用",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * 强制更新过程中的下载状态
 */
enum class DownloadState {
    Idle,           // 初始状态
    Downloading,    // 下载中
    Extracting,     // 解压中
    Installing,     // 安装中
    Complete,       // 完成
    Failed          // 失败
}

/**
 * 启动强制下载
 */
private suspend fun startForceDownload(
    context: android.content.Context,
    downloadUrl: String,
    onProgress: (DownloadState, Float, String) -> Unit
) = withContext(Dispatchers.IO) {
    var fileName = downloadUrl.substringAfterLast("/").substringBefore("?")
    if (fileName.isBlank()) fileName = "update.apk"

    val cacheFile = File(context.cacheDir, "force_update_${System.currentTimeMillis()}_$fileName")

    try {
        onProgress(DownloadState.Downloading, 0f, "正在连接...")

        var conn = URL(downloadUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 30000
        conn.readTimeout = 60000
        conn.instanceFollowRedirects = false

        // 处理重定向
        var redirectCount = 0
        while (redirectCount < 10) {
            val responseCode = conn.responseCode
            if (responseCode == HttpURLConnection.HTTP_MOVED_PERM ||
                responseCode == HttpURLConnection.HTTP_MOVED_TEMP ||
                responseCode == HttpURLConnection.HTTP_SEE_OTHER
            ) {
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
                conn = URL(newUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 30000
                conn.readTimeout = 60000
                conn.instanceFollowRedirects = false
                redirectCount++
                continue
            }
            break
        }

        // 提取最终文件名
        val finalDisposition = conn.getHeaderField("Content-Disposition")
        finalDisposition?.let {
            Regex("filename=\"?([^\"]+)\"?").find(it)?.groupValues?.get(1)?.let { fn ->
                fileName = fn
            }
        }

        val totalBytes = conn.contentLengthLong
        onProgress(DownloadState.Downloading, 0f, "准备下载 $fileName")

        conn.inputStream.buffered().use { input ->
            cacheFile.outputStream().buffered().use { output ->
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    total += read
                    if (totalBytes > 0) {
                        val progress = total.toFloat() / totalBytes.toFloat()
                        val mb = total / (1024 * 1024)
                        onProgress(DownloadState.Downloading, progress, "下载中: ${mb}MB / ${totalBytes / (1024 * 1024)}MB")
                    } else {
                        val mb = total / (1024 * 1024)
                        if (total % (1024 * 1024) == 0L) {
                            onProgress(DownloadState.Downloading, 0f, "下载中: ${mb}MB")
                        }
                    }
                }
            }
        }

        onProgress(DownloadState.Extracting, 1f, "下载完成，正在准备...")

        // 解压 RAR/ZIP 并安装 APK
        val apkFile = extractAndInstallApk(context, cacheFile, fileName)
        if (apkFile != null) {
            onProgress(DownloadState.Installing, 1f, "正在安装...")
            installApk(context, apkFile)
            onProgress(DownloadState.Complete, 1f, "安装完成")
        } else {
            onProgress(DownloadState.Failed, 0f, "解压失败：未找到APK文件")
        }
    } catch (e: Exception) {
        Log.e("ForceUpdate", "下载安装失败: ${e.message}", e)
        onProgress(DownloadState.Failed, 0f, "下载失败: ${e.message}")
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
