package com.sojourners.xiangqi.ui.bookmanage

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import com.sojourners.xiangqi.data.local.entity.BookConfigEntity
import kotlinx.coroutines.launch
import java.io.File

private const val LARGE_OBK_THRESHOLD_BYTES = 500L * 1024 * 1024

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookManageScreen(
    onBack: () -> Unit,
    viewModel: BookManageViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showImportDialog by remember { mutableStateOf(false) }
    var showWebView by remember { mutableStateOf(false) }
    var webViewUrl by remember { mutableStateOf("") }
    var webViewDownloadedFile by remember { mutableStateOf("") }
    var renameBook by remember { mutableStateOf<BookConfigEntity?>(null) }
    var renameName by remember { mutableStateOf("") }

    val bookFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val fileName = getFileNameFromUri(context, uri) ?: "unknown.obk"
            if (fileName.endsWith(".obk", ignoreCase = true)) {
                val fileSize = getFileSize(context, uri)
                if (fileSize != null && fileSize > LARGE_OBK_THRESHOLD_BYTES) {
                    val directPath = resolveDirectBookPath(context, uri)
                    if (directPath != null) {
                        viewModel.addBook(directPath, fileName.substringBeforeLast('.'))
                        scope.launch {
                            snackbarHostState.showSnackbar("大库已直接使用: $fileName")
                        }
                    } else {
                        scope.launch {
                            snackbarHostState.showSnackbar("当前大库不支持直接使用，请换小库或改用本地导入")
                        }
                    }
                } else {
                    copyObkToInternal(context, uri)?.let { (path, name) ->
                        viewModel.addBook(path, name)
                        scope.launch {
                            snackbarHostState.showSnackbar("已添加开局库: $name")
                        }
                    }
                }
            } else {
                importBookFromArchive(context, uri, viewModel, snackbarHostState, scope)
            }
        }
    }

    // 重命名对话框
    if (renameBook != null) {
        AlertDialog(
            onDismissRequest = { renameBook = null },
            title = { Text("重命名开局库") },
            text = {
                OutlinedTextField(
                    value = renameName,
                    onValueChange = { renameName = it },
                    label = { Text("名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameName.isNotBlank() && renameBook != null) {
                        viewModel.renameBook(renameBook!!, renameName.trim())
                    }
                    renameBook = null
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { renameBook = null }) { Text("取消") }
            }
        )
    }

    if (showWebView) {
        BookWebViewDialog(
            url = webViewUrl,
            onDownloaded = { path ->
                webViewDownloadedFile = path
                showWebView = false
                val file = File(path)
                if (file.name.endsWith(".obk", ignoreCase = true)) {
                    val targetDir = File(context.filesDir, "book")
                    targetDir.mkdirs()
                    val targetFile = File(targetDir, file.name)
                    file.copyTo(targetFile, overwrite = true)
                    file.delete()
                    viewModel.addBook(targetFile.absolutePath, targetFile.nameWithoutExtension)
                    scope.launch {
                        snackbarHostState.showSnackbar("已添加开局库: ${targetFile.nameWithoutExtension}")
                    }
                } else {
                    importBookFromArchivePath(context, path, viewModel, snackbarHostState, scope)
                }
                showImportDialog = false
            },
            onDismiss = { showWebView = false }
        )
    }

    if (showImportDialog) {
        BookImportDialog(
            webViewUrl = webViewUrl,
            onWebViewUrlChange = { webViewUrl = it },
            onSelectFile = { bookFilePicker.launch(arrayOf("*/*")) },
            onShowWebView = { showWebView = it },
            onDismiss = { showImportDialog = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("开局库管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { showImportDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "添加开局库")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (uiState.books.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("暂无开局库", style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("点击右上角 + 添加开局库文件", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    }
                }
            } else {
                uiState.books.forEach { book ->
                    val isCurrent = book.path == uiState.currentBookPath
                    BookFileRow(
                        book = book,
                        isCurrent = isCurrent,
                        onSelect = { viewModel.selectBook(book.path) },
                        onRename = {
                            renameName = book.name
                            renameBook = book
                        },
                        onDelete = if (!book.isBuiltin) { { viewModel.removeBook(book) } } else null
                    )
                }
            }
        }
    }
}

