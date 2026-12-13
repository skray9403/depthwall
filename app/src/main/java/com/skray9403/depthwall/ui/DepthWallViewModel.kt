package com.skray9403.depthwall.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skray9403.depthwall.data.ClockStyle
import com.skray9403.depthwall.data.DepthConfigStore
import com.skray9403.depthwall.data.DepthPreprocessor
import com.skray9403.depthwall.data.DepthWallpaperConfig
import com.skray9403.depthwall.data.ShaderPalette
import com.skray9403.depthwall.data.VideoFrameBaker
import com.skray9403.depthwall.data.WallpaperMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DepthWallUiState(
    val bgBitmap: ImageBitmap? = null,
    val fgBitmap: ImageBitmap? = null,
    val rawBgBitmap: Bitmap? = null,
    val rawFgBitmap: Bitmap? = null,
    val videoFrames: List<Bitmap> = emptyList(),
    val config: DepthWallpaperConfig = DepthWallpaperConfig(),
    val isProcessing: Boolean = false,
    val processingLabel: String = "Processing…",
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
        loadInitialAssets()
        startMinuteAlignedClockTicker()
    }

    private fun loadInitialAssets() {
        viewModelScope.launch {
            val layers = DepthPreprocessor.loadSavedLayersOrSample(getApplication())
            val frames = withContext(Dispatchers.IO) {
                VideoFrameBaker.loadBakedFramesSync(getApplication())
            }
            _uiState.update {
                it.copy(
                    bgBitmap = layers.bgBitmap.asImageBitmap(),
                    fgBitmap = layers.fgBitmap.asImageBitmap(),
                    rawBgBitmap = layers.bgBitmap,
                    rawFgBitmap = layers.fgBitmap,
                    videoFrames = frames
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
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    processingLabel = "Segmenting subject…",
                    errorMessage = null
                )
            }
            val result = DepthPreprocessor.processPhotoUri(getApplication(), uri)
            result.onSuccess { layers ->
                val updatedConfig = _uiState.value.config.copy(
                    wallpaperMode = WallpaperMode.PHOTO_DEPTH,
                    clockTopRatio = layers.suggestedClockTopRatio,
                    hasCustomWallpaper = true
                )
                configStore.save(updatedConfig)
                _uiState.update {
                    it.copy(
                        bgBitmap = layers.bgBitmap.asImageBitmap(),
                        fgBitmap = layers.fgBitmap.asImageBitmap(),
                        rawBgBitmap = layers.bgBitmap,
                        rawFgBitmap = layers.fgBitmap,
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

    fun onVideoPicked(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    processingLabel = "Baking 24 scrub frames…",
                    errorMessage = null
                )
            }
            val result = VideoFrameBaker.bakeVideoUri(getApplication(), uri)
            result.onSuccess { frames ->
                val updatedConfig = _uiState.value.config.copy(
                    wallpaperMode = WallpaperMode.VIDEO_SCRUB,
                    hasCustomVideo = true
                )
                configStore.save(updatedConfig)
                _uiState.update {
                    it.copy(
                        videoFrames = frames,
                        config = updatedConfig,
                        isProcessing = false
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        errorMessage = err.localizedMessage ?: "Failed to process video"
                    )
                }
            }
        }
    }

    fun updateWallpaperMode(mode: WallpaperMode) {
        saveConfig { it.copy(wallpaperMode = mode) }
    }

    fun updateShaderPalette(palette: ShaderPalette) {
        saveConfig { it.copy(shaderPalette = palette) }
    }

    fun setTwoStepUnlockEnabled(enabled: Boolean) {
        saveConfig { it.copy(twoStepUnlockEnabled = enabled) }
    }

    fun setSwipeScrubEnabled(enabled: Boolean) {
        saveConfig { it.copy(swipeScrubEnabled = enabled, parallaxEnabled = enabled) }
    }

    fun setShowWallpaperClock(enabled: Boolean) {
        saveConfig { it.copy(showWallpaperClock = enabled) }
    }

    fun updateClockTopRatio(ratio: Float) {
        val clamped = ratio.coerceIn(0.06f, 0.45f)
        saveConfig { it.copy(clockTopRatio = clamped) }
    }

    fun updateClockStyle(style: ClockStyle) {
        saveConfig { it.copy(clockStyle = style) }
    }

    fun updateClockColor(colorArgb: Long) {
        saveConfig { it.copy(clockColorArgb = colorArgb) }
    }

    fun setStandByMode(enabled: Boolean) {
        _uiState.update { it.copy(isStandByMode = enabled) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun saveConfig(transform: (DepthWallpaperConfig) -> DepthWallpaperConfig) {
        val updated = transform(_uiState.value.config)
        configStore.save(updated)
        _uiState.update { it.copy(config = updated) }
    }
}
