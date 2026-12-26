package com.docframe.gallery.data.local.db

import androidx.room.Entity

@Entity(
    tableName = "exported_photos",
    primaryKeys = ["documentId", "lastModified"]
)
data class ExportedPhotoEntity(
    val documentId: String,
    val lastModified: Long,
    val mediaStoreUri: String,
    val exportedAt: Long,
    val source: String
)
