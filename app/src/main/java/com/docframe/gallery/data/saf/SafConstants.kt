package com.docframe.gallery.data.saf

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import com.docframe.gallery.domain.model.PhotoSource

object SafConstants {
    const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    const val STANDARD_INITIAL_DOC_ID =
        "primary:Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"

    const val BUSINESS_INITIAL_DOC_ID =
        "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Documents"

    fun initialDocumentIdFor(source: PhotoSource): String? = when (source) {
        PhotoSource.STANDARD -> STANDARD_INITIAL_DOC_ID
        PhotoSource.BUSINESS -> BUSINESS_INITIAL_DOC_ID
        PhotoSource.DEMO -> null
    }

    fun buildInitialUri(source: PhotoSource): Uri? {
        val docId = initialDocumentIdFor(source) ?: return null
        return DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId)
    }

    fun createOpenDocumentTreeIntent(source: PhotoSource): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                buildInitialUri(source)?.let { initialUri ->
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                }
            }
        }
    }

    fun hasPersistedReadPermission(contentResolver: ContentResolver, treeUri: Uri): Boolean {
        return contentResolver.persistedUriPermissions.any { permission ->
            permission.uri == treeUri && permission.isReadPermission
        }
    }

    fun releasePersistedReadPermissionSafely(contentResolver: ContentResolver, treeUri: Uri) {
        runCatching {
            contentResolver.releasePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    fun recommendedPathHint(source: PhotoSource): String = when (source) {
        PhotoSource.STANDARD ->
            "Android > media > com.whatsapp > WhatsApp > Media > WhatsApp Documents"
        PhotoSource.BUSINESS ->
            "Android > media > com.whatsapp.w4b > WhatsApp Business > Media > WhatsApp Business Documents"
        PhotoSource.DEMO -> "Sample Photos"
    }
}
