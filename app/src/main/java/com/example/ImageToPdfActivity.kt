package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.data.ProfilePreferences
import com.example.databinding.ActivityImageToPdfBinding
import com.example.tools.ImageToPdfHelper
import com.example.tools.PdfBuildResult
import com.example.tools.PdfPageItem
import com.example.tools.PdfPhotoAdapter
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

class ImageToPdfActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImageToPdfBinding
    private lateinit var photoAdapter: PdfPhotoAdapter

    private val selectedUris = mutableListOf<Uri>()
    private var latestResult: PdfBuildResult? = null
    private var isDownloaded: Boolean = false
    private var convertJob: Job? = null
    private var lastPickerLaunchMs: Long = 0L

    private val pickPhotosLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)
    ) { uris ->
        if (uris.isNotEmpty()) {
            addSelectedPhotos(uris)
        }
    }

    private val requestLegacyWritePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            performPdfDownload()
        } else {
            Toast.makeText(
                this,
                getString(R.string.pdf_permission_needed_toast),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityImageToPdfBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()
        setupPhotoList()
        setupListeners()
    }

    override fun onDestroy() {
        convertJob?.cancel()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.pdfScroll.paddingTop
        val baseBottom = binding.pdfScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.imageToPdfRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            val targetTop = bars.top + baseTop
            val targetBottom = bars.bottom + baseBottom
            if (binding.pdfScroll.paddingLeft != bars.left ||
                binding.pdfScroll.paddingTop != targetTop ||
                binding.pdfScroll.paddingRight != bars.right ||
                binding.pdfScroll.paddingBottom != targetBottom
            ) {
                binding.pdfScroll.updatePadding(
                    left = bars.left,
                    top = targetTop,
                    right = bars.right,
                    bottom = targetBottom
                )
            }
            insets
        }
    }

    private fun setupPhotoList() {
        photoAdapter = PdfPhotoAdapter { uri ->
            if (selectedUris.remove(uri)) {
                invalidateLatestPdf()
                refreshPhotoStrip()
            }
        }
        binding.rvPdfPhotos.apply {
            layoutManager = LinearLayoutManager(
                this@ImageToPdfActivity,
                LinearLayoutManager.HORIZONTAL,
                false
            )
            setHasFixedSize(true)
            itemAnimator = null
            adapter = photoAdapter
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnPickPhotos.setOnClickListener { launchPhotoPicker() }
        binding.btnAddMorePhotos.setOnClickListener { launchPhotoPicker() }

        binding.btnClearPhotos.setOnClickListener {
            selectedUris.clear()
            invalidateLatestPdf()
            refreshPhotoStrip()
        }

        binding.chipGroupPdfSize.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            binding.llCustomSizeRow.visibility =
                if (id == R.id.chipSizeCustom) View.VISIBLE else View.GONE
            binding.tilCustomSize.error = null
            invalidateLatestPdf()
        }

        binding.etCustomSizeValue.doAfterTextChanged {
            binding.tilCustomSize.error = null
            invalidateLatestPdf()
        }

        binding.chipGroupSizeUnit.setOnCheckedStateChangeListener { _, _ ->
            binding.tilCustomSize.error = null
            invalidateLatestPdf()
        }

        binding.etPdfFileName.doAfterTextChanged {
            invalidateLatestPdf()
        }

        binding.btnConvertPdf.setOnClickListener { convertImagesToPdf() }
        binding.btnDownloadPdf.setOnClickListener { onDownloadPdfClicked() }
        binding.btnSharePdf.setOnClickListener { shareGeneratedPdf() }
    }

    private fun launchPhotoPicker() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastPickerLaunchMs < 500L) return
        lastPickerLaunchMs = now

        if (selectedUris.size >= MAX_PHOTOS) {
            Toast.makeText(this, getString(R.string.pdf_max_limit_toast), Toast.LENGTH_SHORT).show()
            return
        }
        hideSoftKeyboard()
        pickPhotosLauncher.launch(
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

    private fun addSelectedPhotos(uris: List<Uri>) {
        var addedAny = false
        for (uri in uris) {
            if (selectedUris.size >= MAX_PHOTOS) {
                Toast.makeText(this, getString(R.string.pdf_max_limit_toast), Toast.LENGTH_SHORT).show()
                break
            }
            if (!selectedUris.contains(uri)) {
                selectedUris.add(uri)
                addedAny = true
            }
        }
        if (addedAny) {
            invalidateLatestPdf()
            refreshPhotoStrip()
        }
    }

    private fun refreshPhotoStrip() {
        if (selectedUris.isEmpty()) {
            binding.llSelectedPhotosSection.visibility = View.GONE
            binding.btnPickPhotos.visibility = View.VISIBLE
            photoAdapter.submitList(emptyList())
        } else {
            binding.btnPickPhotos.visibility = View.GONE
            binding.llSelectedPhotosSection.visibility = View.VISIBLE
            binding.tvSelectedPhotoCount.text = getString(
                R.string.pdf_selected_count_format,
                selectedUris.size
            )
            val pageItems = selectedUris.mapIndexed { idx, uri ->
                PdfPageItem(uri = uri, pageNumber = idx + 1)
            }
            photoAdapter.submitList(pageItems)
        }
    }

    private fun resolveTargetMaxBytes(): Pair<Boolean, Long?> {
        return when (binding.chipGroupPdfSize.checkedChipId) {
            R.id.chipSizeOriginal -> true to null
            R.id.chipSize200Kb -> true to 200L * 1024L
            R.id.chipSize500Kb -> true to 500L * 1024L
            R.id.chipSize1Mb -> true to 1024L * 1024L
            R.id.chipSize2Mb -> true to 2L * 1024L * 1024L
            R.id.chipSizeCustom -> {
                val rawValue = binding.etCustomSizeValue.text?.toString()?.trim()?.toDoubleOrNull()
                if (rawValue == null || rawValue <= 0.0) {
                    binding.tilCustomSize.error = getString(R.string.pdf_invalid_size_error)
                    binding.etCustomSizeValue.requestFocus()
                    return false to null
                }
                val isMb = binding.chipUnitMb.isChecked
                val bytes = if (isMb) {
                    (rawValue * 1024.0 * 1024.0).roundToLong()
                } else {
                    (rawValue * 1024.0).roundToLong()
                }
                if (bytes !in MIN_TARGET_BYTES..MAX_TARGET_BYTES) {
                    binding.tilCustomSize.error = getString(R.string.pdf_invalid_size_error)
                    binding.etCustomSizeValue.requestFocus()
                    return false to null
                }
                true to bytes
            }
            else -> true to null
        }
    }

    private fun convertImagesToPdf() {
        if (selectedUris.isEmpty()) {
            Toast.makeText(this, getString(R.string.pdf_no_photos_error), Toast.LENGTH_SHORT).show()
            return
        }

        val (isValidSize, targetBytes) = resolveTargetMaxBytes()
        if (!isValidSize) return

        val customName = binding.etPdfFileName.text?.toString().orEmpty()
        val urisSnapshot = selectedUris.toList()
        hideSoftKeyboard()

        convertJob?.cancel()
        binding.btnConvertPdf.isEnabled = false
        binding.btnConvertPdf.alpha = 0.65f
        binding.llPdfProcessing.visibility = View.VISIBLE
        binding.cardPdfResult.visibility = View.GONE

        convertJob = lifecycleScope.launch {
            try {
                val result = ImageToPdfHelper.createPdfFromImages(
                    context = this@ImageToPdfActivity,
                    imageUris = urisSnapshot,
                    targetMaxBytes = targetBytes,
                    customFileName = customName
                )
                if (result == null) {
                    Toast.makeText(
                        this@ImageToPdfActivity,
                        getString(R.string.pdf_convert_error),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@launch
                }

                latestResult = result
                isDownloaded = false
                renderPdfResult(result)
            } finally {
                binding.btnConvertPdf.isEnabled = true
                binding.btnConvertPdf.alpha = 1.0f
                binding.llPdfProcessing.visibility = View.GONE
            }
        }
    }

    private fun renderPdfResult(result: PdfBuildResult) {
        val formattedSize = ImageToPdfHelper.formatFileSize(result.sizeBytes)
        binding.tvPdfResultName.text = result.file.name
        binding.tvPdfResultStats.text = getString(
            R.string.pdf_result_stats_format,
            formattedSize,
            result.pageCount
        )

        binding.tvPdfResultNote.text = when {
            result.targetBytes == null -> getString(R.string.pdf_result_original_note)
            result.hitTargetLimit -> getString(
                R.string.pdf_result_target_note,
                ImageToPdfHelper.formatFileSize(result.targetBytes)
            )
            else -> getString(R.string.pdf_result_min_note, result.pageCount)
        }

        updateDownloadButtonState()
        binding.cardPdfResult.visibility = View.VISIBLE
    }

    private fun invalidateLatestPdf() {
        latestResult = null
        isDownloaded = false
        binding.cardPdfResult.visibility = View.GONE
    }

    private fun updateDownloadButtonState() {
        binding.ivDownloadPdfIcon.setImageResource(
            if (isDownloaded) R.drawable.ic_check_done else R.drawable.ic_download
        )
        binding.tvDownloadPdfLabel.setText(
            if (isDownloaded) R.string.pdf_downloaded_btn else R.string.pdf_download_btn
        )
    }

    private fun onDownloadPdfClicked() {
        if (latestResult == null) return
        if (isDownloaded) {
            Toast.makeText(this, getString(R.string.pdf_saved_toast), Toast.LENGTH_SHORT).show()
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
        performPdfDownload()
    }

    private fun performPdfDownload() {
        val result = latestResult ?: return
        binding.btnDownloadPdf.isEnabled = false
        lifecycleScope.launch {
            try {
                val saved = ImageToPdfHelper.savePdfToDownloads(
                    context = this@ImageToPdfActivity,
                    sourceFile = result.file,
                    displayName = result.file.name
                )
                if (saved) {
                    isDownloaded = true
                    ProfilePreferences(this@ImageToPdfActivity).recordSuccessfulAction()
                    updateDownloadButtonState()
                    UnityAdsManager.showAdThenConfirm(this@ImageToPdfActivity) {
                        Toast.makeText(
                            this@ImageToPdfActivity,
                            getString(R.string.pdf_saved_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(
                        this@ImageToPdfActivity,
                        getString(R.string.pdf_save_failed_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } finally {
                binding.btnDownloadPdf.isEnabled = true
            }
        }
    }

    private fun shareGeneratedPdf() {
        val result = latestResult ?: return
        if (!result.file.exists()) {
            Toast.makeText(this, getString(R.string.pdf_convert_error), Toast.LENGTH_SHORT).show()
            return
        }
        val uri = WhatsAppHelper.getShareableUri(this, result.file)
        WhatsAppHelper.shareUri(
            this,
            uri,
            "application/pdf",
            getString(R.string.pdf_share_chooser)
        )
    }

    companion object {
        private const val MAX_PHOTOS = 20
        private const val MIN_TARGET_BYTES = 50L * 1024L
        private const val MAX_TARGET_BYTES = 25L * 1024L * 1024L
    }
}
