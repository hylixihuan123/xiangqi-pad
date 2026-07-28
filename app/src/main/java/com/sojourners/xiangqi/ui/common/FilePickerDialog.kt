package com.sojourners.xiangqi.ui.common

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.documentfile.provider.DocumentFile

/**
 * 文件选择器对话框（基于 SAF / DocumentFile）
 *
 * 用户首次使用需选择一个目录（OpenDocumentTree），应用持久化该目录 Uri；
 * 之后直接在应用内浏览该目录下的棋谱文件，无需存储权限。
 * 选择文件后回调返回 (uri, fileName)，由调用方通过 contentResolver 读取。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilePickerDialog(
    title: String = "选择棋谱文件",
    extensions: List<String> = listOf("xqf", "pgn", "cbl", "cbr"),
    onFileSelected: (uri: Uri, fileName: String, dirFiles: List<Pair<Uri, String>>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val positionSp = remember {
        context.getSharedPreferences("file_picker_position", android.content.Context.MODE_PRIVATE)
    }

    // 持久化的根 treeUri（用户首次选择目录后保存）
    var treeUri by remember { mutableStateOf<Uri?>(loadTreeUri(context, positionSp)) }

    // 当前所在 DocumentFile（目录），初始化为 treeUri 根目录
    var currentDir by remember { mutableStateOf<DocumentFile?>(null) }
    var pathHistory by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }

    // 选择目录的 launcher
    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                // 持久化读写权限
                val takeFlags = (android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                context.contentResolver.takePersistableUriPermission(uri, takeFlags)
                positionSp.edit().putString("tree_uri", uri.toString()).apply()
                treeUri = uri
                val root = DocumentFile.fromTreeUri(context, uri)
                currentDir = root
                pathHistory = if (root != null) listOf(root) else emptyList()
            } catch (e: Exception) {
                // 持久化失败时清空
                positionSp.edit().remove("tree_uri").apply()
                treeUri = null
            }
        }
    }

    // 初始化：已有 treeUri 时直接进入根目录
    LaunchedEffect(treeUri) {
        if (treeUri != null && currentDir == null) {
            val root = DocumentFile.fromTreeUri(context, treeUri!!)
            if (root != null && root.isDirectory) {
                currentDir = root
                pathHistory = listOf(root)
            } else {
                // treeUri 失效（可能用户撤销了权限），清空重新选
                positionSp.edit().remove("tree_uri").apply()
                treeUri = null
            }
        }
    }

    // 目录内容
    var directories by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var files by remember { mutableStateOf<List<DocumentFile>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }

    // 加载目录内容
    LaunchedEffect(currentDir) {
        if (currentDir != null && currentDir!!.isDirectory) {
            isLoading = true
            try {
                val children = currentDir!!.listFiles().toList()
                directories = children
                    .filter { it.isDirectory && !it.name.orEmpty().startsWith(".") }
                    .sortedBy { it.name?.lowercase() ?: "" }
                files = children
                    .filter { it.isFile && extensions.any { ext ->
                        it.name?.substringAfterLast('.', "")?.lowercase() == ext
                    } }
                    .sortedBy { it.name?.lowercase() ?: "" }
            } catch (e: Exception) {
                directories = emptyList()
                files = emptyList()
            }
            isLoading = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 顶部标题栏
                TopAppBar(
                    title = { Text(title, color = Color.Black) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.Black)
                        }
                    },
                    actions = {
                        // 返回上级（若历史路径多于1）
                        if (pathHistory.size > 1) {
                            IconButton(onClick = {
                                val prevDir = pathHistory[pathHistory.size - 2]
                                currentDir = prevDir
                                pathHistory = pathHistory.dropLast(1)
                            }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "返回上级", tint = Color.Black)
                            }
                        }
                        // 切换目录按钮
                        IconButton(onClick = {
                            treeLauncher.launch(null)
                        }) {
                            Icon(Icons.Default.Folder, contentDescription = "切换目录", tint = Color.Black)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )

                // 面包屑导航
                if (pathHistory.isNotEmpty()) {
                    BreadcrumbBar(
                        pathHistory = pathHistory,
                        onNavigate = { index ->
                            val targetDir = pathHistory[index]
                            currentDir = targetDir
                            pathHistory = pathHistory.take(index + 1)
                        }
                    )
                }

                // 内容区域
                if (treeUri == null) {
                    // 首次使用：引导选择目录
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Icon(
                                Icons.Default.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "首次使用请选择棋谱所在目录",
                                color = Color.Black,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "应用将持久访问该目录，无需存储权限。\n之后可在右上角切换目录。",
                                color = Color.Black.copy(alpha = 0.6f),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { treeLauncher.launch(null) }) {
                                Text("选择目录")
                            }
                        }
                    }
                } else if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (directories.isEmpty() && files.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = Color.Black.copy(alpha = 0.4f)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("此目录没有棋谱文件", color = Color.Black.copy(alpha = 0.4f))
                            Text(
                                "支持的格式: ${extensions.joinToString(", ").uppercase()}",
                                color = Color.Black.copy(alpha = 0.3f)
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        items(directories, key = { it.uri.toString() }) { dir ->
                            DirectoryItem(
                                name = dir.name ?: "(未命名目录)",
                                onClick = {
                                    currentDir = dir
                                    pathHistory = pathHistory + dir
                                }
                            )
                        }
                        items(files, key = { it.uri.toString() }) { file ->
                            val ext = file.name?.substringAfterLast('.', "")?.uppercase() ?: ""
                            FileItem(
                                name = file.name ?: "(未命名文件)",
                                extension = ext,
                                onClick = {
                                    // 同目录棋谱列表（Uri, FileName）传给 ViewModel，用于上/下局切换
                                    val dirFiles = files.map { it.uri to (it.name ?: "unknown") }
                                    onFileSelected(file.uri, file.name ?: "unknown", dirFiles)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 从 SharedPreferences 读取持久化的 treeUri，并校验权限仍有效 */
