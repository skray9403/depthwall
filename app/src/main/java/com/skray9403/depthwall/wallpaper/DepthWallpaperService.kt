package com.skray9403.depthwall.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import com.skray9403.depthwall.data.ClockStyle
import com.skray9403.depthwall.data.DepthConfigStore
import com.skray9403.depthwall.data.DepthPreprocessor
import com.skray9403.depthwall.data.DepthWallpaperConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DepthWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = DepthEngine()

    inner class DepthEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {

        private lateinit var configStore: DepthConfigStore
        private var config = DepthWallpaperConfig()

        private var bgBitmap: Bitmap? = null
        private var fgBitmap: Bitmap? = null

        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var xOffset = 0.5f
        private var isVisible = false
        private var receiverRegistered = false

        private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            fontFeatureSettings = "tnum"
        }
        private val destRect = RectF()
        private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

        private val timeTickReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (isVisible) drawFrame()
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            configStore = DepthConfigStore(applicationContext)
            config = configStore.load()
            configStore.prefs.registerOnSharedPreferenceChangeListener(this)
            setOffsetNotificationsEnabled(config.parallaxEnabled)
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            reloadBitmaps()
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceWidth = width
            surfaceHeight = height
            drawFrame()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            isVisible = visible
            if (visible) {
                if (!receiverRegistered) {
                    registerReceiver(timeTickReceiver, IntentFilter(Intent.ACTION_TIME_TICK))
                    receiverRegistered = true
                }
                reloadBitmaps()
                drawFrame()
            } else {
                if (receiverRegistered) {
                    runCatching { unregisterReceiver(timeTickReceiver) }
                    receiverRegistered = false
                }
            }
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int
        ) {
            this.xOffset = xOffset
            if (isVisible && config.parallaxEnabled) {
                drawFrame()
            }
        }

        override fun onSharedPreferenceChanged(
            sharedPreferences: SharedPreferences?,
            key: String?
        ) {
            config = configStore.load()
            setOffsetNotificationsEnabled(config.parallaxEnabled)
            reloadBitmaps()
            if (isVisible) drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            releaseBitmaps()
        }

        override fun onDestroy() {
            super.onDestroy()
            if (receiverRegistered) {
                runCatching { unregisterReceiver(timeTickReceiver) }
                receiverRegistered = false
            }
            configStore.prefs.unregisterOnSharedPreferenceChangeListener(this)
            releaseBitmaps()
        }

        private fun reloadBitmaps() {
            val bgFile = DepthPreprocessor.getBgFile(applicationContext)
            val fgFile = DepthPreprocessor.getFgFile(applicationContext)
            if (bgFile.exists() && fgFile.exists()) {
                val newBg = BitmapFactory.decodeFile(bgFile.absolutePath)
                val newFg = BitmapFactory.decodeFile(fgFile.absolutePath)
                if (newBg != null && newFg != null) {
                    releaseBitmaps()
                    bgBitmap = newBg
                    fgBitmap = newFg
                }
            }
        }

        private fun releaseBitmaps() {
            bgBitmap?.recycle()
            fgBitmap?.recycle()
            bgBitmap = null
            fgBitmap = null
        }

        private fun drawFrame() {
            if (surfaceWidth <= 0 || surfaceHeight <= 0) return
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockHardwareCanvas()
                if (canvas == null) return

                val w = surfaceWidth.toFloat()
                val h = surfaceHeight.toFloat()
                val centeredOffset = if (config.parallaxEnabled) (xOffset - 0.5f) else 0f
                val maxShift = w * 0.03f
                val overscan = if (config.parallaxEnabled) 1.04f else 1f

                // 1. Background layer
                val bg = bgBitmap
                if (bg != null) {
                    drawScaledLayer(canvas, bg, w, h, overscan, -centeredOffset * maxShift * 0.5f)
                } else {
                    canvas.drawColor(Color.BLACK)
                }

                // 2. Clock layer
                configureClockPaint(h)
                val timeStr = timeFormat.format(Date())
                val clockY = h * config.clockTopRatio - clockPaint.ascent()
                val clockX = w * 0.5f - centeredOffset * maxShift * 0.9f
                canvas.drawText(timeStr, clockX, clockY, clockPaint)

                // 3. Foreground cutout layer
                val fg = fgBitmap
                if (fg != null) {
                    drawScaledLayer(canvas, fg, w, h, overscan, -centeredOffset * maxShift * 1.4f)
                }
            } finally {
                if (canvas != null) {
                    holder.unlockCanvasAndPost(canvas)
                }
            }
        }

        private fun drawScaledLayer(
            canvas: Canvas,
            bitmap: Bitmap,
            w: Float,
            h: Float,
            scale: Float,
            dx: Float
        ) {
            val scaledW = w * scale
            val scaledH = h * scale
            val left = (w - scaledW) * 0.5f + dx
            val top = (h - scaledH) * 0.5f
            destRect.set(left, top, left + scaledW, top + scaledH)
            canvas.drawBitmap(bitmap, null, destRect, bitmapPaint)
        }

        private fun configureClockPaint(screenHeight: Float) {
            clockPaint.color = config.clockColorArgb.toInt()
            clockPaint.textSize = screenHeight * 0.135f
            clockPaint.typeface = when (config.clockStyle) {
                ClockStyle.EDITORIAL -> Typeface.create("sans-serif-light", Typeface.NORMAL)
                ClockStyle.BOLD -> Typeface.create("sans-serif-black", Typeface.BOLD)
                ClockStyle.MONO -> Typeface.create("monospace", Typeface.BOLD)
            }
            clockPaint.setShadowLayer(12f, 0f, 4f, Color.argb(70, 0, 0, 0))
        }
    }
}
