package com.example.velisami

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore

/**
 * Lifecycle-safe ContentObserver that watches MediaStore.Video changes
 * with a 400ms debounce to avoid redundant refreshes during batch file operations.
 */
class VideoChangeObserver(
    context: Context,
    private val onMediaChanged: () -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isRegistered = false

    private val notifyRunnable = Runnable {
        onMediaChanged()
    }

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            onChange(selfChange, null)
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            mainHandler.removeCallbacks(notifyRunnable)
            mainHandler.postDelayed(notifyRunnable, DEBOUNCE_MS)
        }
    }

    fun register() {
        if (isRegistered) return
        runCatching {
            appContext.contentResolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
            isRegistered = true
        }
    }

    fun unregister() {
        mainHandler.removeCallbacks(notifyRunnable)
        if (!isRegistered) return
        runCatching {
            appContext.contentResolver.unregisterContentObserver(observer)
        }
        isRegistered = false
    }

    companion object {
        private const val DEBOUNCE_MS = 400L
    }
}
