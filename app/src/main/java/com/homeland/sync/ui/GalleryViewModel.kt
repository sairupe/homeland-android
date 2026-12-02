package com.homeland.sync.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.homeland.sync.data.hash.FullHashScanPhase
import com.homeland.sync.data.hash.FullHashScanProgress
import com.homeland.sync.data.hash.FullHashScanScheduler
import com.homeland.sync.data.hash.MediaHashRepository
import com.homeland.sync.data.local.MediaHashEntity
import com.homeland.sync.data.local.MediaHashState
import com.homeland.sync.data.media.LocalMedia
import com.homeland.sync.data.media.MediaStoreRepository
import com.homeland.sync.data.upload.EnqueueResult
import com.homeland.sync.data.upload.RemoteUploadChecker
import com.homeland.sync.data.upload.RemoteUploadState
import com.homeland.sync.data.upload.UploadRepository
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GalleryUiState(
    val isLoading: Boolean = true,
    val media: List<LocalMedia> = emptyList(),
    val selectedUris: Set<String> = emptySet(),
    val remoteStates: Map<String, RemoteUploadState> = emptyMap(),
    val remoteCheckGeneration: Int = 0,
    val isUploading: Boolean = false,
    val hashScan: FullHashScanProgress = FullHashScanProgress(),
    val remoteSync: RemoteSyncProgress = RemoteSyncProgress(),
    val hashBadges: Map<String, MediaHashBadgeStatus> = emptyMap(),
    val previewHash: PreviewHashState? = null,
    val message: String? = null,
)

data class PreviewHashState(
    val mediaKey: String,
    val sha256: String? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
)

enum class MediaHashBadgeStatus {
    NOT_CALCULATED,
    HASHING,
    DONE,
    FAILED,
}

data class RemoteSyncProgress(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val uploaded: Int = 0,
    val notUploaded: Int = 0,
    val failed: Int = 0,
    val currentName: String? = null,
)

