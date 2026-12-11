package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import com.example.databinding.ActivityClipPreviewBinding
import com.example.status.StatusRepository
import com.example.tools.VideoSplitterHelper
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import kotlinx.coroutines.launch
import java.io.File

class ClipPreviewActivity : AppCompatActivity() {

    private data class PreviewClip(
        val partNumber: Int,
        val file: File,
        val durationMs: Long
    )

    private lateinit var binding: ActivityClipPreviewBinding
    private lateinit var mediaController: MediaController

    private val clips = mutableListOf<PreviewClip>()
    private val savedParts = mutableSetOf<Int>()
    private var currentIndex: Int = 0
    private var resumePositionMs: Int = 0
    private var isPrepared: Boolean = false
    private var hasPlaybackError: Boolean = false
    private var isSaving: Boolean = false

    private val requestLegacyWritePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            performSaveCurrentClip()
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
        binding = ActivityClipPreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (!parseClipExtras()) {
            Toast.makeText(this, getString(R.string.splitter_preview_missing), Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        if (savedInstanceState != null) {
            currentIndex = savedInstanceState.getInt(STATE_INDEX, currentIndex)
                .coerceIn(0, clips.lastIndex)
            resumePositionMs = savedInstanceState.getInt(STATE_POSITION, 0)
            savedInstanceState.getIntArray(STATE_SAVED_PARTS)?.forEach { savedParts.add(it) }
        }

        mediaController = MediaController(this).apply {
            setAnchorView(binding.videoContainer)
        }
        binding.videoClipPreview.setMediaController(mediaController)

        applyEdgeToEdgeInsets()
        setupControls()
        loadClipAt(currentIndex, resetPosition = (resumePositionMs == 0))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_INDEX, currentIndex)
        outState.putInt(STATE_POSITION, resumePositionMs)
        outState.putIntArray(STATE_SAVED_PARTS, savedParts.toIntArray())
    }

    override fun onPause() {
        super.onPause()
        if (isPrepared && !hasPlaybackError && binding.videoClipPreview.isPlaying) {
            resumePositionMs = binding.videoClipPreview.currentPosition
            binding.videoClipPreview.pause()
        }
    }

    override fun onResume() {
        super.onResume()
        val clip = clips.getOrNull(currentIndex) ?: return
        if (isPrepared && !hasPlaybackError && clip.file.exists() && !binding.videoClipPreview.isPlaying) {
            if (resumePositionMs > 0) {
                binding.videoClipPreview.seekTo(resumePositionMs)
            }
            binding.videoClipPreview.start()
        }
    }

