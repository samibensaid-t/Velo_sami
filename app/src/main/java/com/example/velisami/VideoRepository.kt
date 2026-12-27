package com.example.velisami

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Strictly read-only MediaStore repository.
 * Uses MediaStore.Video.Media.EXTERNAL_CONTENT_URI query() only.
 */
class VideoRepository(private val context: Context) {

    private val appContext = context.applicationContext

    suspend fun loadAllVideos(
        sortOrder: SortOrder,
        excludedBucketIds: Set<String> = emptySet()
    ): List<VideoItem> =
        queryVideos(sortOrder = sortOrder, bucketIdFilter = null, excludedBucketIds = excludedBucketIds)

    suspend fun loadVideosInFolder(
        bucketId: String,
        sortOrder: SortOrder,
        likedSet: Set<String> = emptySet(),
        excludedBucketIds: Set<String> = emptySet()
    ): List<VideoItem> = when (bucketId) {
        ALL_VIDEOS_BUCKET_ID -> queryVideos(sortOrder = sortOrder, bucketIdFilter = null, excludedBucketIds = excludedBucketIds)
        LIKED_VIDEOS_BUCKET_ID -> queryVideos(sortOrder = sortOrder, bucketIdFilter = null, excludedBucketIds = excludedBucketIds).filter { likedSet.contains(it.uriString) }
        else -> if (excludedBucketIds.contains(bucketId)) emptyList() else queryVideos(sortOrder = sortOrder, bucketIdFilter = bucketId, excludedBucketIds = excludedBucketIds)
    }

