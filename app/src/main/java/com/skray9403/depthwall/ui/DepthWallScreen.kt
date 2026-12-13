package com.skray9403.depthwall.ui

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skray9403.depthwall.data.ClockStyle
import com.skray9403.depthwall.data.ShaderPalette
import com.skray9403.depthwall.data.WallpaperMode
import com.skray9403.depthwall.ui.components.DepthClockViewport
import com.skray9403.depthwall.ui.components.LiveWallpaperPreview
import com.skray9403.depthwall.ui.components.rememberParallaxState
import com.skray9403.depthwall.wallpaper.DepthWallpaperService

private val ClockColorPresets = listOf(
    0xFFFFFFFFL,
    0xFFE8F0FEL,
    0xFFFFD8E4L,
    0xFFD3E3FDL,
    0xFFFFE082L
)

@Composable
fun DepthWallScreen(
    viewModel: DepthWallViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val timeState = viewModel.timeState.collectAsStateWithLifecycle()
    val parallaxState = rememberParallaxState(enabled = uiState.isStandByMode && uiState.config.parallaxEnabled)
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.onPhotoPicked(uri)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.onVideoPicked(uri)
    }

    LaunchedEffect(uiState.errorMessage) {
        val msg = uiState.errorMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissError()
        }
    }

    if (uiState.isStandByMode) {
        StandByFullscreenOverlay(
            uiState = uiState,
            timeState = timeState,
            parallaxState = parallaxState,
            onExit = { viewModel.setStandByMode(false) }
        )
        return
    }

    val isWideScreen = LocalConfiguration.current.screenWidthDp >= 600

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        if (isWideScreen) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PreviewStage(
                    uiState = uiState,
                    timeState = timeState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                ControlPanel(
                    uiState = uiState,
                    onModeChange = viewModel::updateWallpaperMode,
                    onPaletteChange = viewModel::updateShaderPalette,
                    onPickPhoto = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onPickVideo = {
                        videoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    onOpenStandBy = { viewModel.setStandByMode(true) },
                    onSetWallpaper = { launchWallpaperPicker(context) },
                    onTwoStepChange = viewModel::setTwoStepUnlockEnabled,
                    onSwipeScrubChange = viewModel::setSwipeScrubEnabled,
                    onShowClockChange = viewModel::setShowWallpaperClock,
                    onClockTopChange = viewModel::updateClockTopRatio,
                    onStyleChange = viewModel::updateClockStyle,
                    onColorChange = viewModel::updateClockColor,
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TopHeaderBar(
                    onOpenStandBy = { viewModel.setStandByMode(true) },
                    onSetWallpaper = { launchWallpaperPicker(context) }
                )

                PreviewStage(
                    uiState = uiState,
                    timeState = timeState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                ControlPanel(
                    uiState = uiState,
                    onModeChange = viewModel::updateWallpaperMode,
                    onPaletteChange = viewModel::updateShaderPalette,
                    onPickPhoto = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onPickVideo = {
                        videoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    onOpenStandBy = { viewModel.setStandByMode(true) },
                    onSetWallpaper = { launchWallpaperPicker(context) },
                    onTwoStepChange = viewModel::setTwoStepUnlockEnabled,
                    onSwipeScrubChange = viewModel::setSwipeScrubEnabled,
                    onShowClockChange = viewModel::setShowWallpaperClock,
                    onClockTopChange = viewModel::updateClockTopRatio,
                    onStyleChange = viewModel::updateClockStyle,
                    onColorChange = viewModel::updateClockColor,
                    showPrimaryActionsInHeader = true,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            }
        }
    }
}

@Composable
private fun TopHeaderBar(
    onOpenStandBy: () -> Unit,
    onSetWallpaper: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "DepthWall",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(onClick = onOpenStandBy) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = "StandBy mode"
                )
            }
            Button(
                onClick = onSetWallpaper,
                shapes = ButtonDefaults.shapesFor(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wallpaper,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(8.dp))
                Text("Apply")
            }
        }
    }
}

