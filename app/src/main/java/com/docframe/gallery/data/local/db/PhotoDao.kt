package com.docframe.gallery.data.local.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoDao {

    @Query(
        """
        SELECT c.source, c.documentId, c.documentUri, c.displayName, c.mimeType,
               c.lastModified, c.sizeBytes, c.supportsThumbnail,
               e.mediaStoreUri AS exportedMediaUri, e.exportedAt AS exportedAt
        FROM cached_photos c
        LEFT JOIN exported_photos e
          ON c.documentId = e.documentId AND c.lastModified = e.lastModified
        ORDER BY c.lastModified DESC, c.displayName ASC
        """
    )
    fun observeAllPhotos(): Flow<List<PhotoWithExportStatus>>

    @Query(
        """
        SELECT c.source, c.documentId, c.documentUri, c.displayName, c.mimeType,
               c.lastModified, c.sizeBytes, c.supportsThumbnail,
               e.mediaStoreUri AS exportedMediaUri, e.exportedAt AS exportedAt
        FROM cached_photos c
        LEFT JOIN exported_photos e
          ON c.documentId = e.documentId AND c.lastModified = e.lastModified
        WHERE e.mediaStoreUri IS NULL AND c.source != 'DEMO'
        ORDER BY c.lastModified DESC
        """
    )
    suspend fun getAllUnsavedRealPhotos(): List<PhotoWithExportStatus>

    @Query(
        """
        SELECT c.source, c.documentId, c.documentUri, c.displayName, c.mimeType,
               c.lastModified, c.sizeBytes, c.supportsThumbnail,
               e.mediaStoreUri AS exportedMediaUri, e.exportedAt AS exportedAt
        FROM cached_photos c
        LEFT JOIN exported_photos e
          ON c.documentId = e.documentId AND c.lastModified = e.lastModified
        WHERE e.mediaStoreUri IS NULL
        ORDER BY c.lastModified DESC
        """
    )
    suspend fun getAllUnsavedPhotosIncludingDemo(): List<PhotoWithExportStatus>

    @Query("SELECT * FROM cached_photos WHERE source = :source")
    suspend fun getBySource(source: String): List<PhotoEntity>

    @Upsert
    suspend fun upsertAll(items: List<PhotoEntity>)

    @Query("DELETE FROM cached_photos WHERE source = :source AND documentId IN (:documentIds)")
    suspend fun deleteBySourceAndIds(source: String, documentIds: List<String>)

    @Query("DELETE FROM cached_photos WHERE source = :source")
    suspend fun deleteAllBySource(source: String)
}
