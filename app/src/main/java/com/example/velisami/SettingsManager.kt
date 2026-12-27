package com.example.velisami

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.media3.ui.AspectRatioFrameLayout

enum class FolderSortOrder {
    NAME_ASC,
    NAME_DESC,
    LATEST_VIDEO_DESC,
    LATEST_VIDEO_ASC,
    OLDEST_VIDEO_ASC,
    OLDEST_VIDEO_DESC,
    VIDEO_COUNT_DESC,
    VIDEO_COUNT_ASC
}

enum class SortOrder(val key: String) {
    DATE_ADDED_DESC("date_added_desc"),
    DATE_ADDED_ASC("date_added_asc"),
    DATE_MODIFIED_DESC("date_modified_desc"),
    DATE_MODIFIED_ASC("date_modified_asc"),
    NAME_ASC("name_asc"),
    DURATION_DESC("duration_desc"),
    SIZE_DESC("size_desc"),
    SHUFFLE("shuffle");

    companion object {
        fun fromKey(key: String?): SortOrder =
            entries.firstOrNull { it.key == key } ?: DATE_ADDED_DESC
    }
}

enum class DisplayMode(val key: String, val resizeMode: Int) {
    FIT("fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    COVER("cover", AspectRatioFrameLayout.RESIZE_MODE_ZOOM);

    companion object {
        fun fromKey(key: String?): DisplayMode =
            entries.firstOrNull { it.key == key } ?: FIT
    }
}

class SettingsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var sortOrder: SortOrder
        get() = runCatching {
            SortOrder.fromKey(prefs.getString(KEY_SORT_ORDER, SortOrder.DATE_ADDED_DESC.key))
        }.getOrDefault(SortOrder.DATE_ADDED_DESC)
        set(value) {
            runCatching {
                prefs.edit().putString(KEY_SORT_ORDER, value.key).apply()
            }
        }

    var displayMode: DisplayMode
        get() = runCatching {
            DisplayMode.fromKey(prefs.getString(KEY_DISPLAY_MODE, DisplayMode.FIT.key))
        }.getOrDefault(DisplayMode.FIT)
        set(value) {
            runCatching {
                prefs.edit().putString(KEY_DISPLAY_MODE, value.key).apply()
            }
        }

