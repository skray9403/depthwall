package com.skray9403.depthwall.wallpaper

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import com.skray9403.depthwall.data.DepthConfigStore
import com.skray9403.depthwall.data.DepthPreprocessor
import com.skray9403.depthwall.data.DepthWallpaperConfig
import com.skray9403.depthwall.data.WallpaperMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DepthWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = DepthEngine()

    inner class DepthEngine : Engine(), Choreographer.FrameCallback {

        private lateinit var configStore: DepthConfigStore
        private lateinit var keyguardManager: KeyguardManager
        private lateinit var powerManager: PowerManager
        private val choreographer: Choreographer by lazy { Choreographer.getInstance() }
        private val renderer = WallpaperSceneRenderer()
        private val motion = WallpaperMotionState(initialStage = WallpaperMotionState.STAGE_HOME)

        private var config = DepthWallpaperConfig()
        private var bgBitmap: Bitmap? = null
        private var fgBitmap: Bitmap? = null

        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var isVisible = false
        private var isAnimatingStage = false
        private var lastFrameNanos = 0L

        private var systemReceiverRegistered = false
        private var timeTickRegistered = false

        private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        private val dateHolder = Date()

        private val systemReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> handleScreenOff()
                    Intent.ACTION_SCREEN_ON -> handleScreenOn()
                    Intent.ACTION_USER_PRESENT -> handleUserUnlocked()
                    DepthConfigStore.ACTION_CONFIG_UPDATED -> reloadConfigAndRedraw()
                }
            }
        }

        private val timeTickReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (isVisible && config.showWallpaperClock && !isAnimatingStage) {
                    drawFrame()
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            configStore = DepthConfigStore(applicationContext)
            keyguardManager = applicationContext.getSystemService(KeyguardManager::class.java)
            powerManager = applicationContext.getSystemService(PowerManager::class.java)

            config = configStore.load()
            setOffsetNotificationsEnabled(config.swipeScrubEnabled || config.parallaxEnabled)

            val initialStage = if (config.twoStepUnlockEnabled && keyguardManager.isKeyguardLocked) {
                WallpaperMotionState.STAGE_LOCKSCREEN
            } else {
                WallpaperMotionState.STAGE_HOME
            }
            motion.setTargetStage(initialStage, instant = true)

            registerSystemReceiver()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            syncBitmapsForMode()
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
                config = configStore.load()
                setOffsetNotificationsEnabled(config.swipeScrubEnabled || config.parallaxEnabled)
                syncBitmapsForMode()
                syncTimeTickReceiver()

                val desiredStage = when {
                    !config.twoStepUnlockEnabled -> WallpaperMotionState.STAGE_HOME
                    keyguardManager.isKeyguardLocked -> WallpaperMotionState.STAGE_LOCKSCREEN
                    else -> WallpaperMotionState.STAGE_HOME
                }
                val needsAnim = motion.setTargetStage(
                    target = desiredStage,
                    instant = !config.twoStepUnlockEnabled || powerManager.isPowerSaveMode
                )
                if (needsAnim) {
                    startStageAnimation()
                } else {
                    drawFrame()
                }
            } else {
                stopStageAnimation()
                unregisterTimeTickReceiver()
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
            if (!config.swipeScrubEnabled && !config.parallaxEnabled) return
            if (motion.onSwipeChanged(xOffset) && isVisible && !isAnimatingStage) {
                drawFrame()
            }
        }

        override fun onZoomChanged(zoom: Float) {
            if (!config.swipeScrubEnabled) return
            if (motion.onZoomChanged(zoom) && isVisible && !isAnimatingStage) {
                drawFrame()
            }
        }

        override fun onCommand(
            action: String?,
            x: Int,
            y: Int,
            z: Int,
            extras: Bundle?,
            resultRequested: Boolean
        ): Bundle? {
            when (action) {
                "android.wallpaper.goingtosleep" -> handleScreenOff()
                "android.wallpaper.wakingup" -> handleScreenOn()
            }
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        override fun doFrame(frameTimeNanos: Long) {
            if (!isVisible) {
                stopStageAnimation()
                return
            }
            val dtSeconds = if (lastFrameNanos == 0L) {
                0.016f
            } else {
                (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
            }
            lastFrameNanos = frameTimeNanos

            val stillAnimating = motion.step(dtSeconds)
            drawFrame()

            if (stillAnimating) {
                choreographer.postFrameCallback(this)
            } else {
                stopStageAnimation()
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            stopStageAnimation()
            releaseBitmaps()
        }

        override fun onDestroy() {
            super.onDestroy()
            stopStageAnimation()
            unregisterTimeTickReceiver()
            unregisterSystemReceiver()
            releaseBitmaps()
        }

        private fun handleScreenOff() {
            stopStageAnimation()
            if (config.twoStepUnlockEnabled) {
                motion.onScreenOff()
            }
        }

        private fun handleScreenOn() {
            val shouldAnimate = motion.onScreenOn(
                isLocked = keyguardManager.isKeyguardLocked,
                nowMs = SystemClock.elapsedRealtime(),
                twoStepEnabled = config.twoStepUnlockEnabled,
                powerSaveMode = powerManager.isPowerSaveMode
            )
            if (isVisible) {
                if (shouldAnimate) startStageAnimation() else drawFrame()
            }
        }

        private fun handleUserUnlocked() {
            val shouldAnimate = motion.onUserUnlocked(
                nowMs = SystemClock.elapsedRealtime(),
                twoStepEnabled = config.twoStepUnlockEnabled,
                powerSaveMode = powerManager.isPowerSaveMode
            )
            if (isVisible) {
                if (shouldAnimate) startStageAnimation() else drawFrame()
            }
        }

        private fun reloadConfigAndRedraw() {
            config = configStore.load()
            setOffsetNotificationsEnabled(config.swipeScrubEnabled || config.parallaxEnabled)
            syncBitmapsForMode()
            if (isVisible) {
                syncTimeTickReceiver()
                if (!config.twoStepUnlockEnabled) {
                    motion.setTargetStage(WallpaperMotionState.STAGE_HOME, instant = true)
                    stopStageAnimation()
                }
                drawFrame()
            }
        }

        private fun startStageAnimation() {
            if (!isVisible) return
            if (!isAnimatingStage) {
                isAnimatingStage = true
                lastFrameNanos = 0L
                choreographer.postFrameCallback(this)
            }
        }

        private fun stopStageAnimation() {
            if (isAnimatingStage) {
                isAnimatingStage = false
                choreographer.removeFrameCallback(this)
            }
        }

        private fun registerSystemReceiver() {
            if (systemReceiverRegistered) return
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(DepthConfigStore.ACTION_CONFIG_UPDATED)
            }
            ContextCompat.registerReceiver(
                applicationContext,
                systemReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            systemReceiverRegistered = true
        }

        private fun unregisterSystemReceiver() {
            if (!systemReceiverRegistered) return
            runCatching { applicationContext.unregisterReceiver(systemReceiver) }
            systemReceiverRegistered = false
        }

        private fun syncTimeTickReceiver() {
            if (config.showWallpaperClock && isVisible) {
                if (!timeTickRegistered) {
                    ContextCompat.registerReceiver(
                        applicationContext,
                        timeTickReceiver,
                        IntentFilter(Intent.ACTION_TIME_TICK),
                        ContextCompat.RECEIVER_NOT_EXPORTED
                    )
                    timeTickRegistered = true
                }
            } else {
                unregisterTimeTickReceiver()
            }
        }

        private fun unregisterTimeTickReceiver() {
            if (!timeTickRegistered) return
            runCatching { applicationContext.unregisterReceiver(timeTickReceiver) }
            timeTickRegistered = false
        }

        private fun syncBitmapsForMode() {
            if (config.wallpaperMode != WallpaperMode.PHOTO_DEPTH) {
                releaseBitmaps()
                return
            }
            val bgFile = DepthPreprocessor.getBgFile(applicationContext)
            val fgFile = DepthPreprocessor.getFgFile(applicationContext)
            if (bgFile.exists() && fgFile.exists()) {
                val newBg = decodeHardwareBitmap(bgFile.absolutePath)
                val newFg = decodeHardwareBitmap(fgFile.absolutePath)
                if (newBg != null && newFg != null) {
                    releaseBitmaps()
                    bgBitmap = newBg
                    fgBitmap = newFg
                }
            }
        }

        private fun decodeHardwareBitmap(path: String): Bitmap? {
            val hwOpts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.HARDWARE
            }
            return runCatching { BitmapFactory.decodeFile(path, hwOpts) }.getOrNull()
                ?: BitmapFactory.decodeFile(path)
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

                val timeStr = if (config.showWallpaperClock) {
                    dateHolder.time = System.currentTimeMillis()
                    timeFormat.format(dateHolder)
                } else {
                    null
                }

                renderer.draw(
                    canvas = canvas,
                    width = surfaceWidth.toFloat(),
                    height = surfaceHeight.toFloat(),
                    config = config,
                    stageProgress = motion.stageProgress,
                    swipeProgress = motion.swipeProgress,
                    zoomProgress = motion.zoomProgress,
                    bgBitmap = bgBitmap,
                    fgBitmap = fgBitmap,
                    timeText = timeStr,
                    forceShowClock = false
                )
            } finally {
                if (canvas != null) {
                    holder.unlockCanvasAndPost(canvas)
                }
            }
        }
    }
}
