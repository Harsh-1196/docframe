package com.docframe.gallery.domain.util

import com.docframe.gallery.domain.model.DocumentPhoto
import com.docframe.gallery.domain.model.ExportKey
import com.docframe.gallery.domain.model.PhotoSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportDeduplicationTest {

    @Test
    fun shouldExport_skipsMatchingDocumentIdAndLastModified() {
        val exported = setOf("doc_1" to 1700000000000L, "doc_2" to 1700000005000L)
        assertFalse(ImageFilterUtil.shouldExport("doc_1", 1700000000000L, exported))
        assertTrue(ImageFilterUtil.shouldExport("doc_3", 1700000000000L, exported))
    }

    @Test
    fun shouldExport_allowsReExportWhenLastModifiedChanges() {
        val exported = setOf("doc_1" to 1700000000000L)
        assertTrue(ImageFilterUtil.shouldExport("doc_1", 1700000009999L, exported))
    }

    @Test
    fun documentPhoto_exportKeyMatchesIdAndTimestamp() {
        val photo = DocumentPhoto(
            documentId = "primary:doc/IMG_42.jpg",
            source = PhotoSource.BUSINESS,
            documentUri = "content://provider/IMG_42.jpg",
            displayName = "IMG_42.jpg",
            mimeType = "image/jpeg",
            lastModified = 1712345678000L,
            sizeBytes = 4_200_000L,
            supportsThumbnail = true,
            isSaved = false
        )
        assertEquals(
            ExportKey("primary:doc/IMG_42.jpg", 1712345678000L),
            photo.exportKey
        )
        assertEquals("BUSINESS::primary:doc/IMG_42.jpg", photo.stableKey)
    }
}
