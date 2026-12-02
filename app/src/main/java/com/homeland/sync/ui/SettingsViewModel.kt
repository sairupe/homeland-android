package com.homeland.sync.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.homeland.sync.data.settings.AppSettings
import com.homeland.sync.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repository: SettingsRepository,
) : ViewModel() {
    val settings: StateFlow<AppSettings> = repository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun saveServerConfig(endpoint: String, uploader: String) {
        viewModelScope.launch {
            repository.updateServerConfig(endpoint, uploader)
            _message.value = if (uploader.isBlank()) {
                "服务端配置已保存；上传前请填写上传人"
            } else {
                "服务端地址和上传人已保存"
            }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}