@Composable
private fun BookFileRow(
    book: BookConfigEntity,
    isCurrent: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(book.name, style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (isCurrent) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("当前", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    if (book.isBuiltin) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("内置", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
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

@Composable
private fun BookImportDialog(
    webViewUrl: String,
    onWebViewUrlChange: (String) -> Unit,
    onSelectFile: () -> Unit,
    onShowWebView: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加开局库") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("方式1: 网页下载", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    value = webViewUrl, onValueChange = onWebViewUrlChange,
                    label = { Text("下载页网址") },
                    placeholder = { Text("蓝奏云、网盘分享链接等") },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )
                OutlinedButton(
                    onClick = { onShowWebView(true) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = webViewUrl.isNotBlank()
                ) {
                    Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("打开网页")
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text("方式2: 选择本地文件", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
                OutlinedButton(onClick = onSelectFile, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("选择 .obk 或压缩包")
                }
                Text("支持 .obk 开局库文件或 .zip/.7z 等压缩包",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private fun copyObkToInternal(context: android.content.Context, uri: Uri): Pair<String, String>? {
    return try {
        val fileName = getFileNameFromUri(context, uri) ?: "unknown.obk"
        val targetDir = File(context.filesDir, "book")
        targetDir.mkdirs()
        val targetFile = File(targetDir, fileName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            targetFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        targetFile.absolutePath to targetFile.nameWithoutExtension
    } catch (e: Exception) {
        android.util.Log.e("BookManage", "复制OBK文件失败", e)
        null
    }
}

private fun getFileSize(context: android.content.Context, uri: Uri): Long? {
    val cursor = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val sizeIndex = it.getColumnIndex(android.provider.OpenableColumns.SIZE)
            if (sizeIndex >= 0 && !it.isNull(sizeIndex)) {
                return it.getLong(sizeIndex)
            }
        }
    }
    return try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.length?.takeIf { it >= 0 }
    } catch (_: Exception) {
        null
    }
}

private fun resolveDirectBookPath(context: android.content.Context, uri: Uri): String? {
    val scheme = uri.scheme
    if (scheme == "file") {
        val file = uri.path?.let { File(it) } ?: return null
        return file.takeIf { it.exists() && it.canRead() }?.absolutePath
    }

    uri.path?.let { rawPath ->
        val file = File(rawPath)
        if (file.exists() && file.canRead()) {
            return file.absolutePath
        }
    }

    if (DocumentsContract.isDocumentUri(context, uri)) {
        val documentId = DocumentsContract.getDocumentId(uri)
        if (documentId.startsWith("primary:")) {
            val relativePath = documentId.removePrefix("primary:")
            val file = File(Environment.getExternalStorageDirectory(), relativePath)
            if (file.exists() && file.canRead()) {
                return file.absolutePath
            }
        }
    }

    return null
}

/**
 * 从 URI 正确获取文件名
 */
private fun getFileNameFromUri(context: android.content.Context, uri: Uri): String? {
    val cursor = context.contentResolver.query(uri, null, null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val displayNameIndex = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (displayNameIndex >= 0) {
                return it.getString(displayNameIndex)
            }
        }
    }
    val path = uri.path ?: return null
    return path.substringAfterLast('/')
}

private fun importBookFromArchive(
    context: android.content.Context,
    uri: Uri,
    viewModel: BookManageViewModel,
    snackbarHostState: SnackbarHostState,
    scope: kotlinx.coroutines.CoroutineScope
) {
    try {
        val tempFile = File(context.cacheDir, "book_import_${System.currentTimeMillis()}.zip")
        context.contentResolver.openInputStream(uri)?.use { input ->
            tempFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return
        extractAndImportBooks(context, tempFile, viewModel, snackbarHostState, scope)
    } catch (e: Exception) { android.util.Log.e("BookManage", "导入开局库失败", e) }
}

private fun importBookFromArchivePath(
    context: android.content.Context,
    path: String,
    viewModel: BookManageViewModel,
    snackbarHostState: SnackbarHostState,
    scope: kotlinx.coroutines.CoroutineScope
) {
    try { extractAndImportBooks(context, File(path), viewModel, snackbarHostState, scope) }
    catch (e: Exception) { android.util.Log.e("BookManage", "导入开局库失败", e) }
}

private fun extractAndImportBooks(
    context: android.content.Context,
    archiveFile: File,
    viewModel: BookManageViewModel,
    snackbarHostState: SnackbarHostState,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val addedBooks = mutableListOf<String>()
    try {
        val targetDir = File(context.filesDir, "book")
        targetDir.mkdirs()
        var randomAccessFile: java.io.RandomAccessFile? = null
        var inArchive: net.sf.sevenzipjbinding.IInArchive? = null
        try {
            randomAccessFile = java.io.RandomAccessFile(archiveFile, "r")
            val inStream = net.sf.sevenzipjbinding.impl.RandomAccessFileInStream(randomAccessFile)
            inArchive = net.sf.sevenzipjbinding.SevenZip.openInArchive(null, inStream)
            for (i in 0 until inArchive.numberOfItems) {
                val isDir = inArchive.getProperty(i, net.sf.sevenzipjbinding.PropID.IS_FOLDER) as? Boolean ?: false
                if (isDir) continue
                val path = inArchive.getStringProperty(i, net.sf.sevenzipjbinding.PropID.PATH) ?: continue
                if (!path.endsWith(".obk", ignoreCase = true)) continue
                val name = path.substringAfterLast("/")
                val targetFile = File(targetDir, name)
                var outStream: java.io.FileOutputStream? = null
                try {
                    val result = inArchive.extractSlow(i, object : net.sf.sevenzipjbinding.ISequentialOutStream {
                        override fun write(data: ByteArray): Int {
                            if (outStream == null) outStream = java.io.FileOutputStream(targetFile)
                            outStream!!.write(data)
                            return data.size
                        }
                    })
                    outStream?.close(); outStream = null
                    if (result == net.sf.sevenzipjbinding.ExtractOperationResult.OK) {
                        viewModel.addBook(targetFile.absolutePath, targetFile.nameWithoutExtension)
                        addedBooks.add(targetFile.nameWithoutExtension)
                    }
                } catch (e: Exception) { outStream?.close(); android.util.Log.e("BookManage", "提取开局库失败: $name", e) }
            }
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { randomAccessFile?.close() } catch (_: Exception) {}
        }
        archiveFile.delete()
        if (addedBooks.isNotEmpty()) {
            scope.launch {
                snackbarHostState.showSnackbar("已添加开局库: ${addedBooks.joinToString(", ")}")
            }
        }
    } catch (e: Exception) { android.util.Log.e("BookManage", "解压开局库失败", e) }
}

@Composable
private fun BookWebViewDialog(
    url: String,
    onDownloaded: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var isLoading by remember { mutableStateOf(true) }
    var downloadStatus by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("网页下载", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "关闭")
                    }
                }
                if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                else HorizontalDivider()

                if (downloadStatus.isNotEmpty()) {
                    Text(downloadStatus, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }

                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) { isLoading = true }
                                override fun onPageFinished(view: WebView?, url: String?) { isLoading = false }
                                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?) = false
                            }

                            setDownloadListener { downloadUrl, userAgent, _, _, _ ->
                                Thread {
                                    try {
                                        var conn = java.net.URL(downloadUrl).openConnection() as java.net.HttpURLConnection
                                        conn.setRequestProperty("User-Agent", userAgent)
                                        conn.connectTimeout = 30000
                                        conn.readTimeout = 60000
                                        conn.instanceFollowRedirects = false
                                        var redirectCount = 0
                                        var fileName = downloadUrl.substringAfterLast("/").substringBefore("?")
                                        while (redirectCount < 10) {
                                            val code = conn.responseCode
                                            if (code == java.net.HttpURLConnection.HTTP_MOVED_PERM ||
                                                code == java.net.HttpURLConnection.HTTP_MOVED_TEMP ||
                                                code == java.net.HttpURLConnection.HTTP_SEE_OTHER) {
                                                val newUrl = conn.getHeaderField("Location")
                                                conn.getHeaderField("Content-Disposition")?.let { disp ->
                                                    Regex("filename=\"?([^\"]+)\"?").find(disp)?.groupValues?.get(1)?.let { fileName = it }
                                                }
                                                conn.disconnect()
                                                conn = java.net.URL(newUrl).openConnection() as java.net.HttpURLConnection
                                                conn.setRequestProperty("User-Agent", userAgent)
                                                redirectCount++
                                                continue
                                            }
                                            break
                                        }
                                        conn.getHeaderField("Content-Disposition")?.let { disp ->
                                            Regex("filename=\"?([^\"]+)\"?").find(disp)?.groupValues?.get(1)?.let { fileName = it }
                                        }
                                        val cacheFile = File(context.cacheDir, "webview_book_${System.currentTimeMillis()}_$fileName")
                                        downloadStatus = "正在下载: $fileName ..."
                                        conn.inputStream.buffered().use { input ->
                                            cacheFile.outputStream().buffered().use { output ->
                                                val buf = ByteArray(8192)
                                                while (true) { val r = input.read(buf); if (r == -1) break; output.write(buf, 0, r) }
                                            }
                                        }
                                        downloadStatus = "下载完成: $fileName"
                                        onDownloaded(cacheFile.absolutePath)
                                    } catch (e: Exception) {
                                        downloadStatus = "下载失败: ${e.message}"
                                    }
                                }.start()
                            }
                            loadUrl(url)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }
        }
    }
}