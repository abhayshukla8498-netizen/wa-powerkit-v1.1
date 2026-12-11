package com.example

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.data.AvatarOption
import com.example.data.ProfilePreferences
import com.example.databinding.ActivityOnboardingBinding
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.applyFadeTransitionLegacy
import com.example.util.registerFadeTransitions
import com.example.util.registerSlideTransitions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

class OnboardingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnboardingBinding
    private lateinit var profilePreferences: ProfilePreferences
    private var selectedAvatar: AvatarOption = AvatarOption.EMERALD
    private var customAvatarPath: String? = null
    private var isEditMode: Boolean = false

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            savePickedAvatarPhoto(uri)
        }
    }

    private val avatarCards: Map<AvatarOption, View> by lazy {
        mapOf(
            AvatarOption.EMERALD to binding.cardAvatarEmerald,
            AvatarOption.TEAL to binding.cardAvatarTeal,
            AvatarOption.PURPLE to binding.cardAvatarPurple,
            AvatarOption.AURORA to binding.cardAvatarAurora,
            AvatarOption.CUSTOM to binding.cardCustomAvatar
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        isEditMode = intent.getBooleanExtra(EXTRA_IS_EDIT_MODE, false)
        if (isEditMode) registerSlideTransitions() else registerFadeTransitions()
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)

        applyEdgeToEdgeInsets()
        configureEditModeUI()
        restoreExistingProfileIfEditing()
        setupAvatarPicker()
        setupDisplayNameInput()
        setupGetStartedButton()
        playEntranceAnimation()
    }

    private fun configureEditModeUI() {
        if (isEditMode) {
            binding.btnBack.visibility = View.VISIBLE
            binding.btnBack.setOnClickListener { finish() }
            binding.tvOnboardingBadge.setText(R.string.onboarding_edit_badge)
            binding.tvOnboardingTitle.setText(R.string.onboarding_edit_title)
            binding.tvOnboardingSubtitle.setText(R.string.onboarding_edit_subtitle)
            binding.tvGetStartedLabel.setText(R.string.onboarding_cta_save)
            binding.btnGetStarted.contentDescription = getString(R.string.onboarding_cta_save)
        }
    }

    private fun applyEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.onboardingScroll) { view, insets ->
            val barsAndIme = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.updatePadding(
                left = barsAndIme.left,
                top = barsAndIme.top,
                right = barsAndIme.right,
                bottom = barsAndIme.bottom
            )
            insets
        }
    }

    private fun restoreExistingProfileIfEditing() {
        val profile = profilePreferences.getUserProfile()
        customAvatarPath = profile.customAvatarPath?.takeIf { File(it).exists() }
        if (isEditMode || profilePreferences.isOnboardingCompleted()) {
            if (profile.displayName.isNotBlank()) {
                binding.etDisplayName.setText(profile.displayName)
                binding.etDisplayName.setSelection(profile.displayName.length)
            }
            selectedAvatar = if (profile.avatar == AvatarOption.CUSTOM && customAvatarPath == null) {
                AvatarOption.EMERALD
            } else {
                profile.avatar
            }
        }
        bindCustomAvatarPreview()
        updateAvatarSelectionUI(animate = false)
    }

    private fun setupAvatarPicker() {
        avatarCards.forEach { (option, cardView) ->
            cardView.setOnClickListener {
                if (option == AvatarOption.CUSTOM) {
                    pickPhotoLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                } else if (selectedAvatar != option) {
                    selectedAvatar = option
                    updateAvatarSelectionUI(animate = true)
                }
            }
        }
    }

    private fun savePickedAvatarPhoto(uri: Uri) {
        lifecycleScope.launch {
            val savedFile = withContext(Dispatchers.IO) {
                copyAndResizeAvatar(uri)
            }
            if (savedFile == null) {
                Toast.makeText(
                    this@OnboardingActivity,
                    getString(R.string.avatar_custom_pick_failed),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            customAvatarPath = savedFile.absolutePath
            selectedAvatar = AvatarOption.CUSTOM
            bindCustomAvatarPreview()
            updateAvatarSelectionUI(animate = true)
        }
    }

    private fun copyAndResizeAvatar(uri: Uri): File? {
        return try {
            val bitmap = Glide.with(applicationContext)
                .asBitmap()
                .load(uri)
                .centerInside()
                .submit(512, 512)
                .get()

            filesDir.listFiles { _, name -> name.startsWith("custom_avatar_") }
                ?.forEach { it.delete() }

            val outFile = File(filesDir, "custom_avatar_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            outFile
        } catch (_: Exception) {
            null
        }
    }

    private fun bindCustomAvatarPreview() {
        val path = customAvatarPath
        if (!path.isNullOrBlank() && File(path).exists()) {
            binding.ivCustomAvatarPreview.setPadding(0, 0, 0, 0)
            Glide.with(this)
                .load(File(path))
                .circleCrop()
                .into(binding.ivCustomAvatarPreview)
            binding.tvCustomAvatarSubtitle.setText(R.string.avatar_custom_selected)
        } else {
            val padPx = (8 * resources.displayMetrics.density).roundToInt()
            binding.ivCustomAvatarPreview.setPadding(padPx, padPx, padPx, padPx)
            Glide.with(this).clear(binding.ivCustomAvatarPreview)
            binding.ivCustomAvatarPreview.setImageResource(R.drawable.ic_add_photo)
            binding.tvCustomAvatarSubtitle.setText(R.string.avatar_custom_subtitle)
        }
    }

    private fun updateAvatarSelectionUI(animate: Boolean) {
        avatarCards.forEach { (option, cardView) ->
            val isSelected = option == selectedAvatar
            cardView.setBackgroundResource(
                if (isSelected) R.drawable.bg_avatar_selected else R.drawable.bg_avatar_unselected
            )
            cardView.isSelected = isSelected
            val targetScale = if (isSelected) 1.04f else 0.97f
            val targetAlpha = if (isSelected) 1.0f else 0.80f
            if (animate) {
                cardView.animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .alpha(targetAlpha)
                    .setDuration(220L)
                    .setInterpolator(OvershootInterpolator(1.4f))
                    .start()
            } else {
                cardView.scaleX = targetScale
                cardView.scaleY = targetScale
                cardView.alpha = targetAlpha
            }
        }
    }

    private fun setupDisplayNameInput() {
        binding.etDisplayName.doAfterTextChanged {
            if (binding.tilDisplayName.error != null) {
                binding.tilDisplayName.error = null
            }
        }

        binding.etDisplayName.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitProfile()
                true
            } else {
                false
            }
        }
    }

    private fun setupGetStartedButton() {
        binding.btnGetStarted.setOnClickListener {
            submitProfile()
        }
        binding.tvOnboardingPrivacyLink.setOnClickListener {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }
    }

    private fun submitProfile() {
        val rawName = binding.etDisplayName.text?.toString()?.trim().orEmpty()
        when {
            rawName.isEmpty() -> {
                binding.tilDisplayName.error = getString(R.string.onboarding_name_error_empty)
                binding.etDisplayName.requestFocus()
                return
            }
            rawName.length < 2 -> {
                binding.tilDisplayName.error = getString(R.string.onboarding_name_error_short)
                binding.etDisplayName.requestFocus()
                return
            }
        }

        profilePreferences.saveCustomAvatarPath(customAvatarPath)
        profilePreferences.saveProfile(displayName = rawName, avatar = selectedAvatar)

        if (isEditMode) {
            finish()
            applyBackSlideTransitionLegacy()
        } else {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            applyFadeTransitionLegacy()
            finish()
        }
    }

    private fun playEntranceAnimation() {
        val cardAnim = AnimationUtils.loadAnimation(this, R.anim.card_slide_up_fade)
        binding.llGlassCard.startAnimation(cardAnim)
    }

    companion object {
        const val EXTRA_IS_EDIT_MODE = "extra_is_edit_mode"
    }
}
