package com.docframe.gallery.domain.model

import androidx.compose.runtime.Immutable

@Immutable
data class ExportProgress(
    val completed: Int = 0,
    val total: Int = 0,
    val failed: Int = 0,
    val isRunning: Boolean = false
) {
    val fraction: Float
        get() = if (total <= 0) 0f else (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
}

data class BatchExportResult(
    val savedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val stoppedForLowStorage: Boolean
)
