package com.example.photovault

data class MediaItem(
    val id: Long,
    val fileName: String,
    val encryptedPath: String,
    val isVideo: Boolean,
    val originalPath: String,
    val folderPath: String,
    val fileSize: Long,
    val dateAdded: Long,
    val mimeType: String,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val albumId: Long? = null,
    val width: Int = 0,
    val height: Int = 0,
    val duration: Long = 0
) {
    fun formattedSize(): String {
        return when {
            fileSize < 1024 -> "$fileSize B"
            fileSize < 1024 * 1024 -> "${(fileSize.toDouble() / 1024).toInt()} KB"
            else -> String.format("%.1f MB", fileSize / (1024.0 * 1024.0))
        }
    }

    fun formattedDate(): String {
        val sdf = java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault())
        return sdf.format(java.util.Date(dateAdded))
    }

    fun formattedDuration(): String {
        if (duration <= 0) return ""
        val minutes = duration / 60000
        val seconds = (duration % 60000) / 1000
        return String.format("%d:%02d", minutes, seconds)
    }

    fun resolution(): String {
        if (width > 0 && height > 0) return "${width}x${height}"
        return "Unknown"
    }
}