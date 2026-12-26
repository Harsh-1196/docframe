package com.docframe.gallery.data.saf

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import com.docframe.gallery.domain.model.PhotoSource
import com.docframe.gallery.domain.util.ImageFilterUtil
import com.docframe.gallery.domain.util.PhotoSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.coroutineContext

sealed interface ScanResult {
    data class Success(val photos: List<PhotoSnapshot>) : ScanResult
    data object PermissionRevoked : ScanResult
    data class Failure(val message: String, val cause: Throwable? = null) : ScanResult
}

/**
 * Ultra-fast SAF scanner using [DocumentsContract.buildChildDocumentsUriUsingTree]
 * and a single 6-column [ContentResolver.query] projection on [Dispatchers.IO].
 * Intentionally avoids `DocumentFile.fromTreeUri()` which causes O(N) IPC overhead.
 */
class SafDocumentScanner(private val contentResolver: ContentResolver) {

    private val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_FLAGS
    )

    suspend fun scanTree(source: PhotoSource, treeUri: Uri): ScanResult =
        withContext(Dispatchers.IO) {
            if (!SafConstants.hasPersistedReadPermission(contentResolver, treeUri)) {
                return@withContext ScanResult.PermissionRevoked
            }

            try {
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val collected = ArrayList<PhotoSnapshot>(256)
                val seenIds = HashSet<String>(256)
                val privateSubfolderIds = ArrayList<String>(1)

                queryDirectory(
                    source = source,
                    treeUri = treeUri,
                    parentDocumentId = rootDocId,
                    results = collected,
                    seenIds = seenIds,
                    discoveredPrivateDirs = privateSubfolderIds,
                    allowDiscoverPrivate = true
                )

                // Also scan the direct "Private" child folder if present (ignoring "Sent" and hidden dirs)
                for (privateDirId in privateSubfolderIds) {
                    coroutineContext.ensureActive()
                    queryDirectory(
                        source = source,
                        treeUri = treeUri,
                        parentDocumentId = privateDirId,
                        results = collected,
                        seenIds = seenIds,
                        discoveredPrivateDirs = null,
                        allowDiscoverPrivate = false
                    )
                }

                collected.sortWith(
                    compareByDescending<PhotoSnapshot> { it.lastModified }
                        .thenBy { it.displayName.lowercase(Locale.ROOT) }
                )

                ScanResult.Success(collected)
            } catch (_: SecurityException) {
                ScanResult.PermissionRevoked
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                ScanResult.Failure(t.message ?: "Unable to read folder contents.", t)
            }
        }

    private suspend fun queryDirectory(
        source: PhotoSource,
        treeUri: Uri,
        parentDocumentId: String,
        results: MutableList<PhotoSnapshot>,
        seenIds: MutableSet<String>,
        discoveredPrivateDirs: MutableList<String>?,
        allowDiscoverPrivate: Boolean
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri,
            parentDocumentId
        )

        val cursor = contentResolver.query(
            childrenUri,
            projection,
            null,
            null,
            null
        ) ?: return

        cursor.use { c ->
            val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val modIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val sizeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
            val flagsIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_FLAGS)

            while (c.moveToNext()) {
                coroutineContext.ensureActive()

                val docId = if (c.isNull(idIdx)) continue else c.getString(idIdx)
                val displayName = if (c.isNull(nameIdx)) "" else c.getString(nameIdx)
                val rawMime = if (c.isNull(mimeIdx)) "" else c.getString(mimeIdx)
                val lastModified = if (c.isNull(modIdx)) 0L else c.getLong(modIdx)
                val sizeBytes = if (c.isNull(sizeIdx)) -1L else c.getLong(sizeIdx)
                val flags = if (c.isNull(flagsIdx)) 0 else c.getInt(flagsIdx)

                if (rawMime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (allowDiscoverPrivate &&
                        discoveredPrivateDirs != null &&
                        displayName.equals("Private", ignoreCase = true)
                    ) {
                        discoveredPrivateDirs.add(docId)
                    }
                    continue
                }

                if (!ImageFilterUtil.isEligibleDocument(displayName, rawMime, sizeBytes)) {
                    continue
                }

                val resolvedMime = ImageFilterUtil.resolveImageMimeType(rawMime, displayName)
                    ?: continue

                if (!seenIds.add(docId)) continue

                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val supportsThumbnail =
                    (flags and DocumentsContract.Document.FLAG_SUPPORTS_THUMBNAIL) != 0

                results.add(
                    PhotoSnapshot(
                        source = source.name,
                        documentId = docId,
                        documentUri = docUri.toString(),
                        displayName = displayName,
                        mimeType = resolvedMime,
                        lastModified = lastModified,
                        sizeBytes = sizeBytes,
                        supportsThumbnail = supportsThumbnail
                    )
                )
            }
        }
    }
}
