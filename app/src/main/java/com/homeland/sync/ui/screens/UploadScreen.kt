package com.homeland.sync.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Error
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.homeland.sync.AppContainer
import com.homeland.sync.core.completedChunksFor
import com.homeland.sync.core.formatBytes
import com.homeland.sync.data.local.UploadStatus
import com.homeland.sync.data.local.UploadTaskEntity
import com.homeland.sync.ui.UploadViewModel
import com.homeland.sync.ui.appViewModelFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadScreen(container: AppContainer, modifier: Modifier = Modifier) {
    val viewModel: UploadViewModel = viewModel(
        factory = appViewModelFactory { UploadViewModel(container.uploadRepository) },
    )
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val finishedIds = remember(tasks) {
        tasks.filter { it.status == UploadStatus.SUCCEEDED }.mapTo(mutableSetOf()) { it.id }
    }
    var baselineReady by remember { mutableStateOf(false) }
    var seenFinishedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(finishedIds, tasks.isNotEmpty()) {
        if (!baselineReady) {
            if (tasks.isNotEmpty()) {
                baselineReady = true
                seenFinishedIds = finishedIds
            }
            return@LaunchedEffect
        }
        val newlyFinished = finishedIds - seenFinishedIds
        if (newlyFinished.isNotEmpty()) {
            snackbarHostState.showSnackbar("模拟远端上传成功：${newlyFinished.size} 个任务")
        }
        seenFinishedIds = finishedIds
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    val hasFinished = tasks.any {
        it.status == UploadStatus.SUCCEEDED || it.status == UploadStatus.DUPLICATE
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("上传任务", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "分片进度由 Room 持久化",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = viewModel::clearFinished,
                        enabled = hasFinished,
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = "清理完成任务")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        if (tasks.isEmpty()) {
            EmptyUploads(modifier = Modifier.padding(innerPadding))
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { UploadSummary(tasks = tasks) }
                item { SimulationBanner() }
                items(items = tasks, key = { it.id }) { task ->
                    UploadTaskCard(task = task, onRetry = { viewModel.retry(task.id) })
                }
            }
        }
    }
}

@Composable
private fun UploadSummary(tasks: List<UploadTaskEntity>) {
    val running = tasks.count { it.status == UploadStatus.RUNNING }
    val pending = tasks.count { it.status == UploadStatus.PENDING }
    val succeeded = tasks.count { it.status == UploadStatus.SUCCEEDED }
    val failed = tasks.count {
        it.status == UploadStatus.FAILED || it.status == UploadStatus.PAUSED
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.CloudUpload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                Spacer(modifier = Modifier.size(12.dp))
                Column {
                    Text(
                        text = "模拟同步中心",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "本阶段不发送真实 HTTP 请求",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryPill(label = "进行中", value = running + pending, modifier = Modifier.weight(1f))
                SummaryPill(label = "已成功", value = succeeded, modifier = Modifier.weight(1f))
                SummaryPill(label = "需处理", value = failed, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SummaryPill(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SimulationBanner() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null)
            Text(
                text = "模拟模式：任务完成只代表本地流程成功，文件尚未写入 NAS。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun UploadTaskCard(task: UploadTaskEntity, onRetry: () -> Unit) {
    val visual = statusVisual(task.status)
    val progress = when {
        task.status == UploadStatus.SUCCEEDED || task.status == UploadStatus.DUPLICATE -> 1f
        task.sizeBytes <= 0L -> 0f
        else -> (task.uploadedBytes.toFloat() / task.sizeBytes.toFloat()).coerceIn(0f, 1f)
    }
    val uploadedChunks = completedChunksFor(
        uploadedBytes = task.uploadedBytes,
        chunkSizeBytes = task.chunkSizeBytes,
        totalChunks = task.totalChunks,
    )

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = visual.containerColor,
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = visual.icon,
                            contentDescription = null,
                            tint = visual.contentColor,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatBytes(task.sizeBytes)} · ${task.totalChunks} 个分片",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    color = visual.containerColor,
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = visual.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = visual.contentColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp),
                color = visual.progressColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "${formatBytes(task.uploadedBytes)} / ${formatBytes(task.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$uploadedChunks / ${task.totalChunks} 片",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "SHA-256  ${task.sha256.take(24)}…",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = "上传人：${task.uploader.ifBlank { "未设置" }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (task.status == UploadStatus.SUCCEEDED) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "远端 ID：${task.remoteUploadId.orEmpty().take(34)}…",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            task.errorMessage?.let { error ->
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }

            if (task.status == UploadStatus.FAILED || task.status == UploadStatus.PAUSED) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(onClick = onRetry) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("从已上传分片继续")
                }
            }
        }
    }
}

@Composable
private fun statusVisual(status: UploadStatus): StatusVisual {
    val scheme = MaterialTheme.colorScheme
    return when (status) {
        UploadStatus.PENDING -> StatusVisual(
            label = "等待调度",
            icon = Icons.Outlined.Schedule,
            containerColor = scheme.surfaceVariant,
            contentColor = scheme.onSurfaceVariant,
            progressColor = scheme.primary,
        )
        UploadStatus.RUNNING -> StatusVisual(
            label = "模拟上传中",
            icon = Icons.Outlined.CloudUpload,
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
            progressColor = scheme.primary,
        )
        UploadStatus.PAUSED -> StatusVisual(
            label = "已暂停",
            icon = Icons.Outlined.Pause,
            containerColor = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer,
            progressColor = scheme.secondary,
        )
        UploadStatus.SUCCEEDED -> StatusVisual(
            label = "模拟成功",
            icon = Icons.Outlined.CheckCircle,
            containerColor = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
            progressColor = scheme.primary,
        )
        UploadStatus.FAILED -> StatusVisual(
            label = "失败",
            icon = Icons.Outlined.Error,
            containerColor = scheme.errorContainer,
            contentColor = scheme.onErrorContainer,
            progressColor = scheme.error,
        )
        UploadStatus.DUPLICATE -> StatusVisual(
            label = "SHA-256 已存在",
            icon = Icons.Outlined.CheckCircle,
            containerColor = scheme.surfaceVariant,
            contentColor = scheme.onSurfaceVariant,
            progressColor = scheme.primary,
        )
    }
}

@Composable
private fun EmptyUploads(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(36.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(82.dp),
        ) {
            Box(
                modifier = Modifier.background(Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.CloudUpload,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text("还没有上传任务", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "从“相册”选择照片或视频，计算 SHA-256 后会在这里显示模拟分片进度。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private data class StatusVisual(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
    val progressColor: Color,
)
