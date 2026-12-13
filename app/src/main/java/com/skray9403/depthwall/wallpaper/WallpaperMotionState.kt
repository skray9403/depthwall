package com.skray9403.depthwall.wallpaper

import kotlin.math.abs
import kotlin.math.exp

class WallpaperMotionState(
    initialStage: Float = STAGE_HOME,
    initialSwipe: Float = 0.5f,
    initialZoom: Float = 0f
) {
    var stageProgress: Float = initialStage.coerceIn(STAGE_OFF, STAGE_HOME)
        private set

    var targetStage: Float = stageProgress
        private set

    var swipeProgress: Float = initialSwipe.coerceIn(0f, 1f)
        private set

    var zoomProgress: Float = initialZoom.coerceIn(0f, 1f)
        private set

    var hasUserScrubbedSwipe: Boolean = false
        private set

    private var screenOnTimestampMs: Long = 0L
    private var decayRate: Float = NORMAL_DECAY_RATE

    val isStageSettled: Boolean
        get() = abs(targetStage - stageProgress) < SETTLE_EPSILON

    fun onScreenOff() {
        stageProgress = STAGE_OFF
        targetStage = STAGE_OFF
        hasUserScrubbedSwipe = false
        decayRate = NORMAL_DECAY_RATE
    }

    fun onScreenOn(
        isLocked: Boolean,
        nowMs: Long,
        twoStepEnabled: Boolean,
        powerSaveMode: Boolean
    ): Boolean {
        screenOnTimestampMs = nowMs
        hasUserScrubbedSwipe = false
        val desired = if (isLocked && twoStepEnabled) STAGE_LOCKSCREEN else STAGE_HOME
        targetStage = desired
        decayRate = NORMAL_DECAY_RATE

        if (!twoStepEnabled || powerSaveMode) {
            stageProgress = desired
            return false
        }
        return !isStageSettled
    }

    fun onUserUnlocked(
        nowMs: Long,
        twoStepEnabled: Boolean,
        powerSaveMode: Boolean
    ): Boolean {
        targetStage = STAGE_HOME
        if (!twoStepEnabled || powerSaveMode) {
            stageProgress = STAGE_HOME
            return false
        }
        val elapsedSinceWake = (nowMs - screenOnTimestampMs).coerceAtLeast(0L)
        decayRate = if (elapsedSinceWake in 1L..FAST_UNLOCK_WINDOW_MS) {
            FAST_DECAY_RATE
        } else {
            NORMAL_DECAY_RATE
        }
        return !isStageSettled
    }

    fun setTargetStage(target: Float, instant: Boolean = false): Boolean {
        val clamped = target.coerceIn(STAGE_OFF, STAGE_HOME)
        targetStage = clamped
        decayRate = NORMAL_DECAY_RATE
        if (clamped < STAGE_HOME) {
            hasUserScrubbedSwipe = false
        }
        if (instant) {
            stageProgress = clamped
            return false
        }
        return !isStageSettled
    }

    fun onSwipeChanged(xOffset: Float): Boolean {
        val clamped = xOffset.coerceIn(0f, 1f)
        if (abs(clamped - swipeProgress) < INPUT_EPSILON) return false
        swipeProgress = clamped
        hasUserScrubbedSwipe = true
        return true
    }

    fun onTouchDragDelta(normalizedDeltaX: Float): Boolean {
        if (abs(normalizedDeltaX) < INPUT_EPSILON) return false
        val next = (swipeProgress + normalizedDeltaX).coerceIn(0f, 1f)
        if (abs(next - swipeProgress) < INPUT_EPSILON) return false
        swipeProgress = next
        hasUserScrubbedSwipe = true
        return true
    }

    fun onZoomChanged(zoom: Float): Boolean {
        val clamped = zoom.coerceIn(0f, 1f)
        if (abs(clamped - zoomProgress) < INPUT_EPSILON) return false
        zoomProgress = clamped
        return true
    }

    fun step(dtSeconds: Float): Boolean {
        if (isStageSettled) {
            stageProgress = targetStage
            return false
        }
        val dt = dtSeconds.coerceIn(0.001f, 0.05f)
        val alpha = 1f - exp(-decayRate * dt)
        stageProgress += (targetStage - stageProgress) * alpha

        if (abs(targetStage - stageProgress) < SETTLE_EPSILON) {
            stageProgress = targetStage
            return false
        }
        return true
    }

    companion object {
        const val STAGE_OFF = 0.0f
        const val STAGE_LOCKSCREEN = 0.5f
        const val STAGE_HOME = 1.0f

        private const val NORMAL_DECAY_RATE = 7.0f
        private const val FAST_DECAY_RATE = 15.0f
        private const val FAST_UNLOCK_WINDOW_MS = 250L
        private const val SETTLE_EPSILON = 0.002f
        private const val INPUT_EPSILON = 0.0005f
    }
}
