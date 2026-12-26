package com.docframe.gallery.domain.model

enum class PhotoSource(val label: String) {
    STANDARD("WhatsApp"),
    BUSINESS("WhatsApp Business"),
    DEMO("Sample");

    val isRealFolder: Boolean
        get() = this == STANDARD || this == BUSINESS

    companion object {
        fun fromName(value: String?): PhotoSource? =
            entries.firstOrNull { it.name == value }
    }
}
