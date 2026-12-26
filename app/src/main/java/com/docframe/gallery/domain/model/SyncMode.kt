package com.docframe.gallery.domain.model

enum class SyncMode(
    val title: String,
    val description: String
) {
    AUTO_SAVE(
        title = "Auto-Save in Background",
        description = "Quietly saves new document photos straight to your Gallery with zero effort."
    ),
    QUICK_SAVE_NOTIFICATION(
        title = "Quick Save Notification",
        description = "Shows a silent alert with a one-tap Save All button—no need to open the app."
    ),
    MANUAL(
        title = "Manual Only",
        description = "Background checks stay paused. Browse and save photos whenever you open DocFrame."
    );

    companion object {
        fun fromName(value: String?): SyncMode =
            entries.firstOrNull { it.name == value } ?: MANUAL
    }
}
