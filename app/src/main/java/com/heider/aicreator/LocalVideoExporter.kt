package com.heider.aicreator

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
object LocalVideoExporter {

    fun decodeAndCropToAspect(bytes: ByteArray, aspect: AspectPreset): Bitmap {
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("No se pudo decodificar la imagen generada.")
        return cropBitmapToAspect(raw, aspect)
    }

    fun bitmapFromUri(context: Context, uri: Uri, maxDim: Int = 1280): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: throw IllegalStateException("No se pudo leer la imagen seleccionada.")
    }

    fun cropBitmapToAspect(src: Bitmap, aspect: AspectPreset): Bitmap {
        val targetW = aspect.outWidth - (aspect.outWidth % 2)
        val targetH = aspect.outHeight - (aspect.outHeight % 2)
        val scale = max(
            targetW.toFloat() / src.width.toFloat(),
            targetH.toFloat() / src.height.toFloat()
        )
        val scaledW = src.width * scale
        val scaledH = src.height * scale
        val dx = (targetW - scaledW) / 2f
        val dy = (targetH - scaledH) / 2f

        val output = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postTranslate(dx, dy)
        }
        canvas.drawBitmap(src, matrix, paint)
        return output
    }

    fun bitmapToJpegBytes(bitmap: Bitmap, quality: Int = 92): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    suspend fun exportImageToVideo(
        context: Context,
        bitmap: Bitmap,
        aspect: AspectPreset,
        durationSeconds: Int,
        motionMode: LocalMotionMode,
        outputFile: File,
        onProgress: (Float) -> Unit
    ): File {
        val tempImageFile = withContext(Dispatchers.IO) {
            val cropped = cropBitmapToAspect(bitmap, aspect)
            val tmp = File(context.cacheDir, "heider_frame_${System.currentTimeMillis()}.jpg")
            FileOutputStream(tmp).use { out ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 94, out)
            }
            tmp
        }

        val durationMs = durationSeconds.coerceIn(3, 60) * 1_000L
        val durationUs = durationMs * 1_000L
        val targetW = aspect.outWidth - (aspect.outWidth % 2)
        val targetH = aspect.outHeight - (aspect.outHeight % 2)

        val videoEffects = mutableListOf<Effect>(
            Presentation.createForWidthAndHeight(
                targetW,
                targetH,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            )
        )

        if (motionMode == LocalMotionMode.SMOOTH_ZOOM) {
            videoEffects.add(
                MatrixTransformation { presentationTimeUs ->
                    val progress = (presentationTimeUs.toDouble() / durationUs.toDouble()).coerceIn(0.0, 1.0)
                    val eased = (0.5 - 0.5 * cos(progress * PI)).toFloat()
                    val scale = 1.0f + (0.10f * eased)
                    Matrix().apply { postScale(scale, scale) }
                }
            )
        }

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(tempImageFile))
            .setMimeType(MimeTypes.IMAGE_JPEG)
            .setImageDurationMs(durationMs)
            .build()

        val editedItem = EditedMediaItem.Builder(mediaItem)
            .setDurationUs(durationUs)
            .setFrameRate(30)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()

        return try {
            runTransformer(context, editedItem = editedItem, composition = null, outputFile = outputFile, onProgress = onProgress)
        } finally {
            runCatching { tempImageFile.delete() }
        }
    }

    suspend fun concatVideos(
        context: Context,
        clipFiles: List<File>,
        outputFile: File,
        stripAudio: Boolean,
        onProgress: (Float) -> Unit
    ): File {
        require(clipFiles.isNotEmpty()) { "No hay clips para unir." }
        val allHaveAudio = !stripAudio && clipFiles.all { hasAudioTrack(it) }
        val editedItems = clipFiles.map { file ->
            EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(file)))
                .setRemoveAudio(!allHaveAudio)
                .build()
        }
        val sequence = EditedMediaItemSequence(editedItems)
        val composition = Composition.Builder(listOf(sequence)).build()
        return runTransformer(context, editedItem = null, composition = composition, outputFile = outputFile, onProgress = onProgress)
    }

    private suspend fun runTransformer(
        context: Context,
        editedItem: EditedMediaItem?,
        composition: Composition?,
        outputFile: File,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.Main) {
        if (outputFile.exists()) outputFile.delete()
        val handler = Handler(Looper.getMainLooper())
        val progressHolder = ProgressHolder()

        suspendCancellableCoroutine { cont ->
            var pollRunnable: Runnable? = null
            var transformer: Transformer? = null

            val stopPolling = {
                pollRunnable?.let { handler.removeCallbacks(it) }
            }

            val listener = object : Transformer.Listener {
                override fun onCompleted(comp: Composition, exportResult: ExportResult) {
                    stopPolling()
                    onProgress(1f)
                    if (cont.isActive) cont.resume(outputFile)
                }

                override fun onError(
                    comp: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    stopPolling()
                    runCatching { outputFile.delete() }
                    if (cont.isActive) {
                        cont.resumeWithException(
                            IllegalStateException("Error exportando MP4: ${exportException.message ?: "codec"}")
                        )
                    }
                }
            }

            transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(listener)
                .build()

            pollRunnable = object : Runnable {
                override fun run() {
                    val t = transformer ?: return
                    val state = t.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress((progressHolder.progress / 100f).coerceIn(0f, 0.99f))
                    }
                    handler.postDelayed(this, 250L)
                }
            }

            cont.invokeOnCancellation {
                handler.post {
                    stopPolling()
                    runCatching { transformer?.cancel() }
                    runCatching { outputFile.delete() }
                }
            }

            try {
                if (composition != null) {
                    transformer.start(composition, outputFile.absolutePath)
                } else if (editedItem != null) {
                    transformer.start(editedItem, outputFile.absolutePath)
                } else {
                    cont.resumeWithException(IllegalArgumentException("Sin entrada de video."))
                    return@suspendCancellableCoroutine
                }
                handler.post(pollRunnable)
            } catch (e: Exception) {
                stopPolling()
                if (cont.isActive) cont.resumeWithException(e)
            }
        }
    }

    private fun hasAudioTrack(file: File): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) return true
            }
            false
        } catch (_: Exception) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    fun saveImageToGallery(context: Context, bitmap: Bitmap, prefix: String = "HEIDER"): Uri {
        val fileName = "${prefix}_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/HeiderAI")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("No se pudo crear el archivo en Pictures/HeiderAI.")
        resolver.openOutputStream(uri)?.use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) {
                throw IllegalStateException("No se pudo escribir la foto en la galería.")
            }
        } ?: throw IllegalStateException("Error abriendo salida de imagen.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    fun saveVideoToGallery(context: Context, videoFile: File, prefix: String = "HEIDER"): Uri {
        val fileName = "${prefix}_${System.currentTimeMillis()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/HeiderAI")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("No se pudo crear el archivo en Movies/HeiderAI.")
        resolver.openOutputStream(uri)?.use { out ->
            videoFile.inputStream().use { input -> input.copyTo(out) }
        } ?: throw IllegalStateException("Error abriendo salida de video.")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }

    fun saveBitmapToInternalFile(context: Context, bitmap: Bitmap, name: String): File {
        val dir = File(context.filesDir, "history").apply { mkdirs() }
        val file = File(dir, "$name.jpg")
        val ratio = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
        val thumbW = 360
        val thumbH = (thumbW / ratio).roundToInt().coerceAtLeast(200)
        val scaled = Bitmap.createScaledBitmap(bitmap, thumbW, thumbH, true)
        FileOutputStream(file).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }
        return file
    }

    fun copyFileToInternalFile(context: Context, source: File, name: String): File {
        val dir = File(context.filesDir, "history").apply { mkdirs() }
        val dest = File(dir, "$name.mp4")
        source.copyTo(dest, overwrite = true)
        return dest
    }
}
