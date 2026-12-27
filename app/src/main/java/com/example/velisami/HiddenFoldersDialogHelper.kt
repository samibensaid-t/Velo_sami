package com.example.velisami

import android.content.Context
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Polished BottomSheet dialogs for app-only folder hiding and restoring.
 * Never touches, moves, or deletes any file on the user's device.
 */
object HiddenFoldersDialogHelper {

    fun showHideConfirm(
        context: Context,
        folder: VideoFolder,
        repository: VideoRepository,
        scope: CoroutineScope,
        onTogglePin: (() -> Unit)? = null,
        onConfirmHide: () -> Unit
    ) {
        val sheet = BottomSheetDialog(context)
        val root = FrameLayout(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_hide_folder, root, false)
        val ivThumb = view.findViewById<ImageView>(R.id.ivHideFolderThumb)
        val tvName = view.findViewById<TextView>(R.id.tvHideFolderName)
        val tvCount = view.findViewById<TextView>(R.id.tvHideFolderCount)
        val btnTogglePin = view.findViewById<MaterialButton>(R.id.btnTogglePinFolder)
        val btnConfirm = view.findViewById<MaterialButton>(R.id.btnConfirmHideFolder)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancelHideFolder)
        btnTogglePin.text = context.getString(
            if (folder.isPinned) R.string.unpin_folder_action else R.string.pin_folder_action
        )
        btnTogglePin.setOnClickListener {
            sheet.dismiss()
            onTogglePin?.invoke()
        }

        tvName.text = folder.bucketName
        tvCount.text = context.getString(R.string.video_count, folder.videoCount)

        val thumbJob = scope.launch {
            val bmp = repository.loadThumbnail(folder.coverUri, 256, 256)
            if (bmp != null) {
                ivThumb.setImageBitmap(bmp)
            }
        }

