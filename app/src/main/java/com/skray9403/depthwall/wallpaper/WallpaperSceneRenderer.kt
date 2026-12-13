package com.skray9403.depthwall.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import com.skray9403.depthwall.data.ClockStyle
import com.skray9403.depthwall.data.DepthWallpaperConfig
import com.skray9403.depthwall.data.ShaderPalette
import com.skray9403.depthwall.data.WallpaperMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class WallpaperSceneRenderer {

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val scrimPaint = Paint()
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
    }

    private val destRect = RectF()
    private val arcRect = RectF()

    private var auroraShader: Any? = null

    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        config: DepthWallpaperConfig,
        stageProgress: Float,
        swipeProgress: Float,
        zoomProgress: Float,
        bgBitmap: Bitmap?,
        fgBitmap: Bitmap?,
        timeText: String?,
        forceShowClock: Boolean = false
    ) {
        if (width <= 0f || height <= 0f) return

        val stage = stageProgress.coerceIn(0f, 1f)
        val swipe = if (config.swipeScrubEnabled) swipeProgress.coerceIn(0f, 1f) else 0.5f
        val zoom = if (config.swipeScrubEnabled) zoomProgress.coerceIn(0f, 1f) else 0f
        val drawClock = (forceShowClock || config.showWallpaperClock) && !timeText.isNullOrEmpty()

        when (config.wallpaperMode) {
            WallpaperMode.PHOTO_DEPTH -> drawPhotoDepth(
                canvas = canvas,
                w = width,
                h = height,
                config = config,
                stage = stage,
                swipe = swipe,
                zoom = zoom,
                bgBitmap = bgBitmap,
                fgBitmap = fgBitmap,
                timeText = if (drawClock) timeText else null
            )

            WallpaperMode.AGSL_AURORA -> {
                drawAgslAurora(
                    canvas = canvas,
                    w = width,
                    h = height,
                    palette = config.shaderPalette,
                    stage = stage,
                    swipe = swipe,
                    zoom = zoom
                )
                if (drawClock && timeText != null) {
                    drawClockText(canvas, width, height, config, stage, swipe, timeText)
                }
            }

            WallpaperMode.MONO_KINETIC -> {
                drawMonoKinetic(
                    canvas = canvas,
                    w = width,
                    h = height,
                    stage = stage,
                    swipe = swipe,
                    zoom = zoom
                )
                if (drawClock && timeText != null) {
                    drawClockText(canvas, width, height, config, stage, swipe, timeText)
                }
            }
        }
    }

    private fun drawPhotoDepth(
        canvas: Canvas,
        w: Float,
        h: Float,
        config: DepthWallpaperConfig,
        stage: Float,
        swipe: Float,
        zoom: Float,
        bgBitmap: Bitmap?,
        fgBitmap: Bitmap?,
        timeText: String?
    ) {
        val centeredSwipe = swipe - 0.5f
        val maxShift = w * 0.045f

        val bgScale = 1.0f + stage * 0.09f + zoom * 0.06f
        val fgScale = 1.0f + stage * 0.16f + zoom * 0.11f
        val fgVerticalSettle = (1f - stage) * h * 0.025f

        val bg = bgBitmap
        if (bg != null && !bg.isRecycled) {
            drawScaledLayer(
                canvas = canvas,
                bitmap = bg,
                w = w,
                h = h,
                scale = bgScale,
                dx = -centeredSwipe * maxShift * 0.45f,
                dy = 0f
            )
        } else {
            canvas.drawColor(Color.BLACK)
        }

        if (timeText != null) {
            drawClockText(canvas, w, h, config, stage, swipe, timeText)
        }

        val fg = fgBitmap
        if (fg != null && !fg.isRecycled) {
            drawScaledLayer(
                canvas = canvas,
                bitmap = fg,
                w = w,
                h = h,
                scale = fgScale,
                dx = -centeredSwipe * maxShift * 1.55f,
                dy = fgVerticalSettle
            )
        }

        val dimAlpha = ((1f - stage) * 0.65f * 255f).toInt().coerceIn(0, 180)
        if (dimAlpha > 0) {
            scrimPaint.color = Color.argb(dimAlpha, 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        }
    }

    private fun drawAgslAurora(
        canvas: Canvas,
        w: Float,
        h: Float,
        palette: ShaderPalette,
        stage: Float,
        swipe: Float,
        zoom: Float
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val shader = (auroraShader as? RuntimeShader) ?: RuntimeShader(AURORA_AGSL).also {
                auroraShader = it
            }
            shader.setFloatUniform("uResolution", w, h)
            shader.setFloatUniform("uStage", stage)
            shader.setFloatUniform("uSwipe", swipe)
            shader.setFloatUniform("uZoom", zoom)

            val p = palette.primaryArgb.toInt()
            val s = palette.secondaryArgb.toInt()
            val a = palette.accentArgb.toInt()
            shader.setFloatUniform(
                "uPrimary",
                Color.red(p) / 255f, Color.green(p) / 255f, Color.blue(p) / 255f
            )
            shader.setFloatUniform(
                "uSecondary",
                Color.red(s) / 255f, Color.green(s) / 255f, Color.blue(s) / 255f
            )
            shader.setFloatUniform(
                "uAccent",
                Color.red(a) / 255f, Color.green(a) / 255f, Color.blue(a) / 255f
            )

            shaderPaint.shader = shader
            canvas.drawRect(0f, 0f, w, h, shaderPaint)
            shaderPaint.shader = null
        } else {
            canvas.drawColor(palette.primaryArgb.toInt())
            val cx = w * (0.25f + swipe * 0.5f)
            val cy = h * (0.82f - stage * 0.36f)
            val radius = (min(w, h) * (0.45f + stage * 0.55f + zoom * 0.25f)).coerceAtLeast(1f)
            shaderPaint.shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(palette.accentArgb.toInt(), palette.secondaryArgb.toInt(), Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, shaderPaint)
            shaderPaint.shader = null
        }
    }

    private fun drawMonoKinetic(
        canvas: Canvas,
        w: Float,
        h: Float,
        stage: Float,
        swipe: Float,
        zoom: Float
    ) {
        canvas.drawColor(Color.BLACK)

        val cx = w * 0.5f + (swipe - 0.5f) * w * 0.14f
        val cy = h * (0.56f - stage * 0.06f)
        val baseRadius = min(w, h) * (0.06f + stage * 0.32f + zoom * 0.09f)
        val swipeAngle = (swipe - 0.5f) * 180f

        val gridAlpha = ((stage - 0.35f) / 0.65f).coerceIn(0f, 1f)
        if (gridAlpha > 0.01f) {
            linePaint.color = Color.argb((gridAlpha * 38f).toInt(), 255, 255, 255)
            linePaint.strokeWidth = 1.5f
            val spacing = min(w, h) / 6f
            val panX = (swipe - 0.5f) * spacing * 1.4f
            var x = (cx % spacing) + panX
            while (x < w + spacing) {
                canvas.drawLine(x, 0f, x, h, linePaint)
                x += spacing
            }
            var y = cy % spacing
            while (y < h + spacing) {
                canvas.drawLine(0f, y, w, y, linePaint)
                y += spacing
            }
        }

        val outerSweep = 60f + stage * 265f
        val outerR = baseRadius * 1.18f
        arcRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        linePaint.strokeWidth = 2.5f
        linePaint.color = Color.argb((70 + stage * 155).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawArc(arcRect, -90f + swipeAngle * 0.55f, outerSweep, false, linePaint)

        val midR = baseRadius * 0.82f
        arcRect.set(cx - midR, cy - midR, cx + midR, cy + midR)
        linePaint.strokeWidth = 4.5f
        linePaint.color = Color.argb((110 + stage * 145).toInt().coerceIn(0, 255), 255, 255, 255)
        val midStart = 30f - swipeAngle * 1.15f + stage * 60f
        canvas.drawArc(arcRect, midStart, 110f + stage * 120f, false, linePaint)

        val innerR = baseRadius * 0.46f
        arcRect.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
        linePaint.strokeWidth = 2f
        linePaint.color = Color.argb((60 + stage * 130).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawArc(arcRect, 140f + swipeAngle * 1.65f, 160f * stage.coerceAtLeast(0.15f), false, linePaint)

        val coreR = 5f + stage * 7f
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, coreR, fillPaint)

        val orbitRad = ((swipeAngle * 1.25f - 90f) * PI / 180.0)
        val nodeX = cx + (midR * cos(orbitRad)).toFloat()
        val nodeY = cy + (midR * sin(orbitRad)).toFloat()
        fillPaint.color = Color.argb((90 + stage * 165).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawCircle(nodeX, nodeY, 6f + stage * 4f, fillPaint)

        val lineHalfW = w * (0.08f + stage * 0.34f)
        linePaint.strokeWidth = 1.5f
        linePaint.color = Color.argb((45 + stage * 90).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawLine(cx - lineHalfW, cy, cx + lineHalfW, cy, linePaint)
    }

    private fun drawClockText(
        canvas: Canvas,
        w: Float,
        h: Float,
        config: DepthWallpaperConfig,
        stage: Float,
        swipe: Float,
        timeText: String
    ) {
        configureClockPaint(config, h, stage)
        val centeredSwipe = swipe - 0.5f
        val clockX = w * 0.5f - centeredSwipe * w * 0.045f * 0.9f
        val clockY = h * config.clockTopRatio - clockPaint.ascent()
        canvas.drawText(timeText, clockX, clockY, clockPaint)
    }

    private fun drawScaledLayer(
        canvas: Canvas,
        bitmap: Bitmap,
        w: Float,
        h: Float,
        scale: Float,
        dx: Float,
        dy: Float
    ) {
        val scaledW = w * scale
        val scaledH = h * scale
        val left = (w - scaledW) * 0.5f + dx
        val top = (h - scaledH) * 0.5f + dy
        destRect.set(left, top, left + scaledW, top + scaledH)
        canvas.drawBitmap(bitmap, null, destRect, bitmapPaint)
    }

    private fun configureClockPaint(config: DepthWallpaperConfig, screenHeight: Float, stage: Float) {
        val baseColor = config.clockColorArgb.toInt()
        val alphaScale = (0.35f + stage * 0.65f).coerceIn(0f, 1f)
        val alpha = (Color.alpha(baseColor) * alphaScale).toInt().coerceIn(0, 255)
        clockPaint.color = Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
        clockPaint.textSize = screenHeight * 0.135f
        clockPaint.typeface = when (config.clockStyle) {
            ClockStyle.EDITORIAL -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            ClockStyle.BOLD -> Typeface.create("sans-serif-black", Typeface.BOLD)
            ClockStyle.MONO -> Typeface.create("monospace", Typeface.BOLD)
        }
        clockPaint.setShadowLayer(12f, 0f, 4f, Color.argb((70 * alphaScale).toInt(), 0, 0, 0))
    }

    companion object {
        private const val AURORA_AGSL = """
            uniform float2 uResolution;
            uniform float uStage;
            uniform float uSwipe;
            uniform float uZoom;
            uniform float3 uPrimary;
            uniform float3 uSecondary;
            uniform float3 uAccent;

            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(uResolution, float2(1.0));
                float2 p = (uv - 0.5) * float2(uResolution.x / max(uResolution.y, 1.0), 1.0);

                float swipeShift = (uSwipe - 0.5) * 2.4;
                float zoomScale = 1.0 + uZoom * 0.35;
                p *= zoomScale;

                float rise = mix(0.45, -0.18, uStage);
                float y = p.y - rise;

                float wave1 = sin(p.x * 2.8 + swipeShift * 1.4 + uStage * 1.6) * 0.16;
                float wave2 = cos(p.x * 4.6 - swipeShift * 2.1 + uStage * 2.4) * 0.09;
                float band1 = exp(-abs(y + wave1) * mix(9.5, 3.8, uStage));
                float band2 = exp(-abs(y * 1.35 - wave2 + 0.12) * mix(11.0, 4.6, uStage));

                float2 glowPos = float2((uSwipe - 0.5) * 0.45, mix(0.32, -0.05, uStage));
                float radial = exp(-length(p - glowPos) * mix(4.2, 2.0, uStage));

                float3 col = uPrimary;
                col = mix(col, uSecondary, clamp((band1 * 0.78 + radial * 0.55) * (0.25 + uStage * 0.85), 0.0, 1.0));
                col += uAccent * (band2 * 0.52 + band1 * radial * 0.42) * (0.12 + uStage * 0.92);

                float vig = smoothstep(1.35, 0.25, length(p));
                col *= mix(0.72, 1.0, vig);
                float dither = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
                col += dither / 255.0;

                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """
    }
}