private fun loadTreeUri(context: Context, sp: android.content.SharedPreferences): Uri? {
    val saved = sp.getString("tree_uri", null) ?: return null
    val uri = Uri.parse(saved)
    // 校验 persistable permission 仍存在
    val perms = context.contentResolver.persistedUriPermissions
    val hasPerm = perms.any { it.uri == uri }
    return if (hasPerm) uri else {
        sp.edit().remove("tree_uri").apply()
        null
    }
}

@Composable
private fun BreadcrumbBar(
    pathHistory: List<DocumentFile>,
    onNavigate: (Int) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val displayCount = minOf(pathHistory.size, 4)
            val startIndex = pathHistory.size - displayCount

            if (startIndex > 0) {
                Text("...", style = MaterialTheme.typography.labelSmall, color = Color.Black.copy(alpha = 0.4f))
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = Color.Black.copy(alpha = 0.3f)
                )
            }

            for (i in startIndex until pathHistory.size) {
                val dir = pathHistory[i]
                val isLast = i == pathHistory.size - 1
                val displayName = if (i == 0) "根目录" else (dir.name ?: "")

                if (i > startIndex) {
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = Color.Black.copy(alpha = 0.3f)
                    )
                }

                Text(
                    text = displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isLast) Color.Black else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (!isLast) Modifier.clickable { onNavigate(i) } else Modifier
                )
            }
        }
    }
}

@Composable
private fun DirectoryItem(
    name: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = Color.Black.copy(alpha = 0.3f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun FileItem(
    name: String,
    extension: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val iconColor = when (extension) {
                "XQF" -> MaterialTheme.colorScheme.primary
                "PGN" -> MaterialTheme.colorScheme.tertiary
                "CBL" -> MaterialTheme.colorScheme.secondary
                "CBR" -> MaterialTheme.colorScheme.secondary
                else -> Color.Black.copy(alpha = 0.6f)
            }

            Icon(
                Icons.Default.Description,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = iconColor.copy(alpha = 0.2f)
            ) {
                Text(
                    text = extension,
                    style = MaterialTheme.typography.labelSmall,
                    color = iconColor,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}
