package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.example.databinding.ActivityVideoSplitterBinding
import com.example.status.StatusRepository
import com.example.tools.SplitVideoClip
import com.example.tools.VideoClipAdapter
import com.example.tools.VideoMetadataInfo
import com.example.tools.VideoSplitterHelper
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.applyForwardSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import kotlinx.coroutines.launch

class VideoSplitterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityVideoSplitterBinding
    private lateinit var clipAdapter: VideoClipAdapter

    private var selectedUri: Uri? = null
    private var selectedInfo: VideoMetadataInfo? = null
    private var generatedClips: List<SplitVideoClip> = emptyList()
    private var pendingSingleSaveClip: SplitVideoClip? = null
    private var pendingSaveAll: Boolean = false

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onVideoPicked(uri)
        }
    }

    private val previewClipLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.getIntArrayExtra(ClipPreviewActivity.EXTRA_SAVED_PARTS)?.let { parts ->
                clipAdapter.markSavedParts(parts)
            }
        }
    }

    private val requestLegacyWritePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val singleClip = pendingSingleSaveClip
        val saveAll = pendingSaveAll
        pendingSingleSaveClip = null
        pendingSaveAll = false
        if (!granted) {
            Toast.makeText(
                this,
                getString(R.string.storage_permission_save_denied),
                Toast.LENGTH_LONG
            ).show()
            return@registerForActivityResult
        }
        when {
            saveAll -> performSaveAllClips()
            singleClip != null -> performSaveClipToGallery(singleClip)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityVideoSplitterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()
        setupRecycler()
        setupListeners()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.splitterScroll.paddingTop
        val baseBottom = binding.splitterScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.splitterRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.splitterScroll.updatePadding(
                left = bars.left,
                top = bars.top + baseTop,
                right = bars.right,
                bottom = bars.bottom + baseBottom
            )
            insets
        }
    }

    private fun setupRecycler() {
        clipAdapter = VideoClipAdapter(
            onPreviewClick = { clip -> openClipPreview(clip) },
            onSaveClick = { clip -> saveClipToGallery(clip) },
            onShareClick = { clip -> shareClipToWhatsApp(clip) }
        )
        binding.rvSplitClips.apply {
            layoutManager = LinearLayoutManager(this@VideoSplitterActivity)
            adapter = clipAdapter
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnPickVideo.setOnClickListener {
            pickVideoLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            )
        }

        binding.btnSplitVideo.setOnClickListener {
            startSplitting()
        }

        binding.btnSaveAllClips.setOnClickListener {
            saveAllClips()
        }
    }

    private fun onVideoPicked(uri: Uri) {
        selectedUri = uri
        binding.llClipsOutputSection.visibility = View.GONE
        generatedClips = emptyList()
        clipAdapter.resetSavedState()
        clipAdapter.submitList(emptyList())

        lifecycleScope.launch {
            val info = VideoSplitterHelper.inspectVideo(this@VideoSplitterActivity, uri)
            if (info == null) {
                Toast.makeText(
                    this@VideoSplitterActivity,
                    getString(R.string.splitter_error),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            selectedInfo = info
            binding.llSelectedVideoInfo.visibility = View.VISIBLE
            Glide.with(this@VideoSplitterActivity)
                .load(uri)
                .centerCrop()
                .into(binding.ivSelectedThumb)

            binding.tvSelectedVideoDetails.text = getString(
                R.string.splitter_selected_info,
                info.displayName,
                VideoSplitterHelper.formatDuration(info.durationMs),
                info.estimatedClipCount
            )
            binding.btnSplitVideo.visibility = View.VISIBLE

            if (info.durationMs <= 30_500L) {
                Toast.makeText(
                    this@VideoSplitterActivity,
                    getString(R.string.splitter_too_short),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun startSplitting() {
        val uri = selectedUri ?: return
        val info = selectedInfo ?: return

        binding.btnSplitVideo.isEnabled = false
        binding.btnPickVideo.isEnabled = false
        binding.llProcessing.visibility = View.VISIBLE

        lifecycleScope.launch {
            val clips = VideoSplitterHelper.splitVideoInto30SecClips(
                this@VideoSplitterActivity,
                uri,
                info.rotationDegrees
            )
            binding.btnSplitVideo.isEnabled = true
            binding.btnPickVideo.isEnabled = true
            binding.llProcessing.visibility = View.GONE

            if (clips.isEmpty()) {
                Toast.makeText(
                    this@VideoSplitterActivity,
                    getString(R.string.splitter_error),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            clipAdapter.resetSavedState()
            generatedClips = clips
            clipAdapter.submitList(clips)
            binding.tvClipsSummary.text = getString(R.string.splitter_done_format, clips.size)
            binding.llClipsOutputSection.visibility = View.VISIBLE
        }
    }

    private fun saveClipToGallery(clip: SplitVideoClip) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingSingleSaveClip = clip
            pendingSaveAll = false
            requestLegacyWritePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        performSaveClipToGallery(clip)
    }

    private fun performSaveClipToGallery(clip: SplitVideoClip) {
        lifecycleScope.launch {
            val saved = StatusRepository.saveLocalFileToGallery(
                context = this@VideoSplitterActivity,
                file = clip.file,
                mimeType = "video/mp4",
                isVideo = true,
                customDisplayName = clip.file.name
            )
            if (saved) {
                clipAdapter.markSaved(clip.partNumber)
                UnityAdsManager.showAdThenConfirm(this@VideoSplitterActivity) {
                    Toast.makeText(
                        this@VideoSplitterActivity,
                        getString(R.string.status_saved_gallery_banner),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                Toast.makeText(
                    this@VideoSplitterActivity,
                    getString(R.string.status_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun saveAllClips() {
        if (generatedClips.isEmpty()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingSingleSaveClip = null
            pendingSaveAll = true
            requestLegacyWritePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        performSaveAllClips()
    }

    private fun performSaveAllClips() {
        if (generatedClips.isEmpty()) return
        binding.btnSaveAllClips.isEnabled = false
        lifecycleScope.launch {
            var count = 0
            generatedClips.forEach { clip ->
                val saved = StatusRepository.saveLocalFileToGallery(
                    context = this@VideoSplitterActivity,
                    file = clip.file,
                    mimeType = "video/mp4",
                    isVideo = true,
                    customDisplayName = clip.file.name
                )
                if (saved) {
                    count++
                    clipAdapter.markSaved(clip.partNumber)
                }
            }
            binding.btnSaveAllClips.isEnabled = true
            if (count > 0) {
                UnityAdsManager.showAdThenConfirm(this@VideoSplitterActivity) {
                    Toast.makeText(
                        this@VideoSplitterActivity,
                        getString(R.string.splitter_saved_all_toast, count),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                Toast.makeText(
                    this@VideoSplitterActivity,
                    getString(R.string.status_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun openClipPreview(clip: SplitVideoClip) {
        if (generatedClips.isEmpty() || !clip.file.exists() || clip.file.length() <= 0L) {
            Toast.makeText(this, getString(R.string.splitter_preview_missing), Toast.LENGTH_SHORT).show()
            return
        }
        val initialIndex = generatedClips.indexOfFirst { it.partNumber == clip.partNumber }
            .coerceAtLeast(0)
        val intent = Intent(this, ClipPreviewActivity::class.java).apply {
            putStringArrayListExtra(
                ClipPreviewActivity.EXTRA_CLIP_PATHS,
                ArrayList(generatedClips.map { it.file.absolutePath })
            )
            putExtra(
                ClipPreviewActivity.EXTRA_CLIP_DURATIONS,
                generatedClips.map { it.durationMs }.toLongArray()
            )
            putExtra(
                ClipPreviewActivity.EXTRA_CLIP_PARTS,
                generatedClips.map { it.partNumber }.toIntArray()
            )
            putExtra(ClipPreviewActivity.EXTRA_INITIAL_INDEX, initialIndex)
            putExtra(ClipPreviewActivity.EXTRA_SAVED_PARTS, clipAdapter.getSavedParts())
        }
        previewClipLauncher.launch(intent)
        applyForwardSlideTransitionLegacy()
    }

    private fun shareClipToWhatsApp(clip: SplitVideoClip) {
        val uri = WhatsAppHelper.getShareableUri(this, clip.file)
        WhatsAppHelper.shareUriToWhatsApp(
            this,
            uri,
            "video/mp4",
            getString(R.string.status_share_chooser)
        )
    }
}
