package com.skray9403.depthwall.ui

import android.app.Application
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skray9403.depthwall.data.ClockStyle
import com.skray9403.depthwall.data.DepthConfigStore
import com.skray9403.depthwall.data.DepthPreprocessor
import com.skray9403.depthwall.data.DepthWallpaperConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DepthWallUiState(
    val bgBitmap: ImageBitmap? = null,
    val fgBitmap: ImageBitmap? = null,
    val config: DepthWallpaperConfig = DepthWallpaperConfig(),
    val isProcessing: Boolean = false,
    val errorMessage: String? = null,
    val isStandByMode: Boolean = false
)

class DepthWallViewModel(application: Application) : AndroidViewModel(application) {

    private val configStore = DepthConfigStore(application)
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val _uiState = MutableStateFlow(
        DepthWallUiState(config = configStore.load())
    )
    val uiState: StateFlow<DepthWallUiState> = _uiState.asStateFlow()

    private val _timeState = MutableStateFlow(timeFormat.format(Date()))
    val timeState: StateFlow<String> = _timeState.asStateFlow()

    init {
        loadInitialLayers()
        startMinuteAlignedClockTicker()
    }

    private fun loadInitialLayers() {
        viewModelScope.launch {
            val layers = DepthPreprocessor.loadSavedLayersOrSample(getApplication())
            _uiState.update {
                it.copy(
                    bgBitmap = layers.bgBitmap.asImageBitmap(),
                    fgBitmap = layers.fgBitmap.asImageBitmap()
                )
            }
        }
    }

    private fun startMinuteAlignedClockTicker() {
        viewModelScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                _timeState.value = timeFormat.format(Date(now))
                val msUntilNextMinute = 60_000L - (now % 60_000L) + 50L
                delay(msUntilNextMinute)
            }
        }
    }

    fun onPhotoPicked(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, errorMessage = null) }
            val result = DepthPreprocessor.processPhotoUri(getApplication(), uri)
            result.onSuccess { layers ->
                val updatedConfig = _uiState.value.config.copy(
                    clockTopRatio = layers.suggestedClockTopRatio,
                    hasCustomWallpaper = true
                )
                configStore.save(updatedConfig)
                _uiState.update {
                    it.copy(
                        bgBitmap = layers.bgBitmap.asImageBitmap(),
                        fgBitmap = layers.fgBitmap.asImageBitmap(),
                        config = updatedConfig,
                        isProcessing = false
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = err.localizedMessage ?: "Failed to segment photo"
                    )
                }
            }
        }
    }

    fun updateClockTopRatio(ratio: Float) {
        val clamped = ratio.coerceIn(0.06f, 0.45f)
        val updated = _uiState.value.config.copy(clockTopRatio = clamped)
        configStore.save(updated)
        _uiState.update { it.copy(config = updated) }
    }

    fun updateClockStyle(style: ClockStyle) {
        val updated = _uiState.value.config.copy(clockStyle = style)
        configStore.save(updated)
        _uiState.update { it.copy(config = updated) }
    }

    fun updateClockColor(colorArgb: Long) {
        val updated = _uiState.value.config.copy(clockColorArgb = colorArgb)
        configStore.save(updated)
        _uiState.update { it.copy(config = updated) }
    }

    fun setParallaxEnabled(enabled: Boolean) {
        val updated = _uiState.value.config.copy(parallaxEnabled = enabled)
        configStore.save(updated)
        _uiState.update { it.copy(config = updated) }
    }

    fun setStandByMode(enabled: Boolean) {
        _uiState.update { it.copy(isStandByMode = enabled) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
