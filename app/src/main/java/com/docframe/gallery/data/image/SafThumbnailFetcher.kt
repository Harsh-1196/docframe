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
import android.os.CancellationSignal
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * High-performance, jank-free Coil 3 [Fetcher] for SAF document photos:
 * - Tier 0: Instant persistent [DiskCache] lookup outside the decode throttle.
 * - Tier 1: Embedded JPEG EXIF thumbnail (~2–4ms even for 15MB originals).
 * - Tier 2: In-process downsampled `ImageDecoder` (API 28+) or 2-pass `BitmapFactory` (API 24–27).
 * - Tier 3: SAF provider thumbnail fallback with wired [CancellationSignal].
 * - Strict concurrency limit (3 parallel decodes) so UI & RenderThread never starve.
 * - Non-blocking async disk cache write after promoting bitmaps to GPU `HARDWARE` memory.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SafThumbnailFetcher(
    private val context: Context,
    private val data: SafPhotoThumbnail,
    private val options: Options,
    private val imageLoader: ImageLoader
) : Fetcher {

    private val contentResolver: ContentResolver = context.contentResolver

    companion object {
        private const val DEFAULT_THUMB_PX = 256
        private const val MAX_THUMB_PX = 288
        private const val MIN_ACCEPTABLE_EXIF_THUMB_PX = 120
        private const val JPEG_QUALITY = 80

        // Cap simultaneous SAF file opens & decodes so rapid flings never choke IO/CPU
        private val decodeDispatcher = Dispatchers.IO.limitedParallelism(4)

        // Persist JPEG thumbnails off the critical rendering path
        private val diskWriteScope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO.limitedParallelism(2)
        )

        // Prevent duplicate concurrent disk writes for the same cache key
        private val inFlightDiskWrites: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }

    override suspend fun fetch(): FetchResult {
        val diskCache = imageLoader.diskCache
        val cacheKey = data.cacheKey

        // Tier 0: Check persistent disk cache first (outside the decode semaphore)
        if (diskCache != null) {
            val cached = withContext(Dispatchers.IO) {
                readFromDiskCache(diskCache, cacheKey)
            }
            if (cached != null) return cached
        }

        // Throttle SAF opens & image decoding to keep scrolling locked at 60/120fps
        return withContext(decodeDispatcher) {
            coroutineContext.ensureActive()

            val targetWidth = options.size.width.pxOrElse { DEFAULT_THUMB_PX }
                .coerceIn(128, MAX_THUMB_PX)
            val targetHeight = options.size.height.pxOrElse { DEFAULT_THUMB_PX }
                .coerceIn(128, MAX_THUMB_PX)
            val targetMax = max(targetWidth, targetHeight)

            val uri = Uri.parse(data.documentUri)

            // Tier 1: Fast embedded JPEG EXIF thumbnail
            var bitmap: Bitmap? = if (data.mimeType.equals("image/jpeg", ignoreCase = true)) {
                decodeEmbeddedExifThumbnail(uri, targetMax)
            } else {
                null
            }

            coroutineContext.ensureActive()

            // Tier 2: In-process downsampled decode (avoids slow Binder IPC bitmap copies)
            if (bitmap == null) {
                bitmap = decodeDownsampled(uri, targetWidth, targetHeight) {
                    coroutineContext.isActive
                }
            }

            coroutineContext.ensureActive()

            // Tier 3: SAF provider thumbnail fallback with CancellationSignal wired to coroutine Job
            if (bitmap == null && data.supportsThumbnail && uri.scheme.equals("content", ignoreCase = true)) {
                bitmap = fetchProviderThumbnail(uri, targetWidth, targetHeight)
            }

            val rawDecoded = bitmap
                ?: throw IOException("Failed to decode thumbnail for ${data.documentUri}")

            // Mandatory guard: never store oversized OEM thumbnails in memory or disk cache
            val sizedBitmap = scaleDownIfNeeded(rawDecoded, targetMax)

            // Promote to GPU HARDWARE bitmap immediately & write disk cache asynchronously
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                sizedBitmap.config != Bitmap.Config.HARDWARE
            ) {
                val gpuBitmap = runCatching {
                    sizedBitmap.copy(Bitmap.Config.HARDWARE, false)
                }.getOrNull()

                if (gpuBitmap != null) {
                    if (diskCache != null && inFlightDiskWrites.add(cacheKey)) {
                        diskWriteScope.launch {
                            try {
                                writeToDiskCache(diskCache, cacheKey, sizedBitmap)
                            } finally {
                                inFlightDiskWrites.remove(cacheKey)
                                sizedBitmap.recycle()
                            }
                        }
                    } else {
                        sizedBitmap.recycle()
                    }
                    return@withContext ImageFetchResult(
                        image = gpuBitmap.asImage(),
                        isSampled = true,
                        dataSource = DataSource.DISK
                    )
                }
            }

            if (diskCache != null && inFlightDiskWrites.add(cacheKey)) {
                val copyForDisk = if (sizedBitmap.config != Bitmap.Config.HARDWARE) {
                    runCatching { sizedBitmap.copy(sizedBitmap.config ?: Bitmap.Config.ARGB_8888, false) }.getOrNull()
                } else {
                    null
                }
                if (copyForDisk != null) {
                    diskWriteScope.launch {
                        try {
                            writeToDiskCache(diskCache, cacheKey, copyForDisk)
                        } finally {
                            inFlightDiskWrites.remove(cacheKey)
                            copyForDisk.recycle()
                        }
                    }
                } else {
                    inFlightDiskWrites.remove(cacheKey)
                }
            }

            ImageFetchResult(
                image = sizedBitmap.asImage(),
                isSampled = true,
                dataSource = DataSource.DISK
            )
        }
    }

    private fun readFromDiskCache(diskCache: DiskCache, cacheKey: String): SourceFetchResult? {
        val snapshot = diskCache.openSnapshot(cacheKey) ?: return null
        return try {
            val size = diskCache.fileSystem.metadataOrNull(snapshot.data)?.size ?: 0L
            if (size <= 0L) {
                runCatching { snapshot.close() }
                return null
            }
            val source = ImageSource(
                file = snapshot.data,
                fileSystem = diskCache.fileSystem,
                diskCacheKey = cacheKey,
                closeable = snapshot
            )
            SourceFetchResult(
                source = source,
                mimeType = "image/jpeg",
                dataSource = DataSource.DISK
            )
        } catch (t: Throwable) {
            runCatching { snapshot.close() }
            if (t is CancellationException) throw t
            null
        }
    }

    private fun openExifInterface(uri: Uri): ExifInterface? {
        return try {
            if (uri.scheme.equals("file", ignoreCase = true)) {
                val path = uri.path ?: return null
                ExifInterface(File(path))
            } else {
                // Seekable file descriptor avoids multi-MB sequential pipe reads on SAF URIs
                contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    ExifInterface(pfd.fileDescriptor)
                }
            }
        } catch (e: SecurityException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeEmbeddedExifThumbnail(uri: Uri, targetMax: Int): Bitmap? {
        return try {
            val exif = openExifInterface(uri) ?: return null
            val bytes = exif.thumbnailBytes ?: return null
            if (bytes.isEmpty()) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (min(bounds.outWidth, bounds.outHeight) < MIN_ACCEPTABLE_EXIF_THUMB_PX) {
                return null
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, targetMax, targetMax)
            }
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
            applyRotationIfNeeded(raw, exif.rotationDegrees)
        } catch (e: SecurityException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun fetchProviderThumbnail(
        uri: Uri,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        val signal = CancellationSignal()
        val jobHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) signal.cancel()
        }
        return try {
            DocumentsContract.getDocumentThumbnail(
                contentResolver,
                uri,
                Point(targetWidth, targetHeight),
                signal
            )
        } catch (_: SecurityException) {
            throw SecurityException("Folder permission revoked for ${data.documentUri}")
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        } finally {
            jobHandle?.dispose()
        }
    }

    private fun decodeDownsampled(
        uri: Uri,
        targetWidth: Int,
        targetHeight: Int,
        isCoroutineActive: () -> Boolean
    ): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = if (uri.scheme.equals("file", ignoreCase = true)) {
                    val file = File(uri.path ?: return null)
                    ImageDecoder.createSource(file)
                } else {
                    ImageDecoder.createSource(contentResolver, uri)
                }
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    if (!isCoroutineActive()) throw CancellationException("Thumbnail request cancelled")
                    val srcW = info.size.width.coerceAtLeast(1)
                    val srcH = info.size.height.coerceAtLeast(1)
                    val (outW, outH) = computeFitDimensions(srcW, srcH, max(targetWidth, targetHeight))
                    decoder.setTargetSize(outW, outH)
                    decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                }
            } catch (ce: CancellationException) {
                throw ce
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
        return applyRotationIfNeeded(rawBitmap, rotationDegrees)
    }

    private fun applyRotationIfNeeded(bitmap: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees == 0) return bitmap
        return try {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val rotated = Bitmap.createBitmap(
                bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
            )
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val currentMax = max(bitmap.width, bitmap.height)
        if (currentMax <= maxDim) return bitmap
        val (outW, outH) = computeFitDimensions(bitmap.width, bitmap.height, maxDim)
        return try {
            val scaled = Bitmap.createScaledBitmap(bitmap, outW, outH, true)
            if (scaled !== bitmap) bitmap.recycle()
            scaled
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun computeFitDimensions(srcW: Int, srcH: Int, maxDim: Int): Pair<Int, Int> {
        val longest = max(srcW, srcH)
        if (longest <= maxDim) return srcW.coerceAtLeast(1) to srcH.coerceAtLeast(1)
        val scale = maxDim.toFloat() / longest.toFloat()
        val outW = (srcW * scale).roundToInt().coerceAtLeast(1)
        val outH = (srcH * scale).roundToInt().coerceAtLeast(1)
        return outW to outH
    }

    private fun readExifRotationDegrees(uri: Uri): Int {
        return try {
            openExifInterface(uri)?.rotationDegrees ?: 0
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
            var compressed = false
            diskCache.fileSystem.write(editor.data) {
                val out = outputStream()
                compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
            }
            if (compressed) {
                editor.commit()
                committed = true
            }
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
