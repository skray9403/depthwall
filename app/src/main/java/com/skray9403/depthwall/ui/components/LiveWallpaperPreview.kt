package com.skray9403.depthwall.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.skray9403.depthwall.data.DepthWallpaperConfig
import com.skray9403.depthwall.wallpaper.WallpaperMotionState
import com.skray9403.depthwall.wallpaper.WallpaperSceneRenderer

@Composable
fun LiveWallpaperPreview(
    config: DepthWallpaperConfig,
    rawBgBitmap: Bitmap?,
    rawFgBitmap: Bitmap?,
    videoFrames: List<Bitmap>,
    timeState: State<String>,
    modifier: Modifier = Modifier
) {
    val renderer = remember { WallpaperSceneRenderer() }
    val motion = remember { WallpaperMotionState(initialStage = WallpaperMotionState.STAGE_HOME) }

    var stageProgress by remember { mutableFloatStateOf(WallpaperMotionState.STAGE_HOME) }
    var targetStage by remember { mutableFloatStateOf(WallpaperMotionState.STAGE_HOME) }
    var swipeProgress by remember { mutableFloatStateOf(0.5f) }
    var hasUserScrubbed by remember { mutableStateOf(false) }

    LaunchedEffect(targetStage, config.twoStepUnlockEnabled) {
        val desired = if (config.twoStepUnlockEnabled) targetStage else WallpaperMotionState.STAGE_HOME
        if (desired < WallpaperMotionState.STAGE_HOME) {
            hasUserScrubbed = false
        }
        val needsAnim = motion.setTargetStage(desired, instant = !config.twoStepUnlockEnabled)
        if (!needsAnim) {
            stageProgress = motion.stageProgress
            return@LaunchedEffect
        }
        var lastNs = 0L
        while (true) {
            val stillRunning = withFrameNanos { frameNs ->
                val dt = if (lastNs == 0L) 0.016f else (frameNs - lastNs) / 1_000_000_000f
                lastNs = frameNs
                val cont = motion.step(dt)
                stageProgress = motion.stageProgress
                cont
            }
            if (!stillRunning) break
        }
    }

    Box(
        modifier = modifier
            .pointerInput(config.swipeScrubEnabled) {
                if (!config.swipeScrubEnabled) return@pointerInput
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    val widthPx = size.width.coerceAtLeast(1).toFloat()
                    swipeProgress = (swipeProgress + dragAmount / widthPx).coerceIn(0f, 1f)
                    hasUserScrubbed = true
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawIntoCanvas { canvas ->
                renderer.draw(
                    canvas = canvas.nativeCanvas,
                    width = size.width,
                    height = size.height,
                    config = config,
                    stageProgress = stageProgress,
                    swipeProgress = swipeProgress,
                    zoomProgress = 0f,
                    hasUserScrubbedSwipe = hasUserScrubbed,
                    bgBitmap = rawBgBitmap,
                    fgBitmap = rawFgBitmap,
                    videoFrames = videoFrames,
                    timeText = timeState.value,
                    forceShowClock = false
                )
            }
        }

        if (config.twoStepUnlockEnabled) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StagePill(
                    label = "Off",
                    selected = targetStage == WallpaperMotionState.STAGE_OFF,
                    onClick = { targetStage = WallpaperMotionState.STAGE_OFF }
                )
                StagePill(
                    label = "Step 1",
                    selected = targetStage == WallpaperMotionState.STAGE_LOCKSCREEN,
                    onClick = { targetStage = WallpaperMotionState.STAGE_LOCKSCREEN }
                )
                StagePill(
                    label = "Step 2",
                    selected = targetStage == WallpaperMotionState.STAGE_HOME,
                    onClick = { targetStage = WallpaperMotionState.STAGE_HOME }
                )
            }
        }
    }
}

@Composable
private fun StagePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f)
        )
    }
}
