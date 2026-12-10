package com.skray9403.depthwall.data

import java.nio.FloatBuffer

object OcclusionMath {
    /**
     * Scans the foreground confidence mask (row-major [0f..1f]) in the horizontal
     * center band to find where the subject starts vertically, then places the
     * clock so the subject overlaps ~20% of the clock's bottom edge.
     */
    fun computeClockTopRatio(
        mask: FloatBuffer,
        width: Int,
        height: Int,
        clockHeightRatio: Float = 0.14f,
        targetOverlap: Float = 0.20f
    ): Float {
        if (width <= 0 || height <= 0) return 0.14f
        val startX = (width * 0.20f).toInt()
        val endX = (width * 0.80f).toInt()
        var subjectTopY = height

        outer@ for (y in 0 until height step 4) {
            val rowOffset = y * width
            for (x in startX until endX step 4) {
                val idx = rowOffset + x
                if (idx < mask.limit() && mask.get(idx) > 0.60f) {
                    subjectTopY = y
                    break@outer
                }
            }
        }

        val subjectTopRatio = subjectTopY.toFloat() / height.toFloat()
        val idealTop = subjectTopRatio - clockHeightRatio * (1f - targetOverlap)
        return idealTop.coerceIn(0.08f, 0.35f)
    }

    /**
     * Fallback occlusion scan using ARGB pixel array alpha channel.
     */
    fun computeClockTopRatioFromPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        clockHeightRatio: Float = 0.14f,
        targetOverlap: Float = 0.20f
    ): Float {
        if (width <= 0 || height <= 0) return 0.14f
        val startX = (width * 0.20f).toInt()
        val endX = (width * 0.80f).toInt()
        var subjectTopY = height

        outer@ for (y in 0 until height step 4) {
            val rowOffset = y * width
            for (x in startX until endX step 4) {
                val idx = rowOffset + x
                if (idx < pixels.size) {
                    val alpha = (pixels[idx] ushr 24) and 0xFF
                    if (alpha > 153) {
                        subjectTopY = y
                        break@outer
                    }
                }
            }
        }

        val subjectTopRatio = subjectTopY.toFloat() / height.toFloat()
        val idealTop = subjectTopRatio - clockHeightRatio * (1f - targetOverlap)
        return idealTop.coerceIn(0.08f, 0.35f)
    }
}
