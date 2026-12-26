package com.docframe.gallery.data.image

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Point
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.exifinterface.media.ExifInterface
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.size.pxOrElse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * High-performance Coil 3 [Fetcher] for SAF document photos:
 * 1. Serves instantly from Coil's persistent [DiskCache] on cache hits.
 * 2. Tries [DocumentsContract.getDocumentThumbnail] when `FLAG_SUPPORTS_THUMBNAIL` is set.
 * 3. Falls back to downsampled `ImageDecoder` (API 28+) or 2-pass `BitmapFactory` + EXIF
 *    rotation (API 24–27), capped at `MAX_THUMB_PX`.
 * 4. Persists the resulting JPEG thumbnail atomically to [DiskCache].
 */
class SafThumbnailFetcher(
    private val context: Context,
    private val data: SafPhotoThumbnail,
    private val options: Options,
    private val imageLoader: ImageLoader
) : Fetcher {

    private val contentResolver: ContentResolver = context.contentResolver

    companion object {
        private const val DEFAULT_THUMB_PX = 360
        private const val MAX_THUMB_PX = 420
        private const val JPEG_QUALITY = 82
    }

    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val diskCache = imageLoader.diskCache
        val cacheKey = data.cacheKey

        // 1. Check persistent disk cache first
        if (diskCache != null) {
            val snapshot = diskCache.openSnapshot(cacheKey)
            if (snapshot != null) {
                try {
                    val fileSystem = diskCache.fileSystem
                    val source = ImageSource(
                        file = snapshot.data,
                        fileSystem = fileSystem,
                        diskCacheKey = cacheKey,
                        closeable = snapshot
                    )
                    return@withContext SourceFetchResult(
                        source = source,
                        mimeType = "image/jpeg",
                        dataSource = DataSource.DISK
                    )
                } catch (t: Throwable) {
                    runCatching { snapshot.close() }
                    if (t is CancellationException) throw t
                }
            }
        }

        val targetWidth = options.size.width.pxOrElse { DEFAULT_THUMB_PX }
            .coerceIn(128, MAX_THUMB_PX)
        val targetHeight = options.size.height.pxOrElse { DEFAULT_THUMB_PX }
            .coerceIn(128, MAX_THUMB_PX)

        val uri = Uri.parse(data.documentUri)

        // 2. Try fast SAF provider thumbnail when supported
        var bitmap: Bitmap? = null
        if (data.supportsThumbnail && uri.scheme.equals("content", ignoreCase = true)) {
            bitmap = try {
                DocumentsContract.getDocumentThumbnail(
                    contentResolver,
                    uri,
                    Point(targetWidth, targetHeight),
                    null
                )
            } catch (_: SecurityException) {
                throw SecurityException("Folder permission revoked for ${data.documentUri}")
            } catch (_: Throwable) {
                null
            }
        }

        // 3. Fallback: memory-safe downsampled decode
        if (bitmap == null) {
            bitmap = decodeDownsampled(uri, targetWidth, targetHeight)
                ?: throw IOException("Failed to decode thumbnail for ${data.documentUri}")
        }

        // 4. Write compressed thumbnail into Coil's disk cache atomically
        if (diskCache != null) {
            writeToDiskCache(diskCache, cacheKey, bitmap)
        }

        ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = true,
            dataSource = DataSource.DISK
        )
    }

    private fun decodeDownsampled(uri: Uri, targetWidth: Int, targetHeight: Int): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = if (uri.scheme.equals("file", ignoreCase = true)) {
                    val file = File(uri.path ?: return null)
                    ImageDecoder.createSource(file)
                } else {
                    ImageDecoder.createSource(contentResolver, uri)
                }
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val srcW = info.size.width.coerceAtLeast(1)
                    val srcH = info.size.height.coerceAtLeast(1)
                    val sample = calculateInSampleSize(srcW, srcH, targetWidth, targetHeight)
                    decoder.setTargetSampleSize(sample)
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                }
            } catch (e: SecurityException) {
                throw e
            } catch (_: Throwable) {
                decodeWithBitmapFactory(uri, targetWidth, targetHeight)
            }
        } else {
            decodeWithBitmapFactory(uri, targetWidth, targetHeight)
        }
    }

    private fun decodeWithBitmapFactory(uri: Uri, targetWidth: Int, targetHeight: Int): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        openStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        } ?: return null

        val srcW = boundsOptions.outWidth
        val srcH = boundsOptions.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(srcW, srcH, targetWidth, targetHeight)
            inPreferredConfig = Bitmap.Config.RGB_565
        }

        val rawBitmap = openStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val rotationDegrees = readExifRotationDegrees(uri)
        if (rotationDegrees == 0) return rawBitmap

        return try {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val rotated = Bitmap.createBitmap(
                rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true
            )
            if (rotated !== rawBitmap) rawBitmap.recycle()
            rotated
        } catch (_: Throwable) {
            rawBitmap
        }
    }

    private fun readExifRotationDegrees(uri: Uri): Int {
        return try {
            openStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Throwable) {
            0
        }
    }

    private fun openStream(uri: Uri) = if (uri.scheme.equals("file", ignoreCase = true)) {
        uri.path?.let { FileInputStream(File(it)) }
    } else {
        contentResolver.openInputStream(uri)
    }

    private fun calculateInSampleSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (srcHeight > reqHeight || srcWidth > reqWidth) {
            val halfHeight = srcHeight / 2
            val halfWidth = srcWidth / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun writeToDiskCache(diskCache: DiskCache, key: String, bitmap: Bitmap) {
        val editor = diskCache.openEditor(key) ?: return
        var committed = false
        try {
            diskCache.fileSystem.write(editor.data) {
                // Compress directly via Okio BufferedSink.outputStream()
                val out = outputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
            }
            editor.commit()
            committed = true
        } catch (_: Throwable) {
            // Non-fatal: cache write failure should not block rendering
        } finally {
            if (!committed) {
                runCatching { editor.abort() }
            }
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<SafPhotoThumbnail> {
        override fun create(
            data: SafPhotoThumbnail,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = SafThumbnailFetcher(context.applicationContext, data, options, imageLoader)
    }
}
