package com.docframe.gallery.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.docframe.gallery.domain.model.DocumentPhoto
import java.io.File

object SharePhotoHelper {
    fun sharePhoto(context: Context, photo: DocumentPhoto) {
        val parsed = Uri.parse(photo.documentUri)
        val shareUri: Uri = if (parsed.scheme.equals("file", ignoreCase = true)) {
            val filePath = parsed.path ?: return
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                File(filePath)
            )
        } else {
            parsed
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = photo.mimeType
            putExtra(Intent.EXTRA_STREAM, shareUri)
            clipData = ClipData.newRawUri(photo.displayName, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(shareIntent, "Share photo")
        runCatching { context.startActivity(chooser) }
    }
}
