package com.docframe.gallery.domain.model

import androidx.compose.runtime.Immutable

enum class ConnectionStatus {
    NOT_CONNECTED,
    CONNECTED,
    PERMISSION_REVOKED
}

@Immutable
data class FolderConnection(
    val source: PhotoSource,
    val treeUri: String? = null,
    val status: ConnectionStatus = ConnectionStatus.NOT_CONNECTED
) {
    val isConnected: Boolean
        get() = status == ConnectionStatus.CONNECTED && !treeUri.isNullOrBlank()
}
