package com.docframe.gallery.data.local.db

import com.docframe.gallery.domain.model.DocumentPhoto
import com.docframe.gallery.domain.model.PhotoSource

data class PhotoWithExportStatus(
    val source: String,
    val documentId: String,
    val documentUri: String,
    val displayName: String,
    val mimeType: String,
    val lastModified: Long,
    val sizeBytes: Long,
    val supportsThumbnail: Boolean,
    val exportedMediaUri: String?,
    val exportedAt: Long?
) {
    fun toDomain(): DocumentPhoto = DocumentPhoto(
        documentId = documentId,
        source = PhotoSource.fromName(source) ?: PhotoSource.STANDARD,
        documentUri = documentUri,
        displayName = displayName,
        mimeType = mimeType,
        lastModified = lastModified,
        sizeBytes = sizeBytes,
        supportsThumbnail = supportsThumbnail,
        isSaved = exportedMediaUri != null,
        exportedMediaUri = exportedMediaUri,
        exportedAt = exportedAt
    )
}