    private suspend fun queryVideos(
        sortOrder: SortOrder,
        bucketIdFilter: String?,
        excludedBucketIds: Set<String> = emptySet()
    ): List<VideoItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<VideoItem>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.RELATIVE_PATH
        )

        val sqlSort = when (sortOrder) {
            SortOrder.DATE_ADDED_DESC -> "${MediaStore.Video.Media.DATE_ADDED} DESC"
            SortOrder.DATE_ADDED_ASC -> "${MediaStore.Video.Media.DATE_ADDED} ASC"
            SortOrder.DATE_MODIFIED_DESC -> "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            SortOrder.DATE_MODIFIED_ASC -> "${MediaStore.Video.Media.DATE_MODIFIED} ASC"
            SortOrder.NAME_ASC -> "${MediaStore.Video.Media.DISPLAY_NAME} COLLATE NOCASE ASC"
            SortOrder.DURATION_DESC -> "${MediaStore.Video.Media.DURATION} DESC"
            SortOrder.SIZE_DESC -> "${MediaStore.Video.Media.SIZE} DESC"
            SortOrder.SHUFFLE -> "${MediaStore.Video.Media.DATE_ADDED} DESC"
        }

        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val fallbackBucket = appContext.getString(R.string.unknown_folder)

        try {
            appContext.contentResolver.query(
                collection,
                projection,
                if (bucketIdFilter != null) "${MediaStore.Video.Media.BUCKET_ID} = ?" else null,
                if (bucketIdFilter != null) arrayOf(bucketIdFilter) else null,
                sqlSort
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val dateModifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val relPathCol = cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)

                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameCol) ?: continue
                    val rawBucketName = if (bucketNameCol >= 0) cursor.getString(bucketNameCol) else null
                    val relativePath = if (relPathCol >= 0) cursor.getString(relPathCol) ?: "" else ""

                    if (isHidden(name, rawBucketName, relativePath)) continue

                    val id = cursor.getLong(idCol)
                    val duration = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val size = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val dateAdded = cursor.getLong(dateAddedCol).coerceAtLeast(0L)
                    val dateModified = cursor.getLong(dateModifiedCol).coerceAtLeast(0L)
                    val bucketId = if (bucketIdCol >= 0) {
                        cursor.getString(bucketIdCol) ?: fallbackBucket
                    } else {
                        fallbackBucket
                    }
                    if (excludedBucketIds.contains(bucketId)) continue
                    val bucketName = rawBucketName?.takeIf { it.isNotBlank() } ?: fallbackBucket
                    val contentUri = ContentUris.withAppendedId(collection, id)

                    result.add(
                        VideoItem(
                            id = id,
                            uri = contentUri,
                            displayName = name,
                            durationMs = duration,
                            sizeBytes = size,
                            dateAddedSec = dateAdded,
                            dateModifiedSec = dateModified,
                            bucketId = bucketId,
                            bucketName = bucketName
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            return@withContext emptyList()
        } catch (_: IllegalArgumentException) {
            return@withContext emptyList()
        }

        sortVideos(result, sortOrder, bucketIdFilter)
    }

    suspend fun groupIntoFolders(
        videos: List<VideoItem>,
        watchedSet: Set<String>,
        sortOrder: SortOrder,
        likedSet: Set<String> = emptySet(),
        folderSortOrder: FolderSortOrder = FolderSortOrder.LATEST_VIDEO_DESC,
        excludedBucketIds: Set<String> = emptySet(),
        pinnedBucketIds: Set<String> = emptySet()
    ): List<VideoFolder> = withContext(Dispatchers.Default) {
        val visibleVideos = videos.filterNot { excludedBucketIds.contains(it.bucketId) }
        val grouped = visibleVideos.groupBy { it.bucketId }
        val folders = grouped.map { (bucketId, items) ->
            val first = items.first()
            VideoFolder(
                bucketId = bucketId,
                bucketName = first.bucketName,
                videoCount = items.size,
                watchedCount = items.count { watchedSet.contains(it.uriString) },
                coverUri = first.uri,
                latestDateAddedSec = items.maxOfOrNull { it.dateAddedSec } ?: 0L,
                latestDateModifiedSec = items.maxOfOrNull { it.dateModifiedSec } ?: 0L,
                earliestDateAddedSec = items.minOfOrNull { it.dateAddedSec } ?: 0L,
                earliestDateModifiedSec = items.minOfOrNull { it.dateModifiedSec } ?: 0L,
                isPinned = pinnedBucketIds.contains(bucketId) && !excludedBucketIds.contains(bucketId)
            )
        }
        val sortedFolders = when (folderSortOrder) {
            FolderSortOrder.NAME_ASC -> folders.sortedBy { it.bucketName.lowercase() }
            FolderSortOrder.NAME_DESC -> folders.sortedByDescending { it.bucketName.lowercase() }
            FolderSortOrder.LATEST_VIDEO_DESC -> folders.sortedByDescending { it.latestDateAddedSec }
            FolderSortOrder.LATEST_VIDEO_ASC -> folders.sortedBy { it.latestDateAddedSec }
            FolderSortOrder.OLDEST_VIDEO_ASC -> folders.sortedBy { it.earliestDateAddedSec }
            FolderSortOrder.OLDEST_VIDEO_DESC -> folders.sortedByDescending { it.earliestDateAddedSec }
            FolderSortOrder.VIDEO_COUNT_DESC -> folders.sortedByDescending { it.videoCount }
            FolderSortOrder.VIDEO_COUNT_ASC -> folders.sortedBy { it.videoCount }
        }
        if (visibleVideos.isEmpty()) {
            sortedFolders
        } else {
            val allFolder = VideoFolder(
                ALL_VIDEOS_BUCKET_ID,
                appContext.getString(R.string.all_videos_folder),
                visibleVideos.size,
                visibleVideos.count { watchedSet.contains(it.uriString) },
                visibleVideos.first().uri,
                visibleVideos.maxOfOrNull { it.dateAddedSec } ?: 0L,
                visibleVideos.maxOfOrNull { it.dateModifiedSec } ?: 0L
            )
            val likedItems = visibleVideos.filter { likedSet.contains(it.uriString) }
            val likedFolder = VideoFolder(
                LIKED_VIDEOS_BUCKET_ID,
                appContext.getString(R.string.liked_folder_name),
                likedItems.size,
                likedItems.count { watchedSet.contains(it.uriString) },
                likedItems.firstOrNull()?.uri ?: visibleVideos.first().uri,
                likedItems.maxOfOrNull { it.dateAddedSec } ?: 0L,
                likedItems.maxOfOrNull { it.dateModifiedSec } ?: 0L
            )
            val orderedFolders = sortedFolders.filter { it.isPinned } + sortedFolders.filterNot { it.isPinned }
            listOf(allFolder, likedFolder) + orderedFolders
        }
    }

    private fun sortVideos(
        videos: List<VideoItem>,
        sortOrder: SortOrder,
        bucketKey: String? = null
    ): List<VideoItem> {
        return when (sortOrder) {
            SortOrder.DATE_ADDED_DESC -> videos.sortedByDescending { it.dateAddedSec }
            SortOrder.DATE_ADDED_ASC -> videos.sortedBy { it.dateAddedSec }
            SortOrder.DATE_MODIFIED_DESC -> videos.sortedByDescending { it.dateModifiedSec }
            SortOrder.DATE_MODIFIED_ASC -> videos.sortedBy { it.dateModifiedSec }
            SortOrder.NAME_ASC -> videos.sortedBy { it.displayName.lowercase() }
            SortOrder.DURATION_DESC -> videos.sortedByDescending { it.durationMs }
            SortOrder.SIZE_DESC -> videos.sortedByDescending { it.sizeBytes }
            SortOrder.SHUFFLE -> {
                if (videos.size <= 1) return videos
                val key = bucketKey ?: ALL_VIDEOS_BUCKET_ID
                val seed = shuffleSeeds.getOrPut(key) { System.nanoTime() }
                val rng = Random(seed)
                val copy = videos.toMutableList()
                // Efficient O(N) Fisher-Yates shuffle (stable per session seed)
                for (i in copy.lastIndex downTo 1) {
                    val j = rng.nextInt(i + 1)
                    if (i != j) {
                        val tmp = copy[i]
                        copy[i] = copy[j]
                        copy[j] = tmp
                    }
                }
                copy
            }
        }
    }

    private fun isHidden(displayName: String, bucketName: String?, relativePath: String): Boolean {
        if (displayName.startsWith(".")) return true
        if (!bucketName.isNullOrBlank() && bucketName.startsWith(".")) return true
        if (relativePath.split('/').any { it.startsWith(".") }) return true
        return false
    }

    suspend fun loadThumbnail(uri: Uri, width: Int = 320, height: Int = 320): Bitmap? =
        withContext(Dispatchers.IO) {
            val key = "${uri}_${width}x${height}"
            thumbnailCache.get(key)?.let { return@withContext it }
            runCatching {
                val bmp = appContext.contentResolver.loadThumbnail(uri, Size(width, height), null)
                thumbnailCache.put(key, bmp)
                bmp
            }.getOrNull()
        }

    companion object {
        const val ALL_VIDEOS_BUCKET_ID = "__ALL_VIDEOS__"
        const val LIKED_VIDEOS_BUCKET_ID = "__LIKED_VIDEOS__"

        private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        private val cacheSizeKb = (maxMemoryKb / 8).coerceAtLeast(4 * 1024)

        private val thumbnailCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }

        private val shuffleSeeds = ConcurrentHashMap<String, Long>()

        fun resetShuffleSeeds() {
            shuffleSeeds.clear()
        }

        fun clearThumbnailCache() {
            thumbnailCache.evictAll()
        }
    }
}
