package com.docframe.gallery.data.export

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.docframe.gallery.domain.model.DocumentPhoto
import com.docframe.gallery.domain.util.ImageFilterUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

sealed interface ExportResult {
    data class Success(val mediaStoreUri: String) : ExportResult
    data object LowStorage : ExportResult
    data class Failure(val message: String, val cause: Throwable? = null) : ExportResult
}

/**
 * Atomic MediaStore exporter targeting `Pictures/DocPhotoGallery`.
 *
 * - On Android 10+ (API 29+): uses `IS_PENDING = 1` before writing bytes, verifies
 *   `bytesWritten > 0`, flips `IS_PENDING = 0` upon completion, and deletes the
 *   pending row in any error/cancellation path so zero 0-byte ghost files ever appear.
 * - On Android 7–9 (API 24–28): streams to a hidden `.tmp` file, validates `bytesWritten > 0`,
 *   atomically renames to a collision-free filename, and triggers `MediaScannerConnection`.
 */
class MediaStoreExporter(private val context: Context) {

    private val contentResolver: ContentResolver = context.contentResolver

    companion object {
        const val ALBUM_FOLDER_NAME = "DocPhotoGallery"
        const val RELATIVE_ALBUM_PATH = "Pictures/$ALBUM_FOLDER_NAME"
        private const val COPY_BUFFER_SIZE = 64 * 1024
        private const val MIN_FREE_BYTES = 100L * 1024L * 1024L // 100 MB safety floor
        private const val EXTRA_HEADROOM_BYTES = 50L * 1024L * 1024L // 50 MB buffer
    }

    suspend fun export(photo: DocumentPhoto): ExportResult = withContext(Dispatchers.IO) {
        if (!hasEnoughStorage(photo.sizeBytes)) {
            return@withContext ExportResult.LowStorage
        }

        val sanitizedName = ImageFilterUtil.sanitizeExportFilename(
            displayName = photo.displayName,
            mimeType = photo.mimeType
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            exportScopedMediaStore(photo, sanitizedName)
        } else {
            exportLegacyPicturesDirectory(photo, sanitizedName)
        }
    }

    private suspend fun exportScopedMediaStore(
        photo: DocumentPhoto,
        sanitizedName: String
    ): ExportResult {
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, sanitizedName)
            put(MediaStore.Images.Media.MIME_TYPE, photo.mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_ALBUM_PATH)
            put(MediaStore.Images.Media.IS_PENDING, 1)
            if (photo.lastModified > 0L) {
                put(MediaStore.Images.Media.DATE_MODIFIED, photo.lastModified / 1000L)
                put(MediaStore.Images.Media.DATE_TAKEN, photo.lastModified)
            }
        }

        val targetUri: Uri = contentResolver.insert(collection, values)
            ?: return ExportResult.Failure("Could not create MediaStore entry for $sanitizedName")

        try {
            val bytesWritten = openSourceStream(photo.documentUri).use { input ->
                val out = contentResolver.openOutputStream(targetUri, "w")
                    ?: throw IOException("Could not open output stream for $targetUri")
                out.use { output ->
                    copyWithCancellation(input, output)
                }
            }

            if (bytesWritten <= 0L) {
                throw IOException("Source document contained 0 bytes: ${photo.displayName}")
            }

            val finalizeValues = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            val updated = contentResolver.update(targetUri, finalizeValues, null, null)
            if (updated <= 0) {
                throw IOException("Failed to finalize pending MediaStore entry.")
            }

            return ExportResult.Success(targetUri.toString())
        } catch (t: Throwable) {
            // Always clean up partial / 0-byte MediaStore entries before propagating cancellation
            runCatching { contentResolver.delete(targetUri, null, null) }
            if (t is CancellationException) throw t
            return ExportResult.Failure(t.message ?: "Failed to export ${photo.displayName}", t)
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun exportLegacyPicturesDirectory(
        photo: DocumentPhoto,
        sanitizedName: String
    ): ExportResult {
        val picturesDir = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_PICTURES
        )
        val albumDir = File(picturesDir, ALBUM_FOLDER_NAME)
        if (!albumDir.exists() && !albumDir.mkdirs()) {
            return ExportResult.Failure("Could not create album directory: ${albumDir.absolutePath}")
        }

        val tempFile = File(albumDir, ".tmp_${System.nanoTime()}.part")
        val finalFile = resolveUniqueFile(albumDir, sanitizedName)

        try {
            val bytesWritten = openSourceStream(photo.documentUri).use { input ->
                FileOutputStream(tempFile).use { output ->
                    val written = copyWithCancellation(input, output)
                    output.fd.sync()
                    written
                }
            }

            if (bytesWritten <= 0L) {
                throw IOException("Source document contained 0 bytes: ${photo.displayName}")
            }

            if (!tempFile.renameTo(finalFile)) {
                throw IOException("Failed to finalize exported file: ${finalFile.name}")
            }

            if (photo.lastModified > 0L) {
                runCatching { finalFile.setLastModified(photo.lastModified) }
            }

            MediaScannerConnection.scanFile(
                context,
                arrayOf(finalFile.absolutePath),
                arrayOf(photo.mimeType),
                null
            )

            return ExportResult.Success(Uri.fromFile(finalFile).toString())
        } catch (t: Throwable) {
            if (tempFile.exists()) {
                runCatching { tempFile.delete() }
            }
            if (t is CancellationException) throw t
            return ExportResult.Failure(t.message ?: "Failed to export ${photo.displayName}", t)
        }
    }

    private fun openSourceStream(documentUri: String): InputStream {
        val parsed = Uri.parse(documentUri)
        return if (parsed.scheme.equals("file", ignoreCase = true)) {
            val path = parsed.path ?: throw IOException("Invalid file URI: $documentUri")
            FileInputStream(File(path))
        } else {
            contentResolver.openInputStream(parsed)
                ?: throw IOException("Unable to open input stream for $documentUri")
        }
    }

    private suspend fun copyWithCancellation(input: InputStream, output: OutputStream): Long {
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        var total = 0L
        while (true) {
            coroutineContext.ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            total += read
        }
        output.flush()
        return total
    }

    private fun resolveUniqueFile(directory: File, desiredName: String): File {
        var candidate = File(directory, desiredName)
        if (!candidate.exists()) return candidate

        val dotIdx = desiredName.lastIndexOf('.')
        val stem = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(directory, "${stem}_$counter$ext")
            counter++
        }
        return candidate
    }

    fun hasEnoughStorage(requiredFileSizeBytes: Long): Boolean {
        return try {
            val targetPath = Environment.getExternalStorageDirectory().absolutePath
            val stat = StatFs(targetPath)
            val available = stat.availableBytes
            val needed = if (requiredFileSizeBytes > 0L) {
                maxOf(MIN_FREE_BYTES, requiredFileSizeBytes + EXTRA_HEADROOM_BYTES)
            } else {
                MIN_FREE_BYTES
            }
            available >= needed
        } catch (_: Throwable) {
            // If StatFs unexpectedly fails, allow attempt and let IO handle errors cleanly
            true
        }
    }
}
