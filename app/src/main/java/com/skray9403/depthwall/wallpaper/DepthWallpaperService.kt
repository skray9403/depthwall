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
import android.util.Log
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import com.skray9403.depthwall.data.DepthConfigStore
import com.skray9403.depthwall.data.DepthPreprocessor
import com.skray9403.depthwall.data.DepthWallpaperConfig
import com.skray9403.depthwall.data.VideoFrameBaker
import com.skray9403.depthwall.data.WallpaperMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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
        private var videoFrames: List<Bitmap> = emptyList()
        private var loadedConfigVersion: Long = -1L

        private var surfaceWidth = 0
        private var surfaceHeight = 0
        private var isVisible = false
        private var isAnimatingStage = false
        private var wasScreenOff = false
        private var lastFrameNanos = 0L
        private var lastTouchX = 0f

        private var systemReceiverRegistered = false
        private var configReceiverRegistered = false
        private var timeTickRegistered = false

        private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        private val dateHolder = Date()

        private val systemReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> handleScreenOff()
                    Intent.ACTION_SCREEN_ON -> handleScreenOn()
                    Intent.ACTION_USER_PRESENT -> handleUserUnlocked()
                }
            }
        }

        private val configReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == DepthConfigStore.ACTION_CONFIG_UPDATED) {
                    reloadConfigAndRedraw()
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
            setTouchEventsEnabled(true)
            setOffsetNotificationsEnabled(true)

            val initialStage = if (config.twoStepUnlockEnabled && keyguardManager.isKeyguardLocked) {
                WallpaperMotionState.STAGE_LOCKSCREEN
            } else {
                WallpaperMotionState.STAGE_HOME
            }
            motion.setTargetStage(initialStage, instant = true)

            registerReceivers()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            syncAssetsForMode(forceReload = true)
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
                val latest = configStore.load()
                val changed = latest != config
                config = latest
                setOffsetNotificationsEnabled(config.swipeScrubEnabled || config.parallaxEnabled)
                syncAssetsForMode(forceReload = changed || config.configVersion != loadedConfigVersion)
                syncTimeTickReceiver()

                if (wasScreenOff && config.twoStepUnlockEnabled) {
                    wasScreenOff = false
                    val shouldAnimate = motion.onScreenOn(
                        isLocked = keyguardManager.isKeyguardLocked,
                        nowMs = SystemClock.elapsedRealtime(),
                        twoStepEnabled = true,
                        powerSaveMode = powerManager.isPowerSaveMode
                    )
                    if (shouldAnimate) startStageAnimation() else drawFrame()
                    return
                }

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

        override fun onTouchEvent(event: MotionEvent) {
            if (!config.swipeScrubEnabled || surfaceWidth <= 0) {
                super.onTouchEvent(event)
                return
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchX = event.x
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - lastTouchX
                    if (abs(dx) > 0.5f) {
                        lastTouchX = event.x
                        if (motion.onTouchDragDelta(dx / surfaceWidth.toFloat()) && isVisible) {
                            drawFrame()
                        }
                    }
                }
            }
            super.onTouchEvent(event)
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
            // Always accept launcher xOffset changes (including 2-page launchers where xOffsetStep == 1.0f).
            // Single-page launchers send a constant xOffset, so onSwipeChanged returns false and preserves touch drag.
            if (motion.onSwipeChanged(xOffset) && isVisible) {
                drawFrame()
            }
        }

        override fun onZoomChanged(zoom: Float) {
            Log.d("DepthWall", "onZoomChanged zoom=$zoom locked=${keyguardManager.isKeyguardLocked} stage=${motion.stageProgress}")
            if (!config.swipeScrubEnabled) return
            if (motion.onZoomChanged(zoom) && isVisible) {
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
            releaseAllAssets()
        }

        override fun onDestroy() {
            super.onDestroy()
            stopStageAnimation()
            unregisterTimeTickReceiver()
            unregisterReceivers()
            releaseAllAssets()
        }

        private fun handleScreenOff() {
            stopStageAnimation()
            wasScreenOff = true
            if (config.twoStepUnlockEnabled) {
                motion.onScreenOff()
                if (surfaceWidth > 0 && surfaceHeight > 0) {
                    runCatching { drawFrame() }
                }
            }
        }

        private fun handleScreenOn() {
            wasScreenOff = false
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
            wasScreenOff = false
            Log.d("DepthWall", "ACTION_USER_PRESENT zoom=${motion.zoomProgress} stage=${motion.stageProgress}")
            val scrubbed = (motion.stageProgress + (motion.zoomProgress * 1.35f).coerceIn(0f, 0.5f)).coerceIn(0f, 1f)
            if (scrubbed > motion.stageProgress) {
                motion.setTargetStage(scrubbed, instant = true)
            }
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
            syncAssetsForMode(forceReload = true)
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

        private fun registerReceivers() {
            if (!systemReceiverRegistered) {
                val sysFilter = IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_USER_PRESENT)
                }
                ContextCompat.registerReceiver(
                    applicationContext,
                    systemReceiver,
                    sysFilter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                systemReceiverRegistered = true
            }
            if (!configReceiverRegistered) {
                ContextCompat.registerReceiver(
                    applicationContext,
                    configReceiver,
                    IntentFilter(DepthConfigStore.ACTION_CONFIG_UPDATED),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                configReceiverRegistered = true
            }
        }

        private fun unregisterReceivers() {
            if (systemReceiverRegistered) {
                runCatching { applicationContext.unregisterReceiver(systemReceiver) }
                systemReceiverRegistered = false
            }
            if (configReceiverRegistered) {
                runCatching { applicationContext.unregisterReceiver(configReceiver) }
                configReceiverRegistered = false
            }
        }

        private fun syncTimeTickReceiver() {
            if (config.showWallpaperClock && isVisible) {
                if (!timeTickRegistered) {
                    ContextCompat.registerReceiver(
                        applicationContext,
                        timeTickReceiver,
                        IntentFilter(Intent.ACTION_TIME_TICK),
                        ContextCompat.RECEIVER_EXPORTED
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

        private fun syncAssetsForMode(forceReload: Boolean) {
            if (!forceReload && loadedConfigVersion == config.configVersion) return
            loadedConfigVersion = config.configVersion

            when (config.wallpaperMode) {
                WallpaperMode.PHOTO_DEPTH -> {
                    releaseVideoFrames()
                    val bgFile = DepthPreprocessor.getBgFile(applicationContext)
                    val fgFile = DepthPreprocessor.getFgFile(applicationContext)
                    if (bgFile.exists() && fgFile.exists()) {
                        val newBg = decodeHardwareBitmap(bgFile.absolutePath)
                        val newFg = decodeHardwareBitmap(fgFile.absolutePath)
                        if (newBg != null && newFg != null) {
                            releasePhotoBitmaps()
                            bgBitmap = newBg
                            fgBitmap = newFg
                        }
                    }
                }

                WallpaperMode.VIDEO_SCRUB -> {
                    releasePhotoBitmaps()
                    val newFrames = VideoFrameBaker.loadBakedFramesSync(applicationContext)
                    releaseVideoFrames()
                    videoFrames = newFrames
                }

                else -> {
                    releaseAllAssets()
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

        private fun releasePhotoBitmaps() {
            bgBitmap?.recycle()
            fgBitmap?.recycle()
            bgBitmap = null
            fgBitmap = null
        }

        private fun releaseVideoFrames() {
            videoFrames.forEach { if (!it.isRecycled) it.recycle() }
            videoFrames = emptyList()
        }

        private fun releaseAllAssets() {
            releasePhotoBitmaps()
            releaseVideoFrames()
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

                val isLocked = keyguardManager.isKeyguardLocked
                // While on lockscreen, SystemUI streams zoom 1:1 with the unlock swipe / bouncer drag.
                // Map that zoom directly onto Step 1 -> Step 2 (0.5 -> 1.0) so the transition tracks the finger 1:1.
                val effectiveStage = if (isLocked && config.twoStepUnlockEnabled && config.swipeScrubEnabled) {
                    (motion.stageProgress + (motion.zoomProgress * 1.35f).coerceIn(0f, 0.5f)).coerceIn(0f, 1f)
                } else {
                    motion.stageProgress
                }
                val effectiveZoom = if (isLocked) 0f else motion.zoomProgress

                renderer.draw(
                    canvas = canvas,
                    width = surfaceWidth.toFloat(),
                    height = surfaceHeight.toFloat(),
                    config = config,
                    stageProgress = effectiveStage,
                    swipeProgress = motion.swipeProgress,
                    zoomProgress = effectiveZoom,
                    hasUserScrubbedSwipe = motion.hasUserScrubbedSwipe,
                    bgBitmap = bgBitmap,
                    fgBitmap = fgBitmap,
                    videoFrames = videoFrames,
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
