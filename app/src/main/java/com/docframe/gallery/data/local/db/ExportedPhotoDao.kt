package com.docframe.gallery.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ExportedPhotoDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entry: ExportedPhotoEntity)

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM exported_photos
            WHERE documentId = :documentId AND lastModified = :lastModified
        )
        """
    )
    suspend fun isExported(documentId: String, lastModified: Long): Boolean

    @Query("DELETE FROM exported_photos WHERE source = :source")
    suspend fun deleteBySource(source: String)
}
