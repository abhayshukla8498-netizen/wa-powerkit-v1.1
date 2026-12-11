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
import com.example.databinding.ActivityPdfMergeSplitBinding
import com.example.tools.ImageToPdfHelper
import com.example.tools.PdfMergeSplitHelper
import com.example.tools.PdfSourceAdapter
import com.example.tools.PdfSourceItem
import com.example.tools.PdfToolResult
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.max

class PdfMergeSplitActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfMergeSplitBinding
    private lateinit var profilePreferences: ProfilePreferences
    private lateinit var mergeAdapter: PdfSourceAdapter

    private val mergeItems = mutableListOf<PdfSourceItem>()
    private var splitSource: PdfSourceItem? = null
    private var isMergeMode: Boolean = true
    private var latestResult: PdfToolResult? = null
    private var isDownloaded: Boolean = false
    private var processJob: Job? = null
    private var lastPickerLaunchMs: Long = 0L

    private val pickMergePdfsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            addMergePdfUris(uris)
        }
    }

    private val pickSplitPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            loadSplitPdf(uri)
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
        binding = ActivityPdfMergeSplitBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)
        applyEdgeToEdgeInsets()
        setupMergeRecycler()
        setupListeners()
        updateModeUi()
    }

    override fun onDestroy() {
        processJob?.cancel()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.pdfToolsScroll.paddingTop
        val baseBottom = binding.pdfToolsScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.pdfMergeSplitRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            val targetTop = bars.top + baseTop
            val targetBottom = bars.bottom + baseBottom
            if (binding.pdfToolsScroll.paddingLeft != bars.left ||
                binding.pdfToolsScroll.paddingTop != targetTop ||
                binding.pdfToolsScroll.paddingRight != bars.right ||
                binding.pdfToolsScroll.paddingBottom != targetBottom
            ) {
                binding.pdfToolsScroll.updatePadding(
                    left = bars.left,
                    top = targetTop,
                    right = bars.right,
                    bottom = targetBottom
                )
            }
            insets
        }
    }

    private fun setupMergeRecycler() {
        mergeAdapter = PdfSourceAdapter { uri ->
            val removed = mergeItems.removeAll { it.uri == uri }
            if (removed) {
                invalidateResult()
                refreshMergeListUi()
            }
        }
        binding.rvMergePdfs.apply {
            layoutManager = LinearLayoutManager(this@PdfMergeSplitActivity)
            itemAnimator = null
            adapter = mergeAdapter
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.chipGroupPdfMode.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            isMergeMode = id != R.id.chipModeSplit
            invalidateResult()
            updateModeUi()
        }

        binding.btnAddMergePdfs.setOnClickListener {
            if (!canLaunchPicker()) return@setOnClickListener
            if (mergeItems.size >= MAX_MERGE_FILES) {
                Toast.makeText(this, getString(R.string.pdf_merge_max_toast), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            hideSoftKeyboard()
            pickMergePdfsLauncher.launch(arrayOf("application/pdf"))
        }

        binding.btnClearMergePdfs.setOnClickListener {
            mergeItems.clear()
            invalidateResult()
            refreshMergeListUi()
        }

        binding.btnPickSplitPdf.setOnClickListener { launchSplitPicker() }
        binding.btnChangeSplitPdf.setOnClickListener { launchSplitPicker() }

        binding.chipQuickFirstHalf.setOnClickListener {
            val total = splitSource?.pageCount ?: return@setOnClickListener
            val mid = max(1, total / 2)
            binding.etSplitFrom.setText("1")
            binding.etSplitTo.setText(mid.toString())
        }

        binding.chipQuickSecondHalf.setOnClickListener {
            val total = splitSource?.pageCount ?: return@setOnClickListener
            val start = if (total > 1) (total / 2) + 1 else 1
            binding.etSplitFrom.setText(start.toString())
            binding.etSplitTo.setText(total.toString())
        }

        binding.chipQuickPage1.setOnClickListener {
            if (splitSource == null) return@setOnClickListener
            binding.etSplitFrom.setText("1")
            binding.etSplitTo.setText("1")
        }

        binding.etSplitFrom.doAfterTextChanged { invalidateResult() }
        binding.etSplitTo.doAfterTextChanged { invalidateResult() }
        binding.etOutputFileName.doAfterTextChanged { invalidateResult() }

        binding.btnRunPdfAction.setOnClickListener {
            if (isMergeMode) runMergePdfs() else runSplitPdf()
        }

        binding.btnDownloadResultPdf.setOnClickListener { onDownloadClicked() }
        binding.btnShareResultPdf.setOnClickListener { shareResultPdf() }
    }

    private fun canLaunchPicker(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastPickerLaunchMs < 500L) return false
        lastPickerLaunchMs = now
        return true
    }

    private fun launchSplitPicker() {
        if (!canLaunchPicker()) return
        hideSoftKeyboard()
        pickSplitPdfLauncher.launch(arrayOf("application/pdf"))
    }

    private fun hideSoftKeyboard() {
        currentFocus?.let { focused ->
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(focused.windowToken, 0)
            focused.clearFocus()
        }
    }

    private fun updateModeUi() {
        binding.cardMergeSection.visibility = if (isMergeMode) View.VISIBLE else View.GONE
        binding.cardSplitSection.visibility = if (isMergeMode) View.GONE else View.VISIBLE
        val labelRes = if (isMergeMode) R.string.pdf_merge_action_btn else R.string.pdf_split_action_btn
        binding.tvRunPdfActionLabel.setText(labelRes)
        binding.btnRunPdfAction.contentDescription = getString(labelRes)
    }

    private fun addMergePdfUris(uris: List<Uri>) {
        lifecycleScope.launch {
            var addedAny = false
            for (uri in uris) {
                if (mergeItems.size >= MAX_MERGE_FILES) {
                    Toast.makeText(
                        this@PdfMergeSplitActivity,
                        getString(R.string.pdf_merge_max_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                    break
                }
                if (mergeItems.any { it.uri == uri }) continue
                val item = PdfMergeSplitHelper.inspectPdf(this@PdfMergeSplitActivity, uri)
                if (item != null) {
                    mergeItems.add(item)
                    addedAny = true
                } else {
                    Toast.makeText(
                        this@PdfMergeSplitActivity,
                        getString(R.string.pdf_tools_failed_error),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            if (addedAny) {
                invalidateResult()
                refreshMergeListUi()
            }
        }
    }

    private fun refreshMergeListUi() {
        if (mergeItems.isEmpty()) {
            binding.llMergeListContainer.visibility = View.GONE
            mergeAdapter.submitList(emptyList())
        } else {
            binding.llMergeListContainer.visibility = View.VISIBLE
            val totalPages = mergeItems.sumOf { it.pageCount }
            binding.tvMergeSummary.text = getString(
                R.string.pdf_merge_count_format,
                mergeItems.size,
                totalPages
            )
            mergeAdapter.submitList(mergeItems.toList())
        }
    }

    private fun loadSplitPdf(uri: Uri) {
        lifecycleScope.launch {
            val inspected = PdfMergeSplitHelper.inspectPdf(this@PdfMergeSplitActivity, uri)
            if (inspected == null) {
                Toast.makeText(
                    this@PdfMergeSplitActivity,
                    getString(R.string.pdf_tools_failed_error),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            splitSource = inspected
            invalidateResult()
            binding.btnPickSplitPdf.visibility = View.GONE
            binding.llSplitSelectedBox.visibility = View.VISIBLE
            binding.tvSplitSelectedInfo.text = getString(
                R.string.pdf_split_selected_format,
                inspected.displayName,
                inspected.pageCount
            )
            binding.etSplitFrom.setText("1")
            binding.etSplitTo.setText(inspected.pageCount.toString())
        }
    }

    private fun runMergePdfs() {
        if (mergeItems.size < 2) {
            Toast.makeText(this, getString(R.string.pdf_merge_min_error), Toast.LENGTH_SHORT).show()
            return
        }
        hideSoftKeyboard()
        val snapshot = mergeItems.toList()
        val customName = binding.etOutputFileName.text?.toString().orEmpty()

        setBusyState(true)
        processJob?.cancel()
        processJob = lifecycleScope.launch {
            try {
                val result = PdfMergeSplitHelper.mergePdfs(
                    context = this@PdfMergeSplitActivity,
                    sources = snapshot,
                    customFileName = customName
                )
                handleToolResult(result)
            } finally {
                setBusyState(false)
            }
        }
    }

    private fun runSplitPdf() {
        val source = splitSource
        if (source == null) {
            Toast.makeText(this, getString(R.string.pdf_split_no_file_error), Toast.LENGTH_SHORT).show()
            return
        }
        val from = binding.etSplitFrom.text?.toString()?.trim()?.toIntOrNull()
        val to = binding.etSplitTo.text?.toString()?.trim()?.toIntOrNull()
        if (from == null || to == null || from < 1 || to < from || to > source.pageCount) {
            Toast.makeText(
                this,
                getString(R.string.pdf_split_range_error, source.pageCount),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        hideSoftKeyboard()
        val customName = binding.etOutputFileName.text?.toString().orEmpty()

        setBusyState(true)
        processJob?.cancel()
        processJob = lifecycleScope.launch {
            try {
                val result = PdfMergeSplitHelper.splitPdfRange(
                    context = this@PdfMergeSplitActivity,
                    source = source,
                    fromPage = from,
                    toPage = to,
                    customFileName = customName
                )
                handleToolResult(result)
            } finally {
                setBusyState(false)
            }
        }
    }

    private fun setBusyState(busy: Boolean) {
        binding.btnRunPdfAction.isEnabled = !busy
        binding.btnRunPdfAction.alpha = if (busy) 0.65f else 1.0f
        binding.llProcessing.visibility = if (busy) View.VISIBLE else View.GONE
        if (busy) {
            binding.cardPdfToolResult.visibility = View.GONE
        }
    }

    private fun handleToolResult(result: PdfToolResult?) {
        if (result == null) {
            Toast.makeText(this, getString(R.string.pdf_tools_failed_error), Toast.LENGTH_SHORT).show()
            return
        }
        latestResult = result
        isDownloaded = false
        binding.tvResultName.text = result.file.name
        binding.tvResultStats.text = getString(
            R.string.pdf_result_stats_format,
            ImageToPdfHelper.formatFileSize(result.sizeBytes),
            result.pageCount
        )
        binding.tvResultNote.text = if (result.isMerge) {
            getString(R.string.pdf_tools_result_merge_note)
        } else {
            getString(R.string.pdf_tools_result_split_note, result.splitFrom, result.splitTo)
        }
        updateDownloadButtonState()
        binding.cardPdfToolResult.visibility = View.VISIBLE
    }

    private fun invalidateResult() {
        latestResult = null
        isDownloaded = false
        binding.cardPdfToolResult.visibility = View.GONE
    }

    private fun updateDownloadButtonState() {
        binding.ivDownloadIcon.setImageResource(
            if (isDownloaded) R.drawable.ic_check_done else R.drawable.ic_download
        )
        binding.tvDownloadLabel.setText(
            if (isDownloaded) R.string.pdf_downloaded_btn else R.string.pdf_download_btn
        )
    }

    private fun onDownloadClicked() {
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
        binding.btnDownloadResultPdf.isEnabled = false
        lifecycleScope.launch {
            try {
                val saved = ImageToPdfHelper.savePdfToDownloads(
                    context = this@PdfMergeSplitActivity,
                    sourceFile = result.file,
                    displayName = result.file.name
                )
                if (saved) {
                    isDownloaded = true
                    profilePreferences.recordSuccessfulAction()
                    updateDownloadButtonState()
                    UnityAdsManager.showAdThenConfirm(this@PdfMergeSplitActivity) {
                        Toast.makeText(
                            this@PdfMergeSplitActivity,
                            getString(R.string.pdf_saved_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(
                        this@PdfMergeSplitActivity,
                        getString(R.string.pdf_save_failed_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } finally {
                binding.btnDownloadResultPdf.isEnabled = true
            }
        }
    }

    private fun shareResultPdf() {
        val result = latestResult ?: return
        if (!result.file.exists()) return
        val uri = WhatsAppHelper.getShareableUri(this, result.file)
        WhatsAppHelper.shareUri(
            this,
            uri,
            "application/pdf",
            getString(R.string.pdf_share_chooser)
        )
    }

    companion object {
        private const val MAX_MERGE_FILES = 10
    }
}
