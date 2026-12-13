package com.skray9403.depthwall.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object VideoFrameBaker {

    private const val DIR_NAME = "video_frames"
    private const val FRAME_COUNT = 24
    private const val MAX_DURATION_MS = 6_000L
    private const val TARGET_WIDTH = 540
    private const val TARGET_HEIGHT = 1200

    fun getFramesDir(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    fun hasBakedFrames(context: Context): Boolean {
        val dir = getFramesDir(context)
        return File(dir, frameFileName(0)).exists() && File(dir, frameFileName(1)).exists()
    }

    fun loadBakedFramesSync(context: Context): List<Bitmap> {
        val dir = getFramesDir(context)
        val files = (0 until FRAME_COUNT)
            .map { File(dir, frameFileName(it)) }
            .filter { it.exists() }
        if (files.isEmpty()) return emptyList()

        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return files.mapNotNull { file ->
            runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
        }
    }

    suspend fun bakeVideoUri(context: Context, uri: Uri): Result<List<Bitmap>> =
        withContext(Dispatchers.Default) {
            runCatching {
                val appContext = context.applicationContext
                val retriever = MediaMetadataRetriever()
                val extracted = mutableListOf<Bitmap>()
                try {
                    retriever.setDataSource(appContext, uri)
                    val rawDurationMs = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                        ?: 3_000L

                    val effectiveDurationMs = rawDurationMs.coerceIn(400L, MAX_DURATION_MS)
                    val stepUs = (effectiveDurationMs * 1_000L) / (FRAME_COUNT - 1).coerceAtLeast(1)

                    val dir = getFramesDir(appContext)
                    dir.listFiles()?.forEach { it.delete() }

                    for (i in 0 until FRAME_COUNT) {
                        val timeUs = (i * stepUs).coerceAtMost((effectiveDurationMs - 30L).coerceAtLeast(0L) * 1_000L)
                        val frame = retriever.getScaledFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST,
                            TARGET_WIDTH,
                            TARGET_HEIGHT
                        ) ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)

                        if (frame != null) {
                            val outFile = File(dir, frameFileName(extracted.size))
                            saveJpegAtomically(frame, outFile)
                            extracted.add(frame)
                        }
                    }

                    if (extracted.size < 2) {
                        throw IllegalStateException("Could not extract enough frames from this video.")
                    }
                    extracted
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }

    private fun frameFileName(index: Int): String = "frame_%02d.jpg".format(index)

    private fun saveJpegAtomically(bitmap: Bitmap, dest: File) {
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        FileOutputStream(tmp).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
        }
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }
}