class GalleryViewModel(
    private val mediaRepository: MediaStoreRepository,
    private val uploadRepository: UploadRepository,
    private val remoteUploadChecker: RemoteUploadChecker,
    private val fullHashScanScheduler: FullHashScanScheduler,
    private val mediaHashRepository: MediaHashRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var startedScanWorkId: UUID? = null
    private var previewHashJob: Job? = null
    private var remoteSyncJob: Job? = null
    private var latestHashRows: Map<String, MediaHashEntity> = emptyMap()

    init {
        observeHashScan()
        observeHashBadges()
    }

    fun refresh() {
        if (_uiState.value.remoteSync.isRunning) return
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val media = mediaRepository.loadMedia()
            val availableUris = media.mapTo(HashSet()) { it.uri.toString() }
            _uiState.update { current ->
                current.copy(
                    isLoading = false,
                    media = media,
                    selectedUris = current.selectedUris.intersect(availableUris),
                    remoteStates = current.remoteStates
                        .filterValues { it is RemoteUploadState.Failed }
                        .filterKeys { it in availableUris },
                    hashBadges = hashBadgesFor(media),
                    remoteCheckGeneration = current.remoteCheckGeneration + 1,
                )
            }
        }
    }

    fun checkRemoteState(media: LocalMedia) {
        val key = media.uri.toString()
        if (key in _uiState.value.remoteStates) return
        val generation = _uiState.value.remoteCheckGeneration

        _uiState.update { current ->
            if (key in current.remoteStates) {
                current
            } else {
                current.copy(
                    remoteStates = current.remoteStates + (key to RemoteUploadState.Checking),
                )
            }
        }

        viewModelScope.launch {
            val result = remoteUploadChecker.check(media)
            _uiState.update { current ->
                if (
                    current.remoteCheckGeneration != generation ||
                    current.media.none { it.uri.toString() == key }
                ) {
                    current
                } else {
                    current.copy(remoteStates = current.remoteStates + (key to result))
                }
            }
        }
    }

    fun syncRemoteStatuses() {
        val snapshot = _uiState.value
        if (
            snapshot.remoteSync.isRunning ||
            snapshot.hashScan.isActive ||
            snapshot.isUploading ||
            snapshot.isLoading ||
            snapshot.media.isEmpty()
        ) {
            return
        }

        remoteSyncJob?.cancel()
        remoteSyncJob = viewModelScope.launch {
            val media = snapshot.media
            val total = media.size
            var processed = 0
            var uploaded = 0
            var notUploaded = 0
            var failed = 0
            var index = 0
            var abortMessage: String? = null

            _uiState.update { current ->
                current.copy(
                    remoteStates = media.associate { item ->
                        item.uri.toString() to RemoteUploadState.Checking
                    },
                    remoteSync = RemoteSyncProgress(isRunning = true, total = total),
                )
            }

            while (index < total) {
                val end = minOf(index + REMOTE_SYNC_CONCURRENCY, total)
                val batch = media.subList(index, end)
                val results = coroutineScope {
                    batch.map { item ->
                        async {
                            item to remoteUploadChecker.check(item, forceRefresh = true)
                        }
                    }.awaitAll()
                }
                val states = results.associate { (item, state) ->
                    item.uri.toString() to state
                }
                results.forEach { (_, state) ->
                    when (state) {
                        is RemoteUploadState.Uploaded -> uploaded++
                        RemoteUploadState.NotUploaded -> notUploaded++
                        is RemoteUploadState.Failed -> failed++
                        RemoteUploadState.Checking -> Unit
                    }
                }

                processed = end
                val unavailable = results.firstNotNullOfOrNull { (_, state) ->
                    (state as? RemoteUploadState.Failed)?.takeIf { it.remoteUnavailable }
                }
                _uiState.update { current ->
                    current.copy(
                        remoteStates = current.remoteStates + states,
                        remoteSync = RemoteSyncProgress(
                            isRunning = true,
                            processed = processed,
                            total = total,
                            uploaded = uploaded,
                            notUploaded = notUploaded,
                            failed = failed,
                            currentName = batch.last().displayName,
                        ),
                    )
                }
                index = end
                if (unavailable != null) {
                    abortMessage = unavailable.message
                    break
                }
            }

            val abortReason = abortMessage
            if (abortReason != null) {
                val remaining = media.drop(index).associate { item ->
                    item.uri.toString() to RemoteUploadState.Failed(
                        message = abortReason,
                        remoteUnavailable = true,
                    )
                }
                failed += remaining.size
                processed = total
                _uiState.update { current ->
                    current.copy(
                        remoteStates = current.remoteStates + remaining,
                        remoteSync = RemoteSyncProgress(
                            isRunning = false,
                            processed = total,
                            total = total,
                            uploaded = uploaded,
                            notUploaded = notUploaded,
                            failed = failed,
                        ),
                    )
                }
            } else {
                _uiState.update { current ->
                    current.copy(
                        remoteSync = current.remoteSync.copy(
                            isRunning = false,
                            processed = total,
                            currentName = null,
                        ),
                    )
                }
            }

            val message = if (abortReason != null) {
                "云端不可达，已停止核对：已请求 $index/$total，离线 $failed 项"
            } else {
                buildString {
                    append("云端核对完成：已有 $uploaded 项，未上传 $notUploaded 项")
                    if (failed > 0) append("，失败 $failed 项")
                }
            }
            _uiState.update { it.copy(message = message) }
        }
    }

    fun toggleSelection(media: LocalMedia) {
        if (_uiState.value.isUploading) return
        val key = media.uri.toString()
        _uiState.update { current ->
            val selected = current.selectedUris.toMutableSet()
            if (!selected.add(key)) selected.remove(key)
            current.copy(selectedUris = selected)
        }
    }

    fun loadPreviewHash(media: LocalMedia) {
        val mediaKey = media.uri.toString()
        if (_uiState.value.previewHash?.mediaKey == mediaKey) return
        previewHashJob?.cancel()
        _uiState.update { it.copy(previewHash = PreviewHashState(mediaKey = mediaKey)) }

        previewHashJob = viewModelScope.launch {
            val sha256 = try {
                mediaHashRepository.sha256For(media)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.update { current ->
                    if (current.previewHash?.mediaKey != mediaKey) {
                        current
                    } else {
                        current.copy(
                            previewHash = PreviewHashState(
                                mediaKey = mediaKey,
                                isLoading = false,
                                errorMessage = error.message ?: "SHA-256 计算失败",
                            ),
                        )
                    }
                }
                return@launch
            }

            _uiState.update { current ->
                if (current.previewHash?.mediaKey != mediaKey) {
                    current
                } else {
                    current.copy(
                        previewHash = PreviewHashState(
                            mediaKey = mediaKey,
                            sha256 = sha256,
                            isLoading = false,
                        ),
                    )
                }
            }
        }
    }

    fun clearPreviewHash() {
        previewHashJob?.cancel()
        previewHashJob = null
        _uiState.update { it.copy(previewHash = null) }
    }

    fun uploadSelected() {
        val snapshot = _uiState.value
        if (
            snapshot.isUploading ||
            snapshot.remoteSync.isRunning ||
            snapshot.selectedUris.isEmpty()
        ) {
            return
        }
        val selectedMedia = snapshot.media.filter { it.uri.toString() in snapshot.selectedUris }
        if (selectedMedia.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isUploading = true) }
            var queued = 0
            var duplicates = 0
            var remoteDuplicates = 0
            var failed = 0
            var lastError: String? = null

            selectedMedia.forEach { media ->
                if (snapshot.remoteStates[media.uri.toString()] is RemoteUploadState.Uploaded) {
                    remoteDuplicates++
                    return@forEach
                }
                when (val result = uploadRepository.enqueue(media)) {
                    is EnqueueResult.Queued -> queued++
                    is EnqueueResult.Duplicate -> duplicates++
                    is EnqueueResult.Failed -> {
                        failed++
                        lastError = result.message
                    }
                }
            }

            val message = buildString {
                if (queued > 0) append("已创建 $queued 个模拟上传任务")
                if (duplicates > 0) {
                    if (isNotEmpty()) append("；")
                    append("SHA-256 去重跳过 $duplicates 个")
                }
                if (remoteDuplicates > 0) {
                    if (isNotEmpty()) append("；")
                    append("服务端已有 $remoteDuplicates 项，已跳过")
                }
                if (failed > 0) {
                    if (isNotEmpty()) append("；")
                    append("失败 $failed 个")
                    lastError?.let { append("：$it") }
                }
            }.ifEmpty { "没有可上传的媒体" }

            _uiState.update {
                it.copy(
                    isUploading = false,
                    selectedUris = emptySet(),
                    message = message,
                )
            }
        }
    }

    fun startFullHashScan() {
        if (_uiState.value.hashScan.isActive || _uiState.value.remoteSync.isRunning) return
        startedScanWorkId = fullHashScanScheduler.enqueue()
        _uiState.update { it.copy(message = "已提交后台 SHA-256 计算") }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun observeHashScan() {
        viewModelScope.launch {
            fullHashScanScheduler.observe().collect { progress ->
                val previousPhase = _uiState.value.hashScan.phase
                _uiState.update { it.copy(hashScan = progress) }
                if (!progress.isTerminal()) return@collect
                val isStartedWork = startedScanWorkId != null && progress.workId == startedScanWorkId
                if (!isStartedWork && !previousPhase.isActive()) return@collect

                startedScanWorkId = null
                _uiState.update { it.copy(message = progress.completionMessage()) }
            }
        }
    }

    @OptIn(FlowPreview::class)
    private fun observeHashBadges() {
        viewModelScope.launch {
            mediaHashRepository.observeHashCache()
                .debounce(HASH_BADGE_DEBOUNCE_MILLIS)
                .collect { rows ->
                    latestHashRows = rows.associateBy(MediaHashEntity::mediaKey)
                    _uiState.update { current ->
                        current.copy(hashBadges = hashBadgesFor(current.media))
                    }
                }
        }
    }

    private fun hashBadgesFor(media: List<LocalMedia>): Map<String, MediaHashBadgeStatus> =
        media.associate { item ->
            val key = item.uri.toString()
            val row = latestHashRows[key]
            key to when {
                row == null -> MediaHashBadgeStatus.NOT_CALCULATED
                row.hashState == MediaHashState.HASHING -> MediaHashBadgeStatus.HASHING
                row.hashState == MediaHashState.FAILED -> MediaHashBadgeStatus.FAILED
                row.hashState == MediaHashState.DONE &&
                    row.sizeBytes == item.sizeBytes &&
                    row.dateModifiedMillis == item.dateModifiedMillis -> MediaHashBadgeStatus.DONE
                else -> MediaHashBadgeStatus.NOT_CALCULATED
            }
        }

    private fun FullHashScanProgress.isTerminal(): Boolean =
        phase == FullHashScanPhase.SUCCEEDED ||
            phase == FullHashScanPhase.FAILED ||
            phase == FullHashScanPhase.CANCELLED

    private fun FullHashScanPhase.isActive(): Boolean =
        this == FullHashScanPhase.QUEUED || this == FullHashScanPhase.RUNNING

    private fun FullHashScanProgress.completionMessage(): String = when (phase) {
        FullHashScanPhase.SUCCEEDED -> {
            if (total == 0) {
                "没有可计算 SHA-256 的媒体"
            } else {
                val reused = (processed - hashed - failed).coerceAtLeast(0)
                buildString {
                    append("SHA-256 计算完成：新计算 $hashed 项，复用缓存 $reused 项")
                    if (failed > 0) append("，失败 $failed 项")
                }
            }
        }
        FullHashScanPhase.FAILED -> errorMessage ?: "SHA-256 计算失败"
        FullHashScanPhase.CANCELLED -> "SHA-256 计算已取消"
        else -> ""
    }

    private companion object {
        const val HASH_BADGE_DEBOUNCE_MILLIS = 300L
        const val REMOTE_SYNC_CONCURRENCY = 8
    }
}