    var loopEnabled: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_LOOP_ENABLED, false)
        }.getOrDefault(false)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_LOOP_ENABLED, value).apply()
            }
        }

    var showOverlayInfo: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_SHOW_OVERLAY_INFO, true)
        }.getOrDefault(true)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_SHOW_OVERLAY_INFO, value).apply()
            }
        }

    var darkModeEnabled: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_DARK_MODE_ENABLED, true)
        }.getOrDefault(true)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_DARK_MODE_ENABLED, value).apply()
            }
        }

    fun applyTheme() {
        AppCompatDelegate.setDefaultNightMode(
            if (darkModeEnabled) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO
        )
    }

    var permissionDenialCount: Int
        get() = runCatching {
            prefs.getInt(KEY_PERMISSION_DENIAL_COUNT, 0).coerceAtLeast(0)
        }.getOrDefault(0)
        set(value) {
            runCatching {
                prefs.edit().putInt(KEY_PERMISSION_DENIAL_COUNT, value.coerceAtLeast(0)).apply()
            }
        }

    var showWatchedDotInPlayer: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_SHOW_WATCHED_DOT_PLAYER, true)
        }.getOrDefault(true)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_SHOW_WATCHED_DOT_PLAYER, value).apply()
            }
        }

    var shownWatchedHintInPlayer: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_SHOWN_WATCHED_HINT_PLAYER, false)
        }.getOrDefault(false)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_SHOWN_WATCHED_HINT_PLAYER, value).apply()
            }
        }

    var shownWatchedHintInFolder: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_SHOWN_WATCHED_HINT_FOLDER, false)
        }.getOrDefault(false)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_SHOWN_WATCHED_HINT_FOLDER, value).apply()
            }
        }

    var inactivityLimitMinutes: Int
        get() = runCatching {
            prefs.getInt(KEY_INACTIVITY_LIMIT_MINUTES, 0).coerceAtLeast(0)
        }.getOrDefault(0)
        set(value) {
            runCatching {
                prefs.edit().putInt(KEY_INACTIVITY_LIMIT_MINUTES, value.coerceAtLeast(0)).apply()
            }
        }

    var loopFolderForward: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_LOOP_FOLDER_FORWARD, false)
        }.getOrDefault(false)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_LOOP_FOLDER_FORWARD, value).apply()
            }
        }

    var loopFolderBackward: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_LOOP_FOLDER_BACKWARD, false)
        }.getOrDefault(false)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_LOOP_FOLDER_BACKWARD, value).apply()
            }
        }

    var folderSortOrder: FolderSortOrder
        get() = runCatching {
            val saved = prefs.getString(KEY_FOLDER_SORT_ORDER, FolderSortOrder.LATEST_VIDEO_DESC.name)
            FolderSortOrder.valueOf(saved ?: FolderSortOrder.LATEST_VIDEO_DESC.name)
        }.getOrDefault(FolderSortOrder.LATEST_VIDEO_DESC)
        set(value) {
            runCatching {
                prefs.edit().putString(KEY_FOLDER_SORT_ORDER, value.name).apply()
            }
        }

    var lastAppOpenMs: Long
        get() = runCatching {
            prefs.getLong(KEY_LAST_APP_OPEN_MS, 0L).coerceAtLeast(0L)
        }.getOrDefault(0L)
        set(value) {
            runCatching {
                prefs.edit().putLong(KEY_LAST_APP_OPEN_MS, value.coerceAtLeast(0L)).apply()
            }
        }

    var absenceNotifEnabled: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_ABSENCE_NOTIF_ENABLED, true)
        }.getOrDefault(true)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_ABSENCE_NOTIF_ENABLED, value).apply()
            }
        }

    var continueWatchingEnabled: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_CONTINUE_WATCHING_ENABLED, false)
        }.getOrDefault(false)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_CONTINUE_WATCHING_ENABLED, value).apply()
            }
        }

    fun getHiddenFolders(): Map<String, String> {
        val ids = runCatching {
            prefs.getStringSet(KEY_EXCLUDED_BUCKET_IDS, emptySet())?.toSet() ?: emptySet()
        }.getOrDefault(emptySet())
        val map = LinkedHashMap<String, String>()
        for (id in ids) {
            val savedName = prefs.getString(KEY_EXCLUDED_NAME_PREFIX + id, null)
            map[id] = savedName?.takeIf { it.isNotBlank() } ?: id
        }
        return map
    }

    var folderGridColumns: Int
        get() = runCatching {
            prefs.getInt(KEY_FOLDER_GRID_COLUMNS, 2).coerceIn(2, 10)
        }.getOrDefault(2)
        set(value) {
            runCatching {
                prefs.edit().putInt(KEY_FOLDER_GRID_COLUMNS, value.coerceIn(2, 10)).apply()
            }
        }

    fun getPinnedBucketIds(): Set<String> = runCatching {
        prefs.getStringSet(KEY_PINNED_BUCKET_IDS, emptySet())?.toSet() ?: emptySet()
    }.getOrDefault(emptySet())

    fun isFolderPinned(bucketId: String): Boolean = getPinnedBucketIds().contains(bucketId)

    fun isFolderHidden(bucketId: String): Boolean = getHiddenFolders().containsKey(bucketId)

    fun pinFolder(bucketId: String): Boolean {
        if (bucketId == VideoRepository.ALL_VIDEOS_BUCKET_ID ||
            bucketId == VideoRepository.LIKED_VIDEOS_BUCKET_ID ||
            isFolderHidden(bucketId)
        ) {
            return false
        }
        val ids = getPinnedBucketIds().toMutableSet()
        ids.add(bucketId)
        runCatching {
            prefs.edit().putStringSet(KEY_PINNED_BUCKET_IDS, ids).apply()
        }
        return true
    }

    fun unpinFolder(bucketId: String) {
        val ids = getPinnedBucketIds().toMutableSet()
        if (ids.remove(bucketId)) {
            runCatching {
                prefs.edit().putStringSet(KEY_PINNED_BUCKET_IDS, ids).apply()
            }
        }
    }

    fun hideFolder(bucketId: String, bucketName: String) {
        if (bucketId == VideoRepository.ALL_VIDEOS_BUCKET_ID ||
            bucketId == VideoRepository.LIKED_VIDEOS_BUCKET_ID ||
            isFolderPinned(bucketId)
        ) return
        val ids = getHiddenFolders().keys.toMutableSet()
        ids.add(bucketId)
        runCatching {
            prefs.edit()
                .putStringSet(KEY_EXCLUDED_BUCKET_IDS, ids)
                .putString(KEY_EXCLUDED_NAME_PREFIX + bucketId, bucketName)
                .apply()
        }
    }

    fun unhideFolder(bucketId: String) {
        val ids = getHiddenFolders().keys.toMutableSet()
        ids.remove(bucketId)
        runCatching {
            prefs.edit()
                .putStringSet(KEY_EXCLUDED_BUCKET_IDS, ids)
                .remove(KEY_EXCLUDED_NAME_PREFIX + bucketId)
                .apply()
        }
    }

    fun unhideAllFolders() {
        val ids = getHiddenFolders().keys
        val editor = prefs.edit().remove(KEY_EXCLUDED_BUCKET_IDS)
        for (id in ids) {
            editor.remove(KEY_EXCLUDED_NAME_PREFIX + id)
        }
        runCatching { editor.apply() }
    }

    private val positionPrefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_POSITIONS, Context.MODE_PRIVATE)
    }

    fun savePlaybackPosition(uriString: String, positionMs: Long, durationMs: Long) {
        if (uriString.isBlank()) return
        // Only track videos strictly longer than 5 minutes (300,000 ms)
        if (durationMs <= CONTINUE_WATCHING_MIN_DURATION_MS) return
        runCatching {
            if (positionMs < 3_000L || positionMs >= durationMs - 5_000L) {
                positionPrefs.edit().remove(uriString).apply()
            } else {
                positionPrefs.edit().putLong(uriString, positionMs).apply()
            }
        }
    }

    fun getPlaybackPosition(uriString: String): Long {
        if (uriString.isBlank() || !continueWatchingEnabled) return 0L
        return runCatching {
            positionPrefs.getLong(uriString, 0L).coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    var hasRequestedPermissionBefore: Boolean
        get() = runCatching {
            prefs.getBoolean(KEY_HAS_REQUESTED_PERMISSION, false)
        }.getOrDefault(false)
        set(value) {
            runCatching {
                prefs.edit().putBoolean(KEY_HAS_REQUESTED_PERMISSION, value).apply()
            }
        }

    companion object {
        private const val PREFS_NAME = "veli_sami_settings"
        private const val KEY_SORT_ORDER = "sort_order"
        private const val KEY_DISPLAY_MODE = "display_mode"
        private const val KEY_LOOP_ENABLED = "loop_enabled"
        private const val KEY_SHOW_OVERLAY_INFO = "show_overlay_info"
        private const val KEY_PERMISSION_DENIAL_COUNT = "permission_denial_count"
        private const val KEY_HAS_REQUESTED_PERMISSION = "has_requested_permission"
        private const val KEY_FOLDER_SORT_ORDER = "folder_sort_order"
        private const val KEY_LAST_APP_OPEN_MS = "last_app_open_ms"
        private const val KEY_ABSENCE_NOTIF_ENABLED = "absence_notif_enabled"
        private const val KEY_CONTINUE_WATCHING_ENABLED = "continue_watching_enabled"
        private const val KEY_EXCLUDED_BUCKET_IDS = "excluded_bucket_ids"
        private const val KEY_PINNED_BUCKET_IDS = "pinned_bucket_ids"
        private const val KEY_FOLDER_GRID_COLUMNS = "folder_grid_columns"
        private const val KEY_EXCLUDED_NAME_PREFIX = "excluded_bucket_name_"
        private const val PREFS_POSITIONS = "playback_positions"
        const val CONTINUE_WATCHING_MIN_DURATION_MS = 300_000L
        private const val KEY_INACTIVITY_LIMIT_MINUTES = "inactivity_limit_minutes"
        private const val KEY_LOOP_FOLDER_FORWARD = "loop_folder_forward"
        private const val KEY_LOOP_FOLDER_BACKWARD = "loop_folder_backward"
        private const val KEY_DARK_MODE_ENABLED = "dark_mode_enabled"
        private const val KEY_SHOW_WATCHED_DOT_PLAYER = "show_watched_dot_in_player"
        private const val KEY_SHOWN_WATCHED_HINT_PLAYER = "shown_watched_hint_in_player"
        private const val KEY_SHOWN_WATCHED_HINT_FOLDER = "shown_watched_hint_in_folder"
    }
}
