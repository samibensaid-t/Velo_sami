package com.example.velisami

import android.app.AlertDialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.SeekBar
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton

object SettingsDialogHelper {

    fun show(
        context: Context,
        settingsManager: SettingsManager,
        onWatchedReset: () -> Unit = {},
        onFolderSortChanged: (() -> Unit)? = null,
        onApplied: (sortChanged: Boolean, displayChanged: Boolean, loopChanged: Boolean, overlayChanged: Boolean) -> Unit
    ) {
        val inflateRoot = FrameLayout(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_settings, inflateRoot, false)

        // Collapsible sections
        val headerFolder = view.findViewById<LinearLayout>(R.id.headerFolderSettings)
        val contentFolder = view.findViewById<LinearLayout>(R.id.contentFolderSettings)
        val tvFolderArrow = view.findViewById<TextView>(R.id.tvFolderArrow)

        val headerVideo = view.findViewById<LinearLayout>(R.id.headerVideoSettings)
        val contentVideo = view.findViewById<LinearLayout>(R.id.contentVideoSettings)
        val tvVideoArrow = view.findViewById<TextView>(R.id.tvVideoArrow)

        // Controls
        val rowSortOrder = view.findViewById<LinearLayout>(R.id.rowSortOrder)
        val rowFolderSortOrder = view.findViewById<LinearLayout>(R.id.rowFolderSortOrder)
        val tvSelectedFolderSort = view.findViewById<TextView>(R.id.tvSelectedFolderSort)
        val tvSelectedSort = view.findViewById<TextView>(R.id.tvSelectedSort)
        val prevFolderSort = settingsManager.folderSortOrder
        val folderSortOptions = listOf(
            FolderSortOrder.NAME_ASC to context.getString(R.string.folder_sort_name_asc),
            FolderSortOrder.NAME_DESC to context.getString(R.string.folder_sort_name_desc),
            FolderSortOrder.LATEST_VIDEO_DESC to context.getString(R.string.folder_sort_latest_desc),
            FolderSortOrder.LATEST_VIDEO_ASC to context.getString(R.string.folder_sort_latest_asc),
            FolderSortOrder.OLDEST_VIDEO_ASC to context.getString(R.string.folder_sort_oldest_asc),
            FolderSortOrder.OLDEST_VIDEO_DESC to context.getString(R.string.folder_sort_oldest_desc),
            FolderSortOrder.VIDEO_COUNT_DESC to context.getString(R.string.folder_sort_count_desc),
            FolderSortOrder.VIDEO_COUNT_ASC to context.getString(R.string.folder_sort_count_asc)
        )
        var selectedFolderSort = prevFolderSort
        tvSelectedFolderSort.text = folderSortOptions.firstOrNull { it.first == selectedFolderSort }?.second
            ?: folderSortOptions[2].second
        rowFolderSortOrder.setOnClickListener {
            val labels = folderSortOptions.map { it.second }.toTypedArray()
            val idx = folderSortOptions.indexOfFirst { it.first == selectedFolderSort }.coerceAtLeast(0)
            AlertDialog.Builder(context)
                .setTitle(R.string.folder_sort_order_title)
                .setSingleChoiceItems(labels, idx) { dlg, which ->
                    selectedFolderSort = folderSortOptions[which].first
                    tvSelectedFolderSort.text = folderSortOptions[which].second
                    dlg.dismiss()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        val cbAbsenceNotifEnabled = view.findViewById<android.widget.CompoundButton>(R.id.cbAbsenceNotifEnabled)
        val cbContinueWatching = view.findViewById<android.widget.CompoundButton>(R.id.cbContinueWatching)
        val seekGridColumns = view.findViewById<SeekBar>(R.id.seekSettingsGridColumns)
        val tvGridColumnsValue = view.findViewById<TextView>(R.id.tvSettingsGridColumnsValue)
        val prevGridCols = settingsManager.folderGridColumns.coerceIn(2, 10)
        var selectedGridCols = prevGridCols
        seekGridColumns.progress = selectedGridCols - 2
        tvGridColumnsValue.text = selectedGridCols.toString()
        seekGridColumns.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                selectedGridCols = (progress + 2).coerceIn(2, 10)
                tvGridColumnsValue.text = selectedGridCols.toString()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        val btnManageHiddenFolders = view.findViewById<MaterialButton>(R.id.btnManageHiddenFolders)
        val cbLoopFolderForward = view.findViewById<android.widget.CompoundButton>(R.id.cbLoopFolderForward)
        val cbLoopFolderBackward = view.findViewById<android.widget.CompoundButton>(R.id.cbLoopFolderBackward)
        val rowInactivityLimit = view.findViewById<LinearLayout>(R.id.rowInactivityLimit)
        val tvSelectedInactivity = view.findViewById<TextView>(R.id.tvSelectedInactivity)
        val switchDarkMode = view.findViewById<android.widget.CompoundButton>(R.id.switchDarkMode)
        val btnResetWatched = view.findViewById<MaterialButton>(R.id.btnResetWatched)

        val rgDisplayMode = view.findViewById<RadioGroup>(R.id.rgDisplayMode)
        val cbLoop = view.findViewById<android.widget.CompoundButton>(R.id.cbLoop)
        val cbOverlayInfo = view.findViewById<android.widget.CompoundButton>(R.id.cbOverlayInfo)
        val cbShowWatchedDot = view.findViewById<android.widget.CompoundButton>(R.id.cbShowWatchedDotInPlayer)

        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancel)
        val btnApply = view.findViewById<MaterialButton>(R.id.btnApply)

        // Saved values
        val prevSort = settingsManager.sortOrder
        val prevDisplay = settingsManager.displayMode
        val prevLoop = settingsManager.loopEnabled
        val prevOverlay = settingsManager.showOverlayInfo
        val prevShowDot = settingsManager.showWatchedDotInPlayer
        val prevLoopForward = settingsManager.loopFolderForward
        val prevLoopBackward = settingsManager.loopFolderBackward
        val prevInactivity = settingsManager.inactivityLimitMinutes
        val prevDarkMode = settingsManager.darkModeEnabled

        // Sort order popup list
        val sortOptions = listOf(
            SortOrder.DATE_ADDED_DESC to context.getString(R.string.sort_date_added_desc),
            SortOrder.DATE_ADDED_ASC to context.getString(R.string.sort_date_added_asc),
            SortOrder.DATE_MODIFIED_DESC to context.getString(R.string.sort_date_modified_desc),
            SortOrder.DATE_MODIFIED_ASC to context.getString(R.string.sort_date_modified_asc),
            SortOrder.NAME_ASC to context.getString(R.string.sort_name_asc),
            SortOrder.DURATION_DESC to context.getString(R.string.sort_duration_desc),
            SortOrder.SIZE_DESC to context.getString(R.string.sort_size_desc),
            SortOrder.SHUFFLE to context.getString(R.string.sort_shuffle)
        )
        var selectedSort = prevSort
        tvSelectedSort.text = sortOptions.firstOrNull { it.first == selectedSort }?.second
            ?: sortOptions.first().second

        rowSortOrder.setOnClickListener {
            val labels = sortOptions.map { it.second }.toTypedArray()
            val checkedIndex = sortOptions.indexOfFirst { it.first == selectedSort }.coerceAtLeast(0)
            AlertDialog.Builder(context)
                .setTitle(R.string.sort_section_title)
                .setSingleChoiceItems(labels, checkedIndex) { sortDlg, which ->
                    selectedSort = sortOptions[which].first
                    tvSelectedSort.text = sortOptions[which].second
                    sortDlg.dismiss()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        // Toggle helpers (collapsed by default)
        fun toggleSection(content: View, arrow: TextView) {
            val expand = content.visibility != View.VISIBLE
            content.visibility = if (expand) View.VISIBLE else View.GONE
            arrow.animate().rotation(if (expand) 180f else 0f).setDuration(180L).start()
        }

        headerFolder.setOnClickListener { toggleSection(contentFolder, tvFolderArrow) }
        headerVideo.setOnClickListener { toggleSection(contentVideo, tvVideoArrow) }

        // Initialize current states
        rgDisplayMode.check(
            if (prevDisplay == DisplayMode.COVER) R.id.rbModeCover else R.id.rbModeFit
        )
        cbLoop.isChecked = prevLoop
        cbOverlayInfo.isChecked = prevOverlay
        cbShowWatchedDot.isChecked = prevShowDot
        val inactivityOptions = listOf(0, 15, 30, 45, 60, 90)
        fun formatInactivity(mins: Int): String =
            if (mins <= 0) context.getString(R.string.inactivity_off)
            else context.getString(R.string.inactivity_minutes, mins)

        var selectedInactivity = prevInactivity
        tvSelectedInactivity.text = formatInactivity(selectedInactivity)
        rowInactivityLimit.setOnClickListener {
            val labels = inactivityOptions.map { formatInactivity(it) }.toTypedArray()
            val idx = inactivityOptions.indexOf(selectedInactivity).coerceAtLeast(0)
            AlertDialog.Builder(context)
                .setTitle(R.string.inactivity_limit_title)
                .setSingleChoiceItems(labels, idx) { dlg, which ->
                    selectedInactivity = inactivityOptions[which]
                    tvSelectedInactivity.text = formatInactivity(selectedInactivity)
                    dlg.dismiss()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        cbAbsenceNotifEnabled.isChecked = settingsManager.absenceNotifEnabled
        cbContinueWatching.isChecked = settingsManager.continueWatchingEnabled
        fun refreshHiddenBtnLabel() {
            val hiddenCount = settingsManager.getHiddenFolders().size
            btnManageHiddenFolders.text = if (hiddenCount > 0) {
                context.getString(R.string.manage_hidden_folders_count, hiddenCount)
            } else {
                context.getString(R.string.manage_hidden_folders)
            }
        }
        refreshHiddenBtnLabel()
        btnManageHiddenFolders.setOnClickListener {
            HiddenFoldersDialogHelper.showManageHidden(context, settingsManager) {
                refreshHiddenBtnLabel()
                onWatchedReset()
            }
        }
        cbLoopFolderForward.isChecked = prevLoopForward
        cbLoopFolderBackward.isChecked = prevLoopBackward
        switchDarkMode.isChecked = prevDarkMode

        val dialog = BottomSheetDialog(context).apply {
            setContentView(view)
        }

        btnResetWatched.setOnClickListener {
            AlertDialog.Builder(context)
                .setTitle(R.string.reset_watched_confirm_title)
                .setMessage(R.string.reset_watched_confirm_message)
                .setPositiveButton(R.string.reset) { _, _ ->
                    WatchedManager(context).clearWatched()
                    Toast.makeText(context, R.string.watched_reset_done, Toast.LENGTH_SHORT).show()
                    onWatchedReset()
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        btnCancel.setOnClickListener { dialog.dismiss() }

        btnApply.setOnClickListener {
            val newDisplay = if (rgDisplayMode.checkedRadioButtonId == R.id.rbModeCover) {
                DisplayMode.COVER
            } else {
                DisplayMode.FIT
            }
            val newLoop = cbLoop.isChecked
            val newOverlay = cbOverlayInfo.isChecked
            val newShowDot = cbShowWatchedDot.isChecked
            val newDarkMode = switchDarkMode.isChecked

            val folderSortChanged = selectedFolderSort != prevFolderSort
            settingsManager.folderSortOrder = selectedFolderSort
            settingsManager.sortOrder = selectedSort
            settingsManager.displayMode = newDisplay
            settingsManager.loopEnabled = newLoop
            settingsManager.showOverlayInfo = newOverlay
            settingsManager.showWatchedDotInPlayer = newShowDot
            val gridColsChanged = selectedGridCols != prevGridCols
            settingsManager.folderGridColumns = selectedGridCols
            settingsManager.absenceNotifEnabled = cbAbsenceNotifEnabled.isChecked
            settingsManager.continueWatchingEnabled = cbContinueWatching.isChecked
            AbsenceNotificationHelper.recordOpenAndScheduleNext(context)
            if (selectedSort == SortOrder.SHUFFLE && selectedSort != prevSort) {
                VideoRepository.resetShuffleSeeds()
            }
            settingsManager.loopFolderForward = cbLoopFolderForward.isChecked
            settingsManager.loopFolderBackward = cbLoopFolderBackward.isChecked
            settingsManager.inactivityLimitMinutes = selectedInactivity
            settingsManager.darkModeEnabled = newDarkMode

            if (newDarkMode != prevDarkMode) {
                settingsManager.applyTheme()
            }

            if (gridColsChanged) onWatchedReset()
            if (folderSortChanged) onFolderSortChanged?.invoke()
            onApplied(
                selectedSort != prevSort,
                newDisplay != prevDisplay,
                newLoop != prevLoop,
                (newOverlay != prevOverlay) || (newShowDot != prevShowDot)
            )
            dialog.dismiss()
        }

        dialog.show()
    }
}
