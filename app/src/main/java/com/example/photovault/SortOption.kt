package com.example.photovault

enum class SortOption(val label: String) {
    NAME_AZ("Name A→Z"),
    NAME_ZA("Name Z→A"),
    DATE_NEWEST("Date Newest"),
    DATE_OLDEST("Date Oldest"),
    SIZE_LARGEST("Size Largest"),
    SIZE_SMALLEST("Size Smallest"),
    TYPE_PHOTOS("Photos First"),
    TYPE_VIDEOS("Videos First")
}

enum class FilterOption(val label: String, val icon: String) {
    ALL("All", ""),
    PHOTOS("Photos", "🖼"),
    VIDEOS("Videos", "🎬"),
    FAVORITES("Favorites", "★")
}

fun List<MediaItem>.applySortAndFilter(
    sort: SortOption,
    filter: FilterOption
): List<MediaItem> {
    val filtered = when (filter) {
        FilterOption.PHOTOS -> filter { !it.isVideo && !it.isHidden }
        FilterOption.VIDEOS -> filter { it.isVideo && !it.isHidden }
        FilterOption.FAVORITES -> filter { it.isFavorite && !it.isHidden }
        else -> filter { !it.isHidden }
    }
    return when (sort) {
        SortOption.NAME_AZ -> filtered.sortedBy { it.fileName.lowercase() }
        SortOption.NAME_ZA -> filtered.sortedByDescending { it.fileName.lowercase() }
        SortOption.DATE_NEWEST -> filtered.sortedByDescending { it.dateAdded }
        SortOption.DATE_OLDEST -> filtered.sortedBy { it.dateAdded }
        SortOption.SIZE_LARGEST -> filtered.sortedByDescending { it.fileSize }
        SortOption.SIZE_SMALLEST -> filtered.sortedBy { it.fileSize }
        SortOption.TYPE_PHOTOS -> filtered.sortedBy { it.isVideo }
        SortOption.TYPE_VIDEOS -> filtered.sortedByDescending { it.isVideo }
    }
}

fun List<MediaItem>.search(query: String): List<MediaItem> {
    if (query.isBlank()) return this
    val lowerQuery = query.lowercase()
    return filter { 
        it.fileName.lowercase().contains(lowerQuery) ||
        it.folderPath.lowercase().contains(lowerQuery) ||
        it.originalPath.lowercase().contains(lowerQuery)
    }
}