package com.example

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.bumptech.glide.Glide
import com.example.data.AvatarOption
import com.example.data.ProfilePreferences
import com.example.databinding.ActivityMainBinding
import com.example.util.SmartRatePromptHelper
import com.example.util.UnityAdsManager
import com.example.util.applyForwardSlideTransitionLegacy
import com.example.util.registerFadeTransitions
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var profilePreferences: ProfilePreferences
    private var lastNavigationTimeMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerFadeTransitions()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)

        applyEdgeToEdgeInsets()
        bindProfile()
        updateThemeIcon()
        setupHeaderActions()
        setupFeatureCards()
        setupBottomUtilities()
        UnityAdsManager.scheduleStartupInitialize(this)

        if (savedInstanceState == null) {
            playStaggeredEntrance()
        }
    }

    override fun onResume() {
        super.onResume()
        bindProfile()
        updateThemeIcon()
        SmartRatePromptHelper.maybeShowSmartPrompt(this, profilePreferences)
    }

    private fun applyEdgeToEdgeInsets() {
        val baseScrollTop = binding.dashboardScroll.paddingTop
        val baseBottomPad = binding.llBottomArea.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.dashboardScroll.updatePadding(
                left = systemBars.left,
                top = systemBars.top + baseScrollTop,
                right = systemBars.right
            )
            binding.llBottomArea.updatePadding(
                left = binding.llBottomArea.paddingLeft,
                right = binding.llBottomArea.paddingRight,
                bottom = systemBars.bottom + baseBottomPad
            )
            insets
        }
    }

    private fun bindProfile() {
        val profile = profilePreferences.getUserProfile()
        val displayName = profile.displayName.ifBlank { getString(R.string.app_name) }

        val customFile = profile.customAvatarPath?.let { File(it) }?.takeIf { it.exists() }
        if (profile.avatar == AvatarOption.CUSTOM && customFile != null) {
            Glide.with(this)
                .load(customFile)
                .circleCrop()
                .into(binding.ivUserAvatar)
        } else {
            Glide.with(this).clear(binding.ivUserAvatar)
            binding.ivUserAvatar.setImageResource(profile.avatar.drawableRes)
        }
        binding.tvWelcomeUser.text = displayName
    }

    private fun isCurrentlyDarkTheme(): Boolean {
        val nightModeFlags = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightModeFlags == Configuration.UI_MODE_NIGHT_YES
    }

    private fun updateThemeIcon() {
        val isDark = isCurrentlyDarkTheme()
        binding.btnThemeToggle.setImageResource(
            if (isDark) R.drawable.ic_theme_sun else R.drawable.ic_theme_moon
        )
    }

    private fun setupHeaderActions() {
        attachScaleTouchEffect(binding.ivUserAvatar)
        binding.ivUserAvatar.setOnClickListener {
            val intent = Intent(this, OnboardingActivity::class.java).apply {
                putExtra(OnboardingActivity.EXTRA_IS_EDIT_MODE, true)
            }
            launchActivitySafely(intent)
        }

        attachScaleTouchEffect(binding.btnSettings)
        binding.btnSettings.setOnClickListener {
            launchActivitySafely(Intent(this, SettingsActivity::class.java))
        }

        attachScaleTouchEffect(binding.btnThemeToggle)
        binding.btnThemeToggle.setOnClickListener {
            val nextDarkMode = !isCurrentlyDarkTheme()
            profilePreferences.setDarkMode(nextDarkMode)
            AppCompatDelegate.setDefaultNightMode(
                if (nextDarkMode) AppCompatDelegate.MODE_NIGHT_YES
                else AppCompatDelegate.MODE_NIGHT_NO
            )
        }
    }

    private fun setupFeatureCards() {
        attachScaleTouchEffect(binding.cardStatusSaver)
        binding.cardStatusSaver.setOnClickListener {
            launchActivitySafely(Intent(this, StatusSaverActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardDirectChat)
        binding.cardDirectChat.setOnClickListener {
            launchActivitySafely(Intent(this, DirectChatActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardTextRepeater)
        binding.cardTextRepeater.setOnClickListener {
            launchActivitySafely(Intent(this, TextRepeaterActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardStylishText)
        binding.cardStylishText.setOnClickListener {
            launchActivitySafely(Intent(this, StylishTextActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardDeletedMessages)
        binding.cardDeletedMessages.setOnClickListener {
            launchActivitySafely(Intent(this, DeletedMessagesActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardCaptions)
        binding.cardCaptions.setOnClickListener {
            launchActivitySafely(Intent(this, CaptionsActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardQrGenerator)
        binding.cardQrGenerator.setOnClickListener {
            launchActivitySafely(Intent(this, QrGeneratorActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardVideoSplitter)
        binding.cardVideoSplitter.setOnClickListener {
            launchActivitySafely(Intent(this, VideoSplitterActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardImageToPdf)
        binding.cardImageToPdf.setOnClickListener {
            launchActivitySafely(Intent(this, ImageToPdfActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardImageCompressor)
        binding.cardImageCompressor.setOnClickListener {
            launchActivitySafely(Intent(this, ImageCompressorActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardStickerMaker)
        binding.cardStickerMaker.setOnClickListener {
            launchActivitySafely(Intent(this, StickerMakerActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardPdfMergeSplit)
        binding.cardPdfMergeSplit.setOnClickListener {
            launchActivitySafely(Intent(this, PdfMergeSplitActivity::class.java))
        }

        attachScaleTouchEffect(binding.cardShayariStatus)
        binding.cardShayariStatus.setOnClickListener {
            launchActivitySafely(Intent(this, ShayariStatusActivity::class.java))
        }
    }

    private fun launchActivitySafely(intent: Intent) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastNavigationTimeMs < 450L) return
        lastNavigationTimeMs = now
        startActivity(intent)
        applyForwardSlideTransitionLegacy()
    }

    private fun setupBottomUtilities() {
        attachScaleTouchEffect(binding.btnShareApp)
        binding.btnShareApp.setOnClickListener {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.app_name))
                putExtra(Intent.EXTRA_TEXT, getString(R.string.share_app_text))
            }
            try {
                startActivity(
                    Intent.createChooser(shareIntent, getString(R.string.share_chooser_title))
                )
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(
                    this,
                    getString(R.string.direct_chat_no_app),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        attachScaleTouchEffect(binding.btnRateUs)
        binding.btnRateUs.setOnClickListener {
            showRateDialog()
        }
    }

    private fun showRateDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rate_dialog_title)
            .setMessage(R.string.rate_dialog_message)
            .setNegativeButton(R.string.rate_dialog_later, null)
            .setPositiveButton(R.string.rate_dialog_confirm) { _, _ ->
                profilePreferences.markAppRated()
                SmartRatePromptHelper.openStoreForRating(this)
            }
            .show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachScaleTouchEffect(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(0.96f)
                        .scaleY(0.96f)
                        .setDuration(110L)
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1.0f)
                        .scaleY(1.0f)
                        .setDuration(180L)
                        .setInterpolator(OvershootInterpolator(1.5f))
                        .start()
                }
            }
            false
        }
    }

    private fun playStaggeredEntrance() {
        val views = listOf(
            binding.llTopHeader,
            binding.cardStatusSaver,
            binding.cardDirectChat,
            binding.cardTextRepeater,
            binding.cardStylishText,
            binding.cardDeletedMessages,
            binding.cardCaptions,
            binding.cardQrGenerator,
            binding.cardVideoSplitter,
            binding.cardImageToPdf,
            binding.cardImageCompressor,
            binding.cardStickerMaker,
            binding.cardPdfMergeSplit,
            binding.cardShayariStatus,
            binding.llBottomArea
        )
        views.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = 28f
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((index * 55L))
                .setDuration(320L)
                .setInterpolator(OvershootInterpolator(1.05f))
                .start()
        }
    }

}
