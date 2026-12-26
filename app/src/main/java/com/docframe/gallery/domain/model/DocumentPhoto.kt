package com.docframe.gallery.domain.model

import androidx.compose.runtime.Immutable

@Immutable
data class DocumentPhoto(
    val documentId: String,
    val source: PhotoSource,
    val documentUri: String,
    val displayName: String,
    val mimeType: String,
    val lastModified: Long,
    val sizeBytes: Long,
    val supportsThumbnail: Boolean,
    val isSaved: Boolean,
    val exportedMediaUri: String? = null,
    val exportedAt: Long? = null
) {
    /** Stable key across LazyVerticalGrid and multi-select state. */
    val stableKey: String
        get() = "${source.name}::$documentId"

    /** Deduplication key matching (documentId, lastModified). */
    val exportKey: ExportKey
        get() = ExportKey(documentId = documentId, lastModified = lastModified)
}

@Immutable
data class ExportKey(
    val documentId: String,
    val lastModified: Long
)
