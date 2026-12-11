package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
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
import com.example.data.ProfilePreferences
import com.example.databinding.ActivityStickerMakerBinding
import com.example.tools.ImageCompressorHelper
import com.example.tools.StickerBorderStyle
import com.example.tools.StickerMakerHelper
import com.example.tools.StickerShape
import com.example.tools.StickerTextColor
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StickerMakerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStickerMakerBinding
    private lateinit var profilePreferences: ProfilePreferences

    private var sourceBitmap: Bitmap? = null
    private var renderedSticker: Bitmap? = null
    private var isSavedCurrent: Boolean = false
    private var renderJob: Job? = null
    private var lastPickerLaunchMs: Long = 0L

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            loadPickedPhoto(uri)
        }
    }

    private val requestLegacyWritePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            performSaveSticker()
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
        binding = ActivityStickerMakerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)
        applyEdgeToEdgeInsets()
        setupListeners()
    }

    override fun onDestroy() {
        renderJob?.cancel()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.stickerScroll.paddingTop
        val baseBottom = binding.stickerScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.stickerMakerRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            val targetTop = bars.top + baseTop
            val targetBottom = bars.bottom + baseBottom
            if (binding.stickerScroll.paddingLeft != bars.left ||
                binding.stickerScroll.paddingTop != targetTop ||
                binding.stickerScroll.paddingRight != bars.right ||
                binding.stickerScroll.paddingBottom != targetBottom
            ) {
                binding.stickerScroll.updatePadding(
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

        binding.chipGroupShape.setOnCheckedStateChangeListener { _, _ -> refreshStickerPreview() }
        binding.chipGroupBorder.setOnCheckedStateChangeListener { _, _ -> refreshStickerPreview() }
        binding.chipGroupTextColor.setOnCheckedStateChangeListener { _, _ -> refreshStickerPreview() }
        binding.etStickerText.doAfterTextChanged { refreshStickerPreview() }

        binding.btnSaveSticker.setOnClickListener { onSaveStickerClicked() }
        binding.btnShareStickerWa.setOnClickListener { shareStickerToWhatsApp() }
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

    private fun loadPickedPhoto(uri: Uri) {
        lifecycleScope.launch {
            val loaded = StickerMakerHelper.loadSquareSource(this@StickerMakerActivity, uri)
            if (loaded == null) {
                Toast.makeText(
                    this@StickerMakerActivity,
                    getString(R.string.avatar_custom_pick_failed),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            sourceBitmap = loaded
            binding.btnPickPhoto.visibility = View.GONE
            binding.llPreviewContainer.visibility = View.VISIBLE
            refreshStickerPreview()
        }
    }

    private fun selectedShape(): StickerShape = when (binding.chipGroupShape.checkedChipId) {
        R.id.chipShapeRounded -> StickerShape.ROUNDED
        R.id.chipShapeSquare -> StickerShape.SQUARE
        R.id.chipShapeHeart -> StickerShape.HEART
        R.id.chipShapeStar -> StickerShape.STAR
        else -> StickerShape.CIRCLE
    }

    private fun selectedBorder(): StickerBorderStyle = when (binding.chipGroupBorder.checkedChipId) {
        R.id.chipBorderGold -> StickerBorderStyle.GOLD
        R.id.chipBorderTeal -> StickerBorderStyle.TEAL
        R.id.chipBorderRose -> StickerBorderStyle.ROSE
        R.id.chipBorderNone -> StickerBorderStyle.NONE
        else -> StickerBorderStyle.WHITE
    }

    private fun selectedTextColor(): StickerTextColor =
        when (binding.chipGroupTextColor.checkedChipId) {
            R.id.chipTextYellow -> StickerTextColor.YELLOW
            R.id.chipTextEmerald -> StickerTextColor.EMERALD
            R.id.chipTextDark -> StickerTextColor.DARK
            else -> StickerTextColor.WHITE
        }

    private fun refreshStickerPreview() {
        val src = sourceBitmap ?: return
        val shape = selectedShape()
        val border = selectedBorder()
        val caption = binding.etStickerText.text?.toString().orEmpty()
        val textColor = selectedTextColor()

        isSavedCurrent = false
        updateSaveButtonState()

        renderJob?.cancel()
        renderJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.Default) {
                StickerMakerHelper.renderStickerBitmap(src, shape, border, caption, textColor)
            }
            renderedSticker = result
            binding.ivStickerPreview.setImageBitmap(result)
        }
    }

    private fun updateSaveButtonState() {
        binding.ivSaveStickerIcon.setImageResource(
            if (isSavedCurrent) R.drawable.ic_check_done else R.drawable.ic_download
        )
        binding.tvSaveStickerLabel.setText(
            if (isSavedCurrent) R.string.sticker_saved_btn else R.string.sticker_save_btn
        )
    }

    private fun onSaveStickerClicked() {
        if (renderedSticker == null) {
            Toast.makeText(this, getString(R.string.sticker_no_photo_error), Toast.LENGTH_SHORT).show()
            return
        }
        if (isSavedCurrent) {
            Toast.makeText(this, getString(R.string.sticker_saved_toast), Toast.LENGTH_SHORT).show()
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
        performSaveSticker()
    }

    private fun performSaveSticker() {
        val sticker = renderedSticker ?: return
        binding.btnSaveSticker.isEnabled = false
        lifecycleScope.launch {
            try {
                val cached = StickerMakerHelper.exportStickerPngToCache(
                    this@StickerMakerActivity,
                    sticker
                )
                val saved = cached != null && ImageCompressorHelper.saveImageToGallery(
                    context = this@StickerMakerActivity,
                    sourceFile = cached,
                    mimeType = "image/png",
                    filePrefix = "WAPowerKit_Sticker"
                )
                if (saved) {
                    isSavedCurrent = true
                    profilePreferences.recordSuccessfulAction()
                    updateSaveButtonState()
                    UnityAdsManager.showAdThenConfirm(this@StickerMakerActivity) {
                        Toast.makeText(
                            this@StickerMakerActivity,
                            getString(R.string.sticker_saved_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(
                        this@StickerMakerActivity,
                        getString(R.string.sticker_save_failed_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } finally {
                binding.btnSaveSticker.isEnabled = true
            }
        }
    }

    private fun shareStickerToWhatsApp() {
        val sticker = renderedSticker
        if (sticker == null) {
            Toast.makeText(this, getString(R.string.sticker_no_photo_error), Toast.LENGTH_SHORT).show()
            return
        }
        hideSoftKeyboard()
        lifecycleScope.launch {
            val cached = StickerMakerHelper.exportStickerPngToCache(
                this@StickerMakerActivity,
                sticker
            ) ?: return@launch
            val uri = WhatsAppHelper.getShareableUri(this@StickerMakerActivity, cached)
            WhatsAppHelper.shareUriToWhatsApp(
                this@StickerMakerActivity,
                uri,
                "image/png",
                getString(R.string.sticker_share_chooser)
            )
        }
    }
}
