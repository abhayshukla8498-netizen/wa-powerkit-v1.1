package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.data.ProfilePreferences
import com.example.databinding.ActivityImageCompressorBinding
import com.example.tools.CompressedImageResult
import com.example.tools.ImageCompressorHelper
import com.example.tools.ImageSourceMeta
import com.example.tools.ImageToPdfHelper
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class ImageCompressorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImageCompressorBinding
    private lateinit var profilePreferences: ProfilePreferences

    private var selectedUri: Uri? = null
    private var selectedMeta: ImageSourceMeta? = null
    private var latestResult: CompressedImageResult? = null
    private var isSaved: Boolean = false
    private var compressJob: Job? = null
    private var lastPickerLaunchMs: Long = 0L

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPhotoSelected(uri)
        }
    }

    private val requestLegacyWritePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            performSaveCompressed()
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
        binding = ActivityImageCompressorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)
        applyEdgeToEdgeInsets()
        setupListeners()
    }

    override fun onDestroy() {
        compressJob?.cancel()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.compressScroll.paddingTop
        val baseBottom = binding.compressScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.imageCompressorRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            val targetTop = bars.top + baseTop
            val targetBottom = bars.bottom + baseBottom
            if (binding.compressScroll.paddingLeft != bars.left ||
                binding.compressScroll.paddingTop != targetTop ||
                binding.compressScroll.paddingRight != bars.right ||
                binding.compressScroll.paddingBottom != targetBottom
            ) {
                binding.compressScroll.updatePadding(
                    left = bars.left,
                    top = targetTop,
                    right = bars.right,
                    bottom = targetBottom
                )
            }
            insets
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnPickPhoto.setOnClickListener { launchPhotoPicker() }
        binding.btnChangePhoto.setOnClickListener { launchPhotoPicker() }

        binding.chipGroupTargetSize.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            binding.llCustomSizeRow.visibility =
                if (id == R.id.chipTargetCustom) View.VISIBLE else View.GONE
            binding.tilCustomSize.error = null
            invalidateResult()
        }

        binding.etCustomSizeValue.doAfterTextChanged {
            binding.tilCustomSize.error = null
            invalidateResult()
        }

        binding.chipGroupUnit.setOnCheckedStateChangeListener { _, _ ->
            binding.tilCustomSize.error = null
            invalidateResult()
        }

        binding.btnCompressNow.setOnClickListener { compressSelectedPhoto() }
        binding.btnSaveCompressed.setOnClickListener { onSaveClicked() }
        binding.btnShareCompressed.setOnClickListener { shareCompressedPhoto() }
    }

    private fun launchPhotoPicker() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPickerLaunchMs < 500L) return
        lastPickerLaunchMs = now
        hideSoftKeyboard()
        pickPhotoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun hideSoftKeyboard() {
        currentFocus?.let { focused ->
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(focused.windowToken, 0)
            focused.clearFocus()
        }
    }

    private fun onPhotoSelected(uri: Uri) {
        selectedUri = uri
        selectedMeta = null
        invalidateResult()
        binding.btnPickPhoto.visibility = View.GONE
        binding.llSelectedPhotoSection.visibility = View.VISIBLE
        Glide.with(this)
            .load(uri)
            .centerCrop()
            .dontAnimate()
            .into(binding.ivSelectedPreview)

        lifecycleScope.launch {
            val meta = ImageCompressorHelper.inspectImage(this@ImageCompressorActivity, uri)
            if (selectedUri != uri) return@launch
            selectedMeta = meta
            if (meta != null) {
                binding.tvOriginalMeta.text = getString(
                    R.string.compress_original_info_format,
                    ImageToPdfHelper.formatFileSize(meta.originalSizeBytes),
                    meta.width,
                    meta.height
                )
            }
        }
    }

    private fun resolveTargetBytes(): Long? {
        return when (binding.chipGroupTargetSize.checkedChipId) {
            R.id.chipTarget50Kb -> 50L * 1024L
            R.id.chipTarget100Kb -> 100L * 1024L
            R.id.chipTarget200Kb -> 200L * 1024L
            R.id.chipTarget500Kb -> 500L * 1024L
            R.id.chipTarget1Mb -> 1024L * 1024L
            R.id.chipTargetCustom -> {
                val raw = binding.etCustomSizeValue.text?.toString()?.trim()?.toDoubleOrNull()
                if (raw == null || raw <= 0.0) {
                    binding.tilCustomSize.error = getString(R.string.compress_invalid_size_error)
                    binding.etCustomSizeValue.requestFocus()
                    return null
                }
                val bytes = if (binding.chipUnitMb.isChecked) {
                    (raw * 1024.0 * 1024.0).roundToLong()
                } else {
                    (raw * 1024.0).roundToLong()
                }
                if (bytes !in MIN_TARGET_BYTES..MAX_TARGET_BYTES) {
                    binding.tilCustomSize.error = getString(R.string.compress_invalid_size_error)
                    binding.etCustomSizeValue.requestFocus()
                    return null
                }
                bytes
            }
            else -> 100L * 1024L
        }
    }

    private fun compressSelectedPhoto() {
        val uri = selectedUri
        if (uri == null) {
            Toast.makeText(this, getString(R.string.compress_no_photo_error), Toast.LENGTH_SHORT).show()
            return
        }
        val targetBytes = resolveTargetBytes() ?: return
        hideSoftKeyboard()

        compressJob?.cancel()
        binding.btnCompressNow.isEnabled = false
        binding.btnCompressNow.alpha = 0.65f
        binding.llProcessing.visibility = View.VISIBLE
        binding.cardResult.visibility = View.GONE

        compressJob = lifecycleScope.launch {
            try {
                val origSize = selectedMeta?.originalSizeBytes ?: 0L
                val result = ImageCompressorHelper.compressImageToTarget(
                    context = this@ImageCompressorActivity,
                    uri = uri,
                    originalSizeBytes = origSize,
                    targetMaxBytes = targetBytes
                )
                if (result == null) {
                    Toast.makeText(
                        this@ImageCompressorActivity,
                        getString(R.string.compress_failed_error),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@launch
                }
                latestResult = result
                isSaved = false
                renderResult(result)
            } finally {
                binding.btnCompressNow.isEnabled = true
                binding.btnCompressNow.alpha = 1.0f
                binding.llProcessing.visibility = View.GONE
            }
        }
    }

    private fun renderResult(result: CompressedImageResult) {
        val origText = ImageToPdfHelper.formatFileSize(result.originalSizeBytes)
        val newText = ImageToPdfHelper.formatFileSize(result.compressedSizeBytes)
        val savedPct = if (result.originalSizeBytes > 0L) {
            max(
                0,
                (((result.originalSizeBytes - result.compressedSizeBytes).toDouble() /
                    result.originalSizeBytes.toDouble()) * 100.0).roundToInt()
            )
        } else 0

        binding.tvResultStats.text = getString(
            R.string.compress_result_stats_format,
            origText,
            newText,
            savedPct
        )
        binding.tvResultDims.text = getString(
            R.string.compress_result_dims_format,
            result.width,
            result.height,
            result.quality
        )
        binding.tvResultNote.text = if (result.hitTargetLimit) {
            getString(
                R.string.compress_result_target_note,
                ImageToPdfHelper.formatFileSize(result.targetBytes)
            )
        } else {
            getString(R.string.compress_result_min_note)
        }

        updateSaveButtonState()
        binding.cardResult.visibility = View.VISIBLE
    }

    private fun invalidateResult() {
        latestResult = null
        isSaved = false
        binding.cardResult.visibility = View.GONE
    }

    private fun updateSaveButtonState() {
        binding.ivSaveIcon.setImageResource(
            if (isSaved) R.drawable.ic_check_done else R.drawable.ic_download
        )
        binding.tvSaveLabel.setText(
            if (isSaved) R.string.compress_saved_btn else R.string.compress_save_btn
        )
    }

    private fun onSaveClicked() {
        if (latestResult == null) return
        if (isSaved) {
            Toast.makeText(this, getString(R.string.compress_saved_toast), Toast.LENGTH_SHORT).show()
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
        performSaveCompressed()
    }

    private fun performSaveCompressed() {
        val result = latestResult ?: return
        binding.btnSaveCompressed.isEnabled = false
        lifecycleScope.launch {
            try {
                val saved = ImageCompressorHelper.saveImageToGallery(
                    context = this@ImageCompressorActivity,
                    sourceFile = result.file,
                    mimeType = "image/jpeg",
                    filePrefix = "WAPowerKit_Compressed"
                )
                if (saved) {
                    isSaved = true
                    profilePreferences.recordSuccessfulAction()
                    updateSaveButtonState()
                    UnityAdsManager.showAdThenConfirm(this@ImageCompressorActivity) {
                        Toast.makeText(
                            this@ImageCompressorActivity,
                            getString(R.string.compress_saved_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(
                        this@ImageCompressorActivity,
                        getString(R.string.compress_save_failed_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } finally {
                binding.btnSaveCompressed.isEnabled = true
            }
        }
    }

    private fun shareCompressedPhoto() {
        val result = latestResult ?: return
        if (!result.file.exists()) return
        val uri = WhatsAppHelper.getShareableUri(this, result.file)
        WhatsAppHelper.shareUri(
            this,
            uri,
            "image/jpeg",
            getString(R.string.compress_share_chooser)
        )
    }

    companion object {
        private const val MIN_TARGET_BYTES = 20L * 1024L
        private const val MAX_TARGET_BYTES = 20L * 1024L * 1024L
    }
}
