package com.docframe.gallery.data.image

import coil3.key.Keyer
import coil3.request.Options

/**
 * Custom Coil 3 model representing a grid thumbnail for a SAF or demo photo.
 * Ensures the thumbnail fetcher uses fast EXIF thumbnails or downsampled decoding
 * plus persistent disk caching instead of loading full 15MB document originals.
 */
data class SafPhotoThumbnail(
    val documentUri: String,
    val documentId: String,
    val lastModified: Long,
    val supportsThumbnail: Boolean,
    val mimeType: String
) {
    val cacheKey: String
        get() = cacheKeyFor(documentId, lastModified)

    companion object {
        fun cacheKeyFor(documentId: String, lastModified: Long): String =
            "thumb_${documentId}_$lastModified"
    }
}

class SafPhotoThumbnailKeyer : Keyer<SafPhotoThumbnail> {
    override fun key(data: SafPhotoThumbnail, options: Options): String = data.cacheKey
}
