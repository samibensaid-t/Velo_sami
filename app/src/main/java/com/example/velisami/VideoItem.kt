package com.example.velisami

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VideoItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val bucketId: String,
    val bucketName: String
) {
    val uriString: String
        get() = uri.toString()

    fun formattedDuration(): String = formatDuration(durationMs)

    fun formattedSize(): String = formatFileSize(sizeBytes)

    fun formattedDateAdded(): String = formatTimestamp(dateAddedSec)

    fun formattedDateModified(): String = formatTimestamp(dateModifiedSec)
}

data class VideoFolder(
    val bucketId: String,
    val bucketName: String,
    val videoCount: Int,
    val watchedCount: Int,
    val coverUri: Uri,
    val latestDateAddedSec: Long,
    val latestDateModifiedSec: Long,
    val earliestDateAddedSec: Long = 0L,
    val earliestDateModifiedSec: Long = 0L,
    val isPinned: Boolean = false
)

fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

fun formatTimestamp(secondsSinceEpoch: Long): String {
    if (secondsSinceEpoch <= 0L) return "—"
    return runCatching {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        formatter.format(Date(secondsSinceEpoch * 1000L))
    }.getOrDefault("—")
}
