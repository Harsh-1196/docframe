package com.docframe.gallery.domain.util

/**
 * Lightweight photo metadata snapshot used by [SyncDiffCalculator] so diffing logic
 * stays pure Kotlin and fast to unit-test without Room or Android dependencies.
 */
data class PhotoSnapshot(
    val source: String,
    val documentId: String,
    val documentUri: String,
    val displayName: String,
    val mimeType: String,
    val lastModified: Long,
    val sizeBytes: Long,
    val supportsThumbnail: Boolean
)

data class SyncDiff(
    val toUpsert: List<PhotoSnapshot>,
    val toDeleteIds: List<String>
) {
    val hasChanges: Boolean
        get() = toUpsert.isNotEmpty() || toDeleteIds.isNotEmpty()
}

object SyncDiffCalculator {

    /**
     * Computes minimal database mutations to bring [existing] in sync with [scanned]
     * for a single folder source.
     */
    fun calculate(
        existing: List<PhotoSnapshot>,
        scanned: List<PhotoSnapshot>
    ): SyncDiff {
        val existingById = existing.associateByTo(HashMap(existing.size * 2)) { it.documentId }
        val scannedIds = HashSet<String>(scanned.size * 2)
        val toUpsert = ArrayList<PhotoSnapshot>()

        for (item in scanned) {
            if (!scannedIds.add(item.documentId)) continue
            val current = existingById[item.documentId]
            if (current == null || current != item) {
                toUpsert.add(item)
            }
        }

        val toDeleteIds = ArrayList<String>()
        for (old in existing) {
            if (old.documentId !in scannedIds) {
                toDeleteIds.add(old.documentId)
            }
        }

        return SyncDiff(toUpsert = toUpsert, toDeleteIds = toDeleteIds)
    }
}
