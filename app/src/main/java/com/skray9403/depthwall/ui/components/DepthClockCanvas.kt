package com.skray9403.depthwall.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skray9403.depthwall.data.ClockStyle

@Composable
fun DepthClockViewport(
    bgBitmap: ImageBitmap?,
    fgCutoutBitmap: ImageBitmap?,
    timeState: State<String>,
    clockTopRatio: Float,
    clockStyle: ClockStyle,
    clockColor: Color,
    parallaxState: State<Offset>,
    modifier: Modifier = Modifier
) {
    val maxShiftPx = with(LocalDensity.current) { 12.dp.toPx() }

    BoxWithConstraints(modifier = modifier) {
        val fontSizeSp = (maxHeight.value * 0.135f).coerceIn(42f, 128f).sp

        Box(modifier = Modifier.fillMaxSize()) {
            // 1. Background layer (moves 0.4x)
            if (bgBitmap != null) {
                Image(
                    bitmap = bgBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = parallaxState.value
                            scaleX = 1.04f
                            scaleY = 1.04f
                            translationX = -p.x * maxShiftPx * 0.4f
                            translationY = -p.y * maxShiftPx * 0.4f
                        }
                )
            }

            // 2. Clock layer (only this composable reads timeState.value)
            DepthClockText(
                timeProvider = { timeState.value },
                clockStyle = clockStyle,
                clockColor = clockColor,
                fontSizeSp = fontSizeSp,
                modifier = Modifier
                    .fillMaxSize()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = 0, minHeight = 0)
                        )
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            val y = (constraints.maxHeight * clockTopRatio).toInt()
                            val x = (constraints.maxWidth - placeable.width) / 2
                            placeable.placeRelative(x, y)
                        }
                    }
                    .graphicsLayer {
                        val p = parallaxState.value
                        translationX = -p.x * maxShiftPx * 0.85f
                        translationY = -p.y * maxShiftPx * 0.85f
                    }
            )

            // 3. Foreground subject cutout (moves 1.4x)
            if (fgCutoutBitmap != null) {
                Image(
                    bitmap = fgCutoutBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = parallaxState.value
                            scaleX = 1.04f
                            scaleY = 1.04f
                            translationX = -p.x * maxShiftPx * 1.4f
                            translationY = -p.y * maxShiftPx * 1.4f
                        }
                )
            }
        }
    }
}

@Composable
private fun DepthClockText(
    timeProvider: () -> String,
    clockStyle: ClockStyle,
    clockColor: Color,
    fontSizeSp: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier
) {
    val (fontFamily, fontWeight) = when (clockStyle) {
        ClockStyle.EDITORIAL -> FontFamily.SansSerif to FontWeight.Light
        ClockStyle.BOLD -> FontFamily.SansSerif to FontWeight.Black
        ClockStyle.MONO -> FontFamily.Monospace to FontWeight.Bold
    }

    Text(
        text = timeProvider(),
        style = TextStyle(
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            fontSize = fontSizeSp,
            fontFeatureSettings = "tnum",
            color = clockColor,
            shadow = Shadow(
                color = Color.Black.copy(alpha = 0.28f),
                offset = Offset(0f, 4f),
                blurRadius = 12f
            )
        ),
        modifier = modifier
    )
}