    override fun onDestroy() {
        try {
            binding.videoClipPreview.stopPlayback()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun finish() {
        setResult(
            RESULT_OK,
            Intent().putExtra(EXTRA_SAVED_PARTS, savedParts.toIntArray())
        )
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun parseClipExtras(): Boolean {
        val paths = intent.getStringArrayListExtra(EXTRA_CLIP_PATHS).orEmpty()
        val durations = intent.getLongArrayExtra(EXTRA_CLIP_DURATIONS) ?: LongArray(0)
        val parts = intent.getIntArrayExtra(EXTRA_CLIP_PARTS) ?: IntArray(0)
        if (paths.isEmpty() || paths.size != durations.size || paths.size != parts.size) {
            return false
        }
        for (i in paths.indices) {
            clips.add(PreviewClip(parts[i], File(paths[i]), durations[i]))
        }
        intent.getIntArrayExtra(EXTRA_SAVED_PARTS)?.forEach { savedParts.add(it) }
        currentIndex = intent.getIntExtra(EXTRA_INITIAL_INDEX, 0).coerceIn(0, clips.lastIndex)
        return true
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.llPreviewTopBar.paddingTop
        val baseBottom = binding.llPreviewBottomBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.clipPreviewRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.llPreviewTopBar.updatePadding(
                left = bars.left + 16,
                top = bars.top + baseTop,
                right = bars.right + 16
            )
            binding.llPreviewBottomBar.updatePadding(
                left = bars.left + 20,
                right = bars.right + 20,
                bottom = bars.bottom + baseBottom
            )
            insets
        }
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnPrevClip.setOnClickListener {
            if (currentIndex > 0) {
                currentIndex--
                loadClipAt(currentIndex, resetPosition = true)
            }
        }

        binding.btnNextClip.setOnClickListener {
            if (currentIndex < clips.lastIndex) {
                currentIndex++
                loadClipAt(currentIndex, resetPosition = true)
            }
        }

        binding.videoContainer.setOnClickListener {
            if (!hasPlaybackError) {
                try {
                    mediaController.show(3000)
                } catch (_: Exception) {
                }
            }
        }

        binding.btnPreviewShare.setOnClickListener {
            val clip = clips.getOrNull(currentIndex) ?: return@setOnClickListener
            if (!clip.file.exists() || clip.file.length() <= 0L) {
                Toast.makeText(this, getString(R.string.splitter_preview_missing), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val uri = WhatsAppHelper.getShareableUri(this, clip.file)
            WhatsAppHelper.shareUriToWhatsApp(
                this,
                uri,
                "video/mp4",
                getString(R.string.status_share_chooser)
            )
        }

        binding.btnPreviewSave.setOnClickListener {
            saveCurrentClip()
        }
    }

    private fun loadClipAt(index: Int, resetPosition: Boolean) {
        val clip = clips.getOrNull(index) ?: return
        if (resetPosition) {
            resumePositionMs = 0
        }
        isPrepared = false
        hasPlaybackError = false

        binding.tvClipPreviewTitle.text = getString(
            R.string.splitter_preview_title_format,
            clip.partNumber,
            clips.size
        )
        binding.tvClipPreviewDuration.text = VideoSplitterHelper.formatDuration(clip.durationMs)

        updateNavButtons()
        updateSaveButtonUi(clip)

        try {
            binding.videoClipPreview.stopPlayback()
        } catch (_: Exception) {
        }

        if (!clip.file.exists() || clip.file.length() <= 0L) {
            hasPlaybackError = true
            binding.pbClipLoading.visibility = View.GONE
            binding.tvClipPlaybackError.setText(R.string.splitter_preview_missing)
            binding.tvClipPlaybackError.visibility = View.VISIBLE
            return
        }

        binding.tvClipPlaybackError.visibility = View.GONE
        binding.pbClipLoading.visibility = View.VISIBLE

        binding.videoClipPreview.setOnPreparedListener { mp ->
            isPrepared = true
            hasPlaybackError = false
            binding.pbClipLoading.visibility = View.GONE
            binding.tvClipPlaybackError.visibility = View.GONE
            mp.isLooping = true
            if (resumePositionMs > 0) {
                binding.videoClipPreview.seekTo(resumePositionMs)
            }
            binding.videoClipPreview.start()
        }

        binding.videoClipPreview.setOnErrorListener { _, _, _ ->
            isPrepared = false
            hasPlaybackError = true
            binding.pbClipLoading.visibility = View.GONE
            binding.tvClipPlaybackError.setText(R.string.splitter_preview_error)
            binding.tvClipPlaybackError.visibility = View.VISIBLE
            true
        }

        binding.videoClipPreview.setVideoPath(clip.file.absolutePath)
    }

    private fun updateNavButtons() {
        val hasMulti = clips.size > 1
        binding.btnPrevClip.visibility = if (hasMulti) View.VISIBLE else View.GONE
        binding.btnNextClip.visibility = if (hasMulti) View.VISIBLE else View.GONE

        val canPrev = currentIndex > 0
        val canNext = currentIndex < clips.lastIndex
        binding.btnPrevClip.isEnabled = canPrev
        binding.btnPrevClip.alpha = if (canPrev) 1.0f else 0.35f
        binding.btnNextClip.isEnabled = canNext
        binding.btnNextClip.alpha = if (canNext) 1.0f else 0.35f
    }

    private fun updateSaveButtonUi(clip: PreviewClip) {
        val isSaved = savedParts.contains(clip.partNumber)
        binding.ivPreviewSaveIcon.setImageResource(
            if (isSaved) R.drawable.ic_check_done else R.drawable.ic_download
        )
        binding.tvPreviewSaveLabel.setText(
            if (isSaved) R.string.status_viewer_saved_btn else R.string.status_viewer_save_btn
        )
    }

    private fun saveCurrentClip() {
        val clip = clips.getOrNull(currentIndex) ?: return
        if (savedParts.contains(clip.partNumber)) {
            Toast.makeText(this, getString(R.string.status_already_saved_toast), Toast.LENGTH_SHORT).show()
            return
        }
        if (!clip.file.exists() || clip.file.length() <= 0L) {
            Toast.makeText(this, getString(R.string.splitter_preview_missing), Toast.LENGTH_SHORT).show()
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
        performSaveCurrentClip()
    }

    private fun performSaveCurrentClip() {
        val clip = clips.getOrNull(currentIndex) ?: return
        if (isSaving) return
        isSaving = true

        lifecycleScope.launch {
            val saved = StatusRepository.saveLocalFileToGallery(
                context = this@ClipPreviewActivity,
                file = clip.file,
                mimeType = "video/mp4",
                isVideo = true,
                customDisplayName = clip.file.name
            )
            isSaving = false
            if (saved) {
                savedParts.add(clip.partNumber)
                updateSaveButtonUi(clip)
                UnityAdsManager.showAdThenConfirm(this@ClipPreviewActivity) {
                    Toast.makeText(
                        this@ClipPreviewActivity,
                        getString(R.string.status_saved_gallery_banner),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                Toast.makeText(
                    this@ClipPreviewActivity,
                    getString(R.string.status_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    companion object {
        const val EXTRA_CLIP_PATHS = "extra_clip_paths"
        const val EXTRA_CLIP_DURATIONS = "extra_clip_durations"
        const val EXTRA_CLIP_PARTS = "extra_clip_parts"
        const val EXTRA_INITIAL_INDEX = "extra_initial_index"
        const val EXTRA_SAVED_PARTS = "extra_saved_parts"

        private const val STATE_INDEX = "state_clip_index"
        private const val STATE_POSITION = "state_clip_position"
        private const val STATE_SAVED_PARTS = "state_saved_parts"
    }
}
