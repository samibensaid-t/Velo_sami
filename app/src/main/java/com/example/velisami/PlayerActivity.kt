package com.example.velisami

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlayerActivity : AppCompatActivity() {

    private lateinit var repository: VideoRepository
    private lateinit var settingsManager: SettingsManager
    private lateinit var watchedManager: WatchedManager
    private lateinit var videoAdapter: VideoAdapter
    private lateinit var rvPlayer: RecyclerView
    private lateinit var layoutManager: LinearLayoutManager
    private lateinit var snapHelper: PagerSnapHelper
    private lateinit var tvEmptyPlayer: TextView
    private lateinit var btnBack: ImageButton
    private lateinit var btnSettings: ImageButton
    private lateinit var btnLike: ImageButton
    private lateinit var btnShare: ImageButton
    private lateinit var btnInfo: ImageButton
    private lateinit var btnRotate: ImageButton
    private var isLandscape = false
    private var floatingButtonsVisible = true

    private var bucketId: String = ""
    private var requestedStartIndex: Int = -1
    private val inactivityHandler = Handler(Looper.getMainLooper())
    private var inactivityDialog: AlertDialog? = null
    private var touchDownY = 0f
    private var touchStartPos = -1
    private val overscrollThresholdPx: Float by lazy { 80f * resources.displayMetrics.density }

    private val inactivityRunnable = Runnable {
        val mins = settingsManager.inactivityLimitMinutes
        if (mins <= 0 || isFinishing || isDestroyed) return@Runnable
        videoAdapter.pauseAll(rvPlayer)
        inactivityDialog?.dismiss()
        inactivityDialog = AlertDialog.Builder(this)
            .setTitle(R.string.inactivity_paused_title)
            .setMessage(getString(R.string.inactivity_paused_message, mins))
            .setPositiveButton(R.string.continue_watching) { _, _ ->
                videoAdapter.resumeActive(rvPlayer)
                resetInactivityTimer()
            }
            .setNegativeButton(R.string.close, null)
            .setCancelable(true)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        settingsManager = SettingsManager(this)
        settingsManager.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)

        hideSystemBars()

        bucketId = intent.getStringExtra(EXTRA_BUCKET_ID).orEmpty()
        requestedStartIndex = intent.getIntExtra(EXTRA_START_INDEX, -1)

        repository = VideoRepository(this)
        watchedManager = WatchedManager(this)

        rvPlayer = findViewById(R.id.rvPlayer)
        tvEmptyPlayer = findViewById(R.id.tvEmptyPlayer)

        layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        rvPlayer.layoutManager = layoutManager

        snapHelper = PagerSnapHelper()
        snapHelper.attachToRecyclerView(rvPlayer)

        videoAdapter = VideoAdapter(
            settingsManager = settingsManager,
            watchedManager = watchedManager,
            onVideoEnded = { currentPos ->
                val nextPos = currentPos + 1
                if (nextPos < videoAdapter.itemCount) {
                    rvPlayer.smoothScrollToPosition(nextPos)
                } else if (settingsManager.loopFolderForward && videoAdapter.itemCount > 1) {
                    rvPlayer.scrollToPosition(0)
                    rvPlayer.post { videoAdapter.setSnappedPosition(rvPlayer, 0) }
                }
            },
            onControlsVisibilityChanged = { visible ->
                setFloatingButtonsVisible(visible)
            },
            onActiveVideoChanged = { item ->
                updateLikeButton(item)
            }
        )
        rvPlayer.adapter = videoAdapter

        rvPlayer.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    updateSnappedVideo()
                }
            }
        })

        btnBack = findViewById(R.id.btnBack)
        btnSettings = findViewById(R.id.btnSettings)
        btnLike = findViewById(R.id.btnLike)
        btnShare = findViewById(R.id.btnShare)
        btnInfo = findViewById(R.id.btnInfo)
        btnRotate = findViewById(R.id.btnRotate)

        btnBack.setOnClickListener { finish() }

        btnLike.setOnClickListener {
            val item = videoAdapter.getItemAt(videoAdapter.currentSnappedPosition) ?: return@setOnClickListener
            watchedManager.toggleLiked(item.uriString)
            updateLikeButton(item)
        }

        btnShare.setOnClickListener {
            val item = videoAdapter.getItemAt(videoAdapter.currentSnappedPosition) ?: return@setOnClickListener
            shareVideo(item)
        }

        btnInfo.setOnClickListener {
            val item = videoAdapter.getItemAt(videoAdapter.currentSnappedPosition) ?: return@setOnClickListener
            showVideoInfoDialog(item)
        }

        btnRotate.setOnClickListener {
            isLandscape = !isLandscape
            requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }

        btnSettings.setOnClickListener {
            SettingsDialogHelper.show(this, settingsManager, onWatchedReset = { videoAdapter.applySettingsToVisible(rvPlayer) }) { sortChanged, displayChanged, loopChanged, overlayChanged ->
                if (sortChanged) {
                    val currentUri = videoAdapter.getItemAt(videoAdapter.currentSnappedPosition)?.uriString
                    loadVideos(preserveUri = currentUri)
                } else if (displayChanged || loopChanged || overlayChanged) {
                    videoAdapter.applySettingsToVisible(rvPlayer)
                }
                resetInactivityTimer()
            }
        }

        loadVideos(preserveUri = null)
    }

    override fun onPause() {
        super.onPause()
        inactivityHandler.removeCallbacks(inactivityRunnable)
        videoAdapter.pauseAll(rvPlayer)
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        if (videoAdapter.itemCount > 0) {
            videoAdapter.resumeActive(rvPlayer)
        }
        resetInactivityTimer()
    }

    override fun onDestroy() {
        inactivityHandler.removeCallbacks(inactivityRunnable)
        inactivityDialog?.dismiss()
        videoAdapter.releaseAll(rvPlayer)
        super.onDestroy()
    }

    private fun loadVideos(preserveUri: String?) {
        val sortOrder = settingsManager.sortOrder
        lifecycleScope.launch {
            val excludedIds = settingsManager.getHiddenFolders().keys
            val videos = if (bucketId.isNotBlank() && bucketId != VideoRepository.ALL_VIDEOS_BUCKET_ID) {
                repository.loadVideosInFolder(bucketId, sortOrder, watchedManager.getLikedSet(), excludedIds)
            } else {
                repository.loadAllVideos(sortOrder, excludedIds)
            }

            if (videos.isEmpty()) {
                rvPlayer.visibility = View.GONE
                tvEmptyPlayer.visibility = View.VISIBLE
                return@launch
            }

            tvEmptyPlayer.visibility = View.GONE
            rvPlayer.visibility = View.VISIBLE

            val startPos = when {
                preserveUri != null -> videos.indexOfFirst { it.uriString == preserveUri }.takeIf { it >= 0 } ?: 0
                requestedStartIndex in videos.indices -> requestedStartIndex
                else -> watchedManager.firstUnwatchedIndex(videos)
            }
            requestedStartIndex = -1

            videoAdapter.submitList(videos, startPos)
            rvPlayer.post {
                layoutManager.scrollToPositionWithOffset(startPos, 0)
                videoAdapter.setSnappedPosition(rvPlayer, startPos)
                updateLikeButton(videos[startPos])
            }
        }
    }

    private fun updateSnappedVideo() {
        val snapView = snapHelper.findSnapView(layoutManager) ?: return
        val position = layoutManager.getPosition(snapView)
        if (position != RecyclerView.NO_POSITION) {
            videoAdapter.setSnappedPosition(rvPlayer, position)
        }
    }

    private fun setFloatingButtonsVisible(visible: Boolean) {
        if (!::btnBack.isInitialized || !::btnSettings.isInitialized) return
        floatingButtonsVisible = visible
        listOf(btnBack, btnSettings, btnLike, btnShare, btnInfo, btnRotate).forEach { btn ->
            btn.animate().cancel()
            if (visible) {
                btn.visibility = View.VISIBLE
                btn.animate().alpha(1f).setDuration(200L).start()
            } else {
                btn.animate().alpha(0f).setDuration(200L).withEndAction {
                    if (!floatingButtonsVisible) {
                        btn.visibility = View.GONE
                    }
                }.start()
            }
        }
    }

    private fun updateLikeButton(item: VideoItem) {
        if (!::btnLike.isInitialized) return
        val liked = watchedManager.isLiked(item.uriString)
        btnLike.setImageResource(if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline)
        btnLike.imageTintList = ColorStateList.valueOf(
            if (liked) Color.parseColor("#FF5C8A") else Color.WHITE
        )
    }

    private fun shareVideo(item: VideoItem) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_desc)))
    }

    private fun showVideoInfoDialog(item: VideoItem) {
        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                val details = StringBuilder().apply {
                    appendLine("${getString(R.string.info_name)} ${item.displayName}")
                    appendLine("${getString(R.string.info_folder)} ${item.bucketName}")
                    appendLine("${getString(R.string.info_duration)} ${item.formattedDuration()}")
                    appendLine("${getString(R.string.info_size)} ${item.formattedSize()} (${item.sizeBytes} bytes)")
                    appendLine("${getString(R.string.info_date_added)} ${item.formattedDateAdded()}")
                    appendLine("${getString(R.string.info_date_modified)} ${item.formattedDateModified()}")
                }
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(this@PlayerActivity, item.uri)
                    val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                    val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    if (!width.isNullOrBlank() && !height.isNullOrBlank()) {
                        details.appendLine("${getString(R.string.info_resolution)} ${width}×${height}")
                    }
                    if (!mime.isNullOrBlank()) {
                        details.appendLine("${getString(R.string.info_mime)} $mime")
                    }
                    if (bitrate != null && bitrate > 0L) {
                        details.appendLine("${getString(R.string.info_bitrate)} ${bitrate / 1000L} kbps")
                    }
                    if (!rotation.isNullOrBlank()) {
                        details.appendLine("${getString(R.string.info_rotation)} ${rotation}°")
                    }
                } catch (_: Exception) {
                } finally {
                    runCatching { retriever.release() }
                }
                details.appendLine("URI: ${item.uriString}")
                details.toString().trim()
            }

            if (!isFinishing && !isDestroyed) {
                AlertDialog.Builder(this@PlayerActivity)
                    .setTitle(R.string.video_info_title)
                    .setMessage(message)
                    .setPositiveButton(R.string.close, null)
                    .show()
            }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev != null) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    resetInactivityTimer()
                    touchDownY = ev.y
                    touchStartPos = videoAdapter.currentSnappedPosition
                }
                MotionEvent.ACTION_UP -> {
                    val deltaY = ev.y - touchDownY
                    val durationMs = ev.eventTime - ev.downTime
                    val count = videoAdapter.itemCount
                    if (count > 1 && durationMs < 500L && ::rvPlayer.isInitialized) {
                        if (touchStartPos == count - 1 && deltaY < -overscrollThresholdPx && settingsManager.loopFolderForward) {
                            rvPlayer.scrollToPosition(0)
                            rvPlayer.post { videoAdapter.setSnappedPosition(rvPlayer, 0) }
                        } else if (touchStartPos == 0 && deltaY > overscrollThresholdPx && settingsManager.loopFolderBackward) {
                            val last = count - 1
                            rvPlayer.scrollToPosition(last)
                            rvPlayer.post { videoAdapter.setSnappedPosition(rvPlayer, last) }
                        }
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun resetInactivityTimer() {
        inactivityHandler.removeCallbacks(inactivityRunnable)
        val mins = settingsManager.inactivityLimitMinutes
        if (mins > 0) {
            inactivityHandler.postDelayed(inactivityRunnable, mins * 60_000L)
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    companion object {
        const val EXTRA_BUCKET_ID = "extra_bucket_id"
        const val EXTRA_START_INDEX = "extra_start_index"
    }
}
