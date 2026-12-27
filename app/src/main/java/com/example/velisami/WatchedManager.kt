package com.example.velisami

import android.content.Context
import android.content.SharedPreferences

/**
 * Tracks watched and liked videos strictly inside app-private SharedPreferences.
 * Never writes anything to user folders or MediaStore.
 */
class WatchedManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val likedPrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(LIKED_PREFS_NAME, Context.MODE_PRIVATE)

    fun isWatched(uriString: String): Boolean = runCatching {
        prefs.getStringSet(KEY_WATCHED_URIS, emptySet())?.contains(uriString) == true
    }.getOrDefault(false)

    fun getWatchedSet(): Set<String> = runCatching {
        HashSet(prefs.getStringSet(KEY_WATCHED_URIS, emptySet()) ?: emptySet())
    }.getOrDefault(emptySet())

    fun markWatched(uriString: String) {
        runCatching {
            val current = HashSet(prefs.getStringSet(KEY_WATCHED_URIS, emptySet()) ?: emptySet())
            if (current.add(uriString)) {
                prefs.edit().putStringSet(KEY_WATCHED_URIS, current).apply()
            }
        }
    }

    fun clearWatched() {
        runCatching {
            prefs.edit().remove(KEY_WATCHED_URIS).apply()
        }
    }

    fun isLiked(uriString: String): Boolean = runCatching {
        likedPrefs.getStringSet(KEY_LIKED_URIS, emptySet())?.contains(uriString) == true
    }.getOrDefault(false)

    fun getLikedSet(): Set<String> = runCatching {
        HashSet(likedPrefs.getStringSet(KEY_LIKED_URIS, emptySet()) ?: emptySet())
    }.getOrDefault(emptySet())

    fun toggleLiked(uriString: String): Boolean = runCatching {
        val current = HashSet(likedPrefs.getStringSet(KEY_LIKED_URIS, emptySet()) ?: emptySet())
        val nowLiked = if (current.contains(uriString)) {
            current.remove(uriString)
            false
        } else {
            current.add(uriString)
            true
        }
        likedPrefs.edit().putStringSet(KEY_LIKED_URIS, current).apply()
        nowLiked
    }.getOrDefault(false)

    fun firstUnwatchedIndex(videos: List<VideoItem>): Int {
        if (videos.isEmpty()) return 0
        val watched = getWatchedSet()
        val index = videos.indexOfFirst { !watched.contains(it.uriString) }
        return if (index >= 0) index else 0
    }

    companion object {
        private const val PREFS_NAME = "watched_prefs"
        private const val KEY_WATCHED_URIS = "watched_uris"
        private const val LIKED_PREFS_NAME = "liked_prefs"
        private const val KEY_LIKED_URIS = "liked_uris"
    }
}
