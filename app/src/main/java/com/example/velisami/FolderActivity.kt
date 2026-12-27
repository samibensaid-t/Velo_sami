package com.example.velisami

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import kotlinx.coroutines.launch

class FolderActivity : AppCompatActivity() {

    private lateinit var repository: VideoRepository
    private lateinit var settingsManager: SettingsManager
    private lateinit var watchedManager: WatchedManager
    private lateinit var adapter: FolderVideoAdapter

    private lateinit var rvVideos: RecyclerView
    private lateinit var tvEmptyFolder: TextView
    private lateinit var fabPlayFolder: ExtendedFloatingActionButton

    private var bucketId: String = ""
    private var bucketName: String = ""
    private var videos: List<VideoItem> = emptyList()
    private var needsRefresh = true
    private var mediaStoreDirty = false
    private lateinit var mediaObserver: VideoChangeObserver
    private var lastWatchedCount = -1
    private var lastLikedCount = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        settingsManager = SettingsManager(this)
        settingsManager.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_folder)

        bucketId = intent.getStringExtra(EXTRA_BUCKET_ID).orEmpty()
        bucketName = intent.getStringExtra(EXTRA_BUCKET_NAME).orEmpty()

        repository = VideoRepository(this)
        mediaObserver = VideoChangeObserver(this) {
            mediaStoreDirty = true
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                mediaStoreDirty = false
                loadVideos()
            }
        }
        mediaObserver.register()
        watchedManager = WatchedManager(this)

        findViewById<TextView>(R.id.tvFolderTitle).text = bucketName
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        rvVideos = findViewById(R.id.rvVideos)
        tvEmptyFolder = findViewById(R.id.tvEmptyFolder)
        fabPlayFolder = findViewById(R.id.fabPlayFolder)

        adapter = FolderVideoAdapter(lifecycleScope, repository, watchedManager, settingsManager) { position ->
            openPlayer(position)
        }

        val initialCols = settingsManager.folderGridColumns.coerceIn(2, 10)
        val gridLayoutManager = GridLayoutManager(this, initialCols)
        rvVideos.layoutManager = gridLayoutManager
        adapter.setSpanCount(initialCols)
        rvVideos.adapter = adapter

        val trackArea = findViewById<android.widget.FrameLayout>(R.id.fastScrollTrackArea)
        val thumb = findViewById<View>(R.id.fastScrollThumb)
        val badge = findViewById<TextView>(R.id.tvFastScrollBadge)
        var isDraggingFastScroll = false
        val hideFastScrollRunnable = Runnable {
            if (!isDraggingFastScroll && trackArea.visibility == View.VISIBLE) {
                trackArea.animate().alpha(0f).setDuration(220L).withEndAction {
                    if (!isDraggingFastScroll) trackArea.visibility = View.GONE
                }.start()
            }
        }
        fun scheduleHideFastScroll() {
            trackArea.removeCallbacks(hideFastScrollRunnable)
            trackArea.postDelayed(hideFastScrollRunnable, 1500L)
        }

        fun updateFastScrollThumb() {
            if (isDraggingFastScroll) return
            val range = rvVideos.computeVerticalScrollRange()
            val extent = rvVideos.computeVerticalScrollExtent()
            val offset = rvVideos.computeVerticalScrollOffset()
            val scrollable = range - extent
            if (scrollable <= extent / 4 || adapter.itemCount < 6) {
                trackArea.visibility = View.GONE
                badge.visibility = View.GONE
                return
            }
            trackArea.animate().cancel()
            trackArea.alpha = 1f
            trackArea.visibility = View.VISIBLE
            scheduleHideFastScroll()
            val trackHeight = (trackArea.height - thumb.height).coerceAtLeast(1)
            val fraction = (offset.toFloat() / scrollable.toFloat()).coerceIn(0f, 1f)
            thumb.translationY = fraction * trackHeight
        }

        rvVideos.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                updateFastScrollThumb()
            }
        })

        trackArea.setOnTouchListener { _, event ->
            val trackHeight = (trackArea.height - thumb.height).coerceAtLeast(1)
            val total = adapter.itemCount
            if (total <= 0) return@setOnTouchListener false
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                    isDraggingFastScroll = true
                    trackArea.removeCallbacks(hideFastScrollRunnable)
                    trackArea.animate().cancel()
                    trackArea.alpha = 1f
                    val y = (event.y - thumb.height / 2f).coerceIn(0f, trackHeight.toFloat())
                    val fraction = y / trackHeight.toFloat()
                    thumb.translationY = y
                    val targetPos = (fraction * (total - 1)).toInt().coerceIn(0, total - 1)
                    gridLayoutManager.scrollToPositionWithOffset(targetPos, 0)
                    badge.text = "${targetPos + 1} / $total"
                    badge.translationY = (y + trackArea.top).coerceIn(0f, (rvVideos.height - badge.height - 16).coerceAtLeast(0).toFloat())
                    badge.visibility = View.VISIBLE
                    true
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    isDraggingFastScroll = false
                    badge.visibility = View.GONE
                    scheduleHideFastScroll()
                    true
                }
                else -> false
            }
        }
        rvVideos.post { updateFastScrollThumb() }

        fabPlayFolder.setOnClickListener {
            if (videos.isNotEmpty()) {
                val startIndex = watchedManager.firstUnwatchedIndex(videos)
                openPlayer(startIndex)
            }
        }

        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            SettingsDialogHelper.show(this, settingsManager, onWatchedReset = { needsRefresh = false; loadVideos() }) { sortChanged, _, _, _ ->
                if (sortChanged) {
                    needsRefresh = false
                    loadVideos()
                }
            }
        }

        needsRefresh = false
        loadVideos()
    }

    override fun onDestroy() {
        if (::mediaObserver.isInitialized) {
            mediaObserver.unregister()
        }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        val glm = rvVideos.layoutManager as? GridLayoutManager
        val savedCols = settingsManager.folderGridColumns.coerceIn(2, 10)
        if (glm != null && glm.spanCount != savedCols) {
            glm.spanCount = savedCols
            adapter.setSpanCount(savedCols)
        }
        val currentWatchedCount = watchedManager.getWatchedSet().size
        val currentLikedCount = watchedManager.getLikedSet().size
        if (needsRefresh || mediaStoreDirty ||
            (lastWatchedCount >= 0 && currentWatchedCount != lastWatchedCount) ||
            (lastLikedCount >= 0 && currentLikedCount != lastLikedCount)
        ) {
            needsRefresh = false
            loadVideos()
        }
    }

    private fun applyGridColumns() {
        val glm = rvVideos.layoutManager as? GridLayoutManager ?: return
        val savedCols = settingsManager.folderGridColumns.coerceIn(2, 10)
        if (glm.spanCount != savedCols) {
            glm.spanCount = savedCols
            adapter.setSpanCount(savedCols)
        }
    }

    private fun loadVideos() {
        applyGridColumns()
        val sortOrder = settingsManager.sortOrder
        lifecycleScope.launch {
            val liked = watchedManager.getLikedSet()
            val excludedIds = settingsManager.getHiddenFolders().keys
            videos = repository.loadVideosInFolder(bucketId, sortOrder, liked, excludedIds)
            lastWatchedCount = watchedManager.getWatchedSet().size
            lastLikedCount = liked.size
            if (videos.isEmpty()) {
                rvVideos.visibility = View.GONE
                fabPlayFolder.visibility = View.GONE
                tvEmptyFolder.visibility = View.VISIBLE
            } else {
                tvEmptyFolder.visibility = View.GONE
                rvVideos.visibility = View.VISIBLE
                fabPlayFolder.visibility = View.VISIBLE
                adapter.submitList(videos, sortOrder)
            }
        }
    }

    private fun openPlayer(startIndex: Int) {
        val intent = Intent(this, PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_BUCKET_ID, bucketId)
            putExtra(PlayerActivity.EXTRA_START_INDEX, startIndex)
        }
        startActivity(intent)
    }

    companion object {
        const val EXTRA_BUCKET_ID = "extra_bucket_id"
        const val EXTRA_BUCKET_NAME = "extra_bucket_name"
    }
}
