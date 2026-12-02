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
    private var latestHashRows: Map<String, MediaHashEntity> = emptyMap()

    init {
        observeHashScan()
        observeHashBadges()
    }

    fun refresh() {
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
                    remoteStates = emptyMap(),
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
        if (snapshot.isUploading || snapshot.selectedUris.isEmpty()) return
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
        if (_uiState.value.hashScan.isActive) return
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
    }
}
