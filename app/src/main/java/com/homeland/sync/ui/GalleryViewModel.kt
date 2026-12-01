package com.homeland.sync.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.homeland.sync.data.media.LocalMedia
import com.homeland.sync.data.media.MediaStoreRepository
import com.homeland.sync.data.upload.EnqueueResult
import com.homeland.sync.data.upload.UploadRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GalleryUiState(
    val isLoading: Boolean = true,
    val media: List<LocalMedia> = emptyList(),
    val selectedUris: Set<String> = emptySet(),
    val isUploading: Boolean = false,
    val message: String? = null,
)

class GalleryViewModel(
    private val mediaRepository: MediaStoreRepository,
    private val uploadRepository: UploadRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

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
                )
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

    fun uploadSelected() {
        val snapshot = _uiState.value
        if (snapshot.isUploading || snapshot.selectedUris.isEmpty()) return
        val selectedMedia = snapshot.media.filter { it.uri.toString() in snapshot.selectedUris }
        if (selectedMedia.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isUploading = true) }
            var queued = 0
            var duplicates = 0
            var failed = 0
            var lastError: String? = null

            selectedMedia.forEach { media ->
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

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
