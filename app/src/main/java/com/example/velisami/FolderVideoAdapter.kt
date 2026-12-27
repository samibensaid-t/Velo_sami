package com.example.velisami

import android.app.AlertDialog
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class FolderVideoAdapter(
    private val scope: CoroutineScope,
    private val repository: VideoRepository,
    private val watchedManager: WatchedManager,
    private val settingsManager: SettingsManager? = null,
    private val onVideoClick: (Int) -> Unit
) : RecyclerView.Adapter<FolderVideoAdapter.VideoThumbViewHolder>() {

    private var videos: List<VideoItem> = emptyList()
    private var sortOrder: SortOrder = SortOrder.DATE_ADDED_DESC
    private var spanCount: Int = 2

    fun setSpanCount(newSpanCount: Int) {
        val clamped = newSpanCount.coerceIn(2, 10)
        if (spanCount != clamped) {
            spanCount = clamped
            notifyDataSetChanged()
        }
    }

    fun submitList(newVideos: List<VideoItem>, currentSort: SortOrder) {
        videos = newVideos
        sortOrder = currentSort
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VideoThumbViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_folder_video, parent, false)
        return VideoThumbViewHolder(view)
    }

    override fun onBindViewHolder(holder: VideoThumbViewHolder, position: Int) {
        holder.bind(videos[position], position, sortOrder)
    }

    override fun onViewDetachedFromWindow(holder: VideoThumbViewHolder) {
        super.onViewDetachedFromWindow(holder)
        holder.cancelThumbnail()
    }

    override fun onViewRecycled(holder: VideoThumbViewHolder) {
        super.onViewRecycled(holder)
        holder.cancelThumbnail()
    }

    override fun getItemCount(): Int = videos.size

    inner class VideoThumbViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivThumb: ImageView = itemView.findViewById(R.id.ivVideoThumb)
        private val viewWatchedDot: View = itemView.findViewById(R.id.viewWatchedDot)
        private val ivWatchedHint: ImageView = itemView.findViewById(R.id.ivWatchedHint)
        private val tvDuration: TextView = itemView.findViewById(R.id.tvDuration)
        private val tvName: TextView = itemView.findViewById(R.id.tvVideoName)
        private val tvMeta: TextView = itemView.findViewById(R.id.tvVideoMeta)
        private var thumbJob: Job? = null
        private var boundUri: Uri? = null

        fun bind(item: VideoItem, position: Int, currentSort: SortOrder) {
            val ctx = itemView.context
            val screenW = ctx.resources.displayMetrics.widthPixels
            val density = ctx.resources.displayMetrics.density
            val totalPadding = ((12f + spanCount * 10f) * density).toInt()
            val cellWidth = ((screenW - totalPadding) / spanCount.coerceAtLeast(1)).coerceAtLeast((36f * density).toInt())
            val thumbHeightPx = (cellWidth * 1.0f).toInt()
            val thumbParent = ivThumb.parent as? android.view.ViewGroup
            if (thumbParent != null && thumbParent.layoutParams.height != thumbHeightPx) {
                thumbParent.layoutParams = thumbParent.layoutParams.apply { height = thumbHeightPx }
            }
            val compactMode = spanCount >= 5
            val textContainer = tvName.parent as? View
            textContainer?.visibility = if (compactMode) View.GONE else View.VISIBLE
            tvDuration.visibility = if (spanCount >= 7) View.GONE else View.VISIBLE

            tvName.text = item.displayName
            tvDuration.text = item.formattedDuration()
            val isWatched = watchedManager.isWatched(item.uriString)
            viewWatchedDot.visibility = if (isWatched) View.VISIBLE else View.GONE
            val showFolderHint = isWatched &&
                settingsManager != null &&
                !settingsManager.shownWatchedHintInFolder &&
                position == videos.indexOfFirst { watchedManager.isWatched(it.uriString) }
            ivWatchedHint.visibility = if (showFolderHint) View.VISIBLE else View.GONE
            ivWatchedHint.setOnClickListener {
                settingsManager?.shownWatchedHintInFolder = true
                ivWatchedHint.visibility = View.GONE
                AlertDialog.Builder(ctx)
                    .setTitle(R.string.watched_hint_title)
                    .setMessage(R.string.watched_hint_message)
                    .setPositiveButton(R.string.close, null)
                    .show()
            }

            val dateLine = when (currentSort) {
                SortOrder.DATE_MODIFIED_DESC, SortOrder.DATE_MODIFIED_ASC ->
                    ctx.getString(R.string.date_modified_label, item.formattedDateModified())
                else ->
                    ctx.getString(R.string.date_added_label, item.formattedDateAdded())
            }
            tvMeta.text = "${item.formattedSize()} • $dateLine"

            itemView.setOnClickListener { onVideoClick(position) }

            cancelThumbnail()
            boundUri = item.uri
            ivThumb.setImageDrawable(null)
            thumbJob = scope.launch {
                val bmp = repository.loadThumbnail(item.uri, 320, 320)
                if (bmp != null && boundUri == item.uri) {
                    ivThumb.setImageBitmap(bmp)
                }
            }
        }

        fun cancelThumbnail() {
            thumbJob?.cancel()
            thumbJob = null
        }
    }
}
