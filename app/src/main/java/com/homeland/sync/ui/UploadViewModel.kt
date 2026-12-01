package com.homeland.sync.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.homeland.sync.data.local.UploadTaskEntity
import com.homeland.sync.data.upload.UploadRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class UploadViewModel(
    private val repository: UploadRepository,
) : ViewModel() {
    val tasks: StateFlow<List<UploadTaskEntity>> = repository.tasks.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun retry(taskId: String) {
        viewModelScope.launch {
            repository.retry(taskId)
        }
    }

    fun clearFinished() {
        viewModelScope.launch {
            repository.clearFinished()
            _message.value = "已清理完成和去重记录"
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}
