package com.example.velisami

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var repository: VideoRepository
    private lateinit var settingsManager: SettingsManager
    private lateinit var watchedManager: WatchedManager
    private lateinit var folderAdapter: FolderAdapter

    private lateinit var rvFolders: RecyclerView
    private lateinit var emptyState: LinearLayout
    private lateinit var tvEmptyMessage: TextView
    private lateinit var btnPermissionAction: MaterialButton
    private lateinit var progressLoading: ProgressBar

    private var needsRefresh = true
    private var mediaStoreDirty = false
    private lateinit var mediaObserver: VideoChangeObserver
    private var lastWatchedCount = -1
    private var lastLikedCount = -1
    private var askedNotificationPermissionThisSession = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        AbsenceNotificationHelper.recordOpenAndScheduleNext(this)
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            settingsManager.permissionDenialCount = 0
            needsRefresh = false
            loadFolders()
        } else {
            val newDenialCount = settingsManager.permissionDenialCount + 1
            settingsManager.permissionDenialCount = newDenialCount
            val permanentlyDenied =
                settingsManager.hasRequestedPermissionBefore &&
                    !shouldShowRequestPermissionRationale(requiredPermission())
            if (newDenialCount >= 2 || permanentlyDenied) {
                showPermissionRationaleDialog()
            } else {
                showPermissionEmptyState()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        settingsManager = SettingsManager(this)
        settingsManager.applyTheme()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repository = VideoRepository(this)
        mediaObserver = VideoChangeObserver(this) {
            mediaStoreDirty = true
            if (hasVideoPermission() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                mediaStoreDirty = false
                loadFolders()
            }
        }
        mediaObserver.register()
        watchedManager = WatchedManager(this)

        rvFolders = findViewById(R.id.rvFolders)
        emptyState = findViewById(R.id.emptyState)
        tvEmptyMessage = findViewById(R.id.tvEmptyMessage)
        btnPermissionAction = findViewById(R.id.btnPermissionAction)
        progressLoading = findViewById(R.id.progressLoading)

        folderAdapter = FolderAdapter(
            lifecycleScope,
            repository,
            onFolderClick = { folder ->
                val intent = Intent(this, FolderActivity::class.java).apply {
                    putExtra(FolderActivity.EXTRA_BUCKET_ID, folder.bucketId)
                    putExtra(FolderActivity.EXTRA_BUCKET_NAME, folder.bucketName)
                }
                startActivity(intent)
            },
            onFolderLongClick = { folder ->
                HiddenFoldersDialogHelper.showHideConfirm(
                    context = this,
                    folder = folder,
                    repository = repository,
                    scope = lifecycleScope,
                    onTogglePin = {
                        if (folder.isPinned) {
                            settingsManager.unpinFolder(folder.bucketId)
                        } else if (!settingsManager.pinFolder(folder.bucketId)) {
                            AlertDialog.Builder(this)
                                .setTitle(R.string.folder_options_title)
                                .setMessage(R.string.cannot_pin_hidden_message)
                                .setPositiveButton(R.string.close, null)
                                .show()
                        }
                        if (hasVideoPermission()) {
                            needsRefresh = false
                            loadFolders()
                        }
                    }
                ) {
                    if (settingsManager.isFolderPinned(folder.bucketId)) {
                        AlertDialog.Builder(this)
                            .setTitle(R.string.cannot_hide_pinned_title)
                            .setMessage(R.string.cannot_hide_pinned_message)
                            .setPositiveButton(R.string.close, null)
                            .show()
                    } else {
                        settingsManager.hideFolder(folder.bucketId, folder.bucketName)
                        if (hasVideoPermission()) {
                            needsRefresh = false
                            loadFolders()
                        }
                    }
                }
            }
        )

        rvFolders.layoutManager = LinearLayoutManager(this)
        rvFolders.adapter = folderAdapter

        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            SettingsDialogHelper.show(this, settingsManager, onWatchedReset = { if (hasVideoPermission()) { needsRefresh = false; loadFolders() } }, onFolderSortChanged = { if (hasVideoPermission()) { needsRefresh = false; loadFolders() } }) { sortChanged, _, _, _ ->
                if (sortChanged && hasVideoPermission()) {
                    needsRefresh = false
                    loadFolders()
                }
            }
        }

        btnPermissionAction.setOnClickListener {
            requestVideoPermission()
        }

        AbsenceNotificationHelper.recordOpenAndScheduleNext(this)

        checkAndLoad()
    }

    override fun onDestroy() {
        if (::mediaObserver.isInitialized) {
            mediaObserver.unregister()
        }
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            VideoRepository.clearThumbnailCache()
        }
    }

    override fun onResume() {
        super.onResume()
        AbsenceNotificationHelper.recordOpenAndScheduleNext(this)
        if (!hasVideoPermission()) return
        val currentWatchedCount = watchedManager.getWatchedSet().size
        val currentLikedCount = watchedManager.getLikedSet().size
        if (needsRefresh || mediaStoreDirty ||
            (lastWatchedCount >= 0 && currentWatchedCount != lastWatchedCount) ||
            (lastLikedCount >= 0 && currentLikedCount != lastLikedCount)
        ) {
            needsRefresh = false
            loadFolders()
        }
    }

    private fun requiredPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    private fun maybeRequestNotificationPermission() {
        if (askedNotificationPermissionThisSession) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !AbsenceNotificationHelper.canPostNotifications(this)
        ) {
            askedNotificationPermissionThisSession = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun hasVideoPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, requiredPermission()) == PackageManager.PERMISSION_GRANTED

    private fun checkAndLoad() {
        if (hasVideoPermission()) {
            needsRefresh = false
            loadFolders()
        } else if (settingsManager.permissionDenialCount >= 2) {
            showPermissionEmptyState()
        } else {
            requestVideoPermission()
        }
    }

    private fun requestVideoPermission() {
        settingsManager.hasRequestedPermissionBefore = true
        permissionLauncher.launch(requiredPermission())
    }

    private fun showPermissionRationaleDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.permission_required_title)
            .setMessage(R.string.permission_required_message)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            }
            .setNegativeButton(R.string.cancel) { _, _ ->
                showPermissionEmptyState()
            }
            .show()
    }

    private fun showPermissionEmptyState() {
        rvFolders.visibility = View.GONE
        progressLoading.visibility = View.GONE
        emptyState.visibility = View.VISIBLE
        tvEmptyMessage.text = getString(R.string.permission_denied_message)
        btnPermissionAction.visibility = View.VISIBLE
    }

    private fun loadFolders() {
        mediaStoreDirty = false
        progressLoading.visibility = View.VISIBLE
        emptyState.visibility = View.GONE
        btnPermissionAction.visibility = View.GONE

        val sortOrder = settingsManager.sortOrder
        lifecycleScope.launch {
            val excludedIds = settingsManager.getHiddenFolders().keys
            val videos = repository.loadAllVideos(sortOrder, excludedIds)
            val watched = watchedManager.getWatchedSet()
            val liked = watchedManager.getLikedSet()
            lastWatchedCount = watched.size
            lastLikedCount = liked.size
            val folderSortOrder = settingsManager.folderSortOrder
            val pinnedIds = settingsManager.getPinnedBucketIds()
            val folders = repository.groupIntoFolders(videos, watched, sortOrder, liked, folderSortOrder, excludedIds, pinnedIds)
            maybeRequestNotificationPermission()

            progressLoading.visibility = View.GONE
            if (folders.isEmpty()) {
                rvFolders.visibility = View.GONE
                emptyState.visibility = View.VISIBLE
                tvEmptyMessage.text = getString(R.string.empty_videos)
                btnPermissionAction.visibility = View.GONE
            } else {
                emptyState.visibility = View.GONE
                rvFolders.visibility = View.VISIBLE
                folderAdapter.submitList(folders, sortOrder)
            }
        }
    }
}
