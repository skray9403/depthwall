package com.skray9403.depthwall.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max

data class LoadedDepthLayers(
    val bgBitmap: Bitmap,
    val fgBitmap: Bitmap,
    val suggestedClockTopRatio: Float
)

object DepthPreprocessor {

    private const val DIR_NAME = "depth_wall"
    private const val BG_FILE = "bg.png"
    private const val FG_FILE = "fg.png"

    fun getLayersDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    fun getBgFile(context: Context): File = File(getLayersDir(context), BG_FILE)
    fun getFgFile(context: Context): File = File(getLayersDir(context), FG_FILE)

    suspend fun loadSavedLayersOrSample(context: Context): LoadedDepthLayers =
        withContext(Dispatchers.IO) {
            val bgFile = getBgFile(context)
            val fgFile = getFgFile(context)

            if (!bgFile.exists() || !fgFile.exists()) {
                generateSampleLayers(context)
            }

            val bg = BitmapFactory.decodeFile(bgFile.absolutePath)
            val fg = BitmapFactory.decodeFile(fgFile.absolutePath)
            if (bg != null && fg != null) {
                LoadedDepthLayers(bg, fg, 0.15f)
            } else {
                generateSampleLayers(context)
            }
        }

    suspend fun processPhotoUri(context: Context, uri: Uri): Result<LoadedDepthLayers> =
        withContext(Dispatchers.Default) {
            runCatching {
                val metrics = context.resources.displayMetrics
                val targetW = metrics.widthPixels.coerceAtLeast(720)
                val targetH = metrics.heightPixels.coerceAtLeast(1560)

                val source = ImageDecoder.createSource(context.contentResolver, uri)
                val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val srcW = info.size.width.coerceAtLeast(1)
                    val srcH = info.size.height.coerceAtLeast(1)
                    val scale = max(targetW.toFloat() / srcW, targetH.toFloat() / srcH)
                    if (scale < 1f) {
                        decoder.setTargetSize(
                            (srcW * scale).toInt().coerceAtLeast(1),
                            (srcH * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }

                val bgBitmap = centerCropToScreen(decoded, targetW, targetH)
                if (decoded !== bgBitmap) {
                    decoded.recycle()
                }

                val options = SubjectSegmenterOptions.Builder()
                    .enableForegroundBitmap()
                    .enableForegroundConfidenceMask()
                    .build()

                val segmenter = SubjectSegmentation.getClient(options)
                val result = try {
                    segmenter.process(InputImage.fromBitmap(bgBitmap, 0)).awaitTask()
                } finally {
                    segmenter.close()
                }

                val fgRaw = result.foregroundBitmap
                    ?: throw IllegalStateException("No foreground subject detected in this photo.")

                val fgBitmap = if (fgRaw.width == targetW && fgRaw.height == targetH) {
                    fgRaw
                } else {
                    Bitmap.createScaledBitmap(fgRaw, targetW, targetH, true).also {
                        if (it !== fgRaw) fgRaw.recycle()
                    }
                }

                val mask = result.foregroundConfidenceMask
                val clockTopRatio = if (mask != null) {
                    OcclusionMath.computeClockTopRatio(mask, bgBitmap.width, bgBitmap.height)
                } else {
                    0.14f
                }

                saveBitmapAtomically(bgBitmap, getBgFile(context))
                saveBitmapAtomically(fgBitmap, getFgFile(context))

                LoadedDepthLayers(bgBitmap, fgBitmap, clockTopRatio)
            }
        }

    private fun generateSampleLayers(context: Context): LoadedDepthLayers {
        val metrics = context.resources.displayMetrics
        val w = metrics.widthPixels.coerceIn(720, 1440)
        val h = metrics.heightPixels.coerceIn(1440, 3200)

        val bg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val bgCanvas = Canvas(bg)

        // Atmospheric twilight sky gradient
        val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(
                    Color.rgb(18, 24, 46),
                    Color.rgb(52, 62, 108),
                    Color.rgb(198, 118, 102),
                    Color.rgb(24, 26, 36)
                ),
                floatArrayOf(0f, 0.38f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        bgCanvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), skyPaint)

        // Distant mountain ridge on background layer
        val farMountainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(38, 42, 68)
        }
        val farPath = Path().apply {
            moveTo(0f, h * 0.56f)
            lineTo(w * 0.28f, h * 0.42f)
            lineTo(w * 0.62f, h * 0.50f)
            lineTo(w * 1.0f, h * 0.39f)
            lineTo(w.toFloat(), h.toFloat())
            lineTo(0f, h.toFloat())
            close()
        }
        bgCanvas.drawPath(farPath, farMountainPaint)

        // Foreground peak cutout (overlaps bottom of clock at y ~ 0.24h)
        val fg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val fgCanvas = Canvas(fg)
        val peakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.24f, 0f, h.toFloat(),
                intArrayOf(
                    Color.rgb(28, 32, 48),
                    Color.rgb(14, 16, 24)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        val peakPath = Path().apply {
            moveTo(0f, h * 0.64f)
            lineTo(w * 0.20f, h * 0.48f)
            lineTo(w * 0.50f, h * 0.24f)
            lineTo(w * 0.80f, h * 0.47f)
            lineTo(w.toFloat(), h * 0.61f)
            lineTo(w.toFloat(), h.toFloat())
            lineTo(0f, h.toFloat())
            close()
        }
        fgCanvas.drawPath(peakPath, peakPaint)

        // Composite peak onto bg as well so bg stays full-bleed during parallax
        bgCanvas.drawBitmap(fg, 0f, 0f, null)

        saveBitmapAtomically(bg, getBgFile(context))
        saveBitmapAtomically(fg, getFgFile(context))

        return LoadedDepthLayers(bg, fg, 0.14f)
    }

    private fun centerCropToScreen(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val scale = max(targetW.toFloat() / src.width, targetH.toFloat() / src.height)
        val scaledW = (src.width * scale).toInt().coerceAtLeast(targetW)
        val scaledH = (src.height * scale).toInt().coerceAtLeast(targetH)
        val scaled = Bitmap.createScaledBitmap(src, scaledW, scaledH, true)
        val cropX = ((scaledW - targetW) / 2).coerceAtLeast(0)
        val cropY = ((scaledH - targetH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(scaled, cropX, cropY, targetW, targetH)
        if (scaled !== cropped) scaled.recycle()
        return cropped
    }

    private fun saveBitmapAtomically(bitmap: Bitmap, target: File) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }

    private suspend fun <T> Task<T>.awaitTask(): T =
        suspendCancellableCoroutine { cont ->
            addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result)
            }
            addOnFailureListener { e ->
                if (cont.isActive) cont.resumeWithException(e)
            }
            addOnCanceledListener {
                cont.cancel()
            }
        }
}
