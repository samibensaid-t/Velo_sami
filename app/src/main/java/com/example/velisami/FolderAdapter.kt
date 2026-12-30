package com.example.velisami

import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.graphics.Color
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.card.MaterialCardView
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class FolderAdapter(
    private val scope: CoroutineScope,
    private val repository: VideoRepository,
    private val onFolderClick: (VideoFolder) -> Unit,
    private val onFolderLongClick: ((VideoFolder) -> Unit)? = null
) : RecyclerView.Adapter<FolderAdapter.FolderViewHolder>() {

    private var folders: List<VideoFolder> = emptyList()
    private var sortOrder: SortOrder = SortOrder.DATE_ADDED_DESC

    fun submitList(newFolders: List<VideoFolder>, currentSort: SortOrder) {
        folders = newFolders
        sortOrder = currentSort
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FolderViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_folder, parent, false)
        return FolderViewHolder(view)
    }

    override fun onBindViewHolder(holder: FolderViewHolder, position: Int) {
        holder.bind(folders[position], sortOrder)
    }

    override fun onViewDetachedFromWindow(holder: FolderViewHolder) {
        super.onViewDetachedFromWindow(holder)
        holder.cancelThumbnail()
    }

    override fun onViewRecycled(holder: FolderViewHolder) {
        super.onViewRecycled(holder)
        holder.cancelThumbnail()
    }

    override fun getItemCount(): Int = folders.size

    inner class FolderViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivThumb: ImageView = itemView.findViewById(R.id.ivFolderThumb)
        private val tvName: TextView = itemView.findViewById(R.id.tvFolderName)
        private val tvCount: TextView = itemView.findViewById(R.id.tvFolderCount)
        private val tvDate: TextView = itemView.findViewById(R.id.tvFolderDate)
        private val tvWatched: TextView = itemView.findViewById(R.id.tvFolderWatchedBadge)
        private val ivPinBadge: ImageView = itemView.findViewById(R.id.ivPinBadge)
        private var thumbJob: Job? = null
        private var boundUri: Uri? = null

        fun bind(folder: VideoFolder, currentSort: SortOrder) {
            val ctx = itemView.context
            tvName.text = folder.bucketName
            tvCount.text = ctx.getString(R.string.video_count, folder.videoCount)
            tvWatched.text = ctx.getString(R.string.watched_count, folder.watchedCount)
            tvDate.visibility = View.GONE
            ivPinBadge.visibility = if (folder.isPinned) View.VISIBLE else View.GONE

            val card = itemView as? MaterialCardView
            if (card != null) {
                val density = ctx.resources.displayMetrics.density
                if (folder.bucketId == VideoRepository.ALL_VIDEOS_BUCKET_ID) {
                    card.strokeColor = Color.parseColor("#E2B87A")
                    card.strokeWidth = (1.5f * density).toInt()
                } else {
                    card.strokeColor = ContextCompat.getColor(ctx, R.color.divider_dark)
                    card.strokeWidth = (1f * density).toInt()
                }
            }

            itemView.setOnClickListener { onFolderClick(folder) }
            itemView.setOnLongClickListener {
                if (folder.bucketId != VideoRepository.ALL_VIDEOS_BUCKET_ID &&
                    folder.bucketId != VideoRepository.LIKED_VIDEOS_BUCKET_ID &&
                    onFolderLongClick != null
                ) {
                    onFolderLongClick.invoke(folder)
                    true
                } else {
                    false
                }
            }

            cancelThumbnail()
            boundUri = folder.coverUri
            ivThumb.setImageResource(R.drawable.ic_folder)
            thumbJob = scope.launch {
                val bmp = repository.loadThumbnail(folder.coverUri, 256, 256)
                if (bmp != null && boundUri == folder.coverUri) {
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
