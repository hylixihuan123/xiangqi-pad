package com.sojourners.xiangqi.ui.manual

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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.sojourners.xiangqi.data.local.entity.GameRecordEntity
import com.sojourners.xiangqi.data.settings.SettingsManager
import com.sojourners.xiangqi.ui.theme.AppCardElevation
import com.sojourners.xiangqi.ui.theme.AppCardShape
import com.sojourners.xiangqi.ui.theme.BackgroundConfig
import com.sojourners.xiangqi.ui.theme.BuiltInBackgrounds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualListScreen(
    onBack: () -> Unit,
    onRecordClick: (Long) -> Unit = {},
    onImportPgn: () -> Unit = {},
    initialPath: String = "",
    viewModel: ManualListViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var recordToDelete by remember { mutableStateOf<GameRecordEntity?>(null) }

    LaunchedEffect(initialPath) {
        viewModel.openDirectory(initialPath)
    }

    // 获取背景设置
    val settingsManager = remember { SettingsManager(context) }
    val backgroundId = settingsManager.backgroundId
    val backgroundOpacity = settingsManager.backgroundOpacity
    val topBarOpacity = settingsManager.topBarOpacity
    val userBackgrounds = settingsManager.userBackgrounds

    // 获取背景路径
    val userBg = userBackgrounds.find { it.id == backgroundId }
    val bgPath = if (userBg != null) {
        "file://${userBg.path}/background.png"
    } else {
        BuiltInBackgrounds.getBackgroundPath(backgroundId)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 背景层
        if (bgPath.isNotEmpty()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(bgPath)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().alpha(backgroundOpacity),
                contentScale = ContentScale.Crop
            )
        }

        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            topBar = {
                TopAppBar(
                    title = {
                        if (state.pathSegments.isEmpty()) {
                            Text("棋谱", color = Color.Black)
                        } else {
                            Text(
                                text = state.pathSegments.last(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = Color.Black
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = {
                            if (state.pathSegments.isNotEmpty()) {
                                viewModel.navigateBack()
                            } else {
                                onBack()
                            }
                        }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = Color.Black)
                        }
                    },
                    actions = {
                        IconButton(onClick = onImportPgn) {
                            Icon(Icons.Default.FolderOpen, contentDescription = "导入PGN", tint = Color.Black)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = topBarOpacity)
                    )
                )
            }
        ) { padding ->
            if (state.isImporting) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(state.importProgress, color = Color.Black.copy(alpha = 0.6f))
                    }
                }
            } else if (state.subCategories.isEmpty() && state.records.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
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
                        Text("暂无棋谱", color = Color.Black.copy(alpha = 0.4f))
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    // 面包屑导航
                    if (state.pathSegments.isNotEmpty()) {
                        item {
                            BreadcrumbRow(
                                segments = state.pathSegments,
                                onRootClick = { viewModel.navigateToRoot() }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    // 子目录列表
                    items(state.subCategories, key = { it.fullPath }) { sub ->
                        SubCategoryItem(
                            sub = sub,
                            onClick = { viewModel.navigateInto(sub.name) }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    // 当前目录下的棋谱列表
                    items(state.records, key = { it.id }) { record ->
                        RecordItem(
                            record = record,
                            onClick = { onRecordClick(record.id) },
                            onDelete = { recordToDelete = record }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }
        }
    }

    // 删除确认对话框
    recordToDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { recordToDelete = null },
            title = { Text("删除棋谱") },
            text = { Text("确定要删除「${record.title}」吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteRecord(record)
                        recordToDelete = null
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { recordToDelete = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun BreadcrumbRow(
    segments: List<String>,
    onRootClick: () -> Unit
) {
    Surface(
        tonalElevation = 1.dp,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "棋谱",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onRootClick)
            )
            segments.forEachIndexed { index, seg ->
                Icon(
                    Icons.Default.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = Color.Black.copy(alpha = 0.4f)
                )
                val isLast = index == segments.lastIndex
                Text(
                    text = seg,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isLast) Color.Black else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SubCategoryItem(sub: SubCategory, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        tonalElevation = 1.dp,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sub.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AssistChip(
                onClick = onClick,
                label = { Text("${sub.count} 局", color = Color.Black) },
                modifier = Modifier.height(28.dp)
            )
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = Color.Black.copy(alpha = 0.4f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun RecordItem(
    record: GameRecordEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        shape = AppCardShape,
        elevation = CardDefaults.cardElevation(defaultElevation = AppCardElevation),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    record.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.Black,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "删除",
                        tint = Color.Black.copy(alpha = 0.4f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (record.redPlayer.isNotEmpty() || record.blackPlayer.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(record.redPlayer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Text(" vs ", style = MaterialTheme.typography.bodySmall, color = Color.Black.copy(alpha = 0.4f))
                    Text(record.blackPlayer, style = MaterialTheme.typography.bodySmall, color = Color.Black.copy(alpha = 0.6f))
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val resultColor = when (record.result) {
                    "1-0" -> MaterialTheme.colorScheme.error
                    "0-1" -> Color.Black.copy(alpha = 0.6f)
                    "1/2-1/2" -> MaterialTheme.colorScheme.tertiary
                    else -> Color.Black.copy(alpha = 0.6f)
                }
                Surface(
                    tonalElevation = 1.dp,
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                ) {
                    Text(
                        " ${record.result} ",
                        style = MaterialTheme.typography.labelSmall,
                        color = resultColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (record.date.isNotEmpty()) {
                    Text(record.date, style = MaterialTheme.typography.bodySmall, color = Color.Black.copy(alpha = 0.4f))
                }
            }
        }
    }
}