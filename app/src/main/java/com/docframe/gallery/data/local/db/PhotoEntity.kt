package com.docframe.gallery.data.local.db

import androidx.room.Entity
import androidx.room.Index
import com.docframe.gallery.domain.util.PhotoSnapshot

@Entity(
    tableName = "cached_photos",
    primaryKeys = ["source", "documentId"],
    indices = [Index(value = ["lastModified"])]
)
data class PhotoEntity(
    val source: String,
    val documentId: String,
    val documentUri: String,
    val displayName: String,
    val mimeType: String,
    val lastModified: Long,
    val sizeBytes: Long,
    val supportsThumbnail: Boolean
) {
    fun toSnapshot(): PhotoSnapshot = PhotoSnapshot(
        source = source,
        documentId = documentId,
        documentUri = documentUri,
        displayName = displayName,
        mimeType = mimeType,
        lastModified = lastModified,
        sizeBytes = sizeBytes,
        supportsThumbnail = supportsThumbnail
    )

    companion object {
        fun fromSnapshot(snapshot: PhotoSnapshot): PhotoEntity = PhotoEntity(
            source = snapshot.source,
            documentId = snapshot.documentId,
            documentUri = snapshot.documentUri,
            displayName = snapshot.displayName,
            mimeType = snapshot.mimeType,
            lastModified = snapshot.lastModified,
            sizeBytes = snapshot.sizeBytes,
            supportsThumbnail = snapshot.supportsThumbnail
        )
    }
}
