package com.example.status

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.example.R
import com.example.StatusSaverActivity
import com.example.StatusViewerActivity
import com.example.data.ProfilePreferences
import com.example.databinding.FragmentStatusMediaBinding
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class StatusTabMode {
    IMAGES,
    VIDEOS,
    SAVED
}

class StatusMediaFragment : Fragment() {

    private var _binding: FragmentStatusMediaBinding? = null
    private val binding get() = _binding!!

    private lateinit var profilePreferences: ProfilePreferences
    private lateinit var mediaAdapter: StatusMediaAdapter
    private var loadJob: Job? = null
    private var tabMode: StatusTabMode = StatusTabMode.IMAGES
    private var pendingSaveItem: StatusMediaItem? = null

    private val requestLegacyWritePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val item = pendingSaveItem
        pendingSaveItem = null
        if (granted && item != null) {
            performSaveMediaItem(item)
        } else if (!granted) {
            context?.let {
                Toast.makeText(
                    it,
                    getString(R.string.storage_permission_save_denied),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val modeName = arguments?.getString(ARG_TAB_MODE)
        tabMode = StatusTabMode.entries.firstOrNull { it.name == modeName } ?: StatusTabMode.IMAGES
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStatusMediaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        profilePreferences = ProfilePreferences(requireContext())

        mediaAdapter = StatusMediaAdapter(
            onItemClick = { item -> openInAppViewer(item) },
            onDownloadClick = { item -> saveMediaItem(item) },
            onShareClick = { item -> shareMediaItem(item) },
            onDeleteClick = { item -> confirmDeleteSavedItem(item) }
        )

        binding.rvStatusMedia.apply {
            layoutManager = GridLayoutManager(requireContext(), 2)
            adapter = mediaAdapter
            setHasFixedSize(false)
        }

        binding.swipeRefresh.setColorSchemeColors(
            ContextCompat.getColor(requireContext(), R.color.emerald_deep),
            ContextCompat.getColor(requireContext(), R.color.teal_electric)
        )
        binding.swipeRefresh.setOnRefreshListener {
            reloadMedia(fromSwipe = true)
        }

        binding.tvEmptyMessage.setText(
            when (tabMode) {
                StatusTabMode.IMAGES -> R.string.status_empty_images
                StatusTabMode.VIDEOS -> R.string.status_empty_videos
                StatusTabMode.SAVED -> R.string.status_empty_saved
            }
        )

        binding.btnEmptyRefresh.setOnClickListener {
            reloadMedia(fromSwipe = false)
        }
    }

    override fun onResume() {
        super.onResume()
        mediaAdapter.syncSavedIds(StatusRepository.getSessionSavedIds())
        reloadMedia(fromSwipe = false)
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        _binding = null
        super.onDestroyView()
    }

    fun reloadMedia(fromSwipe: Boolean = false) {
        if (!isAdded || _binding == null) return
        val ctx = requireContext()

        if (tabMode != StatusTabMode.SAVED) {
            val uriString = profilePreferences.getStatusFolderUri()
            if (!StatusRepository.hasValidPersistedPermission(ctx, uriString)) {
                binding.swipeRefresh.isRefreshing = false
                mediaAdapter.submitList(emptyList())
                binding.progressLoading.visibility = View.GONE
                binding.rvStatusMedia.visibility = View.GONE
                binding.tvEmptyMessage.setText(R.string.status_perm_needed_tab)
                binding.llEmptyState.visibility = View.VISIBLE
                return
            } else {
                binding.tvEmptyMessage.setText(
                    if (tabMode == StatusTabMode.VIDEOS) R.string.status_empty_videos
                    else R.string.status_empty_images
                )
            }
        }

        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            if (!fromSwipe) {
                binding.progressLoading.visibility = View.VISIBLE
            }
            val items = when (tabMode) {
                StatusTabMode.SAVED -> StatusRepository.loadSavedStatuses(ctx)
                StatusTabMode.IMAGES -> {
                    val treeUri = Uri.parse(profilePreferences.getStatusFolderUri())
                    StatusRepository.loadStatuses(ctx, treeUri, videosOnly = false)
                }
                StatusTabMode.VIDEOS -> {
                    val treeUri = Uri.parse(profilePreferences.getStatusFolderUri())
                    StatusRepository.loadStatuses(ctx, treeUri, videosOnly = true)
                }
            }
            if (!isAdded || _binding == null) return@launch

            binding.progressLoading.visibility = View.GONE
            binding.swipeRefresh.isRefreshing = false
            mediaAdapter.submitList(items)

            if (items.isEmpty()) {
                binding.rvStatusMedia.visibility = View.GONE
                binding.llEmptyState.visibility = View.VISIBLE
            } else {
                binding.llEmptyState.visibility = View.GONE
                binding.rvStatusMedia.visibility = View.VISIBLE
            }
        }
    }

    private fun saveMediaItem(item: StatusMediaItem) {
        val ctx = context ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingSaveItem = item
            requestLegacyWritePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        performSaveMediaItem(item)
    }

    private fun performSaveMediaItem(item: StatusMediaItem) {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = StatusRepository.saveMediaToGallery(ctx, item)
            if (!isAdded || _binding == null) return@launch
            if (saved) {
                mediaAdapter.markSaved(item.documentId)
                val hostActivity = activity
                UnityAdsManager.showAdThenConfirm(hostActivity) {
                    (hostActivity as? StatusSaverActivity)?.onStatusSavedToGallery()
                }
            } else {
                Toast.makeText(ctx, getString(R.string.status_save_failed), Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    private fun confirmDeleteSavedItem(item: StatusMediaItem) {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.status_delete_title)
            .setMessage(R.string.status_delete_message)
            .setNegativeButton(R.string.rate_dialog_later, null)
            .setPositiveButton(R.string.status_delete_confirm) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val deleted = StatusRepository.deleteSavedMedia(ctx, item)
                    if (!isAdded || _binding == null) return@launch
                    if (deleted) {
                        Toast.makeText(
                            ctx,
                            getString(R.string.status_deleted_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                        reloadMedia(fromSwipe = false)
                    } else {
                        Toast.makeText(
                            ctx,
                            getString(R.string.status_delete_failed),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .show()
    }

    private fun openInAppViewer(item: StatusMediaItem) {
        val viewerIntent = Intent(requireContext(), StatusViewerActivity::class.java).apply {
            putExtra(StatusViewerActivity.EXTRA_DOC_ID, item.documentId)
            putExtra(StatusViewerActivity.EXTRA_MEDIA_URI, item.uri.toString())
            putExtra(StatusViewerActivity.EXTRA_DISPLAY_NAME, item.displayName)
            putExtra(StatusViewerActivity.EXTRA_MIME_TYPE, item.mimeType)
            putExtra(StatusViewerActivity.EXTRA_IS_VIDEO, item.isVideo)
            putExtra(StatusViewerActivity.EXTRA_IS_SAVED_ITEM, item.isSavedItem)
        }
        startActivity(viewerIntent)
    }

    private fun shareMediaItem(item: StatusMediaItem) {
        WhatsAppHelper.shareUri(
            requireContext(),
            item.uri,
            item.mimeType,
            getString(R.string.status_share_chooser)
        )
    }

    companion object {
        private const val ARG_TAB_MODE = "arg_tab_mode"

        fun newInstance(mode: StatusTabMode): StatusMediaFragment {
            return StatusMediaFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_TAB_MODE, mode.name)
                }
            }
        }
    }
}
