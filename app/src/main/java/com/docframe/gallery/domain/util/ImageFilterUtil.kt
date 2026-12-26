package com.docframe.gallery.domain.util

import java.util.Locale

object ImageFilterUtil {

    private val SUPPORTED_MIME_TYPES = mapOf(
        "image/jpeg" to "image/jpeg",
        "image/jpg" to "image/jpeg",
        "image/pjpeg" to "image/jpeg",
        "image/png" to "image/png",
        "image/webp" to "image/webp",
        "image/heic" to "image/heic",
        "image/heif" to "image/heif"
    )

    private val EXTENSION_TO_MIME = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "jpe" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "heic" to "image/heic",
        "heif" to "image/heif"
    )

    private val MIME_TO_DEFAULT_EXT = mapOf(
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/webp" to "webp",
        "image/heic" to "heic",
        "image/heif" to "heif"
    )

    private const val INVALID_FILENAME_CHARS = "\\/:*?\"<>|\u0000"

    /**
     * Resolves a canonical image MIME type if the document is a supported photo
     * (JPEG, PNG, WebP, HEIC/HEIF). Falls back to file extension when SAF reports
     * `application/octet-stream` or a blank MIME type.
     */
    fun resolveImageMimeType(mimeType: String?, displayName: String?): String? {
        val name = displayName?.trim().orEmpty()
        if (isHiddenOrTrashed(name)) return null

        val normalizedMime = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()

        // Explicitly skip directories and known non-image types
        if (normalizedMime == "vnd.android.document/directory") return null
        if (normalizedMime.startsWith("video/") ||
            normalizedMime.startsWith("audio/") ||
            normalizedMime.startsWith("text/") ||
            normalizedMime == "application/pdf"
        ) {
            return null
        }

        SUPPORTED_MIME_TYPES[normalizedMime]?.let { return it }

        // Fall back to extension only for generic/missing MIME types
        if (normalizedMime.isEmpty() ||
            normalizedMime == "application/octet-stream" ||
            normalizedMime == "image/*" ||
            normalizedMime == "image/x-unknown"
        ) {
            val ext = name.substringAfterLast('.', missingDelimiterValue = "")
                .lowercase(Locale.ROOT)
            return EXTENSION_TO_MIME[ext]
        }

        return null
    }

    /**
     * Returns true when a SAF document row represents a readable, non-empty supported image.
     * Note: `-1L` indicates unknown size from some providers and is allowed.
     */
    fun isEligibleDocument(displayName: String?, mimeType: String?, sizeBytes: Long): Boolean {
        if (sizeBytes == 0L) return false
        if (isHiddenOrTrashed(displayName)) return false
        return resolveImageMimeType(mimeType, displayName) != null
    }

    fun isHiddenOrTrashed(displayName: String?): Boolean {
        val name = displayName?.trim().orEmpty()
        if (name.isEmpty()) return true
        if (name.startsWith(".")) return true
        if (name.lowercase(Locale.ROOT).startsWith(".trashed-")) return true
        return false
    }

    /**
     * Sanitizes a document display name for safe MediaStore export and guarantees
     * a file extension matching the resolved MIME type.
     */
    fun sanitizeExportFilename(displayName: String, mimeType: String): String {
        val defaultExt = MIME_TO_DEFAULT_EXT[mimeType.lowercase(Locale.ROOT)] ?: "jpg"
        val cleaned = buildString(displayName.length) {
            for (ch in displayName.trim()) {
                if (ch in INVALID_FILENAME_CHARS || ch.code < 32) {
                    append('_')
                } else {
                    append(ch)
                }
            }
        }.trim(' ', '.').replace(Regex("_+"), "_")

        val baseCandidate = if (cleaned.isBlank()) "doc_photo" else cleaned
        val lastDot = baseCandidate.lastIndexOf('.')
        val rawStem: String
        val existingExt: String
        if (lastDot > 0 && lastDot < baseCandidate.length - 1) {
            rawStem = baseCandidate.substring(0, lastDot).trim(' ', '.')
            existingExt = baseCandidate.substring(lastDot + 1).lowercase(Locale.ROOT)
        } else {
            rawStem = baseCandidate
            existingExt = ""
        }

        val finalExt = if (EXTENSION_TO_MIME[existingExt] == mimeType.lowercase(Locale.ROOT)) {
            existingExt
        } else {
            defaultExt
        }

        val safeStem = rawStem.ifBlank { "doc_photo" }.take(100)
        return "$safeStem.$finalExt"
    }

    fun shouldExport(
        documentId: String,
        lastModified: Long,
        exportedKeys: Set<Pair<String, Long>>
    ): Boolean = (documentId to lastModified) !in exportedKeys
}
