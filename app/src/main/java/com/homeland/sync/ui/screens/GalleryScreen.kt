package com.homeland.sync.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.homeland.sync.AppContainer
import com.homeland.sync.core.formatDuration
import com.homeland.sync.data.hash.FullHashScanPhase
import com.homeland.sync.data.hash.FullHashScanProgress
import com.homeland.sync.data.media.LocalMedia
import com.homeland.sync.data.upload.RemoteUploadState
import com.homeland.sync.ui.GalleryViewModel
import com.homeland.sync.ui.MediaHashBadgeStatus
import com.homeland.sync.ui.RemoteSyncProgress
import com.homeland.sync.ui.appViewModelFactory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(container: AppContainer, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val viewModel: GalleryViewModel = viewModel(
        factory = appViewModelFactory {
            GalleryViewModel(
                container.mediaRepository,
                container.uploadRepository,
                container.remoteUploadChecker,
                container.fullHashScanScheduler,
                container.mediaHashRepository,
            )
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var permissionGranted by remember { mutableStateOf(hasAnyMediaPermission(context)) }
    var previewMedia by remember { mutableStateOf<LocalMedia?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permissionGranted = hasAnyMediaPermission(context)
        if (permissionGranted) viewModel.refresh()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val granted = hasAnyMediaPermission(context)
        permissionGranted = granted
        if (granted) viewModel.refresh()
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("HomeLand", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "家庭相册 · 按拍摄时间",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = viewModel::refresh,
                        enabled = permissionGranted && !state.isLoading && !state.remoteSync.isRunning,
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新相册")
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                !permissionGranted -> PermissionRequired(
                    onRequestPermission = { permissionLauncher.launch(requiredMediaPermissions()) },
                    onOpenSettings = { openAppSettings(context) },
                )
                state.isLoading && state.media.isEmpty() -> LoadingState()
                state.media.isEmpty() -> EmptyState()
                else -> Column(modifier = Modifier.fillMaxSize()) {
                    GalleryActionsBar(
                        enabled = permissionGranted && !state.isLoading,
                        remoteSyncRunning = state.remoteSync.isRunning,
                        hashScanRunning = state.hashScan.isActive,
                        onRemoteSync = viewModel::syncRemoteStatuses,
                        onHashScan = viewModel::startFullHashScan,
                    )
                    if (state.remoteSync.isRunning) {
                        RemoteSyncBanner(progress = state.remoteSync)
                    }
                    if (state.hashScan.isActive) {
                        HashScanBanner(progress = state.hashScan)
                    }
                    MediaGrid(
                        media = state.media,
                        selectedUris = state.selectedUris,
                        remoteStates = state.remoteStates,
                        hashBadges = state.hashBadges,
                        remoteCheckGeneration = state.remoteCheckGeneration,
                        hasBottomAction = state.selectedUris.isNotEmpty(),
                        onOpen = {
                            previewMedia = it
                            viewModel.loadPreviewHash(it)
                        },
                        onToggleSelection = viewModel::toggleSelection,
                        onMediaVisible = viewModel::checkRemoteState,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (state.selectedUris.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = viewModel::uploadSelected,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp),
                    icon = {
                        if (state.isUploading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        } else {
                            Icon(Icons.Outlined.CloudUpload, contentDescription = null)
                        }
                    },
                    text = {
                        Text(
                            if (state.isUploading) {
                                "正在计算 SHA-256…"
                            } else {
                                "上传 ${state.selectedUris.size} 项"
                            },
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }

    previewMedia?.let { media ->
        val mediaKey = media.uri.toString()
        val previewHash = state.previewHash?.takeIf { it.mediaKey == mediaKey }
        MediaPreviewDialog(
            media = media,
            sha256 = previewHash?.sha256,
            isSha256Loading = previewHash?.isLoading ?: true,
            sha256Error = previewHash?.errorMessage,
            onDismiss = {
                previewMedia = null
                viewModel.clearPreviewHash()
            },
        )
    }
}

@Composable
private fun GalleryActionsBar(
    enabled: Boolean,
    remoteSyncRunning: Boolean,
    hashScanRunning: Boolean,
    onRemoteSync: () -> Unit,
    onHashScan: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onRemoteSync,
            enabled = enabled && !remoteSyncRunning && !hashScanRunning,
        ) {
            if (remoteSyncRunning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 1.5.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.CloudSync,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.size(4.dp))
            Text(if (remoteSyncRunning) "云端核对中" else "云端核对")
        }
        TextButton(
            onClick = onHashScan,
            enabled = enabled && !hashScanRunning && !remoteSyncRunning,
        ) {
            if (hashScanRunning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 1.5.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.size(4.dp))
            Text(if (hashScanRunning) "扫描中" else "全量扫描")
        }
    }
}

@Composable
private fun RemoteSyncBanner(progress: RemoteSyncProgress) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.CloudSync,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = "正在云端核对 SHA-256",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (progress.total > 0) {
                    Text(
                        text = "${progress.processed}/${progress.total}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (progress.total > 0) {
                LinearProgressIndicator(
                    progress = { progress.processed.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "已有 ${progress.uploaded} · 未上传 ${progress.notUploaded} · 离线 ${progress.failed}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            progress.currentName?.let { name ->
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MediaGrid(
    media: List<LocalMedia>,
    selectedUris: Set<String>,
    remoteStates: Map<String, RemoteUploadState>,
    hashBadges: Map<String, MediaHashBadgeStatus>,
    remoteCheckGeneration: Int,
    hasBottomAction: Boolean,
    onOpen: (LocalMedia) -> Unit,
    onToggleSelection: (LocalMedia) -> Unit,
    onMediaVisible: (LocalMedia) -> Unit,
    modifier: Modifier = Modifier,
) {
    val grouped = remember(media) {
        media.groupBy { item ->
            Instant.ofEpochMilli(item.dateTakenMillis)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 108.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp,
            top = 4.dp,
            end = 12.dp,
            bottom = if (hasBottomAction) 104.dp else 20.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        grouped.forEach { (date, dayMedia) ->
            item(
                key = "day-$date",
                span = { GridItemSpan(maxLineSpan) },
            ) {
                DayHeader(date = date, count = dayMedia.size)
            }
            items(
                items = dayMedia,
                key = { it.uri.toString() },
            ) { item ->
                val key = item.uri.toString()
                LaunchedEffect(key, remoteCheckGeneration) {
                    onMediaVisible(item)
                }
                MediaTile(
                    media = item,
                    selected = key in selectedUris,
                    remoteState = remoteStates[key],
                    hashStatus = hashBadges[key] ?: MediaHashBadgeStatus.NOT_CALCULATED,
                    onOpen = { onOpen(item) },
                    onToggleSelection = { onToggleSelection(item) },
                )
            }
        }
    }
}

@Composable
private fun HashScanBanner(progress: FullHashScanProgress) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = if (progress.phase == FullHashScanPhase.QUEUED) {
                        "等待后台计算 SHA-256"
                    } else {
                        "正在计算 SHA-256"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (progress.total > 0) {
                    Text(
                        text = "${progress.processed}/${progress.total}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (progress.total > 0) {
                LinearProgressIndicator(
                    progress = { progress.processed.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            progress.currentName?.let { name ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress.failed > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "失败 ${progress.failed} 项，下次扫描会重试",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun DayHeader(date: LocalDate, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatDayHeader(date),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(
            text = "$count 项",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MediaTile(
    media: LocalMedia,
    selected: Boolean,
    remoteState: RemoteUploadState?,
    hashStatus: MediaHashBadgeStatus,
    onOpen: () -> Unit,
    onToggleSelection: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (selected) {
                    Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onOpen),
    ) {
        AsyncImage(
            model = media.uri,
            contentDescription = media.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        remoteState?.let { state ->
            RemoteUploadBadge(state = state)
        }

        HashStatusBadge(status = hashStatus)

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(7.dp)
                .size(30.dp)
                .clip(CircleShape)
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Black.copy(alpha = 0.42f)
                    },
                )
                .clickable(onClick = onToggleSelection),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (selected) Icons.Outlined.Check else Icons.Outlined.Add,
                contentDescription = if (selected) "取消选择" else "选择",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }

        if (media.isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(7.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = formatDuration(media.durationMillis),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BoxScope.HashStatusBadge(status: MediaHashBadgeStatus) {
    val description = when (status) {
        MediaHashBadgeStatus.NOT_CALCULATED -> "SHA-256 未计算"
        MediaHashBadgeStatus.HASHING -> "正在计算 SHA-256"
        MediaHashBadgeStatus.DONE -> "SHA-256 已完成"
        MediaHashBadgeStatus.FAILED -> "SHA-256 计算失败"
    }
    val containerColor = when (status) {
        MediaHashBadgeStatus.DONE -> MaterialTheme.colorScheme.primary
        MediaHashBadgeStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
        else -> Color.Black.copy(alpha = 0.5f)
    }
    val contentColor = when (status) {
        MediaHashBadgeStatus.DONE -> MaterialTheme.colorScheme.onPrimary
        MediaHashBadgeStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
        MediaHashBadgeStatus.NOT_CALCULATED -> Color.White.copy(alpha = 0.65f)
        MediaHashBadgeStatus.HASHING -> Color.White
    }

    Box(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(7.dp)
            .size(26.dp)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        when (status) {
            MediaHashBadgeStatus.HASHING -> CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 2.dp,
                color = contentColor,
            )
            MediaHashBadgeStatus.DONE -> Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = description,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            MediaHashBadgeStatus.FAILED -> Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = description,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            MediaHashBadgeStatus.NOT_CALCULATED -> Icon(
                imageVector = Icons.Outlined.Fingerprint,
                contentDescription = description,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun BoxScope.RemoteUploadBadge(state: RemoteUploadState) {
    val icon: ImageVector? = when (state) {
        RemoteUploadState.Checking -> null
        is RemoteUploadState.Uploaded -> Icons.Outlined.CloudDone
        RemoteUploadState.NotUploaded -> Icons.Outlined.CloudUpload
        is RemoteUploadState.Failed -> Icons.Outlined.CloudOff
    }
    val description = when (state) {
        RemoteUploadState.Checking -> "正在检查服务端"
        is RemoteUploadState.Uploaded -> "服务端已有"
        RemoteUploadState.NotUploaded -> "服务端没有"
        is RemoteUploadState.Failed -> if (state.remoteUnavailable) "服务端离线" else "服务端查询失败"
    }
    val containerColor = when (state) {
        is RemoteUploadState.Uploaded -> MaterialTheme.colorScheme.primary
        is RemoteUploadState.Failed -> MaterialTheme.colorScheme.errorContainer
        else -> Color.Black.copy(alpha = 0.58f)
    }
    val contentColor = when (state) {
        is RemoteUploadState.Uploaded -> MaterialTheme.colorScheme.onPrimary
        is RemoteUploadState.Failed -> MaterialTheme.colorScheme.onErrorContainer
        else -> Color.White
    }

    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(7.dp)
            .size(28.dp)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        if (icon == null) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = contentColor,
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = contentColor,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
private fun PermissionRequired(
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(76.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "允许访问照片和视频",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "HomeLand 需要读取本机媒体，才能计算 SHA-256 并创建同步任务。媒体内容不会上传到占位地址。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onRequestPermission) {
            Text("授予媒体权限")
        }
        TextButton(onClick = onOpenSettings) {
            Icon(
                Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.size(5.dp))
            Text("打开应用设置")
        }
    }
}

@Composable
private fun LoadingState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.PhotoLibrary,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text("没有找到照片或视频", style = MaterialTheme.typography.titleMedium)
        Text(
            text = "如果仅授权了部分照片，请到系统设置中允许访问全部媒体。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatDayHeader(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE", Locale.SIMPLIFIED_CHINESE))
