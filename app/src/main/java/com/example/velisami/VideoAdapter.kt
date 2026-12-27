package com.example.velisami

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

class VideoAdapter(
    private val settingsManager: SettingsManager,
    private val watchedManager: WatchedManager,
    private val onVideoEnded: (position: Int) -> Unit,
    private val onControlsVisibilityChanged: (visible: Boolean) -> Unit = {},
    private val onActiveVideoChanged: (VideoItem) -> Unit = {}
) : RecyclerView.Adapter<VideoAdapter.VideoViewHolder>() {

    private var videos: List<VideoItem> = emptyList()
    var currentSnappedPosition: Int = 0
        private set
    private var controlsVisible: Boolean = true

    fun submitList(newVideos: List<VideoItem>, startPosition: Int) {
        videos = newVideos
        currentSnappedPosition = startPosition.coerceIn(0, (newVideos.size - 1).coerceAtLeast(0))
        notifyDataSetChanged()
    }

    fun getItemAt(position: Int): VideoItem? = videos.getOrNull(position)

    fun indexOfUri(uriString: String): Int = videos.indexOfFirst { it.uriString == uriString }

    fun setSnappedPosition(recyclerView: RecyclerView, newPosition: Int) {
        if (newPosition == currentSnappedPosition && newPosition in videos.indices) {
            (recyclerView.findViewHolderForAdapterPosition(newPosition) as? VideoViewHolder)?.setActive(true)
            return
        }
        val oldPosition = currentSnappedPosition
        currentSnappedPosition = newPosition
        (recyclerView.findViewHolderForAdapterPosition(oldPosition) as? VideoViewHolder)?.setActive(false)
        (recyclerView.findViewHolderForAdapterPosition(newPosition) as? VideoViewHolder)?.setActive(true)
    }

    fun pauseAll(recyclerView: RecyclerView) {
        for (i in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(i)
            (recyclerView.getChildViewHolder(child) as? VideoViewHolder)?.pausePlayback()
        }
    }

    fun resumeActive(recyclerView: RecyclerView) {
        (recyclerView.findViewHolderForAdapterPosition(currentSnappedPosition) as? VideoViewHolder)?.setActive(true)
    }

    fun applySettingsToVisible(recyclerView: RecyclerView) {
        val resizeMode = settingsManager.displayMode.resizeMode
        val loop = settingsManager.loopEnabled
        val showInfo = settingsManager.showOverlayInfo
        for (i in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(i)
            (recyclerView.getChildViewHolder(child) as? VideoViewHolder)
                ?.applyLiveSettings(resizeMode, loop, showInfo)
        }
    }

    fun releaseAll(recyclerView: RecyclerView) {
        for (i in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(i)
            (recyclerView.getChildViewHolder(child) as? VideoViewHolder)?.releasePlayer()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VideoViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_video, parent, false)
        return VideoViewHolder(view)
    }

    override fun onBindViewHolder(holder: VideoViewHolder, position: Int) {
        holder.bind(videos[position])
    }

    override fun onViewAttachedToWindow(holder: VideoViewHolder) {
        super.onViewAttachedToWindow(holder)
        val item = videos.getOrNull(holder.bindingAdapterPosition) ?: return
        holder.attachPlayer(item, holder.bindingAdapterPosition == currentSnappedPosition)
    }

    override fun onViewDetachedFromWindow(holder: VideoViewHolder) {
        super.onViewDetachedFromWindow(holder)
        holder.releasePlayer()
    }

    override fun onViewRecycled(holder: VideoViewHolder) {
        super.onViewRecycled(holder)
        holder.releasePlayer()
    }

    override fun getItemCount(): Int = videos.size

    inner class VideoViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val playerView: PlayerView = itemView.findViewById(R.id.playerView)
        private val gestureOverlay: View = itemView.findViewById(R.id.gestureOverlay)
        private val watchedIndicatorContainer: View = itemView.findViewById(R.id.watchedIndicatorContainer)
        private val viewWatchedDot: View = itemView.findViewById(R.id.viewWatchedDot)
        private val ivWatchedHint: ImageView = itemView.findViewById(R.id.ivWatchedHint)
        private val tvSpeedBadge: TextView = itemView.findViewById(R.id.tvSpeedBadge)
        private val ivPlayPauseState: ImageView = itemView.findViewById(R.id.ivPlayPauseState)
        private val errorContainer: LinearLayout = itemView.findViewById(R.id.errorContainer)
        private val controlsContainer: LinearLayout = itemView.findViewById(R.id.controlsContainer)
        private val infoOverlay: LinearLayout = itemView.findViewById(R.id.infoOverlay)
        private val tvVideoTitle: TextView = itemView.findViewById(R.id.tvVideoTitle)
        private val tvVideoDetails: TextView = itemView.findViewById(R.id.tvVideoDetails)
        private val seekBar: SeekBar = itemView.findViewById(R.id.seekBar)
        private val tvCurrentTime: TextView = itemView.findViewById(R.id.tvCurrentTime)
        private val tvTotalTime: TextView = itemView.findViewById(R.id.tvTotalTime)

        private var player: ExoPlayer? = null
        private var currentItem: VideoItem? = null
        private var isUserSeeking = false
        private var isLongPressActive = false
        private var isSpeedLocked = false
        private var dragToggleHandled = false
        private var longPressStartY = 0f
        private var downX = 0f
        private var downY = 0f

        private val handler = Handler(Looper.getMainLooper())
        private val touchSlop = ViewConfiguration.get(itemView.context).scaledTouchSlop
        private val longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong()
        private val speedThresholdPx = 24f * itemView.resources.displayMetrics.density

        private val hideControlsRunnable = Runnable {
            hideControlsImmediately()
        }

        private fun hideControlsImmediately() {
            controlsVisible = false
            handler.removeCallbacks(hideControlsRunnable)
            handler.removeCallbacks(progressRunnable)
            controlsContainer.animate().cancel()
            controlsContainer.animate().alpha(0f).setDuration(200L).withEndAction {
                if (!controlsVisible) controlsContainer.visibility = View.GONE
            }.start()
            watchedIndicatorContainer.animate().cancel()
            watchedIndicatorContainer.animate().alpha(0f).setDuration(200L).withEndAction {
                if (!controlsVisible) watchedIndicatorContainer.visibility = View.GONE
            }.start()
            if (bindingAdapterPosition == currentSnappedPosition) {
                onControlsVisibilityChanged(false)
            }
        }

        private val hidePlayPauseIconRunnable = Runnable {
            ivPlayPauseState.visibility = View.GONE
        }

        private val progressRunnable = object : Runnable {
            override fun run() {
                val p = player ?: return
                if (!isUserSeeking) {
                    val duration = p.duration.coerceAtLeast(0L)
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    if (duration > 0L) {
                        seekBar.max = 1000
                        seekBar.progress = ((pos * 1000L) / duration).toInt().coerceIn(0, 1000)
                        tvTotalTime.text = formatDuration(duration)
                    }
                    tvCurrentTime.text = formatDuration(pos)
                }
                if (controlsVisible && p.isPlaying) {
                    handler.postDelayed(this, 250L)
                }
            }
        }

        private val longPressRunnable = Runnable {
            val p = player ?: return@Runnable
            isLongPressActive = true
            dragToggleHandled = false
            longPressStartY = downY
            if (!isSpeedLocked) {
                p.setPlaybackParameters(PlaybackParameters(2.0f))
                tvSpeedBadge.text = itemView.context.getString(R.string.speed_2x)
                tvSpeedBadge.visibility = View.VISIBLE
            }
            itemView.parent?.requestDisallowInterceptTouchEvent(true)
        }

        private val playerListener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        errorContainer.visibility = View.GONE
                        val duration = player?.duration?.coerceAtLeast(0L) ?: 0L
                        if (duration > 0L) {
                            tvTotalTime.text = formatDuration(duration)
                        }
                        if (bindingAdapterPosition == currentSnappedPosition) {
                            currentItem?.let {
                                watchedManager.markWatched(it.uriString)
                                viewWatchedDot.visibility = View.VISIBLE
                            }
                        }
                    }

                    Player.STATE_ENDED -> {
                        currentItem?.let {
                            settingsManager.savePlaybackPosition(it.uriString, 0L, it.durationMs)
                        }
                        if (!settingsManager.loopEnabled && bindingAdapterPosition == currentSnappedPosition) {
                            onVideoEnded(bindingAdapterPosition)
                        }
                    }

                    else -> Unit
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                itemView.keepScreenOn = isPlaying
                handler.removeCallbacks(progressRunnable)
                if (isPlaying && controlsVisible) {
                    handler.post(progressRunnable)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                itemView.keepScreenOn = false
                handler.removeCallbacks(progressRunnable)
                errorContainer.visibility = View.VISIBLE
                tvSpeedBadge.visibility = View.GONE
            }
        }

        init {
            setupSeekBar()
            setupGestures()
        }

        fun bind(item: VideoItem) {
            currentItem = item
            tvVideoTitle.text = item.displayName
            tvVideoDetails.text = "${item.formattedDuration()} • ${item.formattedSize()}"
            tvTotalTime.text = item.formattedDuration()
            tvCurrentTime.text = "00:00"
            seekBar.progress = 0
            isSpeedLocked = false
            errorContainer.visibility = View.GONE
            tvSpeedBadge.visibility = View.GONE
            ivPlayPauseState.visibility = View.GONE
            updateWatchedIndicator(item)
            infoOverlay.visibility = if (settingsManager.showOverlayInfo) View.VISIBLE else View.GONE
            playerView.resizeMode = settingsManager.displayMode.resizeMode
            syncControlsVisibility()
        }

        fun attachPlayer(item: VideoItem, shouldPlay: Boolean) {
            currentItem = item
            releasePlayer()

            playerView.resizeMode = settingsManager.displayMode.resizeMode

            val audioAttributes = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()

            val exoPlayer = ExoPlayer.Builder(itemView.context).build().apply {
                setAudioAttributes(audioAttributes, true)
                volume = 1f
                repeatMode = if (settingsManager.loopEnabled) {
                    Player.REPEAT_MODE_ONE
                } else {
                    Player.REPEAT_MODE_OFF
                }
                addListener(playerListener)
                setMediaItem(MediaItem.fromUri(item.uri))
                val savedPos = settingsManager.getPlaybackPosition(item.uriString)
                if (savedPos > 0L) {
                    seekTo(savedPos)
                }
                prepare()
                playWhenReady = shouldPlay
            }

            player = exoPlayer
            playerView.player = exoPlayer
            handler.post(progressRunnable)
            syncControlsVisibility()
        }

        fun setActive(active: Boolean) {
            val p = player ?: return
            p.playWhenReady = active
            if (active) {
                if (p.playbackState == Player.STATE_ENDED) {
                    p.seekTo(0L)
                }
                currentItem?.let {
                    watchedManager.markWatched(it.uriString)
                    viewWatchedDot.visibility = View.VISIBLE
                    onActiveVideoChanged(it)
                }
                syncControlsVisibility()
            } else {
                isSpeedLocked = false
                p.setPlaybackParameters(PlaybackParameters(1.0f))
                tvSpeedBadge.visibility = View.GONE
                handler.removeCallbacks(longPressRunnable)
            }
        }

        fun pausePlayback() {
            player?.let { p ->
                currentItem?.let {
                    settingsManager.savePlaybackPosition(it.uriString, p.currentPosition, p.duration)
                }
            }
            player?.playWhenReady = false
            isSpeedLocked = false
            player?.setPlaybackParameters(PlaybackParameters(1.0f))
            tvSpeedBadge.visibility = View.GONE
        }

        fun applyLiveSettings(resizeMode: Int, loopEnabled: Boolean, showInfo: Boolean) {
            playerView.resizeMode = resizeMode
            player?.repeatMode = if (loopEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            infoOverlay.visibility = if (showInfo) View.VISIBLE else View.GONE
            currentItem?.let { updateWatchedIndicator(it) }
        }

        fun releasePlayer() {
            player?.let { p ->
                currentItem?.let {
                    settingsManager.savePlaybackPosition(it.uriString, p.currentPosition, p.duration)
                }
            }
            handler.removeCallbacks(progressRunnable)
            handler.removeCallbacks(hideControlsRunnable)
            handler.removeCallbacks(hidePlayPauseIconRunnable)
            handler.removeCallbacks(longPressRunnable)
            isLongPressActive = false
            isSpeedLocked = false
            dragToggleHandled = false
            itemView.keepScreenOn = false
            tvSpeedBadge.visibility = View.GONE

            player?.let { p ->
                p.removeListener(playerListener)
                p.stop()
                p.clearMediaItems()
                p.release()
            }
            player = null
            playerView.player = null
        }

        private fun updateWatchedIndicator(item: VideoItem) {
            val showDot = settingsManager.showWatchedDotInPlayer && watchedManager.isWatched(item.uriString)
            viewWatchedDot.visibility = if (showDot) View.VISIBLE else View.GONE
            val showHint = showDot && !settingsManager.shownWatchedHintInPlayer
            ivWatchedHint.visibility = if (showHint) View.VISIBLE else View.GONE
            ivWatchedHint.setOnClickListener {
                settingsManager.shownWatchedHintInPlayer = true
                ivWatchedHint.visibility = View.GONE
                AlertDialog.Builder(itemView.context)
                    .setTitle(R.string.watched_hint_title)
                    .setMessage(R.string.watched_hint_message)
                    .setPositiveButton(R.string.close, null)
                    .show()
            }
            watchedIndicatorContainer.visibility = if (controlsVisible && showDot) View.VISIBLE else View.GONE
            watchedIndicatorContainer.alpha = if (controlsVisible && showDot) 1f else 0f
        }

        private fun syncControlsVisibility() {
            controlsContainer.animate().cancel()
            watchedIndicatorContainer.animate().cancel()
            handler.removeCallbacks(hideControlsRunnable)
            handler.removeCallbacks(progressRunnable)
            if (controlsVisible) {
                controlsContainer.alpha = 1f
                controlsContainer.visibility = View.VISIBLE
                currentItem?.let { updateWatchedIndicator(it) }
                if (bindingAdapterPosition == currentSnappedPosition) {
                    onControlsVisibilityChanged(true)
                    if (player?.isPlaying == true) {
                        handler.post(progressRunnable)
                    }
                    handler.postDelayed(hideControlsRunnable, AUTO_HIDE_DELAY_MS)
                }
            } else {
                controlsContainer.alpha = 0f
                controlsContainer.visibility = View.GONE
                watchedIndicatorContainer.alpha = 0f
                watchedIndicatorContainer.visibility = View.GONE
                if (bindingAdapterPosition == currentSnappedPosition) {
                    onControlsVisibilityChanged(false)
                }
            }
        }

        private fun showControlsAndScheduleHide() {
            controlsVisible = true
            controlsContainer.animate().cancel()
            controlsContainer.alpha = 1f
            controlsContainer.visibility = View.VISIBLE
            currentItem?.let { updateWatchedIndicator(it) }
            if (bindingAdapterPosition == currentSnappedPosition) {
                onControlsVisibilityChanged(true)
            }
            handler.removeCallbacks(progressRunnable)
            if (player?.isPlaying == true) {
                handler.post(progressRunnable)
            }
            handler.removeCallbacks(hideControlsRunnable)
            handler.postDelayed(hideControlsRunnable, AUTO_HIDE_DELAY_MS)
        }

        private fun isInCenterPlayPauseZone(x: Float, y: Float): Boolean {
            val w = gestureOverlay.width.toFloat()
            val h = gestureOverlay.height.toFloat()
            if (w <= 0f || h <= 0f) return false
            val cx = w / 2f
            val cy = h / 2f
            val radius = minOf(w, h) * 0.25f
            val dx = x - cx
            val dy = y - cy
            return (dx * dx + dy * dy) <= (radius * radius)
        }

        private fun togglePlayPause() {
            val p = player ?: return
            val willPlay = !p.playWhenReady
            p.playWhenReady = willPlay
            ivPlayPauseState.setImageResource(if (willPlay) R.drawable.ic_play else R.drawable.ic_pause)
            ivPlayPauseState.visibility = View.VISIBLE
            handler.removeCallbacks(hidePlayPauseIconRunnable)
            handler.postDelayed(hidePlayPauseIconRunnable, 700L)
            showControlsAndScheduleHide()
        }

        private fun setupSeekBar() {
            seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val duration = player?.duration?.coerceAtLeast(0L) ?: 0L
                    if (duration > 0L) {
                        val target = (duration * progress) / 1000L
                        tvCurrentTime.text = formatDuration(target)
                    }
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {
                    isUserSeeking = true
                    handler.removeCallbacks(hideControlsRunnable)
                }

                override fun onStopTrackingTouch(bar: SeekBar?) {
                    val p = player
                    val duration = p?.duration?.coerceAtLeast(0L) ?: 0L
                    if (p != null && duration > 0L && bar != null) {
                        val target = (duration * bar.progress) / 1000L
                        p.seekTo(target)
                    }
                    isUserSeeking = false
                    showControlsAndScheduleHide()
                }
            })
        }

        @SuppressLint("ClickableViewAccessibility")
        private fun setupGestures() {
            gestureOverlay.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.x
                        downY = event.y
                        isLongPressActive = false
                        handler.removeCallbacks(longPressRunnable)
                        handler.postDelayed(longPressRunnable, longPressTimeoutMs)
                        true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        if (!isLongPressActive) {
                            val dx = abs(event.x - downX)
                            val dy = abs(event.y - downY)
                            if (dx > touchSlop || dy > touchSlop) {
                                handler.removeCallbacks(longPressRunnable)
                            }
                            return@setOnTouchListener false
                        }

                        val deltaY = event.y - longPressStartY
                        if (deltaY > speedThresholdPx && !dragToggleHandled) {
                            dragToggleHandled = true
                            isSpeedLocked = !isSpeedLocked
                            if (isSpeedLocked) {
                                player?.setPlaybackParameters(PlaybackParameters(2.0f))
                                tvSpeedBadge.text = "${itemView.context.getString(R.string.speed_2x)} 🔒"
                                tvSpeedBadge.visibility = View.VISIBLE
                            } else {
                                player?.setPlaybackParameters(PlaybackParameters(1.0f))
                                tvSpeedBadge.text = itemView.context.getString(R.string.speed_1x)
                                tvSpeedBadge.visibility = View.VISIBLE
                            }
                        }
                        true
                    }

                    MotionEvent.ACTION_UP -> {
                        handler.removeCallbacks(longPressRunnable)
                        if (isLongPressActive) {
                            isLongPressActive = false
                            if (isSpeedLocked) {
                                player?.setPlaybackParameters(PlaybackParameters(2.0f))
                                tvSpeedBadge.text = "${itemView.context.getString(R.string.speed_2x)} 🔒"
                                tvSpeedBadge.visibility = View.VISIBLE
                            } else {
                                player?.setPlaybackParameters(PlaybackParameters(1.0f))
                                tvSpeedBadge.visibility = View.GONE
                            }
                            itemView.parent?.requestDisallowInterceptTouchEvent(false)
                        } else {
                            val dx = abs(event.x - downX)
                            val dy = abs(event.y - downY)
                            if (dx <= touchSlop && dy <= touchSlop) {
                                if (controlsVisible) {
                                    if (isInCenterPlayPauseZone(event.x, event.y)) {
                                        togglePlayPause()
                                    } else {
                                        hideControlsImmediately()
                                    }
                                } else {
                                    showControlsAndScheduleHide()
                                }
                            }
                        }
                        true
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        handler.removeCallbacks(longPressRunnable)
                        if (isLongPressActive) {
                            isLongPressActive = false
                            if (isSpeedLocked) {
                                player?.setPlaybackParameters(PlaybackParameters(2.0f))
                                tvSpeedBadge.text = "${itemView.context.getString(R.string.speed_2x)} 🔒"
                                tvSpeedBadge.visibility = View.VISIBLE
                            } else {
                                player?.setPlaybackParameters(PlaybackParameters(1.0f))
                                tvSpeedBadge.visibility = View.GONE
                            }
                            itemView.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                        true
                    }

                    else -> false
                }
            }
        }
    }

    companion object {
        private const val AUTO_HIDE_DELAY_MS = 5000L
    }
}
