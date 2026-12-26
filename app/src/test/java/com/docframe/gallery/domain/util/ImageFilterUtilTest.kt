package com.docframe.gallery.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageFilterUtilTest {

    @Test
    fun resolveImageMimeType_acceptsSupportedImageMimes() {
        assertEquals("image/jpeg", ImageFilterUtil.resolveImageMimeType("image/jpeg", "IMG_1.jpg"))
        assertEquals("image/jpeg", ImageFilterUtil.resolveImageMimeType("image/jpg", "IMG_2.JPG"))
        assertEquals("image/png", ImageFilterUtil.resolveImageMimeType("image/png", "scan.png"))
        assertEquals("image/webp", ImageFilterUtil.resolveImageMimeType("image/webp", "pic.webp"))
        assertEquals("image/heic", ImageFilterUtil.resolveImageMimeType("image/heic", "shot.heic"))
        assertEquals("image/heif", ImageFilterUtil.resolveImageMimeType("image/heif", "shot.heif"))
    }

    @Test
    fun resolveImageMimeType_fallsBackToExtensionForOctetStream() {
        assertEquals(
            "image/jpeg",
            ImageFilterUtil.resolveImageMimeType("application/octet-stream", "DOC_001.JPG")
        )
        assertEquals(
            "image/heic",
            ImageFilterUtil.resolveImageMimeType("", "IMG_9021.heic")
        )
        assertNull(
            ImageFilterUtil.resolveImageMimeType("application/octet-stream", "invoice.pdf")
        )
    }

    @Test
    fun isEligibleDocument_rejectsHiddenTrashedZeroByteAndNonImages() {
        assertFalse(ImageFilterUtil.isEligibleDocument(".nomedia", "image/jpeg", 5000L))
        assertFalse(ImageFilterUtil.isEligibleDocument(".trashed-123-photo.jpg", "image/jpeg", 5000L))
        assertFalse(ImageFilterUtil.isEligibleDocument("empty.jpg", "image/jpeg", 0L))
        assertFalse(ImageFilterUtil.isEligibleDocument("report.pdf", "application/pdf", 25000L))
        assertFalse(ImageFilterUtil.isEligibleDocument("clip.mp4", "video/mp4", 90000L))
        assertFalse(
            ImageFilterUtil.isEligibleDocument(
                "Private",
                "vnd.android.document/directory",
                -1L
            )
        )
        // Unknown provider size (-1L) is allowed for valid images
        assertTrue(ImageFilterUtil.isEligibleDocument("IMG_OK.jpg", "image/jpeg", -1L))
        assertTrue(ImageFilterUtil.isEligibleDocument("IMG_OK.png", "image/png", 123456L))
    }

    @Test
    fun sanitizeExportFilename_cleansInvalidCharsAndFixesExtension() {
        assertEquals(
            "Trip_Photo_2026.jpg",
            ImageFilterUtil.sanitizeExportFilename("Trip:Photo/2026", "image/jpeg")
        )
        assertEquals(
            "Receipt_Scan.png",
            ImageFilterUtil.sanitizeExportFilename("Receipt_Scan.jpg", "image/png")
        )
        assertEquals(
            "doc_photo.webp",
            ImageFilterUtil.sanitizeExportFilename("   ", "image/webp")
        )
    }
}
