package com.heider.aicreator

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object LocalVideoExporter {

    suspend fun cropAndSaveImage(
        context: Context,
        sourceUri: Uri,
        format: AspectFormat
    ): File = withContext(Dispatchers.IO) {
        val orientation = readExifOrientation(context, sourceUri)
        val raw = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: throw IllegalStateException("No se pudo abrir la imagen seleccionada.")

        val oriented = rotateIfNeeded(raw, orientation)
        if (oriented !== raw) raw.recycle()

        val srcRatio = oriented.width.toFloat() / oriented.height.toFloat()
        val dstRatio = format.width.toFloat() / format.height.toFloat()

        val (cropW, cropH) = if (srcRatio > dstRatio) {
            val w = (oriented.height * dstRatio).toInt().coerceAtLeast(1)
            w.coerceAtMost(oriented.width) to oriented.height
        } else {
            val h = (oriented.width / dstRatio).toInt().coerceAtLeast(1)
            oriented.width to h.coerceAtMost(oriented.height)
        }
        val startX = ((oriented.width - cropW) / 2).coerceAtLeast(0)
        val startY = ((oriented.height - cropH) / 2).coerceAtLeast(0)

        val cropped = Bitmap.createBitmap(oriented, startX, startY, cropW, cropH)
        if (cropped !== oriented) oriented.recycle()

        val scaled = Bitmap.createScaledBitmap(cropped, format.width, format.height, true)
        if (scaled !== cropped) cropped.recycle()

        val outFile = File(context.cacheDir, "heider_img_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 95, fos)
        }
        scaled.recycle()
        outFile
    }

    @OptIn(UnstableApi::class)
    suspend fun export15sMp4(
        context: Context,
        preparedImageFile: File,
        format: AspectFormat,
        durationSeconds: Int = 15
    ): File = withContext(Dispatchers.Main) {
        val durationMs = durationSeconds * 1_000L
        val durationUs = durationSeconds * 1_000_000L
        val outputFile = File(context.cacheDir, "heider_15s_${System.currentTimeMillis()}.mp4")
        if (outputFile.exists()) outputFile.delete()

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(preparedImageFile))
            .setMimeType(MimeTypes.IMAGE_JPEG)
            .setImageDurationMs(durationMs)
            .build()

        val presentation = Presentation.createForWidthAndHeight(
            format.width,
            format.height,
            Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
        )

        val zoomEffect = object : MatrixTransformation {
            override fun getMatrix(presentationTimeUs: Long): Matrix {
                val p = (presentationTimeUs.toDouble() / durationUs.toDouble())
                    .coerceIn(0.0, 1.0)
                    .toFloat()
                val eased = p * p * (3f - 2f * p)
                val scale = 1.0f + 0.14f * eased
                return Matrix().apply { setScale(scale, scale) }
            }
        }

        val editedMediaItem = EditedMediaItem.Builder(mediaItem)
            .setDurationUs(durationUs)
            .setFrameRate(30)
            .setRemoveAudio(true)
            .setEffects(Effects(emptyList(), listOf<Effect>(presentation, zoomEffect)))
            .build()

        suspendCancellableCoroutine { cont ->
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(outputFile)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (cont.isActive) cont.resumeWithException(exportException)
                    }
                })
                .build()

            try {
                transformer.start(editedMediaItem, outputFile.absolutePath)
            } catch (e: Exception) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            cont.invokeOnCancellation {
                Handler(Looper.getMainLooper()).post { transformer.cancel() }
            }
        }
    }

    suspend fun saveImageToGallery(context: Context, imageFile: File): Result<String> =
        saveMedia(
            context = context,
            sourceFile = imageFile,
            displayName = "HEIDER_${System.currentTimeMillis()}.jpg",
            mimeType = "image/jpeg",
            isVideo = false
        )

    suspend fun saveVideoToGallery(context: Context, videoFile: File): Result<String> =
        saveMedia(
            context = context,
            sourceFile = videoFile,
            displayName = "HEIDER_15s_${System.currentTimeMillis()}.mp4",
            mimeType = "video/mp4",
            isVideo = true
        )

    private suspend fun saveMedia(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        isVideo: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = if (isVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val relativePath = if (isVideo) {
                    "${Environment.DIRECTORY_MOVIES}/HeiderAI"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/HeiderAI"
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values)
                    ?: return@withContext Result.failure(IllegalStateException("No se pudo guardar en galería."))
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: throw IllegalStateException("No se pudo escribir el archivo.")
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                Result.success(if (isVideo) "Video guardado en Movies/HeiderAI" else "Foto guardada en Pictures/HeiderAI")
            } else {
                val dir = context.getExternalFilesDir(
                    if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                ) ?: context.filesDir
                val dest = File(dir, displayName)
                sourceFile.copyTo(dest, overwrite = true)
                Result.success("Guardado en ${dest.absolutePath}")
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Error al guardar: ${e.localizedMessage ?: "desconocido"}"))
        }
    }

    private fun readExifOrientation(context: Context, uri: Uri): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            } else {
                ExifInterface.ORIENTATION_NORMAL
            }
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun rotateIfNeeded(bitmap: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bitmap
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
