package com.skray9403.depthwall

import com.skray9403.depthwall.wallpaper.WallpaperMotionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperMotionStateTest {

    @Test
    fun twoStepUnlock_progressesFromOffToLockToHomeAndAutoStops() {
        val state = WallpaperMotionState()
        state.onScreenOff()
        assertEquals(0f, state.stageProgress, 0.0001f)

        val needsStep1 = state.onScreenOn(
            isLocked = true,
            nowMs = 1_000L,
            twoStepEnabled = true,
            powerSaveMode = false
        )
        assertTrue(needsStep1)
        assertEquals(0.5f, state.targetStage, 0.0001f)

        var running = true
        repeat(80) {
            if (running) running = state.step(0.016f)
        }
        assertFalse(running)
        assertEquals(0.5f, state.stageProgress, 0.002f)

        val needsStep2 = state.onUserUnlocked(
            nowMs = 3_000L,
            twoStepEnabled = true,
            powerSaveMode = false
        )
        assertTrue(needsStep2)
        assertEquals(1.0f, state.targetStage, 0.0001f)

        running = true
        repeat(80) {
            if (running) running = state.step(0.016f)
        }
        assertFalse(running)
        assertEquals(1.0f, state.stageProgress, 0.002f)
    }

    @Test
    fun fastUnlock_retargetsImmediatelyWithoutQueuingBehindStep1() {
        val state = WallpaperMotionState()
        state.onScreenOff()
        state.onScreenOn(isLocked = true, nowMs = 1_000L, twoStepEnabled = true, powerSaveMode = false)
        state.step(0.016f)
        val midStep1 = state.stageProgress
        assertTrue(midStep1 > 0f && midStep1 < 0.5f)

        val needsAnim = state.onUserUnlocked(nowMs = 1_100L, twoStepEnabled = true, powerSaveMode = false)
        assertTrue(needsAnim)
        assertEquals(1.0f, state.targetStage, 0.0001f)

        var running = true
        repeat(35) {
            if (running) running = state.step(0.016f)
        }
        assertFalse(running)
        assertEquals(1.0f, state.stageProgress, 0.002f)
    }

    @Test
    fun powerSaveMode_snapsInstantlyWithZeroAnimationFrames() {
        val state = WallpaperMotionState()
        state.onScreenOff()
        val needsAnim = state.onScreenOn(
            isLocked = true,
            nowMs = 1_000L,
            twoStepEnabled = true,
            powerSaveMode = true
        )
        assertFalse(needsAnim)
        assertEquals(0.5f, state.stageProgress, 0.0001f)
    }

    @Test
    fun swipeTouchDragAndZoom_mapOneToOneAndClamp() {
        val state = WallpaperMotionState()
        assertTrue(state.onSwipeChanged(0.25f))
        assertEquals(0.25f, state.swipeProgress, 0.0001f)
        assertTrue(state.hasUserScrubbedSwipe)

        assertTrue(state.onTouchDragDelta(0.30f))
        assertEquals(0.55f, state.swipeProgress, 0.0001f)

        assertTrue(state.onZoomChanged(0.8f))
        assertEquals(0.8f, state.zoomProgress, 0.0001f)
        assertTrue(state.onZoomChanged(1.5f))
        assertEquals(1.0f, state.zoomProgress, 0.0001f)
    }
}
