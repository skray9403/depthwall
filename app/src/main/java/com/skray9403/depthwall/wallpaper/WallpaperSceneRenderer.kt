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
import java.util.EnumMap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class WallpaperSceneRenderer {

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val blendBitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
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
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 255, 255, 255)
        textAlign = Paint.Align.CENTER
    }

    private val destRect = RectF()
    private val arcRect = RectF()
    private val shaderCache = EnumMap<WallpaperMode, Any>(WallpaperMode::class.java)

    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        config: DepthWallpaperConfig,
        stageProgress: Float,
        swipeProgress: Float,
        zoomProgress: Float,
        hasUserScrubbedSwipe: Boolean,
        bgBitmap: Bitmap?,
        fgBitmap: Bitmap?,
        videoFrames: List<Bitmap>,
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

            WallpaperMode.VIDEO_SCRUB -> {
                drawVideoScrub(
                    canvas = canvas,
                    w = width,
                    h = height,
                    stage = stage,
                    swipe = swipe,
                    zoom = zoom,
                    hasUserScrubbedSwipe = hasUserScrubbedSwipe && config.swipeScrubEnabled,
                    frames = videoFrames
                )
                if (drawClock && timeText != null) {
                    drawClockText(canvas, width, height, config, stage, swipe, timeText)
                }
            }

            WallpaperMode.AGSL_AURORA,
            WallpaperMode.AGSL_SILK,
            WallpaperMode.AGSL_ECLIPSE,
            WallpaperMode.AGSL_TOPO,
            WallpaperMode.AGSL_PRISM -> {
                drawAgslPreset(
                    canvas = canvas,
                    w = width,
                    h = height,
                    mode = config.wallpaperMode,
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
        val maxShift = w * 0.06f

        val bgScale = 1.0f + stage * 0.11f + zoom * 0.06f
        val fgScale = 1.0f + stage * 0.20f + zoom * 0.12f
        val fgVerticalSettle = (1f - stage) * h * 0.035f

        val bg = bgBitmap
        if (bg != null && !bg.isRecycled) {
            drawScaledLayer(
                canvas = canvas,
                bitmap = bg,
                w = w,
                h = h,
                scale = bgScale,
                dx = -centeredSwipe * maxShift * 0.45f,
                dy = 0f,
                paint = bitmapPaint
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
                dx = -centeredSwipe * maxShift * 1.6f,
                dy = fgVerticalSettle,
                paint = bitmapPaint
            )
        }

        val dimAlpha = ((1f - stage) * 0.68f * 255f).toInt().coerceIn(0, 185)
        if (dimAlpha > 0) {
            scrimPaint.color = Color.argb(dimAlpha, 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        }
    }

    private fun drawVideoScrub(
        canvas: Canvas,
        w: Float,
        h: Float,
        stage: Float,
        swipe: Float,
        zoom: Float,
        hasUserScrubbedSwipe: Boolean,
        frames: List<Bitmap>
    ) {
        canvas.drawColor(Color.BLACK)
        if (frames.isEmpty()) {
            hintPaint.textSize = min(w, h) * 0.045f
            canvas.drawText("Pick a video in DepthWall", w * 0.5f, h * 0.5f, hintPaint)
            return
        }

        val normalizedPos = if (stage < 0.98f || !hasUserScrubbedSwipe) {
            stage
        } else {
            swipe
        }.coerceIn(0f, 1f)

        val lastIdx = frames.lastIndex
        val exact = normalizedPos * lastIdx
        val idx0 = floor(exact).toInt().coerceIn(0, lastIdx)
        val idx1 = (idx0 + 1).coerceAtMost(lastIdx)
        val frac = (exact - idx0).coerceIn(0f, 1f)

        val scale = 1.0f + stage * 0.06f + zoom * 0.06f
        val bmp0 = frames[idx0]
        if (!bmp0.isRecycled) {
            drawCenterCropLayer(canvas, bmp0, w, h, scale, bitmapPaint)
        }
        if (idx1 != idx0 && frac > 0.01f) {
            val bmp1 = frames[idx1]
            if (!bmp1.isRecycled) {
                blendBitmapPaint.alpha = (frac * 255f).toInt().coerceIn(0, 255)
                drawCenterCropLayer(canvas, bmp1, w, h, scale, blendBitmapPaint)
            }
        }

        val dimAlpha = ((1f - stage) * 0.55f * 255f).toInt().coerceIn(0, 150)
        if (dimAlpha > 0) {
            scrimPaint.color = Color.argb(dimAlpha, 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        }
    }

    private fun drawAgslPreset(
        canvas: Canvas,
        w: Float,
        h: Float,
        mode: WallpaperMode,
        palette: ShaderPalette,
        stage: Float,
        swipe: Float,
        zoom: Float
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val shader = (shaderCache[mode] as? RuntimeShader)
                ?: RuntimeShader(shaderSourceFor(mode)).also { shaderCache[mode] = it }

            shader.setFloatUniform("uResolution", w, h)
            shader.setFloatUniform("uStage", stage)
            shader.setFloatUniform("uSwipe", swipe)
            shader.setFloatUniform("uZoom", zoom)

            val p = palette.primaryArgb.toInt()
            val s = palette.secondaryArgb.toInt()
            val a = palette.accentArgb.toInt()
            shader.setFloatUniform("uPrimary", Color.red(p) / 255f, Color.green(p) / 255f, Color.blue(p) / 255f)
            shader.setFloatUniform("uSecondary", Color.red(s) / 255f, Color.green(s) / 255f, Color.blue(s) / 255f)
            shader.setFloatUniform("uAccent", Color.red(a) / 255f, Color.green(a) / 255f, Color.blue(a) / 255f)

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

        val cx = w * 0.5f + (swipe - 0.5f) * w * 0.18f
        val cy = h * (0.58f - stage * 0.08f)
        val baseRadius = min(w, h) * (0.05f + stage * 0.34f + zoom * 0.10f)
        val swipeAngle = (swipe - 0.5f) * 220f

        val gridAlpha = ((stage - 0.35f) / 0.65f).coerceIn(0f, 1f)
        if (gridAlpha > 0.01f) {
            linePaint.color = Color.argb((gridAlpha * 42f).toInt(), 255, 255, 255)
            linePaint.strokeWidth = 1.5f
            val spacing = min(w, h) / 6f
            val panX = (swipe - 0.5f) * spacing * 1.6f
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

        val outerSweep = 50f + stage * 275f
        val outerR = baseRadius * 1.2f
        arcRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        linePaint.strokeWidth = 2.5f
        linePaint.color = Color.argb((65 + stage * 165).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawArc(arcRect, -90f + swipeAngle * 0.55f, outerSweep, false, linePaint)

        val midR = baseRadius * 0.82f
        arcRect.set(cx - midR, cy - midR, cx + midR, cy + midR)
        linePaint.strokeWidth = 4.5f
        linePaint.color = Color.argb((105 + stage * 150).toInt().coerceIn(0, 255), 255, 255, 255)
        val midStart = 30f - swipeAngle * 1.2f + stage * 70f
        canvas.drawArc(arcRect, midStart, 100f + stage * 140f, false, linePaint)

        val innerR = baseRadius * 0.45f
        arcRect.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
        linePaint.strokeWidth = 2f
        linePaint.color = Color.argb((55 + stage * 140).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawArc(arcRect, 140f + swipeAngle * 1.75f, 170f * stage.coerceAtLeast(0.15f), false, linePaint)

        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 5f + stage * 7f, fillPaint)

        val orbitRad = ((swipeAngle * 1.3f - 90f) * PI / 180.0)
        val nodeX = cx + (midR * cos(orbitRad)).toFloat()
        val nodeY = cy + (midR * sin(orbitRad)).toFloat()
        fillPaint.color = Color.argb((90 + stage * 165).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawCircle(nodeX, nodeY, 6f + stage * 4.5f, fillPaint)

        val lineHalfW = w * (0.06f + stage * 0.38f)
        linePaint.strokeWidth = 1.5f
        linePaint.color = Color.argb((40 + stage * 100).toInt().coerceIn(0, 255), 255, 255, 255)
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
        val clockX = w * 0.5f - centeredSwipe * w * 0.06f * 0.9f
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
        dy: Float,
        paint: Paint
    ) {
        val scaledW = w * scale
        val scaledH = h * scale
        val left = (w - scaledW) * 0.5f + dx
        val top = (h - scaledH) * 0.5f + dy
        destRect.set(left, top, left + scaledW, top + scaledH)
        canvas.drawBitmap(bitmap, null, destRect, paint)
    }

    private fun drawCenterCropLayer(
        canvas: Canvas,
        bitmap: Bitmap,
        w: Float,
        h: Float,
        extraScale: Float,
        paint: Paint
    ) {
        val bw = bitmap.width.coerceAtLeast(1).toFloat()
        val bh = bitmap.height.coerceAtLeast(1).toFloat()
        val baseScale = max(w / bw, h / bh) * extraScale
        val drawW = bw * baseScale
        val drawH = bh * baseScale
        val left = (w - drawW) * 0.5f
        val top = (h - drawH) * 0.5f
        destRect.set(left, top, left + drawW, top + drawH)
        canvas.drawBitmap(bitmap, null, destRect, paint)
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

    private fun shaderSourceFor(mode: WallpaperMode): String = when (mode) {
        WallpaperMode.AGSL_AURORA -> AURORA_AGSL
        WallpaperMode.AGSL_SILK -> SILK_AGSL
        WallpaperMode.AGSL_ECLIPSE -> ECLIPSE_AGSL
        WallpaperMode.AGSL_TOPO -> TOPO_AGSL
        WallpaperMode.AGSL_PRISM -> PRISM_AGSL
        else -> AURORA_AGSL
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
                float swipeShift = (uSwipe - 0.5) * 3.2;
                p *= 1.0 + uZoom * 0.35;

                float rise = mix(0.48, -0.18, uStage);
                float y = p.y - rise;

                float wave1 = sin(p.x * 2.8 + swipeShift * 1.5 + uStage * 1.8) * 0.17;
                float wave2 = cos(p.x * 4.8 - swipeShift * 2.2 + uStage * 2.6) * 0.10;
                float band1 = exp(-abs(y + wave1) * mix(10.0, 3.6, uStage));
                float band2 = exp(-abs(y * 1.35 - wave2 + 0.11) * mix(12.0, 4.4, uStage));

                float2 glowPos = float2((uSwipe - 0.5) * 0.55, mix(0.35, -0.05, uStage));
                float radial = exp(-length(p - glowPos) * mix(4.5, 1.9, uStage));

                float3 col = uPrimary;
                col = mix(col, uSecondary, clamp((band1 * 0.8 + radial * 0.58) * (0.2 + uStage * 0.9), 0.0, 1.0));
                col += uAccent * (band2 * 0.56 + band1 * radial * 0.45) * (0.1 + uStage * 0.95);
                col *= mix(0.7, 1.0, smoothstep(1.35, 0.25, length(p)));
                float dither = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
                col += dither / 255.0;
                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """

        private const val SILK_AGSL = """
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
                float phase = (uSwipe - 0.5) * 4.0 + uStage * 2.2;
                p *= mix(1.45, 0.92, uStage) * (1.0 + uZoom * 0.25);

                float2 q = p;
                q.x += 0.28 * sin(p.y * 3.4 + phase);
                q.y += 0.28 * cos(p.x * 3.1 - phase * 0.85);
                float f1 = sin(q.x * 4.2 + q.y * 2.6 + phase);
                float f2 = cos(q.x * 2.9 - q.y * 4.5 - phase * 0.7);
                float ridge = pow(clamp(0.5 + 0.5 * sin((f1 + f2) * 2.1), 0.0, 1.0), 3.0);
                float sheen = pow(clamp(0.5 + 0.5 * cos(f1 * 3.6 - f2 * 2.4), 0.0, 1.0), 6.0);

                float lum = mix(0.18, 1.0, uStage);
                float3 col = mix(uPrimary, uSecondary, ridge * 0.85 * lum);
                col += uAccent * sheen * 0.72 * lum;
                col *= mix(0.62, 1.0, smoothstep(1.25, 0.15, length(p)));
                float dither = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
                col += dither / 255.0;
                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """

        private const val ECLIPSE_AGSL = """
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

                float2 center = float2((uSwipe - 0.5) * 0.28, mix(0.32, -0.04, uStage));
                float2 d = p - center;
                float r = length(d);
                float angle = atan(d.y, d.x);

                float ringR = mix(0.11, 0.26, uStage) * (1.0 + uZoom * 0.22);
                float flare = 0.5 + 0.5 * cos(angle * 2.0 - (uSwipe - 0.5) * 5.0 - uStage * 1.8);
                float rim = exp(-abs(r - ringR) * mix(55.0, 24.0, uStage));
                float corona = exp(-max(r - ringR, 0.0) * mix(16.0, 6.2, uStage)) * (0.4 + 0.6 * flare);
                float coreMask = smoothstep(ringR - 0.012, ringR + 0.004, r);

                float3 col = uPrimary * 0.35;
                col += uSecondary * corona * mix(0.25, 1.15, uStage) * coreMask;
                col += uAccent * (rim * 1.05 + corona * flare * 0.55) * mix(0.2, 1.0, uStage) * coreMask;
                float dither = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
                col += dither / 255.0;
                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """

        private const val TOPO_AGSL = """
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
                p *= mix(1.35, 0.85, uStage) * (1.0 + uZoom * 0.25);

                float sx = (uSwipe - 0.5) * 2.6;
                float h = sin(p.x * 3.6 + sx) * cos(p.y * 3.2 - uStage * 1.5);
                h += 0.5 * sin(p.x * 6.8 - p.y * 5.1 + sx * 1.4);
                h += 0.25 * cos(length(p - float2(sx * 0.15, 0.0)) * 8.0 - uStage * 3.0);

                float levels = mix(6.0, 12.0, uStage);
                float v = abs(fract(h * levels) - 0.5);
                float line = 1.0 - smoothstep(0.03, 0.09, v);
                float major = 1.0 - smoothstep(0.02, 0.07, abs(fract(h * levels * 0.25) - 0.5));

                float mask = smoothstep(1.15, 0.12, length(p));
                float3 col = uPrimary;
                col += uSecondary * line * 0.55 * mix(0.25, 1.0, uStage) * mask;
                col += uAccent * major * 0.85 * mix(0.18, 1.0, uStage) * mask;
                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """

        private const val PRISM_AGSL = """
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

                float ribs = 22.0;
                float ribCoord = fract(uv.x * ribs) - 0.5;
                float refractX = p.x + ribCoord * 0.085;

                float beamCenter = (uSwipe - 0.5) * 0.75;
                float tilt = p.y * mix(0.15, 0.45, uStage);
                float dist = abs(refractX - beamCenter - tilt);

                float spread = mix(10.0, 3.2, uStage) / (1.0 + uZoom * 0.4);
                float beamMain = exp(-dist * spread);
                float beamEdge = exp(-abs(dist - 0.12) * spread * 1.4);
                float ribSpec = pow(clamp(1.0 - abs(ribCoord) * 2.0, 0.0, 1.0), 2.5);

                float3 col = uPrimary;
                col += uSecondary * beamMain * (0.45 + 0.55 * ribSpec) * mix(0.22, 1.0, uStage);
                col += uAccent * (beamEdge * 0.7 + beamMain * ribSpec * 0.65) * mix(0.15, 1.0, uStage);
                float dither = fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
                col += dither / 255.0;
                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """
    }
}
