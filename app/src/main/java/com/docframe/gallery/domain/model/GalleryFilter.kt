package com.docframe.gallery.domain.model

enum class SaveStatusFilter(val label: String) {
    ALL("All"),
    UNSAVED("Unsaved"),
    SAVED("Saved")
}

enum class SourceFilter(val label: String) {
    ALL("All"),
    STANDARD("Standard"),
    BUSINESS("Business")
}