        btnConfirm.setOnClickListener {
            sheet.dismiss()
            if (folder.isPinned) {
                android.app.AlertDialog.Builder(context)
                    .setTitle(R.string.cannot_hide_pinned_title)
                    .setMessage(R.string.cannot_hide_pinned_message)
                    .setPositiveButton(R.string.close, null)
                    .show()
            } else {
                onConfirmHide()
            }
        }
        btnCancel.setOnClickListener {
            sheet.dismiss()
        }
        sheet.setOnDismissListener {
            thumbJob.cancel()
        }
        sheet.setContentView(view)
        sheet.show()
    }

    fun showManageHidden(
        context: Context,
        settingsManager: SettingsManager,
        onChanged: () -> Unit
    ) {
        val sheet = BottomSheetDialog(context)
        val root = FrameLayout(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_hidden_folders, root, false)
        val rv = view.findViewById<RecyclerView>(R.id.rvHiddenFolders)
        val emptyView = view.findViewById<LinearLayout>(R.id.hiddenFoldersEmpty)
        val btnRestoreAll = view.findViewById<MaterialButton>(R.id.btnRestoreAllHidden)
        val btnClose = view.findViewById<MaterialButton>(R.id.btnCloseHiddenFolders)

        val repository = VideoRepository(context)
        val watchedManager = WatchedManager(context)
        val sheetScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        data class HiddenEntry(
            val bucketId: String,
            val bucketName: String,
            val videoCount: Int,
            val coverUri: Uri?
        )

        val entries = mutableListOf<HiddenEntry>()

        fun updateEmptyState() {
            val isEmpty = entries.isEmpty()
            emptyView.visibility = if (isEmpty) View.VISIBLE else View.GONE
            rv.visibility = if (isEmpty) View.GONE else View.VISIBLE
            btnRestoreAll.visibility = if (isEmpty) View.GONE else View.VISIBLE
        }

        class HiddenViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            var thumbJob: Job? = null
            var boundUri: Uri? = null
        }

        val adapter = object : RecyclerView.Adapter<HiddenViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HiddenViewHolder {
                val itemView = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_hidden_folder, parent, false)
                return HiddenViewHolder(itemView)
            }

            override fun onBindViewHolder(holder: HiddenViewHolder, position: Int) {
                val entry = entries[position]
                val v = holder.itemView
                val ivThumb = v.findViewById<ImageView>(R.id.ivHiddenThumb)
                val tvName = v.findViewById<TextView>(R.id.tvHiddenName)
                val tvCount = v.findViewById<TextView>(R.id.tvHiddenCount)
                val btnRestore = v.findViewById<MaterialButton>(R.id.btnRestoreSingleFolder)

                tvName.text = entry.bucketName
                tvCount.text = if (entry.videoCount >= 0) {
                    context.getString(R.string.video_count, entry.videoCount)
                } else {
                    ""
                }

                holder.thumbJob?.cancel()
                holder.thumbJob = null
                ivThumb.setImageResource(R.drawable.ic_folder)
                val cover = entry.coverUri
                holder.boundUri = cover
                if (cover != null) {
                    holder.thumbJob = sheetScope.launch {
                        val bmp = repository.loadThumbnail(cover, 200, 200)
                        if (bmp != null && holder.boundUri == cover) {
                            ivThumb.setImageBitmap(bmp)
                        }
                    }
                }

                btnRestore.setOnClickListener {
                    settingsManager.unhideFolder(entry.bucketId)
                    val idx = entries.indexOfFirst { it.bucketId == entry.bucketId }
                    if (idx >= 0) {
                        entries.removeAt(idx)
                        notifyItemRemoved(idx)
                    }
                    updateEmptyState()
                    onChanged()
                }
            }

            override fun onViewRecycled(holder: HiddenViewHolder) {
                super.onViewRecycled(holder)
                holder.thumbJob?.cancel()
                holder.thumbJob = null
                holder.boundUri = null
            }

            override fun onViewDetachedFromWindow(holder: HiddenViewHolder) {
                super.onViewDetachedFromWindow(holder)
                holder.thumbJob?.cancel()
                holder.thumbJob = null
            }

            override fun getItemCount(): Int = entries.size
        }

        rv.layoutManager = LinearLayoutManager(context)
        rv.adapter = adapter

        // Initial fast populate from SharedPreferences
        val hiddenMap = settingsManager.getHiddenFolders()
        hiddenMap.forEach { (id, name) ->
            entries.add(HiddenEntry(id, name, -1, null))
        }
        updateEmptyState()
        adapter.notifyDataSetChanged()

        // Enrich with cover thumbnails (first video by user's video sortOrder)
        // and sort list by user's folderSortOrder
        if (hiddenMap.isNotEmpty()) {
            sheetScope.launch {
                val videoSort = settingsManager.sortOrder
                val folderSort = settingsManager.folderSortOrder
                val videos = repository.loadAllVideos(videoSort)
                val watched = watchedManager.getWatchedSet()
                val grouped = repository.groupIntoFolders(
                    videos = videos,
                    watchedSet = watched,
                    sortOrder = videoSort,
                    likedSet = emptySet(),
                    folderSortOrder = folderSort,
                    excludedBucketIds = emptySet()
                ).filter {
                    it.bucketId != VideoRepository.ALL_VIDEOS_BUCKET_ID &&
                        it.bucketId != VideoRepository.LIKED_VIDEOS_BUCKET_ID &&
                        hiddenMap.containsKey(it.bucketId)
                }

                val foundIds = grouped.map { it.bucketId }.toSet()
                val newEntries = mutableListOf<HiddenEntry>()
                grouped.forEach { f ->
                    newEntries.add(HiddenEntry(f.bucketId, f.bucketName, f.videoCount, f.coverUri))
                }
                hiddenMap.forEach { (id, name) ->
                    if (!foundIds.contains(id)) {
                        newEntries.add(HiddenEntry(id, name, 0, null))
                    }
                }
                entries.clear()
                entries.addAll(newEntries)
                updateEmptyState()
                adapter.notifyDataSetChanged()
            }
        }

        btnRestoreAll.setOnClickListener {
            settingsManager.unhideAllFolders()
            entries.clear()
            adapter.notifyDataSetChanged()
            updateEmptyState()
            onChanged()
        }

        btnClose.setOnClickListener { sheet.dismiss() }
        sheet.setOnDismissListener { sheetScope.cancel() }
        sheet.setContentView(view)
        sheet.show()
    }
}
