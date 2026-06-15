package com.example.photovault

object ViewerData {
    var items: List<MediaItem> = emptyList()
    var currentId: Long = 0

    fun getCurrentPosition(): Int {
        return items.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    }

    fun getItem(position: Int): MediaItem? {
        return items.getOrNull(position)
    }
}