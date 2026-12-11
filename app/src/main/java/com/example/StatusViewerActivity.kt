package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.MediaController
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.data.ProfilePreferences
import com.example.databinding.ActivityStatusViewerBinding
import com.example.status.StatusMediaItem
import com.example.status.StatusRepository
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class StatusViewerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStatusViewerBinding
    private lateinit var mediaItem: StatusMediaItem
    private var isAlreadySaved: Boolean = false

    private val requestLegacyWritePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            performSaveStatusMedia()
        } else {
            Toast.makeText(
                this,
                getString(R.string.storage_permission_save_denied),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityStatusViewerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val uriString = intent.getStringExtra(EXTRA_MEDIA_URI)
        if (uriString.isNullOrBlank()) {
            finish()
            return
        }

        mediaItem = StatusMediaItem(
            documentId = intent.getStringExtra(EXTRA_DOC_ID).orEmpty(),
            uri = Uri.parse(uriString),
            displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME).orEmpty(),
            mimeType = intent.getStringExtra(EXTRA_MIME_TYPE) ?: "image/jpeg",
            lastModified = 0L,
            isVideo = intent.getBooleanExtra(EXTRA_IS_VIDEO, false),
            isSavedItem = intent.getBooleanExtra(EXTRA_IS_SAVED_ITEM, false)
        )

        applyEdgeToEdgeInsets()
        bindMediaPreview()
        setupActions()
    }

    override fun onPause() {
        super.onPause()
        if (mediaItem.isVideo && binding.videoViewer.isPlaying) {
            binding.videoViewer.pause()
        }
    }

    override fun onDestroy() {
        try {
            binding.videoViewer.stopPlayback()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.llViewerTopBar.paddingTop
        val baseBottom = binding.llViewerBottomBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.viewerRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.llViewerTopBar.updatePadding(
                left = bars.left + 16,
                top = bars.top + baseTop,
                right = bars.right + 16
            )
            binding.llViewerBottomBar.updatePadding(
                bottom = bars.bottom + baseBottom
            )
            insets
        }
    }

    private fun bindMediaPreview() {
        binding.tvViewerTitle.text = mediaItem.displayName.ifBlank {
            getString(R.string.feature_status_saver_title)
        }

        if (mediaItem.isVideo) {
            binding.ivViewerImage.visibility = View.GONE
            binding.videoViewer.visibility = View.VISIBLE
            val controller = MediaController(this)
            controller.setAnchorView(binding.videoViewer)
            binding.videoViewer.setMediaController(controller)
            binding.videoViewer.setVideoURI(mediaItem.uri)
            binding.videoViewer.setOnPreparedListener { mp ->
                mp.isLooping = true
                binding.videoViewer.start()
            }
            binding.videoViewer.setOnErrorListener { _, _, _ ->
                Toast.makeText(this, getString(R.string.splitter_preview_error), Toast.LENGTH_SHORT).show()
                true
            }
        } else {
            binding.videoViewer.visibility = View.GONE
            binding.ivViewerImage.visibility = View.VISIBLE
            Glide.with(this)
                .load(mediaItem.uri)
                .fitCenter()
                .into(binding.ivViewerImage)
        }
    }

    private fun setupActions() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnViewerShare.setOnClickListener {
            WhatsAppHelper.shareUri(
                this,
                mediaItem.uri,
                mediaItem.mimeType,
                getString(R.string.status_share_chooser)
            )
        }

        if (mediaItem.isSavedItem) {
            binding.btnViewerPrimaryAction.setBackgroundResource(R.drawable.bg_fab_circle_red)
            binding.ivViewerActionIcon.setImageResource(R.drawable.ic_delete)
            binding.tvViewerActionLabel.setText(R.string.status_delete_confirm)
            binding.btnViewerPrimaryAction.setOnClickListener { confirmDeleteSaved() }
        } else {
            isAlreadySaved = StatusRepository.isSessionSaved(mediaItem.documentId)
            if (isAlreadySaved) {
                binding.ivViewerActionIcon.setImageResource(R.drawable.ic_check_done)
                binding.tvViewerActionLabel.setText(R.string.status_viewer_saved_btn)
            }
            binding.btnViewerPrimaryAction.setOnClickListener { saveStatusMedia() }
        }
    }

    private fun saveStatusMedia() {
        if (isAlreadySaved) {
            Toast.makeText(
                this,
                getString(R.string.status_already_saved_toast),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestLegacyWritePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        performSaveStatusMedia()
    }

    private fun performSaveStatusMedia() {
        lifecycleScope.launch {
            val saved = StatusRepository.saveMediaToGallery(this@StatusViewerActivity, mediaItem)
            if (saved) {
                isAlreadySaved = true
                ProfilePreferences(this@StatusViewerActivity).recordSuccessfulAction()
                binding.ivViewerActionIcon.setImageResource(R.drawable.ic_check_done)
                binding.tvViewerActionLabel.setText(R.string.status_viewer_saved_btn)
                UnityAdsManager.showAdThenConfirm(this@StatusViewerActivity) {
                    Toast.makeText(
                        this@StatusViewerActivity,
                        getString(R.string.status_saved_gallery_banner),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                Toast.makeText(
                    this@StatusViewerActivity,
                    getString(R.string.status_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun confirmDeleteSaved() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.status_delete_title)
            .setMessage(R.string.status_delete_message)
            .setNegativeButton(R.string.rate_dialog_later, null)
            .setPositiveButton(R.string.status_delete_confirm) { _, _ ->
                lifecycleScope.launch {
                    val deleted =
                        StatusRepository.deleteSavedMedia(this@StatusViewerActivity, mediaItem)
                    if (deleted) {
                        Toast.makeText(
                            this@StatusViewerActivity,
                            getString(R.string.status_deleted_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                        finish()
                    } else {
                        Toast.makeText(
                            this@StatusViewerActivity,
                            getString(R.string.status_delete_failed),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .show()
    }

    companion object {
        const val EXTRA_DOC_ID = "extra_doc_id"
        const val EXTRA_MEDIA_URI = "extra_media_uri"
        const val EXTRA_DISPLAY_NAME = "extra_display_name"
        const val EXTRA_MIME_TYPE = "extra_mime_type"
        const val EXTRA_IS_VIDEO = "extra_is_video"
        const val EXTRA_IS_SAVED_ITEM = "extra_is_saved_item"
    }
}
