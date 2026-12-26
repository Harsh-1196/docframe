package com.docframe.gallery.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncDiffCalculatorTest {

    private fun snapshot(
        id: String,
        lastModified: Long = 1000L,
        size: Long = 2048L,
        name: String = "$id.jpg"
    ) = PhotoSnapshot(
        source = "STANDARD",
        documentId = id,
        documentUri = "content://provider/$id",
        displayName = name,
        mimeType = "image/jpeg",
        lastModified = lastModified,
        sizeBytes = size,
        supportsThumbnail = true
    )

    @Test
    fun calculate_noChangesReturnsEmptyDiff() {
        val items = listOf(snapshot("a"), snapshot("b"), snapshot("c"))
        val diff = SyncDiffCalculator.calculate(existing = items, scanned = items)
        assertFalse(diff.hasChanges)
        assertTrue(diff.toUpsert.isEmpty())
        assertTrue(diff.toDeleteIds.isEmpty())
    }

    @Test
    fun calculate_detectsInsertsUpdatesAndDeletions() {
        val existing = listOf(
            snapshot("keep", lastModified = 100L),
            snapshot("update", lastModified = 100L, size = 500L),
            snapshot("remove", lastModified = 100L)
        )
        val scanned = listOf(
            snapshot("keep", lastModified = 100L),
            snapshot("update", lastModified = 200L, size = 800L),
            snapshot("insert", lastModified = 300L)
        )

        val diff = SyncDiffCalculator.calculate(existing, scanned)
        assertTrue(diff.hasChanges)
        assertEquals(listOf("update", "insert"), diff.toUpsert.map { it.documentId })
        assertEquals(listOf("remove"), diff.toDeleteIds)
    }

    @Test
    fun calculate_handlesLargeFolderOver1200ItemsCleanly() {
        val existing = (1..1200).map { snapshot("doc_$it", lastModified = it.toLong()) }
        val scanned = (101..1300).map { snapshot("doc_$it", lastModified = it.toLong()) }

        val diff = SyncDiffCalculator.calculate(existing, scanned)
        assertEquals(100, diff.toUpsert.size)
        assertEquals(100, diff.toDeleteIds.size)
        assertEquals("doc_1201", diff.toUpsert.first().documentId)
        assertEquals("doc_1", diff.toDeleteIds.first())
    }
}
