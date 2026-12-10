package com.skray9403.depthwall

import com.skray9403.depthwall.data.OcclusionMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.FloatBuffer

class OcclusionMathTest {

    @Test
    fun computeClockTopRatio_placesClockAboveSubjectWithTargetOverlap() {
        val width = 100
        val height = 200
        val mask = FloatBuffer.allocate(width * height)
        // Subject starts at y = 60 (30% down) in the center band
        for (y in 60 until height) {
            for (x in 30 until 70) {
                mask.put(y * width + x, 0.95f)
            }
        }
        mask.rewind()

        val ratio = OcclusionMath.computeClockTopRatio(
            mask = mask,
            width = width,
            height = height,
            clockHeightRatio = 0.14f,
            targetOverlap = 0.20f
        )

        // 0.30 - 0.14 * 0.80 = 0.188
        assertEquals(0.188f, ratio, 0.01f)
    }

    @Test
    fun computeClockTopRatio_clampsToSafeBoundsWhenSubjectIsAtTop() {
        val width = 100
        val height = 200
        val mask = FloatBuffer.allocate(width * height)
        for (i in 0 until width * height) {
            mask.put(i, 1.0f)
        }
        mask.rewind()

        val ratio = OcclusionMath.computeClockTopRatio(mask, width, height)
        assertTrue(ratio >= 0.08f)
    }
}