@Composable
private fun PreviewStage(
    uiState: DepthWallUiState,
    timeState: androidx.compose.runtime.State<String>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(9f / 19.5f, matchHeightConstraintsFirst = true),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 4.dp
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                LiveWallpaperPreview(
                    config = uiState.config,
                    rawBgBitmap = uiState.rawBgBitmap,
                    rawFgBitmap = uiState.rawFgBitmap,
                    videoFrames = uiState.videoFrames,
                    timeState = timeState,
                    modifier = Modifier.fillMaxSize()
                )

                AnimatedVisibility(
                    visible = uiState.isProcessing,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LoadingIndicator()
                            Text(
                                text = uiState.processingLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlPanel(
    uiState: DepthWallUiState,
    onModeChange: (WallpaperMode) -> Unit,
    onPaletteChange: (ShaderPalette) -> Unit,
    onPickPhoto: () -> Unit,
    onPickVideo: () -> Unit,
    onOpenStandBy: () -> Unit,
    onSetWallpaper: () -> Unit,
    onTwoStepChange: (Boolean) -> Unit,
    onSwipeScrubChange: (Boolean) -> Unit,
    onShowClockChange: (Boolean) -> Unit,
    onClockTopChange: (Float) -> Unit,
    onStyleChange: (ClockStyle) -> Unit,
    onColorChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
    showPrimaryActionsInHeader: Boolean = false
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WallpaperMode.entries.forEach { mode ->
                    FilterChip(
                        selected = uiState.config.wallpaperMode == mode,
                        onClick = { onModeChange(mode) },
                        label = { Text(mode.label, maxLines = 1) }
                    )
                }
            }

            when {
                uiState.config.wallpaperMode == WallpaperMode.PHOTO_DEPTH -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = onPickPhoto,
                            shapes = ButtonDefaults.shapesFor(40.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Pick photo")
                        }
                        if (!showPrimaryActionsInHeader) {
                            FilledTonalIconButton(onClick = onOpenStandBy) {
                                Icon(Icons.Rounded.Bedtime, contentDescription = "StandBy mode")
                            }
                            Button(onClick = onSetWallpaper, shapes = ButtonDefaults.shapesFor(40.dp)) {
                                Text("Apply")
                            }
                        }
                    }
                }

                uiState.config.wallpaperMode == WallpaperMode.VIDEO_SCRUB -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = onPickVideo,
                            shapes = ButtonDefaults.shapesFor(40.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(if (uiState.videoFrames.isNotEmpty()) "Change video (${uiState.videoFrames.size}f)" else "Pick video")
                        }
                    }
                }

                uiState.config.wallpaperMode.usesShaderPalette -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "GPU palette",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShaderPalette.entries.forEach { palette ->
                                val selected = uiState.config.shaderPalette == palette
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(palette.accentArgb))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            },
                                            shape = CircleShape
                                        )
                                        .clickable { onPaletteChange(palette) }
                                )
                            }
                        }
                    }
                }

                else -> {
                    Text(
                        text = "Pure OLED black vector geometry · 0 bitmaps · drag preview to scrub",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            ToggleRow(
                label = "2-step unlock (Wake → Unlock)",
                checked = uiState.config.twoStepUnlockEnabled,
                onCheckedChange = onTwoStepChange
            )
            ToggleRow(
                label = "1:1 finger swipe scrub",
                checked = uiState.config.swipeScrubEnabled,
                onCheckedChange = onSwipeScrubChange
            )
            ToggleRow(
                label = "Wallpaper clock",
                checked = uiState.config.showWallpaperClock,
                onCheckedChange = onShowClockChange
            )

            AnimatedVisibility(visible = uiState.config.showWallpaperClock) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Clock height",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${(uiState.config.clockTopRatio * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Slider(
                            value = uiState.config.clockTopRatio,
                            onValueChange = onClockTopChange,
                            valueRange = 0.06f..0.40f
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ClockStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = uiState.config.clockStyle == style,
                                    onClick = { onStyleChange(style) },
                                    label = { Text(style.label) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ClockColorPresets.forEach { argb ->
                                val selected = uiState.config.clockColorArgb == argb
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            },
                                            shape = CircleShape
                                        )
                                        .clickable { onColorChange(argb) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun StandByFullscreenOverlay(
    uiState: DepthWallUiState,
    timeState: androidx.compose.runtime.State<String>,
    parallaxState: androidx.compose.runtime.State<androidx.compose.ui.geometry.Offset>,
    onExit: () -> Unit
) {
    BackHandler(onBack = onExit)

    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true

        onDispose {
            view.keepScreenOn = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(onClick = onExit)
    ) {
        DepthClockViewport(
            bgBitmap = uiState.bgBitmap,
            fgCutoutBitmap = uiState.fgBitmap,
            timeState = timeState,
            clockTopRatio = uiState.config.clockTopRatio,
            clockStyle = uiState.config.clockStyle,
            clockColor = Color(uiState.config.clockColorArgb),
            parallaxState = parallaxState,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun launchWallpaperPicker(context: Context) {
    val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
        putExtra(
            WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
            ComponentName(context, DepthWallpaperService::class.java)
        )
    }
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        runCatching {
            context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        }.onFailure {
            Toast.makeText(
                context,
                "Open system Wallpaper settings to select DepthWall",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
